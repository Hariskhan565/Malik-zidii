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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.StatusPill
import com.example.domain.models.CustomerOrderFilter
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CustomerOrdersTab(
    orders: List<OrderRecord>,
    orderItems: List<OrderItemRecord>,
    selectedFilter: CustomerOrderFilter,
    onFilterChange: (CustomerOrderFilter) -> Unit,
    onReorder: (OrderRecord) -> Unit,
    onRequestCancel: (OrderRecord, String) -> Unit,
    onExportInvoicePdf: (OrderRecord) -> Unit,
    onShareOrder: (OrderRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    LocalContext.current
    var detailOrder by remember { mutableStateOf<OrderRecord?>(null) }
    var cancelTarget by remember { mutableStateOf<OrderRecord?>(null) }

    val filtered = remember(orders, selectedFilter) {
        orders.filter { o ->
            when (selectedFilter) {
                CustomerOrderFilter.ALL -> true
                CustomerOrderFilter.ACTIVE -> o.status in listOf(
                    OrderStatus.PENDING.name,
                    OrderStatus.CONFIRMED.name,
                    OrderStatus.PROCESSING.name,
                    OrderStatus.READY.name,
                    OrderStatus.OUT_FOR_DELIVERY.name
                )
                CustomerOrderFilter.COMPLETED -> o.status == OrderStatus.COMPLETED.name
                CustomerOrderFilter.CANCELLED -> o.status == OrderStatus.CANCELLED.name || o.status == OrderStatus.RETURNED.name
            }
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CustomerOrderFilter.entries.forEach { f ->
                    FilterChip(
                        selected = selectedFilter == f,
                        onClick = { onFilterChange(f) },
                        label = { Text(f.label) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "No ${selectedFilter.label.lowercase()} orders",
                    hint = "Your online purchases, payment verification states, and invoices will appear here."
                )
            }
        } else {
            items(filtered, key = { it.id }) { order ->
                val invNo = order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }
                val dateText = order.createdAt?.toDate()?.let { dateFormatter.format(it) } ?: "Just now"
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(invNo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(dateText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(
                                label = order.status.replace("_", " "),
                                isPositive = order.status == OrderStatus.COMPLETED.name,
                                isWarning = order.status == OrderStatus.PENDING.name || order.status == OrderStatus.CANCELLED.name || order.status == OrderStatus.RETURNED.name
                            )
                        }
                        Text(
                            "${MoneyFormatter.formatPaisa(order.totalPaisa)} • ${order.paymentMethod} • ${order.paymentStatus.replace("_", " ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (order.cancellationReason.isNotBlank()) {
                            Text(
                                "Note: ${order.cancellationReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { detailOrder = order }, modifier = Modifier.testTag("order_details_${order.id}")) {
                                Text("Details & Track")
                            }
                            TextButton(onClick = { onReorder(order) }) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reorder")
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onShareOrder(order) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share order summary")
                            }
                            IconButton(onClick = { onExportInvoicePdf(order) }) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Download invoice PDF")
                            }
                        }
                    }
                }
            }
        }
    }

    detailOrder?.let { order ->
        val items = orderItems.filter { it.orderId == order.id }
        val invNo = order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }
        val steps = listOf(
            OrderStatus.PENDING,
            OrderStatus.CONFIRMED,
            OrderStatus.PROCESSING,
            OrderStatus.READY,
            OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.COMPLETED
        )
        val currentIdx = steps.indexOfFirst { it.name == order.status }
        val isTerminalFail = order.status == OrderStatus.CANCELLED.name || order.status == OrderStatus.RETURNED.name

        AlertDialog(
            onDismissRequest = { detailOrder = null },
            title = { Text("Order $invNo") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Tracking Timeline", style = MaterialTheme.typography.labelLarge)
                    if (isTerminalFail) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Text(
                                "${order.status} ${if (order.cancellationReason.isNotBlank()) "— ${order.cancellationReason}" else ""}",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        steps.forEachIndexed { idx, step ->
                            val reached = currentIdx >= idx
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (reached) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = step.name.replace("_", " "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (idx == currentIdx) FontWeight.Bold else FontWeight.Normal,
                                    color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("Payment Details", style = MaterialTheme.typography.labelLarge)
                    Text("Method: ${order.paymentMethod} • Status: ${order.paymentStatus.replace("_", " ")}", style = MaterialTheme.typography.bodyMedium)
                    if (order.paymentReference.isNotBlank()) {
                        Text("Ref / TID: ${order.paymentReference}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (order.deliveryAddress.isNotBlank()) {
                        Text("Delivery: ${order.deliveryAddress}, ${order.deliveryCity}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (order.customerPhone.isNotBlank()) {
                        Text("Phone: ${order.customerPhone}", style = MaterialTheme.typography.labelSmall)
                    }

                    HorizontalDivider()
                    Text("Items (${items.size})", style = MaterialTheme.typography.labelLarge)
                    items.forEach { line ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${line.productName} x${line.quantity}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(MoneyFormatter.formatPaisa(line.lineTotalPaisa), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Subtotal: ${MoneyFormatter.formatPaisa(order.subtotalPaisa)}", style = MaterialTheme.typography.labelSmall)
                    if (order.taxPaisa > 0L) Text("Tax: ${MoneyFormatter.formatPaisa(order.taxPaisa)}", style = MaterialTheme.typography.labelSmall)
                    if (order.deliveryFeePaisa > 0L) Text("Delivery Fee: ${MoneyFormatter.formatPaisa(order.deliveryFeePaisa)}", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "Total: ${MoneyFormatter.formatPaisa(order.totalPaisa)} • Paid: ${MoneyFormatter.formatPaisa(order.amountPaidPaisa)} • Due: ${MoneyFormatter.formatPaisa(order.balanceDuePaisa)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            dismissButton = {
                Row {
                    if (order.status == OrderStatus.PENDING.name) {
                        TextButton(onClick = {
                            cancelTarget = order
                            detailOrder = null
                        }) { Text("Request Cancel", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { onExportInvoicePdf(order) }) { Text("Invoice PDF") }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailOrder = null }) { Text("Close") }
            }
        )
    }

    cancelTarget?.let { order ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Request Order Cancellation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Send a cancellation request for ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }} to the shop team.")
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRequestCancel(order, reason)
                    cancelTarget = null
                }) { Text("Send Request", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { cancelTarget = null }) { Text("Back") } }
        )
    }
}
