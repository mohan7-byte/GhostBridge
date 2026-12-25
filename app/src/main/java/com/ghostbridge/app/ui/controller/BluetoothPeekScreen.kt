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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

private enum class PeekMode(val label: String) {
    IMAGE("Image Peek"),
    TEXT("Text Buttons")
}

/**
 * Pure-Bluetooth screen control (ZERO Hotspot / Wi-Fi required!):
 * - Image Peek: low-res ~15-30 KB JPEG screenshot over BT (~0.3s) with Tap/Swipe
 * - Text Buttons: uiautomator XML dump (~1-3 KB) rendered as tappable text chips
 */
@Composable
fun BluetoothPeekScreen(
    peekFrame: PeekFramePayload?,
    peekUiElements: PeekUiElementsPayload?,
    onCapture: (maxWidth: Int, quality: Int) -> Unit,
    onDumpUi: () -> Unit,
    onTap: (Int, Int) -> Unit,
    onSwipe: (Int, Int, Int, Int, Int) -> Unit,
    onSendText: (String) -> Unit,
    onKeycode: (Int) -> Unit,
    onLockPhone: () -> Unit,
    onForceScreenOff: () -> Unit,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(PeekMode.IMAGE) }
    var autoRefresh by remember { mutableStateOf(false) }
    var showTypeDialog by remember { mutableStateOf(false) }
    var hdPeek by remember { mutableStateOf(false) }
    var imageSize by remember { mutableStateOf(IntSize.Zero) }

    val widthPx = if (hdPeek) 540 else 360
    val qualityVal = if (hdPeek) 58 else 40

    fun refreshNow() {
        if (mode == PeekMode.IMAGE) {
            onCapture(widthPx, qualityVal)
        } else {
            onDumpUi()
        }
    }

    fun refreshAfterAction() {
        scope.launch {
            delay(550L)
            refreshNow()
        }
    }

    BackHandler { onExit() }

    LaunchedEffect(mode) {
        refreshNow()
    }

    LaunchedEffect(autoRefresh, mode, hdPeek) {
        while (autoRefresh) {
            delay(if (mode == PeekMode.IMAGE) 2_000L else 3_000L)
            refreshNow()
        }
    }

    val bitmap = remember(peekFrame?.timestampMs, peekFrame?.base64Jpeg) {
        val b64 = peekFrame?.base64Jpeg ?: return@remember null
        runCatching {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    val screenW = (peekFrame?.screenWidth ?: 1080).coerceAtLeast(1)
    val screenH = (peekFrame?.screenHeight ?: 2340).coerceAtLeast(1)
    val aspect = (screenW.toFloat() / screenH.toFloat()).coerceIn(0.35f, 2.2f)

    Surface(modifier = Modifier.fillMaxSize(), color = GhostColors.Background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Mode Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GhostColors.Surface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = mode == PeekMode.IMAGE,
                    onClick = { mode = PeekMode.IMAGE },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Peek")
                        }
                    }
                )
                FilterChip(
                    selected = mode == PeekMode.TEXT,
                    onClick = { mode = PeekMode.TEXT },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Text UI")
                        }
                    }
                )
                if (mode == PeekMode.IMAGE) {
                    FilterChip(
                        selected = hdPeek,
                        onClick = {
                            hdPeek = !hdPeek
                            onCapture(if (hdPeek) 540 else 360, if (hdPeek) 58 else 40)
                        },
                        label = { Text(if (hdPeek) "HD" else "Fast") }
                    )
                }
                Spacer(Modifier.weight(1f))
                FilterChip(
                    selected = autoRefresh,
                    onClick = { autoRefresh = !autoRefresh },
                    label = { Text("Auto") }
                )
                IconButton(onClick = onExit) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GhostColors.Danger)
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
                                "Grabbing Bluetooth Peek screenshot...\n(No Hotspot needed — ~15-30 KB over BT)",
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
                IconButton(onClick = { refreshNow() }) {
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
