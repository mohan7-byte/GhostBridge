package com.ghostbridge.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
    val autoStopHotspotOnMirrorExit: Boolean = false,
    val mirrorMaxSize: Int = 720, // 0 = Native, 480, 640, 720, 1080
    val mirrorMaxFps: Int = 30,  // 24, 30, 60
    val mirrorBitRate: Int = 2_000_000, // 1M, 2M, 4M, 8M
    val mirrorFillScreen: Boolean = false,
    val autoPlayOnLaunch: Boolean = true,
    val mirrorAllNotifications: Boolean = true,
    val localAdbPort: Int = 5555,
    val peekPreset: String = "FAST",
    val peekWidth: Int = 300,
    val peekQuality: Int = 35,
    val peekFormat: String = "WEBP",
    val peekGrayscale: Boolean = false,
    val peekAutoIntervalMs: Long = 1000L,
    val callBridgeEnabled: Boolean = false,
    val hostPhoneNumber: String = "",
    val controllerPhoneNumber: String = "",
    val bridgeCarrier: String = "JIO", // "JIO" or "GSM" (Airtel/Vi/BSNL)
    val themePalette: String = "INDIGO", // "INDIGO", "BLUE", "SAGE", "TERRACOTTA"
    val darkMode: Boolean = false,
    val quickApps: List<QuickAppEntry> = defaultQuickApps
) {
    companion object {
        val defaultQuickApps = listOf(
            QuickAppEntry("LiteBeat", "com.mohan.litebeat"),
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
        val AUTO_STOP_HOTSPOT = booleanPreferencesKey("auto_stop_hotspot_on_exit")
        val MIRROR_MAX_SIZE = intPreferencesKey("mirror_max_size")
        val MIRROR_MAX_FPS = intPreferencesKey("mirror_max_fps")
        val MIRROR_BITRATE = intPreferencesKey("mirror_bitrate")
        val MIRROR_FILL_SCREEN = booleanPreferencesKey("mirror_fill_screen")
        val AUTO_PLAY_ON_LAUNCH = booleanPreferencesKey("auto_play_on_launch")
        val MIRROR_ALL_NOTIFS = booleanPreferencesKey("mirror_all_notifs")
        val LOCAL_ADB_PORT = intPreferencesKey("local_adb_port")
        val PEEK_PRESET = stringPreferencesKey("peek_preset")
        val PEEK_WIDTH = intPreferencesKey("peek_width")
        val PEEK_QUALITY = intPreferencesKey("peek_quality")
        val PEEK_FORMAT = stringPreferencesKey("peek_format")
        val PEEK_GRAYSCALE = booleanPreferencesKey("peek_grayscale")
        val PEEK_AUTO_INTERVAL = longPreferencesKey("peek_auto_interval_ms")
        val CALL_BRIDGE_ENABLED = booleanPreferencesKey("call_bridge_enabled")
        val HOST_PHONE_NUMBER = stringPreferencesKey("host_phone_number")
        val CONTROLLER_PHONE_NUMBER = stringPreferencesKey("controller_phone_number")
        val BRIDGE_CARRIER = stringPreferencesKey("bridge_carrier")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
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
            autoStopHotspotOnMirrorExit = prefs[Keys.AUTO_STOP_HOTSPOT] ?: false,
            mirrorMaxSize = prefs[Keys.MIRROR_MAX_SIZE] ?: 720,
            mirrorMaxFps = (prefs[Keys.MIRROR_MAX_FPS] ?: 30).coerceIn(15, 60),
            mirrorBitRate = (prefs[Keys.MIRROR_BITRATE] ?: 2_000_000).coerceIn(500_000, 12_000_000),
            mirrorFillScreen = prefs[Keys.MIRROR_FILL_SCREEN] ?: false,
            autoPlayOnLaunch = prefs[Keys.AUTO_PLAY_ON_LAUNCH] ?: true,
            mirrorAllNotifications = prefs[Keys.MIRROR_ALL_NOTIFS] ?: true,
            localAdbPort = (prefs[Keys.LOCAL_ADB_PORT] ?: 5555).coerceIn(1, 65535),
            peekPreset = prefs[Keys.PEEK_PRESET] ?: "FAST",
            peekWidth = (prefs[Keys.PEEK_WIDTH] ?: 300).coerceIn(140, 720),
            peekQuality = (prefs[Keys.PEEK_QUALITY] ?: 35).coerceIn(10, 85),
            peekFormat = prefs[Keys.PEEK_FORMAT] ?: "WEBP",
            peekGrayscale = prefs[Keys.PEEK_GRAYSCALE] ?: false,
            peekAutoIntervalMs = (prefs[Keys.PEEK_AUTO_INTERVAL] ?: 250L).coerceIn(120L, 5000L),
            callBridgeEnabled = prefs[Keys.CALL_BRIDGE_ENABLED] ?: false,
            hostPhoneNumber = prefs[Keys.HOST_PHONE_NUMBER].orEmpty(),
            controllerPhoneNumber = prefs[Keys.CONTROLLER_PHONE_NUMBER].orEmpty(),
            bridgeCarrier = prefs[Keys.BRIDGE_CARRIER] ?: "JIO",
            themePalette = prefs[Keys.THEME_PALETTE] ?: "INDIGO",
            darkMode = prefs[Keys.DARK_MODE] ?: false,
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

    suspend fun setAutoStopHotspotOnMirrorExit(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_STOP_HOTSPOT] = enabled }
    }

    suspend fun setMirrorQuality(maxSize: Int, maxFps: Int, bitRate: Int) {
        context.dataStore.edit {
            it[Keys.MIRROR_MAX_SIZE] = maxSize
            it[Keys.MIRROR_MAX_FPS] = maxFps.coerceIn(15, 60)
            it[Keys.MIRROR_BITRATE] = bitRate.coerceIn(500_000, 12_000_000)
        }
    }

    suspend fun setMirrorFillScreen(fill: Boolean) {
        context.dataStore.edit { it[Keys.MIRROR_FILL_SCREEN] = fill }
    }

    suspend fun setAutoPlayOnLaunch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_ON_LAUNCH] = enabled }
    }

    suspend fun setMirrorAllNotifications(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MIRROR_ALL_NOTIFS] = enabled }
    }

    suspend fun setLocalAdbPort(port: Int) {
        context.dataStore.edit { it[Keys.LOCAL_ADB_PORT] = port.coerceIn(1, 65535) }
    }

    suspend fun setPeekSettings(
        preset: String,
        width: Int,
        quality: Int,
        format: String,
        grayscale: Boolean,
        autoIntervalMs: Long
    ) {
        context.dataStore.edit {
            it[Keys.PEEK_PRESET] = preset
            it[Keys.PEEK_WIDTH] = width.coerceIn(140, 720)
            it[Keys.PEEK_QUALITY] = quality.coerceIn(10, 85)
            it[Keys.PEEK_FORMAT] = format
            it[Keys.PEEK_GRAYSCALE] = grayscale
            it[Keys.PEEK_AUTO_INTERVAL] = autoIntervalMs.coerceIn(120L, 5000L)
        }
    }

    suspend fun setCallBridgeSettings(
        enabled: Boolean,
        hostNumber: String,
        controllerNumber: String,
        carrier: String
    ) {
        context.dataStore.edit {
            it[Keys.CALL_BRIDGE_ENABLED] = enabled
            it[Keys.HOST_PHONE_NUMBER] = hostNumber.trim()
            it[Keys.CONTROLLER_PHONE_NUMBER] = controllerNumber.trim()
            it[Keys.BRIDGE_CARRIER] = if (carrier == "GSM") "GSM" else "JIO"
        }
    }

    suspend fun setThemePalette(paletteId: String) {
        context.dataStore.edit { it[Keys.THEME_PALETTE] = paletteId }
    }

    suspend fun setDarkMode(dark: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = dark }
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
