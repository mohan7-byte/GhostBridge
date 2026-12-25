package com.ghostbridge.app.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.util.UUID

object BridgeJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    inline fun <reified T> envelope(type: String, payload: T, id: String = UUID.randomUUID().toString()): BridgeEnvelope {
        val element = instance.encodeToJsonElement(payload)
        return BridgeEnvelope(
            type = type,
            id = id,
            payload = if (element is JsonObject) element else buildJsonObject { }
        )
    }

    fun emptyEnvelope(type: String, id: String = UUID.randomUUID().toString()): BridgeEnvelope =
        BridgeEnvelope(type = type, id = id, payload = buildJsonObject { })

    inline fun <reified T> decodePayload(envelope: BridgeEnvelope): T =
        instance.decodeFromJsonElement(envelope.payload)

    fun encodeLine(envelope: BridgeEnvelope): String =
        instance.encodeToString(BridgeEnvelope.serializer(), envelope)

    fun decodeLine(line: String): BridgeEnvelope =
        instance.decodeFromString(BridgeEnvelope.serializer(), line)
}

@Serializable
data class BridgeEnvelope(
    val type: String,
    val id: String = "",
    val payload: JsonObject = buildJsonObject { }
)

object MessageType {
    // Keepalive
    const val PING = "PING"
    const val PONG = "PONG"

    // Telemetry & status
    const val REQUEST_TELEMETRY = "REQUEST_TELEMETRY"
    const val TELEMETRY = "TELEMETRY"
    const val COMMAND_RESULT = "COMMAND_RESULT"

    // Screen-off & Ghost-touch guard
    const val SCREEN_OFF = "SCREEN_OFF"
    const val SCREEN_WAKE = "SCREEN_WAKE"
    const val TEST_SCREEN_OFF = "TEST_SCREEN_OFF"
    const val SET_GHOST_GUARD = "SET_GHOST_GUARD"

    // Music & Media
    const val MEDIA_STATE = "MEDIA_STATE"
    const val MEDIA_CONTROL = "MEDIA_CONTROL"
    const val MEDIA_SEEK = "MEDIA_SEEK"
    const val SET_MEDIA_VOLUME = "SET_MEDIA_VOLUME"
    const val ADJUST_MEDIA_VOLUME = "ADJUST_MEDIA_VOLUME"
    const val LAUNCH_APP = "LAUNCH_APP"

    // Quick Controls & Utilities
    const val SET_MOBILE_DATA = "SET_MOBILE_DATA"
    const val SET_TORCH = "SET_TORCH"
    const val SET_RINGER_MODE = "SET_RINGER_MODE"
    const val CLIPBOARD_PUSH = "CLIPBOARD_PUSH"
    const val CLIPBOARD_PULL = "CLIPBOARD_PULL"
    const val CLIPBOARD_DATA = "CLIPBOARD_DATA"
    const val FIND_DEVICE_START = "FIND_DEVICE_START"
    const val FIND_DEVICE_STOP = "FIND_DEVICE_STOP"

    // Reserved for Milestone 2 (Calling & OTP/Notifications)
    const val CALL_STATE = "CALL_STATE"
    const val ALERT_EVENT = "ALERT_EVENT"

    // Reserved for Milestone 3 (Hotspot + Scrcpy Mirroring)
    const val START_MIRROR = "START_MIRROR"
    const val STOP_MIRROR = "STOP_MIRROR"
    const val MIRROR_STATUS = "MIRROR_STATUS"
}

@Serializable
data class PingPayload(
    val sentAtMs: Long
)

@Serializable
data class HostTelemetry(
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val signalLevel: Int = 0, // 0..4
    val networkType: String = "Unknown",
    val mobileDataEnabled: Boolean = false,
    val hotspotEnabled: Boolean = false,
    val shizukuAvailable: Boolean = false,
    val shizukuAuthorized: Boolean = false,
    val shizukuBound: Boolean = false,
    val shizukuUid: Int = -1,
    val ghostGuardEnabled: Boolean = true,
    val screenInteractive: Boolean = true,
    val torchOn: Boolean = false,
    val ringerMode: RingerMode = RingerMode.NORMAL,
    val mediaVolume: Int = 0,
    val mediaMaxVolume: Int = 15,
    val findAlarmActive: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val deviceModel: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class MediaState(
    val hasActiveSession: Boolean = false,
    val packageName: String = "",
    val appName: String = "",
    val title: String = "Nothing playing",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val positionUpdatedAtMs: Long = 0L,
    val volume: Int = 0,
    val maxVolume: Int = 15
)

@Serializable
enum class MediaAction {
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS
}

@Serializable
data class MediaControlPayload(
    val action: MediaAction
)

@Serializable
data class MediaSeekPayload(
    val positionMs: Long
)

@Serializable
data class VolumePayload(
    val volume: Int = 0,
    val delta: Int = 0
)

@Serializable
data class BoolTogglePayload(
    val enabled: Boolean
)

@Serializable
data class RingerPayload(
    val mode: RingerMode
)

@Serializable
data class LaunchAppPayload(
    val packageName: String
)

@Serializable
data class ClipboardPayload(
    val text: String
)

@Serializable
data class CommandResultPayload(
    val action: String,
    val success: Boolean,
    val message: String = ""
)

@Serializable
data class QuickAppEntry(
    val label: String,
    val packageName: String
)
