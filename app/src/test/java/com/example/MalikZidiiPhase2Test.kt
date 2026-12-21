package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.core.printing.PdfExporter
import com.example.core.security.RbacPolicy
import com.example.domain.models.AccountStatus
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.DiscountType
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.PaymentRecord
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.models.SellerProfile
import com.example.domain.models.ShopSettings
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
import com.example.domain.models.UserSession
import com.example.domain.usecases.AnalyticsEngine
import com.example.domain.usecases.BusinessRules
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MalikZidiiPhase2Test {

    @Test
    fun discountCalculation_flatAndPercentAndClamping() {
        assertEquals(0L, BusinessRules.computeDiscountPaisa(100_000L, DiscountType.NONE, 50.0))
        assertEquals(25_000L, BusinessRules.computeDiscountPaisa(100_000L, DiscountType.FLAT, 250.0))
        assertEquals(100_000L, BusinessRules.computeDiscountPaisa(100_000L, DiscountType.FLAT, 9999.0))
        assertEquals(15_000L, BusinessRules.computeDiscountPaisa(100_000L, DiscountType.PERCENT, 15.0))
        assertEquals(100_000L, BusinessRules.computeDiscountPaisa(100_000L, DiscountType.PERCENT, 150.0))
    }

    @Test
    fun creditSaleValidation_enforcesCustomerWhenBalanceDue() {
        val walkInPartial = BusinessRules.calculatePosCheckout(
            subtotalPaisa = 100_000L,
            taxPaisa = 0L,
            discountType = DiscountType.NONE,
            discountInput = 0.0,
            amountPaidInputPaisa = 50_000L,
            isWalkInCustomer = true,
            requireCustomerOnCredit = true
        )
        assertTrue(walkInPartial.isFailure)

        val walkInFull = BusinessRules.calculatePosCheckout(
            subtotalPaisa = 100_000L,
            taxPaisa = 0L,
            discountType = DiscountType.FLAT,
            discountInput = 100.0,
            amountPaidInputPaisa = 90_000L,
            isWalkInCustomer = true,
            requireCustomerOnCredit = true
        )
        assertTrue(walkInFull.isSuccess)
        assertEquals(0L, walkInFull.getOrThrow().balanceDuePaisa)
        assertEquals("PAID", walkInFull.getOrThrow().paymentStatus)

        val customerCredit = BusinessRules.calculatePosCheckout(
            subtotalPaisa = 100_000L,
            taxPaisa = 10_000L,
            discountType = DiscountType.PERCENT,
            discountInput = 10.0,
            amountPaidInputPaisa = 40_000L,
            isWalkInCustomer = false,
            requireCustomerOnCredit = true
        )
        assertTrue(customerCredit.isSuccess)
        val calc = customerCredit.getOrThrow()
        assertEquals(11_000L, calc.discountPaisa)
        assertEquals(99_000L, calc.totalPaisa)
        assertEquals(59_000L, calc.balanceDuePaisa)
        assertEquals("PARTIAL", calc.paymentStatus)
    }

    @Test
    fun negativeStockGuard_blocksByDefaultAndAllowsWhenEnabled() {
        val blocked = BusinessRules.validateStockDeduction(currentStock = 2L, deductQty = 5L, allowNegativeStock = false)
        assertTrue(blocked.isFailure)

        val allowed = BusinessRules.validateStockDeduction(currentStock = 2L, deductQty = 5L, allowNegativeStock = true)
        assertTrue(allowed.isSuccess)
        assertEquals(-3L, allowed.getOrThrow())
    }

    @Test
    fun analyticsEngine_reconcilesProfitUsingSavedCostSnapshots() {
        val now = System.currentTimeMillis()
        val nowTs = Timestamp(Date(now - 60_000L))
        val oldTs = Timestamp(Date(now - 45L * 86_400_000L))

        val orders = listOf(
            OrderRecord(
                id = "ord_1",
                customerId = "cust_1",
                sellerId = "sell_1",
                status = "COMPLETED",
                paymentStatus = "PARTIAL",
                subtotalPaisa = 400_000L,
                discountPaisa = 20_000L,
                totalPaisa = 380_000L,
                amountPaidPaisa = 200_000L,
                balanceDuePaisa = 180_000L,
                createdAt = nowTs
            ),
            OrderRecord(
                id = "ord_ret",
                customerId = "cust_1",
                sellerId = "sell_1",
                status = "RETURNED",
                paymentStatus = "REFUNDED",
                totalPaisa = 50_000L,
                createdAt = nowTs
            ),
            OrderRecord(
                id = "ord_old",
                customerId = "cust_1",
                sellerId = "sell_1",
                status = "COMPLETED",
                totalPaisa = 999_000L,
                createdAt = oldTs
            )
        )
        // Saved cost snapshot = 120,000 x 2 = 240,000 (ignores newer pricingMap cost = 190,000)
        val items = listOf(
            OrderItemRecord(
                id = "i1",
                orderId = "ord_1",
                productId = "p1",
                productName = "Kurta",
                unitPricePaisa = 200_000L,
                costPriceSnapshotPaisa = 120_000L,
                quantity = 2L,
                lineTotalPaisa = 400_000L
            )
        )
        val products = listOf(
            Product(id = "p1", name = "Kurta", sellingPricePaisa = 200_000L, stockQuantity = 3L, lowStockThreshold = 5L, active = true)
        )
        val pricing = mapOf("p1" to ProductPricing(productId = "p1", costPricePaisa = 190_000L))
        val payments = listOf(
            PaymentRecord(id = "pay1", orderId = "ord_1", amountPaisa = 150_000L, method = "CASH", createdAt = nowTs),
            PaymentRecord(id = "pay2", orderId = "ord_1", amountPaisa = 50_000L, method = "JAZZCASH", createdAt = nowTs)
        )
        val expenses = listOf(
            ExpenseRecord(id = "exp1", category = "RENT", description = "Shop rent", amountPaisa = 30_000L, createdAt = nowTs)
        )
        val users = listOf(
            UserRecord(userId = "sell_1", name = "Ali", role = "SELLER", accountStatus = "ACTIVE", createdAt = nowTs),
            UserRecord(userId = "cust_1", name = "Sara", role = "CUSTOMER", accountStatus = "ACTIVE", createdAt = nowTs)
        )
        val sessions = listOf(
            UserSession(
                id = "s1",
                userId = "sell_1",
                sessionStatus = "ACTIVE",
                expiresAt = Timestamp(Date(now + 120_000L))
            )
        )

        val metrics = AnalyticsEngine.computeMetrics(
            filter = DateRangeFilter.MONTH,
            orders = orders,
            orderItems = items,
            products = products,
            pricingMap = pricing,
            users = users,
            sellers = listOf(SellerProfile(userId = "sell_1", displayName = "Ali")),
            payments = payments,
            expenses = expenses,
            sessions = sessions,
            nowMillis = now
        )

        assertEquals(380_000L, metrics.totalRevenuePaisa)
        assertEquals(20_000L, metrics.totalDiscountsPaisa)
        assertEquals(50_000L, metrics.totalReturnsPaisa)
        assertEquals(180_000L, metrics.totalOutstandingPaisa)
        // RETURNED orders are already excluded from totalRevenuePaisa, so do not double-subtract returns.
        // Gross = 380,000 (non-returned revenue) - 240,000 (snapshot cost) = 140,000
        assertEquals(140_000L, metrics.grossProfitPaisa)
        // Net = 140,000 - 30,000 (expense) = 110,000
        assertEquals(110_000L, metrics.netProfitPaisa)
        assertEquals(570_000L, metrics.inventoryValuationPaisa) // 3 * 190,000
        assertEquals(1, metrics.lowStockProducts)
        assertEquals(2, metrics.paymentSummaries.size)
        assertEquals("CASH", metrics.paymentSummaries.first().method)
        assertEquals("Active recently", metrics.topSellers.first().statusLabel)
    }

    @Test
    fun presenceLabels_accurateForActiveOfflineAndDeactivated() {
        val now = System.currentTimeMillis()
        val activeSession = UserSession(
            userId = "u1",
            sessionStatus = "ACTIVE",
            expiresAt = Timestamp(Date(now + 60_000L))
        )
        val expiredSession = UserSession(
            userId = "u2",
            sessionStatus = "ACTIVE",
            expiresAt = Timestamp(Date(now - 60_000L))
        )

        assertEquals("Active recently", BusinessRules.sellerPresenceLabel("u1", AccountStatus.ACTIVE, listOf(activeSession), now))
        assertEquals("Offline", BusinessRules.sellerPresenceLabel("u2", AccountStatus.ACTIVE, listOf(expiredSession), now))
        assertEquals("Deactivated", BusinessRules.sellerPresenceLabel("u1", AccountStatus.DEACTIVATED, listOf(activeSession), now))
    }

    @Test
    fun rbacPolicy_restrictsAdminActionsFromSellerAndCustomer() {
        assertTrue(RbacPolicy.canManageSettings(UserRole.ADMIN))
        assertFalse(RbacPolicy.canManageSettings(UserRole.SELLER))
        assertFalse(RbacPolicy.canManageSettings(UserRole.CUSTOMER))
        assertFalse(RbacPolicy.canManageExpenses(UserRole.SELLER))
        assertFalse(RbacPolicy.canViewCostPrices(UserRole.CUSTOMER))
        assertTrue(RbacPolicy.canViewCostPrices(UserRole.SELLER))
    }

    @Test
    fun dailyClosingReportLines_includeRealReconciliationFigures() {
        val now = System.currentTimeMillis()
        val nowTs = Timestamp(Date(now - 10_000L))
        val metrics = AnalyticsEngine.computeMetrics(
            filter = DateRangeFilter.TODAY,
            orders = listOf(
                OrderRecord(
                    id = "o1",
                    status = "COMPLETED",
                    totalPaisa = 250_000L,
                    discountPaisa = 10_000L,
                    balanceDuePaisa = 50_000L,
                    createdAt = nowTs
                )
            ),
            orderItems = listOf(
                OrderItemRecord(
                    id = "i1",
                    orderId = "o1",
                    productId = "p1",
                    productName = "Shawl",
                    unitPricePaisa = 260_000L,
                    costPriceSnapshotPaisa = 150_000L,
                    quantity = 1L,
                    lineTotalPaisa = 260_000L
                )
            ),
            products = emptyList(),
            pricingMap = emptyMap(),
            users = emptyList(),
            sellers = emptyList(),
            payments = listOf(
                PaymentRecord(id = "pay1", orderId = "o1", amountPaisa = 200_000L, method = "EASYPAISA", createdAt = nowTs)
            ),
            expenses = listOf(
                ExpenseRecord(id = "e1", category = "ELECTRICITY", description = "Bill", amountPaisa = 20_000L, createdAt = nowTs)
            ),
            sessions = emptyList(),
            nowMillis = now
        )

        val lines = PdfExporter.buildDailyClosingLines(
            settings = ShopSettings(shopName = "Malik Zidii Flagship", receiptFooter = "Thank you!"),
            metrics = metrics,
            filterLabel = "Today",
            generatedAtMillis = now
        )
        val joined = lines.joinToString("\n")
        assertTrue(joined.contains("Malik Zidii Flagship"))
        assertTrue(joined.contains("Total Revenue: PKR 2,500"))
        assertTrue(joined.contains("Discounts Applied: PKR 100"))
        assertTrue(joined.contains("Gross Profit: PKR 1,000"))
        assertTrue(joined.contains("Net Profit: PKR 800"))
        assertTrue(joined.contains("EASYPAISA: PKR 2,000 (1 payments)"))
        assertTrue(joined.contains("Thank you!"))

        // Verify PdfExporter handles Robolectric gracefully (native Skia PdfDocument is absent on JVM).
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val result = PdfExporter.exportInvoicePdf(context, "MZ-1001", lines)
        assertTrue(result.isSuccess || result.exceptionOrNull() is IllegalStateException)
    }
}
