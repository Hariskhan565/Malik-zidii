package com.example.features.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AssignmentInd
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.core.printing.PdfExporter
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.OrderStatusEvent
import com.example.domain.models.PaymentMethod
import com.example.domain.models.PaymentRecord
import com.example.domain.models.SellerProfile
import com.example.domain.models.ShopSettings

@Composable
fun AdminOrdersTab(
    orders: List<OrderRecord>,
    orderItems: List<OrderItemRecord>,
    statusEvents: List<OrderStatusEvent>,
    payments: List<PaymentRecord>,
    sellers: List<SellerProfile>,
    settings: ShopSettings,
    onAssignSeller: (OrderRecord, String) -> Unit,
    onUpdateStatus: (OrderRecord, OrderStatus, String) -> Unit,
    onVerifyPayment: (PaymentRecord, Boolean, String) -> Unit,
    onRecordPayment: (OrderRecord, Long, PaymentMethod, String, String) -> Unit,
    onShowFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var statusFilter by remember { mutableStateOf("ALL") }
    var search by remember { mutableStateOf("") }
    var activeOrder by remember { mutableStateOf<OrderRecord?>(null) }
    var paymentTarget by remember { mutableStateOf<OrderRecord?>(null) }
    var assignTarget by remember { mutableStateOf<OrderRecord?>(null) }
    var verifyPaymentTarget by remember { mutableStateOf<Pair<PaymentRecord, Boolean>?>(null) }

    val filters = listOf("ALL", "PENDING", "CONFIRMED", "PROCESSING", "READY", "OUT_FOR_DELIVERY", "COMPLETED", "CANCELLED", "RETURNED")
    val q = search.trim().lowercase()
    val pendingPayments = remember(payments) { payments.filter { it.status == "PENDING" } }
    val filtered = orders.filter { order ->
        (statusFilter == "ALL" || order.status == statusFilter) &&
            (q.isEmpty() || order.id.lowercase().contains(q) || order.orderNumber.lowercase().contains(q) || order.customerName.lowercase().contains(q) || order.customerId.lowercase().contains(q) || order.channel.lowercase().contains(q))
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (pendingPayments.isNotEmpty()) {
            item {
                Text("Pending Payment Verification (${pendingPayments.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(pendingPayments, key = { "pp_${it.id}" }) { pay ->
                val linkedOrder = orders.firstOrNull { it.id == pay.orderId }
                val orderLabel = linkedOrder?.orderNumber?.ifBlank { "#${pay.orderId.takeLast(6).uppercase()}" }
                    ?: "#${pay.orderId.takeLast(6).uppercase()}"
                val custLabel = linkedOrder?.customerName?.takeIf { it.isNotBlank() } ?: "Customer"
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${pay.method.replace("_", " ")} • ${MoneyFormatter.formatPaisa(pay.amountPaisa)} ($orderLabel)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Customer: $custLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (pay.reference.isNotBlank()) {
                            Text("Ref / TID: ${pay.reference}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (pay.proofNote.isNotBlank()) {
                            Text("Note: ${pay.proofNote}", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { verifyPaymentTarget = pay to true }) {
                                Text("Approve Paid")
                            }
                            TextButton(onClick = { verifyPaymentTarget = pay to false }) {
                                Text("Reject", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
        item {
            SearchBarField(query = search, placeholder = "Search order #, customer, channel…", onQueryChange = { search = it })
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filters.forEach { f ->
                    FilterChip(selected = statusFilter == f, onClick = { statusFilter = f }, label = { Text(f.replace("_", " ")) })
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "No orders in $statusFilter",
                    hint = "POS bills and online orders will appear here with full status history and payment actions."
                )
            }
        } else {
            items(filtered, key = { it.id }) { order ->
                val assignedName = sellers.find { it.userId == order.assignedSellerId }?.displayName ?: "Unassigned"
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Text(
                            "${order.channel} • ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        StatusPill(
                            label = order.status.replace("_", " "),
                            isPositive = order.status == OrderStatus.COMPLETED.name,
                            isWarning = order.status == OrderStatus.PENDING.name || order.status == OrderStatus.RETURNED.name || order.status == OrderStatus.CANCELLED.name
                        )
                    }
                    if (order.customerName.isNotBlank() || order.deliveryAddress.isNotBlank()) {
                        Text(
                            "${order.customerName.ifBlank { "Customer" }} • ${order.customerPhone} • ${order.deliveryAddress} ${order.deliveryCity}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (order.paymentReference.isNotBlank()) {
                        Text(
                            "Payment Ref (${order.paymentMethod}): ${order.paymentReference}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(
                        "Total: ${MoneyFormatter.formatPaisa(order.totalPaisa)} • Paid: ${MoneyFormatter.formatPaisa(order.amountPaidPaisa)} • Due: ${MoneyFormatter.formatPaisa(order.balanceDuePaisa)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Payment: ${order.paymentStatus.replace("_", " ")} • Seller: $assignedName" + if (order.stockDeducted) " • Stock Reserved" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { activeOrder = order }) { Text("Manage") }
                        IconButton(onClick = { assignTarget = order }) {
                            Icon(Icons.Rounded.AssignmentInd, contentDescription = "Assign seller")
                        }
                        if (order.balanceDuePaisa > 0L || order.paymentStatus != "PAID") {
                            IconButton(onClick = { paymentTarget = order }) {
                                Icon(Icons.Rounded.Payments, contentDescription = "Record payment")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = {
                            val lines = PdfExporter.buildBrandedOrderInvoiceLines(settings, order, orderItems)
                            PdfExporter.sharePlainTextReceipt(context, lines.joinToString("\n"), "Order ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }}")
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share order receipt")
                        }
                        IconButton(onClick = {
                            val invNo = order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }
                            PdfExporter.exportBrandedOrderInvoicePdf(context, settings, order, orderItems)
                                .onSuccess { PdfExporter.sharePdf(context, it, "Invoice $invNo") }
                                .onFailure { onShowFeedback(it.localizedMessage ?: "Failed to export invoice PDF.") }
                        }) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export PDF invoice")
                        }
                    }
                    }
                }
            }
        }
    }

    activeOrder?.let { order ->
        val events = statusEvents.filter { it.orderId == order.id }
        var note by remember { mutableStateOf("") }
        var selectedNext by remember { mutableStateOf(OrderStatus.fromRaw(order.status)) }
        AlertDialog(
            onDismissRequest = { activeOrder = null },
            title = { Text("Order ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (order.customerName.isNotBlank() || order.deliveryAddress.isNotBlank()) {
                        Text(
                            "Customer: ${order.customerName.ifBlank { "Customer" }} ${if (order.customerPhone.isNotBlank()) "• ${order.customerPhone}" else ""}\n" +
                                "Delivery: ${order.deliveryAddress} ${order.deliveryCity}".trim(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (order.deliveryNotes.isNotBlank()) {
                        Text("Delivery Notes: ${order.deliveryNotes}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (order.paymentReference.isNotBlank() || order.paymentProofNote.isNotBlank()) {
                        Text(
                            "Payment (${order.paymentMethod}): ${order.paymentReference} ${order.paymentProofNote}".trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text("Change Status", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OrderStatus.entries.forEach { s ->
                            FilterChip(selected = selectedNext == s, onClick = { selectedNext = s }, label = { Text(s.name.replace("_", " ")) })
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Status Note (optional)") })
                    Text("Status History (${events.size})", style = MaterialTheme.typography.labelLarge)
                    if (events.isEmpty()) {
                        Text("No status events recorded yet.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        events.forEach { ev ->
                            Text(
                                "${ev.fromStatus} -> ${ev.toStatus}" + if (ev.note.isNotBlank()) " (${ev.note})" else "",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateStatus(order, selectedNext, note)
                    activeOrder = null
                }) { Text("Update Status") }
            },
            dismissButton = { TextButton(onClick = { activeOrder = null }) { Text("Close") } }
        )
    }

    assignTarget?.let { order ->
        AlertDialog(
            onDismissRequest = { assignTarget = null },
            title = { Text("Assign Order to Seller") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sellers.isEmpty()) {
                        Text("No active sellers available. Promote a team member first.")
                    } else {
                        sellers.forEach { seller ->
                            TextButton(
                                onClick = {
                                    onAssignSeller(order, seller.userId)
                                    assignTarget = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${seller.displayName} (${seller.employmentStatus})")
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { assignTarget = null }) { Text("Close") } }
        )
    }

    verifyPaymentTarget?.let { (pay, approved) ->
        var reason by remember {
            mutableStateOf(if (approved) "Approved by Admin" else "")
        }
        AlertDialog(
            onDismissRequest = { verifyPaymentTarget = null },
            title = { Text(if (approved) "Approve Payment?" else "Reject Payment?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${pay.method.replace("_", " ")} • ${MoneyFormatter.formatPaisa(pay.amountPaisa)}" +
                            if (pay.reference.isNotBlank()) "\nRef: ${pay.reference}" else "",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(if (approved) "Verification Note (optional)" else "Rejection Reason") },
                        singleLine = false
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val note = reason.trim().ifBlank { if (approved) "Approved by Admin" else "Reference could not be verified" }
                    onVerifyPayment(pay, approved, note)
                    verifyPaymentTarget = null
                }) {
                    Text(
                        if (approved) "Confirm Paid" else "Confirm Reject",
                        color = if (approved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = { TextButton(onClick = { verifyPaymentTarget = null }) { Text("Cancel") } }
        )
    }

    paymentTarget?.let { order ->
        var amountInput by remember {
            val defaultPaisa = if (order.balanceDuePaisa > 0L) order.balanceDuePaisa else order.totalPaisa
            mutableStateOf(MoneyFormatter.formatPaisaPlain(defaultPaisa))
        }
        var method by remember { mutableStateOf(PaymentMethod.CASH) }
        var ref by remember { mutableStateOf("") }
        var proof by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paymentTarget = null },
            title = { Text("Record Payment") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Order Total: ${MoneyFormatter.formatPaisa(order.totalPaisa)} • Due: ${MoneyFormatter.formatPaisa(order.balanceDuePaisa)}")
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("Amount (PKR)") }, singleLine = true)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentMethod.entries.forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.label) })
                        }
                    }
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Reference / Txn ID") }, singleLine = true)
                    OutlinedTextField(value = proof, onValueChange = { proof = it }, label = { Text("Proof / Note") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val paisa = MoneyFormatter.parseRupeesToPaisa(amountInput) ?: 0L
                    if (paisa > 0L) {
                        onRecordPayment(order, paisa, method, ref, proof)
                        paymentTarget = null
                    }
                }) { Text("Save Payment") }
            },
            dismissButton = { TextButton(onClick = { paymentTarget = null }) { Text("Cancel") } }
        )
    }
}
