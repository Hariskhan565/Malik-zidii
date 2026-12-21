package com.example.domain.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    ADMIN,
    SELLER,
    CUSTOMER;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOMER
    }
}

enum class AccountStatus {
    ACTIVE,
    DEACTIVATED;

    companion object {
        fun fromRaw(raw: String?): AccountStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

enum class EmploymentStatus {
    ACTIVE,
    SUSPENDED,
    TERMINATED;

    companion object {
        fun fromRaw(raw: String?): EmploymentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

enum class Permission(val label: String) {
    VIEW_PRODUCTS("View Products"),
    PROCESS_SALES("Process POS Sales"),
    MANAGE_ASSIGNED_ORDERS("Manage Orders"),
    UPDATE_STOCK("Update Stock"),
    RECORD_PAYMENTS("Record Payments"),
    VIEW_CUSTOMERS("View Customers"),
    VIEW_PERSONAL_REPORTS("Personal Sales Stats")
}

enum class OrderChannel { POS, ONLINE }
enum class OrderStatus {
    PENDING, CONFIRMED, PROCESSING, READY, OUT_FOR_DELIVERY, COMPLETED, CANCELLED, RETURNED;
    companion object {
        fun fromRaw(raw: String?): OrderStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class PaymentStatus {
    UNPAID, PARTIAL, PAID, PENDING_VERIFICATION, REJECTED, REFUNDED;
    companion object {
        fun fromRaw(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNPAID
    }
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    COD("Cash on Delivery"),
    CARD("Card"),
    BANK_TRANSFER("Bank Transfer"),
    JAZZCASH("JazzCash"),
    EASYPAISA("Easypaisa"),
    CHEQUE("Cheque"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CASH
    }
}

enum class InventoryReason { SALE, RESTOCK, ADJUSTMENT, STOCK_OUT, RETURN, DAMAGE, LOST, OPENING }
enum class SessionStatus { ACTIVE, REVOKED }

@Keep
@IgnoreExtraProperties
data class UserRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = UserRole.CUSTOMER.name,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
    val parsedStatus: AccountStatus get() = AccountStatus.fromRaw(accountStatus)
}

@Keep
@IgnoreExtraProperties
data class ShopConfig(
    @DocumentId val id: String = "",
    val shopName: String = "Malik Zidii",
    val currency: String = "PKR",
    val address: String = "",
    val phone: String = "",
    val ownerUid: String = "",
    val initialized: Boolean = false,
    val taxRateBps: Long = 0L,
    val receiptFooter: String = "Thank you for shopping at Malik Zidii",
    val openingHours: String = "10:00 AM - 9:00 PM",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Category(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val sortOrder: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val categoryId: String = "",
    val sku: String = "",
    val barcode: String = "",
    val sellingPricePaisa: Long = 0L,
    val stockQuantity: Long = 0L,
    val unit: String = "pcs",
    val sizes: List<String> = emptyList(),
    val colors: List<String> = emptyList(),
    val imageUrls: List<String> = emptyList(),
    val lowStockThreshold: Long = 5L,
    val taxRateBps: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val needsRestock: Boolean get() = stockQuantity <= lowStockThreshold
}

@Keep
@IgnoreExtraProperties
data class ProductPricing(
    @DocumentId val id: String = "",
    val productId: String = "",
    val costPricePaisa: Long = 0L,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SellerProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val permissions: List<String> = emptyList(),
    val employmentStatus: String = EmploymentStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val sellerId: String = "",
    val assignedSellerId: String = "",
    val orderNumber: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val deliveryAddress: String = "",
    val deliveryCity: String = "",
    val deliveryNotes: String = "",
    val deliveryFeePaisa: Long = 0L,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val paymentReference: String = "",
    val paymentProofNote: String = "",
    val cancellationReason: String = "",
    val stockDeducted: Boolean = false,
    val channel: String = OrderChannel.ONLINE.name,
    val status: String = OrderStatus.PENDING.name,
    val paymentStatus: String = PaymentStatus.UNPAID.name,
    val subtotalPaisa: Long = 0L,
    val taxPaisa: Long = 0L,
    val discountPaisa: Long = 0L,
    val discountType: String = "NONE",
    val totalPaisa: Long = 0L,
    val amountPaidPaisa: Long = 0L,
    val balanceDuePaisa: Long = 0L,
    val notes: String = "",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val appVersion: String = "",
    val sessionStatus: String = SessionStatus.ACTIVE.name,
    @ServerTimestamp val startedAt: Timestamp? = null,
    @ServerTimestamp val lastHeartbeatAt: Timestamp? = null,
    val expiresAt: Timestamp? = null
) {
    fun appearsOnline(nowMillis: Long): Boolean {
        if (sessionStatus != SessionStatus.ACTIVE.name) return false
        val exp = expiresAt?.toDate()?.time ?: return false
        return exp > nowMillis
    }
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actorId: String = "",
    val action: String = "",
    val targetPath: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InventoryMovement(
    @DocumentId val id: String = "",
    val productId: String = "",
    val variantId: String = "",
    val delta: Long = 0L,
    val reason: String = InventoryReason.ADJUSTMENT.name,
    val referenceId: String = "",
    val actorId: String = "",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val invoiceId: String = "",
    val customerId: String = "",
    val recordedBy: String = "",
    val amountPaisa: Long = 0L,
    val method: String = PaymentMethod.CASH.name,
    val reference: String = "",
    val proofNote: String = "",
    val status: String = "VERIFIED",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InvoiceRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val sellerId: String = "",
    val invoiceNumber: String = "",
    val subtotalPaisa: Long = 0L,
    val taxPaisa: Long = 0L,
    val discountPaisa: Long = 0L,
    val totalPaisa: Long = 0L,
    val status: String = "ISSUED",
    val operationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class CartItem(
    val product: Product,
    val quantity: Int,
    val selectedSize: String? = null,
    val selectedColor: String? = null
) {
    val lineSubtotalPaisa: Long get() = product.sellingPricePaisa * quantity
    val lineTaxPaisa: Long get() = (lineSubtotalPaisa * product.taxRateBps) / 10_000L
}
