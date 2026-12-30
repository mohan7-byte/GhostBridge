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
import com.ghostbridge.app.data.model.BridgeIncomingPayload
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.BridgeOutgoingCallPayload
import com.ghostbridge.app.data.model.BridgeSetupForwardingPayload
import com.ghostbridge.app.data.model.CallActionPayload
import com.ghostbridge.app.data.model.CallLogQueryPayload
import com.ghostbridge.app.data.model.CallLogResultPayload
import com.ghostbridge.app.data.model.CallStatus
import com.ghostbridge.app.data.model.ClipboardPayload
import com.ghostbridge.app.data.model.CloseAppPayload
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
import com.ghostbridge.app.data.model.MediaBrowseRequestPayload
import com.ghostbridge.app.data.model.MediaControlPayload
import com.ghostbridge.app.data.model.MediaPlayIdPayload
import com.ghostbridge.app.data.model.MediaSearchPlayPayload
import com.ghostbridge.app.data.model.MediaSeekPayload
import com.ghostbridge.app.data.model.MediaSkipQueuePayload
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.RecentAppEntry
import com.ghostbridge.app.data.model.RecentAppsResultPayload
import com.ghostbridge.app.data.model.NotificationActionPayload
import com.ghostbridge.app.data.model.NotificationDismissPayload
import com.ghostbridge.app.data.model.PeekBinaryFrame
import com.ghostbridge.app.data.model.PeekCapturePayload
import com.ghostbridge.app.data.model.PeekFramePayload
import com.ghostbridge.app.data.model.PeekKeycodePayload
import com.ghostbridge.app.data.model.PeekStreamPayload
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
import com.ghostbridge.app.data.model.StopMirrorPayload
import com.ghostbridge.app.data.model.UiElementItem
import com.ghostbridge.app.data.model.VolumePayload
import com.ghostbridge.app.host.alerts.HostAlertBus
import com.ghostbridge.app.host.alerts.SmsInboxReader
import com.ghostbridge.app.host.controls.HostDeviceControls
import com.ghostbridge.app.host.media.GhostBridgeNotificationListener
import com.ghostbridge.app.host.media.HostMediaBrowserClient
import com.ghostbridge.app.host.media.LiteBeatBridge
import com.ghostbridge.app.host.media.LiteBeatEvent
import com.ghostbridge.app.host.media.MediaSessionRepository
import org.json.JSONArray
import com.ghostbridge.app.host.mirror.HostMirrorManager
import com.ghostbridge.app.host.shizuku.LocalAdbShizukuStarter
import com.ghostbridge.app.host.telecom.GhostBridgeInCallService
import com.ghostbridge.app.host.telecom.HostCallBridgeManager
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
    private lateinit var callBridge: HostCallBridgeManager
    private lateinit var mediaBrowser: HostMediaBrowserClient
    private lateinit var mirrorManager: HostMirrorManager
    private lateinit var smsInbox: SmsInboxReader
    private lateinit var localAdbStarter: LocalAdbShizukuStarter
    private lateinit var liteBeatBridge: LiteBeatBridge

    private var telemetryLoopJob: Job? = null
    private var peekStreamJob: Job? = null
    private var receiversRegistered = false

    @Volatile
    private var ghostGuardEnabled = true

    @Volatile
    private var lastPeekAckAtMs = 0L

    @Volatile
    private var peekBurstUntilMs = 0L

    @Volatile
    private var peekNeedsSettleFrame = false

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
        callBridge = HostCallBridgeManager(applicationContext, scope, telecom)
        callBridge.attach()
        mediaBrowser = HostMediaBrowserClient(applicationContext)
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
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_QUEUE, MediaSessionRepository.queue.value))
                    telecom.syncCallState()
                    btServer.send(BridgeJson.envelope(MessageType.CALL_STATE, telecom.callState.value))
                    btServer.send(BridgeJson.envelope(MessageType.BRIDGE_STATE_UPDATE, callBridge.bridgeState.value))
                    btServer.send(BridgeJson.envelope(MessageType.MIRROR_STATUS, mirrorManager.status.value))
                } else {
                    stopPeekStream()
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
            MediaSessionRepository.queue.collect { q ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_QUEUE, q))
                }
            }
        }

        scope.launch {
            callBridge.bridgeState.collect { bs ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.BRIDGE_STATE_UPDATE, bs))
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

        scope.launch {
            btServer.peekAcks.collect {
                lastPeekAckAtMs = System.currentTimeMillis()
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
        stopPeekStream()
        unregisterSystemReceivers()
        liteBeatBridge.unregister()
        callBridge.detach()
        mediaBrowser.disconnect()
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
                btServer.send(BridgeJson.envelope(MessageType.MEDIA_QUEUE, MediaSessionRepository.queue.value))
                telecom.syncCallState()
                btServer.send(BridgeJson.envelope(MessageType.CALL_STATE, telecom.callState.value))
                btServer.send(BridgeJson.envelope(MessageType.BRIDGE_STATE_UPDATE, callBridge.bridgeState.value))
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

            MessageType.MEDIA_SKIP_TO_QUEUE -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaSkipQueuePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = MediaSessionRepository.skipToQueueItem(payload.queueId)
                    if (!ok) sendResult(envelope.id, MessageType.MEDIA_SKIP_TO_QUEUE, false, msg)
                    delay(250L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.MEDIA_SEARCH_PLAY -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaSearchPlayPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = MediaSessionRepository.searchAndPlay(payload.query, payload.packageName)
                    sendResult(envelope.id, MessageType.MEDIA_SEARCH_PLAY, ok, msg)
                    delay(1_200L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.MEDIA_BROWSE_REQUEST -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaBrowseRequestPayload>(envelope) }.getOrNull()
                    ?: MediaBrowseRequestPayload()
                mediaBrowser.browse(payload.packageName, payload.parentId) { res ->
                    scope.launch {
                        btServer.send(BridgeJson.envelope(MessageType.MEDIA_BROWSE_RESULT, res, id = envelope.id))
                    }
                }
            }

            MessageType.MEDIA_PLAY_ID -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaPlayIdPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    mediaBrowser.playFromMediaId(payload.packageName, payload.mediaId) { ok, msg ->
                        scope.launch {
                            if (!ok) sendResult(envelope.id, MessageType.MEDIA_PLAY_ID, false, msg)
                            delay(500L)
                            MediaSessionRepository.refreshSessions()
                        }
                    }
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

            MessageType.SET_USB_TETHER -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = app.shizukuManager.setUsbTethering(payload.enabled)
                    if (!ok) sendResult(envelope.id, MessageType.SET_USB_TETHER, false, msg)
                    delay(650L)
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

            MessageType.WAKE_PHONE -> {
                val (ok, msg) = app.shizukuManager.wakePhone()
                if (!ok) sendResult(envelope.id, MessageType.WAKE_PHONE, false, msg)
                delay(350L)
                pushTelemetry()
            }

            MessageType.GET_RECENT_APPS -> {
                scope.launch(Dispatchers.IO) {
                    val apps = loadFilteredRecentApps()
                    btServer.send(
                        BridgeJson.envelope(
                            MessageType.RECENT_APPS_RESULT,
                            RecentAppsResultPayload(apps = apps),
                            id = envelope.id
                        )
                    )
                }
            }

            MessageType.CLOSE_APP -> {
                val req = runCatching { BridgeJson.decodePayload<CloseAppPayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) {
                        val protected = getProtectedPackages()
                        if (req.packageName in protected) {
                            sendResult(envelope.id, MessageType.CLOSE_APP, false, "Protected system/bridge app")
                        } else {
                            val (ok, msg) = app.shizukuManager.closeApp(req.packageName, req.taskId)
                            if (!ok) sendResult(envelope.id, MessageType.CLOSE_APP, false, msg)
                        }
                        delay(250L)
                        btServer.send(
                            BridgeJson.envelope(
                                MessageType.RECENT_APPS_RESULT,
                                RecentAppsResultPayload(apps = loadFilteredRecentApps())
                            )
                        )
                    }
                }
            }

            MessageType.CLEAR_RECENT_APPS -> {
                scope.launch(Dispatchers.IO) {
                    val apps = loadFilteredRecentApps()
                    var closed = 0
                    for (entry in apps) {
                        val (ok, _) = app.shizukuManager.closeApp(entry.packageName, entry.taskId)
                        if (ok) closed++
                    }
                    sendResult(envelope.id, MessageType.CLEAR_RECENT_APPS, true, "Closed $closed background apps")
                    delay(350L)
                    btServer.send(
                        BridgeJson.envelope(
                            MessageType.RECENT_APPS_RESULT,
                            RecentAppsResultPayload(apps = loadFilteredRecentApps())
                        )
                    )
                }
            }

            // --- Bluetooth Peek Mode + Text/UI Dump Control (Zero Hotspot) ---
            MessageType.PEEK_STOP -> {
                stopPeekStream()
            }

            MessageType.PEEK_START_STREAM -> {
                val req = runCatching { BridgeJson.decodePayload<PeekStreamPayload>(envelope) }.getOrNull()
                    ?: PeekStreamPayload()
                startPeekStream(req)
            }

            MessageType.PEEK_CAPTURE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekCapturePayload>(envelope) }.getOrNull()
                    ?: PeekCapturePayload()
                scope.launch(Dispatchers.IO) {
                    sendBinaryPeekCapture(
                        maxWidth = req.maxWidth,
                        quality = req.quality,
                        format = req.format,
                        grayscale = req.grayscale,
                        skipUnchanged = req.skipUnchanged,
                        waitForFrameMs = 0
                    )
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
                    triggerPeekBurst()
                    scope.launch(Dispatchers.IO) { app.shizukuManager.injectTap(req.x, req.y) }
                }
            }

            MessageType.PEEK_SWIPE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekSwipePayload>(envelope) }.getOrNull()
                if (req != null) {
                    triggerPeekBurst()
                    scope.launch(Dispatchers.IO) {
                        app.shizukuManager.injectSwipe(req.x1, req.y1, req.x2, req.y2, req.durationMs)
                    }
                }
            }

            MessageType.PEEK_TEXT -> {
                val req = runCatching { BridgeJson.decodePayload<PeekTextPayload>(envelope) }.getOrNull()
                if (req != null) {
                    triggerPeekBurst()
                    scope.launch(Dispatchers.IO) { app.shizukuManager.injectText(req.text) }
                }
            }

            MessageType.PEEK_KEYCODE -> {
                val req = runCatching { BridgeJson.decodePayload<PeekKeycodePayload>(envelope) }.getOrNull()
                if (req != null) {
                    triggerPeekBurst()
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

            // --- Hybrid Remote Call Audio Bridge ---
            MessageType.BRIDGE_OUTGOING_CALL -> {
                val req = runCatching { BridgeJson.decodePayload<BridgeOutgoingCallPayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) {
                        val (ok, msg) = callBridge.startOutgoingBridge(req.targetNumber, req.controllerNumber)
                        if (!ok) sendResult(envelope.id, MessageType.BRIDGE_OUTGOING_CALL, false, msg)
                    }
                }
            }

            MessageType.BRIDGE_INCOMING_ACCEPT -> {
                runCatching { BridgeJson.decodePayload<BridgeIncomingPayload>(envelope) }
                scope.launch(Dispatchers.IO) {
                    val (ok, msg) = callBridge.handleIncomingBridgeAction(accept = true)
                    if (!ok) sendResult(envelope.id, MessageType.BRIDGE_INCOMING_ACCEPT, false, msg)
                }
            }

            MessageType.BRIDGE_INCOMING_DECLINE -> {
                runCatching { BridgeJson.decodePayload<BridgeIncomingPayload>(envelope) }
                scope.launch(Dispatchers.IO) {
                    val (ok, msg) = callBridge.handleIncomingBridgeAction(accept = false)
                    if (!ok) sendResult(envelope.id, MessageType.BRIDGE_INCOMING_DECLINE, false, msg)
                }
            }

            MessageType.BRIDGE_HANGUP_ALL -> {
                callBridge.hangupAll()
            }

            MessageType.BRIDGE_SETUP_FORWARDING -> {
                val req = runCatching { BridgeJson.decodePayload<BridgeSetupForwardingPayload>(envelope) }.getOrNull()
                if (req != null) {
                    scope.launch(Dispatchers.IO) {
                        val (ok, msg) = telecom.dialUssd(req.ussdCode)
                        sendResult(envelope.id, MessageType.BRIDGE_SETUP_FORWARDING, ok, msg)
                    }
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
                val req = runCatching { BridgeJson.decodePayload<StopMirrorPayload>(envelope) }.getOrNull()
                    ?: StopMirrorPayload(stopHotspot = false)
                scope.launch(Dispatchers.IO) {
                    mirrorManager.stopMirror("Stopped by Controller", stopHotspot = req.stopHotspot)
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
            usbTetherEnabled = controls.isUsbTetheringEnabled(),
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

    private suspend fun loadFilteredRecentApps(): List<RecentAppEntry> {
        val rawJson = app.shizukuManager.listRecentAppsJson()
        val protected = getProtectedPackages()
        val pm = packageManager
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val pkg = obj.optString("pkg")
                    val tid = obj.optInt("taskId", -1)
                    if (pkg.isBlank() || pkg in protected) continue
                    val label = runCatching {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(ai).toString()
                    }.getOrDefault(pkg)
                    add(RecentAppEntry(packageName = pkg, label = label, taskId = tid))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun getProtectedPackages(): Set<String> {
        val set = HashSet<String>(
            listOf(
                packageName,
                "moe.shizuku.privileged.api",
                "com.android.systemui",
                "android",
                "com.android.phone",
                "com.android.telecom",
                "com.android.server.telecom",
                "com.miui.home",
                "com.android.launcher",
                "com.android.launcher3",
                "com.google.android.inputmethod.latin"
            )
        )
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(homeIntent, 0)?.activityInfo?.packageName?.let { set.add(it) }
        }
        runCatching {
            val ime = android.provider.Settings.Secure.getString(
                contentResolver,
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
            )
            ime?.substringBefore("/")?.takeIf { it.isNotBlank() }?.let { set.add(it) }
        }
        return set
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

    private fun triggerPeekBurst() {
        peekBurstUntilMs = System.currentTimeMillis() + 650L
        peekNeedsSettleFrame = true
    }

    private fun startPeekStream(req: PeekStreamPayload) {
        peekStreamJob?.cancel()
        val minInterval = req.minIntervalMs.coerceIn(100L, 2_000L)
        lastPeekAckAtMs = System.currentTimeMillis()
        var lastSentAtMs = 0L

        peekStreamJob = scope.launch(Dispatchers.IO) {
            var firstFrame = true
            while (isActive && btServer.isClientConnected) {
                val now = System.currentTimeMillis()
                val inBurst = now < peekBurstUntilMs
                val targetInterval = if (inBurst) minOf(minInterval, 110L) else minInterval
                val elapsedSinceSend = now - lastSentAtMs
                if (!firstFrame && elapsedSinceSend < targetInterval) {
                    delay(targetInterval - elapsedSinceSend)
                }

                // 1-in-flight backpressure via tiny 1-byte ACK (650ms safety timeout so stream never stalls!)
                if (!firstFrame) {
                    var waited = 0
                    while (isActive && btServer.isClientConnected &&
                        lastPeekAckAtMs < lastSentAtMs && waited < 650
                    ) {
                        delay(15L)
                        waited += 15
                    }
                }

                val burstActive = System.currentTimeMillis() < peekBurstUntilMs
                val sendSettle = !burstActive && peekNeedsSettleFrame
                val q = if (burstActive) {
                    (req.quality * 0.72f).toInt().coerceAtLeast(10)
                } else {
                    req.quality
                }
                val skipSame = !firstFrame && !sendSettle
                val sent = sendBinaryPeekCapture(
                    maxWidth = req.maxWidth,
                    quality = q,
                    format = req.format,
                    grayscale = req.grayscale,
                    skipUnchanged = skipSame,
                    waitForFrameMs = if (firstFrame || burstActive) 0 else 420
                )
                if (sent) {
                    firstFrame = false
                    lastSentAtMs = System.currentTimeMillis()
                    if (sendSettle) peekNeedsSettleFrame = false
                } else {
                    delay(120L)
                }
            }
        }
    }

    private fun stopPeekStream() {
        peekStreamJob?.cancel()
        peekStreamJob = null
        scope.launch(Dispatchers.IO) { app.shizukuManager.stopPeekDisplay() }
    }

    private suspend fun sendBinaryPeekCapture(
        maxWidth: Int,
        quality: Int,
        format: String,
        grayscale: Boolean,
        skipUnchanged: Boolean,
        waitForFrameMs: Int
    ): Boolean {
        val (fullW, fullH) = getHostDisplayDimensions()
        val raw = app.shizukuManager.capturePeekBinary(
            fullW = fullW,
            fullH = fullH,
            maxWidth = maxWidth,
            quality = quality,
            format = format,
            grayscale = grayscale,
            skipUnchanged = skipUnchanged,
            waitForFrameMs = waitForFrameMs
        ) ?: return false

        if (raw.size < 13) return false
        val bb = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.BIG_ENDIAN)
        val flags = bb.get().toInt() and 0xFF
        val origW = bb.short.toInt() and 0xFFFF
        val origH = bb.short.toInt() and 0xFFFF
        val captureMs = bb.int.toLong() and 0xFFFFFFFFL
        val len = bb.int
        val unchanged = (flags and 1) != 0
        if (unchanged) {
            return btServer.sendBinaryPeekFrame(
                PeekBinaryFrame(
                    imageBytes = ByteArray(0),
                    screenWidth = origW.coerceAtLeast(1),
                    screenHeight = origH.coerceAtLeast(1),
                    sizeBytes = 0,
                    captureMs = captureMs,
                    unchanged = true
                )
            )
        }
        if (len <= 0 || 13 + len > raw.size) return false
        val payload = raw.copyOfRange(13, 13 + len)
        return btServer.sendBinaryPeekFrame(
            PeekBinaryFrame(
                imageBytes = payload,
                screenWidth = origW.coerceAtLeast(1),
                screenHeight = origH.coerceAtLeast(1),
                sizeBytes = len,
                captureMs = captureMs,
                unchanged = false
            )
        )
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
