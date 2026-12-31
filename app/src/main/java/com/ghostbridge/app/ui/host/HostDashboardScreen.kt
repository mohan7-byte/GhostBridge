package com.ghostbridge.app.ui.host

import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.host.service.HostForegroundService
import com.ghostbridge.app.host.shizuku.LocalAdbShizukuStarter
import com.ghostbridge.app.ui.components.GhostBrandLogo
import com.ghostbridge.app.ui.components.LivePulseDot
import com.ghostbridge.app.ui.permissions.PermissionHelper
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostDashboardScreen(
    onSwitchRole: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as GhostBridgeApp
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by app.preferences.settings.collectAsState(
        initial = com.ghostbridge.app.data.prefs.UserSettings()
    )
    val serviceRunning by HostForegroundService.isRunning.collectAsState()
    val connState by HostForegroundService.connectionState.collectAsState()
    val telemetry by HostForegroundService.latestTelemetry.collectAsState()
    val shizukuStatus by app.shizukuManager.status.collectAsState()
    val logs by DiagnosticLog.entries.collectAsState()

    var refreshTick by remember { mutableIntStateOf(0) }
    var testingScreenOff by remember { mutableStateOf(false) }
    var restartingShizuku by remember { mutableStateOf(false) }
    val localAdbStarter = remember { LocalAdbShizukuStarter(context.applicationContext) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
        HostForegroundService.start(context)
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        refreshTick++
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
                app.shizukuManager.refreshState()
                app.shizukuManager.bindServiceIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        app.shizukuManager.initialize()
        if (!serviceRunning) {
            HostForegroundService.start(context)
        }
    }

    val btEnabled = remember(refreshTick, connState) {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        mgr?.adapter?.isEnabled == true
    }
    val hasBtRuntimePerms = remember(refreshTick) {
        PermissionHelper.hasBluetoothConnectPermission(context) &&
            PermissionHelper.hasBluetoothScanPermission(context) &&
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || PermissionHelper.hasLocationPermission(context))
    }
    val notifListenerOk = remember(refreshTick) { PermissionHelper.isNotificationListenerEnabled(context) }
    val dndAccessOk = remember(refreshTick) { PermissionHelper.isDndAccessGranted(context) }
    val batteryOptIgnored = remember(refreshTick) { PermissionHelper.isIgnoringBatteryOptimizations(context) }
    val phonePermsOk = remember(refreshTick) { PermissionHelper.hasPhonePermissions(context) }
    val smsPermsOk = remember(refreshTick) { PermissionHelper.hasSmsPermissions(context) }
    val defaultDialerOk = remember(refreshTick) { PermissionHelper.isDefaultDialer(context) }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Scaffold(
        containerColor = GhostColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GhostBrandLogo(color = GhostColors.Primary, size = 24.dp)
                        Text(
                            "Host Control",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = GhostColors.Background,
                    titleContentColor = GhostColors.TextPrimary
                ),
                actions = {
                    IconButton(onClick = {
                        refreshTick++
                        app.shizukuManager.refreshState()
                        app.shizukuManager.bindServiceIfNeeded()
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.TextPrimary)
                    }
                    IconButton(onClick = onSwitchRole) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch Role", tint = GhostColors.TextSecondary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Host Card (matches Image 7!)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = GhostColors.PrimaryContainer,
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
                                text = "GhostBridge Host",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = GhostColors.OnPrimaryContainer
                            )
                            Text(
                                text = "${if (serviceRunning) "Active" else "Stopped"} • ${Build.MODEL} (API ${Build.VERSION.SDK_INT})",
                                style = MaterialTheme.typography.labelMedium,
                                color = GhostColors.OnPrimaryContainer.copy(alpha = 0.78f)
                            )
                        }
                        Switch(
                            checked = serviceRunning,
                            onCheckedChange = { wantRun ->
                                if (wantRun) HostForegroundService.start(context) else HostForegroundService.stop(context)
                            }
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = GhostColors.Surface.copy(alpha = if (GhostColors.IsDark) 0.35f else 0.75f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LivePulseDot(
                                color = when (connState.status) {
                                    ConnectionStatus.CONNECTED -> GhostColors.Secondary
                                    ConnectionStatus.LISTENING -> GhostColors.Primary
                                    else -> GhostColors.Danger
                                },
                                size = 8.dp,
                                pulsing = connState.status == ConnectionStatus.CONNECTED
                            )
                            Text(
                                text = when (connState.status) {
                                    ConnectionStatus.CONNECTED -> "Connected: ${connState.remoteName ?: "Controller"} • RFCOMM"
                                    ConnectionStatus.LISTENING -> "Waiting for Controller • RFCOMM"
                                    ConnectionStatus.BLUETOOTH_DISABLED -> "Bluetooth is Off"
                                    ConnectionStatus.PERMISSION_MISSING -> "Permissions Needed"
                                    else -> if (serviceRunning) "Service Starting..." else "Service Stopped"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = GhostColors.OnPrimaryContainer
                            )
                        }
                    }
                }
            }

            // Core Engines (2-column tonal cards)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Core Engines",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (shizukuStatus.serviceBound) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = GhostColors.Primary)
                            Spacer(Modifier.height(8.dp))
                            Text("Shizuku Engine", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = GhostColors.TextPrimary)
                            Text(
                                if (shizukuStatus.serviceBound) "Active • UID ${shizukuStatus.uid}" else "Inactive",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (shizukuStatus.serviceBound) GhostColors.Primary else GhostColors.TextSecondary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (telemetry.hotspotEnabled) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.WifiTethering, contentDescription = null, tint = if (telemetry.hotspotEnabled) GhostColors.Primary else GhostColors.TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            Text("Mirror Hotspot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = GhostColors.TextPrimary)
                            Text(
                                if (telemetry.hotspotEnabled) "Active" else "Ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (telemetry.hotspotEnabled) GhostColors.Primary else GhostColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Ghost-Touch Guard & 3s Safety Test
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = GhostColors.SurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = GhostColors.Primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ghost-Touch Auto-Guard", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                            Text("Immediately blanks panel on wake", style = MaterialTheme.typography.bodySmall, color = GhostColors.TextSecondary)
                        }
                        Switch(
                            checked = settings.ghostTouchGuardEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { app.preferences.setGhostTouchGuard(enabled) }
                            }
                        )
                    }
                    Button(
                        onClick = {
                            if (testingScreenOff) return@Button
                            testingScreenOff = true
                            scope.launch {
                                val (ok, msg) = app.shizukuManager.testScreenOff3s()
                                testingScreenOff = false
                                Toast.makeText(context, if (ok) msg else "Failed: $msg", Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = shizukuStatus.serviceBound && !testingScreenOff,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (testingScreenOff) "Screen Off (Restoring in 3s)..." else "Test Screen Off (3s)")
                    }
                }
            }

            // Permissions & System Health Card (matches Image 7!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Permissions & System Health",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = GhostColors.SurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        ChecklistRow("Bluetooth & Location", hasBtRuntimePerms, "Grant") {
                            permLauncher.launch(PermissionHelper.requiredRuntimePermissions())
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Bluetooth Radio", btEnabled, "Enable") {
                            runCatching { context.startActivity(PermissionHelper.bluetoothEnableIntent()) }
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow(
                            "Shizuku Bound (UID 2000)",
                            shizukuStatus.serviceBound,
                            if (!shizukuStatus.binderAlive) "Start" else if (!shizukuStatus.permissionGranted) "Allow" else "Bind"
                        ) {
                            if (!shizukuStatus.binderAlive && !restartingShizuku) {
                                restartingShizuku = true
                                scope.launch {
                                    val (ok, msg) = localAdbStarter.startShizuku(settings.localAdbPort)
                                    restartingShizuku = false
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (ok) {
                                        app.shizukuManager.refreshState()
                                        app.shizukuManager.bindServiceIfNeeded()
                                    }
                                    refreshTick++
                                }
                            } else if (!shizukuStatus.permissionGranted) {
                                app.shizukuManager.requestPermission()
                            } else {
                                app.shizukuManager.bindServiceIfNeeded()
                            }
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Notification Listener", notifListenerOk, "Grant") {
                            runCatching { context.startActivity(PermissionHelper.notificationListenerSettingsIntent()) }
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Telecom InCall Service (Default Phone)", defaultDialerOk, "Set") {
                            runCatching { roleLauncher.launch(PermissionHelper.requestDefaultDialerIntent(context)) }
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Phone, Contacts & Call Log", phonePermsOk, "Grant") {
                            permLauncher.launch(PermissionHelper.requiredPhonePermissions())
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("SMS & OTP Reader", smsPermsOk, "Grant") {
                            permLauncher.launch(PermissionHelper.requiredSmsPermissions())
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Do Not Disturb Access", dndAccessOk, "Open") {
                            runCatching { context.startActivity(PermissionHelper.dndAccessSettingsIntent()) }
                        }
                        HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.45f))
                        ChecklistRow("Battery Unrestricted", batteryOptIgnored, "Grant") {
                            runCatching { context.startActivity(PermissionHelper.ignoreBatteryOptimizationIntent(context)) }
                        }
                    }
                }
            }

            // MIUI Reminders Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = GhostColors.SurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DeveloperMode, contentDescription = null, tint = GhostColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Text("MIUI Reliability", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "• Enable Autostart • Battery Saver: No restrictions • USB Debugging (Security settings) ON • Lock app in Recents",
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { runCatching { context.startActivity(PermissionHelper.miuiAutostartIntent(context)) } },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Autostart")
                        }
                        FilledTonalButton(
                            onClick = { runCatching { context.startActivity(PermissionHelper.appDetailsIntent(context)) } },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("App Info")
                        }
                    }
                }
            }

            // Live Diagnostic Log (matches Image 7!)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Live Diagnostic Log",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("GhostBridge Log", DiagnosticLog.formatAll()))
                        Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                    TextButton(onClick = { DiagnosticLog.clear() }) { Text("Clear") }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(GhostColors.SurfaceVariant)
                        .padding(14.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text("No log entries yet.", style = MaterialTheme.typography.bodySmall, color = GhostColors.TextSecondary)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            logs.take(60).forEach { entry ->
                                Text(
                                    text = "[${timeFmt.format(Date(entry.timestampMs))}] ${entry.tag}: ${entry.message}",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry.isError) GhostColors.Danger else GhostColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = GhostColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (ok) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "OK",
                tint = GhostColors.Secondary,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GhostColors.Primary,
                    contentColor = GhostColors.OnPrimary
                )
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
