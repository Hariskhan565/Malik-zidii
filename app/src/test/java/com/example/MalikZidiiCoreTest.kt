package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.MoneyFormatter
import com.example.core.database.CachedProductEntity
import com.example.core.database.MalikZidiiDatabase
import com.example.core.database.OutboxOperationEntity
import com.example.core.printing.ReceiptFormatter
import com.example.core.security.RbacPolicy
import com.example.domain.models.CartItem
import com.example.domain.models.Permission
import com.example.domain.models.Product
import com.example.domain.models.SessionStatus
import com.example.domain.models.UserRole
import com.example.domain.models.UserSession
import com.example.domain.usecases.PricingCalculator
import com.google.firebase.Timestamp
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MalikZidiiCoreTest {

    private lateinit var db: MalikZidiiDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, MalikZidiiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `money formatter handles integer paisa accurately`() {
        assertEquals("PKR 3,500", MoneyFormatter.formatPaisa(350_000L))
        assertEquals("PKR 1,250.50", MoneyFormatter.formatPaisa(125_050L))
        assertEquals(249_900L, MoneyFormatter.parseRupeesToPaisa("2,499"))
        assertEquals(10_525L, MoneyFormatter.parseRupeesToPaisa("105.25"))
    }

    @Test
    fun `rbac policy restricts admin and seller capabilities strictly`() {
        assertTrue(RbacPolicy.canManageProducts(UserRole.ADMIN))
        assertFalse(RbacPolicy.canManageProducts(UserRole.SELLER))
        assertFalse(RbacPolicy.canManageProducts(UserRole.CUSTOMER))

        assertTrue(RbacPolicy.canViewCostPrices(UserRole.ADMIN))
        assertTrue(RbacPolicy.canViewCostPrices(UserRole.SELLER))
        assertFalse(RbacPolicy.canViewCostPrices(UserRole.CUSTOMER))

        assertFalse(RbacPolicy.canProcessPosSale(UserRole.SELLER, emptySet()))
        assertTrue(RbacPolicy.canProcessPosSale(UserRole.SELLER, setOf(Permission.PROCESS_SALES.name)))
        assertFalse(RbacPolicy.canManageSettings(UserRole.SELLER))
        assertFalse(RbacPolicy.canAccessCustomerDirectory(UserRole.CUSTOMER))
    }

    @Test
    fun `pricing calculator computes subtotal tax discount and total in integer paisa`() {
        val product = Product(
            id = "p1",
            name = "Lawn Suit",
            sellingPricePaisa = 400_000L,
            taxRateBps = 500L // 5%
        )
        val breakdown = PricingCalculator.calculateTotals(
            items = listOf(CartItem(product = product, quantity = 2)),
            discountPaisa = 10_000L
        )
        assertEquals(800_000L, breakdown.subtotalPaisa)
        assertEquals(40_000L, breakdown.taxPaisa)
        assertEquals(10_000L, breakdown.discountPaisa)
        assertEquals(830_000L, breakdown.totalPaisa)
    }

    @Test
    fun `inventory adjustment flags negative stock for review without hard failure`() {
        val flagged = PricingCalculator.calculateInventoryDelta(currentStock = 2L, delta = -5L)
        assertEquals(-3L, flagged.resultingStock)
        assertTrue(flagged.requiresReviewFlag)

        val clean = PricingCalculator.calculateInventoryDelta(currentStock = 10L, delta = -4L)
        assertEquals(6L, clean.resultingStock)
        assertFalse(clean.requiresReviewFlag)
    }

    @Test
    fun `room product cache finds product by sku or barcode`() = runTest {
        db.productCacheDao().upsertAll(
            listOf(
                CachedProductEntity(
                    productId = "prod_1",
                    name = "Cotton Kurta",
                    description = "Summer weave",
                    categoryId = "cat_1",
                    sku = "MZ-KUR-01",
                    barcode = "8901234567890",
                    sellingPricePaisa = 350_000L,
                    stockQuantity = 12L,
                    unit = "pcs",
                    lowStockThreshold = 5L,
                    taxRateBps = 0L,
                    active = true,
                    syncedAtMillis = System.currentTimeMillis()
                )
            )
        )
        val bySku = db.productCacheDao().findBySkuOrBarcode("MZ-KUR-01")
        val byBarcode = db.productCacheDao().findBySkuOrBarcode("8901234567890")
        assertNotNull(bySku)
        assertNotNull(byBarcode)
        assertEquals("Cotton Kurta", bySku?.name)
    }

    @Test
    fun `uuid outbox prevents duplicate financial operations`() = runTest {
        val opId = UUID.randomUUID().toString()
        val op = OutboxOperationEntity(
            operationId = opId,
            actorId = "seller_1",
            operationType = "POS_ORDER",
            targetCollection = "orders",
            payloadJson = "{}",
            status = "PENDING"
        )
        val firstInsert = db.outboxDao().insertIfAbsent(op)
        val duplicateInsert = db.outboxDao().insertIfAbsent(op)
        assertTrue(firstInsert != -1L)
        assertEquals(-1L, duplicateInsert)
        assertEquals(1, db.outboxDao().getPending().size)
    }

    @Test
    fun `session presence respects heartbeat expiry and revocation`() {
        val now = 1_000_000L
        val activeSession = UserSession(
            userId = "u1",
            sessionStatus = SessionStatus.ACTIVE.name,
            expiresAt = Timestamp(Date(now + 60_000L))
        )
        val expiredSession = UserSession(
            userId = "u1",
            sessionStatus = SessionStatus.ACTIVE.name,
            expiresAt = Timestamp(Date(now - 1_000L))
        )
        val revokedSession = UserSession(
            userId = "u1",
            sessionStatus = SessionStatus.REVOKED.name,
            expiresAt = Timestamp(Date(now + 60_000L))
        )
        assertTrue(activeSession.appearsOnline(now))
        assertFalse(expiredSession.appearsOnline(now))
        assertFalse(revokedSession.appearsOnline(now))
    }

    @Test
    fun `receipt formatter produces complete offline invoice summary`() {
        val product = Product(id = "p1", name = "Silk Shawl", sellingPricePaisa = 250_000L)
        val receipt = ReceiptFormatter.buildPlainTextReceipt(
            shopName = "Malik Zidii",
            invoiceNumber = "MZ-10042",
            channel = "POS",
            paymentMethod = "Cash",
            items = listOf(CartItem(product, 2))
        )
        assertTrue(receipt.contains("MALIK ZIDII"))
        assertTrue(receipt.contains("MZ-10042"))
        assertTrue(receipt.contains("Silk Shawl x2"))
        assertTrue(receipt.contains("PKR 5,000"))
    }
}
