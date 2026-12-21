package com.example

import com.example.core.common.MoneyFormatter
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.DiscountType
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentRecord
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.usecases.AnalyticsEngine
import com.example.domain.usecases.BusinessRules
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class MalikZidiiUpgradeTest {

    @Test
    fun moneyFormatter_parsesExactRupeesAndBpsWithoutFloatDrift() {
        // Previously 17.99 * 100.0 truncated to 1798 bps in binary floating-point
        assertEquals(1799L, MoneyFormatter.parsePercentToBps("17.99"))
        assertEquals(1799L, MoneyFormatter.parsePercentToBps("17.99%"))
        assertEquals(0L, MoneyFormatter.parsePercentToBps("0"))
        assertEquals(10000L, MoneyFormatter.parsePercentToBps("100"))
        assertNull(MoneyFormatter.parsePercentToBps("100.01"))
        assertNull(MoneyFormatter.parsePercentToBps("-1"))

        assertEquals(12550L, MoneyFormatter.parseRupeesToPaisa("125.50"))
        assertEquals(12556L, MoneyFormatter.parseRupeesToPaisa("125.555")) // HALF_UP
        assertEquals(100000L, MoneyFormatter.parseRupeesToPaisa("1,000"))
        assertNull(MoneyFormatter.parseRupeesToPaisa("-5"))

        assertEquals("125", MoneyFormatter.formatPaisaPlain(12500L))
        assertEquals("125.50", MoneyFormatter.formatPaisaPlain(12550L))
        assertEquals("17.99", MoneyFormatter.formatBpsPlain(1799L))
        assertEquals("18", MoneyFormatter.formatBpsPlain(1800L))
    }

    @Test
    fun businessRules_bigDecimalDiscountsAreExactIntegerPaisa() {
        // 17.99% of PKR 1,000.00 (100,000 paisa) = 17,990 paisa exact
        val pctDisc = BusinessRules.computeDiscountPaisa(
            subtotalPlusTaxPaisa = 100_000L,
            discountType = DiscountType.PERCENT,
            rawValue = BigDecimal("17.99")
        )
        assertEquals(17_990L, pctDisc)

        // Flat PKR 19.99 = 1,999 paisa exact (never 1998)
        val flatDisc = BusinessRules.computeDiscountPaisa(
            subtotalPlusTaxPaisa = 50_000L,
            discountType = DiscountType.FLAT,
            rawValue = BigDecimal("19.99")
        )
        assertEquals(1_999L, flatDisc)

        // Capped at subtotal + tax
        val cappedDisc = BusinessRules.computeDiscountPaisa(
            subtotalPlusTaxPaisa = 10_000L,
            discountType = DiscountType.FLAT,
            rawValue = BigDecimal("500")
        )
        assertEquals(10_000L, cappedDisc)
    }

    @Test
    fun analyticsEngine_doesNotDoubleSubtractReturnsFromGrossProfit_andTracksPendingPayments() {
        val now = System.currentTimeMillis()
        val nowTs = Timestamp(Date(now))
        val saleOrder = OrderRecord(
            id = "ord_sale",
            orderNumber = "MZ-100001",
            status = OrderStatus.COMPLETED.name,
            totalPaisa = 100_000L, // PKR 1,000
            createdAt = nowTs
        )
        val returnedOrder = OrderRecord(
            id = "ord_ret",
            orderNumber = "MZ-100002",
            status = "RETURNED",
            totalPaisa = 40_000L, // PKR 400 (excluded from revenue)
            createdAt = nowTs
        )
        val items = listOf(
            OrderItemRecord(
                orderId = "ord_sale",
                productId = "p1",
                productName = "Kurta",
                unitPricePaisa = 100_000L,
                costPriceSnapshotPaisa = 60_000L, // PKR 600 cost
                quantity = 1L,
                lineTotalPaisa = 100_000L
            )
        )
        val payments = listOf(
            PaymentRecord(id = "pay1", orderId = "ord_sale", amountPaisa = 100_000L, method = "CASH", status = "VERIFIED", createdAt = nowTs),
            PaymentRecord(id = "pay2", orderId = "ord_pend", amountPaisa = 25_000L, method = "JAZZCASH", status = "PENDING", createdAt = nowTs)
        )
        val expenses = listOf(
            ExpenseRecord(id = "e1", category = "RENT", description = "Utilities", amountPaisa = 10_000L, createdAt = nowTs)
        )

        val metrics = AnalyticsEngine.computeMetrics(
            filter = DateRangeFilter.TODAY,
            orders = listOf(saleOrder, returnedOrder),
            orderItems = items,
            products = listOf(Product(id = "p1", name = "Kurta", sellingPricePaisa = 100_000L, stockQuantity = 5L, active = true)),
            pricingMap = mapOf("p1" to ProductPricing(productId = "p1", costPricePaisa = 60_000L)),
            users = emptyList(),
            sellers = emptyList(),
            payments = payments,
            expenses = expenses,
            sessions = emptyList(),
            nowMillis = now
        )

        assertEquals(100_000L, metrics.totalRevenuePaisa)
        assertEquals(40_000L, metrics.totalReturnsPaisa)
        // Gross profit must be 100,000 - 60,000 = 40,000 (NOT 0 from double-subtracting 40,000 returns!)
        assertEquals(40_000L, metrics.grossProfitPaisa)
        assertEquals(30_000L, metrics.netProfitPaisa)
        assertEquals(2, metrics.todayOrders)
        assertEquals(1, metrics.pendingPaymentsCount)
        assertEquals(25_000L, metrics.pendingPaymentsPaisa)
        assertTrue(metrics.dailyBuckets.isNotEmpty())
    }
}
