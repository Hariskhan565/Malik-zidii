package com.example.data.repositories

import com.example.core.database.CachedProductEntity
import com.example.core.database.ProductCacheDao
import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.Category
import com.example.domain.models.InventoryReason
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CatalogRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val productCacheDao: ProductCacheDao
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing catalog.")

    fun observeCategories(includeInactive: Boolean): Flow<List<Category>> {
        val query = if (includeInactive) {
            db.collection("categories")
        } else {
            db.collection("categories").whereEqualTo("active", true)
        }
        return query.snapshots()
            .map { snap ->
                snap.toObjects(Category::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sortOrder }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "categories")
                throw error
            }
    }

    fun observeProducts(includeInactive: Boolean): Flow<List<Product>> {
        val query = if (includeInactive) {
            db.collection("products")
        } else {
            db.collection("products").whereEqualTo("active", true)
        }
        return query.snapshots()
            .map { snap ->
                snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .onEach { products ->
                val now = System.currentTimeMillis()
                productCacheDao.upsertAll(
                    products.map { p ->
                        CachedProductEntity(
                            productId = p.id,
                            name = p.name,
                            description = p.description,
                            categoryId = p.categoryId,
                            sku = p.sku,
                            barcode = p.barcode,
                            sellingPricePaisa = p.sellingPricePaisa,
                            stockQuantity = p.stockQuantity,
                            unit = p.unit,
                            lowStockThreshold = p.lowStockThreshold,
                            taxRateBps = p.taxRateBps,
                            active = p.active,
                            syncedAtMillis = now
                        )
                    }
                )
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "products")
                throw error
            }
    }

    fun observeProductPricing(): Flow<Map<String, ProductPricing>> =
        db.collection("productPricing")
            .snapshots()
            .map { snap ->
                snap.toObjects(ProductPricing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .associateBy { it.productId }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "productPricing")
                throw error
            }

    suspend fun createCategory(name: String, description: String = "", sortOrder: Long = 0L): Result<String> {
        return try {
            requireUserId()
            val trimmed = name.trim()
            require(trimmed.isNotEmpty() && trimmed.length <= 80) { "Category name must be 1-80 characters." }
            val ref = db.collection("categories").document()
            val payload = mutableMapOf<String, Any>(
                "name" to trimmed,
                "sortOrder" to sortOrder.coerceIn(0L, 10_000L),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val desc = description.trim()
            if (desc.isNotEmpty()) payload["description"] = desc.take(300)
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "categories")
            Result.failure(e)
        }
    }

    suspend fun createProduct(
        name: String,
        categoryId: String,
        sku: String,
        barcode: String = "",
        costPricePaisa: Long,
        sellingPricePaisa: Long,
        stockQuantity: Long,
        unit: String = "pcs",
        lowStockThreshold: Long = 5L,
        taxRateBps: Long = 0L,
        sizes: List<String> = emptyList(),
        colors: List<String> = emptyList(),
        description: String = ""
    ): Result<String> {
        return try {
            val uid = requireUserId()
            require(name.trim().isNotEmpty() && name.trim().length <= 160) { "Product name must be 1-160 characters." }
            require(categoryId.isNotBlank()) { "Select a category first." }
            require(sku.trim().isNotEmpty() && sku.trim().length <= 64) { "SKU is required." }
            require(sellingPricePaisa >= 0L && costPricePaisa >= 0L) { "Prices cannot be negative." }

            val productRef = db.collection("products").document()
            val pricingRef = db.collection("productPricing").document(productRef.id)
            val opId = UUID.randomUUID().toString()
            val movementRef = db.collection("inventoryMovements").document(opId)
            val opRef = db.collection("processedOperations").document(opId)
            val auditRef = db.collection("auditLogs").document(UUID.randomUUID().toString())

            val productPayload = mutableMapOf<String, Any>(
                "name" to name.trim(),
                "categoryId" to categoryId.trim(),
                "sku" to sku.trim(),
                "sellingPricePaisa" to sellingPricePaisa,
                "stockQuantity" to stockQuantity,
                "unit" to unit.trim().ifEmpty { "pcs" }.take(24),
                "lowStockThreshold" to lowStockThreshold.coerceAtLeast(0L),
                "taxRateBps" to taxRateBps.coerceIn(0L, 10_000L),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (description.trim().isNotEmpty()) productPayload["description"] = description.trim().take(1000)
            if (barcode.trim().isNotEmpty()) productPayload["barcode"] = barcode.trim().take(64)
            if (sizes.isNotEmpty()) productPayload["sizes"] = sizes.take(20)
            if (colors.isNotEmpty()) productPayload["colors"] = colors.take(20)

            val batch = db.batch()
            batch.set(productRef, productPayload)
            batch.set(
                pricingRef,
                mapOf(
                    "productId" to productRef.id,
                    "costPricePaisa" to costPricePaisa,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                opRef,
                mapOf(
                    "actorId" to uid,
                    "operationType" to "OPENING_STOCK",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                movementRef,
                mapOf(
                    "productId" to productRef.id,
                    "delta" to stockQuantity,
                    "reason" to InventoryReason.OPENING.name,
                    "actorId" to uid,
                    "operationId" to opId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                auditRef,
                mapOf(
                    "actorId" to uid,
                    "action" to "CREATE_PRODUCT",
                    "targetPath" to "products/${productRef.id}",
                    "summary" to "Created product ${name.trim()} (${sku.trim()})",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(productRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "products")
            Result.failure(e)
        }
    }

    suspend fun editProduct(
        productId: String,
        name: String,
        sku: String,
        barcode: String,
        costPricePaisa: Long,
        sellingPricePaisa: Long,
        lowStockThreshold: Long,
        taxRateBps: Long,
        description: String,
        sizes: List<String> = emptyList(),
        colors: List<String> = emptyList()
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            require(productId.isNotBlank()) { "Product ID required." }
            require(name.trim().isNotEmpty()) { "Product name is required." }
            require(sku.trim().isNotEmpty()) { "SKU is required." }
            val updates = mutableMapOf<String, Any>(
                "name" to name.trim().take(160),
                "sku" to sku.trim().take(64),
                "sellingPricePaisa" to sellingPricePaisa.coerceAtLeast(0L),
                "lowStockThreshold" to lowStockThreshold.coerceAtLeast(0L),
                "taxRateBps" to taxRateBps.coerceIn(0L, 10_000L),
                "sizes" to sizes.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20),
                "colors" to colors.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (barcode.trim().isNotEmpty()) updates["barcode"] = barcode.trim().take(64)
            if (description.trim().isNotEmpty()) updates["description"] = description.trim().take(1000)

            val batch = db.batch()
            batch.update(db.collection("products").document(productId), updates)
            batch.set(
                db.collection("productPricing").document(productId),
                mapOf(
                    "productId" to productId,
                    "costPricePaisa" to costPricePaisa.coerceAtLeast(0L),
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to uid,
                    "action" to "UPDATE_PRODUCT",
                    "targetPath" to "products/$productId",
                    "summary" to "Updated product ${name.trim()} ($sku)",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "products/$productId")
            Result.failure(e)
        }
    }

    suspend fun setProductActive(productId: String, active: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("products").document(productId),
                mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to uid,
                    "action" to if (active) "ACTIVATE_PRODUCT" else "DEACTIVATE_PRODUCT",
                    "targetPath" to "products/$productId",
                    "summary" to "Set product active=$active",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "products/$productId")
            Result.failure(e)
        }
    }

    suspend fun createVariant(
        productId: String,
        sku: String,
        barcode: String,
        size: String,
        color: String,
        sellingPricePaisa: Long,
        stockQuantity: Long,
        lowStockThreshold: Long = 5L
    ): Result<String> {
        return try {
            requireUserId()
            val ref = db.collection("productVariants").document()
            val payload = mutableMapOf<String, Any>(
                "productId" to productId,
                "sku" to sku.trim().take(64),
                "sellingPricePaisa" to sellingPricePaisa.coerceAtLeast(0L),
                "stockQuantity" to stockQuantity,
                "lowStockThreshold" to lowStockThreshold.coerceAtLeast(0L),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (barcode.trim().isNotEmpty()) payload["barcode"] = barcode.trim().take(64)
            if (size.trim().isNotEmpty()) payload["size"] = size.trim().take(32)
            if (color.trim().isNotEmpty()) payload["color"] = color.trim().take(32)
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "productVariants")
            Result.failure(e)
        }
    }

    suspend fun adjustStock(
        productId: String,
        currentStock: Long,
        delta: Long,
        reason: InventoryReason,
        allowNegativeStock: Boolean = false,
        operationId: String = UUID.randomUUID().toString()
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            require(productId.isNotBlank()) { "Product ID required." }
            require(delta != 0L) { "Delta cannot be zero." }
            if (currentStock + delta < 0L && !allowNegativeStock) {
                return Result.failure(
                    IllegalStateException("Insufficient stock ($currentStock available). Enable negative stock in Admin Settings to override.")
                )
            }
            val productRef = db.collection("products").document(productId)
            val opRef = db.collection("processedOperations").document(operationId)
            val movementRef = db.collection("inventoryMovements").document(operationId)
            val batch = db.batch()
            batch.set(
                opRef,
                mapOf(
                    "actorId" to uid,
                    "operationType" to "INVENTORY_ADJUSTMENT",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                movementRef,
                mapOf(
                    "productId" to productId,
                    "delta" to delta,
                    "reason" to reason.name,
                    "actorId" to uid,
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                productRef,
                mapOf(
                    "stockQuantity" to FieldValue.increment(delta),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (currentStock + delta < 0L) {
                val flagRef = db.collection("stockReviewFlags").document(operationId)
                batch.set(
                    flagRef,
                    mapOf(
                        "productId" to productId,
                        "reason" to "Stock dropped below zero (${currentStock + delta}) after adjustment",
                        "resolved" to false,
                        "operationId" to operationId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            productCacheDao.adjustLocalStock(productId, delta, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "products/$productId")
            Result.failure(e)
        }
    }
}
