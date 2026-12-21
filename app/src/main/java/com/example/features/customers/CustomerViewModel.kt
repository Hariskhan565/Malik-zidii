package com.example.features.customers

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.core.printing.PdfExporter
import com.example.data.repositories.CatalogRepository
import com.example.data.repositories.CustomerExperienceRepository
import com.example.data.repositories.FinanceRepository
import com.example.data.repositories.OrderRepository
import com.example.domain.models.CartItem
import com.example.domain.models.Category
import com.example.domain.models.CheckoutFormState
import com.example.domain.models.CustomerCartTotals
import com.example.domain.models.CustomerOrderFilter
import com.example.domain.models.FavoriteItem
import com.example.domain.models.NotificationRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.Product
import com.example.domain.models.ProductSortOption
import com.example.domain.models.ProductVariant
import com.example.domain.models.SavedAddress
import com.example.domain.models.ShopSettings
import com.example.domain.models.SupportRequest
import com.example.domain.usecases.CustomerCommerceRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class CustomerViewModel(
    private val catalogRepository: CatalogRepository,
    private val orderRepository: OrderRepository,
    private val customerExperienceRepository: CustomerExperienceRepository,
    private val financeRepository: FinanceRepository,
    val userId: String,
    val initialName: String,
    val initialPhone: String
) : ViewModel() {

    val categories: StateFlow<List<Category>> = catalogRepository.observeCategories(includeInactive = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val products: StateFlow<List<Product>> = catalogRepository.observeProducts(includeInactive = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val variants: StateFlow<List<ProductVariant>> = financeRepository.observeProductVariants()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orders: StateFlow<List<OrderRecord>> = orderRepository.observeOrdersForCustomer(userId)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orderItems: StateFlow<List<OrderItemRecord>> = customerExperienceRepository.observeCustomerOrderItems(userId)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val addresses: StateFlow<List<SavedAddress>> = customerExperienceRepository.observeAddresses(userId)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val favorites: StateFlow<List<FavoriteItem>> = customerExperienceRepository.observeFavorites(userId)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supportRequests: StateFlow<List<SupportRequest>> = customerExperienceRepository
        .observeSupportRequests(userId = userId, isAdmin = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<NotificationRecord>> = financeRepository
        .observeNotifications(userId = userId, isAdmin = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val settings: StateFlow<ShopSettings> = financeRepository.observeShopSettings()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(ShopSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ShopSettings())

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    val cartTotals: StateFlow<CustomerCartTotals> = combine(_cart, settings) { items, shopSettings ->
        CustomerCommerceRules.calculateCartTotals(items, shopSettings)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CustomerCartTotals())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    private val _sortOption = MutableStateFlow(ProductSortOption.FEATURED)
    val sortOption: StateFlow<ProductSortOption> = _sortOption.asStateFlow()

    private val _orderFilter = MutableStateFlow(CustomerOrderFilter.ALL)
    val orderFilter: StateFlow<CustomerOrderFilter> = _orderFilter.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _lastOrderSubmittedNumber = MutableStateFlow<String?>(null)
    val lastOrderSubmittedNumber: StateFlow<String?> = _lastOrderSubmittedNumber.asStateFlow()

    // Stable operation UUID per checkout draft to prevent duplicate submissions on retry/double-tap
    private var checkoutOperationId: String = UUID.randomUUID().toString()
    private var cartHydrated = false

    init {
        viewModelScope.launch {
            combine(
                customerExperienceRepository.observeCart(userId).catch { emit(null) },
                products
            ) { cartDoc, productList ->
                cartDoc to productList
            }.collect { (cartDoc, productList) ->
                if (!cartHydrated && cartDoc != null && productList.isNotEmpty()) {
                    cartHydrated = true
                    if (_cart.value.isEmpty() && cartDoc.itemsJson.isNotBlank()) {
                        val entries = CustomerCommerceRules.decodeCartEntries(cartDoc.itemsJson)
                        val restored = entries.mapNotNull { entry ->
                            val prod = productList.firstOrNull { it.id == entry.productId && it.active } ?: return@mapNotNull null
                            val cappedQty = entry.quantity.coerceAtMost(prod.stockQuantity.toInt().coerceAtLeast(1))
                            CartItem(
                                product = prod,
                                quantity = cappedQty,
                                selectedSize = entry.size,
                                selectedColor = entry.color
                            )
                        }
                        if (restored.isNotEmpty()) {
                            _cart.value = restored
                        }
                    }
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(categoryId: String?) {
        _selectedCategoryId.value = categoryId
    }

    fun selectSortOption(option: ProductSortOption) {
        _sortOption.value = option
    }

    fun selectOrderFilter(filter: CustomerOrderFilter) {
        _orderFilter.value = filter
    }

    fun cartLineKey(item: CartItem): String =
        "${item.product.id}|${item.selectedSize.orEmpty()}|${item.selectedColor.orEmpty()}"

    fun addToCart(
        product: Product,
        quantityToAdd: Int = 1,
        selectedSize: String? = product.sizes.firstOrNull(),
        selectedColor: String? = product.colors.firstOrNull(),
        silent: Boolean = false
    ): Boolean {
        if (!product.active || product.stockQuantity <= 0L) {
            _feedback.value = "${product.name} is currently out of stock."
            return false
        }
        val key = "${product.id}|${selectedSize.orEmpty()}|${selectedColor.orEmpty()}"
        var exceeded = false
        _cart.update { current ->
            val existing = current.firstOrNull { cartLineKey(it) == key }
            val currentTotalForProduct = current.filter { it.product.id == product.id }.sumOf { it.quantity }
            val allowedToAdd = (product.stockQuantity - currentTotalForProduct).toInt().coerceAtLeast(0)
            if (allowedToAdd < quantityToAdd) {
                exceeded = true
                return@update current
            }
            if (existing == null) {
                current + CartItem(
                    product = product,
                    quantity = quantityToAdd,
                    selectedSize = selectedSize,
                    selectedColor = selectedColor
                )
            } else {
                current.map {
                    if (cartLineKey(it) == key) it.copy(quantity = it.quantity + quantityToAdd) else it
                }
            }
        }
        if (exceeded) {
            _feedback.value = "Only ${product.stockQuantity} left in stock for ${product.name}."
            return false
        }
        cartHydrated = true
        persistCurrentCart()
        if (!silent) {
            _feedback.value = "Added ${product.name} to cart."
        }
        return true
    }

    fun incrementCartItem(lineKey: String) {
        val target = _cart.value.firstOrNull { cartLineKey(it) == lineKey } ?: return
        addToCart(
            product = target.product,
            quantityToAdd = 1,
            selectedSize = target.selectedSize,
            selectedColor = target.selectedColor,
            silent = true
        )
    }

    fun decrementCartItem(lineKey: String) {
        _cart.update { current ->
            current.mapNotNull {
                if (cartLineKey(it) != lineKey) it
                else if (it.quantity <= 1) null
                else it.copy(quantity = it.quantity - 1)
            }
        }
        cartHydrated = true
        persistCurrentCart()
    }

    fun removeCartItem(lineKey: String) {
        _cart.update { current -> current.filterNot { cartLineKey(it) == lineKey } }
        cartHydrated = true
        persistCurrentCart()
    }

    fun updateCartItemVariant(lineKey: String, newSize: String?, newColor: String?) {
        _cart.update { current ->
            val target = current.firstOrNull { cartLineKey(it) == lineKey } ?: return@update current
            val newKey = "${target.product.id}|${newSize.orEmpty()}|${newColor.orEmpty()}"
            if (newKey == lineKey) return@update current
            val existingSameVariant = current.firstOrNull { cartLineKey(it) == newKey }
            if (existingSameVariant != null) {
                current.mapNotNull { item ->
                    when (cartLineKey(item)) {
                        lineKey -> null
                        newKey -> item.copy(quantity = item.quantity + target.quantity)
                        else -> item
                    }
                }
            } else {
                current.map { item ->
                    if (cartLineKey(item) == lineKey) {
                        item.copy(selectedSize = newSize, selectedColor = newColor)
                    } else {
                        item
                    }
                }
            }
        }
        persistCurrentCart()
    }

    fun clearCart() {
        _cart.value = emptyList()
        checkoutOperationId = UUID.randomUUID().toString()
        persistCurrentCart()
    }

    private fun persistCurrentCart() {
        val snapshot = _cart.value
        viewModelScope.launch {
            customerExperienceRepository.persistCart(snapshot)
        }
    }

    fun toggleFavorite(productId: String) {
        val existingFav = favorites.value.firstOrNull { it.productId == productId }
        viewModelScope.launch {
            val res = customerExperienceRepository.toggleFavorite(productId, existingFav?.id)
            if (res.isFailure) {
                _feedback.value = "Could not update favourites."
            }
        }
    }

    fun saveAddress(
        label: String,
        recipientName: String,
        phone: String,
        address: String,
        city: String,
        isDefault: Boolean = false
    ) {
        if (recipientName.isBlank() || phone.length < 7 || address.length < 5 || city.isBlank()) {
            _feedback.value = "Fill in recipient name, phone, address, and city."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = customerExperienceRepository.saveAddress(label, recipientName, phone, address, city, isDefault)
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Address saved." },
                onFailure = { it.localizedMessage ?: "Failed to save address." }
            )
        }
    }

    fun deleteAddress(addressId: String) {
        viewModelScope.launch {
            val res = customerExperienceRepository.deleteAddress(addressId)
            _feedback.value = res.fold(
                onSuccess = { "Address removed." },
                onFailure = { it.localizedMessage ?: "Could not delete address." }
            )
        }
    }

    fun submitCheckout(form: CheckoutFormState, onSuccess: (String) -> Unit = {}) {
        val snapshot = _cart.value
        if (snapshot.isEmpty()) {
            _feedback.value = "Your cart is empty."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val opId = checkoutOperationId
            val res = customerExperienceRepository.submitOnlineOrderTransaction(
                items = snapshot,
                form = form,
                settings = settings.value,
                operationId = opId
            )
            _isBusy.value = false
            res.fold(
                onSuccess = { orderNumber ->
                    _cart.value = emptyList()
                    checkoutOperationId = UUID.randomUUID().toString()
                    _lastOrderSubmittedNumber.value = orderNumber
                    _feedback.value = if (CustomerCommerceRules.isManualDigitalPayment(form.paymentMethod)) {
                        "Order $orderNumber placed! Payment is Pending Verification."
                    } else {
                        "Order $orderNumber placed successfully!"
                    }
                    onSuccess(orderNumber)
                },
                onFailure = { err ->
                    _feedback.value = err.localizedMessage ?: "Could not place order. Please review and retry."
                }
            )
        }
    }

    fun clearLastOrderBanner() {
        _lastOrderSubmittedNumber.value = null
    }

    fun reorder(order: OrderRecord, onNavToCart: () -> Unit) {
        val itemsForOrder = orderItems.value.filter { it.orderId == order.id }
        if (itemsForOrder.isEmpty()) {
            _feedback.value = "No line items found for this order."
            return
        }
        var addedCount = 0
        for (line in itemsForOrder) {
            val liveProd = products.value.firstOrNull { it.id == line.productId && it.active }
            if (liveProd != null && liveProd.stockQuantity > 0L) {
                val qty = line.quantity.toInt().coerceAtMost(liveProd.stockQuantity.toInt())
                if (addToCart(liveProd, quantityToAdd = qty, silent = true)) {
                    addedCount++
                }
            }
        }
        if (addedCount > 0) {
            _feedback.value = "Added $addedCount item(s) to your cart from ${order.orderNumber.ifBlank { "previous order" }}."
            onNavToCart()
        } else {
            _feedback.value = "Items from this order are currently unavailable or out of stock."
        }
    }

    fun requestCancellation(order: OrderRecord, reason: String) {
        if (order.status != OrderStatus.PENDING.name) {
            _feedback.value = "Only pending orders can request cancellation."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = customerExperienceRepository.requestOrderCancellation(order.id, reason)
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Cancellation request sent to Malik Zidii." },
                onFailure = { it.localizedMessage ?: "Could not submit cancellation request." }
            )
        }
    }

    fun submitSupportRequest(name: String, phone: String, subject: String, message: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = customerExperienceRepository.submitSupportRequest(name, phone, subject, message)
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Support request sent. Admin will reply shortly." },
                onFailure = { it.localizedMessage ?: "Failed to send support request." }
            )
        }
    }

    fun markNotificationRead(notification: NotificationRecord) {
        if (notification.read || notification.recipientUserId != userId) return
        viewModelScope.launch {
            financeRepository.markNotificationRead(notification.id)
        }
    }

    fun exportInvoicePdf(context: Context, order: OrderRecord) {
        val result = PdfExporter.exportBrandedOrderInvoicePdf(
            context = context,
            settings = settings.value,
            order = order,
            items = orderItems.value
        )
        result.fold(
            onSuccess = { file ->
                val invNo = order.orderNumber.ifBlank { "ORD-${order.id.takeLast(6).uppercase()}" }
                PdfExporter.sharePdf(context, file, "Malik Zidii Invoice $invNo")
                _feedback.value = "Invoice PDF ready to share."
            },
            onFailure = { _feedback.value = it.localizedMessage ?: "Invoice export failed." }
        )
    }

    fun shareOrderSummary(context: Context, order: OrderRecord) {
        val lines = PdfExporter.buildBrandedOrderInvoiceLines(settings.value, order, orderItems.value)
        val invNo = order.orderNumber.ifBlank { "ORD-${order.id.takeLast(6).uppercase()}" }
        PdfExporter.sharePlainTextReceipt(context, lines.joinToString("\n"), "Malik Zidii $invNo")
    }

    fun clearFeedback() {
        _feedback.value = null
    }
}
