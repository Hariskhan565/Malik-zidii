package com.example.features.authentication

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.common.ShopConstants
import com.example.core.common.UiState
import com.example.core.network.unwrapFirestoreErrorOrRethrow
import com.example.data.repositories.AuthRepository
import com.example.data.repositories.SessionRepository
import com.example.domain.models.ShopConfig
import com.example.domain.models.UserRecord
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class SessionViewModel(
    private val authRepository: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val firebaseUser: FirebaseUser
) : ViewModel() {

    val sessionId: String = "sess-${firebaseUser.uid.take(12)}-${UUID.randomUUID().toString().take(8)}"

    val userState: StateFlow<UiState<UserRecord?>> = authRepository.observeUserRecord(firebaseUser.uid)
        .map<UserRecord?, UiState<UserRecord?>> { UiState.Success(it) }
        .catch { error ->
            val root = error.unwrapFirestoreErrorOrRethrow()
            emit(UiState.Error(root.message ?: "Failed to load user record"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val bootstrapState: StateFlow<ShopConfig?> = authRepository.observeShopBootstrap()
        .catch { emit(null) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val isEligibleForOwnerBootstrap: Boolean =
        firebaseUser.email.equals(ShopConstants.OWNER_BOOTSTRAP_EMAIL, ignoreCase = true)

    init {
        viewModelScope.launch {
            authRepository.ensureUserProfileOnLogin(firebaseUser)
            sessionRepository.startSession(sessionId)
            // Heartbeat loop every 90 seconds so online presence expires cleanly when idle/offline
            while (isActive) {
                delay(90_000L)
                sessionRepository.sendHeartbeat(sessionId)
            }
        }
    }

    fun claimOwnerAdminBootstrap() {
        viewModelScope.launch {
            _isBusy.value = true
            _actionMessage.value = null
            val result = authRepository.bootstrapOwnerAdmin()
            _isBusy.value = false
            _actionMessage.value = result.fold(
                onSuccess = { "Owner Admin role activated and bootstrap locked." },
                onFailure = { it.localizedMessage ?: "Bootstrap failed." }
            )
        }
    }

    fun updateProfile(name: String, phone: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = authRepository.updateProfile(name, phone)
            _isBusy.value = false
            _actionMessage.value = result.fold(
                onSuccess = { "Profile updated." },
                onFailure = { it.localizedMessage ?: "Profile update failed." }
            )
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }
}
