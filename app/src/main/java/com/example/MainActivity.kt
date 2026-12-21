package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.common.AppContainer
import com.example.core.common.UiState
import com.example.domain.models.AccountStatus
import com.example.domain.models.UserRole
import com.example.features.admin.AdminShell
import com.example.features.admin.AdminViewModel
import com.example.features.authentication.AuthScreen
import com.example.features.authentication.SessionViewModel
import com.example.features.authentication.signOutSafely
import com.example.features.customers.CustomerShell
import com.example.features.customers.CustomerViewModel
import com.example.features.sellers.CommerceViewModel
import com.example.features.sellers.SellerShell
import com.example.ui.theme.MalikZidiiTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as MalikZidiiApp).container
        setContent {
            MalikZidiiTheme {
                MalikZidiiRoot(container = container)
            }
        }
    }
}

@Composable
private fun MalikZidiiRoot(container: AppContainer) {
    val auth = container.auth
    var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedRoleHost(container = container, firebaseUser = user)
        }
    }
}

@Composable
private fun AuthenticatedRoleHost(
    container: AppContainer,
    firebaseUser: FirebaseUser
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val sessionViewModel: SessionViewModel = viewModel(
        key = "session_${firebaseUser.uid}",
        factory = viewModelFactory {
            initializer {
                SessionViewModel(
                    authRepository = container.authRepository,
                    sessionRepository = container.sessionRepository,
                    firebaseUser = firebaseUser
                )
            }
        }
    )

    val userState by sessionViewModel.userState.collectAsStateWithLifecycle()
    val bootstrap by sessionViewModel.bootstrapState.collectAsStateWithLifecycle()
    val isBootstrapping by sessionViewModel.isBusy.collectAsStateWithLifecycle()
    val actionMessage by sessionViewModel.actionMessage.collectAsStateWithLifecycle()

    val doSignOut: () -> Unit = {
        signOutSafely(credentialManager = credentialManager, scope = scope)
    }

    when (val state = userState) {
        is UiState.Loading -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }

        is UiState.Error -> Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Unable to verify account", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(state.message, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = doSignOut) { Text(stringResource(R.string.sign_out)) }
            }
        }

        is UiState.Success -> {
            val record = state.data
            if (record == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Setting up your verified account…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (record.parsedStatus == AccountStatus.DEACTIVATED) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Account Deactivated", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.auth_error_deactivated), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = doSignOut) { Text(stringResource(R.string.sign_out)) }
                    }
                }
            } else {
                when (record.parsedRole) {
                    UserRole.ADMIN -> {
                        val adminVm: AdminViewModel = viewModel(
                            key = "admin_${firebaseUser.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    AdminViewModel(
                                        catalogRepository = container.catalogRepository,
                                        staffRepository = container.staffRepository,
                                        orderRepository = container.orderRepository,
                                        financeRepository = container.financeRepository,
                                        customerExperienceRepository = container.customerExperienceRepository,
                                        sessionRepository = container.sessionRepository,
                                        offlineRepository = container.offlineRepository,
                                        currentAdminUid = firebaseUser.uid
                                    )
                                }
                            }
                        )
                        AdminShell(
                            viewModel = adminVm,
                            currentUser = record,
                            sessionMessage = actionMessage,
                            onClearSessionMessage = sessionViewModel::clearMessage,
                            onSignOut = doSignOut
                        )
                    }

                    UserRole.SELLER -> {
                        val sellerVm: CommerceViewModel = viewModel(
                            key = "seller_${firebaseUser.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    CommerceViewModel(
                                        catalogRepository = container.catalogRepository,
                                        orderRepository = container.orderRepository,
                                        offlineRepository = container.offlineRepository,
                                        financeRepository = container.financeRepository,
                                        staffRepository = container.staffRepository,
                                        userId = firebaseUser.uid,
                                        isStaff = true
                                    )
                                }
                            }
                        )
                        SellerShell(
                            viewModel = sellerVm,
                            currentUser = record,
                            sessionMessage = actionMessage,
                            onClearSessionMessage = sessionViewModel::clearMessage,
                            onSignOut = doSignOut
                        )
                    }

                    UserRole.CUSTOMER -> {
                        val customerVm: CustomerViewModel = viewModel(
                            key = "customer_${firebaseUser.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    CustomerViewModel(
                                        catalogRepository = container.catalogRepository,
                                        orderRepository = container.orderRepository,
                                        customerExperienceRepository = container.customerExperienceRepository,
                                        financeRepository = container.financeRepository,
                                        userId = firebaseUser.uid,
                                        initialName = record.name,
                                        initialPhone = record.phone
                                    )
                                }
                            }
                        )
                        val canBootstrap = sessionViewModel.isEligibleForOwnerBootstrap && (bootstrap?.initialized != true)
                        CustomerShell(
                            viewModel = customerVm,
                            currentUser = record,
                            showBootstrapAdminCard = canBootstrap,
                            isBootstrapping = isBootstrapping,
                            sessionMessage = actionMessage,
                            onClearSessionMessage = sessionViewModel::clearMessage,
                            onClaimOwnerAdmin = sessionViewModel::claimOwnerAdminBootstrap,
                            onUpdateProfile = sessionViewModel::updateProfile,
                            onSignOut = doSignOut
                        )
                    }
                }
            }
        }
    }
}
