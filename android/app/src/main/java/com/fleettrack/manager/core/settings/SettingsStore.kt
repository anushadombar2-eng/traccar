package com.fleettrack.manager.core.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fleettrack.manager.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

data class AppSettings(
    val serverUrl: String = BuildConfig.DEFAULT_SERVER,
    val email: String = "",
    val themeMode: String = "system",
    val distanceUnit: String = "km",
    val speedUnit: String = "kmh",
    val mapStyle: String = "liberty",
)

class SettingsStore(private val context: Context) {
    private val serverKey = stringPreferencesKey("server_url")
    private val emailKey = stringPreferencesKey("email")
    private val themeKey = stringPreferencesKey("theme")
    private val distanceKey = stringPreferencesKey("distance_unit")
    private val speedKey = stringPreferencesKey("speed_unit")
    private val mapStyleKey = stringPreferencesKey("map_style")

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            serverUrl = prefs[serverKey] ?: BuildConfig.DEFAULT_SERVER,
            email = prefs[emailKey] ?: "",
            themeMode = prefs[themeKey] ?: "system",
            distanceUnit = prefs[distanceKey] ?: "km",
            speedUnit = prefs[speedKey] ?: "kmh",
            mapStyle = prefs[mapStyleKey] ?: "liberty",
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun updateServerUrl(value: String) = context.dataStore.edit { it[serverKey] = value }
    suspend fun updateEmail(value: String) = context.dataStore.edit { it[emailKey] = value }
    suspend fun updateTheme(value: String) = context.dataStore.edit { it[themeKey] = value }
    suspend fun updateDistanceUnit(value: String) = context.dataStore.edit { it[distanceKey] = value }
    suspend fun updateSpeedUnit(value: String) = context.dataStore.edit { it[speedKey] = value }
    suspend fun updateMapStyle(value: String) = context.dataStore.edit { it[mapStyleKey] = value }
}