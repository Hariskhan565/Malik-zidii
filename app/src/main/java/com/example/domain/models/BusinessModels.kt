package com.example.domain.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class DateRangeFilter(val label: String) {
    TODAY("Today"),
    WEEK("7 Days"),
    MONTH("30 Days"),
    YEAR("Year"),
    ALL("All Time")
}

enum class DiscountType(val label: String) {
    NONE("No Discount"),
    FLAT("Flat PKR"),
    PERCENT("Percent %")
}

enum class ExpenseCategory(val label: String) {
    RENT("Rent"),
    ELECTRICITY("Electricity"),
    SALARIES("Salaries"),
    TRANSPORT("Transport"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

@Keep
@IgnoreExtraProperties
data class ProductVariant(
    @DocumentId val id: String = "",
    val productId: String = "",
    val sku: String = "",
    val barcode: String = "",
    val size: String = "",
    val color: String = "",
    val sellingPricePaisa: Long = 0L,
    val stockQuantity: Long = 0L,
    val lowStockThreshold: Long = 5L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ExpenseRecord(
    @DocumentId val id: String = "",
    val category: String = ExpenseCategory.OTHER.name,
    val description: String = "",
    val amountPaisa: Long = 0L,
    val recordedBy: String = "",
    val expenseDate: String = "",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationRecord(
    @DocumentId val id: String = "",
    val recipientUserId: String = "",
    val title: String = "",
    val body: String = "",
    val type: String = "INFO",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerLedgerEntry(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val entryType: String = "INVOICE", // INVOICE, PAYMENT, ADJUSTMENT, REFUND
    val amountPaisa: Long = 0L,
    val balanceAfterPaisa: Long = 0L,
    val referenceId: String = "",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderItemRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val productId: String = "",
    val variantId: String = "",
    val productName: String = "",
    val unitPricePaisa: Long = 0L,
    val costPriceSnapshotPaisa: Long = 0L,
    val quantity: Long = 0L,
    val taxRateBps: Long = 0L,
    val lineTotalPaisa: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderStatusEvent(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val fromStatus: String = "",
    val toStatus: String = "",
    val actorId: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShopSettings(
    @DocumentId val id: String = "",
    val shopName: String = "Malik Zidii",
    val address: String = "",
    val phone: String = "",
    val openingHours: String = "10:00 AM - 9:00 PM",
    val currency: String = "PKR",
    val taxRateBps: Long = 0L,
    val deliveryFeePaisa: Long = 0L,
    val freeDeliveryAbovePaisa: Long = 0L,
    val supportPhone: String = "",
    val supportWhatsApp: String = "",
    val paymentInstructionsBank: String = "",
    val paymentInstructionsJazzCash: String = "",
    val paymentInstructionsEasypaisa: String = "",
    val stockPolicy: String = "ON_CONFIRM", // ON_CONFIRM or ON_SUBMIT
    val enabledOnlinePaymentMethods: List<String> = listOf(
        "COD",
        "CASH",
        "BANK_TRANSFER",
        "JAZZCASH",
        "EASYPAISA"
    ),
    val receiptFooter: String = "Thank you for shopping at Malik Zidii",
    val allowNegativeStock: Boolean = false,
    val maxSellerDiscountPercent: Long = 10L,
    val requireCustomerOnCredit: Boolean = true,
    val printerWidthMm: Long = 58L,
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SalesBucket(
    val label: String,
    val revenuePaisa: Long,
    val orderCount: Int
)

data class TopProductStat(
    val productId: String,
    val productName: String,
    val unitsSold: Long,
    val revenuePaisa: Long,
    val costPaisa: Long
)

data class SellerPerformanceStat(
    val sellerId: String,
    val sellerName: String,
    val orderCount: Int,
    val revenuePaisa: Long,
    val statusLabel: String
)

data class PaymentMethodSummary(
    val method: String,
    val totalPaisa: Long,
    val count: Int
)

data class DashboardMetrics(
    val totalRevenuePaisa: Long = 0L,
    val todaySalesPaisa: Long = 0L,
    val totalOrders: Int = 0,
    val todayOrders: Int = 0,
    val pendingOrders: Int = 0,
    val completedOrders: Int = 0,
    val pendingPaymentsCount: Int = 0,
    val pendingPaymentsPaisa: Long = 0L,
    val totalProducts: Int = 0,
    val activeProducts: Int = 0,
    val lowStockProducts: Int = 0,
    val totalSellers: Int = 0,
    val activeSellers: Int = 0,
    val inactiveSellers: Int = 0,
    val totalCustomers: Int = 0,
    val newCustomers: Int = 0,
    val activeCustomers: Int = 0,
    val totalExpensesPaisa: Long = 0L,
    val totalDiscountsPaisa: Long = 0L,
    val totalReturnsPaisa: Long = 0L,
    val totalOutstandingPaisa: Long = 0L,
    val grossProfitPaisa: Long = 0L,
    val netProfitPaisa: Long = 0L,
    val inventoryValuationPaisa: Long = 0L,
    val dailyBuckets: List<SalesBucket> = emptyList(),
    val weeklyBuckets: List<SalesBucket> = emptyList(),
    val monthlyBuckets: List<SalesBucket> = emptyList(),
    val topProducts: List<TopProductStat> = emptyList(),
    val topSellers: List<SellerPerformanceStat> = emptyList(),
    val paymentSummaries: List<PaymentMethodSummary> = emptyList()
)
