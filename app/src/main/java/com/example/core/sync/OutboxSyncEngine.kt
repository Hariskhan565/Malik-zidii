package com.example.core.sync

import com.example.core.database.LocalSalesDao
import com.example.core.database.OutboxDao
import com.example.core.database.OutboxOperationEntity
import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class SyncBatchResult(
    val syncedCount: Int,
    val duplicateSkippedCount: Int,
    val failedCount: Int
)

class OutboxSyncEngine(
    private val db: FirebaseFirestore,
    private val outboxDao: OutboxDao,
    private val localSalesDao: LocalSalesDao
) {
    suspend fun flushPendingOperations(actorId: String): Result<SyncBatchResult> {
        return try {
            val pending = outboxDao.getPending()
            var synced = 0
            var duplicates = 0
            var failed = 0

            for (op in pending) {
                val opRef = db.collection("processedOperations").document(op.operationId)
                try {
                    val existing = opRef.get().await()
                    if (existing.exists()) {
                        outboxDao.updateStatus(op.operationId, "SYNCED", null, System.currentTimeMillis())
                        localSalesDao.updateSyncStatus(op.operationId, "SYNCED")
                        duplicates++
                        continue
                    }

                    replayOperation(op, actorId)
                    outboxDao.updateStatus(op.operationId, "SYNCED", null, System.currentTimeMillis())
                    localSalesDao.updateSyncStatus(op.operationId, "SYNCED")
                    synced++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.WRITE, opRef.path)
                    outboxDao.updateStatus(op.operationId, "FAILED", e.localizedMessage, System.currentTimeMillis())
                    failed++
                }
            }
            Result.success(SyncBatchResult(synced, duplicates, failed))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun replayOperation(op: OutboxOperationEntity, actorId: String) {
        val json = JSONObject(op.payloadJson)
        val batch = db.batch()
        val opMarkerRef = db.collection("processedOperations").document(op.operationId)
        batch.set(
            opMarkerRef,
            mapOf(
                "actorId" to actorId,
                "operationType" to op.operationType,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )

        when (op.operationType) {
            "INVENTORY_ADJUSTMENT" -> {
                val movementRef = db.collection("inventoryMovements").document(op.operationId)
                batch.set(
                    movementRef,
                    mapOf(
                        "productId" to json.getString("productId"),
                        "delta" to json.getLong("delta"),
                        "reason" to json.optString("reason", "ADJUSTMENT"),
                        "actorId" to actorId,
                        "operationId" to op.operationId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            "POS_ORDER" -> {
                val orderRef = db.collection("orders").document(json.getString("orderId"))
                batch.set(
                    orderRef,
                    mapOf(
                        "customerId" to json.optString("customerId", "walk_in_customer"),
                        "sellerId" to actorId,
                        "channel" to "POS",
                        "status" to "COMPLETED",
                        "paymentStatus" to "PAID",
                        "subtotalPaisa" to json.getLong("subtotalPaisa"),
                        "taxPaisa" to json.getLong("taxPaisa"),
                        "discountPaisa" to json.getLong("discountPaisa"),
                        "totalPaisa" to json.getLong("totalPaisa"),
                        "operationId" to op.operationId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }
        batch.commit().await()
    }
}
