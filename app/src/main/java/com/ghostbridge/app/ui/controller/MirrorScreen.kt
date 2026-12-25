package com.ghostbridge.app.ui.controller

import android.app.Activity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
    onForceScreenOff: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrcpyClient = remember { ScrcpyClient(context.applicationContext, scope) }
    val streamInfo by scrcpyClient.streamInfo.collectAsState()
    var surfaceReady by remember { mutableStateOf<android.view.Surface?>(null) }

    // Keep Controller screen awake during active mirroring
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            scope.launch { scrcpyClient.release() }
        }
    }

    BackHandler {
        scrcpyClient.stop()
        onExit()
    }

    LaunchedEffect(mirrorStatus.phase, mirrorStatus.hostIp, surfaceReady, useExternalScrcpy) {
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
                onCopyText = onCopyText,
                onExit = onExit
            )
            return@Surface
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Video Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    modifier = Modifier.aspectRatio(aspect),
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
                            setOnTouchListener { view, event ->
                                scrcpyClient.sendMotionEvent(event, view.width, view.height)
                                true
                            }
                        }
                    }
                )

                // Connection / Progress Overlay until video starts flowing
                if (!streamInfo.connected) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface.copy(alpha = 0.94f)),
                        modifier = Modifier.padding(24.dp)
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
                                    "Approve the Wi-Fi prompt for ${mirrorStatus.ssid} (${mirrorStatus.hostIp}:${mirrorStatus.port})"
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
                            OutlinedButton(onClick = {
                                scrcpyClient.stop()
                                onExit()
                            }) {
                                Text("Cancel & Turn Off Hotspot")
                            }
                        }
                    }
                }
            }

            // Bottom Hardware Navigation & Control Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GhostColors.Surface)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                MirrorKeyBtn(Icons.Rounded.ScreenLockPortrait, "Blank", GhostColors.Secondary) {
                    onForceScreenOff()
                }
                MirrorKeyBtn(Icons.Rounded.Close, "Exit", GhostColors.Danger) {
                    scrcpyClient.stop()
                    onExit()
                }
            }
        }
    }
}

@Composable
private fun MirrorKeyBtn(
    icon: ImageVector,
    label: String,
    tint: Color = GhostColors.TextPrimary,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ExternalScrcpyPanel(
    mirrorStatus: MirrorStatusPayload,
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
                    Text("Stop Mirror & Turn Off Hotspot")
                }
            }
        }
    }
}
