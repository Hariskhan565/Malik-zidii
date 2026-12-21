package com.example.data.repositories

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.AccountStatus
import com.example.domain.models.AuditLog
import com.example.domain.models.CustomerProfile
import com.example.domain.models.EmploymentStatus
import com.example.domain.models.SellerProfile
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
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

class StaffRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Admin must be signed in.")

    fun observeUsers(): Flow<List<UserRecord>> =
        db.collection("users")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "users")
                throw error
            }

    fun observeSellers(): Flow<List<SellerProfile>> =
        db.collection("sellers")
            .snapshots()
            .map { snap ->
                snap.toObjects(SellerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.displayName.lowercase() }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "sellers")
                throw error
            }

    fun observeCustomers(): Flow<List<CustomerProfile>> =
        db.collection("customers")
            .snapshots()
            .map { snap ->
                snap.toObjects(CustomerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.displayName.lowercase() }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "customers")
                throw error
            }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        db.collection("auditLogs")
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
                    .take(50)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "auditLogs")
                throw error
            }

    suspend fun promoteUserToSeller(
        targetUser: UserRecord,
        permissions: List<String>
    ): Result<Unit> {
        return try {
            val adminUid = requireUserId()
            require(targetUser.userId.isNotBlank()) { "Target user ID required." }
            require(targetUser.parsedRole != UserRole.ADMIN) { "Cannot demote an Admin account here." }
            val safePermissions = permissions.distinct().take(25)
            val batch = db.batch()
            val userRef = db.collection("users").document(targetUser.userId)
            val sellerRef = db.collection("sellers").document(targetUser.userId)
            val auditRef = db.collection("auditLogs").document(UUID.randomUUID().toString())

            batch.update(
                userRef,
                mapOf(
                    "role" to UserRole.SELLER.name,
                    "accountStatus" to AccountStatus.ACTIVE.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val sellerPayload = mutableMapOf<String, Any>(
                "userId" to targetUser.userId,
                "displayName" to targetUser.name.ifBlank { "Seller" }.take(120),
                "permissions" to safePermissions,
                "employmentStatus" to EmploymentStatus.ACTIVE.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (targetUser.email.isNotBlank()) sellerPayload["email"] = targetUser.email.take(200)
            batch.set(sellerRef, sellerPayload)
            batch.set(
                auditRef,
                mapOf(
                    "actorId" to adminUid,
                    "action" to "CREATE_SELLER",
                    "targetPath" to "sellers/${targetUser.userId}",
                    "summary" to "Promoted ${targetUser.email} to SELLER",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sellers/${targetUser.userId}")
            Result.failure(e)
        }
    }

    suspend fun updateSellerProfile(
        sellerId: String,
        displayName: String,
        email: String,
        permissions: List<String>,
        employmentStatus: EmploymentStatus
    ): Result<Unit> {
        return try {
            val adminUid = requireUserId()
            val updates = mutableMapOf<String, Any>(
                "displayName" to displayName.trim().ifBlank { "Seller" }.take(120),
                "permissions" to permissions.distinct().take(25),
                "employmentStatus" to employmentStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (email.trim().isNotEmpty()) updates["email"] = email.trim().take(200)
            val batch = db.batch()
            batch.update(db.collection("sellers").document(sellerId), updates)
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to adminUid,
                    "action" to "UPDATE_SELLER_PROFILE",
                    "targetPath" to "sellers/$sellerId",
                    "summary" to "Updated seller ${displayName.trim()} (${employmentStatus.name})",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "sellers/$sellerId")
            Result.failure(e)
        }
    }

    suspend fun updateSellerPermissions(sellerId: String, permissions: List<String>): Result<Unit> {
        return try {
            val adminUid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("sellers").document(sellerId),
                mapOf(
                    "permissions" to permissions.distinct().take(25),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to adminUid,
                    "action" to "UPDATE_SELLER_PERMISSIONS",
                    "targetPath" to "sellers/$sellerId",
                    "summary" to "Updated permissions count=${permissions.size}",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "sellers/$sellerId")
            Result.failure(e)
        }
    }

    suspend fun setUserAccountStatus(
        userId: String,
        newStatus: AccountStatus,
        isSeller: Boolean
    ): Result<Unit> {
        return try {
            val adminUid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("users").document(userId),
                mapOf(
                    "accountStatus" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (isSeller) {
                batch.update(
                    db.collection("sellers").document(userId),
                    mapOf(
                        "employmentStatus" to if (newStatus == AccountStatus.ACTIVE) {
                            EmploymentStatus.ACTIVE.name
                        } else {
                            EmploymentStatus.SUSPENDED.name
                        },
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(UUID.randomUUID().toString()),
                mapOf(
                    "actorId" to adminUid,
                    "action" to "SET_ACCOUNT_STATUS",
                    "targetPath" to "users/$userId",
                    "summary" to "Set account status to ${newStatus.name}",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }
}
