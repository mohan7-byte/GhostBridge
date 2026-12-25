package com.ghostbridge.app.ui.host

import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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

    // Re-evaluate checklist whenever user returns from Settings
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
    val notifListenerOk = remember(refreshTick) {
        PermissionHelper.isNotificationListenerEnabled(context)
    }
    val dndAccessOk = remember(refreshTick) {
        PermissionHelper.isDndAccessGranted(context)
    }
    val batteryOptIgnored = remember(refreshTick) {
        PermissionHelper.isIgnoringBatteryOptimizations(context)
    }
    val phonePermsOk = remember(refreshTick) {
        PermissionHelper.hasPhonePermissions(context)
    }
    val smsPermsOk = remember(refreshTick) {
        PermissionHelper.hasSmsPermissions(context)
    }
    val defaultDialerOk = remember(refreshTick) {
        PermissionHelper.isDefaultDialer(context)
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Scaffold(
        containerColor = GhostColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Host Mode",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${Build.MANUFACTURER} ${Build.MODEL} • API ${Build.VERSION.SDK_INT}",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Service Banner
            val bannerColor = when (connState.status) {
                ConnectionStatus.CONNECTED -> GhostColors.Secondary
                ConnectionStatus.LISTENING -> GhostColors.Primary
                ConnectionStatus.ERROR,
                ConnectionStatus.BLUETOOTH_DISABLED,
                ConnectionStatus.PERMISSION_MISSING -> GhostColors.Danger
                else -> GhostColors.Warning
            }
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(bannerColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (connState.status == ConnectionStatus.CONNECTED) {
                                Icons.Rounded.BluetoothConnected
                            } else {
                                Icons.Rounded.Bluetooth
                            },
                            contentDescription = null,
                            tint = bannerColor
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (connState.status) {
                                ConnectionStatus.CONNECTED -> "Connected: ${connState.remoteName ?: "Controller"}"
                                ConnectionStatus.LISTENING -> "Waiting for Controller..."
                                ConnectionStatus.BLUETOOTH_DISABLED -> "Bluetooth is Off"
                                ConnectionStatus.PERMISSION_MISSING -> "Permissions Needed"
                                else -> if (serviceRunning) "Service Starting..." else "Service Stopped"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = GhostColors.TextPrimary
                        )
                        Text(
                            text = if (shizukuStatus.serviceBound) {
                                "Shizuku Bound (UID ${shizukuStatus.uid}) • ${shizukuStatus.lastStatus}"
                            } else {
                                shizukuStatus.lastStatus
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    if (!serviceRunning) {
                        Button(
                            onClick = { HostForegroundService.start(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Primary)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Start")
                        }
                    }
                }
            }

            // Screen-Off Safety Controls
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
                                fontWeight = FontWeight.SemiBold,
                                color = GhostColors.TextPrimary
                            )
                            Text(
                                "Immediately blanks display on ACTION_SCREEN_ON",
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary
                            )
                        }
                        Switch(
                            checked = settings.ghostTouchGuardEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { app.preferences.setGhostTouchGuard(enabled) }
                            }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (testingScreenOff) return@Button
                            testingScreenOff = true
                            scope.launch {
                                val (ok, msg) = app.shizukuManager.testScreenOff3s()
                                testingScreenOff = false
                                Toast.makeText(
                                    context,
                                    if (ok) msg else "Failed: $msg",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        enabled = shizukuStatus.serviceBound && !testingScreenOff,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (testingScreenOff) "Screen Off (Restoring in 3s)..." else "Test Screen Off (3s)")
                    }
                }
            }

            // Setup Checklist
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Setup Checklist",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary
                    )
                    Spacer(Modifier.height(10.dp))

                    ChecklistRow(
                        title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            "Nearby Devices Permissions"
                        } else {
                            "Bluetooth & Location (API 29)"
                        },
                        subtitle = if (hasBtRuntimePerms) "Granted" else "Tap to grant runtime permissions",
                        ok = hasBtRuntimePerms,
                        actionLabel = "Grant",
                        onAction = { permLauncher.launch(PermissionHelper.requiredRuntimePermissions()) }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Bluetooth Radio",
                        subtitle = if (btEnabled) "Enabled" else "Turn on Bluetooth and pair your Samsung",
                        ok = btEnabled,
                        actionLabel = "Enable",
                        onAction = {
                            runCatching { context.startActivity(PermissionHelper.bluetoothEnableIntent()) }
                        }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Shizuku Bound (UID 2000)",
                        subtitle = when {
                            shizukuStatus.serviceBound -> "Active (UID ${shizukuStatus.uid})"
                            !shizukuStatus.binderAlive -> "Start via ADB 5555 below or Shizuku app"
                            !shizukuStatus.permissionGranted -> "Tap to authorize GhostBridge"
                            else -> "Tap to bind UserService"
                        },
                        ok = shizukuStatus.serviceBound,
                        actionLabel = if (!shizukuStatus.binderAlive) "Start" else if (!shizukuStatus.permissionGranted) "Allow" else "Bind",
                        onAction = {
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
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Notification Listener Access",
                        subtitle = if (notifListenerOk) "Enabled (Music & Alerts ready)" else "Needed to read Now Playing media",
                        ok = notifListenerOk,
                        actionLabel = "Open",
                        onAction = {
                            runCatching { context.startActivity(PermissionHelper.notificationListenerSettingsIntent()) }
                        }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Do Not Disturb Access",
                        subtitle = if (dndAccessOk) "Enabled (Silent mode toggle ready)" else "Optional for Silent ringer mode",
                        ok = dndAccessOk,
                        actionLabel = "Open",
                        onAction = {
                            runCatching { context.startActivity(PermissionHelper.dndAccessSettingsIntent()) }
                        }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Ignore Battery Optimizations",
                        subtitle = if (batteryOptIgnored) "Unrestricted" else "Prevents Android from sleeping Host",
                        ok = batteryOptIgnored,
                        actionLabel = "Allow",
                        onAction = {
                            runCatching { context.startActivity(PermissionHelper.ignoreBatteryOptimizationIntent(context)) }
                        }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Phone, Contacts & Call Log",
                        subtitle = if (phonePermsOk) "Granted (Remote Dialer ready)" else "Needed for Contacts, Recent Calls & Call Control",
                        ok = phonePermsOk,
                        actionLabel = "Grant",
                        onAction = { permLauncher.launch(PermissionHelper.requiredPhonePermissions()) }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "SMS & OTP Capture",
                        subtitle = if (smsPermsOk) "Granted (Inbox & OTP forwarding ready)" else "Needed to forward & browse SMS messages",
                        ok = smsPermsOk,
                        actionLabel = "Grant",
                        onAction = { permLauncher.launch(PermissionHelper.requiredSmsPermissions()) }
                    )
                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    ChecklistRow(
                        title = "Default Phone App (Speakerphone Fix)",
                        subtitle = if (defaultDialerOk) {
                            "Enabled — native InCallService Speaker & End active"
                        } else {
                            "Set on Redmi Host ONLY for 100% reliable Speakerphone"
                        },
                        ok = defaultDialerOk,
                        actionLabel = "Set",
                        onAction = {
                            runCatching { roleLauncher.launch(PermissionHelper.requestDefaultDialerIntent(context)) }
                        }
                    )
                }
            }

            // MIUI Reminders Card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                border = BorderStroke(1.dp, GhostColors.Warning.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DeveloperMode, contentDescription = null, tint = GhostColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "MIUI Reliability Checklist",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "• Enable Autostart for GhostBridge\n• Set Battery Saver to \"No restrictions\"\n• Keep USB Debugging (Security settings) ON\n• Lock GhostBridge in Recents tray",
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(PermissionHelper.miuiAutostartIntent(context)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Autostart")
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(PermissionHelper.appDetailsIntent(context)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("App Info")
                        }
                    }
                }
            }

            // Live Diagnostic Log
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
                        Text(
                            "Live Service Log",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val text = DiagnosticLog.formatAll()
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("GhostBridge Log", text))
                                Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Log", tint = GhostColors.TextSecondary)
                        }
                        IconButton(onClick = { DiagnosticLog.clear() }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear Log", tint = GhostColors.TextSecondary)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(GhostColors.Background)
                            .padding(10.dp)
                    ) {
                        if (logs.isEmpty()) {
                            Text(
                                "No log entries yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                logs.take(60).forEach { entry ->
                                    Text(
                                        text = "${timeFmt.format(Date(entry.timestampMs))} [${entry.tag}] ${entry.message}",
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.isError) GhostColors.Danger else GhostColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
            contentDescription = null,
            tint = if (ok) GhostColors.Secondary else GhostColors.Danger,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = GhostColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = GhostColors.TextSecondary
            )
        }
        if (!ok) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = GhostColors.Primary)
            }
        }
    }
}
