package com.example.data.repositories

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.CartItem
import com.example.domain.models.InvoiceRecord
import com.example.domain.models.OrderChannel
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethod
import com.example.domain.models.PaymentStatus
import com.example.domain.usecases.PricingCalculator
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
import java.util.UUID

class OrderRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before managing orders.")

    fun observeOrdersForCustomer(customerId: String): Flow<List<OrderRecord>> =
        db.collection("orders")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap ->
                snap.toObjects(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == customerId) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "orders")
                }
                throw error
            }

    fun observeAllOrdersForStaff(): Flow<List<OrderRecord>> =
        db.collection("orders")
            .snapshots()
            .map { snap ->
                snap.toObjects(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "orders")
                throw error
            }

    fun observeInvoicesForCustomer(customerId: String): Flow<List<InvoiceRecord>> =
        db.collection("invoices")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap ->
                snap.toObjects(InvoiceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == customerId) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "invoices")
                }
                throw error
            }

    suspend fun placeOnlineOrder(
        items: List<CartItem>,
        operationId: String = UUID.randomUUID().toString()
    ): Result<String> {
        return try {
            val uid = requireUserId()
            require(items.isNotEmpty()) { "Cart is empty." }
            val totals = PricingCalculator.calculateTotals(items)
            val orderRef = db.collection("orders").document()
            val opRef = db.collection("processedOperations").document(operationId)
            val batch = db.batch()

            batch.set(
                opRef,
                mapOf(
                    "actorId" to uid,
                    "operationType" to "ONLINE_ORDER",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                orderRef,
                mapOf(
                    "customerId" to uid,
                    "channel" to OrderChannel.ONLINE.name,
                    "status" to OrderStatus.PENDING.name,
                    "paymentStatus" to PaymentStatus.UNPAID.name,
                    "subtotalPaisa" to totals.subtotalPaisa,
                    "taxPaisa" to totals.taxPaisa,
                    "discountPaisa" to totals.discountPaisa,
                    "totalPaisa" to totals.totalPaisa,
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            items.forEach { cartItem ->
                val itemRef = db.collection("orderItems").document()
                batch.set(
                    itemRef,
                    mapOf(
                        "orderId" to orderRef.id,
                        "customerId" to uid,
                        "productId" to cartItem.product.id,
                        "productName" to cartItem.product.name.take(160),
                        "unitPricePaisa" to cartItem.product.sellingPricePaisa,
                        "quantity" to cartItem.quantity.toLong(),
                        "taxRateBps" to cartItem.product.taxRateBps,
                        "lineTotalPaisa" to (cartItem.lineSubtotalPaisa + cartItem.lineTaxPaisa),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(orderRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "orders")
            Result.failure(e)
        }
    }

    suspend fun createPosSale(
        items: List<CartItem>,
        paymentMethod: PaymentMethod,
        customerId: String = "walk_in_customer",
        discountPaisa: Long = 0L,
        discountType: String = "NONE",
        amountPaidPaisa: Long? = null,
        paymentReference: String = "",
        costPriceMap: Map<String, Long> = emptyMap(),
        requireCustomerOnCredit: Boolean = true,
        operationId: String = UUID.randomUUID().toString()
    ): Result<String> {
        return try {
            val staffUid = requireUserId()
            require(items.isNotEmpty()) { "Add at least one item to bill." }
            val totals = PricingCalculator.calculateTotals(items, discountPaisa)
            val paid = (amountPaidPaisa ?: totals.totalPaisa).coerceIn(0L, totals.totalPaisa)
            val balanceDue = (totals.totalPaisa - paid).coerceAtLeast(0L)
            if (balanceDue > 0L && customerId == "walk_in_customer" && requireCustomerOnCredit) {
                return Result.failure(
                    IllegalArgumentException("Sales leaving a balance require selecting a customer.")
                )
            }
            val payStatus = when {
                totals.totalPaisa == 0L || balanceDue == 0L -> PaymentStatus.PAID.name
                paid == 0L -> PaymentStatus.UNPAID.name
                else -> PaymentStatus.PARTIAL.name
            }

            val orderRef = db.collection("orders").document()
            val invoiceRef = db.collection("invoices").document()
            val opRef = db.collection("processedOperations").document(operationId)
            val invoiceNumber = "MZ-${System.currentTimeMillis() % 1_000_000L}"

            val batch = db.batch()
            batch.set(
                opRef,
                mapOf(
                    "actorId" to staffUid,
                    "operationType" to "POS_SALE",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                orderRef,
                mapOf(
                    "customerId" to customerId,
                    "sellerId" to staffUid,
                    "assignedSellerId" to staffUid,
                    "channel" to OrderChannel.POS.name,
                    "status" to OrderStatus.COMPLETED.name,
                    "paymentStatus" to payStatus,
                    "subtotalPaisa" to totals.subtotalPaisa,
                    "taxPaisa" to totals.taxPaisa,
                    "discountPaisa" to totals.discountPaisa,
                    "discountType" to discountType,
                    "totalPaisa" to totals.totalPaisa,
                    "amountPaidPaisa" to paid,
                    "balanceDuePaisa" to balanceDue,
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                invoiceRef,
                mapOf(
                    "orderId" to orderRef.id,
                    "customerId" to customerId,
                    "sellerId" to staffUid,
                    "invoiceNumber" to invoiceNumber,
                    "subtotalPaisa" to totals.subtotalPaisa,
                    "taxPaisa" to totals.taxPaisa,
                    "discountPaisa" to totals.discountPaisa,
                    "totalPaisa" to totals.totalPaisa,
                    "status" to if (balanceDue == 0L) "PAID" else "ISSUED",
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            if (paid > 0L) {
                val paymentPayload = mutableMapOf<String, Any>(
                    "orderId" to orderRef.id,
                    "invoiceId" to invoiceRef.id,
                    "customerId" to customerId,
                    "recordedBy" to staffUid,
                    "amountPaisa" to paid,
                    "method" to paymentMethod.name,
                    "status" to "VERIFIED",
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (paymentReference.trim().isNotEmpty()) {
                    paymentPayload["reference"] = paymentReference.trim().take(128)
                }
                batch.set(db.collection("payments").document(), paymentPayload)
            }
            if (balanceDue > 0L) {
                batch.set(
                    db.collection("customerLedger").document(),
                    mapOf(
                        "customerId" to customerId,
                        "entryType" to "INVOICE",
                        "amountPaisa" to balanceDue,
                        "balanceAfterPaisa" to balanceDue,
                        "referenceId" to orderRef.id,
                        "operationId" to operationId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("orderStatusEvents").document(),
                mapOf(
                    "orderId" to orderRef.id,
                    "fromStatus" to "NEW",
                    "toStatus" to OrderStatus.COMPLETED.name,
                    "actorId" to staffUid,
                    "note" to "POS invoice $invoiceNumber ($payStatus)",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            items.forEach { cartItem ->
                val itemRef = db.collection("orderItems").document()
                val costSnapshot = costPriceMap[cartItem.product.id] ?: 0L
                batch.set(
                    itemRef,
                    mapOf(
                        "orderId" to orderRef.id,
                        "customerId" to customerId,
                        "productId" to cartItem.product.id,
                        "productName" to cartItem.product.name.take(160),
                        "unitPricePaisa" to cartItem.product.sellingPricePaisa,
                        "costPriceSnapshotPaisa" to costSnapshot,
                        "quantity" to cartItem.quantity.toLong(),
                        "taxRateBps" to cartItem.product.taxRateBps,
                        "lineTotalPaisa" to (cartItem.lineSubtotalPaisa + cartItem.lineTaxPaisa),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    db.collection("products").document(cartItem.product.id),
                    mapOf(
                        "stockQuantity" to FieldValue.increment(-cartItem.quantity.toLong()),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    db.collection("inventoryMovements").document(),
                    mapOf(
                        "productId" to cartItem.product.id,
                        "delta" to -cartItem.quantity.toLong(),
                        "reason" to "SALE",
                        "referenceId" to orderRef.id,
                        "actorId" to staffUid,
                        "operationId" to operationId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(invoiceNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "orders")
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(
        orderId: String,
        fromStatus: String,
        nextStatus: OrderStatus,
        note: String = ""
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("orders").document(orderId),
                mapOf(
                    "status" to nextStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val eventPayload = mutableMapOf<String, Any>(
                "orderId" to orderId,
                "fromStatus" to fromStatus,
                "toStatus" to nextStatus.name,
                "actorId" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (note.trim().isNotEmpty()) eventPayload["note"] = note.trim().take(300)
            batch.set(db.collection("orderStatusEvents").document(), eventPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(e)
        }
    }

    suspend fun transitionOrderWithStockPolicy(
        orderId: String,
        fromStatus: String,
        nextStatus: OrderStatus,
        note: String = "",
        cancellationReason: String = ""
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val orderRef = db.collection("orders").document(orderId)
            val itemsSnap = db.collection("orderItems").whereEqualTo("orderId", orderId).get().await()

            db.runTransaction { tx ->
                val orderSnap = tx.get(orderRef)
                if (!orderSnap.exists()) throw IllegalStateException("Order not found.")
                val alreadyDeducted = orderSnap.getBoolean("stockDeducted") == true
                val shouldDeduct = com.example.domain.usecases.CustomerCommerceRules
                    .shouldDeductStockOnTransition(nextStatus, alreadyDeducted)
                val shouldRestore = com.example.domain.usecases.CustomerCommerceRules
                    .shouldRestoreStockOnCancelOrReturn(nextStatus, alreadyDeducted)

                val productSnaps = itemsSnap.documents.mapNotNull { itemDoc ->
                    val pid = itemDoc.getString("productId") ?: return@mapNotNull null
                    val qty = itemDoc.getLong("quantity") ?: 0L
                    val prodRef = db.collection("products").document(pid)
                    Triple(prodRef, tx.get(prodRef), qty)
                }

                if (shouldDeduct) {
                    for ((prodRef, prodSnap, qty) in productSnaps) {
                        val currentStock = prodSnap.getLong("stockQuantity") ?: 0L
                        if (currentStock < qty) {
                            throw IllegalStateException("Insufficient stock for ${prodSnap.getString("name") ?: prodRef.id} ($currentStock left).")
                        }
                        tx.update(
                            prodRef,
                            mapOf(
                                "stockQuantity" to (currentStock - qty),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        val opId = UUID.randomUUID().toString()
                        tx.set(
                            db.collection("inventoryMovements").document(opId),
                            mapOf(
                                "productId" to prodRef.id,
                                "delta" to -qty,
                                "reason" to "SALE",
                                "referenceId" to orderId,
                                "actorId" to uid,
                                "operationId" to opId,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                } else if (shouldRestore) {
                    for ((prodRef, prodSnap, qty) in productSnaps) {
                        val currentStock = prodSnap.getLong("stockQuantity") ?: 0L
                        tx.update(
                            prodRef,
                            mapOf(
                                "stockQuantity" to (currentStock + qty),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        val opId = UUID.randomUUID().toString()
                        tx.set(
                            db.collection("inventoryMovements").document(opId),
                            mapOf(
                                "productId" to prodRef.id,
                                "delta" to qty,
                                "reason" to "RETURN",
                                "referenceId" to orderId,
                                "actorId" to uid,
                                "operationId" to opId,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val nextDeducted = when {
                    shouldDeduct -> true
                    shouldRestore -> false
                    else -> alreadyDeducted
                }
                val orderUpdates = mutableMapOf<String, Any>(
                    "status" to nextStatus.name,
                    "stockDeducted" to nextDeducted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cancellationReason.trim().isNotEmpty()) {
                    orderUpdates["cancellationReason"] = cancellationReason.trim().take(300)
                }
                tx.update(orderRef, orderUpdates)

                val eventPayload = mutableMapOf<String, Any>(
                    "orderId" to orderId,
                    "fromStatus" to fromStatus,
                    "toStatus" to nextStatus.name,
                    "actorId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val finalNote = note.ifBlank { cancellationReason }.trim()
                if (finalNote.isNotEmpty()) eventPayload["note"] = finalNote.take(300)
                tx.set(db.collection("orderStatusEvents").document(), eventPayload)

                val custId = orderSnap.getString("customerId").orEmpty()
                if (custId.isNotBlank() && custId != "walk_in_customer") {
                    tx.set(
                        db.collection("notifications").document(),
                        mapOf(
                            "recipientUserId" to custId,
                            "title" to "Order ${nextStatus.name.replace("_", " ")}",
                            "body" to "Order #${orderId.takeLast(6).uppercase()} is now ${nextStatus.name.replace("_", " ")}.",
                            "type" to "ORDER_UPDATE",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(e)
        }
    }

    suspend fun verifyPayment(
        paymentId: String,
        orderId: String,
        customerId: String,
        amountPaisa: Long,
        orderTotalPaisa: Long,
        approved: Boolean,
        note: String = ""
    ): Result<Unit> {
        return try {
            requireUserId()
            val payRef = db.collection("payments").document(paymentId)
            val orderRef = db.collection("orders").document(orderId)

            db.runTransaction { tx ->
                val paySnap = tx.get(payRef)
                if (!paySnap.exists()) {
                    throw IllegalStateException("Payment record no longer exists.")
                }
                val currentPayStatus = paySnap.getString("status").orEmpty()
                if (!currentPayStatus.equals("PENDING", ignoreCase = true)) {
                    throw IllegalStateException("Payment was already processed ($currentPayStatus).")
                }

                val orderSnap = tx.get(orderRef)
                if (!orderSnap.exists()) {
                    throw IllegalStateException("Order no longer exists.")
                }
                val authoritativeTotal = orderSnap.getLong("totalPaisa") ?: orderTotalPaisa
                val existingPaid = orderSnap.getLong("amountPaidPaisa") ?: 0L
                val authoritativeAmount = paySnap.getLong("amountPaisa") ?: amountPaisa

                val payStatus = if (approved) "VERIFIED" else "REJECTED"
                val payUpdates = mutableMapOf<String, Any>("status" to payStatus)
                if (note.trim().isNotEmpty()) payUpdates["proofNote"] = note.trim().take(300)
                tx.update(payRef, payUpdates)

                val newPaid = if (approved) {
                    (existingPaid + authoritativeAmount.coerceAtLeast(0L)).coerceIn(0L, authoritativeTotal)
                } else {
                    existingPaid.coerceIn(0L, authoritativeTotal)
                }
                val newBalance = (authoritativeTotal - newPaid).coerceAtLeast(0L)
                val nextOrderPayStatus = when {
                    approved && newBalance == 0L -> "PAID"
                    approved && newPaid > 0L -> "PARTIAL"
                    !approved && newPaid > 0L -> "PARTIAL"
                    else -> "REJECTED"
                }

                val orderUpdates = mutableMapOf<String, Any>(
                    "paymentStatus" to nextOrderPayStatus,
                    "amountPaidPaisa" to newPaid,
                    "balanceDuePaisa" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.update(orderRef, orderUpdates)

                val orderNumber = orderSnap.getString("orderNumber")?.takeIf { it.isNotBlank() }
                    ?: "#${orderId.takeLast(6).uppercase()}"
                if (customerId.isNotBlank() && customerId != "walk_in_customer") {
                    tx.set(
                        db.collection("notifications").document(),
                        mapOf(
                            "recipientUserId" to customerId,
                            "title" to if (approved) "Payment Verified" else "Payment Rejected",
                            "body" to if (approved) {
                                "Payment for order $orderNumber has been verified."
                            } else {
                                "Payment for order $orderNumber was rejected. ${note.trim()}"
                            }.take(500),
                            "type" to if (approved) "PAYMENT_VERIFIED" else "PAYMENT_REJECTED",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "payments/$paymentId")
            Result.failure(e)
        }
    }

    suspend fun assignOrderToSeller(orderId: String, sellerId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("orders").document(orderId),
                mapOf(
                    "assignedSellerId" to sellerId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("notifications").document(),
                mapOf(
                    "recipientUserId" to sellerId,
                    "title" to "New Assigned Order",
                    "body" to "Order #${orderId.takeLast(6).uppercase()} has been assigned to you.",
                    "type" to "ORDER_ASSIGNED",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to uid,
                    "action" to "ASSIGN_ORDER",
                    "targetPath" to "orders/$orderId",
                    "summary" to "Assigned order to seller $sellerId",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(e)
        }
    }
}
