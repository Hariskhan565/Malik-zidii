package com.example.features.admin

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.designsystem.RoleBadge
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminShell(
    viewModel: AdminViewModel,
    currentUser: UserRecord,
    sessionMessage: String? = null,
    onClearSessionMessage: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val pricingMap by viewModel.pricingMap.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val sellers by viewModel.sellers.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val statusEvents by viewModel.orderStatusEvents.collectAsStateWithLifecycle()
    val movements by viewModel.inventoryMovements.collectAsStateWithLifecycle()
    val payments by viewModel.payments.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val ledger by viewModel.ledger.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val outbox by viewModel.outbox.collectAsStateWithLifecycle()
    val supportRequests by viewModel.supportRequests.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val dateFilter by viewModel.dateFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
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
    var opsSection by remember { mutableIntStateOf(0) }
    val unreadCount = remember(notifications) { notifications.count { !it.read } }
    val pendingPaymentsCount = remember(payments) { payments.count { it.status.equals("PENDING", ignoreCase = true) } }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Text(
                            text = when (selectedTab) {
                                0 -> "Admin Dashboard"
                                1 -> "Catalog & Inventory"
                                2 -> "Orders & Payments"
                                else -> "Operations"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        RoleBadge(UserRole.ADMIN, modifier = Modifier.padding(end = 6.dp))
                        TextButton(onClick = onSignOut) {
                            Text(stringResource(R.string.sign_out))
                        }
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
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.Inventory2 else Icons.Outlined.Inventory2, contentDescription = "Catalog") },
                            label = { Text("Catalog") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                BadgedBox(badge = { if (pendingPaymentsCount > 0) Badge { Text("$pendingPaymentsCount") } }) {
                                    Icon(
                                        if (selectedTab == 2) Icons.AutoMirrored.Rounded.ReceiptLong
                                        else Icons.AutoMirrored.Outlined.ReceiptLong,
                                        contentDescription = "Orders"
                                    )
                                }
                            },
                            label = { Text("Orders") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(if (selectedTab == 3) Icons.Rounded.Tune else Icons.Outlined.Tune, contentDescription = "Operations") },
                            label = { Text("More") }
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
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.Inventory2 else Icons.Outlined.Inventory2, contentDescription = "Catalog") },
                            label = { Text("Catalog") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                BadgedBox(badge = { if (pendingPaymentsCount > 0) Badge { Text("$pendingPaymentsCount") } }) {
                                    Icon(
                                        if (selectedTab == 2) Icons.AutoMirrored.Rounded.ReceiptLong
                                        else Icons.AutoMirrored.Outlined.ReceiptLong,
                                        contentDescription = "Orders"
                                    )
                                }
                            },
                            label = { Text("Orders") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(if (selectedTab == 3) Icons.Rounded.Tune else Icons.Outlined.Tune, contentDescription = "Operations") },
                            label = { Text("More") }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> AdminDashboardTab(
                        metrics = metrics,
                        settings = settings,
                        currentUser = currentUser,
                        dateFilter = dateFilter,
                        searchQuery = searchQuery,
                        unreadNotifications = unreadCount,
                        recentOrders = orders,
                        users = users,
                        onDateFilterChange = viewModel::setDateFilter,
                        onSearchQueryChange = viewModel::setSearchQuery,
                        onOpenNotifications = {
                            opsSection = 4
                            selectedTab = 3
                        },
                        onOpenCatalog = { selectedTab = 1 },
                        onOpenOrders = { selectedTab = 2 },
                        onOpenSellers = {
                            opsSection = 0
                            selectedTab = 3
                        },
                        onExportClosingPdf = { viewModel.exportDailyClosingPdf(context) }
                    )

                    1 -> AdminCatalogTab(
                        categories = categories,
                        products = products,
                        variants = variants,
                        pricingMap = pricingMap,
                        movements = movements,
                        allowNegativeStock = settings.allowNegativeStock,
                        isBusy = isBusy,
                        onAddCategory = viewModel::addCategory,
                        onAddProduct = viewModel::addProduct,
                        onEditProduct = viewModel::editProduct,
                        onToggleActive = viewModel::setProductActive,
                        onCreateVariant = viewModel::createVariant,
                        onAdjustStock = viewModel::adjustStock,
                        onQueueOfflineAdjust = viewModel::queueOfflineStockCheck
                    )

                    2 -> AdminOrdersTab(
                        orders = orders,
                        orderItems = orderItems,
                        statusEvents = statusEvents,
                        payments = payments,
                        sellers = sellers,
                        settings = settings,
                        onAssignSeller = viewModel::assignOrderToSeller,
                        onUpdateStatus = viewModel::updateOrderStatus,
                        onVerifyPayment = viewModel::verifyPendingPayment,
                        onRecordPayment = viewModel::recordAdditionalPayment,
                        onShowFeedback = viewModel::showFeedback
                    )

                    else -> AdminOperationsTab(
                        initialSection = opsSection,
                        users = users,
                        sellers = sellers,
                        orders = orders,
                        sessions = sessions,
                        ledger = ledger,
                        expenses = expenses,
                        metrics = metrics,
                        notifications = notifications,
                        supportRequests = supportRequests,
                        settings = settings,
                        auditLogs = auditLogs,
                        outbox = outbox,
                        currentAdminUid = viewModel.currentAdminUid,
                        isBusy = isBusy,
                        onPromoteToSeller = viewModel::promoteToSeller,
                        onUpdateSellerProfile = viewModel::updateSellerProfile,
                        onToggleUserStatus = viewModel::toggleUserStatus,
                        onRevokeSession = viewModel::revokeSession,
                        onAddExpense = viewModel::addExpense,
                        onSaveSettings = viewModel::saveShopSettings,
                        onSendNotification = viewModel::sendNotification,
                        onMarkNotificationRead = viewModel::markNotificationRead,
                        onReplySupportRequest = viewModel::replySupportRequest,
                        onFlushOutbox = viewModel::flushOutbox,
                        onExportClosingPdf = { viewModel.exportDailyClosingPdf(context) }
                    )
                }
            }
        }
    }
}
