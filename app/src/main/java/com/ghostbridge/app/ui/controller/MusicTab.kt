package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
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
import com.ghostbridge.app.data.model.LbPlaylistItem
import com.ghostbridge.app.data.model.LbSongItem
import com.ghostbridge.app.data.model.LbStatusPayload
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.data.model.QuickAppEntry
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class LibraryTab(val label: String) {
    SONGS("Songs"),
    PLAYLISTS("Playlists")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MusicTab(
    isConnected: Boolean,
    mediaState: MediaState,
    quickApps: List<QuickAppEntry>,
    autoPlayOnLaunch: Boolean,
    lbSongs: List<LbSongItem>,
    lbSongsTotal: Int,
    lbPlaylists: List<LbPlaylistItem>,
    lbPlaylistSongs: List<LbSongItem>,
    lbStatus: LbStatusPayload,
    onToggleAutoPlay: (Boolean) -> Unit,
    onMediaAction: (MediaAction) -> Unit,
    onSeek: (Long) -> Unit,
    onSetVolume: (Int) -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onLaunchApp: (String) -> Unit,
    onAddQuickApp: (QuickAppEntry) -> Unit,
    onRemoveQuickApp: (String) -> Unit,
    onLbLoadSongs: (String) -> Unit,
    onLbLoadPlaylists: () -> Unit,
    onLbLoadPlaylistSongs: (Long) -> Unit,
    onLbPlaySong: (Long, Long, Boolean?) -> Unit,
    onLbPlayPlaylist: (Long, Boolean) -> Unit,
    onLbControl: (String) -> Unit
) {
    var displayPosMs by remember { mutableLongStateOf(mediaState.positionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var volumeSlider by remember(mediaState.volume) { mutableFloatStateOf(mediaState.volume.toFloat()) }
    var isAdjustingVolume by remember { mutableStateOf(false) }
    var showAddAppDialog by remember { mutableStateOf(false) }

    var libTab by remember { mutableStateOf(LibraryTab.SONGS) }
    var songQuery by remember { mutableStateOf("") }
    var selectedPlaylist by remember { mutableStateOf<LbPlaylistItem?>(null) }

    LaunchedEffect(isConnected, libTab) {
        if (!isConnected) return@LaunchedEffect
        if (libTab == LibraryTab.SONGS) {
            onLbLoadSongs(songQuery)
        } else {
            onLbLoadPlaylists()
        }
    }

    LaunchedEffect(songQuery) {
        if (isConnected && libTab == LibraryTab.SONGS) {
            delay(300L)
            onLbLoadSongs(songQuery)
        }
    }

    LaunchedEffect(mediaState.positionMs, mediaState.isPlaying, mediaState.positionUpdatedAtMs) {
        if (!isSeeking) displayPosMs = mediaState.positionMs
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
    } else 0f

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
                            "LiteBeat Ready (Screen-Off)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = GhostColors.Primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(GhostColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (mediaState.isPlaying) GhostColors.Primary else GhostColors.TextSecondary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = mediaState.title.ifBlank { "Pick a song below" },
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

                Spacer(Modifier.height(14.dp))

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
                    Text(formatMs(if (isSeeking) (seekFraction * durationMs).toLong() else displayPosMs), style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                    Text(formatMs(durationMs), style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onLbControl("TOGGLE_SHUFFLE") }) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (lbStatus.shuffle) GhostColors.Secondary else GhostColors.TextSecondary
                        )
                    }
                    IconButton(onClick = { onMediaAction(MediaAction.PREVIOUS) }, modifier = Modifier.size(50.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = GhostColors.TextPrimary, modifier = Modifier.size(32.dp))
                    }
                    FilledIconButton(
                        onClick = { onMediaAction(MediaAction.PLAY_PAUSE) },
                        modifier = Modifier.size(64.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = GhostColors.Primary,
                            contentColor = GhostColors.OnPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (mediaState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = { onMediaAction(MediaAction.NEXT) }, modifier = Modifier.size(50.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = GhostColors.TextPrimary, modifier = Modifier.size(32.dp))
                    }
                    IconButton(onClick = { onLbControl("CYCLE_REPEAT") }) {
                        Icon(
                            imageVector = if (lbStatus.repeatMode == "ONE") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (lbStatus.repeatMode != "OFF") GhostColors.Secondary else GhostColors.TextSecondary
                        )
                    }
                }
                IconButton(onClick = { onLbControl("TOGGLE_FAVORITE") }) {
                    Icon(
                        imageVector = if (lbStatus.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (lbStatus.isFavorite) GhostColors.Danger else GhostColors.TextSecondary
                    )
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
                Text("Redmi Media Volume ($shownVol / $maxVol)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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

        // Direct LiteBeat Library Browser (Works EVEN WITH SCREEN OFF & LOCKED!)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            border = BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LiteBeat Library", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                        Text(
                            if (lbSongsTotal > 0) "$lbSongsTotal songs • Tap to play with screen OFF" else "Install LiteBeat (for-redmi APK) on Redmi",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            if (libTab == LibraryTab.SONGS) onLbLoadSongs(songQuery) else onLbLoadPlaylists()
                        },
                        enabled = isConnected
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Library", tint = GhostColors.Primary)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryTab.entries.forEach { tab ->
                        FilterChip(
                            selected = libTab == tab,
                            onClick = {
                                selectedPlaylist = null
                                libTab = tab
                            },
                            label = { Text(tab.label) }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    FilterChip(
                        selected = false,
                        onClick = { onLbPlayPlaylist(0L, true) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Shuffle All")
                            }
                        }
                    )
                }

                if (libTab == LibraryTab.SONGS) {
                    OutlinedTextField(
                        value = songQuery,
                        onValueChange = { songQuery = it },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        placeholder = { Text("Search song / artist...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (lbSongs.isEmpty()) {
                        Text(
                            if (!isConnected) "Connect to Redmi Host to browse LiteBeat songs." else "No songs returned yet. Tap Refresh after installing LiteBeat (for-redmi).",
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            lbSongs.take(45).forEach { song ->
                                LbSongRow(
                                    song = song,
                                    onClick = { onLbPlaySong(song.id, 0L, null) }
                                )
                            }
                        }
                    }
                } else {
                    val activePl = selectedPlaylist
                    if (activePl == null) {
                        if (lbPlaylists.isEmpty()) {
                            Text("Tap Refresh to load LiteBeat playlists.", style = MaterialTheme.typography.bodySmall, color = GhostColors.TextSecondary)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                lbPlaylists.forEach { pl ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = GhostColors.SurfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedPlaylist = pl
                                                onLbLoadPlaylistSongs(pl.id)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = GhostColors.Primary)
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(pl.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = GhostColors.TextPrimary)
                                                Text("${pl.songCount} songs", style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                                            }
                                            IconButton(onClick = { onLbPlayPlaylist(pl.id, false) }) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Playlist", tint = GhostColors.Secondary)
                                            }
                                            IconButton(onClick = { onLbPlayPlaylist(pl.id, true) }) {
                                                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle Playlist", tint = GhostColors.Primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { selectedPlaylist = null }) { Text("← Playlists") }
                            Text(activePl.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onLbPlayPlaylist(activePl.id, true) }) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = GhostColors.Primary)
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            lbPlaylistSongs.take(50).forEach { song ->
                                LbSongRow(
                                    song = song,
                                    onClick = { onLbPlaySong(song.id, activePl.id, null) }
                                )
                            }
                        }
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
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Quick Launch on Redmi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                        Text("Tap to launch • Long-press to remove", style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-Play", style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                        Spacer(Modifier.width(6.dp))
                        Switch(checked = autoPlayOnLaunch, onCheckedChange = onToggleAutoPlay)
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
                                Icon(Icons.Rounded.Apps, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(appEntry.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = GhostColors.TextPrimary)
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
                            Icon(Icons.Rounded.Add, contentDescription = "Add App", tint = GhostColors.Primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = GhostColors.Primary)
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
private fun LbSongRow(
    song: LbSongItem,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = GhostColors.SurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GhostColors.Secondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = GhostColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(song.artist, formatMs(song.durationMs)).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = GhostColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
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
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Display Name") }, placeholder = { Text("LiteBeat") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = packageName, onValueChange = { packageName = it }, label = { Text("Package Name") }, placeholder = { Text("com.mohan.litebeat") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(onClick = { onAdd(label, packageName) }, enabled = label.isNotBlank() && packageName.contains(".")) {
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
