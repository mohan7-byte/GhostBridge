package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.MirrorPhase
import com.ghostbridge.app.data.model.MirrorStatusPayload
import com.ghostbridge.app.data.model.RecentAppEntry
import com.ghostbridge.app.data.model.RingerMode
import com.ghostbridge.app.ui.components.ExpressivePillSlider
import com.ghostbridge.app.ui.theme.GhostColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeTab(
    connState: ConnectionState,
    telemetry: HostTelemetry,
    mirrorStatus: MirrorStatusPayload,
    mirrorQualityLabel: String,
    savedHostName: String?,
    bridgeModeEnabled: Boolean,
    recentApps: List<RecentAppEntry>,
    onConnectClick: () -> Unit,
    onReconnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onStartMirrorClick: () -> Unit,
    onOpenPeekClick: () -> Unit,
    onOpenBridgeSettings: () -> Unit,
    onForceScreenOff: () -> Unit,
    onWakeDisplay: () -> Unit,
    onLockPhone: () -> Unit,
    onWakeOs: () -> Unit,
    onTestScreenOff3s: () -> Unit,
    onToggleGhostGuard: (Boolean) -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onToggleMobileData: (Boolean) -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onToggleHotspot: (Boolean) -> Unit,
    onToggleUsbTether: (Boolean) -> Unit,
    onToggleTorch: (Boolean) -> Unit,
    onLoadRecentApps: () -> Unit,
    onCloseRecentApp: (RecentAppEntry) -> Unit,
    onClearRecentApps: () -> Unit,
    onRestartShizuku: () -> Unit,
    onSetRingerMode: (RingerMode) -> Unit,
    onPushClipboard: () -> Unit,
    onPullClipboard: () -> Unit,
    onStartFindRedmi: () -> Unit,
    onStopFindRedmi: () -> Unit
) {
    val isConnected = connState.status == ConnectionStatus.CONNECTED
    val haptics = LocalHapticFeedback.current
    var showRecentsDialog by remember { mutableStateOf(false) }

    val maxVol = telemetry.mediaMaxVolume.coerceAtLeast(1)
    var volDraft by remember(telemetry.mediaVolume) { mutableFloatStateOf(telemetry.mediaVolume.toFloat()) }
    var isDraggingVol by remember { mutableStateOf(false) }
    val shownVol = if (isDraggingVol) volDraft else telemetry.mediaVolume.toFloat()
    val volPct = ((shownVol / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Host Companion Card (matches Pixel Companion / M3 Expressive mockup!)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = if (isConnected) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConnected) {
                                connState.remoteName ?: savedHostName ?: "Host Phone"
                            } else {
                                savedHostName ?: "Pair Redmi Host"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isConnected) GhostColors.OnPrimaryContainer else GhostColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Bluetooth,
                                contentDescription = null,
                                tint = if (isConnected) GhostColors.Primary else GhostColors.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = when (connState.status) {
                                    ConnectionStatus.CONNECTED -> {
                                        val ping = connState.lastPingMs?.let { " • ${it}ms" } ?: ""
                                        "RFCOMM$ping"
                                    }
                                    ConnectionStatus.CONNECTING -> "Connecting..."
                                    ConnectionStatus.RECONNECTING -> connState.detail.ifBlank { "Reconnecting..." }
                                    else -> connState.detail.ifBlank { "Disconnected" }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isConnected) GhostColors.OnPrimaryContainer.copy(alpha = 0.78f) else GhostColors.TextSecondary
                            )
                        }
                    }

                    // Battery Pill top-right
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = GhostColors.Surface.copy(alpha = if (GhostColors.IsDark) 0.35f else 0.72f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    telemetry.isCharging -> Icons.Rounded.BatteryChargingFull
                                    telemetry.batteryPercent in 0..15 -> Icons.Rounded.BatteryAlert
                                    else -> Icons.Rounded.BatteryFull
                                },
                                contentDescription = null,
                                tint = when {
                                    telemetry.batteryPercent in 0..15 && !telemetry.isCharging -> GhostColors.Danger
                                    telemetry.isCharging -> GhostColors.Secondary
                                    else -> GhostColors.TextPrimary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "--",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = GhostColors.TextPrimary
                            )
                        }
                    }
                }

                if (isConnected) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HeroChip(
                            icon = Icons.Rounded.SignalCellular4Bar,
                            label = "${telemetry.networkType} (${telemetry.signalLevel}/4)"
                        )
                        HeroChip(
                            icon = Icons.Rounded.Shield,
                            label = if (telemetry.shizukuBound) "Shizuku Ready" else "Shizuku Off"
                        )
                        val lockChipLabel = when {
                            !telemetry.screenInteractive && telemetry.keyguardLocked -> "Asleep • Locked"
                            !telemetry.screenInteractive -> "Asleep"
                            telemetry.keyguardLocked -> "Awake • Locked"
                            telemetry.displayBlanked -> "Blanked • Open"
                            else -> "Awake • Open"
                        }
                        HeroChip(
                            icon = if (telemetry.keyguardLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            label = lockChipLabel
                        )
                    }

                    // Primary Mirror CTA + BT Peek + Refresh right beside it!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStartMirrorClick()
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Primary,
                                contentColor = GhostColors.OnPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Cast, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when (mirrorStatus.phase) {
                                    MirrorPhase.ENABLING_HOTSPOT -> "Hotspot..."
                                    MirrorPhase.STARTING_SCRCPY -> "Starting..."
                                    MirrorPhase.READY -> "Connecting..."
                                    else -> if (telemetry.hotspotEnabled) "Mirror (Instant)" else "Screen Mirror"
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenPeekClick()
                            },
                            shape = RoundedCornerShape(50),
                            color = GhostColors.Surface.copy(alpha = if (GhostColors.IsDark) 0.4f else 0.85f),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.TouchApp,
                                    contentDescription = "BT Peek",
                                    tint = GhostColors.Primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Peek",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GhostColors.TextPrimary
                                )
                            }
                        }

                        Surface(
                            onClick = onRefreshClick,
                            shape = CircleShape,
                            color = GhostColors.Surface.copy(alpha = if (GhostColors.IsDark) 0.3f else 0.72f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Refresh status",
                                    tint = GhostColors.Primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (!telemetry.shizukuBound) {
                        FilledTonalButton(
                            onClick = onRestartShizuku,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start Shizuku (Local ADB)")
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!savedHostName.isNullOrBlank()) {
                            Button(
                                onClick = onReconnectClick,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Text("Reconnect")
                            }
                        }
                        FilledTonalButton(
                            onClick = onConnectClick,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text(if (savedHostName.isNullOrBlank()) "Choose Host" else "Change Host")
                        }
                    }
                }
            }
        }

        // Host Levels — ONLY real Media Volume (zero fake sliders!)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Host Levels",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )
                Text(
                    "Drag to adjust",
                    style = MaterialTheme.typography.labelSmall,
                    color = GhostColors.TextSecondary
                )
            }
            ExpressivePillSlider(
                label = "Media Volume",
                icon = Icons.Rounded.VolumeUp,
                value = shownVol.coerceIn(0f, maxVol.toFloat()),
                valueRange = 0f..maxVol.toFloat(),
                valueLabel = "$volPct%",
                enabled = isConnected,
                onValueChange = {
                    isDraggingVol = true
                    volDraft = it
                },
                onValueChangeFinished = {
                    isDraggingVol = false
                    onSetMediaVolume(volDraft.roundToInt())
                }
            )
        }

        // Host Device Controls (Expressive 2-column tonal grid — ALL real controls!)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Host Device Controls",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = GhostColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = "Mobile Data",
                    status = if (telemetry.mobileDataEnabled) "On" else "Off",
                    icon = Icons.Rounded.DataUsage,
                    active = telemetry.mobileDataEnabled,
                    enabled = isConnected,
                    onClick = { onToggleMobileData(!telemetry.mobileDataEnabled) },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "Wi-Fi",
                    status = if (telemetry.wifiEnabled) "On" else "Off",
                    icon = if (telemetry.wifiEnabled) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    active = telemetry.wifiEnabled,
                    enabled = isConnected,
                    onClick = { onToggleWifi(!telemetry.wifiEnabled) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = "Hotspot",
                    status = if (telemetry.hotspotEnabled) "Active" else "Ready",
                    icon = Icons.Rounded.WifiTethering,
                    active = telemetry.hotspotEnabled,
                    enabled = isConnected,
                    onClick = { onToggleHotspot(!telemetry.hotspotEnabled) },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "USB Tether",
                    status = if (telemetry.usbTetherEnabled) "Active" else "Off",
                    icon = Icons.Rounded.Usb,
                    active = telemetry.usbTetherEnabled,
                    enabled = isConnected,
                    onClick = { onToggleUsbTether(!telemetry.usbTetherEnabled) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = "Flashlight",
                    status = if (telemetry.torchOn) "On" else "Off",
                    icon = if (telemetry.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                    active = telemetry.torchOn,
                    enabled = isConnected,
                    onClick = { onToggleTorch(!telemetry.torchOn) },
                    modifier = Modifier.weight(1f)
                )
                val (ringerLabel, ringerIcon) = when (telemetry.ringerMode) {
                    RingerMode.NORMAL -> "Ring" to Icons.Rounded.RingVolume
                    RingerMode.VIBRATE -> "Vibrate" to Icons.Rounded.Vibration
                    RingerMode.SILENT -> "Silent" to Icons.Rounded.VolumeOff
                }
                ExpressiveTile(
                    title = "Ringer Mode",
                    status = ringerLabel,
                    icon = ringerIcon,
                    active = telemetry.ringerMode != RingerMode.NORMAL,
                    enabled = isConnected,
                    onClick = {
                        val next = when (telemetry.ringerMode) {
                            RingerMode.NORMAL -> RingerMode.VIBRATE
                            RingerMode.VIBRATE -> RingerMode.SILENT
                            RingerMode.SILENT -> RingerMode.NORMAL
                        }
                        onSetRingerMode(next)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = if (telemetry.findAlarmActive) "Stop Alarm" else "Ring Host",
                    status = if (telemetry.findAlarmActive) "Ringing..." else "Tap to locate",
                    icon = if (telemetry.findAlarmActive) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
                    active = telemetry.findAlarmActive,
                    dangerActive = telemetry.findAlarmActive,
                    enabled = isConnected,
                    onClick = { if (telemetry.findAlarmActive) onStopFindRedmi() else onStartFindRedmi() },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "Audio Bridge",
                    status = if (bridgeModeEnabled) "Routing active" else "Tap to configure",
                    icon = Icons.Rounded.Headphones,
                    active = bridgeModeEnabled,
                    enabled = true,
                    onClick = onOpenBridgeSettings,
                    modifier = Modifier.weight(1f)
                )
            }

            val isFullyLocked = telemetry.keyguardLocked && !telemetry.screenInteractive
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = if (isFullyLocked) "Locked ✓" else "Lock Screen",
                    status = if (isFullyLocked) "Asleep & locked" else "Tap to lock",
                    icon = if (isFullyLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    active = isFullyLocked,
                    enabled = isConnected,
                    onClick = onLockPhone,
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "Wake OS",
                    status = if (telemetry.screenInteractive) "Awake" else "Tap to wake",
                    icon = Icons.Rounded.WbSunny,
                    active = telemetry.screenInteractive,
                    enabled = isConnected,
                    onClick = onWakeOs,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = "Screen Off",
                    status = if (telemetry.displayBlanked) "Panel blanked" else "Blank panel",
                    icon = Icons.Rounded.ScreenLockPortrait,
                    active = telemetry.displayBlanked,
                    enabled = isConnected,
                    onClick = {
                        if (telemetry.displayBlanked) onWakeDisplay() else onForceScreenOff()
                    },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "Ghost Guard",
                    status = if (telemetry.ghostGuardEnabled) "Auto-blank ON" else "Off",
                    icon = Icons.Rounded.Security,
                    active = telemetry.ghostGuardEnabled,
                    enabled = isConnected,
                    onClick = { onToggleGhostGuard(!telemetry.ghostGuardEnabled) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveTile(
                    title = "Recent Apps",
                    status = if (recentApps.isNotEmpty()) "${recentApps.size} open" else "Manage & clear",
                    icon = Icons.Rounded.Apps,
                    active = false,
                    enabled = isConnected,
                    onClick = {
                        onLoadRecentApps()
                        showRecentsDialog = true
                    },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveTile(
                    title = "Test Guard",
                    status = "3s blank test",
                    icon = Icons.Rounded.Timer,
                    active = false,
                    enabled = isConnected,
                    onClick = onTestScreenOff3s,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Clipboard Utilities Row
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = onPushClipboard,
                enabled = isConnected,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Push Clip", style = MaterialTheme.typography.labelLarge)
            }
            FilledTonalButton(
                onClick = onPullClipboard,
                enabled = isConnected,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pull Clip", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (isConnected) {
            TextButton(
                onClick = onDisconnectClick,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    "Disconnect Bluetooth",
                    style = MaterialTheme.typography.labelMedium,
                    color = GhostColors.TextSecondary
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showRecentsDialog) {
        RecentAppsDialog(
            apps = recentApps,
            onRefresh = onLoadRecentApps,
            onCloseApp = onCloseRecentApp,
            onClearAll = onClearRecentApps,
            onDismiss = { showRecentsDialog = false }
        )
    }
}

@Composable
private fun HeroChip(
    icon: ImageVector,
    label: String
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = GhostColors.Surface.copy(alpha = if (GhostColors.IsDark) 0.3f else 0.65f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = GhostColors.OnPrimaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = GhostColors.OnPrimaryContainer,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExpressiveTile(
    title: String,
    status: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dangerActive: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val bg = when {
        dangerActive -> GhostColors.Danger.copy(alpha = 0.18f)
        active -> GhostColors.PrimaryContainer
        else -> GhostColors.SurfaceVariant
    }
    val tint = when {
        dangerActive -> GhostColors.Danger
        active -> GhostColors.Primary
        else -> GhostColors.TextPrimary
    }

    Card(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = bg,
            disabledContainerColor = GhostColors.SurfaceVariant.copy(alpha = 0.5f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) tint else GhostColors.TextSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) GhostColors.TextPrimary else GhostColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = if (active && !dangerActive) GhostColors.Primary else GhostColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RecentAppsDialog(
    apps: List<RecentAppEntry>,
    onRefresh: () -> Unit,
    onCloseApp: (RecentAppEntry) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent Apps on Redmi", modifier = Modifier.weight(1f))
                IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.Primary, modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            if (apps.isEmpty()) {
                Text(
                    "No background user apps found (GhostBridge, Shizuku, Launcher & Keyboard are always kept safe).",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = GhostColors.SurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = GhostColors.TextPrimary)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                                }
                                IconButton(onClick = { onCloseApp(app) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Force stop", tint = GhostColors.Danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (apps.isNotEmpty()) {
                Button(
                    onClick = onClearAll,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Danger, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Clear All")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
