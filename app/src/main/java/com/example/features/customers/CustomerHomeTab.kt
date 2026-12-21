package com.example.features.customers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.domain.models.Category
import com.example.domain.models.FavoriteItem
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.Product
import com.example.domain.models.ProductSortOption
import com.example.domain.models.ProductVariant
import com.example.domain.models.ShopSettings

@Composable
fun CustomerHomeTab(
    products: List<Product>,
    categories: List<Category>,
    variants: List<ProductVariant>,
    favorites: List<FavoriteItem>,
    customerOrderItems: List<OrderItemRecord>,
    settings: ShopSettings,
    searchQuery: String,
    selectedCategoryId: String?,
    sortOption: ProductSortOption,
    showBootstrapAdminCard: Boolean,
    isBootstrapping: Boolean,
    onClaimOwnerAdmin: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onSortChange: (ProductSortOption) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAddToCart: (Product, Int, String?, String?) -> Unit,
    onBuyNow: (Product, Int, String?, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var detailProduct by remember { mutableStateOf<Product?>(null) }
    val favoriteIds = remember(favorites) { favorites.map { it.productId }.toSet() }
    val categoryNameMap = remember(categories) { categories.associate { it.id to it.name } }

    val activeProducts = remember(products) { products.filter { it.active } }
    val newArrivals = remember(activeProducts) {
        activeProducts.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(6)
    }
    val orderedCounts = remember(customerOrderItems) {
        customerOrderItems.groupBy { it.productId }.mapValues { entry -> entry.value.sumOf { it.quantity } }
    }
    val buyAgainOrBest = remember(activeProducts, orderedCounts) {
        if (orderedCounts.isNotEmpty()) {
            activeProducts.sortedByDescending { orderedCounts[it.id] ?: 0L }.take(6)
        } else {
            activeProducts.filter { it.stockQuantity > 0L }.take(6)
        }
    }
    val featuredOffers = remember(activeProducts) {
        activeProducts.filter { it.sizes.isNotEmpty() || it.colors.isNotEmpty() || it.stockQuantity in 1..it.lowStockThreshold }
            .ifEmpty { activeProducts.take(4) }
    }

    val filteredProducts = remember(activeProducts, searchQuery, selectedCategoryId, sortOption) {
        val q = searchQuery.trim().lowercase()
        val matched = activeProducts.filter { p ->
            (selectedCategoryId == null || p.categoryId == selectedCategoryId) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.description.lowercase().contains(q) || p.sku.lowercase().contains(q))
        }
        when (sortOption) {
            ProductSortOption.FEATURED -> matched.sortedByDescending { it.stockQuantity > 0L }
            ProductSortOption.PRICE_LOW -> matched.sortedBy { it.sellingPricePaisa }
            ProductSortOption.PRICE_HIGH -> matched.sortedByDescending { it.sellingPricePaisa }
            ProductSortOption.NAME -> matched.sortedBy { it.name.lowercase() }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (showBootstrapAdminCard) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.bootstrap_admin_title), style = MaterialTheme.typography.titleMedium)
                        }
                        Text(stringResource(R.string.bootstrap_admin_desc), style = MaterialTheme.typography.bodyMedium)
                        Button(
                            onClick = onClaimOwnerAdmin,
                            enabled = !isBootstrapping,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("bootstrap_admin_button")
                        ) {
                            Text(stringResource(R.string.bootstrap_admin_cta))
                        }
                    }
                }
            }
        }

        // Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_shop_hero_1797858575748),
                    contentDescription = "Malik Zidii storefront banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xEE084C38),
                                    Color(0xCC0B6B4F),
                                    Color(0x550B6B4F)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroTagPill(icon = Icons.Rounded.Verified, label = "Verified Shop")
                        if (settings.freeDeliveryAbovePaisa > 0L) {
                            HeroTagPill(
                                icon = Icons.Rounded.LocalShipping,
                                label = "Free delivery over ${MoneyFormatter.formatPaisa(settings.freeDeliveryAbovePaisa)}"
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = settings.shopName.ifBlank { "Malik Zidii" },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(R.string.brand_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFF3CB74)
                        )
                    }
                }
            }
        }

        // Search
        item {
            SearchBarField(
                query = searchQuery,
                placeholder = "Search products, styles, or SKU…",
                onQueryChange = onSearchChange,
                modifier = Modifier.testTag("customer_search_input")
            )
        }

        // Categories
        if (categories.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { onCategoryChange(null) },
                        label = { Text("All") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { onCategoryChange(if (selectedCategoryId == cat.id) null else cat.id) },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }
        }

        // Discovery strips only when no active search/filter
        if (searchQuery.isBlank() && selectedCategoryId == null && activeProducts.isNotEmpty()) {
            if (newArrivals.isNotEmpty()) {
                item {
                    DiscoverySection(
                        title = "New Arrivals",
                        products = newArrivals,
                        favoriteIds = favoriteIds,
                        onToggleFavorite = onToggleFavorite,
                        onOpen = { detailProduct = it },
                        onQuickAdd = { onAddToCart(it, 1, it.sizes.firstOrNull(), it.colors.firstOrNull()) }
                    )
                }
            }
            if (featuredOffers.isNotEmpty()) {
                item {
                    DiscoverySection(
                        title = "Featured & Limited Stock",
                        products = featuredOffers,
                        favoriteIds = favoriteIds,
                        onToggleFavorite = onToggleFavorite,
                        onOpen = { detailProduct = it },
                        onQuickAdd = { onAddToCart(it, 1, it.sizes.firstOrNull(), it.colors.firstOrNull()) }
                    )
                }
            }
            if (buyAgainOrBest.isNotEmpty()) {
                item {
                    DiscoverySection(
                        title = if (orderedCounts.isNotEmpty()) "Recommended & Order Again" else "Shop Picks",
                        products = buyAgainOrBest,
                        favoriteIds = favoriteIds,
                        onToggleFavorite = onToggleFavorite,
                        onOpen = { detailProduct = it },
                        onQuickAdd = { onAddToCart(it, 1, it.sizes.firstOrNull(), it.colors.firstOrNull()) }
                    )
                }
            }
        }

        // Sort bar & Catalogue Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Catalogue (${filteredProducts.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Shop selling prices",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProductSortOption.entries.forEach { option ->
                        FilterChip(
                            selected = sortOption == option,
                            onClick = { onSortChange(option) },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
        }

        if (filteredProducts.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = if (activeProducts.isEmpty()) "Catalogue is preparing" else "No matching products",
                    hint = if (activeProducts.isEmpty()) {
                        "Products published by Malik Zidii will appear here automatically."
                    } else {
                        "Try another search term or clear your category filter."
                    }
                )
            }
        } else {
            items(filteredProducts, key = { it.id }) { product ->
                val isFav = product.id in favoriteIds
                val inStock = product.stockQuantity > 0L
                val catName = categoryNameMap[product.categoryId].orEmpty()
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { detailProduct = product }
                        .testTag("product_card_${product.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = product.name.take(2).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (catName.isNotBlank()) {
                                Text(
                                    text = catName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = product.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MoneyFormatter.formatPaisa(product.sellingPricePaisa),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(
                                    label = when {
                                        !inStock -> "Out of Stock"
                                        product.stockQuantity <= product.lowStockThreshold -> "Low (${product.stockQuantity})"
                                        else -> "In Stock"
                                    },
                                    isPositive = inStock && product.stockQuantity > product.lowStockThreshold,
                                    isWarning = !inStock || product.stockQuantity <= product.lowStockThreshold
                                )
                                if (product.sizes.isNotEmpty()) {
                                    Text(
                                        text = "${product.sizes.size} sizes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { onToggleFavorite(product.id) },
                                modifier = Modifier.testTag("fav_${product.id}")
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = if (isFav) "Remove favourite" else "Add favourite",
                                    tint = if (isFav) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    onAddToCart(product, 1, product.sizes.firstOrNull(), product.colors.firstOrNull())
                                },
                                enabled = inStock,
                                modifier = Modifier.testTag("add_to_cart_${product.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add ${product.name} to cart",
                                    tint = if (inStock) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    detailProduct?.let { prod ->
        CustomerProductDetailDialog(
            product = prod,
            categoryName = categoryNameMap[prod.categoryId].orEmpty(),
            productVariants = variants.filter { it.productId == prod.id },
            isFavorite = prod.id in favoriteIds,
            onToggleFavorite = { onToggleFavorite(prod.id) },
            onAddToCart = { qty, size, color -> onAddToCart(prod, qty, size, color) },
            onBuyNow = { qty, size, color -> onBuyNow(prod, qty, size, color) },
            onDismiss = { detailProduct = null }
        )
    }
}

@Composable
private fun HeroTagPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.18f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFFF3CB74), modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun DiscoverySection(
    title: String,
    products: List<Product>,
    favoriteIds: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onOpen: (Product) -> Unit,
    onQuickAdd: (Product) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(products, key = { "${title}_${it.id}" }) { product ->
                val isFav = product.id in favoriteIds
                val inStock = product.stockQuantity > 0L
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .width(164.dp)
                        .clickable { onOpen(product) }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(74.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = product.name.take(2).uppercase(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = MoneyFormatter.formatPaisa(product.sellingPricePaisa),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { onToggleFavorite(product.id) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Favourite",
                                    tint = if (isFav) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = { onQuickAdd(product) }, enabled = inStock) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Quick add",
                                    tint = if (inStock) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
