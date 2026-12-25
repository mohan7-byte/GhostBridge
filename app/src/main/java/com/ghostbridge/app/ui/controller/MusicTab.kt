package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.data.model.QuickAppEntry
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MusicTab(
    mediaState: MediaState,
    quickApps: List<QuickAppEntry>,
    autoPlayOnLaunch: Boolean,
    onToggleAutoPlay: (Boolean) -> Unit,
    onMediaAction: (MediaAction) -> Unit,
    onSeek: (Long) -> Unit,
    onSetVolume: (Int) -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onLaunchApp: (String) -> Unit,
    onAddQuickApp: (QuickAppEntry) -> Unit,
    onRemoveQuickApp: (String) -> Unit
) {
    var displayPosMs by remember { mutableLongStateOf(mediaState.positionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var volumeSlider by remember(mediaState.volume) { mutableFloatStateOf(mediaState.volume.toFloat()) }
    var isAdjustingVolume by remember { mutableStateOf(false) }

    var showAddAppDialog by remember { mutableStateOf(false) }

    LaunchedEffect(mediaState.positionMs, mediaState.isPlaying, mediaState.positionUpdatedAtMs) {
        if (!isSeeking) {
            displayPosMs = mediaState.positionMs
        }
        while (mediaState.isPlaying && mediaState.durationMs > 0L) {
            delay(500L)
            if (!isSeeking) {
                val elapsed = (System.currentTimeMillis() - mediaState.positionUpdatedAtMs).coerceAtLeast(0L)
                displayPosMs = (mediaState.positionMs + elapsed).coerceAtMost(mediaState.durationMs)
            }
        }
    }

    val durationMs = mediaState.durationMs.coerceAtLeast(0L)
    val effectiveFraction = if (isSeeking) {
        seekFraction
    } else if (durationMs > 0L) {
        (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Now Playing Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            border = BorderStroke(1.dp, GhostColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = GhostColors.Primary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (mediaState.hasActiveSession) {
                            mediaState.appName.ifBlank { mediaState.packageName }
                        } else {
                            "No Active Media"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = GhostColors.Primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(GhostColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (mediaState.isPlaying) GhostColors.Primary else GhostColors.TextSecondary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = mediaState.title.ifBlank { "Nothing playing" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (mediaState.artist.isNotBlank() || mediaState.album.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOf(mediaState.artist, mediaState.album)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GhostColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(18.dp))

                // Seek Bar
                Slider(
                    value = effectiveFraction,
                    onValueChange = {
                        isSeeking = true
                        seekFraction = it
                    },
                    onValueChangeFinished = {
                        val targetMs = (seekFraction * durationMs).toLong()
                        displayPosMs = targetMs
                        isSeeking = false
                        if (durationMs > 0L) onSeek(targetMs)
                    },
                    enabled = mediaState.hasActiveSession && durationMs > 0L,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatMs(if (isSeeking) (seekFraction * durationMs).toLong() else displayPosMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = GhostColors.TextSecondary
                    )
                    Text(
                        text = formatMs(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = GhostColors.TextSecondary
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onMediaAction(MediaAction.PREVIOUS) },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = GhostColors.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    FilledIconButton(
                        onClick = { onMediaAction(MediaAction.PLAY_PAUSE) },
                        modifier = Modifier.size(68.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = GhostColors.Primary,
                            contentColor = GhostColors.OnPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (mediaState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(
                        onClick = { onMediaAction(MediaAction.NEXT) },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = GhostColors.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }

        // Media Volume Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                val maxVol = mediaState.maxVolume.coerceAtLeast(1)
                val shownVol = if (isAdjustingVolume) volumeSlider.roundToInt() else mediaState.volume
                Text(
                    text = "Redmi Media Volume ($shownVol / $maxVol)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onAdjustVolume(-1) }) {
                        Icon(Icons.Rounded.VolumeDown, contentDescription = "Volume Down", tint = GhostColors.TextPrimary)
                    }
                    Slider(
                        value = volumeSlider.coerceIn(0f, maxVol.toFloat()),
                        onValueChange = {
                            isAdjustingVolume = true
                            volumeSlider = it
                        },
                        onValueChangeFinished = {
                            isAdjustingVolume = false
                            onSetVolume(volumeSlider.roundToInt())
                        },
                        valueRange = 0f..maxVol.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onAdjustVolume(1) }) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Volume Up", tint = GhostColors.TextPrimary)
                    }
                }
            }
        }

        // Quick App Launch Chips
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Quick Launch on Redmi",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary
                        )
                        Text(
                            "Tap to launch • Long-press to remove",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Auto-Play",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = autoPlayOnLaunch,
                            onCheckedChange = onToggleAutoPlay
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickApps.forEach { appEntry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GhostColors.SurfaceVariant,
                            border = BorderStroke(1.dp, GhostColors.Border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { onLaunchApp(appEntry.packageName) },
                                    onLongClick = { onRemoveQuickApp(appEntry.packageName) }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = GhostColors.Primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    appEntry.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = GhostColors.TextPrimary
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = GhostColors.Primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = { showAddAppDialog = true })
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = "Add App",
                                tint = GhostColors.Primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Add",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = GhostColors.Primary
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showAddAppDialog) {
        AddQuickAppDialog(
            onDismiss = { showAddAppDialog = false },
            onAdd = { label, pkg ->
                onAddQuickApp(QuickAppEntry(label.trim(), pkg.trim()))
                showAddAppDialog = false
            }
        )
    }
}

@Composable
private fun AddQuickAppDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GhostColors.Surface,
        title = { Text("Add Quick Launch App") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Display Name") },
                    placeholder = { Text("Pocket Casts") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package Name") },
                    placeholder = { Text("au.com.shiftyjelly.pocketcasts") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(label, packageName) },
                enabled = label.isNotBlank() && packageName.contains(".")
            ) {
                Text("Add")
            }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
