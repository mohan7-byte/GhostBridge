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
    const val MEDIA_ART = "MEDIA_ART"
    const val MEDIA_CONTROL = "MEDIA_CONTROL"
    const val MEDIA_SEEK = "MEDIA_SEEK"
    const val MEDIA_QUEUE = "MEDIA_QUEUE"
    const val MEDIA_SKIP_TO_QUEUE = "MEDIA_SKIP_TO_QUEUE"
    const val MEDIA_SEARCH_PLAY = "MEDIA_SEARCH_PLAY"
    const val MEDIA_BROWSE_REQUEST = "MEDIA_BROWSE_REQUEST"
    const val MEDIA_BROWSE_RESULT = "MEDIA_BROWSE_RESULT"
    const val MEDIA_PLAY_ID = "MEDIA_PLAY_ID"
    const val SET_MEDIA_VOLUME = "SET_MEDIA_VOLUME"
    const val ADJUST_MEDIA_VOLUME = "ADJUST_MEDIA_VOLUME"
    const val LAUNCH_APP = "LAUNCH_APP"

    // Quick Controls & Utilities
    const val SET_MOBILE_DATA = "SET_MOBILE_DATA"
    const val SET_HOTSPOT = "SET_HOTSPOT"
    const val SET_USB_TETHER = "SET_USB_TETHER"
    const val SET_WIFI = "SET_WIFI"
    const val SET_TORCH = "SET_TORCH"
    const val SET_RINGER_MODE = "SET_RINGER_MODE"
    const val LOCK_PHONE = "LOCK_PHONE"
    const val WAKE_PHONE = "WAKE_PHONE"
    const val GET_RECENT_APPS = "GET_RECENT_APPS"
    const val RECENT_APPS_RESULT = "RECENT_APPS_RESULT"
    const val CLOSE_APP = "CLOSE_APP"
    const val CLEAR_RECENT_APPS = "CLEAR_RECENT_APPS"
    const val RESTART_SHIZUKU = "RESTART_SHIZUKU"
    const val CLIPBOARD_PUSH = "CLIPBOARD_PUSH"
    const val CLIPBOARD_PULL = "CLIPBOARD_PULL"
    const val CLIPBOARD_DATA = "CLIPBOARD_DATA"
    const val FIND_DEVICE_START = "FIND_DEVICE_START"
    const val FIND_DEVICE_STOP = "FIND_DEVICE_STOP"

    // Milestone 2 (Calling & OTP/Notifications)
    const val GET_CONTACTS = "GET_CONTACTS"
    const val CONTACTS_RESULT = "CONTACTS_RESULT"
    const val GET_CALL_LOG = "GET_CALL_LOG"
    const val CALL_LOG_RESULT = "CALL_LOG_RESULT"
    const val DIAL_NUMBER = "DIAL_NUMBER"
    const val CALL_ACTION = "CALL_ACTION"
    const val CALL_STATE = "CALL_STATE"
    // Hybrid Remote Call Audio Bridge
    const val BRIDGE_OUTGOING_CALL = "BRIDGE_OUTGOING_CALL"
    const val BRIDGE_INCOMING_ACCEPT = "BRIDGE_INCOMING_ACCEPT"
    const val BRIDGE_INCOMING_DECLINE = "BRIDGE_INCOMING_DECLINE"
    const val BRIDGE_HANGUP_ALL = "BRIDGE_HANGUP_ALL"
    const val BRIDGE_SETUP_FORWARDING = "BRIDGE_SETUP_FORWARDING"
    const val BRIDGE_STATE_UPDATE = "BRIDGE_STATE_UPDATE"
    const val ALERT_EVENT = "ALERT_EVENT"
    const val GET_SMS_INBOX = "GET_SMS_INBOX"
    const val SMS_INBOX_RESULT = "SMS_INBOX_RESULT"
    const val NOTIFICATION_DISMISS = "NOTIFICATION_DISMISS"
    const val NOTIFICATION_DISMISSED_REMOTE = "NOTIFICATION_DISMISSED_REMOTE"
    const val NOTIFICATION_ACTION = "NOTIFICATION_ACTION"

    // Milestone 3 (Hotspot + Scrcpy Mirroring)
    const val START_MIRROR = "START_MIRROR"
    const val STOP_MIRROR = "STOP_MIRROR"
    const val MIRROR_STATUS = "MIRROR_STATUS"

    // Bluetooth Peek Mode + Text/UI Dump Control (Zero Hotspot)
    const val PEEK_CAPTURE = "PEEK_CAPTURE"
    const val PEEK_FRAME = "PEEK_FRAME"
    const val PEEK_START_STREAM = "PEEK_START_STREAM"
    const val PEEK_TAP = "PEEK_TAP"
    const val PEEK_SWIPE = "PEEK_SWIPE"
    const val PEEK_TEXT = "PEEK_TEXT"
    const val PEEK_KEYCODE = "PEEK_KEYCODE"
    const val PEEK_DUMP_UI = "PEEK_DUMP_UI"
    const val PEEK_UI_ELEMENTS = "PEEK_UI_ELEMENTS"
    const val PEEK_STOP = "PEEK_STOP"

    // LiteBeat Direct Library & Screen-Off Playback Bridge
    const val LB_GET_SONGS = "LB_GET_SONGS"
    const val LB_SONGS_RESULT = "LB_SONGS_RESULT"
    const val LB_GET_PLAYLISTS = "LB_GET_PLAYLISTS"
    const val LB_PLAYLISTS_RESULT = "LB_PLAYLISTS_RESULT"
    const val LB_GET_PLAYLIST_SONGS = "LB_GET_PLAYLIST_SONGS"
    const val LB_PLAYLIST_SONGS_RESULT = "LB_PLAYLIST_SONGS_RESULT"
    const val LB_PLAY_SONG = "LB_PLAY_SONG"
    const val LB_PLAY_PLAYLIST = "LB_PLAY_PLAYLIST"
    const val LB_CONTROL = "LB_CONTROL"
    const val LB_STATUS = "LB_STATUS"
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
    val wifiEnabled: Boolean = false,
    val hotspotEnabled: Boolean = false,
    val usbTetherEnabled: Boolean = false,
    val shizukuAvailable: Boolean = false,
    val shizukuAuthorized: Boolean = false,
    val shizukuBound: Boolean = false,
    val shizukuUid: Int = -1,
    val isDefaultDialer: Boolean = false,
    val ghostGuardEnabled: Boolean = true,
    val screenInteractive: Boolean = true,
    val keyguardLocked: Boolean = false,
    val displayBlanked: Boolean = false,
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
    val maxVolume: Int = 15,
    val albumArtHash: String = ""
)

