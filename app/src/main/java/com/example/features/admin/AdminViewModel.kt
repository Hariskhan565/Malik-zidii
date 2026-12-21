package com.example.features.admin

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.OutboxOperationEntity
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.core.printing.PdfExporter
import com.example.data.repositories.CatalogRepository
import com.example.data.repositories.CustomerExperienceRepository
import com.example.data.repositories.FinanceRepository
import com.example.data.repositories.OfflineRepository
import com.example.data.repositories.OrderRepository
import com.example.data.repositories.SessionRepository
import com.example.data.repositories.StaffRepository
import com.example.domain.models.AccountStatus
import com.example.domain.models.AuditLog
import com.example.domain.models.Category
import com.example.domain.models.CustomerLedgerEntry
import com.example.domain.models.CustomerProfile
import com.example.domain.models.DashboardMetrics
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.EmploymentStatus
import com.example.domain.models.ExpenseCategory
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.InventoryMovement
import com.example.domain.models.InventoryReason
import com.example.domain.models.NotificationRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.OrderStatusEvent
import com.example.domain.models.PaymentMethod
import com.example.domain.models.PaymentRecord
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.models.ProductVariant
import com.example.domain.models.SellerProfile
import com.example.domain.models.ShopSettings
import com.example.domain.models.SupportRequest
import com.example.domain.models.UserRecord
import com.example.domain.models.UserSession
import com.example.domain.usecases.AnalyticsEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(
    private val catalogRepository: CatalogRepository,
    private val staffRepository: StaffRepository,
    private val orderRepository: OrderRepository,
    private val financeRepository: FinanceRepository,
    private val customerExperienceRepository: CustomerExperienceRepository,
    private val sessionRepository: SessionRepository,
    private val offlineRepository: OfflineRepository,
    val currentAdminUid: String
) : ViewModel() {

    val categories: StateFlow<List<Category>> = catalogRepository.observeCategories(includeInactive = true)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val products: StateFlow<List<Product>> = catalogRepository.observeProducts(includeInactive = true)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val variants: StateFlow<List<ProductVariant>> = financeRepository.observeProductVariants()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pricingMap: StateFlow<Map<String, ProductPricing>> = catalogRepository.observeProductPricing()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val users: StateFlow<List<UserRecord>> = staffRepository.observeUsers()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sellers: StateFlow<List<SellerProfile>> = staffRepository.observeSellers()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val customers: StateFlow<List<CustomerProfile>> = staffRepository.observeCustomers()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orders: StateFlow<List<OrderRecord>> = orderRepository.observeAllOrdersForStaff()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orderItems: StateFlow<List<OrderItemRecord>> = financeRepository.observeOrderItems()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orderStatusEvents: StateFlow<List<OrderStatusEvent>> = financeRepository.observeOrderStatusEvents()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val inventoryMovements: StateFlow<List<InventoryMovement>> = financeRepository.observeInventoryMovements()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val payments: StateFlow<List<PaymentRecord>> = financeRepository.observePayments()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val expenses: StateFlow<List<ExpenseRecord>> = financeRepository.observeExpenses()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val ledger: StateFlow<List<CustomerLedgerEntry>> = financeRepository.observeCustomerLedger()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<NotificationRecord>> = financeRepository
        .observeNotifications(userId = currentAdminUid, isAdmin = true)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val settings: StateFlow<ShopSettings> = financeRepository.observeShopSettings()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(ShopSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ShopSettings())

    val sessions: StateFlow<List<UserSession>> = sessionRepository.observeSessions(currentAdminUid, isAdmin = true)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = staffRepository.observeAuditLogs()
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val outbox: StateFlow<List<OutboxOperationEntity>> = offlineRepository.observeOutbox()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supportRequests: StateFlow<List<SupportRequest>> = customerExperienceRepository
        .observeSupportRequests(userId = currentAdminUid, isAdmin = true)
        .catch { it.unwrapFirestoreErrorOrRethrow(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _dateFilter = MutableStateFlow(DateRangeFilter.MONTH)
    val dateFilter: StateFlow<DateRangeFilter> = _dateFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val metrics: StateFlow<DashboardMetrics> = combine(
        combine(_dateFilter, orders, orderItems, products, pricingMap) { f, o, oi, p, pm ->
            FiveTupleA(f, o, oi, p, pm)
        },
        combine(users, sellers, payments, expenses, sessions) { u, s, pay, exp, ses ->
            FiveTupleB(u, s, pay, exp, ses)
        }
    ) { a, b ->
        AnalyticsEngine.computeMetrics(
            filter = a.filter,
            orders = a.orders,
            orderItems = a.orderItems,
            products = a.products,
            pricingMap = a.pricingMap,
            users = b.users,
            sellers = b.sellers,
            payments = b.payments,
            expenses = b.expenses,
            sessions = b.sessions
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardMetrics())

    fun setDateFilter(filter: DateRangeFilter) {
        _dateFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun addCategory(name: String, description: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = catalogRepository.createCategory(name, description, categories.value.size.toLong())
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Category '$name' created." },
                onFailure = { it.localizedMessage ?: "Failed to create category." }
            )
        }
    }

    fun addProduct(
        name: String,
        categoryId: String,
        sku: String,
        barcode: String,
        costPricePaisa: Long,
        sellingPricePaisa: Long,
        stockQty: Long,
        lowStockThreshold: Long,
        taxRateBps: Long = 0L,
        sizes: List<String> = emptyList(),
        colors: List<String> = emptyList(),
        description: String = ""
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = catalogRepository.createProduct(
                name = name,
                categoryId = categoryId,
                sku = sku,
                barcode = barcode,
                costPricePaisa = costPricePaisa,
                sellingPricePaisa = sellingPricePaisa,
                stockQuantity = stockQty,
                lowStockThreshold = lowStockThreshold,
                taxRateBps = taxRateBps,
                sizes = sizes,
                colors = colors,
                description = description
            )
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Product '$name' saved with private cost record." },
                onFailure = { it.localizedMessage ?: "Failed to create product." }
            )
        }
    }

    fun editProduct(
        productId: String,
        name: String,
        sku: String,
        barcode: String,
        costPricePaisa: Long,
        sellingPricePaisa: Long,
        lowStockThreshold: Long,
        taxRateBps: Long,
        sizes: List<String> = emptyList(),
        colors: List<String> = emptyList(),
        description: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = catalogRepository.editProduct(
                productId = productId,
                name = name,
                sku = sku,
                barcode = barcode,
                costPricePaisa = costPricePaisa,
                sellingPricePaisa = sellingPricePaisa,
                lowStockThreshold = lowStockThreshold,
                taxRateBps = taxRateBps,
                description = description,
                sizes = sizes,
                colors = colors
            )
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Updated '$name'." },
                onFailure = { it.localizedMessage ?: "Failed to update product." }
            )
        }
    }

    fun setProductActive(product: Product, active: Boolean) {
        viewModelScope.launch {
            val res = catalogRepository.setProductActive(product.id, active)
            _feedback.value = res.fold(
                onSuccess = { "${product.name} ${if (active) "activated" else "deactivated"}." },
                onFailure = { it.localizedMessage ?: "Failed to change product status." }
            )
        }
    }

    fun createVariant(
        productId: String,
        sku: String,
        barcode: String,
        size: String,
        color: String,
        sellingPricePaisa: Long,
        stockQuantity: Long,
        lowStockThreshold: Long = 5L
    ) {
        viewModelScope.launch {
            val res = catalogRepository.createVariant(
                productId = productId,
                sku = sku,
                barcode = barcode,
                size = size,
                color = color,
                sellingPricePaisa = sellingPricePaisa,
                stockQuantity = stockQuantity,
                lowStockThreshold = lowStockThreshold
            )
            _feedback.value = res.fold(
                onSuccess = { "Variant $sku added." },
                onFailure = { it.localizedMessage ?: "Failed to add variant." }
            )
        }
    }

    fun adjustStock(product: Product, delta: Long, reason: InventoryReason = InventoryReason.RESTOCK) {
        viewModelScope.launch {
            val res = catalogRepository.adjustStock(
                productId = product.id,
                currentStock = product.stockQuantity,
                delta = delta,
                reason = reason,
                allowNegativeStock = settings.value.allowNegativeStock
            )
            _feedback.value = res.fold(
                onSuccess = { "Adjusted ${product.name} (${reason.name}) by ${if (delta > 0) "+$delta" else "$delta"}." },
                onFailure = { it.localizedMessage ?: "Stock update failed." }
            )
        }
    }

    fun promoteToSeller(user: UserRecord, permissions: List<String>) {
        viewModelScope.launch {
            val res = staffRepository.promoteUserToSeller(user, permissions)
            _feedback.value = res.fold(
                onSuccess = { "${user.name} promoted to SELLER." },
                onFailure = { it.localizedMessage ?: "Failed to promote user." }
            )
        }
    }

    fun updateSellerProfile(
        sellerId: String,
        displayName: String,
        email: String,
        permissions: List<String>,
        employmentStatus: EmploymentStatus
    ) {
        viewModelScope.launch {
            val res = staffRepository.updateSellerProfile(sellerId, displayName, email, permissions, employmentStatus)
            _feedback.value = res.fold(
                onSuccess = { "Seller profile updated." },
                onFailure = { it.localizedMessage ?: "Failed to update seller." }
            )
        }
    }

    fun toggleUserStatus(user: UserRecord, isSeller: Boolean) {
        val next = if (user.parsedStatus == AccountStatus.ACTIVE) AccountStatus.DEACTIVATED else AccountStatus.ACTIVE
        viewModelScope.launch {
            val res = staffRepository.setUserAccountStatus(user.userId, next, isSeller)
            _feedback.value = res.fold(
                onSuccess = { "${user.name} set to ${next.name}." },
                onFailure = { it.localizedMessage ?: "Status update failed." }
            )
        }
    }

    fun assignOrderToSeller(order: OrderRecord, sellerId: String) {
        viewModelScope.launch {
            val res = orderRepository.assignOrderToSeller(order.id, sellerId)
            _feedback.value = res.fold(
                onSuccess = { "Assigned order #${order.id.takeLast(6).uppercase()}." },
                onFailure = { it.localizedMessage ?: "Order assignment failed." }
            )
        }
    }

    fun updateOrderStatus(order: OrderRecord, nextStatus: OrderStatus, note: String = "") {
        viewModelScope.launch {
            val res = orderRepository.transitionOrderWithStockPolicy(
                orderId = order.id,
                fromStatus = order.status,
                nextStatus = nextStatus,
                note = note,
                cancellationReason = if (nextStatus == OrderStatus.CANCELLED || nextStatus == OrderStatus.RETURNED) note else ""
            )
            _feedback.value = res.fold(
                onSuccess = { "Order marked ${nextStatus.name}." },
                onFailure = { it.localizedMessage ?: "Status update failed." }
            )
        }
    }

    fun verifyPendingPayment(payment: PaymentRecord, approved: Boolean, note: String = "") {
        val orderTotal = orders.value.firstOrNull { it.id == payment.orderId }?.totalPaisa ?: payment.amountPaisa
        viewModelScope.launch {
            val res = orderRepository.verifyPayment(
                paymentId = payment.id,
                orderId = payment.orderId,
                customerId = payment.customerId,
                amountPaisa = payment.amountPaisa,
                orderTotalPaisa = orderTotal,
                approved = approved,
                note = note
            )
            _feedback.value = res.fold(
                onSuccess = { if (approved) "Payment approved & marked PAID." else "Payment rejected." },
                onFailure = { it.localizedMessage ?: "Payment verification failed." }
            )
        }
    }

    fun replySupportRequest(requestId: String, status: String, reply: String) {
        viewModelScope.launch {
            val res = customerExperienceRepository.replySupportRequest(requestId, status, reply)
            _feedback.value = res.fold(
                onSuccess = { "Support ticket updated ($status)." },
                onFailure = { it.localizedMessage ?: "Could not update support ticket." }
            )
        }
    }

    fun recordAdditionalPayment(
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
                onSuccess = { "Recorded payment on order #${order.id.takeLast(6).uppercase()}." },
                onFailure = { it.localizedMessage ?: "Payment recording failed." }
            )
        }
    }

    fun addExpense(category: ExpenseCategory, description: String, amountPaisa: Long) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = financeRepository.addExpense(category, description, amountPaisa)
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Expense saved (${category.label})." },
                onFailure = { it.localizedMessage ?: "Failed to record expense." }
            )
        }
    }

    fun saveShopSettings(updated: ShopSettings) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = financeRepository.saveShopSettings(updated)
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Shop settings saved." },
                onFailure = { it.localizedMessage ?: "Failed to save settings." }
            )
        }
    }

    fun sendNotification(recipientUserId: String, title: String, body: String, type: String = "INFO") {
        viewModelScope.launch {
            val res = financeRepository.createNotification(recipientUserId, title, body, type)
            _feedback.value = res.fold(
                onSuccess = { "Notification sent." },
                onFailure = { it.localizedMessage ?: "Failed to send notification." }
            )
        }
    }

    fun markNotificationRead(notification: NotificationRecord) {
        if (notification.read || notification.recipientUserId != currentAdminUid) return
        viewModelScope.launch {
            financeRepository.markNotificationRead(notification.id)
        }
    }

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            val res = sessionRepository.revokeSession(sessionId)
            _feedback.value = res.fold(
                onSuccess = { "Session revoked." },
                onFailure = { it.localizedMessage ?: "Failed to revoke session." }
            )
        }
    }

    fun queueOfflineStockCheck(product: Product, delta: Long) {
        viewModelScope.launch {
            val queued = offlineRepository.enqueueInventoryAdjustment(
                productId = product.id,
                delta = delta,
                reason = InventoryReason.ADJUSTMENT.name
            )
            _feedback.value = if (queued) "Queued UUID adjustment in Room outbox." else "Duplicate operation ignored."
        }
    }

    fun flushOutbox() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = offlineRepository.flushOutbox()
            _isBusy.value = false
            _feedback.value = res.fold(
                onSuccess = { "Synced ${it.syncedCount}, skipped ${it.duplicateSkippedCount} duplicates, failed ${it.failedCount}." },
                onFailure = { it.localizedMessage ?: "Sync failed." }
            )
        }
    }

    fun exportDailyClosingPdf(context: Context) {
        val result = PdfExporter.exportDailyClosingReportPdf(
            context = context,
            settings = settings.value,
            metrics = metrics.value,
            filterLabel = _dateFilter.value.label
        )
        result.fold(
            onSuccess = { file ->
                PdfExporter.sharePdf(context, file, "Malik Zidii Closing Report (${_dateFilter.value.label})")
                _feedback.value = "Closing report PDF ready."
            },
            onFailure = { _feedback.value = it.localizedMessage ?: "PDF export failed." }
        )
    }

    fun showFeedback(message: String) {
        _feedback.value = message
    }

    fun clearFeedback() {
        _feedback.value = null
    }
}

private data class FiveTupleA(
    val filter: DateRangeFilter,
    val orders: List<OrderRecord>,
    val orderItems: List<OrderItemRecord>,
    val products: List<Product>,
    val pricingMap: Map<String, ProductPricing>
)

private data class FiveTupleB(
    val users: List<UserRecord>,
    val sellers: List<SellerProfile>,
    val payments: List<PaymentRecord>,
    val expenses: List<ExpenseRecord>,
    val sessions: List<UserSession>
)
