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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.database.OutboxOperationEntity
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.PaymentBreakdownCard
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.domain.models.AccountStatus
import com.example.domain.models.AuditLog
import com.example.domain.models.CustomerLedgerEntry
import com.example.domain.models.DashboardMetrics
import com.example.domain.models.EmploymentStatus
import com.example.domain.models.ExpenseCategory
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.NotificationRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.Permission
import com.example.domain.models.SellerProfile
import com.example.domain.models.ShopSettings
import com.example.domain.models.SupportRequest
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
import com.example.domain.models.UserSession
import com.example.domain.usecases.BusinessRules

@Composable
fun AdminOperationsTab(
    initialSection: Int = 0,
    users: List<UserRecord>,
    sellers: List<SellerProfile>,
    orders: List<OrderRecord>,
    sessions: List<UserSession>,
    ledger: List<CustomerLedgerEntry>,
    expenses: List<ExpenseRecord>,
    metrics: DashboardMetrics,
    notifications: List<NotificationRecord>,
    supportRequests: List<SupportRequest>,
    settings: ShopSettings,
    auditLogs: List<AuditLog>,
    outbox: List<OutboxOperationEntity>,
    currentAdminUid: String,
    isBusy: Boolean,
    onPromoteToSeller: (UserRecord, List<String>) -> Unit,
    onUpdateSellerProfile: (String, String, String, List<String>, EmploymentStatus) -> Unit,
    onToggleUserStatus: (UserRecord, Boolean) -> Unit,
    onRevokeSession: (String) -> Unit,
    onAddExpense: (ExpenseCategory, String, Long) -> Unit,
    onSaveSettings: (ShopSettings) -> Unit,
    onSendNotification: (String, String, String, String) -> Unit,
    onMarkNotificationRead: (NotificationRecord) -> Unit,
    onReplySupportRequest: (String, String, String) -> Unit,
    onFlushOutbox: () -> Unit,
    onExportClosingPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    var section by remember(initialSection) { mutableIntStateOf(initialSection) }
    val sections = listOf("Sellers", "Customers", "Expenses", "Reports", "Alerts", "Support", "Settings", "Sync")

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sections.forEachIndexed { idx, label ->
                FilterChip(
                    selected = section == idx,
                    onClick = { section = idx },
                    label = { Text(label) }
                )
            }
        }

        when (section) {
            0 -> SellersSubSection(users, sellers, orders, sessions, onPromoteToSeller, onUpdateSellerProfile, onToggleUserStatus, onRevokeSession)
            1 -> CustomersSubSection(users, orders, ledger, sessions, onToggleUserStatus)
            2 -> ExpensesSubSection(expenses, isBusy, onAddExpense)
            3 -> ReportsSubSection(metrics, onExportClosingPdf)
            4 -> NotificationsSubSection(notifications, users, currentAdminUid, onSendNotification, onMarkNotificationRead)
            5 -> SupportSubSection(supportRequests, onReplySupportRequest)
            6 -> SettingsSubSection(settings, isBusy, onSaveSettings)
            7 -> SyncAndAuditSubSection(outbox, auditLogs, isBusy, onFlushOutbox)
        }
    }
}

