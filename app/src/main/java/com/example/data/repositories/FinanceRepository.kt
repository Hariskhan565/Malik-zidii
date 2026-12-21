package com.example.data.repositories

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.CustomerLedgerEntry
import com.example.domain.models.ExpenseCategory
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.InventoryMovement
import com.example.domain.models.NotificationRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderStatusEvent
import com.example.domain.models.PaymentMethod
import com.example.domain.models.PaymentRecord
import com.example.domain.models.ProductVariant
import com.example.domain.models.ShopSettings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class FinanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing financial records.")

    fun observeExpenses(): Flow<List<ExpenseRecord>> =
        db.collection("expenses").snapshots()
            .map { snap ->
                snap.toObjects(ExpenseRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "expenses")
                throw error
            }

    fun observePayments(): Flow<List<PaymentRecord>> =
        db.collection("payments").snapshots()
            .map { snap ->
                snap.toObjects(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "payments")
                throw error
            }

    fun observeOrderItems(): Flow<List<OrderItemRecord>> =
        db.collection("orderItems").snapshots()
            .map { snap ->
                snap.toObjects(OrderItemRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "orderItems")
                throw error
            }

    fun observeOrderStatusEvents(): Flow<List<OrderStatusEvent>> =
        db.collection("orderStatusEvents").snapshots()
            .map { snap ->
                snap.toObjects(OrderStatusEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "orderStatusEvents")
                throw error
            }

    fun observeInventoryMovements(): Flow<List<InventoryMovement>> =
        db.collection("inventoryMovements").snapshots()
            .map { snap ->
                snap.toObjects(InventoryMovement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "inventoryMovements")
                throw error
            }

    fun observeCustomerLedger(): Flow<List<CustomerLedgerEntry>> =
        db.collection("customerLedger").snapshots()
            .map { snap ->
                snap.toObjects(CustomerLedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "customerLedger")
                throw error
            }

    fun observeNotifications(userId: String, isAdmin: Boolean): Flow<List<NotificationRecord>> {
        val query = if (isAdmin) db.collection("notifications")
        else db.collection("notifications").whereEqualTo("recipientUserId", userId)
        return query.snapshots()
            .map { snap ->
                snap.toObjects(NotificationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "notifications")
                throw error
            }
    }

    fun observeProductVariants(): Flow<List<ProductVariant>> =
        db.collection("productVariants").snapshots()
            .map { snap ->
                snap.toObjects(ProductVariant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "productVariants")
                throw error
            }

    fun observeShopSettings(): Flow<ShopSettings> =
        db.collection("shop").document("settings").snapshots()
            .map { snap ->
                if (!snap.exists()) ShopSettings()
                else snap.toObject(ShopSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: ShopSettings()
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.GET, "shop/settings")
                throw error
            }

    suspend fun addExpense(
        category: ExpenseCategory,
        description: String,
        amountPaisa: Long,
        expenseDate: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    ): Result<String> {
        return try {
            val uid = requireUserId()
            require(description.trim().isNotEmpty() && description.length <= 300) { "Description required (1-300 chars)." }
            require(amountPaisa > 0L) { "Amount must be greater than zero." }
            val opId = UUID.randomUUID().toString()
            val ref = db.collection("expenses").document()
            val batch = db.batch()
            batch.set(
                db.collection("processedOperations").document(opId),
                mapOf("actorId" to uid, "operationType" to "EXPENSE", "createdAt" to FieldValue.serverTimestamp())
            )
            batch.set(
                ref,
                mapOf(
                    "category" to category.name,
                    "description" to description.trim(),
                    "amountPaisa" to amountPaisa,
                    "recordedBy" to uid,
                    "expenseDate" to expenseDate,
                    "operationId" to opId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to uid,
                    "action" to "ADD_EXPENSE",
                    "targetPath" to "expenses/${ref.id}",
                    "summary" to "${category.label}: ${description.trim()} ($amountPaisa paisa)",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "expenses")
            Result.failure(e)
        }
    }

    suspend fun recordAdditionalPayment(
        orderId: String,
        customerId: String,
        currentPaidPaisa: Long,
        orderTotalPaisa: Long,
        amountPaisa: Long,
        method: PaymentMethod,
        reference: String = "",
        proofNote: String = ""
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            require(amountPaisa > 0L) { "Payment amount must be positive." }
            val opId = UUID.randomUUID().toString()
            val newPaid = (currentPaidPaisa + amountPaisa).coerceAtMost(orderTotalPaisa)
            val newBalance = (orderTotalPaisa - newPaid).coerceAtLeast(0L)
            val newPayStatus = if (newBalance == 0L) "PAID" else "PARTIAL"

            val payload = mutableMapOf<String, Any>(
                "orderId" to orderId,
                "customerId" to customerId,
                "recordedBy" to uid,
                "amountPaisa" to amountPaisa,
                "method" to method.name,
                "status" to "VERIFIED",
                "operationId" to opId,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (reference.trim().isNotEmpty()) payload["reference"] = reference.trim().take(128)
            if (proofNote.trim().isNotEmpty()) payload["proofNote"] = proofNote.trim().take(300)

            val batch = db.batch()
            batch.set(
                db.collection("processedOperations").document(opId),
                mapOf("actorId" to uid, "operationType" to "PAYMENT", "createdAt" to FieldValue.serverTimestamp())
            )
            batch.set(db.collection("payments").document(), payload)
            batch.update(
                db.collection("orders").document(orderId),
                mapOf(
                    "amountPaidPaisa" to newPaid,
                    "balanceDuePaisa" to newBalance,
                    "paymentStatus" to newPayStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("customerLedger").document(),
                mapOf(
                    "customerId" to customerId,
                    "entryType" to "PAYMENT",
                    "amountPaisa" to amountPaisa,
                    "balanceAfterPaisa" to newBalance,
                    "referenceId" to orderId,
                    "operationId" to opId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "payments")
            Result.failure(e)
        }
    }

    suspend fun saveShopSettings(settings: ShopSettings): Result<Unit> {
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "shopName" to settings.shopName.trim().ifBlank { "Malik Zidii" }.take(120),
                "address" to settings.address.trim().take(300),
                "phone" to settings.phone.trim().take(32),
                "openingHours" to settings.openingHours.trim().take(200),
                "currency" to "PKR",
                "taxRateBps" to settings.taxRateBps.coerceIn(0L, 10_000L),
                "deliveryFeePaisa" to settings.deliveryFeePaisa.coerceIn(0L, 10_000_000L),
                "freeDeliveryAbovePaisa" to settings.freeDeliveryAbovePaisa.coerceIn(0L, 100_000_000L),
                "supportPhone" to settings.supportPhone.trim().take(32),
                "supportWhatsApp" to settings.supportWhatsApp.trim().take(32),
                "paymentInstructionsBank" to settings.paymentInstructionsBank.trim().take(400),
                "paymentInstructionsJazzCash" to settings.paymentInstructionsJazzCash.trim().take(400),
                "paymentInstructionsEasypaisa" to settings.paymentInstructionsEasypaisa.trim().take(400),
                "stockPolicy" to if (settings.stockPolicy == "ON_SUBMIT") "ON_SUBMIT" else "ON_CONFIRM",
                "enabledOnlinePaymentMethods" to settings.enabledOnlinePaymentMethods.distinct().take(10),
                "receiptFooter" to settings.receiptFooter.trim().take(300),
                "allowNegativeStock" to settings.allowNegativeStock,
                "maxSellerDiscountPercent" to settings.maxSellerDiscountPercent.coerceIn(0L, 100L),
                "requireCustomerOnCredit" to settings.requireCustomerOnCredit,
                "printerWidthMm" to if (settings.printerWidthMm == 80L) 80L else 58L,
                "notificationsEnabled" to settings.notificationsEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection("shop").document("settings"), payload)
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to uid,
                    "action" to "UPDATE_SETTINGS",
                    "targetPath" to "shop/settings",
                    "summary" to "Updated shop settings (negativeStock=${settings.allowNegativeStock})",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "shop/settings")
            Result.failure(e)
        }
    }

    suspend fun createNotification(
        recipientUserId: String,
        title: String,
        body: String,
        type: String = "INFO"
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("notifications").document().set(
                mapOf(
                    "recipientUserId" to recipientUserId,
                    "title" to title.take(120),
                    "body" to body.take(500),
                    "type" to type.take(40),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "notifications")
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "notifications/$notificationId")
            Result.failure(e)
        }
    }
}
