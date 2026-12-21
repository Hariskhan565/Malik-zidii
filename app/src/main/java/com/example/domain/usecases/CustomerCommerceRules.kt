package com.example.domain.usecases

import com.example.domain.models.CartItem
import com.example.domain.models.CheckoutFormState
import com.example.domain.models.CustomerCartTotals
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethod
import com.example.domain.models.ShopSettings

object CustomerCommerceRules {
    fun calculateCartTotals(
        items: List<CartItem>,
        settings: ShopSettings,
        discountPaisa: Long = 0L
    ): CustomerCartTotals {
        if (items.isEmpty()) return CustomerCartTotals()
        val subtotal = items.sumOf { it.lineSubtotalPaisa }
        val itemTax = items.sumOf { it.lineTaxPaisa }
        val shopTax = if (itemTax == 0L && settings.taxRateBps > 0L) {
            (subtotal * settings.taxRateBps) / 10_000L
        } else {
            itemTax
        }
        val clampedDiscount = discountPaisa.coerceIn(0L, subtotal + shopTax)
        val afterDiscount = (subtotal + shopTax - clampedDiscount).coerceAtLeast(0L)
        val deliveryFee = when {
            settings.deliveryFeePaisa <= 0L -> 0L
            settings.freeDeliveryAbovePaisa > 0L && afterDiscount >= settings.freeDeliveryAbovePaisa -> 0L
            else -> settings.deliveryFeePaisa
        }
        return CustomerCartTotals(
            subtotalPaisa = subtotal,
            discountPaisa = clampedDiscount,
            taxPaisa = shopTax,
            deliveryFeePaisa = deliveryFee,
            totalPaisa = afterDiscount + deliveryFee
        )
    }

    fun isManualDigitalPayment(method: PaymentMethod): Boolean = when (method) {
        PaymentMethod.BANK_TRANSFER,
        PaymentMethod.JAZZCASH,
        PaymentMethod.EASYPAISA,
        PaymentMethod.CHEQUE,
        PaymentMethod.OTHER -> true
        PaymentMethod.COD,
        PaymentMethod.CASH,
        PaymentMethod.CARD -> false
    }

    fun initialPaymentStatusForMethod(method: PaymentMethod): String =
        if (isManualDigitalPayment(method)) "PENDING_VERIFICATION" else "UNPAID"

    fun paymentInstructionsFor(method: PaymentMethod, settings: ShopSettings): String = when (method) {
        PaymentMethod.BANK_TRANSFER -> settings.paymentInstructionsBank.ifBlank {
            "Transfer to the shop bank account provided by Malik Zidii and enter your transaction reference below."
        }
        PaymentMethod.JAZZCASH -> settings.paymentInstructionsJazzCash.ifBlank {
            "Send payment via JazzCash to the shop number provided by Malik Zidii and enter your TID below."
        }
        PaymentMethod.EASYPAISA -> settings.paymentInstructionsEasypaisa.ifBlank {
            "Send payment via Easypaisa to the shop number provided by Malik Zidii and enter your TID below."
        }
        PaymentMethod.CHEQUE -> "Cheque payments are held as Pending Verification until cleared by Admin."
        PaymentMethod.COD -> "Pay cash when your order arrives at your delivery address."
        PaymentMethod.CASH -> "Pay cash upon pickup at the Malik Zidii shop counter."
        PaymentMethod.CARD -> "Pay by card at the shop counter."
        PaymentMethod.OTHER -> "Follow shop instructions and enter your payment reference for Admin verification."
    }

    fun validateCheckoutForm(
        form: CheckoutFormState,
        items: List<CartItem>
    ): Result<Unit> {
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Your cart is empty."))
        }
        if (form.customerName.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Please enter recipient full name."))
        }
        if (form.customerPhone.trim().length < 7) {
            return Result.failure(IllegalArgumentException("Please enter a valid contact phone number."))
        }
        val needsDeliveryAddress = form.paymentMethod != PaymentMethod.CASH
        if (needsDeliveryAddress && form.deliveryAddress.trim().length < 5) {
            return Result.failure(IllegalArgumentException("Please enter a complete delivery address."))
        }
        if (needsDeliveryAddress && form.deliveryCity.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your city."))
        }
        if (isManualDigitalPayment(form.paymentMethod) && form.paymentReference.trim().isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Enter your ${form.paymentMethod.label} transaction reference for verification.")
            )
        }
        val outOfStock = items.firstOrNull { !it.product.active || it.product.stockQuantity < it.quantity }
        if (outOfStock != null) {
            return Result.failure(
                IllegalStateException("${outOfStock.product.name} has only ${outOfStock.product.stockQuantity} available.")
            )
        }
        return Result.success(Unit)
    }

    fun shouldDeductStockOnTransition(
        targetStatus: OrderStatus,
        alreadyDeducted: Boolean
    ): Boolean = !alreadyDeducted && (
        targetStatus == OrderStatus.CONFIRMED ||
            targetStatus == OrderStatus.PROCESSING ||
            targetStatus == OrderStatus.READY ||
            targetStatus == OrderStatus.OUT_FOR_DELIVERY ||
            targetStatus == OrderStatus.COMPLETED
        )

    fun shouldRestoreStockOnCancelOrReturn(
        targetStatus: OrderStatus,
        alreadyDeducted: Boolean
    ): Boolean = alreadyDeducted && (
        targetStatus == OrderStatus.CANCELLED || targetStatus == OrderStatus.RETURNED
        )

    fun buildWhatsAppUrl(phoneRaw: String, message: String = "Assalam o Alaikum Malik Zidii, I need help with an order."): String? {
        val digits = phoneRaw.filter { it.isDigit() }
        if (digits.length < 7) return null
        val encoded = message.replace(" ", "%20")
        return "https://wa.me/$digits?text=$encoded"
    }

    fun encodeCartItems(items: List<CartItem>): String {
        return items.joinToString(separator = ";;") { item ->
            listOf(
                item.product.id,
                item.quantity.toString(),
                item.selectedSize.orEmpty(),
                item.selectedColor.orEmpty()
            ).joinToString(separator = "|")
        }
    }

    fun decodeCartEntries(raw: String): List<QuadrupleCartEntry> {
        if (raw.isBlank() || raw == "[]") return emptyList()
        return raw.split(";;").mapNotNull { token ->
            val parts = token.split("|")
            if (parts.size < 2) return@mapNotNull null
            val qty = parts[1].toIntOrNull() ?: return@mapNotNull null
            if (parts[0].isBlank() || qty <= 0) return@mapNotNull null
            QuadrupleCartEntry(
                productId = parts[0],
                quantity = qty,
                size = parts.getOrNull(2)?.takeIf { it.isNotBlank() },
                color = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
            )
        }
    }

    data class QuadrupleCartEntry(
        val productId: String,
        val quantity: Int,
        val size: String?,
        val color: String?
    )
}
