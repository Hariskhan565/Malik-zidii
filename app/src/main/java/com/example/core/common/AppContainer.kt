package com.example.core.common

import android.content.Context
import androidx.room.Room
import com.example.R
import com.example.core.database.MalikZidiiDatabase
import com.example.core.sync.OutboxSyncEngine
import com.example.data.local.AppPreferences
import com.example.data.repositories.AuthRepository
import com.example.data.repositories.CatalogRepository
import com.example.data.repositories.CustomerExperienceRepository
import com.example.data.repositories.FinanceRepository
import com.example.data.repositories.OfflineRepository
import com.example.data.repositories.OrderRepository
import com.example.data.repositories.SessionRepository
import com.example.data.repositories.StaffRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val databaseId: String = appContext.getString(R.string.firestore_database_id)

    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId).apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
        }
    }

    val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    val localDatabase: MalikZidiiDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            MalikZidiiDatabase::class.java,
            "malik_zidii_local.db"
        ).fallbackToDestructiveMigration(false).build()
    }

    val preferences: AppPreferences by lazy { AppPreferences(appContext) }

    val authRepository: AuthRepository by lazy { AuthRepository(firestore, auth) }
    val catalogRepository: CatalogRepository by lazy {
        CatalogRepository(firestore, auth, localDatabase.productCacheDao())
    }
    val staffRepository: StaffRepository by lazy { StaffRepository(firestore, auth) }
    val orderRepository: OrderRepository by lazy { OrderRepository(firestore, auth) }
    val financeRepository: FinanceRepository by lazy { FinanceRepository(firestore, auth) }
    val customerExperienceRepository: CustomerExperienceRepository by lazy {
        CustomerExperienceRepository(firestore, auth)
    }
    val sessionRepository: SessionRepository by lazy { SessionRepository(firestore, auth) }
    val syncEngine: OutboxSyncEngine by lazy {
        OutboxSyncEngine(firestore, localDatabase.outboxDao(), localDatabase.localSalesDao())
    }
    val offlineRepository: OfflineRepository by lazy {
        OfflineRepository(
            outboxDao = localDatabase.outboxDao(),
            localSalesDao = localDatabase.localSalesDao(),
            productCacheDao = localDatabase.productCacheDao(),
            syncEngine = syncEngine,
            auth = auth
        )
    }
}
