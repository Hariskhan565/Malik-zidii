package com.example.domain.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CustomerOrderFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled")
}

enum class ProductSortOption(val label: String) {
    FEATURED("Featured"),
    PRICE_LOW("Price: Low"),
    PRICE_HIGH("Price: High"),
    NAME("A–Z")
}

@Keep
@IgnoreExtraProperties
data class SavedAddress(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val label: String = "Home",
    val recipientName: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val isDefault: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FavoriteItem(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val productId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportRequest(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "OPEN", // OPEN, IN_PROGRESS, RESOLVED
    val adminReply: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerCartDoc(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val itemsJson: String = "[]",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CustomerCartTotals(
    val subtotalPaisa: Long = 0L,
    val discountPaisa: Long = 0L,
    val taxPaisa: Long = 0L,
    val deliveryFeePaisa: Long = 0L,
    val totalPaisa: Long = 0L
)

data class CheckoutFormState(
    val customerName: String = "",
    val customerPhone: String = "",
    val deliveryAddress: String = "",
    val deliveryCity: String = "",
    val deliveryNotes: String = "",
    val paymentMethod: PaymentMethod = PaymentMethod.COD,
    val paymentReference: String = "",
    val paymentProofNote: String = ""
)
