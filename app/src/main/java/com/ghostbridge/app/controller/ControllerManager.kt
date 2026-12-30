package com.ghostbridge.app.controller

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.ghostbridge.app.data.bluetooth.ControllerBluetoothClient
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.data.model.BluetoothDeviceInfo
import com.ghostbridge.app.data.model.BoolTogglePayload
import com.ghostbridge.app.data.model.BridgeCallState
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeIncomingPayload
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.BridgeOutgoingCallPayload
import com.ghostbridge.app.data.model.BridgeSetupForwardingPayload
import com.ghostbridge.app.data.model.BridgeStateUpdatePayload
import com.ghostbridge.app.data.model.CallActionPayload
import com.ghostbridge.app.data.model.CallActionType
import com.ghostbridge.app.data.model.CallLogEntry
import com.ghostbridge.app.data.model.CallLogQueryPayload
import com.ghostbridge.app.data.model.CallLogResultPayload
import com.ghostbridge.app.data.model.CallStatePayload
import com.ghostbridge.app.data.model.ClipboardPayload
import com.ghostbridge.app.data.model.CloseAppPayload
import com.ghostbridge.app.data.model.CommandResultPayload
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ContactEntry
import com.ghostbridge.app.data.model.ContactsQueryPayload
import com.ghostbridge.app.data.model.ContactsResultPayload
import com.ghostbridge.app.data.model.DialPayload
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.LaunchAppPayload
import com.ghostbridge.app.data.model.LbControlPayload
import com.ghostbridge.app.data.model.LbPlayPlaylistPayload
import com.ghostbridge.app.data.model.LbPlaySongPayload
import com.ghostbridge.app.data.model.LbPlaylistItem
import com.ghostbridge.app.data.model.LbPlaylistSongsQueryPayload
import com.ghostbridge.app.data.model.LbPlaylistSongsResultPayload
import com.ghostbridge.app.data.model.LbPlaylistsResultPayload
import com.ghostbridge.app.data.model.LbSongItem
import com.ghostbridge.app.data.model.LbSongsQueryPayload
import com.ghostbridge.app.data.model.LbSongsResultPayload
import com.ghostbridge.app.data.model.LbStatusPayload
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaArtPayload
import com.ghostbridge.app.data.model.MediaBrowseRequestPayload
import com.ghostbridge.app.data.model.MediaBrowseResultPayload
import com.ghostbridge.app.data.model.MediaControlPayload
import com.ghostbridge.app.data.model.MediaPlayIdPayload
import com.ghostbridge.app.data.model.MediaQueuePayload
import com.ghostbridge.app.data.model.MediaSearchPlayPayload
import com.ghostbridge.app.data.model.MediaSeekPayload
import com.ghostbridge.app.data.model.MediaSkipQueuePayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.RecentAppEntry
import com.ghostbridge.app.data.model.RecentAppsResultPayload
import com.ghostbridge.app.data.model.MirrorPhase
import com.ghostbridge.app.data.model.MirrorStatusPayload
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
import com.ghostbridge.app.data.model.RestartShizukuPayload
import com.ghostbridge.app.data.model.RingerMode
import com.ghostbridge.app.data.model.RingerPayload
import com.ghostbridge.app.data.model.SmsInboxResultPayload
import com.ghostbridge.app.data.model.SmsMessageEntry
import com.ghostbridge.app.data.model.SmsQueryPayload
import com.ghostbridge.app.data.model.StartMirrorPayload
import com.ghostbridge.app.data.model.StopMirrorPayload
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
import kotlinx.coroutines.flow.update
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
    private val alertNotifier = AlertNotifier(context)
    private val mediaNotifier = MediaNotificationController(context)
    private val callNotifier = CallNotifier(context)
    val callBridge = ControllerCallBridgeManager(context, scope).also {
        ControllerCallBridgeManager.activeInstance = it
    }

    val connectionState: StateFlow<ConnectionState> = btClient.connectionState

    private val _telemetry = MutableStateFlow(HostTelemetry())
    val telemetry: StateFlow<HostTelemetry> = _telemetry.asStateFlow()

    private val _mediaState = MutableStateFlow(MediaState())
    val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

    // Local Samsung elapsedRealtime anchor prevents seekbar jumps from cross-phone clock skew!
    private val _mediaAnchorElapsedMs = MutableStateFlow(0L)
    val mediaAnchorElapsedMs: StateFlow<Long> = _mediaAnchorElapsedMs.asStateFlow()

    private val _mediaArtBitmap = MutableStateFlow<Bitmap?>(null)
    val mediaArtBitmap: StateFlow<Bitmap?> = _mediaArtBitmap.asStateFlow()

    private val _mediaQueue = MutableStateFlow(MediaQueuePayload())
    val mediaQueue: StateFlow<MediaQueuePayload> = _mediaQueue.asStateFlow()

    private val _mediaBrowseResult = MutableStateFlow<MediaBrowseResultPayload?>(null)
    val mediaBrowseResult: StateFlow<MediaBrowseResultPayload?> = _mediaBrowseResult.asStateFlow()

    private val _recentApps = MutableStateFlow<List<RecentAppEntry>>(emptyList())
    val recentApps: StateFlow<List<RecentAppEntry>> = _recentApps.asStateFlow()

    private val _bridgeState = MutableStateFlow(BridgeStateUpdatePayload())
    val bridgeState: StateFlow<BridgeStateUpdatePayload> = _bridgeState.asStateFlow()

    @Volatile
    private var seekHoldUntilElapsedMs = 0L

    @Volatile
    private var lastSeekTargetMs = 0L

    @Volatile
    private var lastMediaTrackKey = ""

    // Milestone 2: Calling & Alerts
    private val _callState = MutableStateFlow(CallStatePayload())
    val callState: StateFlow<CallStatePayload> = _callState.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactEntry>>(emptyList())
    val contacts: StateFlow<List<ContactEntry>> = _contacts.asStateFlow()

    private val _callLog = MutableStateFlow<List<CallLogEntry>>(emptyList())
    val callLog: StateFlow<List<CallLogEntry>> = _callLog.asStateFlow()

    private val _alerts = MutableStateFlow<List<AlertEventPayload>>(emptyList())
    val alerts: StateFlow<List<AlertEventPayload>> = _alerts.asStateFlow()

    private val _smsInbox = MutableStateFlow<List<SmsMessageEntry>>(emptyList())
    val smsInbox: StateFlow<List<SmsMessageEntry>> = _smsInbox.asStateFlow()

    // Milestone 3: Mirroring
    private val _mirrorStatus = MutableStateFlow(MirrorStatusPayload())
    val mirrorStatus: StateFlow<MirrorStatusPayload> = _mirrorStatus.asStateFlow()

    // Bluetooth Peek Mode + Text/UI Control (Binary zero-Base64!)
    private val _peekBinaryFrame = MutableStateFlow<PeekBinaryFrame?>(null)
    val peekBinaryFrame: StateFlow<PeekBinaryFrame?> = _peekBinaryFrame.asStateFlow()

    private val _peekUiElements = MutableStateFlow<PeekUiElementsPayload?>(null)
    val peekUiElements: StateFlow<PeekUiElementsPayload?> = _peekUiElements.asStateFlow()

    // LiteBeat Direct Library Bridge
    private val _lbSongs = MutableStateFlow<List<LbSongItem>>(emptyList())
    val lbSongs: StateFlow<List<LbSongItem>> = _lbSongs.asStateFlow()

    private val _lbSongsTotal = MutableStateFlow(0)
    val lbSongsTotal: StateFlow<Int> = _lbSongsTotal.asStateFlow()

    private val _lbPlaylists = MutableStateFlow<List<LbPlaylistItem>>(emptyList())
    val lbPlaylists: StateFlow<List<LbPlaylistItem>> = _lbPlaylists.asStateFlow()

    private val _lbPlaylistSongs = MutableStateFlow<List<LbSongItem>>(emptyList())
    val lbPlaylistSongs: StateFlow<List<LbSongItem>> = _lbPlaylistSongs.asStateFlow()

    private val _lbStatus = MutableStateFlow(LbStatusPayload())
    val lbStatus: StateFlow<LbStatusPayload> = _lbStatus.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var latestSettings: UserSettings = UserSettings()

    init {
        scope.launch {
            preferences.settings.collect { latestSettings = it }
        }
        scope.launch {
            btClient.incoming.collect { envelope ->
                runCatching { handleIncoming(envelope) }
                    .onFailure { DiagnosticLog.error(tag, "Incoming ${envelope.type} error", it) }
            }
        }
        scope.launch {
            btClient.incomingPeekFrames.collect { frame ->
                if (frame.unchanged) {
                    val prev = _peekBinaryFrame.value
                    if (prev != null) {
                        _peekBinaryFrame.value = PeekBinaryFrame(
                            imageBytes = prev.imageBytes,
                            screenWidth = frame.screenWidth,
                            screenHeight = frame.screenHeight,
                            sizeBytes = prev.sizeBytes,
                            captureMs = frame.captureMs,
                            unchanged = true,
                            timestampMs = frame.timestampMs
                        )
                    }
                } else if (frame.imageBytes.isNotEmpty()) {
                    _peekBinaryFrame.value = frame
                }
                btClient.sendPeekAck()
            }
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
        mediaNotifier.cancel()
        callNotifier.cancelAll()
        btClient.disconnect()
    }

    // --- Screen & Telemetry ---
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

    // --- Media ---
    fun sendMediaControl(action: MediaAction) = sendEnvelope(
        BridgeJson.envelope(MessageType.MEDIA_CONTROL, MediaControlPayload(action)),
        "Media control"
    )

    fun seekMedia(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        lastSeekTargetMs = clamped
        seekHoldUntilElapsedMs = SystemClock.elapsedRealtime() + 1_600L
        _mediaState.value = _mediaState.value.copy(positionMs = clamped)
        _mediaAnchorElapsedMs.value = SystemClock.elapsedRealtime()
        sendEnvelope(
            BridgeJson.envelope(MessageType.MEDIA_SEEK, MediaSeekPayload(clamped)),
            "Media seek"
        )
    }

    fun skipToQueueItem(queueId: Long) = sendEnvelope(
        BridgeJson.envelope(MessageType.MEDIA_SKIP_TO_QUEUE, MediaSkipQueuePayload(queueId)),
        "Skip to song"
    )

    fun searchAndPlayMedia(query: String, packageName: String = "") = sendEnvelope(
        BridgeJson.envelope(MessageType.MEDIA_SEARCH_PLAY, MediaSearchPlayPayload(query, packageName)),
        "Search music"
    )

    fun browseMedia(packageName: String = "", parentId: String = "") = sendEnvelope(
        BridgeJson.envelope(MessageType.MEDIA_BROWSE_REQUEST, MediaBrowseRequestPayload(packageName, parentId)),
        "Browse music app"
    )

    fun playMediaId(packageName: String, mediaId: String) = sendEnvelope(
        BridgeJson.envelope(MessageType.MEDIA_PLAY_ID, MediaPlayIdPayload(packageName, mediaId)),
        "Play item"
    )

    fun setMediaVolume(volume: Int) {
        _mediaState.value = _mediaState.value.copy(volume = volume)
        _telemetry.value = _telemetry.value.copy(mediaVolume = volume)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_MEDIA_VOLUME, VolumePayload(volume = volume)),
            "Volume"
        )
    }

    fun adjustMediaVolume(delta: Int) = sendEnvelope(
        BridgeJson.envelope(MessageType.ADJUST_MEDIA_VOLUME, VolumePayload(delta = delta)),
        "Volume"
    )

    fun launchApp(packageName: String, autoPlay: Boolean = latestSettings.autoPlayOnLaunch) = sendEnvelope(
        BridgeJson.envelope(MessageType.LAUNCH_APP, LaunchAppPayload(packageName, autoPlay)),
        "Launch app"
    )

    // --- Quick Controls (optimistic UI updates, silent on success!) ---
    fun setMobileData(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(mobileDataEnabled = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_MOBILE_DATA, BoolTogglePayload(enabled)),
            "Mobile data"
        )
    }

    fun setWifi(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(wifiEnabled = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_WIFI, BoolTogglePayload(enabled)),
            "Wi-Fi"
        )
    }

    fun restartShizuku(port: Int = latestSettings.localAdbPort) {
        _toastEvents.tryEmit("Sending Start Shizuku command (ADB :$port)...")
        sendEnvelope(
            BridgeJson.envelope(MessageType.RESTART_SHIZUKU, RestartShizukuPayload(port)),
            "Restart Shizuku"
        )
    }

    fun setHotspot(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(hotspotEnabled = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_HOTSPOT, BoolTogglePayload(enabled)),
            "Hotspot"
        )
    }

    fun setUsbTether(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(usbTetherEnabled = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_USB_TETHER, BoolTogglePayload(enabled)),
            "USB Tethering"
        )
    }

    fun setTorch(enabled: Boolean) {
        _telemetry.value = _telemetry.value.copy(torchOn = enabled)
        sendEnvelope(
            BridgeJson.envelope(MessageType.SET_TORCH, BoolTogglePayload(enabled)),
            "Torch"
        )
    }

    fun setRingerMode(mode: RingerMode) {
        _telemetry.value = _telemetry.value.copy(ringerMode = mode)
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
    fun startFindRedmi() {
        _telemetry.value = _telemetry.value.copy(findAlarmActive = true)
        sendEmpty(MessageType.FIND_DEVICE_START, "Find My Redmi")
    }

    fun stopFindRedmi() {
        _telemetry.value = _telemetry.value.copy(findAlarmActive = false)
        sendEmpty(MessageType.FIND_DEVICE_STOP, "Stop alarm")
    }

    fun lockPhone() {
        _telemetry.value = _telemetry.value.copy(screenInteractive = false, keyguardLocked = true)
        sendEmpty(MessageType.LOCK_PHONE, "Lock Phone")
    }

    fun wakePhone() {
        _telemetry.value = _telemetry.value.copy(screenInteractive = true)
        sendEmpty(MessageType.WAKE_PHONE, "Wake OS")
    }

    fun loadRecentApps() = sendEmpty(MessageType.GET_RECENT_APPS, "Recent apps")

    fun closeRecentApp(entry: RecentAppEntry) {
        _recentApps.update { list -> list.filterNot { it.packageName == entry.packageName } }
        sendEnvelope(
            BridgeJson.envelope(MessageType.CLOSE_APP, CloseAppPayload(entry.packageName, entry.taskId)),
            "Close app"
        )
    }

    fun clearRecentApps() = sendEmpty(MessageType.CLEAR_RECENT_APPS, "Clear recent apps")

    // --- Bluetooth Peek Mode (Zero Hotspot) ---
    fun capturePeek(
        maxWidth: Int = latestSettings.peekWidth,
        quality: Int = latestSettings.peekQuality,
        format: String = latestSettings.peekFormat,
        grayscale: Boolean = latestSettings.peekGrayscale,
        skipUnchanged: Boolean = false
    ) = sendEnvelope(
        BridgeJson.envelope(
            MessageType.PEEK_CAPTURE,
            PeekCapturePayload(maxWidth, quality, format, grayscale, skipUnchanged)
        ),
        "BT Peek capture"
    )

    fun startPeekStream(
        maxWidth: Int = latestSettings.peekWidth,
        quality: Int = latestSettings.peekQuality,
        format: String = latestSettings.peekFormat,
        grayscale: Boolean = latestSettings.peekGrayscale,
        minIntervalMs: Long = latestSettings.peekAutoIntervalMs
    ) = sendEnvelope(
        BridgeJson.envelope(
            MessageType.PEEK_START_STREAM,
            PeekStreamPayload(maxWidth, quality, format, grayscale, minIntervalMs)
        ),
        "BT Peek live stream"
    )

    fun dumpPeekUi() = sendEmpty(MessageType.PEEK_DUMP_UI, "Screen text dump")

    fun stopPeek() = sendEmpty(MessageType.PEEK_STOP, "Stop BT Peek")

    fun sendPeekTap(x: Int, y: Int) = sendEnvelope(
        BridgeJson.envelope(MessageType.PEEK_TAP, PeekTapPayload(x, y)),
        "Tap"
    )

    fun sendPeekSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 260) = sendEnvelope(
        BridgeJson.envelope(MessageType.PEEK_SWIPE, PeekSwipePayload(x1, y1, x2, y2, durationMs)),
        "Swipe"
    )

    fun sendPeekText(text: String) = sendEnvelope(
        BridgeJson.envelope(MessageType.PEEK_TEXT, PeekTextPayload(text)),
        "Type text"
    )

    fun sendPeekKeycode(keycode: Int) = sendEnvelope(
        BridgeJson.envelope(MessageType.PEEK_KEYCODE, PeekKeycodePayload(keycode)),
        "Key event"
    )

    // --- LiteBeat Direct Library Bridge ---
    fun lbLoadSongs(query: String = "", offset: Int = 0, limit: Int = 60) = sendEnvelope(
        BridgeJson.envelope(MessageType.LB_GET_SONGS, LbSongsQueryPayload(query, offset, limit)),
        "LiteBeat songs"
    )

    fun lbLoadPlaylists() = sendEmpty(MessageType.LB_GET_PLAYLISTS, "LiteBeat playlists")

    fun lbLoadPlaylistSongs(playlistId: Long) = sendEnvelope(
        BridgeJson.envelope(MessageType.LB_GET_PLAYLIST_SONGS, LbPlaylistSongsQueryPayload(playlistId)),
        "LiteBeat playlist songs"
    )

    fun lbPlaySong(songId: Long, playlistId: Long = 0L, shuffle: Boolean? = null) = sendEnvelope(
        BridgeJson.envelope(MessageType.LB_PLAY_SONG, LbPlaySongPayload(songId, playlistId, shuffle)),
        "LiteBeat play song"
    )

    fun lbPlayPlaylist(playlistId: Long, shuffle: Boolean = false) = sendEnvelope(
        BridgeJson.envelope(MessageType.LB_PLAY_PLAYLIST, LbPlayPlaylistPayload(playlistId, shuffle)),
        "LiteBeat play playlist"
    )

    fun lbControl(control: String, positionMs: Long = 0L) = sendEnvelope(
        BridgeJson.envelope(MessageType.LB_CONTROL, LbControlPayload(control, positionMs)),
        "LiteBeat control"
    )

    // --- Milestone 2: Calling ---
    fun searchContacts(query: String) = sendEnvelope(
        BridgeJson.envelope(MessageType.GET_CONTACTS, ContactsQueryPayload(query = query, limit = 40)),
        "Contacts search"
    )

    fun loadCallLog() = sendEnvelope(
        BridgeJson.envelope(MessageType.GET_CALL_LOG, CallLogQueryPayload(limit = 30)),
        "Recent calls"
    )

    fun dialNumber(number: String) = sendEnvelope(
        BridgeJson.envelope(MessageType.DIAL_NUMBER, DialPayload(number = number)),
        "Dial call"
    )

    fun sendCallAction(action: CallActionType) {
        when (action) {
            CallActionType.TOGGLE_MUTE -> {
                _callState.value = _callState.value.copy(isMuted = !_callState.value.isMuted)
                callNotifier.update(_callState.value, latestSettings.callBridgeEnabled)
            }
            CallActionType.TOGGLE_SPEAKER -> {
                _callState.value = _callState.value.copy(isSpeakerOn = !_callState.value.isSpeakerOn)
                callNotifier.update(_callState.value, latestSettings.callBridgeEnabled)
            }
            CallActionType.REJECT_OR_END -> {
                // Keep state until Host confirms or user taps Dismiss X
            }
            CallActionType.ACCEPT -> Unit
        }
        sendEnvelope(
            BridgeJson.envelope(MessageType.CALL_ACTION, CallActionPayload(action = action)),
            "Call action"
        )
    }

    // --- Hybrid Remote Call Audio Bridge ---
    fun startBridgedOutgoingCall(targetNumber: String) {
        val hostNum = latestSettings.hostPhoneNumber.trim()
        val ctrlNum = latestSettings.controllerPhoneNumber.trim()
        if (ctrlNum.isBlank()) {
            _toastEvents.tryEmit("Set Samsung (Controller) number in Call Bridge Settings first")
            return
        }
        callBridge.expectCall(
            expectedCallerNumber = hostNum,
            hostNumberFallback = hostNum,
            action = ExpectedBridgeAction.AUTO_ANSWER,
            ttlMs = 25_000L
        )
        _bridgeState.value = BridgeStateUpdatePayload(
            state = BridgeCallState.DIALING_CONTROLLER,
            message = "Calling Samsung to bridge audio...",
            targetNumber = targetNumber
        )
        sendEnvelope(
            BridgeJson.envelope(
                MessageType.BRIDGE_OUTGOING_CALL,
                BridgeOutgoingCallPayload(targetNumber = targetNumber, controllerNumber = ctrlNum)
            ),
            "Bridged outgoing call"
        )
    }

    fun acceptBridgedIncoming(callerNumber: String = _callState.value.number) {
        callBridge.expectCall(
            expectedCallerNumber = callerNumber,
            hostNumberFallback = latestSettings.hostPhoneNumber,
            action = ExpectedBridgeAction.AUTO_ANSWER,
            ttlMs = 18_000L
        )
        callNotifier.cancelAll()
        sendEnvelope(
            BridgeJson.envelope(MessageType.BRIDGE_INCOMING_ACCEPT, BridgeIncomingPayload(callerNumber)),
            "Bridge accept"
        )
    }

    fun declineBridgedIncoming(callerNumber: String = _callState.value.number) {
        callBridge.expectCall(
            expectedCallerNumber = callerNumber,
            hostNumberFallback = latestSettings.hostPhoneNumber,
            action = ExpectedBridgeAction.AUTO_REJECT,
            ttlMs = 18_000L
        )
        callNotifier.cancelAll()
        sendEnvelope(
            BridgeJson.envelope(MessageType.BRIDGE_INCOMING_DECLINE, BridgeIncomingPayload(callerNumber)),
            "Bridge decline"
        )
    }

    fun hangupBridgeAll() {
        callBridge.clearExpectation()
        _bridgeState.value = BridgeStateUpdatePayload()
        sendEmpty(MessageType.BRIDGE_HANGUP_ALL, "Hangup bridge")
    }

    fun setupHostForwarding(ussdCode: String) = sendEnvelope(
        BridgeJson.envelope(MessageType.BRIDGE_SETUP_FORWARDING, BridgeSetupForwardingPayload(ussdCode)),
        "Setup forwarding"
    )

    fun dismissCallOverlay() {
        _callState.value = CallStatePayload()
        callNotifier.cancelAll()
    }

    // --- Alerts & SMS Inbox & 1:1 Notification Sync ---
    fun clearAlerts() {
        _alerts.value = emptyList()
    }

    fun loadSmsInbox(query: String = "") = sendEnvelope(
        BridgeJson.envelope(MessageType.GET_SMS_INBOX, SmsQueryPayload(query = query, limit = 50)),
        "SMS inbox"
    )

    fun dismissRemoteNotification(notifKey: String) {
        if (notifKey.isNotBlank()) {
            alertNotifier.cancelByRemoteKey(notifKey)
            _alerts.update { list -> list.filterNot { it.notifKey == notifKey } }
        }
        sendEnvelope(
            BridgeJson.envelope(MessageType.NOTIFICATION_DISMISS, NotificationDismissPayload(notifKey)),
            "Dismiss notification"
        )
    }

    fun triggerRemoteNotificationAction(notifKey: String, actionIndex: Int, replyText: String? = null) {
        sendEnvelope(
            BridgeJson.envelope(
                MessageType.NOTIFICATION_ACTION,
                NotificationActionPayload(notifKey, actionIndex, replyText)
            ),
            "Notification action"
        )
    }

    fun copyTextLocal(label: String, text: String) {
        scope.launch(Dispatchers.Main) {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText(label, text))
            _toastEvents.emit("Copied: $text")
        }
    }

    // --- Milestone 3: Mirroring ---
    fun startMirror(
        maxSize: Int = latestSettings.mirrorMaxSize,
        maxFps: Int = latestSettings.mirrorMaxFps,
        bitRate: Int = latestSettings.mirrorBitRate,
        useExternalScrcpy: Boolean = latestSettings.useExternalScrcpy
    ) {
        _mirrorStatus.value = MirrorStatusPayload(
            phase = MirrorPhase.ENABLING_HOTSPOT,
            message = "Requesting Host Hotspot & scrcpy..."
        )
        sendEnvelope(
            BridgeJson.envelope(
                MessageType.START_MIRROR,
                StartMirrorPayload(
                    maxSize = maxSize,
                    maxFps = maxFps,
                    bitRate = bitRate,
                    useExternalScrcpy = useExternalScrcpy
                )
            ),
            "Start Mirror"
        )
    }

    fun stopMirror(stopHotspot: Boolean = latestSettings.autoStopHotspotOnMirrorExit) {
        sendEnvelope(
            BridgeJson.envelope(MessageType.STOP_MIRROR, StopMirrorPayload(stopHotspot = stopHotspot)),
            "Stop Mirror"
        )
        _mirrorStatus.value = MirrorStatusPayload(
            phase = MirrorPhase.IDLE,
            message = if (stopHotspot) "Mirror stopped • Hotspot OFF" else "Mirror stopped • Hotspot kept ON"
        )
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
                val t = runCatching { BridgeJson.decodePayload<HostTelemetry>(envelope) }.getOrNull() ?: return
                _telemetry.value = t
                batteryAlerts.evaluate(
                    batteryPercent = t.batteryPercent,
                    isCharging = t.isCharging,
                    lowThreshold = latestSettings.lowBatteryThreshold,
                    highThreshold = latestSettings.highBatteryThreshold
                )
            }

            MessageType.MEDIA_STATE -> {
                val raw = runCatching { BridgeJson.decodePayload<MediaState>(envelope) }.getOrNull() ?: return
                val nowElapsed = SystemClock.elapsedRealtime()
                val trackKey = "${raw.packageName}|${raw.title}|${raw.artist}"
                val trackChanged = trackKey != lastMediaTrackKey
                if (trackChanged) {
                    lastMediaTrackKey = trackKey
                    seekHoldUntilElapsedMs = 0L
                    if (raw.albumArtHash.isEmpty()) {
                        _mediaArtBitmap.value = null
                    }
                }
                // Guard seekbar against stale host position echo right after user scrubs
                val stabilized = if (!trackChanged && nowElapsed < seekHoldUntilElapsedMs &&
                    kotlin.math.abs(raw.positionMs - lastSeekTargetMs) > 1_200L
                ) {
                    raw.copy(positionMs = lastSeekTargetMs)
                } else {
                    raw
                }
                _mediaState.value = stabilized
                _mediaAnchorElapsedMs.value = nowElapsed
                mediaNotifier.updateMedia(
                    state = stabilized,
                    onAction = { action -> sendMediaControl(action) },
                    onSeek = { pos -> seekMedia(pos) }
                )
            }

            MessageType.MEDIA_ART -> {
                val art = runCatching { BridgeJson.decodePayload<MediaArtPayload>(envelope) }.getOrNull() ?: return
                val bmp = mediaNotifier.updateArt(art)
                if (bmp != null) {
                    _mediaArtBitmap.value = bmp
                }
            }

            MessageType.MEDIA_QUEUE -> {
                val q = runCatching { BridgeJson.decodePayload<MediaQueuePayload>(envelope) }.getOrNull() ?: return
                _mediaQueue.value = q
            }

            MessageType.MEDIA_BROWSE_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<MediaBrowseResultPayload>(envelope) }.getOrNull() ?: return
                _mediaBrowseResult.value = res
            }

            MessageType.RECENT_APPS_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<RecentAppsResultPayload>(envelope) }.getOrNull() ?: return
                _recentApps.value = res.apps
            }

            MessageType.BRIDGE_STATE_UPDATE -> {
                val bs = runCatching { BridgeJson.decodePayload<BridgeStateUpdatePayload>(envelope) }.getOrNull() ?: return
                _bridgeState.value = bs
                if (bs.state == BridgeCallState.FAILED && bs.message.isNotBlank()) {
                    _toastEvents.emit(bs.message)
                }
            }

            MessageType.CLIPBOARD_DATA -> {
                val payload = runCatching { BridgeJson.decodePayload<ClipboardPayload>(envelope) }.getOrNull() ?: return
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
                val res = runCatching { BridgeJson.decodePayload<CommandResultPayload>(envelope) }.getOrNull() ?: return
                // Only show snackbar on real errors, explicit 3s test, or Shizuku restart result!
                if (!res.success && res.message.isNotBlank()) {
                    _toastEvents.emit("Error: ${res.message}")
                    DiagnosticLog.error(tag, "${res.action}: ${res.message}")
                } else if (res.action in setOf(
                        MessageType.TEST_SCREEN_OFF,
                        MessageType.RESTART_SHIZUKU,
                        MessageType.CLEAR_RECENT_APPS,
                        MessageType.BRIDGE_SETUP_FORWARDING,
                        MessageType.MEDIA_SEARCH_PLAY
                    ) && res.message.isNotBlank()
                ) {
                    _toastEvents.emit(res.message)
                }
            }

            MessageType.CONTACTS_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<ContactsResultPayload>(envelope) }.getOrNull() ?: return
                _contacts.value = res.contacts
            }

            MessageType.CALL_LOG_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<CallLogResultPayload>(envelope) }.getOrNull() ?: return
                _callLog.value = res.entries
            }

            MessageType.CALL_STATE -> {
                val state = runCatching { BridgeJson.decodePayload<CallStatePayload>(envelope) }.getOrNull() ?: return
                _callState.value = state
                callNotifier.update(state, latestSettings.callBridgeEnabled)
            }

            MessageType.ALERT_EVENT -> {
                val event = runCatching { BridgeJson.decodePayload<AlertEventPayload>(envelope) }.getOrNull() ?: return
                _alerts.update { current -> (listOf(event) + current).take(100) }
                alertNotifier.showAlert(event)
            }

            MessageType.SMS_INBOX_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<SmsInboxResultPayload>(envelope) }.getOrNull() ?: return
                _smsInbox.value = res.messages
            }

            MessageType.NOTIFICATION_DISMISSED_REMOTE -> {
                val payload = runCatching { BridgeJson.decodePayload<NotificationDismissPayload>(envelope) }.getOrNull() ?: return
                alertNotifier.cancelByRemoteKey(payload.notifKey)
                _alerts.update { list -> list.filterNot { it.notifKey == payload.notifKey } }
            }

            MessageType.MIRROR_STATUS -> {
                val ms = runCatching { BridgeJson.decodePayload<MirrorStatusPayload>(envelope) }.getOrNull() ?: return
                _mirrorStatus.value = ms
                if (ms.phase == MirrorPhase.ERROR && ms.message.isNotBlank()) {
                    _toastEvents.emit("Mirror error: ${ms.message}")
                }
            }

            MessageType.PEEK_FRAME -> {
                // Legacy JSON fallback frame (if ever received from an older Host build)
                val frame = runCatching { BridgeJson.decodePayload<PeekFramePayload>(envelope) }.getOrNull() ?: return
                val prev = _peekBinaryFrame.value
                if (frame.unchanged && prev != null) {
                    _peekBinaryFrame.value = PeekBinaryFrame(
                        imageBytes = prev.imageBytes,
                        screenWidth = frame.screenWidth,
                        screenHeight = frame.screenHeight,
                        sizeBytes = prev.sizeBytes,
                        captureMs = frame.captureMs,
                        unchanged = true,
                        timestampMs = frame.timestampMs
                    )
                } else if (frame.base64Jpeg.isNotEmpty()) {
                    val bytes = runCatching {
                        android.util.Base64.decode(frame.base64Jpeg, android.util.Base64.NO_WRAP)
                    }.getOrNull() ?: return
                    _peekBinaryFrame.value = PeekBinaryFrame(
                        imageBytes = bytes,
                        screenWidth = frame.screenWidth,
                        screenHeight = frame.screenHeight,
                        sizeBytes = frame.sizeBytes,
                        captureMs = frame.captureMs,
                        unchanged = false,
                        timestampMs = frame.timestampMs
                    )
                }
            }

            MessageType.PEEK_UI_ELEMENTS -> {
                val ui = runCatching { BridgeJson.decodePayload<PeekUiElementsPayload>(envelope) }.getOrNull() ?: return
                _peekUiElements.value = ui
            }

            MessageType.LB_SONGS_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<LbSongsResultPayload>(envelope) }.getOrNull() ?: return
                _lbSongs.value = res.songs
                _lbSongsTotal.value = res.total
            }

            MessageType.LB_PLAYLISTS_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<LbPlaylistsResultPayload>(envelope) }.getOrNull() ?: return
                _lbPlaylists.value = res.playlists
            }

            MessageType.LB_PLAYLIST_SONGS_RESULT -> {
                val res = runCatching { BridgeJson.decodePayload<LbPlaylistSongsResultPayload>(envelope) }.getOrNull() ?: return
                _lbPlaylistSongs.value = res.songs
            }

            MessageType.LB_STATUS -> {
                val st = runCatching { BridgeJson.decodePayload<LbStatusPayload>(envelope) }.getOrNull() ?: return
                _lbStatus.value = st
            }
        }
    }
}
