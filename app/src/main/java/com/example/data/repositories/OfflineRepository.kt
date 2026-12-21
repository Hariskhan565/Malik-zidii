package com.example.data.repositories

import com.example.core.database.CachedProductEntity
import com.example.core.database.LocalSaleEntity
import com.example.core.database.LocalSalesDao
import com.example.core.database.OutboxDao
import com.example.core.database.OutboxOperationEntity
import com.example.core.database.ProductCacheDao
import com.example.core.sync.OutboxSyncEngine
import com.example.core.sync.SyncBatchResult
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.util.UUID

class OfflineRepository(
    private val outboxDao: OutboxDao,
    private val localSalesDao: LocalSalesDao,
    private val productCacheDao: ProductCacheDao,
    private val syncEngine: OutboxSyncEngine,
    private val auth: FirebaseAuth
) {
    fun observeOutbox(): Flow<List<OutboxOperationEntity>> = outboxDao.observeAll()
    fun observePendingCount(): Flow<Int> = outboxDao.observePendingCount()
    fun observeLocalSales(): Flow<List<LocalSaleEntity>> = localSalesDao.observeHistory()
    fun observeCachedProducts(): Flow<List<CachedProductEntity>> = productCacheDao.observeActiveProducts()

    suspend fun findLocalProductByCode(code: String): CachedProductEntity? =
        productCacheDao.findBySkuOrBarcode(code.trim())

    suspend fun enqueueInventoryAdjustment(
        productId: String,
        delta: Long,
        reason: String,
        operationId: String = UUID.randomUUID().toString()
    ): Boolean {
        val actorId = auth.currentUser?.uid ?: "offline_pending"
        val payload = JSONObject().apply {
            put("productId", productId)
            put("delta", delta)
            put("reason", reason)
        }.toString()
        val insertedRow = outboxDao.insertIfAbsent(
            OutboxOperationEntity(
                operationId = operationId,
                actorId = actorId,
                operationType = "INVENTORY_ADJUSTMENT",
                targetCollection = "inventoryMovements",
                payloadJson = payload,
                status = "PENDING"
            )
        )
        return insertedRow != -1L
    }

    suspend fun enqueueOfflinePosSale(
        orderId: String,
        subtotalPaisa: Long,
        taxPaisa: Long,
        discountPaisa: Long,
        totalPaisa: Long,
        paymentMethod: String,
        receiptText: String,
        operationId: String = UUID.randomUUID().toString()
    ): Boolean {
        val actorId = auth.currentUser?.uid ?: return false
        val payload = JSONObject().apply {
            put("orderId", orderId)
            put("subtotalPaisa", subtotalPaisa)
            put("taxPaisa", taxPaisa)
            put("discountPaisa", discountPaisa)
            put("totalPaisa", totalPaisa)
            put("paymentMethod", paymentMethod)
        }.toString()
        val inserted = outboxDao.insertIfAbsent(
            OutboxOperationEntity(
                operationId = operationId,
                actorId = actorId,
                operationType = "POS_ORDER",
                targetCollection = "orders",
                payloadJson = payload,
                status = "PENDING"
            )
        )
        if (inserted != -1L) {
            localSalesDao.recordSaleIfAbsent(
                LocalSaleEntity(
                    operationId = operationId,
                    orderId = orderId,
                    customerId = "walk_in_customer",
                    sellerId = actorId,
                    channel = "POS",
                    totalPaisa = totalPaisa,
                    paymentMethod = paymentMethod,
                    syncStatus = "PENDING",
                    receiptText = receiptText,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            return true
        }
        return false
    }

    suspend fun flushOutbox(): Result<SyncBatchResult> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in before syncing queued operations."))
        return syncEngine.flushPendingOperations(uid)
    }
}
