package com.ghostbridge.app.controller

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.ghostbridge.app.data.bluetooth.ControllerBluetoothClient
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.BluetoothDeviceInfo
import com.ghostbridge.app.data.model.BoolTogglePayload
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.ClipboardPayload
import com.ghostbridge.app.data.model.CommandResultPayload
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.LaunchAppPayload
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaControlPayload
import com.ghostbridge.app.data.model.MediaSeekPayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.RingerMode
import com.ghostbridge.app.data.model.RingerPayload
import com.ghostbridge.app.data.model.VolumePayload
import com.ghostbridge.app.data.prefs.AppPreferences
import com.ghostbridge.app.data.prefs.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ControllerManager(
    private val context: Context,
    private val preferences: AppPreferences
) {
    private val tag = "Controller"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val btClient = ControllerBluetoothClient(context, scope)
    private val batteryAlerts = BatteryAlertNotifier(context)

    val connectionState: StateFlow<ConnectionState> = btClient.connectionState

    private val _telemetry = MutableStateFlow(HostTelemetry())
    val telemetry: StateFlow<HostTelemetry> = _telemetry.asStateFlow()

    private val _mediaState = MutableStateFlow(MediaState())
    val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var latestSettings: UserSettings = UserSettings()

    init {
        scope.launch {
            preferences.settings.collect { latestSettings = it }
        }
        scope.launch {
            btClient.incoming.collect { handleIncoming(it) }
        }
    }

    fun getPairedDevices(): List<BluetoothDeviceInfo> = btClient.getPairedDevices()

    fun isBluetoothEnabled(): Boolean = btClient.isBluetoothEnabled()

    fun connectToHost(device: BluetoothDeviceInfo, autoReconnect: Boolean = latestSettings.autoConnectEnabled) {
        scope.launch {
            preferences.setHostDevice(device.name, device.address)
        }
        btClient.connect(device.address, autoReconnect)
    }

    fun reconnectSavedHost() {
        val mac = latestSettings.hostMacAddress
        if (mac.isNullOrBlank()) {
            _toastEvents.tryEmit("Select your Redmi Host device first")
            return
        }
        btClient.connect(mac, latestSettings.autoConnectEnabled)
    }

    fun autoConnectIfConfigured(settings: UserSettings) {
        val mac = settings.hostMacAddress
        if (settings.autoConnectEnabled && !mac.isNullOrBlank()) {
            btClient.connect(mac, autoReconnect = true)
        }
    }

    fun disconnect() {
        btClient.disconnect()
    }

    fun requestTelemetry() = sendEmpty(MessageType.REQUEST_TELEMETRY, "Refresh status")

    fun forceScreenOff() = sendEmpty(MessageType.SCREEN_OFF, "Force Screen Off")

    fun wakeDisplay() = sendEmpty(MessageType.SCREEN_WAKE, "Wake Display")

    fun testScreenOff3s() = sendEmpty(MessageType.TEST_SCREEN_OFF, "Test Screen Off (3s)")

    fun setGhostGuard(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(ghostGuardEnabled = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_GHOST_GUARD, BoolTogglePayload(enabled)),
            "Ghost-Touch Guard"
        )
    }

    fun sendMediaControl(action: MediaAction) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.MEDIA_CONTROL, MediaControlPayload(action)),
            "Media control"
        )
    }

    fun seekMedia(positionMs: Long) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.MEDIA_SEEK, MediaSeekPayload(positionMs)),
            "Media seek"
        )
    }

    fun setMediaVolume(volume: Int) {
        _mediaState.value = _mediaState.value.copy(volume = volume)
        _telemetry.value = _telemetry.value.copy(mediaVolume = volume)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_MEDIA_VOLUME, VolumePayload(volume = volume)),
            "Volume"
        )
    }

    fun adjustMediaVolume(delta: Int) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.ADJUST_MEDIA_VOLUME, VolumePayload(delta = delta)),
            "Volume"
        )
    }

    fun launchApp(packageName: String) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.LAUNCH_APP, LaunchAppPayload(packageName)),
            "Launch app"
        )
    }

    fun setMobileData(enabled: Boolean) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_MOBILE_DATA, BoolTogglePayload(enabled)),
            "Mobile data"
        )
    }

    fun setTorch(enabled: Boolean) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_TORCH, BoolTogglePayload(enabled)),
            "Torch"
        )
    }

    fun setRingerMode(mode: RingerMode) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_RINGER_MODE, RingerPayload(mode)),
            "Ringer mode"
        )
    }

    fun pushClipboardFromDevice() {
        scope.launch {
            val text = withContext(Dispatchers.Main) {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cb.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                } else {
                    ""
                }
            }
            if (text.isBlank()) {
                _toastEvents.emit("Local clipboard is empty")
                return@launch
            }
            val ok = btClient.send(
                BridgeJson.envelope(MessageType.CLIPBOARD_PUSH, ClipboardPayload(text))
            )
            if (!ok) _toastEvents.emit("Not connected to Host")
        }
    }

    fun pullClipboardFromHost() = sendEmpty(MessageType.CLIPBOARD_PULL, "Pull clipboard")

    fun startFindRedmi() = sendEmpty(MessageType.FIND_DEVICE_START, "Find My Redmi")

    fun stopFindRedmi() = sendEmpty(MessageType.FIND_DEVICE_STOP, "Stop alarm")

    fun notifyComingSoon(feature: String) {
        _toastEvents.tryEmit(feature)
    }

    private fun sendEmpty(type: String, label: String) {
        sendEnvelope(BridgeJson.emptyEnvelope(type), label)
    }

    private fun sendEnvelope(envelope: BridgeEnvelope, label: String) {
        scope.launch {
            val ok = btClient.send(envelope)
            if (!ok) {
                _toastEvents.emit("Not connected — cannot send $label")
            }
        }
    }

    private suspend fun handleIncoming(envelope: BridgeEnvelope) {
        when (envelope.type) {
            MessageType.TELEMETRY -> {
                val t = runCatching { BridgeJson.decodePayload<HostTelemetry>(envelope) }.getOrNull()
                    ?: return
                _telemetry.value = t
                batteryAlerts.evaluate(
                    batteryPercent = t.batteryPercent,
                    isCharging = t.isCharging,
                    lowThreshold = latestSettings.lowBatteryThreshold,
                    highThreshold = latestSettings.highBatteryThreshold
                )
            }

            MessageType.MEDIA_STATE -> {
                val m = runCatching { BridgeJson.decodePayload<MediaState>(envelope) }.getOrNull()
                    ?: return
                _mediaState.value = m
            }

            MessageType.CLIPBOARD_DATA -> {
                val payload = runCatching { BridgeJson.decodePayload<ClipboardPayload>(envelope) }.getOrNull()
                    ?: return
                if (payload.text.isEmpty()) {
                    _toastEvents.emit("Host clipboard is empty")
                } else {
                    withContext(Dispatchers.Main) {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("GhostBridge", payload.text))
                    }
                    _toastEvents.emit("Copied Host clipboard (${payload.text.length} chars)")
                }
            }

            MessageType.COMMAND_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<CommandResultPayload>(envelope) }.getOrNull()
                    ?: return
                if (res.message.isNotBlank()) {
                    _toastEvents.emit(if (res.success) res.message else "Error: ${res.message}")
                }
                if (!res.success) {
                    DiagnosticLog.error(tag, "${res.action}: ${res.message}")
                }
            }
        }
    }
}
