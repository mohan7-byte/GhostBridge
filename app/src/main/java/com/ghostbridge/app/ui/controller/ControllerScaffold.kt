package com.ghostbridge.app.ui.controller

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.ghostbridge.app.ui.components.GhostSlider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.data.model.BluetoothDeviceInfo
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.prefs.UserSettings
import com.ghostbridge.app.ui.permissions.PermissionHelper
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ControllerTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    MUSIC("Music", Icons.Rounded.MusicNote),
    CALLS("Calls", Icons.Rounded.Call),
    ALERTS("Alerts", Icons.Rounded.Notifications)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControllerScaffold(
    onSwitchRole: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as GhostBridgeApp
    val controller = app.controllerManager
    val scope = rememberCoroutineScope()

    val settings by app.preferences.settings.collectAsState(initial = UserSettings())
    val connState by controller.connectionState.collectAsState()
    val telemetry by controller.telemetry.collectAsState()
    val mediaState by controller.mediaState.collectAsState()
    val mediaArtBitmap by controller.mediaArtBitmap.collectAsState()
    val mediaAnchorElapsedMs by controller.mediaAnchorElapsedMs.collectAsState()
    val mediaQueue by controller.mediaQueue.collectAsState()
    val mediaBrowseResult by controller.mediaBrowseResult.collectAsState()
    val recentApps by controller.recentApps.collectAsState()
    val bridgeState by controller.bridgeState.collectAsState()
    val callState by controller.callState.collectAsState()
    val contacts by controller.contacts.collectAsState()
    val callLog by controller.callLog.collectAsState()
    val alerts by controller.alerts.collectAsState()
    val smsInbox by controller.smsInbox.collectAsState()
    val mirrorStatus by controller.mirrorStatus.collectAsState()
    val peekFrame by controller.peekBinaryFrame.collectAsState()
    val peekUiElements by controller.peekUiElements.collectAsState()
    val lbSongs by controller.lbSongs.collectAsState()
    val lbSongsTotal by controller.lbSongsTotal.collectAsState()
    val lbPlaylists by controller.lbPlaylists.collectAsState()
    val lbPlaylistSongs by controller.lbPlaylistSongs.collectAsState()
    val lbStatus by controller.lbStatus.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by rememberSaveable { mutableStateOf(ControllerTab.HOME) }
    var showMirrorOverlay by remember { mutableStateOf(false) }
    var showPeekOverlay by remember { mutableStateOf(false) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showBridgeSettings by remember { mutableStateOf(false) }
    var roleRefreshTick by remember { mutableIntStateOf(0) }
    var pairedDevices by remember { mutableStateOf<List<BluetoothDeviceInfo>>(emptyList()) }
    var autoConnectTriggered by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        pairedDevices = controller.getPairedDevices()
        controller.autoConnectIfConfigured(settings)
        roleRefreshTick++
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        roleRefreshTick++
    }

    LaunchedEffect(Unit) {
        controller.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(settings.hostMacAddress) {
        if (!autoConnectTriggered && !settings.hostMacAddress.isNullOrBlank()) {
            autoConnectTriggered = true
            if (PermissionHelper.hasBluetoothConnectPermission(context)) {
                controller.autoConnectIfConfigured(settings)
            }
        }
    }

    fun openDevicePicker() {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            permLauncher.launch(PermissionHelper.requiredRuntimePermissions())
            return
        }
        if (!controller.isBluetoothEnabled()) {
            runCatching { context.startActivity(PermissionHelper.bluetoothEnableIntent()) }
            return
        }
        pairedDevices = controller.getPairedDevices()
        showDevicePicker = true
    }

    if (showMirrorOverlay) {
        MirrorScreen(
            mirrorStatus = mirrorStatus,
            useExternalScrcpy = settings.useExternalScrcpy,
            autoStopHotspotOnExit = settings.autoStopHotspotOnMirrorExit,
            maxSize = settings.mirrorMaxSize,
            maxFps = settings.mirrorMaxFps,
            bitRate = settings.mirrorBitRate,
            fillScreen = settings.mirrorFillScreen,
            onForceScreenOff = { controller.forceScreenOff() },
            onChangeQuality = { newSize, newFps, newBit, newFill ->
                scope.launch {
                    app.preferences.setMirrorQuality(newSize, newFps, newBit)
                    app.preferences.setMirrorFillScreen(newFill)
                }
                if (newSize != settings.mirrorMaxSize || newFps != settings.mirrorMaxFps || newBit != settings.mirrorBitRate) {
                    controller.startMirror(newSize, newFps, newBit, settings.useExternalScrcpy)
                }
            },
            onCopyText = { label, text -> controller.copyTextLocal(label, text) },
            onExit = {
                showMirrorOverlay = false
                controller.stopMirror(stopHotspot = settings.autoStopHotspotOnMirrorExit)
            }
        )
        return
    }

    if (showPeekOverlay) {
        BluetoothPeekScreen(
            peekFrame = peekFrame,
            peekUiElements = peekUiElements,
            screenInteractive = telemetry.screenInteractive,
            keyguardLocked = telemetry.keyguardLocked,
            displayBlanked = telemetry.displayBlanked,
            preset = settings.peekPreset,
            peekWidth = settings.peekWidth,
            peekQuality = settings.peekQuality,
            peekFormat = settings.peekFormat,
            peekGrayscale = settings.peekGrayscale,
            autoIntervalMs = settings.peekAutoIntervalMs,
            onSaveSettings = { p, w, q, f, g, intMs ->
                scope.launch { app.preferences.setPeekSettings(p, w, q, f, g, intMs) }
            },
            onCapture = { w, q, f, g, skip -> controller.capturePeek(w, q, f, g, skip) },
            onStartStream = { w, q, f, g, intMs -> controller.startPeekStream(w, q, f, g, intMs) },
            onDumpUi = { controller.dumpPeekUi() },
            onTap = { x, y -> controller.sendPeekTap(x, y) },
            onSwipe = { x1, y1, x2, y2, dur -> controller.sendPeekSwipe(x1, y1, x2, y2, dur) },
            onSendText = { controller.sendPeekText(it) },
            onKeycode = { controller.sendPeekKeycode(it) },
            onLockPhone = { controller.lockPhone() },
            onForceScreenOff = { controller.forceScreenOff() },
            onStopPeek = { controller.stopPeek() },
            onExit = { showPeekOverlay = false }
        )
        return
    }

    Scaffold(
        containerColor = GhostColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "GhostBridge",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when (connState.status) {
                                ConnectionStatus.CONNECTED -> {
                                    val ping = connState.lastPingMs?.let { " • ${it}ms" } ?: ""
                                    "Linked: ${connState.remoteName ?: "Host"}$ping"
                                }
                                else -> connState.detail.ifBlank { "Tap Bluetooth to select Host" }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (connState.status == ConnectionStatus.CONNECTED) {
                                GhostColors.Secondary
                            } else {
                                GhostColors.TextSecondary
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = GhostColors.Background,
                    titleContentColor = GhostColors.TextPrimary
                ),
                actions = {
                    IconButton(onClick = { openDevicePicker() }) {
                        Icon(
                            imageVector = if (connState.status == ConnectionStatus.CONNECTED) {
                                Icons.Rounded.BluetoothConnected
                            } else {
                                Icons.Rounded.Bluetooth
                            },
                            contentDescription = "Connect Host",
                            tint = if (connState.status == ConnectionStatus.CONNECTED) {
                                GhostColors.Secondary
                            } else {
                                GhostColors.Primary
                            }
                        )
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = GhostColors.TextSecondary
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = GhostColors.Surface,
                tonalElevation = 0.dp
            ) {
                ControllerTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { activeTab = tab },
                        icon = {
                            Icon(imageVector = tab.icon, contentDescription = tab.label)
                        },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = GhostColors.Primary,
                            selectedTextColor = GhostColors.Primary,
                            indicatorColor = GhostColors.Primary.copy(alpha = 0.16f),
                            unselectedIconColor = GhostColors.TextSecondary,
                            unselectedTextColor = GhostColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ActiveCallOverlay(
                callState = callState,
                bridgeModeEnabled = settings.callBridgeEnabled,
                onAction = { controller.sendCallAction(it) },
                onBridgeAccept = { controller.acceptBridgedIncoming(callState.number) },
                onBridgeDecline = { controller.declineBridgedIncoming(callState.number) },
                onDismiss = { controller.dismissCallOverlay() }
            )

            val qualityLabel = remember(settings.mirrorMaxSize, settings.mirrorMaxFps, settings.mirrorBitRate) {
                val res = if (settings.mirrorMaxSize <= 0) "Native" else "${settings.mirrorMaxSize}p"
                val mb = settings.mirrorBitRate / 1_000_000
                "$res • ${settings.mirrorMaxFps}fps • ${mb}M"
            }

            when (activeTab) {
                ControllerTab.HOME -> HomeTab(
                    connState = connState,
                    telemetry = telemetry,
                    mirrorStatus = mirrorStatus,
                    mirrorQualityLabel = qualityLabel,
                    savedHostName = settings.hostDeviceName,
                    recentApps = recentApps,
                    onConnectClick = { openDevicePicker() },
                    onReconnectClick = { controller.reconnectSavedHost() },
                    onDisconnectClick = { controller.disconnect() },
                    onRefreshClick = { controller.requestTelemetry() },
                    onStartMirrorClick = {
                        if (connState.status == ConnectionStatus.CONNECTED) {
                            showMirrorOverlay = true
                            controller.startMirror(
                                maxSize = settings.mirrorMaxSize,
                                maxFps = settings.mirrorMaxFps,
                                bitRate = settings.mirrorBitRate,
                                useExternalScrcpy = settings.useExternalScrcpy
                            )
                        } else {
                            openDevicePicker()
                        }
                    },
                    onOpenPeekClick = {
                        if (connState.status == ConnectionStatus.CONNECTED) {
                            showPeekOverlay = true
                        } else {
                            openDevicePicker()
                        }
                    },
                    onForceScreenOff = { controller.forceScreenOff() },
                    onWakeDisplay = { controller.wakeDisplay() },
                    onLockPhone = { controller.lockPhone() },
                    onWakeOs = { controller.wakePhone() },
                    onTestScreenOff3s = { controller.testScreenOff3s() },
                    onToggleGhostGuard = { controller.setGhostGuard(it) },
                    onToggleMobileData = { controller.setMobileData(it) },
                    onToggleWifi = { controller.setWifi(it) },
                    onToggleHotspot = { controller.setHotspot(it) },
                    onToggleUsbTether = { controller.setUsbTether(it) },
                    onToggleTorch = { controller.setTorch(it) },
                    onLoadRecentApps = { controller.loadRecentApps() },
                    onCloseRecentApp = { controller.closeRecentApp(it) },
                    onClearRecentApps = { controller.clearRecentApps() },
                    onRestartShizuku = { controller.restartShizuku(settings.localAdbPort) },
                    onSetRingerMode = { controller.setRingerMode(it) },
                    onPushClipboard = { controller.pushClipboardFromDevice() },
                    onPullClipboard = { controller.pullClipboardFromHost() },
                    onStartFindRedmi = { controller.startFindRedmi() },
                    onStopFindRedmi = { controller.stopFindRedmi() }
                )

                ControllerTab.MUSIC -> MusicTab(
                    isConnected = connState.status == ConnectionStatus.CONNECTED,
                    mediaState = mediaState,
                    mediaArtBitmap = mediaArtBitmap,
                    mediaAnchorElapsedMs = mediaAnchorElapsedMs,
                    mediaQueue = mediaQueue,
                    mediaBrowseResult = mediaBrowseResult,
                    quickApps = settings.quickApps,
                    autoPlayOnLaunch = settings.autoPlayOnLaunch,
                    lbSongs = lbSongs,
                    lbSongsTotal = lbSongsTotal,
                    lbPlaylists = lbPlaylists,
                    lbPlaylistSongs = lbPlaylistSongs,
                    lbStatus = lbStatus,
                    onToggleAutoPlay = { enabled ->
                        scope.launch { app.preferences.setAutoPlayOnLaunch(enabled) }
                    },
                    onMediaAction = { controller.sendMediaControl(it) },
                    onSeek = { controller.seekMedia(it) },
                    onSkipToQueueItem = { controller.skipToQueueItem(it) },
                    onSearchAndPlay = { q, pkg -> controller.searchAndPlayMedia(q, pkg) },
                    onBrowseMedia = { pkg, pid -> controller.browseMedia(pkg, pid) },
                    onPlayMediaId = { pkg, id -> controller.playMediaId(pkg, id) },
                    onSetVolume = { controller.setMediaVolume(it) },
                    onAdjustVolume = { controller.adjustMediaVolume(it) },
                    onLaunchApp = { controller.launchApp(it, settings.autoPlayOnLaunch) },
                    onAddQuickApp = { entry ->
                        scope.launch { app.preferences.addQuickApp(entry, settings.quickApps) }
                    },
                    onRemoveQuickApp = { pkg ->
                        scope.launch { app.preferences.removeQuickApp(pkg, settings.quickApps) }
                    },
                    onLbLoadSongs = { controller.lbLoadSongs(it) },
                    onLbLoadPlaylists = { controller.lbLoadPlaylists() },
                    onLbLoadPlaylistSongs = { controller.lbLoadPlaylistSongs(it) },
                    onLbPlaySong = { id, plId, shuf -> controller.lbPlaySong(id, plId, shuf) },
                    onLbPlayPlaylist = { plId, shuf -> controller.lbPlayPlaylist(plId, shuf) },
                    onLbControl = { controller.lbControl(it) }
                )

                ControllerTab.CALLS -> CallsTab(
                    isConnected = connState.status == ConnectionStatus.CONNECTED,
                    bridgeEnabled = settings.callBridgeEnabled,
                    bridgeState = bridgeState,
                    contacts = contacts,
                    callLog = callLog,
                    onOpenBridgeSettings = { showBridgeSettings = true },
                    onHangupBridge = { controller.hangupBridgeAll() },
                    onSearchContacts = { controller.searchContacts(it) },
                    onLoadCallLog = { controller.loadCallLog() },
                    onDial = { num ->
                        if (settings.callBridgeEnabled) {
                            controller.startBridgedOutgoingCall(num)
                        } else {
                            controller.dialNumber(num)
                        }
                    }
                )

                ControllerTab.ALERTS -> AlertsTab(
                    isConnected = connState.status == ConnectionStatus.CONNECTED,
                    alerts = alerts,
                    smsInbox = smsInbox,
                    onLoadSmsInbox = { controller.loadSmsInbox(it) },
                    onCopyOtp = { controller.copyTextLocal("OTP", it) },
                    onCopyText = { lbl, txt -> controller.copyTextLocal(lbl, txt) },
                    onDialSender = { num -> controller.dialNumber(num) },
                    onTriggerAction = { key, idx, reply -> controller.triggerRemoteNotificationAction(key, idx, reply) },
                    onDismissNotification = { key -> controller.dismissRemoteNotification(key) },
                    onClearAll = { controller.clearAlerts() }
                )
            }
        }
    }

    if (showDevicePicker) {
        DevicePickerDialog(
            devices = pairedDevices,
            selectedMac = settings.hostMacAddress,
            isConnected = connState.status == ConnectionStatus.CONNECTED,
            onDismiss = { showDevicePicker = false },
            onRefresh = { pairedDevices = controller.getPairedDevices() },
            onSelect = { device ->
                showDevicePicker = false
                controller.connectToHost(device)
            },
            onDisconnect = {
                showDevicePicker = false
                controller.disconnect()
            }
        )
    }

    if (showSettingsDialog) {
        ControllerSettingsDialog(
            settings = settings,
            onDismiss = { showSettingsDialog = false },
            onSaveThresholds = { low, high ->
                scope.launch { app.preferences.setBatteryThresholds(low, high) }
            },
            onSaveMirrorQuality = { size, fps, bit, fill ->
                scope.launch {
                    app.preferences.setMirrorQuality(size, fps, bit)
                    app.preferences.setMirrorFillScreen(fill)
                }
            },
            onToggleAutoConnect = { enabled ->
                scope.launch { app.preferences.setAutoConnect(enabled) }
            },
            onToggleExternalScrcpy = { enabled ->
                scope.launch { app.preferences.setUseExternalScrcpy(enabled) }
            },
            onToggleAutoStopHotspot = { enabled ->
                scope.launch { app.preferences.setAutoStopHotspotOnMirrorExit(enabled) }
            },
            onOpenCallBridgeSettings = {
                showSettingsDialog = false
                showBridgeSettings = true
            },
            onRequestPermissions = {
                permLauncher.launch(PermissionHelper.requiredRuntimePermissions())
            },
            onSwitchRole = {
                showSettingsDialog = false
                controller.disconnect()
                onSwitchRole()
            }
        )
    }

    if (showBridgeSettings) {
        val hasAns = remember(roleRefreshTick) { PermissionHelper.hasAnswerCallsPermission(context) }
        val hasLog = remember(roleRefreshTick) { PermissionHelper.hasCallLogPermission(context) }
        val hasPhone = remember(roleRefreshTick) { PermissionHelper.hasPhoneStatePermission(context) }
        val hasRole = remember(roleRefreshTick) { PermissionHelper.isCallScreeningRoleHeld(context) }
        CallBridgeSettingsDialog(
            initialEnabled = settings.callBridgeEnabled,
            initialHostNumber = settings.hostPhoneNumber,
            initialControllerNumber = settings.controllerPhoneNumber,
            initialCarrier = settings.bridgeCarrier,
            isConnected = connState.status == ConnectionStatus.CONNECTED,
            hasAnswerCalls = hasAns,
            hasCallLog = hasLog,
            hasPhoneState = hasPhone,
            hasCallScreeningRole = hasRole,
            onRequestPermissions = {
                permLauncher.launch(PermissionHelper.requiredBridgePermissions())
            },
            onRequestCallScreeningRole = {
                PermissionHelper.requestCallScreeningRoleIntent(context)?.let { intent ->
                    runCatching { roleLauncher.launch(intent) }
                }
            },
            onSave = { en, hostN, ctrlN, carr ->
                scope.launch { app.preferences.setCallBridgeSettings(en, hostN, ctrlN, carr) }
            },
            onSetupForwarding = { ussd -> controller.setupHostForwarding(ussd) },
            onDismiss = { showBridgeSettings = false }
        )
    }
}

@Composable
private fun DevicePickerDialog(
    devices: List<BluetoothDeviceInfo>,
    selectedMac: String?,
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (BluetoothDeviceInfo) -> Unit,
    onDisconnect: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = { Text("Select Paired Host Phone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Choose your Redmi Host device running GhostBridge Host Mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary
                )
                if (devices.isEmpty()) {
                    Text(
                        "No paired Bluetooth devices found. Pair both phones in Android Settings first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GhostColors.Warning,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devices, key = { it.address }) { device ->
                            val isSelected = device.address == selectedMac
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(device) },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) {
                                        GhostColors.Primary.copy(alpha = 0.14f)
                                    } else {
                                        GhostColors.SurfaceVariant
                                    }
                                ),
                                border = if (isSelected) {
                                    BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.5f))
                                } else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Bluetooth,
                                        contentDescription = null,
                                        tint = if (isSelected) GhostColors.Primary else GhostColors.TextSecondary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            device.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = GhostColors.TextPrimary
                                        )
                                        Text(
                                            device.address,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GhostColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (isConnected) {
                    TextButton(onClick = onDisconnect) {
                        Text("Disconnect", color = GhostColors.Danger)
                    }
                }
                TextButton(onClick = onRefresh) {
                    Text("Refresh")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ControllerSettingsDialog(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onSaveThresholds: (Int, Int) -> Unit,
    onSaveMirrorQuality: (Int, Int, Int, Boolean) -> Unit,
    onToggleAutoConnect: (Boolean) -> Unit,
    onToggleExternalScrcpy: (Boolean) -> Unit,
    onToggleAutoStopHotspot: (Boolean) -> Unit,
    onOpenCallBridgeSettings: () -> Unit,
    onRequestPermissions: () -> Unit,
    onSwitchRole: () -> Unit
) {
    var low by remember(settings.lowBatteryThreshold) { mutableIntStateOf(settings.lowBatteryThreshold) }
    var high by remember(settings.highBatteryThreshold) { mutableIntStateOf(settings.highBatteryThreshold) }
    var showQuality by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = { Text("Controller Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Reconnect", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Keep retrying Host over Bluetooth",
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.autoConnectEnabled,
                        onCheckedChange = onToggleAutoConnect
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Off Hotspot on Exit", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Off = keep Redmi Hotspot ON after exiting Full Mirror",
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.autoStopHotspotOnMirrorExit,
                        onCheckedChange = onToggleAutoStopHotspot
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("External Scrcpy Client", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Switch to external scrcpy app instead of built-in viewer",
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.useExternalScrcpy,
                        onCheckedChange = onToggleExternalScrcpy
                    )
                }

                HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.6f))

                Column {
                    Text(
                        "Low Battery Alert: $low%",
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextPrimary
                    )
                    GhostSlider(
                        value = low.toFloat(),
                        onValueChange = { low = it.roundToInt() },
                        onValueChangeFinished = { onSaveThresholds(low, high) },
                        valueRange = 5f..40f
                    )
                }

                Column {
                    Text(
                        "High Charge Alert: $high%",
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextPrimary
                    )
                    GhostSlider(
                        value = high.toFloat(),
                        onValueChange = { high = it.roundToInt() },
                        onValueChangeFinished = { onSaveThresholds(low, high) },
                        valueRange = 70f..100f
                    )
                }

                OutlinedButton(
                    onClick = { showQuality = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val res = if (settings.mirrorMaxSize <= 0) "Native" else "${settings.mirrorMaxSize}p"
                    val mb = settings.mirrorBitRate / 1_000_000
                    Text("Mirror Quality ($res • ${settings.mirrorMaxFps}fps • ${mb}M)")
                }

                OutlinedButton(
                    onClick = onOpenCallBridgeSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (settings.callBridgeEnabled) "Call Audio Bridge (ON)" else "Call Audio Bridge Setup"
                    )
                }

                OutlinedButton(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Check Runtime Permissions")
                }

                Button(
                    onClick = onSwitchRole,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Switch Device Role")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )

    if (showQuality) {
        MirrorQualityDialog(
            initialMaxSize = settings.mirrorMaxSize,
            initialMaxFps = settings.mirrorMaxFps,
            initialBitRate = settings.mirrorBitRate,
            initialFillScreen = settings.mirrorFillScreen,
            onDismiss = { showQuality = false },
            onApply = { size, fps, bit, fill ->
                showQuality = false
                onSaveMirrorQuality(size, fps, bit, fill)
            }
        )
    }
}
