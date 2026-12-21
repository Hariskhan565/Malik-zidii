package com.example.features.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.CompactBrandHeader
import com.example.core.designsystem.DateRangeFilterRow
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.MetricCard
import com.example.core.designsystem.PaymentBreakdownCard
import com.example.core.designsystem.RevenueBarChartCard
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.domain.models.DashboardMetrics
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.ShopSettings
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole

@Composable
fun AdminDashboardTab(
    metrics: DashboardMetrics,
    settings: ShopSettings,
    currentUser: UserRecord,
    dateFilter: DateRangeFilter,
    searchQuery: String,
    unreadNotifications: Int,
    recentOrders: List<OrderRecord>,
    users: List<UserRecord>,
    onDateFilterChange: (DateRangeFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenCatalog: () -> Unit = {},
    onOpenOrders: () -> Unit = {},
    onOpenSellers: () -> Unit = {},
    onExportClosingPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val q = searchQuery.trim().lowercase()
    val filteredOrders = recentOrders
        .filter {
            q.isEmpty() ||
                it.id.lowercase().contains(q) ||
                it.orderNumber.lowercase().contains(q) ||
                it.customerName.lowercase().contains(q) ||
                it.status.lowercase().contains(q) ||
                it.channel.lowercase().contains(q)
        }
        .take(5)
    val recentCustomers = users
        .filter {
            it.parsedRole == UserRole.CUSTOMER &&
                (q.isEmpty() || it.name.lowercase().contains(q) || it.email.lowercase().contains(q))
        }
        .sortedByDescending { it.createdAt?.seconds ?: 0L }
        .take(4)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactBrandHeader(subtitle = "${settings.shopName.ifBlank { "Malik Zidii" }} • ${currentUser.name}")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("admin_notifications_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (unreadNotifications > 0) {
                                    Badge { Text("$unreadNotifications") }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = "Open notifications")
                        }
                    }
                }
            }
        }

        item {
            SearchBarField(
                query = searchQuery,
                placeholder = "Search orders, customers, status…",
                onQueryChange = onSearchQueryChange
            )
        }

        item {
            DateRangeFilterRow(
                selected = dateFilter,
                onSelect = onDateFilterChange
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = "Total Revenue",
                    value = MoneyFormatter.formatPaisa(metrics.totalRevenuePaisa),
                    subtitle = "${dateFilter.label} • Discounts ${MoneyFormatter.formatPaisa(metrics.totalDiscountsPaisa)}",
                    icon = Icons.Rounded.Payments,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Today's Sales",
                    value = MoneyFormatter.formatPaisa(metrics.todaySalesPaisa),
                    subtitle = "Returns ${MoneyFormatter.formatPaisa(metrics.totalReturnsPaisa)}",
                    icon = Icons.AutoMirrored.Rounded.TrendingUp,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = "Total Orders",
                    value = "${metrics.totalOrders}",
                    subtitle = "${metrics.todayOrders} today • ${metrics.pendingOrders} pending • ${metrics.completedOrders} done",
                    icon = Icons.Rounded.ShoppingCart,
                    onClick = onOpenOrders,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Pending Payments",
                    value = "${metrics.pendingPaymentsCount}",
                    subtitle = "${MoneyFormatter.formatPaisa(metrics.pendingPaymentsPaisa)} awaiting review",
                    icon = Icons.Rounded.Payments,
                    accentColor = if (metrics.pendingPaymentsCount > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    onClick = onOpenOrders,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = "Products",
                    value = "${metrics.totalProducts}",
                    subtitle = "${metrics.activeProducts} active • ${metrics.lowStockProducts} low stock",
                    icon = if (metrics.lowStockProducts > 0) Icons.Rounded.Warning else Icons.Rounded.Inventory2,
                    accentColor = if (metrics.lowStockProducts > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    onClick = onOpenCatalog,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Due Balances",
                    value = MoneyFormatter.formatPaisa(metrics.totalOutstandingPaisa),
                    subtitle = "Stock ${MoneyFormatter.formatPaisa(metrics.inventoryValuationPaisa)}",
                    icon = Icons.Rounded.AccountBalanceWallet,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenOrders,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = "Sellers",
                    value = "${metrics.totalSellers}",
                    subtitle = "${metrics.activeSellers} active • ${metrics.inactiveSellers} inactive",
                    icon = Icons.Rounded.Storefront,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Customers",
                    value = "${metrics.totalCustomers}",
                    subtitle = "${metrics.newCustomers} new • ${metrics.activeCustomers} online",
                    icon = Icons.Rounded.Group,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = "Net Profit",
                    value = MoneyFormatter.formatPaisa(metrics.netProfitPaisa),
                    subtitle = "Gross ${MoneyFormatter.formatPaisa(metrics.grossProfitPaisa)}",
                    icon = Icons.Rounded.AccountBalanceWallet,
                    accentColor = if (metrics.netProfitPaisa >= 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Stock Value",
                    value = MoneyFormatter.formatPaisa(metrics.inventoryValuationPaisa),
                    subtitle = "Due ${MoneyFormatter.formatPaisa(metrics.totalOutstandingPaisa)}",
                    icon = Icons.Rounded.Inventory2,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenCatalog,
                    modifier = Modifier.weight(1f).testTag("quick_catalog_button")
                ) {
                    Text("Catalog")
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenOrders,
                    modifier = Modifier.weight(1f).testTag("quick_orders_button")
                ) {
                    Text(if (metrics.pendingPaymentsCount > 0) "Pay (${metrics.pendingPaymentsCount})" else "Orders")
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenSellers,
                    modifier = Modifier.weight(1f).testTag("quick_sellers_button")
                ) {
                    Text("Sellers")
                }
            }
        }

        item {
            Button(
                onClick = onExportClosingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("export_closing_pdf_button")
            ) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Export Daily Closing Report (PDF)")
            }
        }

        item {
            RevenueBarChartCard(
                title = "Daily Revenue (Last 7 Days)",
                buckets = metrics.dailyBuckets
            )
        }

        item {
            RevenueBarChartCard(
                title = "Weekly Sales Trend (4 Weeks)",
                buckets = metrics.weeklyBuckets
            )
        }

        item {
            RevenueBarChartCard(
                title = "Monthly Revenue (6 Months)",
                buckets = metrics.monthlyBuckets
            )
        }

        item {
            PaymentBreakdownCard(summaries = metrics.paymentSummaries)
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Best-Selling Products", style = MaterialTheme.typography.titleMedium)
                    if (metrics.topProducts.isEmpty()) {
                        Text(
                            "No sold products recorded in this period.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        metrics.topProducts.forEach { prod ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${prod.productName} (${prod.unitsSold} units)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(
                                    MoneyFormatter.formatPaisa(prod.revenuePaisa),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Top-Performing Sellers", style = MaterialTheme.typography.titleMedium)
                    if (metrics.topSellers.isEmpty()) {
                        Text(
                            "No seller sales recorded in this period.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        metrics.topSellers.forEach { seller ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(seller.sellerName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${seller.orderCount} orders • ${seller.statusLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    MoneyFormatter.formatPaisa(seller.revenuePaisa),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Recent Orders", style = MaterialTheme.typography.titleMedium)
        }
        if (filteredOrders.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "No matching orders",
                    hint = "Completed POS sales and customer online orders appear here in real time."
                )
            }
        } else {
            items(filteredOrders, key = { it.id }) { order ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${order.channel} • ${order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${MoneyFormatter.formatPaisa(order.totalPaisa)} • ${order.paymentStatus.replace("_", " ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            label = order.status,
                            isPositive = order.status == OrderStatus.COMPLETED.name,
                            isWarning = order.status == OrderStatus.PENDING.name
                        )
                    }
                }
            }
        }

        item {
            Text("Recent Customer Registrations", style = MaterialTheme.typography.titleMedium)
        }
        if (recentCustomers.isEmpty()) {
            item {
                Text(
                    "No customer registrations recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(recentCustomers, key = { it.userId }) { cust ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cust.name, style = MaterialTheme.typography.bodyMedium)
                            Text(cust.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(label = cust.accountStatus, isPositive = cust.accountStatus == "ACTIVE")
                    }
                }
            }
        }
    }
}