@Composable
private fun SellersSubSection(
    users: List<UserRecord>,
    sellers: List<SellerProfile>,
    orders: List<OrderRecord>,
    sessions: List<UserSession>,
    onPromoteToSeller: (UserRecord, List<String>) -> Unit,
    onUpdateSellerProfile: (String, String, String, List<String>, EmploymentStatus) -> Unit,
    onToggleUserStatus: (UserRecord, Boolean) -> Unit,
    onRevokeSession: (String) -> Unit
) {
    var editSeller by remember { mutableStateOf<SellerProfile?>(null) }
    var search by remember { mutableStateOf("") }
    val q = search.trim().lowercase()
    val sellerUsers = users.filter { it.parsedRole == UserRole.SELLER }
    val candidates = users.filter { it.parsedRole == UserRole.CUSTOMER && (q.isEmpty() || it.name.lowercase().contains(q) || it.email.lowercase().contains(q)) }
    val nowMillis = System.currentTimeMillis()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SearchBarField(query = search, placeholder = "Search sellers or users to promote…", onQueryChange = { search = it })
        }
        item { Text("Active & Past Sellers (${sellerUsers.size})", style = MaterialTheme.typography.titleMedium) }
        if (sellerUsers.isEmpty()) {
            item {
                Text(
                    "No sellers assigned yet. Users must sign in first, then promote them below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(sellerUsers, key = { it.userId }) { user ->
                val profile = sellers.find { it.userId == user.userId }
                val presence = BusinessRules.sellerPresenceLabel(user.userId, user.parsedStatus, sessions, nowMillis)
                val sellerOrders = orders.filter { it.sellerId == user.userId || it.assignedSellerId == user.userId }
                val salesTotal = sellerOrders.sumOf { it.totalPaisa }
                val activeSession = sessions.firstOrNull { it.userId == user.userId && it.sessionStatus == "ACTIVE" }

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile?.displayName?.ifBlank { user.name } ?: user.name, style = MaterialTheme.typography.titleMedium)
                                Text(user.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(
                                label = presence,
                                isPositive = presence == "Active recently",
                                isWarning = presence == "Deactivated"
                            )
                        }
                        Text(
                            "Orders: ${sellerOrders.size} • Sales: ${MoneyFormatter.formatPaisa(salesTotal)} • Perms: ${profile?.permissions?.size ?: 0}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (profile != null) {
                                IconButton(onClick = { editSeller = profile }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit seller")
                                }
                            }
                            TextButton(onClick = { onToggleUserStatus(user, true) }) {
                                Text(if (user.parsedStatus == AccountStatus.ACTIVE) "Deactivate" else "Activate")
                            }
                            if (activeSession != null) {
                                TextButton(onClick = { onRevokeSession(activeSession.id) }) { Text("Revoke Session") }
                            }
                        }
                    }
                }
            }
        }
        item { Text("Promote Customer to Seller", style = MaterialTheme.typography.titleMedium) }
        items(candidates, key = { "cand_${it.userId}" }) { user ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.name, style = MaterialTheme.typography.bodyMedium)
                        Text(user.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = {
                        onPromoteToSeller(
                            user,
                            listOf(
                                Permission.VIEW_PRODUCTS.name,
                                Permission.PROCESS_SALES.name,
                                Permission.MANAGE_ASSIGNED_ORDERS.name,
                                Permission.RECORD_PAYMENTS.name,
                                Permission.VIEW_CUSTOMERS.name
                            )
                        )
                    }) { Text("Promote") }
                }
            }
        }
    }

    editSeller?.let { profile ->
        var name by remember { mutableStateOf(profile.displayName) }
        var email by remember { mutableStateOf(profile.email) }
        var perms by remember { mutableStateOf(profile.permissions.toSet()) }
        var status by remember { mutableStateOf(EmploymentStatus.fromRaw(profile.employmentStatus)) }
        AlertDialog(
            onDismissRequest = { editSeller = null },
            title = { Text("Edit Seller • ${profile.displayName}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EmploymentStatus.entries.forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.name) })
                        }
                    }
                    Text("Permissions", style = MaterialTheme.typography.labelLarge)
                    Permission.entries.forEach { p ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(p.label, style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = perms.contains(p.name),
                                onCheckedChange = { checked ->
                                    perms = if (checked) perms + p.name else perms - p.name
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateSellerProfile(profile.userId, name, email, perms.toList(), status)
                    editSeller = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editSeller = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CustomersSubSection(
    users: List<UserRecord>,
    orders: List<OrderRecord>,
    ledger: List<CustomerLedgerEntry>,
    sessions: List<UserSession>,
    onToggleUserStatus: (UserRecord, Boolean) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val q = search.trim().lowercase()
    val customers = users.filter {
        it.parsedRole == UserRole.CUSTOMER &&
            (q.isEmpty() || it.name.lowercase().contains(q) || it.email.lowercase().contains(q) || it.phone.lowercase().contains(q))
    }
    val nowMillis = System.currentTimeMillis()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SearchBarField(query = search, placeholder = "Search customer name, email, phone…", onQueryChange = { search = it }) }
        if (customers.isEmpty()) {
            item { EmptyStatePanel(title = "No customers yet", hint = "Registered customers appear here with purchase history and ledger balances.") }
        } else {
            items(customers, key = { it.userId }) { cust ->
                val custOrders = orders.filter { it.customerId == cust.userId }
                val totalSpent = custOrders.sumOf { it.totalPaisa }
                val outstanding = custOrders.sumOf { it.balanceDuePaisa }
                val presence = BusinessRules.sellerPresenceLabel(cust.userId, cust.parsedStatus, sessions, nowMillis)
                val ledgerCount = ledger.count { it.customerId == cust.userId }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cust.name, style = MaterialTheme.typography.titleMedium)
                                Text(cust.email + if (cust.phone.isNotBlank()) " • ${cust.phone}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(label = presence, isPositive = presence == "Active recently", isWarning = presence == "Deactivated")
                        }
                        Text(
                            "Orders: ${custOrders.size} • Spent: ${MoneyFormatter.formatPaisa(totalSpent)} • Due: ${MoneyFormatter.formatPaisa(outstanding)} ($ledgerCount ledger)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (outstanding > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { onToggleUserStatus(cust, false) }) {
                            Text(if (cust.parsedStatus == AccountStatus.ACTIVE) "Deactivate Account" else "Reactivate Account")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpensesSubSection(
    expenses: List<ExpenseRecord>,
    isBusy: Boolean,
    onAddExpense: (ExpenseCategory, String, Long) -> Unit
) {
    var category by remember { mutableStateOf(ExpenseCategory.OTHER) }
    var desc by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Record Operating Expense", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpenseCategory.entries.forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.label) })
                        }
                    }
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (PKR)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(
                        onClick = {
                            val paisa = MoneyFormatter.parseRupeesToPaisa(amount) ?: 0L
                            if (desc.isNotBlank() && paisa > 0L) {
                                onAddExpense(category, desc, paisa)
                                desc = ""
                                amount = ""
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("add_expense_button")
                    ) { Text("Save Expense") }
                }
            }
        }
        items(expenses, key = { it.id }) { exp ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(exp.description, style = MaterialTheme.typography.bodyMedium)
                        Text("${exp.category} • ${exp.expenseDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(MoneyFormatter.formatPaisa(exp.amountPaisa), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ReportsSubSection(
    metrics: DashboardMetrics,
    onExportClosingPdf: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Profit & Reconciliation Report", style = MaterialTheme.typography.titleMedium)
                    ReportLine("Gross Revenue", MoneyFormatter.formatPaisa(metrics.totalRevenuePaisa))
                    ReportLine("Discounts Given", MoneyFormatter.formatPaisa(metrics.totalDiscountsPaisa))
                    ReportLine("Returns / Credits", MoneyFormatter.formatPaisa(metrics.totalReturnsPaisa))
                    ReportLine("Gross Profit (cost snapshots)", MoneyFormatter.formatPaisa(metrics.grossProfitPaisa))
                    ReportLine("Operating Expenses", MoneyFormatter.formatPaisa(metrics.totalExpensesPaisa))
                    ReportLine("Net Profit", MoneyFormatter.formatPaisa(metrics.netProfitPaisa))
                    ReportLine("Inventory Valuation", MoneyFormatter.formatPaisa(metrics.inventoryValuationPaisa))
                    ReportLine("Customer Outstanding", MoneyFormatter.formatPaisa(metrics.totalOutstandingPaisa))
                    Button(onClick = onExportClosingPdf, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Export Closing Report PDF")
                    }
                }
            }
        }
        item { PaymentBreakdownCard(summaries = metrics.paymentSummaries) }
    }
}

@Composable
private fun ReportLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun NotificationsSubSection(
    notifications: List<NotificationRecord>,
    users: List<UserRecord>,
    currentAdminUid: String,
    onSendNotification: (String, String, String, String) -> Unit,
    onMarkNotificationRead: (NotificationRecord) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf(currentAdminUid) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("In-App Notification Centre", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Push delivery (FCM) requires Firebase Console setup.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        users.take(8).forEach { u ->
                            FilterChip(selected = recipient == u.userId, onClick = { recipient = u.userId }, label = { Text(u.name.ifBlank { u.email }) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (title.isNotBlank() && body.isNotBlank()) {
                                onSendNotification(recipient, title, body, "ALERT")
                                title = ""
                                body = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send In-App Notice") }
                }
            }
        }
        items(notifications, key = { it.id }) { n ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(n.title, style = MaterialTheme.typography.titleMedium)
                        Text(n.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!n.read && n.recipientUserId == currentAdminUid) {
                        IconButton(onClick = { onMarkNotificationRead(n) }) {
                            Icon(Icons.Rounded.MarkEmailRead, contentDescription = "Mark read")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportSubSection(
    requests: List<SupportRequest>,
    onReply: (String, String, String) -> Unit
) {
    var target by remember { mutableStateOf<SupportRequest?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (requests.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "No support tickets",
                    hint = "Customer messages sent from Account & Support will appear here for reply."
                )
            }
        } else {
            items(requests, key = { it.id }) { req ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(req.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = req.status,
                                isPositive = req.status == "RESOLVED",
                                isWarning = req.status == "OPEN"
                            )
                        }
                        Text("${req.customerName} ${if (req.customerPhone.isNotBlank()) "• ${req.customerPhone}" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(req.message, style = MaterialTheme.typography.bodyMedium)
                        if (req.adminReply.isNotBlank()) {
                            Text("Reply: ${req.adminReply}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { target = req }) { Text("Reply / Update Status") }
                    }
                }
            }
        }
    }

    target?.let { req ->
        var status by remember { mutableStateOf(req.status) }
        var reply by remember { mutableStateOf(req.adminReply) }
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Support • ${req.customerName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(req.message, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("OPEN", "IN_PROGRESS", "RESOLVED").forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st) })
                        }
                    }
                    OutlinedTextField(value = reply, onValueChange = { reply = it }, label = { Text("Admin Reply") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onReply(req.id, status, reply)
                    target = null
                }) { Text("Save Reply") }
            },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsSubSection(
    settings: ShopSettings,
    isBusy: Boolean,
    onSaveSettings: (ShopSettings) -> Unit
) {
    var shopName by remember(settings.shopName) { mutableStateOf(settings.shopName) }
    var address by remember(settings.address) { mutableStateOf(settings.address) }
    var phone by remember(settings.phone) { mutableStateOf(settings.phone) }
    var supportPhone by remember(settings.supportPhone) { mutableStateOf(settings.supportPhone) }
    var supportWa by remember(settings.supportWhatsApp) { mutableStateOf(settings.supportWhatsApp) }
    var hours by remember(settings.openingHours) { mutableStateOf(settings.openingHours) }
    var footer by remember(settings.receiptFooter) { mutableStateOf(settings.receiptFooter) }
    var taxPct by remember(settings.taxRateBps) { mutableStateOf(MoneyFormatter.formatBpsPlain(settings.taxRateBps)) }
    var deliveryFee by remember(settings.deliveryFeePaisa) { mutableStateOf(MoneyFormatter.formatPaisaPlain(settings.deliveryFeePaisa)) }
    var freeAbove by remember(settings.freeDeliveryAbovePaisa) { mutableStateOf(MoneyFormatter.formatPaisaPlain(settings.freeDeliveryAbovePaisa)) }
    var bankInstr by remember(settings.paymentInstructionsBank) { mutableStateOf(settings.paymentInstructionsBank) }
    var jazzInstr by remember(settings.paymentInstructionsJazzCash) { mutableStateOf(settings.paymentInstructionsJazzCash) }
    var easyInstr by remember(settings.paymentInstructionsEasypaisa) { mutableStateOf(settings.paymentInstructionsEasypaisa) }
    var stockPolicy by remember(settings.stockPolicy) { mutableStateOf(settings.stockPolicy) }
    var maxDisc by remember(settings.maxSellerDiscountPercent) { mutableStateOf(settings.maxSellerDiscountPercent.toString()) }
    var printerMm by remember(settings.printerWidthMm) { mutableStateOf(settings.printerWidthMm) }
    var allowNeg by remember(settings.allowNegativeStock) { mutableStateOf(settings.allowNegativeStock) }
    var reqCustomer by remember(settings.requireCustomerOnCredit) { mutableStateOf(settings.requireCustomerOnCredit) }
    var notifOn by remember(settings.notificationsEnabled) { mutableStateOf(settings.notificationsEnabled) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Shop Settings (Single-Shop • PKR)", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Shop Phone") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = supportPhone, onValueChange = { supportPhone = it }, label = { Text("Support Phone") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = supportWa, onValueChange = { supportWa = it }, label = { Text("Support WhatsApp (e.g. 923001234567)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Opening Hours") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Receipt Footer") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = taxPct, onValueChange = { taxPct = it }, label = { Text("Default Tax %") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = deliveryFee, onValueChange = { deliveryFee = it }, label = { Text("Delivery Fee (PKR)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = freeAbove, onValueChange = { freeAbove = it }, label = { Text("Free Delivery Threshold (PKR, 0 = off)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = bankInstr, onValueChange = { bankInstr = it }, label = { Text("Bank Transfer Instructions") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = jazzInstr, onValueChange = { jazzInstr = it }, label = { Text("JazzCash Instructions") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = easyInstr, onValueChange = { easyInstr = it }, label = { Text("Easypaisa Instructions") }, modifier = Modifier.fillMaxWidth())
                    Text("Online Stock Deduction Policy", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = stockPolicy == "ON_CONFIRM", onClick = { stockPolicy = "ON_CONFIRM" }, label = { Text("Reserve on Confirm") })
                        FilterChip(selected = stockPolicy == "ON_SUBMIT", onClick = { stockPolicy = "ON_SUBMIT" }, label = { Text("Deduct on Submit") })
                    }
                    OutlinedTextField(value = maxDisc, onValueChange = { maxDisc = it }, label = { Text("Seller Max Discount %") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = printerMm == 58L, onClick = { printerMm = 58L }, label = { Text("58mm Thermal") })
                        FilterChip(selected = printerMm == 80L, onClick = { printerMm = 80L }, label = { Text("80mm Thermal") })
                    }
                    ToggleRow("Allow negative stock override", allowNeg) { allowNeg = it }
                    ToggleRow("Require customer on credit sales", reqCustomer) { reqCustomer = it }
                    ToggleRow("Enable in-app notifications", notifOn) { notifOn = it }
                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    shopName = shopName,
                                    address = address,
                                    phone = phone,
                                    supportPhone = supportPhone,
                                    supportWhatsApp = supportWa,
                                    openingHours = hours,
                                    receiptFooter = footer,
                                    taxRateBps = MoneyFormatter.parsePercentToBps(taxPct) ?: settings.taxRateBps,
                                    deliveryFeePaisa = MoneyFormatter.parseRupeesToPaisa(deliveryFee) ?: 0L,
                                    freeDeliveryAbovePaisa = MoneyFormatter.parseRupeesToPaisa(freeAbove) ?: 0L,
                                    paymentInstructionsBank = bankInstr,
                                    paymentInstructionsJazzCash = jazzInstr,
                                    paymentInstructionsEasypaisa = easyInstr,
                                    stockPolicy = stockPolicy,
                                    maxSellerDiscountPercent = (maxDisc.toLongOrNull() ?: 10L).coerceIn(0L, 100L),
                                    printerWidthMm = printerMm,
                                    allowNegativeStock = allowNeg,
                                    requireCustomerOnCredit = reqCustomer,
                                    notificationsEnabled = notifOn
                                )
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("save_settings_button")
                    ) { Text("Save Shop Settings") }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SyncAndAuditSubSection(
    outbox: List<OutboxOperationEntity>,
    auditLogs: List<AuditLog>,
    isBusy: Boolean,
    onFlushOutbox: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Button(onClick = onFlushOutbox, enabled = !isBusy, modifier = Modifier.fillMaxWidth().testTag("flush_outbox_button")) {
                Icon(Icons.Rounded.Sync, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Flush UUID Outbox (${outbox.size} queued)")
            }
        }
        items(outbox, key = { it.operationId }) { op ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("${op.operationType} • ${op.status}", style = MaterialTheme.typography.titleMedium)
                    Text(op.operationId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Text("Recent Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleMedium) }
        items(auditLogs, key = { it.id }) { log ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Text(log.action, style = MaterialTheme.typography.labelLarge)
                    Text(log.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
