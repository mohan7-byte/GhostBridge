package com.ghostbridge.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.DeviceRole
import com.ghostbridge.app.data.model.QuickAppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ghostbridge_prefs")

data class UserSettings(
    val role: DeviceRole = DeviceRole.UNSET,
    val hostMacAddress: String? = null,
    val hostDeviceName: String? = null,
    val ghostTouchGuardEnabled: Boolean = true,
    val lowBatteryThreshold: Int = 15,
    val highBatteryThreshold: Int = 90,
    val autoConnectEnabled: Boolean = true,
    val useExternalScrcpy: Boolean = false,
    val quickApps: List<QuickAppEntry> = defaultQuickApps
) {
    companion object {
        val defaultQuickApps = listOf(
            QuickAppEntry("Spotify", "com.spotify.music"),
            QuickAppEntry("YT Music", "com.google.android.apps.youtube.music"),
            QuickAppEntry("MIUI Music", "com.miui.player"),
            QuickAppEntry("VLC", "org.videolan.vlc")
        )
    }
}

class AppPreferences(private val context: Context) {
    private object Keys {
        val ROLE = stringPreferencesKey("device_role")
        val HOST_MAC = stringPreferencesKey("host_mac")
        val HOST_NAME = stringPreferencesKey("host_name")
        val GHOST_GUARD = booleanPreferencesKey("ghost_guard_enabled")
        val LOW_BATTERY = intPreferencesKey("low_battery_threshold")
        val HIGH_BATTERY = intPreferencesKey("high_battery_threshold")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect_enabled")
        val EXTERNAL_SCRCPY = booleanPreferencesKey("use_external_scrcpy")
        val QUICK_APPS = stringPreferencesKey("quick_apps_json")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val roleRaw = prefs[Keys.ROLE]
        val role = runCatching {
            if (roleRaw != null) DeviceRole.valueOf(roleRaw) else DeviceRole.UNSET
        }.getOrDefault(DeviceRole.UNSET)

        val quickAppsRaw = prefs[Keys.QUICK_APPS]
        val quickApps = if (quickAppsRaw.isNullOrBlank()) {
            UserSettings.defaultQuickApps
        } else {
            runCatching {
                BridgeJson.instance.decodeFromString(
                    ListSerializer(QuickAppEntry.serializer()),
                    quickAppsRaw
                )
            }.getOrDefault(UserSettings.defaultQuickApps)
        }

        UserSettings(
            role = role,
            hostMacAddress = prefs[Keys.HOST_MAC],
            hostDeviceName = prefs[Keys.HOST_NAME],
            ghostTouchGuardEnabled = prefs[Keys.GHOST_GUARD] ?: true,
            lowBatteryThreshold = (prefs[Keys.LOW_BATTERY] ?: 15).coerceIn(5, 50),
            highBatteryThreshold = (prefs[Keys.HIGH_BATTERY] ?: 90).coerceIn(60, 100),
            autoConnectEnabled = prefs[Keys.AUTO_CONNECT] ?: true,
            useExternalScrcpy = prefs[Keys.EXTERNAL_SCRCPY] ?: false,
            quickApps = quickApps
        )
    }

    suspend fun setRole(role: DeviceRole) {
        context.dataStore.edit { it[Keys.ROLE] = role.name }
    }

    suspend fun setHostDevice(name: String, macAddress: String) {
        context.dataStore.edit {
            it[Keys.HOST_NAME] = name
            it[Keys.HOST_MAC] = macAddress
        }
    }

    suspend fun setGhostTouchGuard(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GHOST_GUARD] = enabled }
    }

    suspend fun setBatteryThresholds(low: Int, high: Int) {
        context.dataStore.edit {
            it[Keys.LOW_BATTERY] = low.coerceIn(5, 50)
            it[Keys.HIGH_BATTERY] = high.coerceIn(60, 100)
        }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CONNECT] = enabled }
    }

    suspend fun setUseExternalScrcpy(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EXTERNAL_SCRCPY] = enabled }
    }

    suspend fun addQuickApp(entry: QuickAppEntry, currentList: List<QuickAppEntry>) {
        val cleaned = currentList.filterNot { it.packageName == entry.packageName } + entry
        saveQuickApps(cleaned)
    }

    suspend fun removeQuickApp(packageName: String, currentList: List<QuickAppEntry>) {
        saveQuickApps(currentList.filterNot { it.packageName == packageName })
    }

    private suspend fun saveQuickApps(list: List<QuickAppEntry>) {
        val encoded = BridgeJson.instance.encodeToString(
            ListSerializer(QuickAppEntry.serializer()),
            list
        )
        context.dataStore.edit { it[Keys.QUICK_APPS] = encoded }
    }
}
