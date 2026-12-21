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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.SearchBarField
import com.example.core.designsystem.StatusPill
import com.example.domain.models.Category
import com.example.domain.models.InventoryMovement
import com.example.domain.models.InventoryReason
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.models.ProductVariant

@Composable
fun AdminCatalogTab(
    categories: List<Category>,
    products: List<Product>,
    variants: List<ProductVariant>,
    pricingMap: Map<String, ProductPricing>,
    movements: List<InventoryMovement>,
    allowNegativeStock: Boolean,
    isBusy: Boolean,
    onAddCategory: (String, String) -> Unit,
    onAddProduct: (String, String, String, String, Long, Long, Long, Long, Long, List<String>, List<String>, String) -> Unit,
    onEditProduct: (String, String, String, String, Long, Long, Long, Long, List<String>, List<String>, String) -> Unit,
    onToggleActive: (Product, Boolean) -> Unit,
    onCreateVariant: (String, String, String, String, String, Long, Long, Long) -> Unit,
    onAdjustStock: (Product, Long, InventoryReason) -> Unit,
    onQueueOfflineAdjust: (Product, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showAddProductDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var stockTarget by remember { mutableStateOf<Product?>(null) }
    var variantTarget by remember { mutableStateOf<Product?>(null) }
    var showHistory by remember { mutableStateOf(false) }

    val q = search.trim().lowercase()
    val filteredProducts = products.filter { p ->
        (selectedCategoryId == null || p.categoryId == selectedCategoryId) &&
            (q.isEmpty() || p.name.lowercase().contains(q) || p.sku.lowercase().contains(q) || p.barcode.lowercase().contains(q))
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SearchBarField(
                query = search,
                placeholder = "Search product, SKU, or barcode…",
                onQueryChange = { search = it }
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showCategoryDialog = true },
                    modifier = Modifier.weight(1f).testTag("add_category_button")
                ) {
                    Icon(Icons.Rounded.Category, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Category")
                }
                Button(
                    onClick = { showAddProductDialog = true },
                    enabled = categories.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f).testTag("add_product_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Product")
                }
                IconButton(
                    onClick = { showHistory = !showHistory },
                    modifier = Modifier.testTag("toggle_stock_history_button")
                ) {
                    Icon(Icons.Rounded.History, contentDescription = "Toggle movement history")
                }
            }
        }
        if (categories.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("All (${products.size})") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }
        }

        if (showHistory) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recent Inventory Movements", style = MaterialTheme.typography.titleMedium)
                        if (movements.isEmpty()) {
                            Text("No stock movements recorded yet.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            movements.take(15).forEach { m ->
                                val prodName = products.find { it.id == m.productId }?.name ?: m.productId.takeLast(6)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("$prodName • ${m.reason}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(
                                        if (m.delta > 0) "+${m.delta}" else "${m.delta}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (m.delta > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (filteredProducts.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "No matching products",
                    hint = if (categories.isEmpty()) "Create a category first, then add products with private cost prices." else "Adjust your search or add a new product.",
                    icon = Icons.Rounded.Inventory2
                )
            }
        } else {
            items(filteredProducts, key = { it.id }) { product ->
                val cost = pricingMap[product.id]?.costPricePaisa
                val productVariants = variants.filter { it.productId == product.id }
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(product.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "SKU: ${product.sku}" + if (product.barcode.isNotBlank()) " • ${product.barcode}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = when {
                                    !product.active -> "Inactive"
                                    product.needsRestock -> "Low (${product.stockQuantity})"
                                    else -> "Stock ${product.stockQuantity}"
                                },
                                isPositive = product.active && !product.needsRestock,
                                isWarning = product.active && product.needsRestock
                            )
                        }
                        Text(
                            "Sell: ${MoneyFormatter.formatPaisa(product.sellingPricePaisa)}" +
                                (cost?.let { " • Cost: ${MoneyFormatter.formatPaisa(it)}" } ?: "") +
                                if (productVariants.isNotEmpty()) " • ${productVariants.size} variants" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { stockTarget = product }) { Text("Stock Move") }
                            IconButton(onClick = { variantTarget = product }) {
                                Icon(Icons.Rounded.Style, contentDescription = "Add variant")
                            }
                            IconButton(onClick = { editingProduct = product }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit product")
                            }
                            IconButton(onClick = { onToggleActive(product, !product.active) }) {
                                Icon(
                                    Icons.Rounded.PowerSettingsNew,
                                    contentDescription = if (product.active) "Deactivate product" else "Activate product",
                                    tint = if (product.active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(onClick = { onQueueOfflineAdjust(product, 1L) }) { Text("Outbox +1") }
                        }
                    }
                }
            }
        }
    }

    if (showCategoryDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("New Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description (optional)") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        onAddCategory(name, desc)
                        showCategoryDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCategoryDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddProductDialog) {
        ProductEditorDialog(
            title = "Add Product",
            categories = categories,
            initialProduct = null,
            initialCostPaisa = 0L,
            onDismiss = { showAddProductDialog = false },
            onSave = { name, catId, sku, barcode, costPaisa, sellPaisa, qty, lowStock, taxBps, sizes, colors, desc ->
                onAddProduct(name, catId, sku, barcode, costPaisa, sellPaisa, qty, lowStock, taxBps, sizes, colors, desc)
                showAddProductDialog = false
            }
        )
    }

    editingProduct?.let { prod ->
        ProductEditorDialog(
            title = "Edit Product",
            categories = categories,
            initialProduct = prod,
            initialCostPaisa = pricingMap[prod.id]?.costPricePaisa ?: 0L,
            onDismiss = { editingProduct = null },
            onSave = { name, _, sku, barcode, costPaisa, sellPaisa, _, lowStock, taxBps, sizes, colors, desc ->
                onEditProduct(prod.id, name, sku, barcode, costPaisa, sellPaisa, lowStock, taxBps, sizes, colors, desc)
                editingProduct = null
            }
        )
    }

    stockTarget?.let { prod ->
        var qtyInput by remember { mutableStateOf("1") }
        var reason by remember { mutableStateOf(InventoryReason.RESTOCK) }
        AlertDialog(
            onDismissRequest = { stockTarget = null },
            title = { Text("Stock Movement • ${prod.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Current stock: ${prod.stockQuantity} (Negative stock ${if (allowNegativeStock) "ALLOWED" else "BLOCKED"})",
                        style = MaterialTheme.typography.labelSmall
                    )
                    OutlinedTextField(
                        value = qtyInput,
                        onValueChange = { qtyInput = it },
                        label = { Text(if (reason == InventoryReason.ADJUSTMENT) "Delta (+ or -)" else "Quantity") },
                        singleLine = true
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            InventoryReason.RESTOCK,
                            InventoryReason.ADJUSTMENT,
                            InventoryReason.STOCK_OUT,
                            InventoryReason.RETURN,
                            InventoryReason.DAMAGE,
                            InventoryReason.LOST
                        ).forEach { r ->
                            FilterChip(
                                selected = reason == r,
                                onClick = { reason = r },
                                label = { Text(r.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val qty = qtyInput.trim().toLongOrNull() ?: 0L
                    val delta = when (reason) {
                        InventoryReason.RESTOCK, InventoryReason.RETURN -> if (qty > 0L) qty else 0L
                        InventoryReason.STOCK_OUT, InventoryReason.DAMAGE, InventoryReason.LOST -> if (qty > 0L) -qty else 0L
                        InventoryReason.ADJUSTMENT -> qty
                        else -> qty
                    }
                    if (delta != 0L) {
                        onAdjustStock(prod, delta, reason)
                        stockTarget = null
                    }
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { stockTarget = null }) { Text("Cancel") } }
        )
    }

    variantTarget?.let { prod ->
        var sku by remember { mutableStateOf("${prod.sku}-V1") }
        var barcode by remember { mutableStateOf("") }
        var size by remember { mutableStateOf("") }
        var color by remember { mutableStateOf("") }
        var sell by remember { mutableStateOf(MoneyFormatter.formatPaisaPlain(prod.sellingPricePaisa)) }
        var stock by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { variantTarget = null },
            title = { Text("New Variant • ${prod.name}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("Variant SKU") }, singleLine = true)
                    OutlinedTextField(value = barcode, onValueChange = { barcode = it }, label = { Text("Barcode") }, singleLine = true)
                    OutlinedTextField(value = size, onValueChange = { size = it }, label = { Text("Size") }, singleLine = true)
                    OutlinedTextField(value = color, onValueChange = { color = it }, label = { Text("Color") }, singleLine = true)
                    OutlinedTextField(value = sell, onValueChange = { sell = it }, label = { Text("Selling Price (PKR)") }, singleLine = true)
                    OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Opening Stock") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val sellPaisa = MoneyFormatter.parseRupeesToPaisa(sell) ?: prod.sellingPricePaisa
                    onCreateVariant(prod.id, sku, barcode, size, color, sellPaisa, stock.toLongOrNull() ?: 0L, prod.lowStockThreshold)
                    variantTarget = null
                }) { Text("Add Variant") }
            },
            dismissButton = { TextButton(onClick = { variantTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProductEditorDialog(
    title: String,
    categories: List<Category>,
    initialProduct: Product?,
    initialCostPaisa: Long,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Long, Long, Long, Long, Long, List<String>, List<String>, String) -> Unit
) {
    var name by remember { mutableStateOf(initialProduct?.name ?: "") }
    var selectedCatId by remember { mutableStateOf(initialProduct?.categoryId ?: categories.firstOrNull()?.id.orEmpty()) }
    var sku by remember { mutableStateOf(initialProduct?.sku ?: "") }
    var barcode by remember { mutableStateOf(initialProduct?.barcode ?: "") }
    var cost by remember { mutableStateOf(if (initialCostPaisa > 0L) MoneyFormatter.formatPaisaPlain(initialCostPaisa) else "") }
    var sell by remember { mutableStateOf(if (initialProduct != null) MoneyFormatter.formatPaisaPlain(initialProduct.sellingPricePaisa) else "") }
    var stock by remember { mutableStateOf(initialProduct?.stockQuantity?.toString() ?: "0") }
    var lowStock by remember { mutableStateOf(initialProduct?.lowStockThreshold?.toString() ?: "5") }
    var taxPct by remember { mutableStateOf(if (initialProduct != null) MoneyFormatter.formatBpsPlain(initialProduct.taxRateBps) else "0") }
    var sizesText by remember { mutableStateOf(initialProduct?.sizes?.joinToString(", ") ?: "") }
    var colorsText by remember { mutableStateOf(initialProduct?.colors?.joinToString(", ") ?: "") }
    var desc by remember { mutableStateOf(initialProduct?.description ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it; validationError = null }, label = { Text("Name") }, singleLine = true)
                if (initialProduct == null) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { cat ->
                            FilterChip(selected = selectedCatId == cat.id, onClick = { selectedCatId = cat.id }, label = { Text(cat.name) })
                        }
                    }
                }
                OutlinedTextField(value = sku, onValueChange = { sku = it; validationError = null }, label = { Text("SKU") }, singleLine = true)
                OutlinedTextField(value = barcode, onValueChange = { barcode = it }, label = { Text("Barcode (optional)") }, singleLine = true)
                OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Cost Price (PKR - private)") }, singleLine = true)
                OutlinedTextField(value = sell, onValueChange = { sell = it; validationError = null }, label = { Text("Selling Price (PKR)") }, singleLine = true)
                if (initialProduct == null) {
                    OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Opening Stock") }, singleLine = true)
                }
                OutlinedTextField(value = lowStock, onValueChange = { lowStock = it }, label = { Text("Low Stock Alert") }, singleLine = true)
                OutlinedTextField(value = taxPct, onValueChange = { taxPct = it }, label = { Text("Tax %") }, singleLine = true)
                OutlinedTextField(value = sizesText, onValueChange = { sizesText = it }, label = { Text("Sizes (comma-separated, optional)") }, singleLine = true)
                OutlinedTextField(value = colorsText, onValueChange = { colorsText = it }, label = { Text("Colors (comma-separated, optional)") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                validationError?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val costPaisa = if (cost.isBlank()) 0L else MoneyFormatter.parseRupeesToPaisa(cost)
                val sellPaisa = MoneyFormatter.parseRupeesToPaisa(sell)
                val taxBps = if (taxPct.isBlank()) 0L else MoneyFormatter.parsePercentToBps(taxPct)
                when {
                    name.isBlank() -> validationError = "Product name is required."
                    sku.isBlank() -> validationError = "SKU is required."
                    sellPaisa == null -> validationError = "Enter a valid non-negative selling price."
                    costPaisa == null -> validationError = "Enter a valid non-negative cost price."
                    taxBps == null -> validationError = "Tax % must be between 0 and 100."
                    else -> {
                        val sizes = sizesText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        val colors = colorsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        onSave(
                            name,
                            selectedCatId,
                            sku,
                            barcode,
                            costPaisa,
                            sellPaisa,
                            stock.trim().toLongOrNull() ?: 0L,
                            lowStock.trim().toLongOrNull() ?: 5L,
                            taxBps,
                            sizes,
                            colors,
                            desc
                        )
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
