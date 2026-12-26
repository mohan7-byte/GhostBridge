package com.ghostbridge.app.ui.controller

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ghostbridge.app.controller.mirror.ScrcpyClient
import com.ghostbridge.app.data.model.HotspotMode
import com.ghostbridge.app.data.model.MirrorPhase
import com.ghostbridge.app.data.model.MirrorStatusPayload
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.launch

@Composable
fun MirrorScreen(
    mirrorStatus: MirrorStatusPayload,
    useExternalScrcpy: Boolean,
    autoStopHotspotOnExit: Boolean,
    maxSize: Int,
    maxFps: Int,
    bitRate: Int,
    fillScreen: Boolean,
    onForceScreenOff: () -> Unit,
    onChangeQuality: (maxSize: Int, maxFps: Int, bitRate: Int, fillScreen: Boolean) -> Unit,
    onCopyText: (String, String) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val scrcpyClient = remember { ScrcpyClient(context.applicationContext, scope) }
    val streamInfo by scrcpyClient.streamInfo.collectAsState()

    var surfaceReady by remember { mutableStateOf<android.view.Surface?>(null) }
    var barExpanded by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(false) }

    // True fullscreen immersive mode (API 29 safe + API 30+ WindowInsetsControllerCompat)
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersive(window, view, enable = true)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            applyImmersive(window, view, enable = false)
            scope.launch { scrcpyClient.release() }
        }
    }

    LaunchedEffect(landscape) {
        val activity = context as? Activity
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    BackHandler {
        scrcpyClient.stop()
        onExit()
    }

    LaunchedEffect(mirrorStatus.phase, mirrorStatus.hostIp, mirrorStatus.port, surfaceReady, useExternalScrcpy) {
        val surface = surfaceReady
        if (!useExternalScrcpy &&
            mirrorStatus.phase == MirrorPhase.READY &&
            mirrorStatus.hostIp.isNotBlank() &&
            surface != null &&
            surface.isValid
        ) {
            scrcpyClient.start(
                hostIp = mirrorStatus.hostIp,
                port = mirrorStatus.port,
                surface = surface,
                hotspotMode = mirrorStatus.hotspotMode,
                ssid = mirrorStatus.ssid,
                passphrase = mirrorStatus.passphrase
            )
        }
    }

    val aspect = remember(streamInfo.videoWidth, streamInfo.videoHeight, mirrorStatus.screenWidth, mirrorStatus.screenHeight) {
        val w = if (streamInfo.videoWidth > 0) streamInfo.videoWidth else mirrorStatus.screenWidth
        val h = if (streamInfo.videoHeight > 0) streamInfo.videoHeight else mirrorStatus.screenHeight
        if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.3f, 3.0f) else (9f / 19.5f)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black
    ) {
        if (useExternalScrcpy) {
            ExternalScrcpyPanel(
                mirrorStatus = mirrorStatus,
                autoStopHotspotOnExit = autoStopHotspotOnExit,
                onCopyText = onCopyText,
                onExit = onExit
            )
            return@Surface
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Video Viewport (Fit aspect ratio OR Fill full edge-to-edge)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val viewMod = if (fillScreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.aspectRatio(aspect)
                }
                AndroidView(
                    modifier = viewMod,
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    surfaceReady = holder.surface
                                }

                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                    surfaceReady = holder.surface
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    surfaceReady = null
                                    scrcpyClient.stop()
                                }
                            })
                            setOnTouchListener { v, event ->
                                scrcpyClient.sendMotionEvent(event, v.width, v.height)
                                true
                            }
                        }
                    }
                )
            }

            // Warning banner if MIUI blocked INJECT_EVENTS touch input
            if (mirrorStatus.scrcpyLogHint.isNotBlank()) {
                Surface(
                    color = GhostColors.Warning.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = GhostColors.Background,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = mirrorStatus.scrcpyLogHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.Background,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Progress Overlay while connecting
            if (!streamInfo.connected) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = GhostColors.Surface.copy(alpha = 0.94f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (mirrorStatus.phase != MirrorPhase.ERROR) {
                            CircularProgressIndicator(color = GhostColors.Primary)
                        }
                        Text(
                            text = when (mirrorStatus.phase) {
                                MirrorPhase.ENABLING_HOTSPOT -> "Enabling Redmi Hotspot..."
                                MirrorPhase.STARTING_SCRCPY -> "Starting scrcpy-server..."
                                MirrorPhase.ERROR -> "Mirror Error"
                                else -> streamInfo.stateLabel
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (mirrorStatus.phase == MirrorPhase.ERROR) GhostColors.Danger else GhostColors.TextPrimary
                        )
                        val detail = if (mirrorStatus.phase == MirrorPhase.READY) {
                            if (mirrorStatus.hotspotMode == HotspotMode.LOCAL_ONLY) {
                                "Approve Wi-Fi prompt for ${mirrorStatus.ssid} (${mirrorStatus.hostIp}:${mirrorStatus.port})"
                            } else {
                                "Waiting for Wi-Fi connection to ${mirrorStatus.hostIp}:${mirrorStatus.port}"
                            }
                        } else {
                            mirrorStatus.message
                        }
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showQualityDialog = true }) {
                                Text("Quality")
                            }
                            OutlinedButton(onClick = {
                                scrcpyClient.stop()
                                onExit()
                            }) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }

            // Sleek Collapsible Floating Control Pill (keeps ~98% fullscreen!)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedVisibility(visible = barExpanded) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = GhostColors.Surface.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.7f)),
                        modifier = Modifier.padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                MirrorKeyBtn(Icons.Rounded.ArrowBack, "Back") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_BACK)
                                }
                                MirrorKeyBtn(Icons.Rounded.Home, "Home") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_HOME)
                                }
                                MirrorKeyBtn(Icons.Rounded.Layers, "Recents") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_APP_SWITCH)
                                }
                                MirrorKeyBtn(Icons.Rounded.VolumeDown, "Vol-") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_VOLUME_DOWN)
                                }
                                MirrorKeyBtn(Icons.Rounded.VolumeUp, "Vol+") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_VOLUME_UP)
                                }
                                MirrorKeyBtn(Icons.Rounded.PowerSettingsNew, "Power") {
                                    scrcpyClient.sendKeycode(KeyEvent.KEYCODE_POWER)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                MirrorKeyBtn(Icons.Rounded.ScreenLockPortrait, "Blank", GhostColors.Secondary) {
                                    onForceScreenOff()
                                }
                                MirrorKeyBtn(Icons.Rounded.Tune, "Quality", GhostColors.Primary) {
                                    showQualityDialog = true
                                }
                                MirrorKeyBtn(
                                    if (fillScreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    "Fit/Fill"
                                ) {
                                    onChangeQuality(maxSize, maxFps, bitRate, !fillScreen)
                                }
                                MirrorKeyBtn(Icons.Rounded.ScreenRotation, "Rotate") {
                                    landscape = !landscape
                                }
                                MirrorKeyBtn(Icons.Rounded.Close, "Exit", GhostColors.Danger) {
                                    scrcpyClient.stop()
                                    onExit()
                                }
                            }
                        }
                    }
                }

                // Compact collapsed pill handle
                Surface(
                    onClick = { barExpanded = !barExpanded },
                    shape = RoundedCornerShape(50),
                    color = GhostColors.Surface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        streamInfo.connected && streamInfo.controlConnected -> GhostColors.Secondary
                                        streamInfo.connected -> GhostColors.Warning
                                        else -> GhostColors.Danger
                                    }
                                )
                        )
                        Text(
                            text = when {
                                streamInfo.connected && streamInfo.controlConnected -> "Ctrl ON"
                                streamInfo.connected -> "View Only"
                                else -> "Mirror"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextPrimary
                        )
                        Icon(
                            imageVector = if (barExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "Toggle Controls",
                            tint = GhostColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    if (showQualityDialog) {
        MirrorQualityDialog(
            initialMaxSize = maxSize,
            initialMaxFps = maxFps,
            initialBitRate = bitRate,
            initialFillScreen = fillScreen,
            onDismiss = { showQualityDialog = false },
            onApply = { newSize, newFps, newBit, newFill ->
                showQualityDialog = false
                scrcpyClient.stop()
                onChangeQuality(newSize, newFps, newBit, newFill)
            }
        )
    }
}

@Suppress("DEPRECATION")
private fun applyImmersive(window: android.view.Window?, view: View, enable: Boolean) {
    if (window == null) return
    WindowCompat.setDecorFitsSystemWindows(window, !enable)
    val controller = WindowInsetsControllerCompat(window, view)
    if (enable) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            view.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            view.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MirrorQualityDialog(
    initialMaxSize: Int,
    initialMaxFps: Int,
    initialBitRate: Int,
    initialFillScreen: Boolean,
    onDismiss: () -> Unit,
    onApply: (maxSize: Int, maxFps: Int, bitRate: Int, fillScreen: Boolean) -> Unit
) {
    var selSize by remember { mutableIntStateOf(initialMaxSize) }
    var selFps by remember { mutableIntStateOf(initialMaxFps) }
    var selBit by remember { mutableIntStateOf(initialBitRate) }
    var selFill by remember { mutableStateOf(initialFillScreen) }

    val sizes = listOf(480 to "480p", 640 to "640p", 720 to "720p", 1080 to "1080p", 0 to "Native")
    val fpsList = listOf(24, 30, 60)
    val bitRates = listOf(1_000_000 to "1M", 2_000_000 to "2M", 4_000_000 to "4M", 8_000_000 to "8M")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = { Text("Mirror Quality") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Resolution (lower = smoother)", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sizes.forEach { (value, label) ->
                        FilterChip(
                            selected = selSize == value,
                            onClick = { selSize = value },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Max FPS", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fpsList.forEach { fps ->
                        FilterChip(
                            selected = selFps == fps,
                            onClick = { selFps = fps },
                            label = { Text("${fps}fps") }
                        )
                    }
                }
                Text("Bitrate", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    bitRates.forEach { (bps, label) ->
                        FilterChip(
                            selected = selBit == bps,
                            onClick = { selBit = bps },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fill Full Screen (stretch)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = selFill, onCheckedChange = { selFill = it })
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(onClick = { onApply(selSize, selFps, selBit, selFill) }) {
                Text("Apply & Restart")
            }
        }
    )
}

@Composable
private fun MirrorKeyBtn(
    icon: ImageVector,
    label: String,
    tint: Color = GhostColors.TextPrimary,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ExternalScrcpyPanel(
    mirrorStatus: MirrorStatusPayload,
    autoStopHotspotOnExit: Boolean,
    onCopyText: (String, String) -> Unit,
    onExit: () -> Unit
) {
    val addr = if (mirrorStatus.hostIp.isNotBlank()) "${mirrorStatus.hostIp}:${mirrorStatus.port}" else "Preparing..."
    val cmd = "scrcpy --tcpip=$addr"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GhostColors.Background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(36.dp))
                Text(
                    "External Scrcpy Mode",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )
                Text(
                    mirrorStatus.message.ifBlank { "Host Hotspot & scrcpy-server ready" },
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                if (mirrorStatus.hotspotMode == HotspotMode.LOCAL_ONLY && mirrorStatus.ssid.isNotBlank()) {
                    Text(
                        "Wi-Fi: ${mirrorStatus.ssid}\nPassphrase: ${mirrorStatus.passphrase}",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.Warning,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    "TCP Stream: $addr",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.titleMedium,
                    color = GhostColors.Primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onCopyText("Host IP", addr) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy IP")
                    }
                    OutlinedButton(
                        onClick = { onCopyText("scrcpy cmd", cmd) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Copy Cmd")
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onExit,
                    colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Danger),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (autoStopHotspotOnExit) "Stop Mirror & Turn Off Hotspot" else "Stop Mirror (Keep Hotspot ON)")
                }
            }
        }
    }
}
