package com.example.features.customers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.EmptyStatePanel
import com.example.domain.models.CartItem
import com.example.domain.models.CheckoutFormState
import com.example.domain.models.CustomerCartTotals
import com.example.domain.models.PaymentMethod
import com.example.domain.models.SavedAddress
import com.example.domain.models.ShopSettings
import com.example.domain.usecases.CustomerCommerceRules

@Composable
fun CustomerCartAndCheckoutTab(
    cart: List<CartItem>,
    totals: CustomerCartTotals,
    addresses: List<SavedAddress>,
    settings: ShopSettings,
    initialName: String,
    initialPhone: String,
    isBusy: Boolean,
    lastSubmittedOrderNumber: String?,
    cartLineKey: (CartItem) -> String,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearCart: () -> Unit,
    onSaveAddress: (String, String, String, String, String, Boolean) -> Unit,
    onSubmitOrder: (CheckoutFormState) -> Unit,
    onGoToOrders: () -> Unit,
    onDismissOrderBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enabledMethods = remember(settings.enabledOnlinePaymentMethods) {
        val list = settings.enabledOnlinePaymentMethods
            .mapNotNull { raw -> PaymentMethod.entries.firstOrNull { it.name == raw } }
        if (list.isEmpty()) listOf(PaymentMethod.COD, PaymentMethod.CASH, PaymentMethod.BANK_TRANSFER, PaymentMethod.JAZZCASH, PaymentMethod.EASYPAISA)
        else list
    }

    var customerName by remember(initialName) { mutableStateOf(initialName) }
    var customerPhone by remember(initialPhone) { mutableStateOf(initialPhone) }
    var deliveryAddress by remember { mutableStateOf("") }
    var deliveryCity by remember { mutableStateOf("") }
    var deliveryNotes by remember { mutableStateOf("") }
    var selectedMethod by remember(enabledMethods) { mutableStateOf(enabledMethods.first()) }
    var paymentRef by remember { mutableStateOf("") }
    var paymentProof by remember { mutableStateOf("") }
    var showAddAddressDialog by remember { mutableStateOf(false) }

    val effectiveDeliveryFee = if (selectedMethod == PaymentMethod.CASH) 0L else totals.deliveryFeePaisa
    val displayTotal = (totals.subtotalPaisa + totals.taxPaisa - totals.discountPaisa).coerceAtLeast(0L) + effectiveDeliveryFee
    val isManualDigital = CustomerCommerceRules.isManualDigitalPayment(selectedMethod)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (lastSubmittedOrderNumber != null) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Order $lastSubmittedOrderNumber Submitted", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Your order is saved securely in Malik Zidii. Track confirmation, payment verification, and delivery updates in My Orders.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                onDismissOrderBanner()
                                onGoToOrders()
                            }, modifier = Modifier.height(48.dp)) {
                                Text("Track Order")
                            }
                            TextButton(onClick = onDismissOrderBanner) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        if (cart.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "Your shopping cart is empty",
                    hint = "Browse Malik Zidii products, choose sizes or colours, and add items to place an online order.",
                    icon = Icons.Rounded.ShoppingBag
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cart Items (${cart.sumOf { it.quantity }})", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClearCart) { Text("Clear All") }
                }
            }

            items(cart, key = { cartLineKey(it) }) { item ->
                val lineKey = cartLineKey(item)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.product.name, style = MaterialTheme.typography.titleMedium)
                                val variantDesc = listOfNotNull(
                                    item.selectedSize?.let { "Size: $it" },
                                    item.selectedColor?.let { "Colour: $it" }
                                ).joinToString(" • ")
                                if (variantDesc.isNotBlank()) {
                                    Text(variantDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    "${MoneyFormatter.formatPaisa(item.product.sellingPricePaisa)} each",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { onRemove(lineKey) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${item.product.name}")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onDecrement(lineKey) }) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity")
                                }
                                Text("${item.quantity}", style = MaterialTheme.typography.titleMedium)
                                IconButton(onClick = { onIncrement(lineKey) }) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase quantity")
                                }
                            }
                            Text(
                                MoneyFormatter.formatPaisa(item.lineSubtotalPaisa + item.lineTaxPaisa),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Summary Card
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Order Summary", style = MaterialTheme.typography.titleMedium)
                        SummaryRow("Subtotal", MoneyFormatter.formatPaisa(totals.subtotalPaisa))
                        if (totals.discountPaisa > 0L) {
                            SummaryRow("Discount", "-${MoneyFormatter.formatPaisa(totals.discountPaisa)}")
                        }
                        if (totals.taxPaisa > 0L) {
                            SummaryRow("Tax", MoneyFormatter.formatPaisa(totals.taxPaisa))
                        }
                        SummaryRow(
                            label = if (selectedMethod == PaymentMethod.CASH) "Delivery (Shop Pickup)" else "Delivery Fee",
                            value = if (effectiveDeliveryFee == 0L) "Free" else MoneyFormatter.formatPaisa(effectiveDeliveryFee)
                        )
                        if (settings.freeDeliveryAbovePaisa > 0L && effectiveDeliveryFee > 0L) {
                            val remaining = (settings.freeDeliveryAbovePaisa - totals.subtotalPaisa).coerceAtLeast(0L)
                            Text(
                                "Add ${MoneyFormatter.formatPaisa(remaining)} more for free delivery.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        HorizontalDivider()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Estimated Total", style = MaterialTheme.typography.titleLarge)
                            Text(
                                MoneyFormatter.formatPaisa(displayTotal),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            "Final totals and live stock are re-verified from the shop database when submitted.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Delivery & Saved Addresses
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Customer & Delivery Details", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showAddAddressDialog = true }) {
                                Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save")
                            }
                        }

                        if (addresses.isNotEmpty()) {
                            Text("Saved Addresses", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                addresses.forEach { addr ->
                                    FilterChip(
                                        selected = deliveryAddress == addr.address && deliveryCity == addr.city,
                                        onClick = {
                                            customerName = addr.recipientName
                                            customerPhone = addr.phone
                                            deliveryAddress = addr.address
                                            deliveryCity = addr.city
                                        },
                                        label = { Text("${addr.label} • ${addr.city}") }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = customerName,
                            onValueChange = { customerName = it },
                            label = { Text("Recipient Full Name *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("checkout_name_input")
                        )
                        OutlinedTextField(
                            value = customerPhone,
                            onValueChange = { customerPhone = it },
                            label = { Text("Phone Number *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("checkout_phone_input")
                        )
                        if (selectedMethod != PaymentMethod.CASH) {
                            OutlinedTextField(
                                value = deliveryAddress,
                                onValueChange = { deliveryAddress = it },
                                label = { Text("Delivery Address *") },
                                modifier = Modifier.fillMaxWidth().testTag("checkout_address_input")
                            )
                            OutlinedTextField(
                                value = deliveryCity,
                                onValueChange = { deliveryCity = it },
                                label = { Text("City *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("checkout_city_input")
                            )
                        }
                        OutlinedTextField(
                            value = deliveryNotes,
                            onValueChange = { deliveryNotes = it },
                            label = { Text("Delivery Instructions (optional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Payment Method & Instructions
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Payment Method", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            enabledMethods.forEach { method ->
                                FilterChip(
                                    selected = selectedMethod == method,
                                    onClick = { selectedMethod = method },
                                    label = { Text(method.label) }
                                )
                            }
                        }

                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isManualDigital) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = CustomerCommerceRules.paymentInstructionsFor(selectedMethod, settings),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (isManualDigital) {
                                        Text(
                                            text = "Status after submit: PENDING VERIFICATION (never marked paid until verified by Admin).",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        if (isManualDigital) {
                            OutlinedTextField(
                                value = paymentRef,
                                onValueChange = { paymentRef = it },
                                label = { Text("${selectedMethod.label} Transaction ID / Reference *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("checkout_payment_ref_input")
                            )
                            OutlinedTextField(
                                value = paymentProof,
                                onValueChange = { paymentProof = it },
                                label = { Text("Payment Proof Note / Sender Name (optional)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                onSubmitOrder(
                                    CheckoutFormState(
                                        customerName = customerName,
                                        customerPhone = customerPhone,
                                        deliveryAddress = deliveryAddress,
                                        deliveryCity = deliveryCity,
                                        deliveryNotes = deliveryNotes,
                                        paymentMethod = selectedMethod,
                                        paymentReference = paymentRef,
                                        paymentProofNote = paymentProof
                                    )
                                )
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("place_order_button")
                        ) {
                            Text(
                                if (isBusy) "Verifying Live Stock & Submitting…"
                                else "Submit Order • ${MoneyFormatter.formatPaisa(displayTotal)}"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddAddressDialog) {
        var label by remember { mutableStateOf("Home") }
        var rName by remember { mutableStateOf(customerName) }
        var rPhone by remember { mutableStateOf(customerPhone) }
        var rAddr by remember { mutableStateOf(deliveryAddress) }
        var rCity by remember { mutableStateOf(deliveryCity) }
        AlertDialog(
            onDismissRequest = { showAddAddressDialog = false },
            title = { Text("Save Delivery Address") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (Home/Office)") }, singleLine = true)
                    OutlinedTextField(value = rName, onValueChange = { rName = it }, label = { Text("Recipient Name") }, singleLine = true)
                    OutlinedTextField(value = rPhone, onValueChange = { rPhone = it }, label = { Text("Phone") }, singleLine = true)
                    OutlinedTextField(value = rAddr, onValueChange = { rAddr = it }, label = { Text("Street Address") })
                    OutlinedTextField(value = rCity, onValueChange = { rCity = it }, label = { Text("City") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveAddress(label, rName, rPhone, rAddr, rCity, addresses.isEmpty())
                    showAddAddressDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddAddressDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
