package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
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
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.HostTelemetry
import com.ghostbridge.app.data.model.MirrorPhase
import com.ghostbridge.app.data.model.MirrorStatusPayload
import com.ghostbridge.app.data.model.RecentAppEntry
import com.ghostbridge.app.data.model.RingerMode
import com.ghostbridge.app.ui.theme.GhostColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeTab(
    connState: ConnectionState,
    telemetry: HostTelemetry,
    mirrorStatus: MirrorStatusPayload,
    mirrorQualityLabel: String,
    savedHostName: String?,
    recentApps: List<RecentAppEntry>,
    onConnectClick: () -> Unit,
    onReconnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onStartMirrorClick: () -> Unit,
    onOpenPeekClick: () -> Unit,
    onForceScreenOff: () -> Unit,
    onWakeDisplay: () -> Unit,
    onLockPhone: () -> Unit,
    onWakeOs: () -> Unit,
    onTestScreenOff3s: () -> Unit,
    onToggleGhostGuard: (Boolean) -> Unit,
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
    var showRecentsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live Telemetry Pills
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusPill(
                icon = if (isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                label = when (connState.status) {
                    ConnectionStatus.CONNECTED -> "BT Linked"
                    ConnectionStatus.CONNECTING -> "Connecting"
                    ConnectionStatus.RECONNECTING -> "Retrying"
                    else -> "Offline"
                },
                accent = if (isConnected) GhostColors.Secondary else GhostColors.Danger
            )
            StatusPill(
                icon = when {
                    telemetry.isCharging -> Icons.Rounded.BatteryChargingFull
                    telemetry.batteryPercent in 0..15 -> Icons.Rounded.BatteryAlert
                    else -> Icons.Rounded.BatteryFull
                },
                label = if (telemetry.batteryPercent >= 0) {
                    "${telemetry.batteryPercent}%${if (telemetry.isCharging) " ⚡" else ""}"
                } else {
                    "Battery --"
                },
                accent = when {
                    telemetry.batteryPercent in 0..15 && !telemetry.isCharging -> GhostColors.Danger
                    telemetry.isCharging -> GhostColors.Secondary
                    else -> GhostColors.Primary
                }
            )
            StatusPill(
                icon = Icons.Rounded.SignalCellular4Bar,
                label = if (isConnected) {
                    "${telemetry.networkType} (${telemetry.signalLevel}/4)"
                } else {
                    "Signal --"
                },
                accent = GhostColors.Primary
            )
            StatusPill(
                icon = Icons.Rounded.Shield,
                label = if (telemetry.shizukuBound) "Shizuku Active" else "Shizuku Off",
                accent = if (telemetry.shizukuBound) GhostColors.Secondary else GhostColors.Warning
            )
            if (isConnected) {
                val (screenLabel, screenIcon, screenAccent) = when {
                    !telemetry.screenInteractive && telemetry.keyguardLocked -> Triple("Asleep • Locked", Icons.Rounded.Lock, GhostColors.Primary)
                    !telemetry.screenInteractive -> Triple("Asleep", Icons.Rounded.ScreenLockPortrait, GhostColors.Primary)
                    telemetry.keyguardLocked -> Triple("Awake • Locked", Icons.Rounded.Lock, GhostColors.Warning)
                    telemetry.displayBlanked -> Triple("Blanked • Unlocked", Icons.Rounded.ScreenLockPortrait, GhostColors.Secondary)
                    else -> Triple("Awake • Unlocked", Icons.Rounded.LockOpen, GhostColors.Warning)
                }
                StatusPill(
                    icon = screenIcon,
                    label = screenLabel,
                    accent = screenAccent
                )
            }
        }

        // Connection Prompt when Offline
        if (!isConnected) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                border = BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (savedHostName.isNullOrBlank()) {
                            "Connect to Redmi Host"
                        } else {
                            "Saved Host: $savedHostName"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = connState.detail.ifBlank {
                            "Keep Bluetooth on and GhostBridge Host running on your Redmi."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!savedHostName.isNullOrBlank()) {
                            Button(
                                onClick = onReconnectClick,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reconnect")
                            }
                        }
                        OutlinedButton(
                            onClick = onConnectClick,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (savedHostName.isNullOrBlank()) "Choose Host" else "Change Host")
                        }
                    }
                }
            }
        }

        // Primary Mirroring CTA Card (Layer 2 + Bluetooth Peek Mode)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E293B)),
            border = BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GhostColors.Primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cast,
                            contentDescription = null,
                            tint = GhostColors.Primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Screen Control",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary
                        )
                        Text(
                            text = when (mirrorStatus.phase) {
                                MirrorPhase.ENABLING_HOTSPOT -> "Enabling Hotspot..."
                                MirrorPhase.STARTING_SCRCPY -> mirrorStatus.message.ifBlank { "Starting scrcpy-server v3.1..." }
                                MirrorPhase.READY -> "Ready at ${mirrorStatus.hostIp}:${mirrorStatus.port}"
                                MirrorPhase.ERROR -> "Last error: ${mirrorStatus.message}"
                                else -> if (telemetry.hotspotEnabled) {
                                    "Hotspot ON • Instant Full Mirror ($mirrorQualityLabel)"
                                } else {
                                    "BT Peek (no Hotspot) or Full Mirror ($mirrorQualityLabel)"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (telemetry.hotspotEnabled && mirrorStatus.phase == MirrorPhase.IDLE) {
                                GhostColors.Secondary
                            } else {
                                GhostColors.TextSecondary
                            }
                        )
                    }
                    if (isConnected) {
                        IconButton(onClick = onRefreshClick) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Refresh Telemetry",
                                tint = GhostColors.Primary
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onStartMirrorClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Cast, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Full Mirror")
                    }
                    OutlinedButton(
                        onClick = onOpenPeekClick,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("BT Peek")
                    }
                }
            }
        }

        // Screen-Off & Ghost-Touch Guard Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = GhostColors.Secondary)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Ghost-Touch Auto-Guard",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary
                        )
                        Text(
                            "Auto-blanks Redmi screen on wake events",
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = telemetry.ghostGuardEnabled,
                        enabled = isConnected,
                        onCheckedChange = onToggleGhostGuard
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onForceScreenOff,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GhostColors.Secondary,
                            contentColor = GhostColors.OnSecondary
                        )
                    ) {
                        Icon(Icons.Rounded.ScreenLockPortrait, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Screen Off")
                    }
                    OutlinedButton(
                        onClick = onWakeDisplay,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wake")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onTestScreenOff3s,
                    enabled = isConnected,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Screen Off (3s)")
                }
                if (isConnected && !telemetry.shizukuBound) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRestartShizuku,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GhostColors.Warning,
                            contentColor = GhostColors.Background
                        )
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start Shizuku (via Local ADB)")
                    }
                }
            }
        }

        // Quick Control Center
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Quick Controls",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickToggleTile(
                        title = "Mobile Data",
                        value = if (telemetry.mobileDataEnabled) "ON" else "OFF",
                        active = telemetry.mobileDataEnabled,
                        icon = Icons.Rounded.DataUsage,
                        enabled = isConnected,
                        onClick = { onToggleMobileData(!telemetry.mobileDataEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        title = "Wi-Fi",
                        value = if (telemetry.wifiEnabled) "ON" else "OFF",
                        active = telemetry.wifiEnabled,
                        icon = if (telemetry.wifiEnabled) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                        enabled = isConnected,
                        onClick = { onToggleWifi(!telemetry.wifiEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickToggleTile(
                        title = "Hotspot",
                        value = if (telemetry.hotspotEnabled) "ON" else "OFF",
                        active = telemetry.hotspotEnabled,
                        icon = Icons.Rounded.WifiTethering,
                        enabled = isConnected,
                        onClick = { onToggleHotspot(!telemetry.hotspotEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        title = "Torch",
                        value = if (telemetry.torchOn) "ON" else "OFF",
                        active = telemetry.torchOn,
                        icon = if (telemetry.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        enabled = isConnected,
                        onClick = { onToggleTorch(!telemetry.torchOn) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickToggleTile(
                        title = "USB Tether",
                        value = if (telemetry.usbTetherEnabled) "ON" else "OFF",
                        active = telemetry.usbTetherEnabled,
                        icon = Icons.Rounded.Usb,
                        enabled = isConnected,
                        onClick = { onToggleUsbTether(!telemetry.usbTetherEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        title = "Recent Apps",
                        value = if (recentApps.isNotEmpty()) "${recentApps.size} open" else "Manage",
                        active = false,
                        icon = Icons.Rounded.Apps,
                        enabled = isConnected,
                        onClick = {
                            onLoadRecentApps()
                            showRecentsDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Lock + Wake OS split row (KEYCODE_SLEEP / KEYCODE_WAKEUP — Ghost-Touch Guard keeps broken panel blank!)
                val isFullyLocked = telemetry.keyguardLocked && !telemetry.screenInteractive
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onLockPhone,
                        enabled = isConnected,
                        modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFullyLocked) GhostColors.Secondary.copy(alpha = 0.22f) else GhostColors.SurfaceElevated,
                            contentColor = if (isFullyLocked) GhostColors.Secondary else GhostColors.Warning
                        )
                    ) {
                        Icon(
                            imageVector = if (isFullyLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isFullyLocked -> "Locked ✓"
                                telemetry.keyguardLocked -> "Sleep"
                                else -> "Lock Redmi"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = onWakeOs,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WbSunny,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Wake OS")
                    }
                }

                // Ringer Mode Segmented Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Ringer Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = GhostColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RingerChip(
                            label = "Ring",
                            icon = Icons.Rounded.RingVolume,
                            selected = telemetry.ringerMode == RingerMode.NORMAL,
                            enabled = isConnected,
                            onClick = { onSetRingerMode(RingerMode.NORMAL) },
                            modifier = Modifier.weight(1f)
                        )
                        RingerChip(
                            label = "Vibrate",
                            icon = Icons.Rounded.Vibration,
                            selected = telemetry.ringerMode == RingerMode.VIBRATE,
                            enabled = isConnected,
                            onClick = { onSetRingerMode(RingerMode.VIBRATE) },
                            modifier = Modifier.weight(1f)
                        )
                        RingerChip(
                            label = "Silent",
                            icon = Icons.Rounded.VolumeOff,
                            selected = telemetry.ringerMode == RingerMode.SILENT,
                            enabled = isConnected,
                            onClick = { onSetRingerMode(RingerMode.SILENT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 2-Way Clipboard Sync
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPushClipboard,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Push Clip")
                    }
                    OutlinedButton(
                        onClick = onPullClipboard,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pull Clip")
                    }
                }

                // Find My Redmi + Start Shizuku
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (telemetry.findAlarmActive) onStopFindRedmi() else onStartFindRedmi()
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (telemetry.findAlarmActive) GhostColors.Danger else GhostColors.SurfaceElevated,
                            contentColor = GhostColors.TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (telemetry.findAlarmActive) {
                                Icons.Rounded.NotificationsOff
                            } else {
                                Icons.Rounded.NotificationsActive
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (telemetry.findAlarmActive) "Stop Alarm" else "Find Redmi")
                    }
                    OutlinedButton(
                        onClick = onRestartShizuku,
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (telemetry.shizukuBound) "Shizuku OK" else "Start Shizuku")
                    }
                }
            }
        }

        if (isConnected) {
            OutlinedButton(
                onClick = onDisconnectClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.45f))
            ) {
                Text(
                    "Disconnect Bluetooth",
                    style = MaterialTheme.typography.labelMedium,
                    color = GhostColors.TextSecondary.copy(alpha = 0.8f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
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
                            shape = RoundedCornerShape(12.dp),
                            color = GhostColors.SurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
                    colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Danger, contentColor = GhostColors.TextPrimary)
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

@Composable
private fun StatusPill(
    icon: ImageVector,
    label: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
private fun QuickToggleTile(
    title: String,
    value: String,
    active: Boolean,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = GhostColors.Secondary
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) activeColor.copy(alpha = 0.20f) else GhostColors.SurfaceVariant
        ),
        border = BorderStroke(
            1.dp,
            if (active) activeColor.copy(alpha = 0.65f) else GhostColors.Border.copy(alpha = 0.6f)
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeColor else GhostColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = GhostColors.TextPrimary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                color = if (active) activeColor else GhostColors.TextSecondary
            )
        }
    }
}

@Composable
private fun RingerChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GhostColors.Primary.copy(alpha = 0.2f),
            selectedLabelColor = GhostColors.Primary
        ),
        modifier = modifier
    )
}
