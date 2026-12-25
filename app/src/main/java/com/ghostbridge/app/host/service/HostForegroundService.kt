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
import com.ghostbridge.app.data.model.ClipboardPayload
import com.ghostbridge.app.data.model.CommandResultPayload
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.LaunchAppPayload
import com.ghostbridge.app.data.model.MediaControlPayload
import com.ghostbridge.app.data.model.MediaSeekPayload
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.PingPayload
import com.ghostbridge.app.data.model.RingerPayload
import com.ghostbridge.app.data.model.VolumePayload
import com.ghostbridge.app.host.controls.HostDeviceControls
import com.ghostbridge.app.host.media.MediaSessionRepository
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
                Intent.ACTION_BATTERY_CHANGED,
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

        createNotificationChannel()
        startForegroundCompat(buildNotification("Starting GhostBridge Host..."))

        _isRunning.value = true
        DiagnosticLog.info(tag, "HostForegroundService started")

        app.shizukuManager.initialize()
        MediaSessionRepository.start(applicationContext)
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

        // Mirror BT state into service notification & UI state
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
                    pushTelemetry()
                    pushMediaState()
                }
            }
        }

        // Forward Shizuku status changes
        scope.launch {
            app.shizukuManager.status.collect {
                pushTelemetry()
            }
        }

        // Forward media updates when connected
        scope.launch {
            MediaSessionRepository.mediaState.collect { media ->
                if (btServer.isClientConnected) {
                    btServer.send(BridgeJson.envelope(MessageType.MEDIA_STATE, media))
                }
            }
        }

        // Handle incoming Controller commands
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
        btServer.start()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        telemetryLoopJob?.cancel()
        unregisterSystemReceivers()
        controls.unregisterListeners()
        btServer.stop()
        _connectionState.value = ConnectionState(ConnectionStatus.IDLE, detail = "Stopped")
        DiagnosticLog.info(tag, "HostForegroundService stopped")
        scope.cancel()
        super.onDestroy()
    }

    private fun startTelemetryLoop() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = scope.launch {
            while (isActive) {
                if (btServer.isClientConnected) {
                    pushTelemetry()
                    MediaSessionRepository.refreshSessions()
                }
                delay(15_000L)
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
            }

            MessageType.SCREEN_OFF -> {
                val (ok, msg) = app.shizukuManager.forceScreenOff()
                sendResult(envelope.id, MessageType.SCREEN_OFF, ok, msg)
                pushTelemetry()
            }

            MessageType.SCREEN_WAKE -> {
                val (ok, msg) = app.shizukuManager.wakeDisplay()
                sendResult(envelope.id, MessageType.SCREEN_WAKE, ok, msg)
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
                    DiagnosticLog.info(tag, "Ghost-Touch Guard set to ${payload.enabled}")
                    sendResult(
                        envelope.id,
                        MessageType.SET_GHOST_GUARD,
                        true,
                        "Ghost-Touch Guard ${if (payload.enabled) "ON" else "OFF"}"
                    )
                    pushTelemetry()
                }
            }

            MessageType.MEDIA_CONTROL -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaControlPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = MediaSessionRepository.dispatch(payload.action)
                    sendResult(envelope.id, MessageType.MEDIA_CONTROL, ok, msg)
                    delay(180L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.MEDIA_SEEK -> {
                val payload = runCatching { BridgeJson.decodePayload<MediaSeekPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = MediaSessionRepository.seekTo(payload.positionMs)
                    sendResult(envelope.id, MessageType.MEDIA_SEEK, ok, msg)
                    delay(150L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.SET_MEDIA_VOLUME -> {
                val payload = runCatching { BridgeJson.decodePayload<VolumePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val next = controls.setMediaVolume(payload.volume)
                    MediaSessionRepository.onVolumeChanged()
                    sendResult(envelope.id, MessageType.SET_MEDIA_VOLUME, true, "Volume $next")
                    pushTelemetry()
                }
            }

            MessageType.ADJUST_MEDIA_VOLUME -> {
                val payload = runCatching { BridgeJson.decodePayload<VolumePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val next = controls.adjustMediaVolume(payload.delta)
                    MediaSessionRepository.onVolumeChanged()
                    sendResult(envelope.id, MessageType.ADJUST_MEDIA_VOLUME, true, "Volume $next")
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
                    sendResult(envelope.id, MessageType.LAUNCH_APP, ok, msg)
                    delay(600L)
                    MediaSessionRepository.refreshSessions()
                }
            }

            MessageType.SET_MOBILE_DATA -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = app.shizukuManager.setMobileData(payload.enabled)
                    sendResult(envelope.id, MessageType.SET_MOBILE_DATA, ok, msg)
                    delay(350L)
                    pushTelemetry()
                }
            }

            MessageType.SET_TORCH -> {
                val payload = runCatching { BridgeJson.decodePayload<BoolTogglePayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = controls.setTorch(payload.enabled)
                    sendResult(envelope.id, MessageType.SET_TORCH, ok, msg)
                    pushTelemetry()
                }
            }

            MessageType.SET_RINGER_MODE -> {
                val payload = runCatching { BridgeJson.decodePayload<RingerPayload>(envelope) }.getOrNull()
                if (payload != null) {
                    val (ok, msg) = controls.setRingerMode(payload.mode)
                    sendResult(envelope.id, MessageType.SET_RINGER_MODE, ok, msg)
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
                sendResult(envelope.id, MessageType.FIND_DEVICE_START, ok, msg)
                pushTelemetry()
            }

            MessageType.FIND_DEVICE_STOP -> {
                controls.stopFindAlarm()
                sendResult(envelope.id, MessageType.FIND_DEVICE_STOP, true, "Alarm stopped")
                pushTelemetry()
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
            hotspotEnabled = controls.isHotspotEnabled(),
            shizukuAvailable = shizuku.binderAlive,
            shizukuAuthorized = shizuku.permissionGranted,
            shizukuBound = shizuku.serviceBound,
            shizukuUid = shizuku.uid,
            ghostGuardEnabled = ghostGuardEnabled,
            screenInteractive = controls.isScreenInteractive(),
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

    private fun registerSystemReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_BATTERY_CHANGED)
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
