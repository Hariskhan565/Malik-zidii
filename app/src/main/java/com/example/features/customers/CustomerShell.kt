package com.example.features.customers

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.designsystem.CompactBrandHeader
import com.example.core.designsystem.RoleBadge
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerShell(
    viewModel: CustomerViewModel,
    currentUser: UserRecord,
    showBootstrapAdminCard: Boolean,
    isBootstrapping: Boolean,
    sessionMessage: String? = null,
    onClearSessionMessage: () -> Unit = {},
    onClaimOwnerAdmin: () -> Unit,
    onUpdateProfile: (String, String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val products by viewModel.products.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val addresses by viewModel.addresses.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val supportRequests by viewModel.supportRequests.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val totals by viewModel.cartTotals.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategoryId by viewModel.selectedCategoryId.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val orderFilter by viewModel.orderFilter.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
    val lastOrderNo by viewModel.lastOrderSubmittedNumber.collectAsStateWithLifecycle()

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
    val cartCount = remember(cart) { cart.sumOf { it.quantity } }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        CompactBrandHeader(
                            subtitle = settings.shopName.ifBlank { stringResource(R.string.brand_tagline) }
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.testTag("header_cart_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (cartCount > 0) {
                                        Badge { Text("$cartCount") }
                                    }
                                }
                            ) {
                                Icon(Icons.Outlined.ShoppingBag, contentDescription = "Open shopping cart")
                            }
                        }
                        RoleBadge(UserRole.CUSTOMER, modifier = Modifier.padding(end = 10.dp))
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.Storefront else Icons.Outlined.Storefront, contentDescription = "Shop") },
                            label = { Text(stringResource(R.string.nav_shop)) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                BadgedBox(badge = { if (cartCount > 0) Badge { Text("$cartCount") } }) {
                                    Icon(if (selectedTab == 1) Icons.Rounded.ShoppingBag else Icons.Outlined.ShoppingBag, contentDescription = "Cart")
                                }
                            },
                            label = { Text(stringResource(R.string.nav_cart)) }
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
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(if (selectedTab == 3) Icons.Rounded.Person else Icons.Outlined.Person, contentDescription = "Account") },
                            label = { Text(stringResource(R.string.nav_profile)) }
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
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.Storefront else Icons.Outlined.Storefront, contentDescription = "Shop") },
                            label = { Text(stringResource(R.string.nav_shop)) }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                BadgedBox(badge = { if (cartCount > 0) Badge { Text("$cartCount") } }) {
                                    Icon(if (selectedTab == 1) Icons.Rounded.ShoppingBag else Icons.Outlined.ShoppingBag, contentDescription = "Cart")
                                }
                            },
                            label = { Text(stringResource(R.string.nav_cart)) }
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
                            label = { Text(stringResource(R.string.nav_orders)) }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(if (selectedTab == 3) Icons.Rounded.Person else Icons.Outlined.Person, contentDescription = "Account") },
                            label = { Text(stringResource(R.string.nav_profile)) }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> CustomerHomeTab(
                        products = products,
                        categories = categories,
                        variants = variants,
                        favorites = favorites,
                        customerOrderItems = orderItems,
                        settings = settings,
                        searchQuery = searchQuery,
                        selectedCategoryId = selectedCategoryId,
                        sortOption = sortOption,
                        showBootstrapAdminCard = showBootstrapAdminCard,
                        isBootstrapping = isBootstrapping,
                        onClaimOwnerAdmin = onClaimOwnerAdmin,
                        onSearchChange = viewModel::updateSearchQuery,
                        onCategoryChange = viewModel::selectCategory,
                        onSortChange = viewModel::selectSortOption,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToCart = { prod, qty, size, color -> viewModel.addToCart(prod, qty, size, color) },
                        onBuyNow = { prod, qty, size, color ->
                            if (viewModel.addToCart(prod, qty, size, color, silent = true)) {
                                selectedTab = 1
                            }
                        }
                    )

                    1 -> CustomerCartAndCheckoutTab(
                        cart = cart,
                        totals = totals,
                        addresses = addresses,
                        settings = settings,
                        initialName = currentUser.name,
                        initialPhone = currentUser.phone,
                        isBusy = isBusy,
                        lastSubmittedOrderNumber = lastOrderNo,
                        cartLineKey = viewModel::cartLineKey,
                        onIncrement = viewModel::incrementCartItem,
                        onDecrement = viewModel::decrementCartItem,
                        onRemove = viewModel::removeCartItem,
                        onClearCart = viewModel::clearCart,
                        onSaveAddress = viewModel::saveAddress,
                        onSubmitOrder = { form -> viewModel.submitCheckout(form) },
                        onGoToOrders = { selectedTab = 2 },
                        onDismissOrderBanner = viewModel::clearLastOrderBanner
                    )

                    2 -> CustomerOrdersTab(
                        orders = orders,
                        orderItems = orderItems,
                        selectedFilter = orderFilter,
                        onFilterChange = viewModel::selectOrderFilter,
                        onReorder = { order -> viewModel.reorder(order) { selectedTab = 1 } },
                        onRequestCancel = viewModel::requestCancellation,
                        onExportInvoicePdf = { order -> viewModel.exportInvoicePdf(context, order) },
                        onShareOrder = { order -> viewModel.shareOrderSummary(context, order) }
                    )

                    else -> CustomerProfileAndSupportTab(
                        currentUser = currentUser,
                        settings = settings,
                        addresses = addresses,
                        favorites = favorites,
                        products = products,
                        notifications = notifications,
                        supportRequests = supportRequests,
                        isBusy = isBusy,
                        onUpdateProfile = onUpdateProfile,
                        onDeleteAddress = viewModel::deleteAddress,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToCart = { prod -> viewModel.addToCart(prod) },
                        onMarkNotificationRead = viewModel::markNotificationRead,
                        onSubmitSupport = viewModel::submitSupportRequest,
                        onSignOut = onSignOut
                    )
                }
            }
        }
    }
}
