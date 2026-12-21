package com.example.features.sellers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.CompactBrandHeader
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.MetricCard
import com.example.core.designsystem.ReceiptPreviewDialog
import com.example.core.designsystem.RoleBadge
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.core.printing.PdfExporter
import com.example.domain.models.DiscountType
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethod
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
import com.example.domain.usecases.BusinessRules
import com.example.domain.usecases.PricingCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerShell(
    viewModel: CommerceViewModel,
    currentUser: UserRecord,
    sessionMessage: String? = null,
    onClearSessionMessage: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val products by viewModel.products.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val personalMetrics by viewModel.personalMetrics.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val discountType by viewModel.discountType.collectAsStateWithLifecycle()
    val discountInput by viewModel.discountInput.collectAsStateWithLifecycle()
    val selectedCustomerId by viewModel.selectedCustomerId.collectAsStateWithLifecycle()
    val amountPaidInput by viewModel.amountPaidInput.collectAsStateWithLifecycle()
    val paymentReference by viewModel.paymentReference.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
    val receipt by viewModel.lastReceipt.collectAsStateWithLifecycle()
    val receiptTitle by viewModel.lastReceiptTitle.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }
    LaunchedEffect(sessionMessage) {
        sessionMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearSessionMessage()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var paymentMethod by remember { mutableStateOf(PaymentMethod.CASH) }
    var paymentTarget by remember { mutableStateOf<OrderRecord?>(null) }
    var onlyMyOrders by remember { mutableStateOf(true) }

    val baseTotals = remember(cart) { PricingCalculator.calculateTotals(cart) }
    val computedDiscount = remember(baseTotals, discountType, discountInput) {
        val raw = discountInput.trim().replace(",", "").toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
        BusinessRules.computeDiscountPaisa(
            baseTotals.subtotalPaisa + baseTotals.taxPaisa,
            discountType,
            raw
        )
    }
    val finalTotal = (baseTotals.subtotalPaisa + baseTotals.taxPaisa - computedDiscount).coerceAtLeast(0L)
    val q = searchQuery.trim().lowercase()
    val filteredProducts = remember(products, q) {
        products.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.sku.lowercase().contains(q) || it.barcode.lowercase().contains(q)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        CompactBrandHeader(subtitle = "Seller • ${currentUser.name}")
                    },
                    actions = {
                        RoleBadge(UserRole.SELLER, modifier = Modifier.padding(end = 6.dp))
                        TextButton(onClick = onSignOut) { Text(stringResource(R.string.sign_out)) }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.Dashboard else Icons.Outlined.Dashboard, contentDescription = "Dashboard") },
                            label = { Text("Dashboard") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.PointOfSale else Icons.Outlined.PointOfSale, contentDescription = "POS") },
                            label = { Text(stringResource(R.string.nav_pos)) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                Icon(
                                    if (selectedTab == 2) Icons.AutoMirrored.Rounded.ReceiptLong
                                    else Icons.AutoMirrored.Outlined.ReceiptLong,
                                    contentDescription = "Orders"
                                )
                            },
                            label = { Text(stringResource(R.string.nav_orders)) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.Dashboard else Icons.Outlined.Dashboard, contentDescription = "Dashboard") },
                            label = { Text("Home") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.PointOfSale else Icons.Outlined.PointOfSale, contentDescription = "POS") },
                            label = { Text("POS") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                Icon(
                                    if (selectedTab == 2) Icons.AutoMirrored.Rounded.ReceiptLong
                                    else Icons.AutoMirrored.Outlined.ReceiptLong,
                                    contentDescription = "Orders"
                                )
                            },
                            label = { Text("Orders") }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard(
                                    title = "Today's Sales",
                                    value = MoneyFormatter.formatPaisa(personalMetrics.todaySalesPaisa),
                                    subtitle = "Personal POS & assigned",
                                    icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCard(
                                    title = "Personal Revenue",
                                    value = MoneyFormatter.formatPaisa(personalMetrics.personalRevenuePaisa),
                                    subtitle = "${personalMetrics.completedOrders} completed",
                                    icon = Icons.Rounded.Payments,
                                    accentColor = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard(
                                    title = "Assigned Orders",
                                    value = "${personalMetrics.assignedOrders}",
                                    subtitle = "${personalMetrics.pendingOrders} pending action",
                                    icon = Icons.Rounded.ShoppingCart,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCard(
                                    title = "Seller Max Discount",
                                    value = "${settings.maxSellerDiscountPercent}%",
                                    subtitle = "Printer ${settings.printerWidthMm}mm",
                                    icon = Icons.Rounded.CheckCircle,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        item { Text("Notifications (${notifications.size})", style = MaterialTheme.typography.titleMedium) }
                        if (notifications.isEmpty()) {
                            item {
                                Text(
                                    "No notifications for your account yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(notifications, key = { it.id }) { n ->
                                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(n.title, style = MaterialTheme.typography.titleMedium)
                                            Text(n.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (!n.read) {
                                            IconButton(onClick = { viewModel.markNotificationRead(n) }) {
                                                Icon(Icons.Rounded.MarkEmailRead, contentDescription = "Mark read")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                SearchBarField(
                                    query = searchQuery,
                                    placeholder = "Search product name, SKU, or barcode…",
                                    onQueryChange = viewModel::updateSearchQuery
                                )
                            }
                            if (filteredProducts.isEmpty()) {
                                item {
                                    EmptyStatePanel(
                                        title = stringResource(R.string.empty_products_title),
                                        hint = "Products published by Admin appear here for instant billing."
                                    )
                                }
                            } else {
                                items(filteredProducts, key = { it.id }) { product ->
                                    val qty = cart.find { it.product.id == product.id }?.quantity ?: 0
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(product.name, style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    "${MoneyFormatter.formatPaisa(product.sellingPricePaisa)} • SKU ${product.sku} • Stock ${product.stockQuantity}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (qty > 0) {
                                                IconButton(onClick = { viewModel.decrementCartItem(product.id) }) {
                                                    Icon(Icons.Rounded.Remove, contentDescription = "Remove one")
                                                }
                                                Text("$qty", style = MaterialTheme.typography.titleMedium)
                                            }
                                            IconButton(onClick = { viewModel.addToCart(product) }) {
                                                Icon(Icons.Rounded.Add, contentDescription = "Add to bill")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (cart.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 4.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterChip(
                                            selected = selectedCustomerId == "walk_in_customer",
                                            onClick = { viewModel.selectCustomer("walk_in_customer") },
                                            label = { Text("Walk-in") }
                                        )
                                        customers.forEach { c ->
                                            FilterChip(
                                                selected = selectedCustomerId == c.userId,
                                                onClick = { viewModel.selectCustomer(c.userId) },
                                                label = { Text(c.displayName.ifBlank { c.email }) }
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        DiscountType.entries.forEach { dt ->
                                            FilterChip(
                                                selected = discountType == dt,
                                                onClick = { viewModel.updateDiscountType(dt) },
                                                label = { Text(dt.label) }
                                            )
                                        }
                                    }
                                    if (discountType != DiscountType.NONE) {
                                        OutlinedTextField(
                                            value = discountInput,
                                            onValueChange = viewModel::updateDiscountInput,
                                            label = { Text(if (discountType == DiscountType.FLAT) "Discount PKR" else "Discount %") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        PaymentMethod.entries.forEach { method ->
                                            FilterChip(
                                                selected = paymentMethod == method,
                                                onClick = { paymentMethod = method },
                                                label = { Text(method.label) }
                                            )
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = amountPaidInput,
                                            onValueChange = viewModel::updateAmountPaidInput,
                                            label = { Text("Paid PKR (blank = full)") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = paymentReference,
                                            onValueChange = viewModel::updatePaymentReference,
                                            label = { Text("Ref / Txn") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            "Net (${cart.sumOf { it.quantity }} items)" + if (computedDiscount > 0L) " • -${MoneyFormatter.formatPaisa(computedDiscount)}" else "",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            MoneyFormatter.formatPaisa(finalTotal),
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.checkoutPosSale(paymentMethod) },
                                        enabled = !isBusy,
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pos_checkout_button")
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Complete Sale & Invoice")
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val myOrders = orders.filter {
                            it.assignedSellerId == currentUser.userId || it.sellerId == currentUser.userId
                        }
                        val visibleOrders = if (onlyMyOrders) myOrders else orders
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = onlyMyOrders,
                                        onClick = { onlyMyOrders = true },
                                        label = { Text("Assigned / Mine (${myOrders.size})") }
                                    )
                                    FilterChip(
                                        selected = !onlyMyOrders,
                                        onClick = { onlyMyOrders = false },
                                        label = { Text("All Shop Orders (${orders.size})") }
                                    )
                                }
                            }
                            if (visibleOrders.isEmpty()) {
                                item {
                                    EmptyStatePanel(
                                        title = if (onlyMyOrders) "No assigned orders" else stringResource(R.string.empty_orders_title),
                                        hint = if (onlyMyOrders) "Orders assigned to you or billed at your counter appear here." else stringResource(R.string.empty_orders_hint)
                                    )
                                }
                            } else {
                                items(visibleOrders, key = { it.id }) { order ->
                                    val canManageOrder = order.assignedSellerId.isBlank() ||
                                        order.assignedSellerId == currentUser.userId ||
                                        order.sellerId == currentUser.userId
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("${order.channel} • ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }}", style = MaterialTheme.typography.titleMedium)
                                                StatusPill(
                                                    label = order.status.replace("_", " "),
                                                    isPositive = order.status == OrderStatus.COMPLETED.name,
                                                    isWarning = order.status == OrderStatus.PENDING.name
                                                )
                                            }
                                            if (order.customerName.isNotBlank() || order.deliveryAddress.isNotBlank()) {
                                                Text(
                                                    "${order.customerName} • ${order.customerPhone}\n${order.deliveryAddress} ${order.deliveryCity}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                "${MoneyFormatter.formatPaisa(order.totalPaisa)} • Due ${MoneyFormatter.formatPaisa(order.balanceDuePaisa)} • ${order.paymentStatus.replace("_", " ")}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (!canManageOrder) {
                                                Text(
                                                    "Assigned to another seller — view only.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                Row(
                                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    if (order.status == OrderStatus.PENDING.name) {
                                                        TextButton(onClick = { viewModel.advanceOrderStatus(order, OrderStatus.CONFIRMED, "Seller confirmed") }) {
                                                            Text("Confirm")
                                                        }
                                                    }
                                                    if (order.status == OrderStatus.CONFIRMED.name) {
                                                        TextButton(onClick = { viewModel.advanceOrderStatus(order, OrderStatus.PROCESSING, "Preparing") }) {
                                                            Text("Process")
                                                        }
                                                    }
                                                    if (order.status == OrderStatus.PROCESSING.name) {
                                                        TextButton(onClick = { viewModel.advanceOrderStatus(order, OrderStatus.READY, "Ready for pickup / dispatch") }) {
                                                            Text("Ready")
                                                        }
                                                    }
                                                    if (order.status == OrderStatus.READY.name) {
                                                        TextButton(onClick = { viewModel.advanceOrderStatus(order, OrderStatus.OUT_FOR_DELIVERY, "Out for delivery") }) {
                                                            Text("Out for Delivery")
                                                        }
                                                    }
                                                    if (order.status == OrderStatus.OUT_FOR_DELIVERY.name) {
                                                        TextButton(onClick = { viewModel.advanceOrderStatus(order, OrderStatus.COMPLETED, "Delivered to customer") }) {
                                                            Text("Complete")
                                                        }
                                                    }
                                                    if (order.balanceDuePaisa > 0L) {
                                                        TextButton(onClick = { paymentTarget = order }) { Text("Record Pay") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    paymentTarget?.let { order ->
        var amt by remember { mutableStateOf(MoneyFormatter.formatPaisaPlain(order.balanceDuePaisa)) }
        var method by remember { mutableStateOf(PaymentMethod.CASH) }
        var ref by remember { mutableStateOf("") }
        var proof by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paymentTarget = null },
            title = { Text("Record Payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amt, onValueChange = { amt = it }, label = { Text("Amount (PKR)") }, singleLine = true)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentMethod.entries.forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.label) })
                        }
                    }
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Reference / Txn ID") }, singleLine = true)
                    OutlinedTextField(value = proof, onValueChange = { proof = it }, label = { Text("Proof Note") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val paisa = MoneyFormatter.parseRupeesToPaisa(amt) ?: 0L
                    if (paisa > 0L) {
                        viewModel.recordPaymentForOrder(order, paisa, method, ref, proof)
                        paymentTarget = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { paymentTarget = null }) { Text("Cancel") } }
        )
    }

    receipt?.let { text ->
        ReceiptPreviewDialog(
            title = "Invoice $receiptTitle",
            receiptText = text,
            onDismiss = viewModel::dismissReceipt,
            onShareText = { PdfExporter.sharePlainTextReceipt(context, text, "Malik Zidii $receiptTitle") },
            onExportPdf = {
                PdfExporter.exportInvoicePdf(context, receiptTitle, text.lines())
                    .onSuccess { PdfExporter.sharePdf(context, it, "Malik Zidii $receiptTitle") }
                    .onFailure { viewModel.showFeedback(it.localizedMessage ?: "Failed to export PDF invoice.") }
            }
        )
    }
}
