package com.ghostbridge.app.ui.controller

import android.graphics.BitmapFactory
import android.util.Base64
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.PeekFramePayload
import com.ghostbridge.app.data.model.PeekUiElementsPayload
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PeekMode(val label: String) {
    IMAGE("Peek"),
    TEXT("Text UI")
}

private data class PeekPresetSpec(
    val id: String,
    val label: String,
    val width: Int,
    val quality: Int,
    val format: String,
    val grayscale: Boolean
)

private val PEEK_PRESETS = listOf(
    PeekPresetSpec("ULTRA", "Ultra (2-4KB)", 190, 22, "WEBP", true),
    PeekPresetSpec("FAST", "Fast", 300, 35, "WEBP", false),
    PeekPresetSpec("BALANCED", "Balanced", 420, 52, "WEBP", false),
    PeekPresetSpec("HD", "HD", 560, 68, "WEBP", false)
)

/**
 * Pure-Bluetooth screen control (ZERO Hotspot / Wi-Fi required!):
 * - Image Peek: Ultra-compact WebP/JPEG (down to ~2-4 KB via raw screencap + optional grayscale!)
 * - Text Buttons: uiautomator XML dump (~1-3 KB) rendered as tappable text chips
 */
@Composable
fun BluetoothPeekScreen(
    peekFrame: PeekFramePayload?,
    peekUiElements: PeekUiElementsPayload?,
    screenInteractive: Boolean,
    keyguardLocked: Boolean,
    displayBlanked: Boolean,
    preset: String,
    peekWidth: Int,
    peekQuality: Int,
    peekFormat: String,
    peekGrayscale: Boolean,
    autoIntervalMs: Long,
    onSaveSettings: (preset: String, width: Int, quality: Int, format: String, grayscale: Boolean, intervalMs: Long) -> Unit,
    onCapture: (maxWidth: Int, quality: Int, format: String, grayscale: Boolean, skipUnchanged: Boolean) -> Unit,
    onDumpUi: () -> Unit,
    onTap: (Int, Int) -> Unit,
    onSwipe: (Int, Int, Int, Int, Int) -> Unit,
    onSendText: (String) -> Unit,
    onKeycode: (Int) -> Unit,
    onLockPhone: () -> Unit,
    onForceScreenOff: () -> Unit,
    onStopPeek: () -> Unit,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(PeekMode.IMAGE) }
    var autoRefresh by remember { mutableStateOf(false) }
    var showTypeDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var imageSize by remember { mutableStateOf(IntSize.Zero) }
    var lastRequestAtMs by remember { mutableLongStateOf(0L) }
    var lastReceivedAtMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(peekFrame?.timestampMs) {
        if ((peekFrame?.timestampMs ?: 0L) > 0L) {
            lastReceivedAtMs = System.currentTimeMillis()
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopPeek() }
    }

    fun refreshNow(skipUnchanged: Boolean = false) {
        if (mode == PeekMode.IMAGE) {
            lastRequestAtMs = System.currentTimeMillis()
            onCapture(peekWidth, peekQuality, peekFormat, peekGrayscale, skipUnchanged)
        } else {
            onDumpUi()
        }
    }

    fun refreshAfterAction() {
        scope.launch {
            delay(320L)
            refreshNow(skipUnchanged = false)
        }
    }

    BackHandler {
        onStopPeek()
        onExit()
    }

    LaunchedEffect(mode) {
        refreshNow(skipUnchanged = false)
    }

    // Live-paced Auto loop: waits for previous frame (max 1.4s timeout) so Bluetooth never queues backlog!
    LaunchedEffect(autoRefresh, mode, peekWidth, peekQuality, peekFormat, peekGrayscale, autoIntervalMs) {
        while (autoRefresh) {
            delay(if (mode == PeekMode.IMAGE) autoIntervalMs else 2_500L)
            if (mode == PeekMode.IMAGE) {
                val now = System.currentTimeMillis()
                val inFlight = lastRequestAtMs > lastReceivedAtMs && (now - lastRequestAtMs) < 1_400L
                if (!inFlight) {
                    refreshNow(skipUnchanged = true)
                }
            } else {
                refreshNow(skipUnchanged = false)
            }
        }
    }

    // Re-decode bitmap ONLY when base64 payload actually changes (keeps frame intact on UNCHANGED!)
    val bitmap = remember(peekFrame?.base64Jpeg) {
        val b64 = peekFrame?.base64Jpeg ?: return@remember null
        if (b64.isEmpty()) return@remember null
        runCatching {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    val screenW = (peekFrame?.screenWidth ?: 1080).coerceAtLeast(1)
    val screenH = (peekFrame?.screenHeight ?: 2340).coerceAtLeast(1)
    val aspect = (screenW.toFloat() / screenH.toFloat()).coerceIn(0.35f, 2.2f)

    val statsLabel = remember(peekFrame?.sizeBytes, peekFrame?.captureMs, peekFrame?.unchanged) {
        val bytes = peekFrame?.sizeBytes ?: 0
        val ms = peekFrame?.captureMs ?: 0L
        if (bytes <= 0) {
            ""
        } else {
            val kb = "%.1f KB".format(bytes / 1024f)
            val tag = if (peekFrame?.unchanged == true) " (same)" else ""
            "$kb • ${ms}ms$tag"
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = GhostColors.Background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Mode Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GhostColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FilterChip(
                    selected = mode == PeekMode.IMAGE,
                    onClick = { mode = PeekMode.IMAGE },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Peek", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                )
                FilterChip(
                    selected = mode == PeekMode.TEXT,
                    onClick = { mode = PeekMode.TEXT },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Text", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                )
                if (mode == PeekMode.IMAGE) {
                    IconButton(onClick = { showQualityDialog = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Peek Quality", tint = GhostColors.Primary, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                FilterChip(
                    selected = autoRefresh,
                    onClick = { autoRefresh = !autoRefresh },
                    label = { Text(if (autoRefresh) "Auto" else "Auto", style = MaterialTheme.typography.labelSmall) }
                )
                IconButton(onClick = onExit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GhostColors.Danger)
                }
            }

            // Live Size / Speed / Screen-State Strip
            val lockShort = when {
                !screenInteractive && keyguardLocked -> "Asleep•Locked"
                !screenInteractive -> "Asleep"
                keyguardLocked -> "Locked"
                displayBlanked -> "Blank•Open"
                else -> "Awake•Open"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GhostColors.Background)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (mode == PeekMode.IMAGE) {
                        val g = if (peekGrayscale) " G" else ""
                        "$lockShort • ${peekWidth}px q$peekQuality$g"
                    } else {
                        lockShort
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (keyguardLocked) GhostColors.Primary else GhostColors.Warning,
                    modifier = Modifier.weight(1f)
                )
                if (mode == PeekMode.IMAGE && statsLabel.isNotEmpty()) {
                    Text(
                        text = statsLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = GhostColors.Secondary
                    )
                }
            }

            // Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (mode == PeekMode.IMAGE) {
                    if (bitmap == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            CircularProgressIndicator(color = GhostColors.Primary)
                            Text(
                                "Capturing compressed $peekFormat frame...\n(No Hotspot needed — raw screencap!)",
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        var dragStart by remember { mutableStateOf(Offset.Zero) }
                        var dragEnd by remember { mutableStateOf(Offset.Zero) }

                        Image(
                            bitmap = bitmap,
                            contentDescription = "Redmi Bluetooth Peek",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .onSizeChanged { imageSize = it }
                                .pointerInput(screenW, screenH, imageSize) {
                                    detectTapGestures { offset ->
                                        if (imageSize.width > 0 && imageSize.height > 0) {
                                            val tx = ((offset.x / imageSize.width) * screenW).toInt()
                                            val ty = ((offset.y / imageSize.height) * screenH).toInt()
                                            onTap(tx, ty)
                                            refreshAfterAction()
                                        }
                                    }
                                }
                                .pointerInput(screenW, screenH, imageSize) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            dragStart = start
                                            dragEnd = start
                                        },
                                        onDrag = { change, _ ->
                                            dragEnd = change.position
                                        },
                                        onDragEnd = {
                                            val dx = dragEnd.x - dragStart.x
                                            val dy = dragEnd.y - dragStart.y
                                            if ((dx * dx + dy * dy) > 576f && imageSize.width > 0 && imageSize.height > 0) {
                                                val x1 = ((dragStart.x / imageSize.width) * screenW).toInt()
                                                val y1 = ((dragStart.y / imageSize.height) * screenH).toInt()
                                                val x2 = ((dragEnd.x / imageSize.width) * screenW).toInt()
                                                val y2 = ((dragEnd.y / imageSize.height) * screenH).toInt()
                                                onSwipe(x1, y1, x2, y2, 260)
                                                refreshAfterAction()
                                            }
                                        }
                                    )
                                }
                        )
                    }
                } else {
                    val elements = peekUiElements?.elements.orEmpty()
                    if (elements.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                "Tap Refresh to dump clickable buttons/text from Redmi (~2 KB over Bluetooth).",
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = { onDumpUi() }) { Text("Dump Screen Text") }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(GhostColors.Background)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(elements) { el ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onTap(el.x, el.y)
                                            refreshAfterAction()
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (el.clickable) GhostColors.SurfaceElevated else GhostColors.Surface
                                    ),
                                    border = if (el.clickable) {
                                        BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.45f))
                                    } else null
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (el.clickable) Icons.Rounded.TouchApp else Icons.Rounded.TextFields,
                                            contentDescription = null,
                                            tint = if (el.clickable) GhostColors.Primary else GhostColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = el.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (el.clickable) FontWeight.SemiBold else FontWeight.Normal,
                                            color = GhostColors.TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "(${el.x},${el.y})",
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

            // Bottom Bluetooth Control Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GhostColors.Surface)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { refreshNow(skipUnchanged = false) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.Primary)
                }
                IconButton(onClick = { showTypeDialog = true }) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = "Type Text", tint = GhostColors.TextPrimary)
                }
                IconButton(onClick = {
                    onKeycode(KeyEvent.KEYCODE_BACK)
                    refreshAfterAction()
                }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = GhostColors.TextPrimary)
                }
                IconButton(onClick = {
                    onKeycode(KeyEvent.KEYCODE_HOME)
                    refreshAfterAction()
                }) {
                    Icon(Icons.Rounded.Home, contentDescription = "Home", tint = GhostColors.TextPrimary)
                }
                IconButton(onClick = {
                    onKeycode(KeyEvent.KEYCODE_APP_SWITCH)
                    refreshAfterAction()
                }) {
                    Icon(Icons.Rounded.Layers, contentDescription = "Recents", tint = GhostColors.TextPrimary)
                }
                IconButton(onClick = onLockPhone) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock Phone", tint = GhostColors.Warning)
                }
                IconButton(onClick = onForceScreenOff) {
                    Icon(Icons.Rounded.ScreenLockPortrait, contentDescription = "Blank Panel", tint = GhostColors.Secondary)
                }
            }
        }
    }

    if (showQualityDialog) {
        PeekQualityDialog(
            initialPreset = preset,
            initialWidth = peekWidth,
            initialQuality = peekQuality,
            initialFormat = peekFormat,
            initialGrayscale = peekGrayscale,
            initialIntervalMs = autoIntervalMs,
            onDismiss = { showQualityDialog = false },
            onApply = { p, w, q, f, g, intMs ->
                showQualityDialog = false
                onSaveSettings(p, w, q, f, g, intMs)
                onCapture(w, q, f, g, false)
            }
        )
    }

    if (showTypeDialog) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTypeDialog = false },
            containerColor = GhostColors.Surface,
            title = { Text("Type Text on Redmi") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Enter text to type...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                TextButton(onClick = { showTypeDialog = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (text.isNotEmpty()) {
                            onSendText(text)
                            refreshAfterAction()
                        }
                        showTypeDialog = false
                    }
                ) { Text("Send") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeekQualityDialog(
    initialPreset: String,
    initialWidth: Int,
    initialQuality: Int,
    initialFormat: String,
    initialGrayscale: Boolean,
    initialIntervalMs: Long,
    onDismiss: () -> Unit,
    onApply: (String, Int, Int, String, Boolean, Long) -> Unit
) {
    var preset by remember { mutableStateOf(initialPreset) }
    var width by remember { mutableIntStateOf(initialWidth) }
    var quality by remember { mutableIntStateOf(initialQuality) }
    var format by remember { mutableStateOf(initialFormat) }
    var grayscale by remember { mutableStateOf(initialGrayscale) }
    var intervalMs by remember { mutableLongStateOf(initialIntervalMs) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = { Text("BT Peek Compression") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Presets", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PEEK_PRESETS.forEach { spec ->
                        FilterChip(
                            selected = preset == spec.id,
                            onClick = {
                                preset = spec.id
                                width = spec.width
                                quality = spec.quality
                                format = spec.format
                                grayscale = spec.grayscale
                            },
                            label = { Text(spec.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Column {
                    Text("Width: ${width}px", style = MaterialTheme.typography.bodySmall, color = GhostColors.TextPrimary)
                    Slider(
                        value = width.toFloat(),
                        onValueChange = {
                            preset = "CUSTOM"
                            width = (it / 10f).roundToInt() * 10
                        },
                        valueRange = 140f..720f
                    )
                }

                Column {
                    Text("Quality: $quality%", style = MaterialTheme.typography.bodySmall, color = GhostColors.TextPrimary)
                    Slider(
                        value = quality.toFloat(),
                        onValueChange = {
                            preset = "CUSTOM"
                            quality = it.roundToInt()
                        },
                        valueRange = 10f..85f
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Format:", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                    FilterChip(
                        selected = format == "WEBP",
                        onClick = {
                            preset = "CUSTOM"
                            format = "WEBP"
                        },
                        label = { Text("WebP (best)") }
                    )
                    FilterChip(
                        selected = format == "JPEG",
                        onClick = {
                            preset = "CUSTOM"
                            format = "JPEG"
                        },
                        label = { Text("JPEG") }
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Grayscale (smaller + sharper text)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = grayscale,
                        onCheckedChange = {
                            preset = "CUSTOM"
                            grayscale = it
                        }
                    )
                }

                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto:", style = MaterialTheme.typography.labelMedium, color = GhostColors.TextSecondary)
                    listOf(250L to "0.25s", 500L to "0.5s", 1000L to "1s", 2000L to "2s").forEach { (ms, lbl) ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { intervalMs = ms },
                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(onClick = { onApply(preset, width, quality, format, grayscale, intervalMs) }) {
                Text("Apply")
            }
        }
    )
}
