package com.example.features.sellers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.common.MoneyFormatter
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.core.printing.ReceiptFormatter
import java.math.BigDecimal
import com.example.data.repositories.CatalogRepository
import com.example.data.repositories.FinanceRepository
import com.example.data.repositories.OfflineRepository
import com.example.data.repositories.OrderRepository
import com.example.data.repositories.StaffRepository
import com.example.domain.models.CartItem
import com.example.domain.models.CustomerProfile
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.DiscountType
import com.example.domain.models.NotificationRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethod
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.models.ShopSettings
import com.example.domain.usecases.AnalyticsEngine
import com.example.domain.usecases.BusinessRules
import com.example.domain.usecases.PricingCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class SellerPersonalMetrics(
    val todaySalesPaisa: Long = 0L,
    val personalRevenuePaisa: Long = 0L,
    val assignedOrders: Int = 0,
    val pendingOrders: Int = 0,
    val completedOrders: Int = 0
)

class CommerceViewModel(
    private val catalogRepository: CatalogRepository,
    private val orderRepository: OrderRepository,
    private val offlineRepository: OfflineRepository,
    private val financeRepository: FinanceRepository,
    private val staffRepository: StaffRepository,
    private val userId: String,
    private val isStaff: Boolean
) : ViewModel() {

    val products: StateFlow<List<Product>> = catalogRepository.observeProducts(includeInactive = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pricingMap: StateFlow<Map<String, ProductPricing>> = (
        if (isStaff) catalogRepository.observeProductPricing()
        else flowOf(emptyMap())
    )
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val customers: StateFlow<List<CustomerProfile>> = (
        if (isStaff) staffRepository.observeCustomers()
        else flowOf(emptyList())
    )
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orders: StateFlow<List<OrderRecord>> = (
        if (isStaff) orderRepository.observeAllOrdersForStaff()
        else orderRepository.observeOrdersForCustomer(userId)
    )
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<NotificationRecord>> = financeRepository
        .observeNotifications(userId = userId, isAdmin = false)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val settings: StateFlow<ShopSettings> = financeRepository.observeShopSettings()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(ShopSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ShopSettings())

    val personalMetrics: StateFlow<SellerPersonalMetrics> = orders.combine(flowOf(Unit)) { list, _ ->
        val todayStart = AnalyticsEngine.filterStartMillis(DateRangeFilter.TODAY)
        val mine = list.filter { it.sellerId == userId || it.assignedSellerId == userId }
        val nonCancelled = mine.filter {
            it.status != OrderStatus.CANCELLED.name && it.status != OrderStatus.RETURNED.name
        }
        SellerPersonalMetrics(
            todaySalesPaisa = nonCancelled
                .filter { (it.createdAt?.toDate()?.time ?: 0L) >= todayStart }
                .sumOf { it.totalPaisa },
            personalRevenuePaisa = nonCancelled.sumOf { it.totalPaisa },
            assignedOrders = mine.size,
            pendingOrders = mine.count {
                it.status == OrderStatus.PENDING.name ||
                    it.status == OrderStatus.CONFIRMED.name ||
                    it.status == OrderStatus.PROCESSING.name ||
                    it.status == OrderStatus.READY.name
            },
            completedOrders = mine.count { it.status == OrderStatus.COMPLETED.name }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SellerPersonalMetrics())

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _discountType = MutableStateFlow(DiscountType.NONE)
    val discountType: StateFlow<DiscountType> = _discountType.asStateFlow()

    private val _discountInput = MutableStateFlow("")
    val discountInput: StateFlow<String> = _discountInput.asStateFlow()

    private val _selectedCustomerId = MutableStateFlow("walk_in_customer")
    val selectedCustomerId: StateFlow<String> = _selectedCustomerId.asStateFlow()

    private val _amountPaidInput = MutableStateFlow("")
    val amountPaidInput: StateFlow<String> = _amountPaidInput.asStateFlow()

    private val _paymentReference = MutableStateFlow("")
    val paymentReference: StateFlow<String> = _paymentReference.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _lastReceipt = MutableStateFlow<String?>(null)
    val lastReceipt: StateFlow<String?> = _lastReceipt.asStateFlow()

    private val _lastReceiptTitle = MutableStateFlow("Receipt")
    val lastReceiptTitle: StateFlow<String> = _lastReceiptTitle.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun updateDiscountType(type: DiscountType) {
        _discountType.value = type
        if (type == DiscountType.NONE) _discountInput.value = ""
    }

    fun updateDiscountInput(raw: String) {
        _discountInput.value = raw
    }

    fun selectCustomer(customerId: String) {
        _selectedCustomerId.value = customerId
    }

    fun updateAmountPaidInput(raw: String) {
        _amountPaidInput.value = raw
    }

    fun updatePaymentReference(raw: String) {
        _paymentReference.value = raw
    }

    fun addToCart(product: Product) {
        val allowNeg = settings.value.allowNegativeStock
        var blocked = false
        _cart.update { current ->
            val existing = current.find { it.product.id == product.id }
            val nextQty = (existing?.quantity ?: 0) + 1
            if (!allowNeg && nextQty > product.stockQuantity) {
                blocked = true
                return@update current
            }
            if (existing == null) {
                current + CartItem(product = product, quantity = 1)
            } else {
                current.map {
                    if (it.product.id == product.id) it.copy(quantity = nextQty) else it
                }
            }
        }
        if (blocked) {
            _feedback.value = "Only ${product.stockQuantity} in stock for ${product.name}."
        }
    }

    fun decrementCartItem(productId: String) {
        _cart.update { current ->
            current.mapNotNull {
                if (it.product.id != productId) it
                else if (it.quantity <= 1) null
                else it.copy(quantity = it.quantity - 1)
            }
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
        _discountType.value = DiscountType.NONE
        _discountInput.value = ""
        _amountPaidInput.value = ""
        _paymentReference.value = ""
        _selectedCustomerId.value = "walk_in_customer"
    }

    fun placeCustomerOrder() {
        val snapshot = _cart.value
        if (snapshot.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = orderRepository.placeOnlineOrder(snapshot)
            _isBusy.value = false
            res.fold(
                onSuccess = { orderId ->
                    val inv = "ORD-${orderId.takeLast(6).uppercase()}"
                    _lastReceiptTitle.value = inv
                    _lastReceipt.value = ReceiptFormatter.buildPlainTextReceipt(
                        shopName = settings.value.shopName.ifBlank { "Malik Zidii" },
                        invoiceNumber = inv,
                        channel = "ONLINE",
                        paymentMethod = "UNPAID",
                        items = snapshot,
                        footer = settings.value.receiptFooter
                    )
                    clearCart()
                    _feedback.value = "Order placed and awaiting shop confirmation."
                },
                onFailure = { _feedback.value = it.localizedMessage ?: "Failed to place order." }
            )
        }
    }

    fun checkoutPosSale(paymentMethod: PaymentMethod) {
        val snapshot = _cart.value
        if (snapshot.isEmpty()) return
        val shopSettings = settings.value

        // Enforce negative stock guard if disabled
        if (!shopSettings.allowNegativeStock) {
            val insufficient = snapshot.firstOrNull { it.product.stockQuantity - it.quantity < 0L }
            if (insufficient != null) {
                _feedback.value = "Insufficient stock for ${insufficient.product.name} (${insufficient.product.stockQuantity} left)."
                return
            }
        }

        val baseTotals = PricingCalculator.calculateTotals(snapshot)
        val rawDiscountVal = _discountInput.value.trim().replace(",", "").toBigDecimalOrNull() ?: BigDecimal.ZERO
        val grossPaisa = baseTotals.subtotalPaisa + baseTotals.taxPaisa
        val computedDiscount = runCatching {
            BusinessRules.computeDiscountPaisa(grossPaisa, _discountType.value, rawDiscountVal)
        }.getOrElse {
            _feedback.value = "Invalid discount amount."
            return
        }

        // Cap seller discount according to Admin settings
        val maxAllowedPercent = shopSettings.maxSellerDiscountPercent.coerceIn(0L, 100L)
        val maxAllowedPaisa = (grossPaisa * maxAllowedPercent) / 100L
        if (isStaff && computedDiscount > maxAllowedPaisa) {
            _feedback.value = "Discount exceeds seller limit ($maxAllowedPercent% max)."
            return
        }

        val paidInputPaisa = _amountPaidInput.value.trim().takeIf { it.isNotEmpty() }
            ?.let { MoneyFormatter.parseRupeesToPaisa(it) }

        val custId = _selectedCustomerId.value
        val calcRes = BusinessRules.calculatePosCheckout(
            subtotalPaisa = baseTotals.subtotalPaisa,
            taxPaisa = baseTotals.taxPaisa,
            discountType = _discountType.value,
            discountInput = rawDiscountVal,
            amountPaidInputPaisa = paidInputPaisa,
            isWalkInCustomer = custId == "walk_in_customer",
            requireCustomerOnCredit = shopSettings.requireCustomerOnCredit
        )

        val calc = calcRes.getOrElse {
            _feedback.value = it.localizedMessage ?: "Check payment amount and customer selection."
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            val operationId = UUID.randomUUID().toString()
            val costSnapshots = pricingMap.value.mapValues { it.value.costPricePaisa }
            val res = orderRepository.createPosSale(
                items = snapshot,
                paymentMethod = paymentMethod,
                customerId = custId,
                discountPaisa = calc.discountPaisa,
                discountType = _discountType.value.name,
                amountPaidPaisa = calc.amountPaidPaisa,
                paymentReference = _paymentReference.value,
                costPriceMap = costSnapshots,
                requireCustomerOnCredit = shopSettings.requireCustomerOnCredit,
                operationId = operationId
            )
            _isBusy.value = false
            val paperChars = if (shopSettings.printerWidthMm == 80L) 42 else 32
            res.fold(
                onSuccess = { invoiceNo ->
                    val receipt = ReceiptFormatter.buildPlainTextReceipt(
                        shopName = shopSettings.shopName.ifBlank { "Malik Zidii" },
                        invoiceNumber = invoiceNo,
                        channel = "POS",
                        paymentMethod = "${paymentMethod.label} (${calc.paymentStatus})",
                        items = snapshot,
                        discountPaisa = calc.discountPaisa,
                        footer = shopSettings.receiptFooter,
                        paperWidthChars = paperChars
                    )
                    _lastReceiptTitle.value = invoiceNo
                    _lastReceipt.value = receipt
                    clearCart()
                    _feedback.value = "POS Invoice $invoiceNo recorded (${calc.paymentStatus})."
                },
                onFailure = { err ->
                    val inv = "OFF-${operationId.take(6).uppercase()}"
                    val receipt = ReceiptFormatter.buildPlainTextReceipt(
                        shopName = "${shopSettings.shopName.ifBlank { "Malik Zidii" }} (OFFLINE PENDING)",
                        invoiceNumber = inv,
                        channel = "POS",
                        paymentMethod = paymentMethod.label,
                        items = snapshot,
                        discountPaisa = calc.discountPaisa,
                        footer = shopSettings.receiptFooter,
                        paperWidthChars = paperChars
                    )
                    offlineRepository.enqueueOfflinePosSale(
                        orderId = "offline-${operationId.take(12)}",
                        subtotalPaisa = calc.subtotalPaisa,
                        taxPaisa = calc.taxPaisa,
                        discountPaisa = calc.discountPaisa,
                        totalPaisa = calc.totalPaisa,
                        paymentMethod = paymentMethod.name,
                        receiptText = receipt,
                        operationId = operationId
                    )
                    _lastReceiptTitle.value = inv
                    _lastReceipt.value = receipt
                    clearCart()
                    _feedback.value = "Saved offline in outbox (${err.localizedMessage ?: "network error"})."
                }
            )
        }
    }

    fun advanceOrderStatus(order: OrderRecord, nextStatus: OrderStatus, note: String = "") {
        viewModelScope.launch {
            val res = orderRepository.transitionOrderWithStockPolicy(
                orderId = order.id,
                fromStatus = order.status,
                nextStatus = nextStatus,
                note = note
            )
            _feedback.value = res.fold(
                onSuccess = { "Order marked ${nextStatus.name}." },
                onFailure = { it.localizedMessage ?: "Status update failed." }
            )
        }
    }

    fun recordPaymentForOrder(
        order: OrderRecord,
        amountPaisa: Long,
        method: PaymentMethod,
        reference: String,
        proofNote: String
    ) {
        viewModelScope.launch {
            val res = financeRepository.recordAdditionalPayment(
                orderId = order.id,
                customerId = order.customerId,
                currentPaidPaisa = order.amountPaidPaisa,
                orderTotalPaisa = order.totalPaisa,
                amountPaisa = amountPaisa,
                method = method,
                reference = reference,
                proofNote = proofNote
            )
            _feedback.value = res.fold(
                onSuccess = { "Payment recorded for order #${order.id.takeLast(6).uppercase()}." },
                onFailure = { it.localizedMessage ?: "Payment failed." }
            )
        }
    }

    fun markNotificationRead(notification: NotificationRecord) {
        if (notification.read || notification.recipientUserId != userId) return
        viewModelScope.launch {
            financeRepository.markNotificationRead(notification.id)
        }
    }

    fun dismissReceipt() {
        _lastReceipt.value = null
    }

    fun showFeedback(message: String) {
        _feedback.value = message
    }

    fun clearFeedback() {
        _feedback.value = null
    }
}
