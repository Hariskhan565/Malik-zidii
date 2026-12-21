package com.example.core.navigation

sealed class AppDestination(val route: String) {
    data object Auth : AppDestination("auth")
    data object AdminOverview : AppDestination("admin_overview")
    data object AdminProducts : AppDestination("admin_products")
    data object AdminSellers : AppDestination("admin_sellers")
    data object AdminSync : AppDestination("admin_sync")
    data object SellerPos : AppDestination("seller_pos")
    data object SellerOrders : AppDestination("seller_orders")
    data object SellerStock : AppDestination("seller_stock")
    data object CustomerCatalog : AppDestination("customer_catalog")
    data object CustomerCart : AppDestination("customer_cart")
    data object CustomerOrders : AppDestination("customer_orders")
    data object Account : AppDestination("account")
}