@Serializable
data class MediaArtPayload(
    val hash: String,
    val base64Jpeg: String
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
data class MediaQueueItem(
    val queueId: Long,
    val title: String,
    val artist: String = ""
)

@Serializable
data class MediaQueuePayload(
    val packageName: String = "",
    val activeQueueItemId: Long = -1L,
    val items: List<MediaQueueItem> = emptyList()
)

@Serializable
data class MediaSkipQueuePayload(
    val queueId: Long
)

@Serializable
data class MediaSearchPlayPayload(
    val query: String,
    val packageName: String = ""
)

@Serializable
data class MediaBrowseRequestPayload(
    val packageName: String = "",
    val parentId: String = ""
)

@Serializable
data class MediaBrowseItem(
    val mediaId: String,
    val title: String,
    val subtitle: String = "",
    val browsable: Boolean = false,
    val playable: Boolean = false
)

@Serializable
data class MediaBrowseResultPayload(
    val packageName: String = "",
    val parentId: String = "",
    val available: Boolean = false,
    val message: String = "",
    val items: List<MediaBrowseItem> = emptyList()
)

@Serializable
data class MediaPlayIdPayload(
    val packageName: String = "",
    val mediaId: String
)

@Serializable
data class RecentAppEntry(
    val packageName: String,
    val label: String,
    val taskId: Int = -1
)

@Serializable
data class RecentAppsResultPayload(
    val apps: List<RecentAppEntry> = emptyList()
)

@Serializable
data class CloseAppPayload(
    val packageName: String,
    val taskId: Int = -1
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
    val packageName: String,
    val autoPlay: Boolean = false
)

@Serializable
data class RestartShizukuPayload(
    val port: Int = 5555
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

// --- Milestone 2: Calling ---

@Serializable
enum class CallStatus {
    IDLE,
    RINGING,
    DIALING,
    ACTIVE
}

@Serializable
enum class CallActionType {
    ACCEPT,
    REJECT_OR_END,
    TOGGLE_MUTE,
    TOGGLE_SPEAKER
}

@Serializable
enum class CallLogType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED
}

@Serializable
data class ContactEntry(
    val name: String,
    val number: String
)

@Serializable
data class ContactsQueryPayload(
    val query: String = "",
    val limit: Int = 40
)

@Serializable
data class ContactsResultPayload(
    val query: String = "",
    val contacts: List<ContactEntry> = emptyList()
)

@Serializable
data class CallLogEntry(
    val name: String = "",
    val number: String,
    val type: CallLogType = CallLogType.INCOMING,
    val timestampMs: Long = 0L,
    val durationSec: Long = 0L
)

@Serializable
data class CallLogQueryPayload(
    val limit: Int = 30
)

@Serializable
data class CallLogResultPayload(
    val entries: List<CallLogEntry> = emptyList()
)

@Serializable
data class DialPayload(
    val number: String
)

@Serializable
data class CallActionPayload(
    val action: CallActionType
)

@Serializable
data class CallStatePayload(
    val state: CallStatus = CallStatus.IDLE,
    val number: String = "",
    val contactName: String = "",
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val startedAtMs: Long = 0L
)

// --- Hybrid Remote Call Audio Bridge ---

@Serializable
enum class BridgeCallState {
    IDLE,
    DIALING_CONTROLLER,
    CONTROLLER_CONNECTED,
    DIALING_TARGET,
    MERGING,
    BRIDGED,
    FAILED
}

@Serializable
data class BridgeOutgoingCallPayload(
    val targetNumber: String,
    val controllerNumber: String
)

@Serializable
data class BridgeIncomingPayload(
    val callerNumber: String
)

@Serializable
data class BridgeSetupForwardingPayload(
    val ussdCode: String
)

@Serializable
data class BridgeStateUpdatePayload(
    val state: BridgeCallState = BridgeCallState.IDLE,
    val message: String = "",
    val targetNumber: String = ""
)

fun normalizePhoneLast10(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    return if (digits.length > 10) digits.takeLast(10) else digits
}

// --- Milestone 2: SMS, Notifications & OTP ---

@Serializable
enum class AlertSourceType {
    SMS,
    NOTIFICATION
}

@Serializable
data class MirroredNotifAction(
    val index: Int,
    val title: String,
    val hasRemoteInput: Boolean = false
)

@Serializable
data class AlertEventPayload(
    val id: String,
    val sourceType: AlertSourceType,
    val appName: String = "",
    val packageName: String = "",
    val sender: String = "",
    val title: String = "",
    val body: String = "",
    val subText: String = "",
    val notifKey: String = "",
    val otpCode: String? = null,
    val iconBase64: String? = null,
    val actions: List<MirroredNotifAction> = emptyList(),
    val timestampMs: Long = 0L
)

@Serializable
data class NotificationDismissPayload(
    val notifKey: String
)

@Serializable
data class NotificationActionPayload(
    val notifKey: String,
    val actionIndex: Int,
    val replyText: String? = null
)

@Serializable
data class SmsQueryPayload(
    val query: String = "",
    val limit: Int = 40
)

@Serializable
data class SmsMessageEntry(
    val id: Long,
    val address: String,
    val contactName: String = "",
    val body: String,
    val timestampMs: Long,
    val isSent: Boolean = false,
    val otpCode: String? = null
)

@Serializable
data class SmsInboxResultPayload(
    val query: String = "",
    val messages: List<SmsMessageEntry> = emptyList()
)

// --- Milestone 3: Hotspot + Scrcpy Mirroring ---

@Serializable
enum class MirrorPhase {
    IDLE,
    ENABLING_HOTSPOT,
    STARTING_SCRCPY,
    READY,
    CONNECTING_STREAM,
    STREAMING,
    STOPPING,
    ERROR
}

@Serializable
enum class HotspotMode {
    NONE,
    REGULAR,
    LOCAL_ONLY
}

@Serializable
data class StartMirrorPayload(
    val maxSize: Int = 720,
    val maxFps: Int = 30,
    val bitRate: Int = 2_000_000,
    val useExternalScrcpy: Boolean = false
)

@Serializable
data class StopMirrorPayload(
    val stopHotspot: Boolean = false
)

@Serializable
data class MirrorStatusPayload(
    val phase: MirrorPhase = MirrorPhase.IDLE,
    val message: String = "",
    val hostIp: String = "",
    val port: Int = 27183,
    val hotspotMode: HotspotMode = HotspotMode.NONE,
    val ssid: String = "",
    val passphrase: String = "",
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val scrcpyLogHint: String = ""
)

// --- Bluetooth Peek Mode (Zero Hotspot) ---

@Serializable
data class PeekCapturePayload(
    val maxWidth: Int = 300,
    val quality: Int = 35,
    val format: String = "WEBP",
    val grayscale: Boolean = false,
    val skipUnchanged: Boolean = false
)

@Serializable
data class PeekStreamPayload(
    val maxWidth: Int = 300,
    val quality: Int = 10,
    val format: String = "WEBP",
    val grayscale: Boolean = false,
    val minIntervalMs: Long = 140L
)

@Serializable
data class PeekFramePayload(
    val base64Jpeg: String = "",
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2340,
    val sizeBytes: Int = 0,
    val captureMs: Long = 0L,
    val unchanged: Boolean = false,
    val timestampMs: Long = 0L
)

/**
 * Raw binary Peek frame transported without Base64 (+33% faster over Bluetooth SPP).
 */
class PeekBinaryFrame(
    val imageBytes: ByteArray,
    val screenWidth: Int,
    val screenHeight: Int,
    val sizeBytes: Int,
    val captureMs: Long,
    val unchanged: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class PeekTapPayload(
    val x: Int,
    val y: Int
)

@Serializable
data class PeekSwipePayload(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int,
    val durationMs: Int = 260
)

@Serializable
data class PeekTextPayload(
    val text: String
)

@Serializable
data class PeekKeycodePayload(
    val keycode: Int
)

@Serializable
data class UiElementItem(
    val label: String,
    val x: Int,
    val y: Int,
    val clickable: Boolean = false
)

@Serializable
data class PeekUiElementsPayload(
    val elements: List<UiElementItem> = emptyList(),
    val timestampMs: Long = 0L
)

// --- LiteBeat Direct Library Bridge ---

@Serializable
data class LbSongItem(
    val id: Long,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L
)

@Serializable
data class LbPlaylistItem(
    val id: Long,
    val name: String,
    val songCount: Int = 0
)

@Serializable
data class LbSongsQueryPayload(
    val query: String = "",
    val offset: Int = 0,
    val limit: Int = 60
)

@Serializable
data class LbSongsResultPayload(
    val query: String = "",
    val total: Int = 0,
    val songs: List<LbSongItem> = emptyList()
)

@Serializable
data class LbPlaylistsResultPayload(
    val playlists: List<LbPlaylistItem> = emptyList()
)

@Serializable
data class LbPlaylistSongsQueryPayload(
    val playlistId: Long
)

@Serializable
data class LbPlaylistSongsResultPayload(
    val playlistId: Long,
    val songs: List<LbSongItem> = emptyList()
)

@Serializable
data class LbPlaySongPayload(
    val songId: Long,
    val playlistId: Long = 0L,
    val shuffle: Boolean? = null
)

@Serializable
data class LbPlayPlaylistPayload(
    val playlistId: Long,
    val shuffle: Boolean = false
)

@Serializable
data class LbControlPayload(
    val control: String,
    val positionMs: Long = 0L
)

@Serializable
data class LbStatusPayload(
    val hasSong: Boolean = false,
    val songId: Long = -1L,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: String = "OFF",
    val isFavorite: Boolean = false
)
