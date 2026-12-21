package com.example.data.repositories

import com.example.core.common.ShopConstants
import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.AccountStatus
import com.example.domain.models.ShopConfig
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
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

class AuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeUserRecord(userId: String): Flow<UserRecord?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(UserRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(unwrapped, OperationType.GET, "users/$userId")
                }
                throw error
            }

    fun observeShopBootstrap(): Flow<ShopConfig?> =
        db.collection("shop").document("bootstrap")
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(ShopConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) {
                    handleFirestoreError(unwrapped, OperationType.GET, "shop/bootstrap")
                }
                throw error
            }

    suspend fun ensureUserProfileOnLogin(user: FirebaseUser): Result<Unit> {
        val docRef = db.collection("users").document(user.uid)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = (user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")
                    ?: "Malik Zidii User").take(120)
                val safeEmail = (user.email ?: "unknown@malikzidii.local").take(200)
                val payload = mapOf(
                    "userId" to user.uid,
                    "name" to safeName,
                    "email" to safeEmail,
                    "role" to UserRole.CUSTOMER.name,
                    "accountStatus" to AccountStatus.ACTIVE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val status = snap.getString("accountStatus") ?: AccountStatus.ACTIVE.name
                if (status == AccountStatus.ACTIVE.name) {
                    docRef.update(
                        mapOf(
                            "updatedAt" to FieldValue.serverTimestamp(),
                            "lastLoginAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(name: String, phone: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val trimmedName = name.trim()
            require(trimmedName.isNotEmpty() && trimmedName.length <= 120) { "Name must be 1-120 characters." }
            val trimmedPhone = phone.trim()
            require(trimmedPhone.length <= 32) { "Phone must be at most 32 characters." }
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val updates = mutableMapOf<String, Any>(
                "name" to trimmedName,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (trimmedPhone.isNotEmpty()) {
                updates["phone"] = trimmedPhone
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * One-time atomic owner Admin bootstrap.
     * Backend Firestore rules enforce:
     * 1) request.auth.token.email == 'mhariskhan231@gmail.com' && email_verified == true
     * 2) !exists(/shop/bootstrap)
     * 3) admins/{uid} and shop/bootstrap created atomically in the same batch
     */
    suspend fun bootstrapOwnerAdmin(): Result<Unit> {
        return try {
            val user = auth.currentUser ?: error("Sign in with Google first.")
            val email = user.email ?: error("Google account email missing.")
            require(email.equals(ShopConstants.OWNER_BOOTSTRAP_EMAIL, ignoreCase = true)) {
                "Only the authorized shop owner email can claim the one-time Admin bootstrap."
            }
            val batch = db.batch()
            val adminRef = db.collection("admins").document(user.uid)
            val bootstrapRef = db.collection("shop").document("bootstrap")
            val userRef = db.collection("users").document(user.uid)
            val auditRef = db.collection("auditLogs").document(UUID.randomUUID().toString())

            batch.set(
                adminRef,
                mapOf(
                    "userId" to user.uid,
                    "email" to email,
                    "bootstrappedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                bootstrapRef,
                mapOf(
                    "ownerUid" to user.uid,
                    "initialized" to true,
                    "shopName" to "Malik Zidii",
                    "currency" to "PKR",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "role" to UserRole.ADMIN.name,
                    "accountStatus" to AccountStatus.ACTIVE.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                auditRef,
                mapOf(
                    "actorId" to user.uid,
                    "action" to "BOOTSTRAP_ADMIN",
                    "targetPath" to "admins/${user.uid}",
                    "summary" to "One-time single-shop owner Admin bootstrap completed",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "shop/bootstrap")
            Result.failure(e)
        }
    }
}
