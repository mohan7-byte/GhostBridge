package com.ghostbridge.app.host.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.R
import com.ghostbridge.app.data.bluetooth.HostBluetoothServer
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.BoolTogglePayload
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.CallActionPayload
import com.ghostbridge.app.data.model.CallLogQueryPayload
import com.ghostbridge.app.data.model.CallLogResultPayload
import com.ghostbridge.app.data.model.CallStatus
import com.ghostbridge.app.data.model.ClipboardPayload
import com.ghostbridge.app.data.model.CommandResultPayload
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.ContactsQueryPayload
import com.ghostbridge.app.data.model.ContactsResultPayload
import com.ghostbridge.app.data.model.DialPayload
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.LaunchAppPayload
import com.ghostbridge.app.data.model.LbControlPayload
import com.ghostbridge.app.data.model.LbPlayPlaylistPayload
import com.ghostbridge.app.data.model.LbPlaySongPayload
import com.ghostbridge.app.data.model.LbPlaylistSongsQueryPayload
import com.ghostbridge.app.data.model.LbSongsQueryPayload
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaControlPayload
import com.ghostbridge.app.data.model.MediaSeekPayload
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.NotificationActionPayload
import com.ghostbridge.app.data.model.NotificationDismissPayload
import com.ghostbridge.app.data.model.PeekCapturePayload
import com.ghostbridge.app.data.model.PeekFramePayload
import com.ghostbridge.app.data.model.PeekKeycodePayload
import com.ghostbridge.app.data.model.PeekSwipePayload
import com.ghostbridge.app.data.model.PeekTapPayload
import com.ghostbridge.app.data.model.PeekTextPayload
import com.ghostbridge.app.data.model.PeekUiElementsPayload
import com.ghostbridge.app.data.model.PingPayload
import com.ghostbridge.app.data.model.RestartShizukuPayload
import com.ghostbridge.app.data.model.RingerPayload
import com.ghostbridge.app.data.model.SmsInboxResultPayload
import com.ghostbridge.app.data.model.SmsQueryPayload
import com.ghostbridge.app.data.model.StartMirrorPayload
import com.ghostbridge.app.data.model.UiElementItem
import com.ghostbridge.app.data.model.VolumePayload
import com.ghostbridge.app.host.alerts.HostAlertBus
import com.ghostbridge.app.host.alerts.SmsInboxReader
import com.ghostbridge.app.host.controls.HostDeviceControls
import com.ghostbridge.app.host.media.GhostBridgeNotificationListener
import com.ghostbridge.app.host.media.LiteBeatBridge
import com.ghostbridge.app.host.media.LiteBeatEvent
import com.ghostbridge.app.host.media.MediaSessionRepository
import org.json.JSONArray
import com.ghostbridge.app.host.mirror.HostMirrorManager
import com.ghostbridge.app.host.shizuku.LocalAdbShizukuStarter
import com.ghostbridge.app.host.telecom.GhostBridgeInCallService
import com.ghostbridge.app.host.telecom.HostTelecomController
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HostForegroundService : Service() {

    private val tag = "HostService"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var app: GhostBridgeApp
    private lateinit var btServer: HostBluetoothServer
    private lateinit var controls: HostDeviceControls
    private lateinit var telecom: HostTelecomController
    private lateinit var mirrorManager: HostMirrorManager
    private lateinit var smsInbox: SmsInboxReader
    private lateinit var localAdbStarter: LocalAdbShizukuStarter
    private lateinit var liteBeatBridge: LiteBeatBridge

    private var telemetryLoopJob: Job? = null
    private var receiversRegistered = false

    @Volatile
    private var ghostGuardEnabled = true

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    DiagnosticLog.info(tag, "ACTION_SCREEN_ON detected (guard=$ghostGuardEnabled)")
                    if (ghostGuardEnabled && !app.shizukuManager.isIntentionalWakeWindowActive()) {
                        scope.launch(Dispatchers.IO) {
                            val (ok, msg) = app.shizukuManager.forceScreenOff()
                            if (ok) {
                                DiagnosticLog.info(tag, "Ghost-Touch Guard re-blanked display")
                            } else {
                                DiagnosticLog.error(tag, "Ghost-Touch Guard failed: $msg")
                            }
                            pushTelemetry()
                        }
                    } else {
                        scope.launch { pushTelemetry() }
                    }
                }
                Intent.ACTION_SCREEN_OFF,
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_BATTERY_CHANGED,
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    scope.launch { pushTelemetry() }
                }
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    MediaSessionRepository.onVolumeChanged()
                    scope.launch { pushTelemetry() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as GhostBridgeApp
        btServer = HostBluetoothServer(applicationContext, scope)
        controls = HostDeviceControls(applicationContext)
        telecom = HostTelecomController(applicationContext, app.shizukuManager)
        mirrorManager = HostMirrorManager(applicationContext, scope, app.shizukuManager)
        smsInbox = SmsInboxReader(applicationContext)
        localAdbStarter = LocalAdbShizukuStarter(applicationContext)
        liteBeatBridge = LiteBeatBridge(applicationContext)
        liteBeatBridge.register()

        createNotificationChannel()
        startForegroundCompat(buildNotification("Starting GhostBridge Host..."))

        _isRunning.value = true
        DiagnosticLog.info(tag, "HostForegroundService started")

        app.shizukuManager.initialize()
        MediaSessionRepository.start(applicationContext)
        telecom.startListening()
        controls.registerListeners(
            onTorchChanged = { scope.launch { pushTelemetry() } },
            onAlarmChanged = { scope.launch { pushTelemetry() } }
        )
        registerSystemReceivers()

        scope.launch {
            ghostGuardEnabled = app.preferences.settings.first().ghostTouchGuardEnabled
            app.preferences.settings.collect { settings ->
                ghostGuardEnabled = settings.ghostTouchGuardEnabled
            }
        }

        scope.launch {
            btServer.connectionState.collect { state ->
                _connectionState.value = state
                val summary = when (state.status) {
                    ConnectionStatus.CONNECTED -> "Connected to ${state.remoteName ?: "Controller"}"
                    ConnectionStatus.LISTENING -> "Bluetooth SPP listening"
                    ConnectionStatus.BLUETOOTH_DISABLED -> "Bluetooth is OFF"
                    ConnectionStatus.PERMISSION_MISSING -> "Bluetooth permission missing"
                    else -> state.detail.ifBlank { "Idle" }
                }
                updateNotification(summary)
                if (state.status == ConnectionStatus.CONNECTED) {
                    GhostBridgeNotificationListener.instance?.resetSentIconCache()
                    MediaSessionRepository.resetArtCache()
                    pushTelemetry()
                    pushMediaState()
                    MediaSessionRepository.albumArt.value?.let { art ->
                        btServer.send(BridgeJson.envelope(MessageType.MEDIA_ART, art))
                    }
                    telecom.syncCallState()
                    btServer.send(BridgeJson.envelope(MessageType.CALL_STATE, telecom.callState.value))
                    btServer.send(BridgeJson.envelope(MessageType.MIRROR_STATUS, mirrorManager.status.value))
                }
            }
        }

        scope.launch {
            app.shizukuManager.status.collect {
                pushTelemetry()
            }
        }

        scope.launch {
            MediaSessionRepository.mediaState.collect { media ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_STATE, media))
                }
            }
        }

        scope.launch {
            MediaSessionRepository.albumArt.collect { art ->
                if (art != null && btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_ART, art))
                }
            }
        }

        scope.launch {
            telecom.callState.collect { call ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.CALL_STATE, call))
                }
            }
        }

        scope.launch {
            GhostBridgeInCallService.inCallState.collect {
                if (GhostBridgeInCallService.instance != null) {
                    telecom.syncCallState()
                }
            }
        }

        scope.launch {
            HostAlertBus.events.collect { alert ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.ALERT_EVENT, alert))
                }
            }
        }

        scope.launch {
            HostAlertBus.dismissedKeys.collect { key ->
                if (btServer.isClientConnected) {
                    btServer.send(
                        BridgeJson.envelope(
                            MessageType.NOTIFICATION_DISMISSED_REMOTE,
                            NotificationDismissPayload(key)
                        )
                    )
                }
            }
        }

        scope.launch {
            mirrorManager.status.collect { ms ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.MIRROR_STATUS, ms))
                }
                pushTelemetry()
            }
        }

        scope.launch {
            liteBeatBridge.events.collect { ev ->
                if (!btServer.isClientConnected) return@collect
                when (ev) {
                    is LiteBeatEvent.Songs -> btServer.send(
                        BridgeJson.envelope(MessageType.LB_SONGS_RESULT, ev.payload, id = ev.reqId)
                    )
                    is LiteBeatEvent.Playlists -> btServer.send(
                        BridgeJson.envelope(MessageType.LB_PLAYLISTS_RESULT, ev.payload, id = ev.reqId)
                    )
                    is LiteBeatEvent.PlaylistSongs -> btServer.send(
                        BridgeJson.envelope(MessageType.LB_PLAYLIST_SONGS_RESULT, ev.payload, id = ev.reqId)
                    )
                    is LiteBeatEvent.Status -> btServer.send(
                        BridgeJson.envelope(MessageType.LB_STATUS, ev.payload, id = ev.reqId)
                    )
                    is LiteBeatEvent.Error -> sendResult(ev.reqId, "LITEBEAT", false, ev.message)
                }
            }
        }

        scope.launch {
            btServer.incoming.collect { envelope ->
                handleIncoming(envelope)
            }
        }

        btServer.start()
        startTelemetryLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        app.shizukuManager.refreshState()
        app.shizukuManager.bindServiceIfNeeded()
        MediaSessionRepository.start(applicationContext)
        telecom.startListening()
        btServer.start()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        telemetryLoopJob?.cancel()
        unregisterSystemReceivers()
        liteBeatBridge.unregister()
        telecom.stopListening()
        controls.unregisterListeners()
        btServer.stop()
        val mm = mirrorManager
        CoroutineScope(Dispatchers.IO).launch {
            mm.stopMirror("Host service stopped")
        }
        _connectionState.value = ConnectionState(ConnectionStatus.IDLE, detail = "Stopped")
        DiagnosticLog.info(tag, "HostForegroundService stopped")
        scope.cancel()
        super.onDestroy()
    }

    private fun startTelemetryLoop() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = scope.launch {
            var tick = 0
            while (isActive) {
                if (btServer.isClientConnected) {
                    if (telecom.callState.value.state != CallStatus.IDLE || tick % 3 == 0) {
                        telecom.syncCallState()
                    }
                    if (tick % 3 == 0) {
                        pushTelemetry()
                        MediaSessionRepository.refreshSessions()
                    }
                }
                tick++
                delay(5_000L)
            }
        }
    }

    private suspend fun handleIncoming(envelope: BridgeEnvelope) {
        when (envelope.type) {
            MessageType.PING -> {
                val ping = runCatching { BridgeJson.decodePayload<PingPayload>(envelope) }.getOrNull()
                    ?: PingPayload(0L)
                btServer.send(BridgeJson.envelope(MessageType.PONG, ping, id = envelope.id))
            }

            MessageType.REQUEST_TELEMETRY -> {
                pushTelemetry()
                pushMediaState()
                MediaSessionRepository.albumArt.value?.let { art ->
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_ART, art))
                }
                telecom.syncCallState()
                btServer.send(BridgeJson.envelope(MessageType.CALL_STATE, telecom.callState.value))
                btServer.send(BridgeJson.envelope(MessageType.MIRROR_STATUS, mirrorManager.status.value))
            }

            MessageType.SCREEN_OFF -> {
                val (ok, msg) = app.shizukuManager.forceScreenOff()
                if (!ok) sendResult(envelope.id, MessageType.SCREEN_OFF, false, msg)
                pushTelemetry()
            }

            MessageType.SCREEN_WAKE -> {
                val (ok, msg) = app.shizukuManager.wakeDisplay()
                if (!ok) sendResult(envelope.id, MessageType.SCREEN_WAKE, false, msg)
                pushTelemetry()
            }

            MessageType.TEST_SCREEN_OFF -> {
                val (ok, msg) = app.shizukuManager.testScreenOff3s()
                sendResult(envelope.id, MessageType.TEST_SCREEN_OFF, ok, msg)
                pushTelemetry()
            }

            MessageType.SET_GHOST_GUARD -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    ghostGuardEnabled = payload.enabled
                    app.preferences.setGhostTouchGuard(payload.enabled)
                    pushTelemetry()
                }
            }

            MessageType.RESTART_SHIZUKU -> {
                val req = runCatching { BridgeJson.decodePayload<RestartShizukuPayload>(envelope) }.getOrNull()
                    ?: RestartShizukuPayload()
                val (ok, msg) = localAdbStarter.startShizuku(req.port)
                if (ok) {
                    delay(1_200L)
                    app.shizukuManager.refreshState()
                    app.shizukuManager.bindServiceIfNeeded()
                }
                sendResult(envelope.id, MessageType.RESTART_SHIZUKU, ok, msg)
                pushTelemetry()
            }

            MessageType.MEDIA_CONTROL -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaControlPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val hadSession = MediaSessionRepository.mediaState.value.hasActiveSession
                    val (ok, msg) = MediaSessionRepository.dispatch(payload.action)
                    // Cold-start hardware key via Shizuku so music starts reliably even with screen OFF
                    if (!hadSession && app.shizukuManager.status.value.serviceBound) {
                        val kc = MediaSessionRepository.mediaKeycodeFor(payload.action)
                        app.shizukuManager.execShell("input keyevent $kc")
                    } else if (!ok) {
                        sendResult(envelope.id, MessageType.MEDIA_CONTROL, false, msg)
                    }
                    delay(350L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.MEDIA_SEEK -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaSeekPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = MediaSessionRepository.seekTo(payload.positionMs)
                    if (!ok) sendResult(envelope.id, MessageType.MEDIA_SEEK, false, msg)
                    delay(150L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.SET_MEDIA_VOLUME -> {
                val payload = runCatching { BridgeJson.decodePayload<VolumePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    controls.setMediaVolume(payload.volume)
                    MediaSessionRepository.onVolumeChanged()
                    pushTelemetry()
                }
            }

            MessageType.ADJUST_MEDIA_VOLUME -> {
                val payload = runCatching { BridgeJson.decodePayload<VolumePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    controls.adjustMediaVolume(payload.delta)
                    MediaSessionRepository.onVolumeChanged()
                    pushTelemetry()
                }
            }

            MessageType.LAUNCH_APP -> {
                val payload = runCatching { BridgeJson.decodePayload<LaunchAppPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = if (app.shizukuManager.status.value.serviceBound) {
                        app.shizukuManager.launchPackage(payload.packageName)
                    } else {
                        launchPackageStandard(payload.packageName)
                    }
                    if (!ok) {
                        sendResult(envelope.id, MessageType.LAUNCH_APP, false, msg)
                    } else if (payload.autoPlay) {
                        // Launch then auto-start music playback without unlocking the broken screen!
                        scope.launch(Dispatchers.IO) {
                            delay(2_400L)
                            MediaSessionRepository.refreshSessions()
                            MediaSessionRepository.dispatch(MediaAction.PLAY)
                            if (app.shizukuManager.status.value.serviceBound) {
                                delay(600L)
                                MediaSessionRepository.refreshSessions()
                                if (!MediaSessionRepository.mediaState.value.isPlaying) {
                                    app.shizukuManager.execShell("input keyevent 126") // KEYCODE_MEDIA_PLAY
                                }
                                delay(1_200L)
                                MediaSessionRepository.refreshSessions()
                                if (!MediaSessionRepository.mediaState.value.isPlaying) {
                                    app.shizukuManager.execShell("input keyevent 85") // KEYCODE_MEDIA_PLAY_PAUSE
                                }
                            }
                            delay(800L)
                            MediaSessionRepository.refreshSessions()
                        }
                    } else {
                        delay(600L)
                        MediaSessionRepository.refreshSessions()
                    }
                }
            }

            MessageType.SET_MOBILE_DATA -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = app.shizukuManager.setMobileData(payload.enabled)
                    if (!ok) sendResult(envelope.id, MessageType.SET_MOBILE_DATA, false, msg)
                    delay(500L)
                    pushTelemetry()
                }
            }

            MessageType.SET_WIFI -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    if (app.shizukuManager.status.value.serviceBound) {
                        val cmd = if (payload.enabled) "svc wifi enable" else "svc wifi disable"
                        val out = app.shizukuManager.execShell(cmd)
                        if (out.startsWith("ERROR:")) {
                            sendResult(envelope.id, MessageType.SET_WIFI, false, out)
                        }
                    } else {
                        sendResult(envelope.id, MessageType.SET_WIFI, false, "Start Shizuku on Host to toggle Wi-Fi")
                    }
                    delay(450L)
                    pushTelemetry()
                }
            }

            MessageType.SET_HOTSPOT -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = mirrorManager.toggleHotspot(payload.enabled)
                    if (!ok) sendResult(envelope.id, MessageType.SET_HOTSPOT, false, msg)
                    delay(400L)
                    pushTelemetry()
                }
            }

            MessageType.SET_TORCH -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = controls.setTorch(payload.enabled)
                    if (!ok) sendResult(envelope.id, MessageType.SET_TORCH, false, msg)
                    pushTelemetry()
                }
            }

            MessageType.SET_RINGER_MODE -> {
                val payload = runCatching { BridgeJson.decodePayload<RingerPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = controls.setRingerMode(payload.mode)
                    if (!ok) sendResult(envelope.id, MessageType.SET_RINGER_MODE, false, msg)
                    pushTelemetry()
                }
            }

            MessageType.CLIPBOARD_PUSH -> {
                val payload = runCatching { BridgeJson.decodePayload<ClipboardPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = controls.writeClipboard(payload.text)
                    sendResult(envelope.id, MessageType.CLIPBOARD_PUSH, ok, msg)
                }
            }

            MessageType.CLIPBOARD_PULL -> {
                val text = controls.readClipboard()
                btServer.send(
                    BridgeJson.envelope(
                        MessageType.CLIPBOARD_DATA,
                        ClipboardPayload(text),
                        id = envelope.id
                    )
                )
            }

            MessageType.FIND_DEVICE_START -> {
                val (ok, msg) = controls.startFindAlarm()
                if (!ok) sendResult(envelope.id, MessageType.FIND_DEVICE_START, false, msg)
                pushTelemetry()
            }

            MessageType.FIND_DEVICE_STOP -> {
                controls.stopFindAlarm()
                pushTelemetry()
            }

            MessageType.LOCK_PHONE -> {
                val (ok, msg) = app.shizukuManager.lockPhone()
                if (!ok) sendResult(envelope.id, MessageType.LOCK_PHONE, false, msg)
                delay(350L)
                pushTelemetry()
            }

            // --- Bluetooth Peek Mode + Text/UI Dump Control (Zero Hotspot) ---
            MessageType.PEEK_STOP -> {
                scope.launch(Dispatchers.IO) { app.shizukuManager.stopPeekDisplay() }
            }

            MessageType.PEEK_CAPTURE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekCapturePayload>(envelope) }.getOrNull()
                    ?: PeekCapturePayload()
                scope.launch(Dispatchers.IO) {
                    val (fullW, fullH) = getHostDisplayDimensions()
                    val raw = app.shizukuManager.captureScreenPeek(
                        fullW = fullW,
                        fullH = fullH,
                        maxWidth = req.maxWidth,
                        quality = req.quality,
                        format = req.format,
                        grayscale = req.grayscale,
                        skipUnchanged = req.skipUnchanged
                    )
                    if (raw.startsWith("UNCHANGED|")) {
                        val parts = raw.split("|")
                        btServer.send(
                            BridgeJson.envelope(
                                MessageType.PEEK_FRAME,
                                PeekFramePayload(
                                    base64Jpeg = "",
                                    screenWidth = parts.getOrNull(1)?.toIntOrNull() ?: 1080,
                                    screenHeight = parts.getOrNull(2)?.toIntOrNull() ?: 2340,
                                    sizeBytes = parts.getOrNull(3)?.toIntOrNull() ?: 0,
                                    captureMs = parts.getOrNull(4)?.toLongOrNull() ?: 0L,
                                    unchanged = true,
                                    timestampMs = System.currentTimeMillis()
                                ),
                                id = envelope.id
                            )
                        )
                    } else if (raw.contains("|")) {
                        val parts = raw.split("|", limit = 5)
                        if (parts.size == 5 && parts[4].isNotEmpty()) {
                            btServer.send(
                                BridgeJson.envelope(
                                    MessageType.PEEK_FRAME,
                                    PeekFramePayload(
                                        base64Jpeg = parts[4],
                                        screenWidth = parts[0].toIntOrNull() ?: 1080,
                                        screenHeight = parts[1].toIntOrNull() ?: 2340,
                                        sizeBytes = parts[2].toIntOrNull() ?: 0,
                                        captureMs = parts[3].toLongOrNull() ?: 0L,
                                        unchanged = false,
                                        timestampMs = System.currentTimeMillis()
                                    ),
                                    id = envelope.id
                                )
                            )
                        } else {
                            sendResult(envelope.id, MessageType.PEEK_CAPTURE, false, "Peek frame empty")
                        }
                    } else {
                        sendResult(envelope.id, MessageType.PEEK_CAPTURE, false, "Start Shizuku on Host for BT Peek")
                    }
                }
            }

            MessageType.PEEK_DUMP_UI -> {
                scope.launch(Dispatchers.IO) {
                    val rawJson = app.shizukuManager.dumpUiElements()
                    val items = runCatching {
                        val arr = JSONArray(rawJson)
                        buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.getJSONObject(i)
                                add(
                                    UiElementItem(
                                        label = obj.optString("label"),
                                        x = obj.optInt("x"),
                                        y = obj.optInt("y"),
                                        clickable = obj.optBoolean("clickable")
                                    )
                                )
                            }
                        }
                    }.getOrDefault(emptyList())
                    btServer.send(
                        BridgeJson.envelope(
                            MessageType.PEEK_UI_ELEMENTS,
                            PeekUiElementsPayload(elements = items, timestampMs = System.currentTimeMillis()),
                            id = envelope.id
                        )
                    )
                }
            }

            MessageType.PEEK_TAP -> {
                val req = runCatching { BridgeJson.decodePayload<PeekTapPayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) { app.shizukuManager.injectTap(req.x, req.y) }
                }
            }

            MessageType.PEEK_SWIPE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekSwipePayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) {
                        app.shizukuManager.injectSwipe(req.x1, req.y1, req.x2, req.y2, req.durationMs)
                    }
                }
            }

            MessageType.PEEK_TEXT -> {
                val req = runCatching { BridgeJson.decodePayload<PeekTextPayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) { app.shizukuManager.injectText(req.text) }
                }
            }

            MessageType.PEEK_KEYCODE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekKeycodePayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) { app.shizukuManager.injectKeycode(req.keycode) }
                }
            }

            // --- LiteBeat Direct Library & Screen-Off Playback Bridge ---
            MessageType.LB_GET_SONGS -> {
                val req = runCatching { BridgeJson.decodePayload<LbSongsQueryPayload>(envelope) }.getOrNull()
                    ?: LbSongsQueryPayload()
                liteBeatBridge.listSongs(envelope.id, req.query, req.offset, req.limit)
            }

            MessageType.LB_GET_PLAYLISTS -> {
                liteBeatBridge.listPlaylists(envelope.id)
            }

            MessageType.LB_GET_PLAYLIST_SONGS -> {
                val req = runCatching { BridgeJson.decodePayload<LbPlaylistSongsQueryPayload>(envelope) }.getOrNull()
                if (req != null) liteBeatBridge.listPlaylistSongs(envelope.id, req.playlistId)
            }

            MessageType.LB_PLAY_SONG -> {
                val req = runCatching { BridgeJson.decodePayload<LbPlaySongPayload>(envelope) }.getOrNull()
                if (req != null) liteBeatBridge.playSong(envelope.id, req)
            }

            MessageType.LB_PLAY_PLAYLIST -> {
                val req = runCatching { BridgeJson.decodePayload<LbPlayPlaylistPayload>(envelope) }.getOrNull()
                if (req != null) liteBeatBridge.playPlaylist(envelope.id, req)
            }

            MessageType.LB_CONTROL -> {
                val req = runCatching { BridgeJson.decodePayload<LbControlPayload>(envelope) }.getOrNull()
                if (req != null) liteBeatBridge.control(envelope.id, req.control, req.positionMs)
            }

            // --- Calling ---
            MessageType.GET_CONTACTS -> {
                val req = runCatching { BridgeJson.decodePayload<ContactsQueryPayload>(envelope) }.getOrNull()
                    ?: ContactsQueryPayload()
                val contacts = telecom.searchContacts(req.query, req.limit)
                btServer.send(
                    BridgeJson.envelope(
                        MessageType.CONTACTS_RESULT,
                        ContactsResultPayload(query = req.query, contacts = contacts),
                        id = envelope.id
                    )
                )
            }

            MessageType.GET_CALL_LOG -> {
                val req = runCatching { BridgeJson.decodePayload<CallLogQueryPayload>(envelope) }.getOrNull()
                    ?: CallLogQueryPayload()
                val entries = telecom.getRecentCallLog(req.limit)
                btServer.send(
                    BridgeJson.envelope(
                        MessageType.CALL_LOG_RESULT,
                        CallLogResultPayload(entries = entries),
                        id = envelope.id
                    )
                )
            }

            MessageType.DIAL_NUMBER -> {
                val req = runCatching { BridgeJson.decodePayload<DialPayload>(envelope) }.getOrNull()
                if (req != null) {
                    val (ok, msg) = telecom.placeCall(req.number)
                    if (!ok) sendResult(envelope.id, MessageType.DIAL_NUMBER, false, msg)
                }
            }

            MessageType.CALL_ACTION -> {
                val req = runCatching { BridgeJson.decodePayload<CallActionPayload>(envelope) }.getOrNull()
                if (req != null) {
                    val (ok, msg) = telecom.performAction(req.action)
                    if (!ok) sendResult(envelope.id, MessageType.CALL_ACTION, false, msg)
                }
            }

            // --- SMS Inbox & 1:1 Notification Actions / Dismiss Sync ---
            MessageType.GET_SMS_INBOX -> {
                val req = runCatching { BridgeJson.decodePayload<SmsQueryPayload>(envelope) }.getOrNull()
                    ?: SmsQueryPayload()
                val messages = smsInbox.loadMessages(req.query, req.limit)
                btServer.send(
                    BridgeJson.envelope(
                        MessageType.SMS_INBOX_RESULT,
                        SmsInboxResultPayload(query = req.query, messages = messages),
                        id = envelope.id
                    )
                )
            }

            MessageType.NOTIFICATION_DISMISS -> {
                val req = runCatching { BridgeJson.decodePayload<NotificationDismissPayload>(envelope) }.getOrNull()
                if (req != null) {
                    GhostBridgeNotificationListener.instance?.dismissRemote(req.notifKey)
                }
            }

            MessageType.NOTIFICATION_ACTION -> {
                val req = runCatching { BridgeJson.decodePayload<NotificationActionPayload>(envelope) }.getOrNull()
                if (req != null) {
                    val (ok, msg) = GhostBridgeNotificationListener.instance
                        ?.triggerAction(req.notifKey, req.actionIndex, req.replyText)
                        ?: (false to "Notification Listener not connected")
                    if (!ok) sendResult(envelope.id, MessageType.NOTIFICATION_ACTION, false, msg)
                }
            }

            // --- Hotspot + Scrcpy Mirroring ---
            MessageType.START_MIRROR -> {
                val req = runCatching { BridgeJson.decodePayload<StartMirrorPayload>(envelope) }.getOrNull()
                    ?: StartMirrorPayload()
                scope.launch(Dispatchers.IO) {
                    mirrorManager.startMirror(req)
                }
            }

            MessageType.STOP_MIRROR -> {
                scope.launch(Dispatchers.IO) {
                    mirrorManager.stopMirror("Stopped by Controller")
                }
            }

            else -> {
                DiagnosticLog.info(tag, "Ignored unsupported message type: ${envelope.type}")
            }
        }
    }

    private fun launchPackageStandard(packageName: String): Pair<Boolean, String> {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false to "App not found: $packageName"
        return runCatching {
            startActivity(intent)
            true to "Launched $packageName"
        }.getOrElse {
            false to (it.message ?: "Launch failed")
        }
    }

    private suspend fun sendResult(id: String, action: String, success: Boolean, message: String) {
        btServer.send(
            BridgeJson.envelope(
                MessageType.COMMAND_RESULT,
                CommandResultPayload(action = action, success = success, message = message),
                id = id
            )
        )
    }

    private suspend fun pushTelemetry() {
        val (batteryPct, charging) = controls.readBattery()
        val (signalLevel, networkType) = controls.readSignalAndNetwork()
        val shizuku = app.shizukuManager.status.value
        val telemetry = HostTelemetry(
            batteryPercent = batteryPct,
            isCharging = charging,
            signalLevel = signalLevel,
            networkType = networkType,
            mobileDataEnabled = controls.isMobileDataEnabled(),
            wifiEnabled = controls.isWifiEnabled(),
            hotspotEnabled = controls.isHotspotEnabled() || mirrorManager.isHotspotActive(),
            shizukuAvailable = shizuku.binderAlive,
            shizukuAuthorized = shizuku.permissionGranted,
            shizukuBound = shizuku.serviceBound,
            shizukuUid = shizuku.uid,
            isDefaultDialer = PermissionHelper.isDefaultDialer(applicationContext),
            ghostGuardEnabled = ghostGuardEnabled,
            screenInteractive = controls.isScreenInteractive(),
            keyguardLocked = controls.isKeyguardLocked(),
            displayBlanked = app.shizukuManager.displayBlanked,
            torchOn = controls.isTorchOn(),
            ringerMode = controls.getRingerMode(),
            mediaVolume = controls.getMediaVolume(),
            mediaMaxVolume = controls.getMediaMaxVolume(),
            findAlarmActive = controls.isFindAlarmActive(),
            notificationListenerEnabled = PermissionHelper.isNotificationListenerEnabled(applicationContext),
            dndAccessGranted = PermissionHelper.isDndAccessGranted(applicationContext),
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            updatedAtMs = System.currentTimeMillis()
        )
        _latestTelemetry.value = telemetry
        if (btServer.isClientConnected) {
            btServer.send(BridgeJson.envelope(MessageType.TELEMETRY, telemetry))
        }
    }

    private suspend fun pushMediaState() {
        if (btServer.isClientConnected) {
            btServer.send(
                BridgeJson.envelope(
                    MessageType.MEDIA_STATE,
                    MediaSessionRepository.mediaState.value
                )
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun getHostDisplayDimensions(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager ?: return 1080 to 2340
        val dm = android.util.DisplayMetrics()
        wm.defaultDisplay?.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun registerSystemReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemReceiver, filter)
        }
        receiversRegistered = true
    }

    private fun unregisterSystemReceivers() {
        if (!receiversRegistered) return
        runCatching { unregisterReceiver(systemReceiver) }
        receiversRegistered = false
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.host_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.host_channel_desc)
            setShowBadge(false)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("GhostBridge Host Active")
            .setContentText(contentText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "ghostbridge_host_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.ghostbridge.app.action.STOP_HOST"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _connectionState = MutableStateFlow(ConnectionState(ConnectionStatus.IDLE))
        val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

        private val _latestTelemetry = MutableStateFlow(HostTelemetry())
        val latestTelemetry: StateFlow<HostTelemetry> = _latestTelemetry.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, HostForegroundService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, HostForegroundService::class.java))
        }
    }
}
