package com.example.core.printing

import com.example.core.common.MoneyFormatter
import com.example.domain.models.CartItem
import com.example.domain.usecases.PricingCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReceiptFormatter {
    fun buildPlainTextReceipt(
        shopName: String,
        invoiceNumber: String,
        channel: String,
        paymentMethod: String,
        items: List<CartItem>,
        discountPaisa: Long = 0L,
        footer: String = "Thank you for shopping at Malik Zidii",
        paperWidthChars: Int = 32,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val divider = "-".repeat(paperWidthChars)
        val totals = PricingCalculator.calculateTotals(items, discountPaisa)
        val dateText = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US).format(Date(timestampMillis))

        return buildString {
            appendLine(shopName.uppercase(Locale.US))
            appendLine("Invoice: $invoiceNumber")
            appendLine("Date: $dateText")
            appendLine("Channel: $channel | Paid: $paymentMethod")
            appendLine(divider)
            items.forEach { item ->
                appendLine("${item.product.name} x${item.quantity}")
                appendLine("  ${MoneyFormatter.formatPaisa(item.lineSubtotalPaisa)}")
            }
            appendLine(divider)
            appendLine("Subtotal: ${MoneyFormatter.formatPaisa(totals.subtotalPaisa)}")
            if (totals.taxPaisa > 0L) {
                appendLine("Tax: ${MoneyFormatter.formatPaisa(totals.taxPaisa)}")
            }
            if (totals.discountPaisa > 0L) {
                appendLine("Discount: -${MoneyFormatter.formatPaisa(totals.discountPaisa)}")
            }
            appendLine("TOTAL: ${MoneyFormatter.formatPaisa(totals.totalPaisa)}")
            appendLine(divider)
            appendLine(footer)
        }
    }
}
