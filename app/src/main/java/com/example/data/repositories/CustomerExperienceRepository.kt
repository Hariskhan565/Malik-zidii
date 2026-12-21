package com.example.data.repositories

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.CartItem
import com.example.domain.models.CheckoutFormState
import com.example.domain.models.CustomerCartDoc
import com.example.domain.models.FavoriteItem
import com.example.domain.models.OrderChannel
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.SavedAddress
import com.example.domain.models.ShopSettings
import com.example.domain.models.SupportRequest
import com.example.domain.usecases.CustomerCommerceRules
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

class CustomerExperienceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in to continue.")

    fun observeCart(userId: String): Flow<CustomerCartDoc?> =
        db.collection("customerCarts").document(userId).snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(CustomerCartDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == userId) handleFirestoreError(unwrapped, OperationType.GET, "customerCarts/$userId")
                throw error
            }

    suspend fun persistCart(items: List<CartItem>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val encoded = CustomerCommerceRules.encodeCartItems(items)
            db.collection("customerCarts").document(uid).set(
                mapOf(
                    "customerId" to uid,
                    "itemsJson" to encoded,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeAddresses(customerId: String): Flow<List<SavedAddress>> =
        db.collection("customerAddresses")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap ->
                snap.toObjects(SavedAddress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.isDefault }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == customerId) handleFirestoreError(unwrapped, OperationType.LIST, "customerAddresses")
                throw error
            }

    suspend fun saveAddress(
        label: String,
        recipientName: String,
        phone: String,
        address: String,
        city: String,
        isDefault: Boolean = false
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val ref = db.collection("customerAddresses").document()
            ref.set(
                mapOf(
                    "customerId" to uid,
                    "label" to label.trim().ifBlank { "Home" }.take(40),
                    "recipientName" to recipientName.trim().take(120),
                    "phone" to phone.trim().take(32),
                    "address" to address.trim().take(400),
                    "city" to city.trim().take(80),
                    "isDefault" to isDefault,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "customerAddresses")
            Result.failure(e)
        }
    }

    suspend fun deleteAddress(addressId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("customerAddresses").document(addressId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeFavorites(customerId: String): Flow<List<FavoriteItem>> =
        db.collection("customerFavorites")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap -> snap.toObjects(FavoriteItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == customerId) handleFirestoreError(unwrapped, OperationType.LIST, "customerFavorites")
                throw error
            }

    suspend fun toggleFavorite(productId: String, currentlyFavoriteId: String?): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (currentlyFavoriteId != null) {
                db.collection("customerFavorites").document(currentlyFavoriteId).delete().await()
            } else {
                val docId = "${uid}_$productId"
                db.collection("customerFavorites").document(docId).set(
                    mapOf(
                        "customerId" to uid,
                        "productId" to productId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeCustomerOrderItems(customerId: String): Flow<List<OrderItemRecord>> =
        db.collection("orderItems")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap -> snap.toObjects(OrderItemRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == customerId) handleFirestoreError(unwrapped, OperationType.LIST, "orderItems")
                throw error
            }

    fun observeSupportRequests(userId: String, isAdmin: Boolean): Flow<List<SupportRequest>> {
        val query = if (isAdmin) db.collection("supportRequests")
        else db.collection("supportRequests").whereEqualTo("customerId", userId)
        return query.snapshots()
            .map { snap ->
                snap.toObjects(SupportRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "supportRequests")
                throw error
            }
    }

    suspend fun submitSupportRequest(
        customerName: String,
        customerPhone: String,
        subject: String,
        message: String
    ): Result<String> {
        return try {
            val uid = requireUserId()
            require(subject.trim().isNotEmpty() && message.trim().isNotEmpty()) {
                "Please enter both subject and message."
            }
            val reqRef = db.collection("supportRequests").document()
            val payload = mutableMapOf<String, Any>(
                "customerId" to uid,
                "customerName" to customerName.trim().ifBlank { "Customer" }.take(120),
                "subject" to subject.trim().take(120),
                "message" to message.trim().take(1000),
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (customerPhone.trim().isNotEmpty()) payload["customerPhone"] = customerPhone.trim().take(32)
            reqRef.set(payload).await()
            notifyShopAdmin(
                title = "New Support Request",
                body = "${subject.trim()} — from ${customerName.trim()}",
                type = "SUPPORT_REQUEST"
            )
            Result.success(reqRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "supportRequests")
            Result.failure(e)
        }
    }

    suspend fun replySupportRequest(
        requestId: String,
        status: String,
        reply: String
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("supportRequests").document(requestId).update(
                mapOf(
                    "status" to status,
                    "adminReply" to reply.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "supportRequests/$requestId")
            Result.failure(e)
        }
    }

    /**
     * Atomic online order submission using a Firestore transaction:
     * - Prevents duplicate orders via processedOperations/{operationId}
     * - Re-reads latest authoritative product sellingPricePaisa, taxRateBps, active, stockQuantity
     * - Recalculates subtotal, tax, delivery fee, and grand total from live database documents
     * - Marks manual digital payments as PENDING_VERIFICATION (never PAID client-side)
     * - Deducts stock atomically if shop settings stockPolicy == "ON_SUBMIT"
     */
    suspend fun submitOnlineOrderTransaction(
        items: List<CartItem>,
        form: CheckoutFormState,
        settings: ShopSettings,
        operationId: String
    ): Result<String> {
        return try {
            val uid = requireUserId()
            CustomerCommerceRules.validateCheckoutForm(form, items).getOrElse { return Result.failure(it) }

            val opRef = db.collection("processedOperations").document(operationId)
            val orderRef = db.collection("orders").document()
            val orderNumber = "MZ-${System.currentTimeMillis() % 1_000_000L}"
            val shouldDeductNow = settings.stockPolicy == "ON_SUBMIT"
            val initialPayStatus = CustomerCommerceRules.initialPaymentStatusForMethod(form.paymentMethod)

            val createdOrderId = db.runTransaction { tx ->
                val opSnap = tx.get(opRef)
                if (opSnap.exists()) {
                    throw IllegalStateException("This order was already submitted. Check My Orders.")
                }

                // Read authoritative product documents first (Firestore requires reads before writes)
                var subtotalPaisa = 0L
                var taxPaisa = 0L
                data class ResolvedLine(
                    val productId: String,
                    val productName: String,
                    val unitPricePaisa: Long,
                    val taxRateBps: Long,
                    val quantity: Long,
                    val currentStock: Long,
                    val lineTotalPaisa: Long
                )
                val resolvedLines = mutableListOf<ResolvedLine>()

                for (item in items) {
                    val prodRef = db.collection("products").document(item.product.id)
                    val snap = tx.get(prodRef)
                    if (!snap.exists() || snap.getBoolean("active") != true) {
                        throw IllegalStateException("${item.product.name} is no longer available.")
                    }
                    val currentStock = snap.getLong("stockQuantity") ?: 0L
                    val sellingPrice = snap.getLong("sellingPricePaisa") ?: 0L
                    val taxRateBps = snap.getLong("taxRateBps") ?: 0L
                    val productName = snap.getString("name") ?: item.product.name
                    if (currentStock < item.quantity) {
                        throw IllegalStateException("$productName has only $currentStock left in stock.")
                    }
                    val lineSub = sellingPrice * item.quantity
                    val lineTax = (lineSub * taxRateBps) / 10_000L
                    subtotalPaisa += lineSub
                    taxPaisa += lineTax
                    resolvedLines.add(
                        ResolvedLine(
                            productId = item.product.id,
                            productName = productName,
                            unitPricePaisa = sellingPrice,
                            taxRateBps = taxRateBps,
                            quantity = item.quantity.toLong(),
                            currentStock = currentStock,
                            lineTotalPaisa = lineSub + lineTax
                        )
                    )
                }

                val effectiveTax = if (taxPaisa == 0L && settings.taxRateBps > 0L) {
                    (subtotalPaisa * settings.taxRateBps) / 10_000L
                } else taxPaisa
                val deliveryFee = when {
                    form.paymentMethod == com.example.domain.models.PaymentMethod.CASH -> 0L
                    settings.deliveryFeePaisa <= 0L -> 0L
                    settings.freeDeliveryAbovePaisa > 0L && (subtotalPaisa + effectiveTax) >= settings.freeDeliveryAbovePaisa -> 0L
                    else -> settings.deliveryFeePaisa
                }
                val totalPaisa = subtotalPaisa + effectiveTax + deliveryFee

                tx.set(
                    opRef,
                    mapOf(
                        "actorId" to uid,
                        "operationType" to "ONLINE_ORDER",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val orderPayload = mutableMapOf<String, Any>(
                    "customerId" to uid,
                    "orderNumber" to orderNumber,
                    "customerName" to form.customerName.trim().take(120),
                    "customerPhone" to form.customerPhone.trim().take(32),
                    "deliveryAddress" to form.deliveryAddress.trim().take(400),
                    "deliveryCity" to form.deliveryCity.trim().take(80),
                    "deliveryNotes" to form.deliveryNotes.trim().take(400),
                    "deliveryFeePaisa" to deliveryFee,
                    "paymentMethod" to form.paymentMethod.name,
                    "stockDeducted" to shouldDeductNow,
                    "channel" to OrderChannel.ONLINE.name,
                    "status" to OrderStatus.PENDING.name,
                    "paymentStatus" to initialPayStatus,
                    "subtotalPaisa" to subtotalPaisa,
                    "taxPaisa" to effectiveTax,
                    "discountPaisa" to 0L,
                    "totalPaisa" to totalPaisa,
                    "amountPaidPaisa" to 0L,
                    "balanceDuePaisa" to totalPaisa,
                    "operationId" to operationId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (form.paymentReference.trim().isNotEmpty()) {
                    orderPayload["paymentReference"] = form.paymentReference.trim().take(128)
                }
                if (form.paymentProofNote.trim().isNotEmpty()) {
                    orderPayload["paymentProofNote"] = form.paymentProofNote.trim().take(300)
                }
                tx.set(orderRef, orderPayload)

                for (line in resolvedLines) {
                    tx.set(
                        db.collection("orderItems").document(),
                        mapOf(
                            "orderId" to orderRef.id,
                            "customerId" to uid,
                            "productId" to line.productId,
                            "productName" to line.productName.take(160),
                            "unitPricePaisa" to line.unitPricePaisa,
                            "quantity" to line.quantity,
                            "taxRateBps" to line.taxRateBps,
                            "lineTotalPaisa" to line.lineTotalPaisa,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (shouldDeductNow) {
                        tx.update(
                            db.collection("products").document(line.productId),
                            mapOf(
                                "stockQuantity" to (line.currentStock - line.quantity),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                if (CustomerCommerceRules.isManualDigitalPayment(form.paymentMethod)) {
                    val payPayload = mutableMapOf<String, Any>(
                        "orderId" to orderRef.id,
                        "customerId" to uid,
                        "recordedBy" to uid,
                        "amountPaisa" to totalPaisa,
                        "method" to form.paymentMethod.name,
                        "status" to "PENDING",
                        "operationId" to operationId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    if (form.paymentReference.trim().isNotEmpty()) payPayload["reference"] = form.paymentReference.trim().take(128)
                    if (form.paymentProofNote.trim().isNotEmpty()) payPayload["proofNote"] = form.paymentProofNote.trim().take(300)
                    tx.set(db.collection("payments").document(), payPayload)
                }

                orderNumber
            }.await()

            // Clear persisted cart after success
            persistCart(emptyList())

            // Notify Admin (best effort, never fails committed order)
            notifyShopAdmin(
                title = if (CustomerCommerceRules.isManualDigitalPayment(form.paymentMethod)) {
                    "New Order & Payment Proof"
                } else {
                    "New Online Order"
                },
                body = "$createdOrderId by ${form.customerName.trim()} (${form.paymentMethod.label})",
                type = if (CustomerCommerceRules.isManualDigitalPayment(form.paymentMethod)) "PAYMENT_PROOF" else "NEW_ORDER"
            )

            Result.success(createdOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "orders")
            Result.failure(e)
        }
    }

    suspend fun requestOrderCancellation(orderId: String, reason: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("orders").document(orderId).update(
                mapOf(
                    "cancellationReason" to reason.trim().ifBlank { "Customer requested cancellation" }.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            notifyShopAdmin(
                title = "Cancellation Requested",
                body = "Order #${orderId.takeLast(6).uppercase()}: ${reason.trim().ifBlank { "Customer request" }}",
                type = "CANCELLATION_REQUEST"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(e)
        }
    }

    private suspend fun notifyShopAdmin(title: String, body: String, type: String) {
        runCatching {
            val boot = db.collection("shop").document("bootstrap").get().await()
            val ownerUid = boot.getString("ownerUid") ?: return
            db.collection("notifications").document().set(
                mapOf(
                    "recipientUserId" to ownerUid,
                    "title" to title.take(120),
                    "body" to body.take(500),
                    "type" to type,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }
}
