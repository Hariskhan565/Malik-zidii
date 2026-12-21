package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "malik_zidii_prefs")

class AppPreferences(private val context: Context) {
    private val receiptWidthKey = intPreferencesKey("receipt_width_mm")
    private val activeDeviceNameKey = stringPreferencesKey("device_name")

    val receiptWidthMm: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[receiptWidthKey] ?: 58
    }

    val deviceLabel: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[activeDeviceNameKey] ?: android.os.Build.MODEL
    }

    suspend fun setReceiptWidthMm(mm: Int) {
        context.dataStore.edit { prefs ->
            prefs[receiptWidthKey] = if (mm == 80) 80 else 58
        }
    }
}
