package com.example

import com.example.core.printing.PdfExporter
import com.example.core.security.RbacPolicy
import com.example.domain.models.CartItem
import com.example.domain.models.CheckoutFormState
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethod
import com.example.domain.models.Product
import com.example.domain.models.ShopSettings
import com.example.domain.models.UserRole
import com.example.domain.usecases.CustomerCommerceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MalikZidiiPhase3Test {

    private val sampleKurta = Product(
        id = "prod_kurta",
        name = "Cotton Kurta",
        sellingPricePaisa = 250_000L, // PKR 2,500
        stockQuantity = 10L,
        lowStockThreshold = 3L,
        taxRateBps = 0L,
        active = true,
        sizes = listOf("M", "L"),
        colors = listOf("Emerald", "White")
    )

    @Test
    fun cartTotals_applyTaxDeliveryFeeAndFreeDeliveryThreshold() {
        val settings = ShopSettings(
            taxRateBps = 500L, // 5%
            deliveryFeePaisa = 25_000L, // PKR 250
            freeDeliveryAbovePaisa = 500_000L // PKR 5,000
        )

        val singleItemTotals = CustomerCommerceRules.calculateCartTotals(
            items = listOf(CartItem(sampleKurta, quantity = 1)),
            settings = settings
        )
        assertEquals(250_000L, singleItemTotals.subtotalPaisa)
        assertEquals(12_500L, singleItemTotals.taxPaisa)
        assertEquals(25_000L, singleItemTotals.deliveryFeePaisa)
        assertEquals(287_500L, singleItemTotals.totalPaisa)

        // Two kurtas = 500,000 + 25,000 tax >= free delivery threshold -> fee waived
        val freeDeliveryTotals = CustomerCommerceRules.calculateCartTotals(
            items = listOf(CartItem(sampleKurta, quantity = 2)),
            settings = settings
        )
        assertEquals(500_000L, freeDeliveryTotals.subtotalPaisa)
        assertEquals(25_000L, freeDeliveryTotals.taxPaisa)
        assertEquals(0L, freeDeliveryTotals.deliveryFeePaisa)
        assertEquals(525_000L, freeDeliveryTotals.totalPaisa)
    }

    @Test
    fun manualDigitalPayments_stayPendingVerification_andCodStaysUnpaid() {
        assertTrue(CustomerCommerceRules.isManualDigitalPayment(PaymentMethod.BANK_TRANSFER))
        assertTrue(CustomerCommerceRules.isManualDigitalPayment(PaymentMethod.JAZZCASH))
        assertTrue(CustomerCommerceRules.isManualDigitalPayment(PaymentMethod.EASYPAISA))
        assertFalse(CustomerCommerceRules.isManualDigitalPayment(PaymentMethod.COD))
        assertFalse(CustomerCommerceRules.isManualDigitalPayment(PaymentMethod.CASH))

        assertEquals("PENDING_VERIFICATION", CustomerCommerceRules.initialPaymentStatusForMethod(PaymentMethod.JAZZCASH))
        assertEquals("PENDING_VERIFICATION", CustomerCommerceRules.initialPaymentStatusForMethod(PaymentMethod.BANK_TRANSFER))
        assertEquals("UNPAID", CustomerCommerceRules.initialPaymentStatusForMethod(PaymentMethod.COD))
        assertEquals("UNPAID", CustomerCommerceRules.initialPaymentStatusForMethod(PaymentMethod.CASH))
    }

    @Test
    fun checkoutValidation_blocksMissingFieldsReferenceAndOverselling() {
        val validCart = listOf(CartItem(sampleKurta, quantity = 2))

        // Missing phone
        val noPhone = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "123", deliveryAddress = "Street 1", deliveryCity = "Lahore"),
            validCart
        )
        assertTrue(noPhone.isFailure)

        // Missing delivery address on COD
        val noAddrCod = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "03001234567", deliveryAddress = "", deliveryCity = "Lahore", paymentMethod = PaymentMethod.COD),
            validCart
        )
        assertTrue(noAddrCod.isFailure)

        // Shop pickup (CASH) does not require delivery address
        val pickupOk = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "03001234567", paymentMethod = PaymentMethod.CASH),
            validCart
        )
        assertTrue(pickupOk.isSuccess)

        // JazzCash without reference blocked
        val noRef = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "03001234567", deliveryAddress = "Street 10, Gulberg", deliveryCity = "Lahore", paymentMethod = PaymentMethod.JAZZCASH, paymentReference = ""),
            validCart
        )
        assertTrue(noRef.isFailure)

        // Valid JazzCash with reference passes
        val withRef = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "03001234567", deliveryAddress = "Street 10, Gulberg", deliveryCity = "Lahore", paymentMethod = PaymentMethod.JAZZCASH, paymentReference = "TID-778899"),
            validCart
        )
        assertTrue(withRef.isSuccess)

        // Oversell blocked
        val oversell = CustomerCommerceRules.validateCheckoutForm(
            CheckoutFormState(customerName = "Ali", customerPhone = "03001234567", deliveryAddress = "Street 10", deliveryCity = "Lahore"),
            listOf(CartItem(sampleKurta, quantity = 15))
        )
        assertTrue(oversell.isFailure)
    }

    @Test
    fun stockTransitions_preventDoubleDeductionAndRestoreOnCancelOrReturn() {
        assertTrue(CustomerCommerceRules.shouldDeductStockOnTransition(OrderStatus.CONFIRMED, alreadyDeducted = false))
        assertFalse(CustomerCommerceRules.shouldDeductStockOnTransition(OrderStatus.PROCESSING, alreadyDeducted = true))
        assertFalse(CustomerCommerceRules.shouldDeductStockOnTransition(OrderStatus.OUT_FOR_DELIVERY, alreadyDeducted = true))
        assertFalse(CustomerCommerceRules.shouldDeductStockOnTransition(OrderStatus.PENDING, alreadyDeducted = false))

        assertTrue(CustomerCommerceRules.shouldRestoreStockOnCancelOrReturn(OrderStatus.CANCELLED, alreadyDeducted = true))
        assertTrue(CustomerCommerceRules.shouldRestoreStockOnCancelOrReturn(OrderStatus.RETURNED, alreadyDeducted = true))
        assertFalse(CustomerCommerceRules.shouldRestoreStockOnCancelOrReturn(OrderStatus.CANCELLED, alreadyDeducted = false))
    }

    @Test
    fun cartPersistence_encodeAndDecodePreservesProductQtyAndVariants() {
        val items = listOf(
            CartItem(sampleKurta, quantity = 2, selectedSize = "L", selectedColor = "Emerald"),
            CartItem(sampleKurta.copy(id = "prod_shawl"), quantity = 1, selectedSize = null, selectedColor = "Gold")
        )
        val encoded = CustomerCommerceRules.encodeCartItems(items)
        val decoded = CustomerCommerceRules.decodeCartEntries(encoded)
        assertEquals(2, decoded.size)
        assertEquals("prod_kurta", decoded[0].productId)
        assertEquals(2, decoded[0].quantity)
        assertEquals("L", decoded[0].size)
        assertEquals("Emerald", decoded[0].color)
        assertEquals("prod_shawl", decoded[1].productId)
        assertNull(decoded[1].size)
        assertEquals("Gold", decoded[1].color)
    }

    @Test
    fun whatsAppUrlBuilder_formatsDigitsAndRejectsShortInput() {
        val valid = CustomerCommerceRules.buildWhatsAppUrl("+92 300-1234567", "Need order help")
        assertNotNull(valid)
        assertEquals("https://wa.me/923001234567?text=Need%20order%20help", valid)
        assertNull(CustomerCommerceRules.buildWhatsAppUrl("123"))
    }

    @Test
    fun brandedOrderInvoiceLines_includeDeliveryFeeCustomerAndPaymentStatus() {
        val order = OrderRecord(
            id = "ord_xyz123",
            orderNumber = "MZ-445566",
            customerName = "Ayesha Khan",
            customerPhone = "03009876543",
            deliveryAddress = "House 12, Block B",
            deliveryCity = "Lahore",
            channel = "ONLINE",
            status = "OUT_FOR_DELIVERY",
            paymentMethod = "JAZZCASH",
            paymentStatus = "PENDING_VERIFICATION",
            paymentReference = "JC-554433",
            subtotalPaisa = 250_000L,
            taxPaisa = 12_500L,
            deliveryFeePaisa = 25_000L,
            totalPaisa = 287_500L,
            amountPaidPaisa = 0L,
            balanceDuePaisa = 287_500L
        )
        val items = listOf(
            OrderItemRecord(
                orderId = "ord_xyz123",
                productName = "Cotton Kurta",
                unitPricePaisa = 250_000L,
                quantity = 1L,
                lineTotalPaisa = 262_500L
            )
        )
        val lines = PdfExporter.buildBrandedOrderInvoiceLines(
            settings = ShopSettings(shopName = "Malik Zidii Flagship", phone = "042111222333", receiptFooter = "JazakAllah!"),
            order = order,
            items = items
        ).joinToString("\n")

        assertTrue(lines.contains("MZ-445566"))
        assertTrue(lines.contains("Ayesha Khan"))
        assertTrue(lines.contains("House 12, Block B, Lahore"))
        assertTrue(lines.contains("JAZZCASH (PENDING_VERIFICATION)"))
        assertTrue(lines.contains("JC-554433"))
        assertTrue(lines.contains("Delivery Fee: PKR 250"))
        assertTrue(lines.contains("TOTAL: PKR 2,875"))
        assertTrue(lines.contains("JazakAllah!"))
    }

    @Test
    fun customerRbac_blocksInternalCostPricesAndAdminOperations() {
        assertFalse(RbacPolicy.canViewCostPrices(UserRole.CUSTOMER))
        assertFalse(RbacPolicy.canManageSettings(UserRole.CUSTOMER))
        assertFalse(RbacPolicy.canManageExpenses(UserRole.CUSTOMER))
        assertFalse(RbacPolicy.canManageProducts(UserRole.CUSTOMER))
        assertFalse(RbacPolicy.canManageSellers(UserRole.CUSTOMER))
    }
}
