package com.example.domain.usecases

import com.example.domain.models.CartItem

data class TotalsBreakdown(
    val subtotalPaisa: Long,
    val taxPaisa: Long,
    val discountPaisa: Long,
    val totalPaisa: Long
)

object PricingCalculator {
    fun calculateTotals(
        items: List<CartItem>,
        discountPaisa: Long = 0L
    ): TotalsBreakdown {
        val subtotal = items.sumOf { it.lineSubtotalPaisa }
        val tax = items.sumOf { it.lineTaxPaisa }
        val safeDiscount = discountPaisa.coerceIn(0L, subtotal + tax)
        val total = (subtotal + tax - safeDiscount).coerceAtLeast(0L)
        return TotalsBreakdown(
            subtotalPaisa = subtotal,
            taxPaisa = tax,
            discountPaisa = safeDiscount,
            totalPaisa = total
        )
    }

    fun calculateInventoryDelta(
        currentStock: Long,
        delta: Long
    ): InventoryAdjustmentResult {
        val nextStock = currentStock + delta
        return InventoryAdjustmentResult(
            previousStock = currentStock,
            delta = delta,
            resultingStock = nextStock,
            requiresReviewFlag = nextStock < 0L
        )
    }
}

data class InventoryAdjustmentResult(
    val previousStock: Long,
    val delta: Long,
    val resultingStock: Long,
    val requiresReviewFlag: Boolean
)
