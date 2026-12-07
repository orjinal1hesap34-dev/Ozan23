package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.radarSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "oran_radar_settings",
)

data class RadarSettings(
    val autoScanEnabled: Boolean = false,
    val autoScanIntervalSec: Int = 5,
    val signalConfidenceThreshold: Int = 75,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val preferAccessibility: Boolean = true,
)

class RadarSettingsRepository(private val context: Context) {

    val settingsFlow: Flow<RadarSettings> = context.radarSettingsDataStore.data.map { prefs ->
        RadarSettings(
            autoScanEnabled = prefs[KEY_AUTOSCAN_ENABLED] ?: false,
            autoScanIntervalSec = (prefs[KEY_AUTOSCAN_INTERVAL] ?: 5).coerceIn(5, 30),
            signalConfidenceThreshold = (prefs[KEY_SIGNAL_THRESHOLD] ?: 75).coerceIn(60, 95),
            vibrationEnabled = prefs[KEY_VIBRATION_ENABLED] ?: true,
            soundEnabled = prefs[KEY_SOUND_ENABLED] ?: true,
            preferAccessibility = prefs[KEY_PREFER_ACCESSIBILITY] ?: true,
        )
    }

    suspend fun setAutoScanEnabled(enabled: Boolean) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_AUTOSCAN_ENABLED] = enabled
        }
    }

    suspend fun setAutoScanInterval(seconds: Int) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_AUTOSCAN_INTERVAL] = seconds.coerceIn(5, 30)
        }
    }

    suspend fun setSignalConfidenceThreshold(threshold: Int) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_SIGNAL_THRESHOLD] = threshold.coerceIn(60, 95)
        }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_VIBRATION_ENABLED] = enabled
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_SOUND_ENABLED] = enabled
        }
    }

    suspend fun setPreferAccessibility(enabled: Boolean) {
        context.radarSettingsDataStore.edit { prefs ->
            prefs[KEY_PREFER_ACCESSIBILITY] = enabled
        }
    }

    companion object {
        private val KEY_AUTOSCAN_ENABLED = booleanPreferencesKey("autoscan_enabled")
        private val KEY_AUTOSCAN_INTERVAL = intPreferencesKey("autoscan_interval_sec")
        private val KEY_SIGNAL_THRESHOLD = intPreferencesKey("signal_confidence_threshold")
        private val KEY_VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        private val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        private val KEY_PREFER_ACCESSIBILITY = booleanPreferencesKey("prefer_accessibility")
    }
}
