package com.example.data.repositories

import android.os.Build
import com.example.core.common.ShopConstants
import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.domain.models.SessionStatus
import com.example.domain.models.UserSession
import com.google.firebase.Timestamp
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
import java.util.Date

class SessionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before managing sessions.")

    fun observeSessions(userId: String, isAdmin: Boolean): Flow<List<UserSession>> {
        val query = if (isAdmin) {
            db.collection("userSessions")
        } else {
            db.collection("userSessions").whereEqualTo("userId", userId)
        }
        return query.snapshots()
            .map { snap ->
                snap.toObjects(UserSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastHeartbeatAt?.seconds ?: 0L }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreErrorOrRethrow()
                if (auth.currentUser != null) handleFirestoreError(unwrapped, OperationType.LIST, "userSessions")
                throw error
            }
    }

    suspend fun startSession(sessionId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + ShopConstants.SESSION_TTL_MILLIS))
            db.collection("userSessions").document(sessionId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to "${Build.MANUFACTURER} ${Build.MODEL}".take(120),
                        "appVersion" to ShopConstants.APP_VERSION,
                        "sessionStatus" to SessionStatus.ACTIVE.name,
                        "startedAt" to FieldValue.serverTimestamp(),
                        "lastHeartbeatAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expiresAt
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "userSessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun sendHeartbeat(sessionId: String): Result<Unit> {
        return try {
            requireUserId()
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + ShopConstants.SESSION_TTL_MILLIS))
            db.collection("userSessions").document(sessionId)
                .update(
                    mapOf(
                        "lastHeartbeatAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expiresAt,
                        "sessionStatus" to SessionStatus.ACTIVE.name
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "userSessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun revokeSession(sessionId: String): Result<Unit> {
        return try {
            requireUserId()
            val expiredNow = Timestamp(Date(System.currentTimeMillis() - 1000L))
            db.collection("userSessions").document(sessionId)
                .update(
                    mapOf(
                        "sessionStatus" to SessionStatus.REVOKED.name,
                        "expiresAt" to expiredNow
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "userSessions/$sessionId")
            Result.failure(e)
        }
    }
}
