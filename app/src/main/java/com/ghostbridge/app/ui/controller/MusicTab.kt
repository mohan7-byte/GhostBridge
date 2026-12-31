package com.ghostbridge.app.ui.controller

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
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
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.LbPlaylistItem
import com.ghostbridge.app.data.model.LbSongItem
import com.ghostbridge.app.data.model.LbStatusPayload
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaBrowseResultPayload
import com.ghostbridge.app.data.model.MediaQueuePayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.data.model.QuickAppEntry
import com.ghostbridge.app.ui.components.ExpressivePillSlider
import com.ghostbridge.app.ui.components.GhostSlider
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
    mediaArtBitmap: Bitmap?,
    mediaAnchorElapsedMs: Long,
    mediaQueue: MediaQueuePayload,
    mediaBrowseResult: MediaBrowseResultPayload?,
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
    onSkipToQueueItem: (Long) -> Unit,
    onSearchAndPlay: (String, String) -> Unit,
    onBrowseMedia: (String, String) -> Unit,
    onPlayMediaId: (String, String) -> Unit,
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
    val haptics = LocalHapticFeedback.current
    var displayPosMs by remember { mutableLongStateOf(mediaState.positionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var volumeSlider by remember(mediaState.volume) { mutableFloatStateOf(mediaState.volume.toFloat()) }
    var isAdjustingVolume by remember { mutableStateOf(false) }
    var showAddAppDialog by remember { mutableStateOf(false) }

    var libTab by remember { mutableStateOf(LibraryTab.SONGS) }
    var songQuery by remember { mutableStateOf("") }
    var selectedPlaylist by remember { mutableStateOf<LbPlaylistItem?>(null) }
    var libraryExpanded by remember(lbSongsTotal) { mutableStateOf(lbSongsTotal > 0) }
    var queueExpanded by remember(mediaQueue.items.isNotEmpty()) { mutableStateOf(mediaQueue.items.isNotEmpty()) }
    var searchPlayQuery by remember { mutableStateOf("") }
    var browseStack by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(isConnected, libTab) {
        if (!isConnected) return@LaunchedEffect
        if (libTab == LibraryTab.SONGS) {
            onLbLoadSongs(songQuery)
        } else {
            onLbLoadPlaylists()
        }
    }

    LaunchedEffect(songQuery) {
        if (isConnected && libraryExpanded && libTab == LibraryTab.SONGS) {
            delay(300L)
            onLbLoadSongs(songQuery)
        }
    }

    LaunchedEffect(mediaState.positionMs, mediaState.isPlaying, mediaAnchorElapsedMs, mediaState.durationMs) {
        val dur = mediaState.durationMs.coerceAtLeast(0L)
        if (!isSeeking) {
            displayPosMs = if (dur > 0L) mediaState.positionMs.coerceIn(0L, dur) else mediaState.positionMs.coerceAtLeast(0L)
        }
        if (mediaState.isPlaying && dur > 0L && mediaAnchorElapsedMs > 0L) {
            while (true) {
                delay(250L)
                if (!isSeeking) {
                    val elapsed = (SystemClock.elapsedRealtime() - mediaAnchorElapsedMs).coerceAtLeast(0L)
                    displayPosMs = (mediaState.positionMs + elapsed).coerceIn(0L, dur)
                }
            }
        }
    }

    val durationMs = mediaState.durationMs.coerceAtLeast(0L)
    val effectiveFraction = if (isSeeking) {
        seekFraction
    } else if (durationMs > 0L) {
        (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val artImage = remember(mediaArtBitmap) {
        mediaArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Material 3 Expressive Now Playing Card (matches Image 3!)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = GhostColors.SurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header row: source chip + subtle label
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = GhostColors.PrimaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = GhostColors.Primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (mediaState.hasActiveSession) {
                                    mediaState.appName.ifBlank { mediaState.packageName }
                                } else {
                                    "Idle"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = GhostColors.OnPrimaryContainer
                            )
                        }
                    }
                    Text(
                        text = if (mediaState.isPlaying) "Host Media Session" else "Paused",
                        style = MaterialTheme.typography.labelSmall,
                        color = GhostColors.TextSecondary
                    )
                }

                // Large rounded Album Art cover
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = GhostColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    Crossfade(targetState = artImage, label = "albumArt") { img ->
                        if (img != null) {
                            Image(
                                bitmap = img,
                                contentDescription = "Album art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                GhostColors.Primary.copy(alpha = 0.72f),
                                                GhostColors.Secondary.copy(alpha = 0.55f),
                                                GhostColors.PrimaryContainer
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Left-aligned Title/Artist + Favorite Heart
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mediaState.title.ifBlank { "Pick a song below" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (mediaState.artist.isNotBlank() || mediaState.album.isNotBlank()) {
                            Text(
                                text = listOf(mediaState.artist, mediaState.album)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (lbSongsTotal > 0 || lbStatus.hasSong) {
                        IconButton(onClick = { onLbControl("TOGGLE_FAVORITE") }) {
                            Icon(
                                imageVector = if (lbStatus.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (lbStatus.isFavorite) GhostColors.Danger else GhostColors.TextSecondary
                            )
                        }
                    }
                }

                // Seekbar + timestamps
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GhostSlider(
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
                        activeColor = GhostColors.Primary,
                        trackColor = GhostColors.SurfaceElevated
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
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
                }

                // Expressive Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onLbControl("TOGGLE_SHUFFLE") }) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (lbStatus.shuffle) GhostColors.Primary else GhostColors.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMediaAction(MediaAction.PREVIOUS)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = GhostColors.TextPrimary, modifier = Modifier.size(30.dp))
                    }
                    FilledIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMediaAction(MediaAction.PLAY_PAUSE)
                        },
                        modifier = Modifier.size(66.dp),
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
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMediaAction(MediaAction.NEXT)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = GhostColors.TextPrimary, modifier = Modifier.size(30.dp))
                    }
                    IconButton(onClick = { onLbControl("CYCLE_REPEAT") }) {
                        Icon(
                            imageVector = if (lbStatus.repeatMode == "ONE") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (lbStatus.repeatMode != "OFF") GhostColors.Primary else GhostColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Expressive Pill Media Volume
        val maxVol = mediaState.maxVolume.coerceAtLeast(1)
        val shownVol = if (isAdjustingVolume) volumeSlider else mediaState.volume.toFloat()
        val volPct = ((shownVol / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        ExpressivePillSlider(
            label = "Media Volume",
            icon = Icons.Rounded.VolumeUp,
            value = shownVol.coerceIn(0f, maxVol.toFloat()),
            valueRange = 0f..maxVol.toFloat(),
            valueLabel = "$volPct%",
            enabled = isConnected,
            onValueChange = {
                isAdjustingVolume = true
                volumeSlider = it
            },
            onValueChangeFinished = {
                isAdjustingVolume = false
                onSetVolume(volumeSlider.roundToInt())
            }
        )

        // Up Next • Host Queue + Search & Play + Safe Browse (Metrolist untouched functionally!)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .clickable { queueExpanded = !queueExpanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Up Next • ${mediaState.appName.ifBlank { "Host Queue" }}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (queueExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = GhostColors.TextSecondary
                )
            }

            AnimatedVisibility(visible = queueExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchPlayQuery,
                            onValueChange = { searchPlayQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            placeholder = { Text("Search & play song...") },
                            singleLine = true,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                if (searchPlayQuery.isNotBlank()) {
                                    onSearchAndPlay(searchPlayQuery.trim(), mediaState.packageName)
                                }
                            },
                            enabled = isConnected && searchPlayQuery.isNotBlank(),
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = GhostColors.Primary,
                                contentColor = GhostColors.OnPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Search & Play")
                        }
                    }

                    if (mediaQueue.items.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            mediaQueue.items.take(30).forEach { qi ->
                                val isCurrent = qi.queueId == mediaQueue.activeQueueItemId
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isCurrent) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable(enabled = isConnected) { onSkipToQueueItem(qi.queueId) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isCurrent) GhostColors.Primary else GhostColors.SurfaceElevated
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isCurrent) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = if (isCurrent) GhostColors.OnPrimary else GhostColors.Primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = qi.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isCurrent) GhostColors.OnPrimaryContainer else GhostColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (qi.artist.isNotBlank()) {
                                                Text(
                                                    text = qi.artist,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = GhostColors.TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                browseStack = emptyList()
                                onBrowseMedia(mediaState.packageName, "")
                            },
                            shape = RoundedCornerShape(50),
                            label = { Text("Browse ${mediaState.appName.ifBlank { "Metrolist" }}") }
                        )
                        if (browseStack.isNotEmpty()) {
                            TextButton(onClick = {
                                val prev = browseStack.dropLast(1)
                                browseStack = prev
                                onBrowseMedia(mediaState.packageName, prev.lastOrNull().orEmpty())
                            }) {
                                Text("← Back")
                            }
                        }
                    }

                    mediaBrowseResult?.let { br ->
                        if (!br.available && br.message.isNotBlank()) {
                            Text(br.message, style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                        } else if (br.items.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                br.items.take(25).forEach { bi ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = GhostColors.SurfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable(enabled = isConnected) {
                                                if (bi.browsable) {
                                                    browseStack = browseStack + bi.mediaId
                                                    onBrowseMedia(br.packageName, bi.mediaId)
                                                } else if (bi.playable) {
                                                    onPlayMediaId(br.packageName, bi.mediaId)
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (bi.browsable) Icons.Rounded.Folder else Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = if (bi.browsable) GhostColors.Primary else GhostColors.Secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(bi.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = GhostColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (bi.subtitle.isNotBlank()) {
                                                    Text(bi.subtitle, style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible LiteBeat Library Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = GhostColors.SurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { libraryExpanded = !libraryExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LiteBeat Library", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                        Text(
                            if (lbSongsTotal > 0) "$lbSongsTotal songs • Screen-Off ready" else "Tap to expand or install LiteBeat",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            if (libTab == LibraryTab.SONGS) onLbLoadSongs(songQuery) else onLbLoadPlaylists()
                        },
                        enabled = isConnected,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Library", tint = GhostColors.Primary, modifier = Modifier.size(18.dp))
                    }
                    Icon(
                        imageVector = if (libraryExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = GhostColors.TextSecondary
                    )
                }

                AnimatedVisibility(visible = libraryExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LibraryTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = libTab == tab,
                                    onClick = {
                                        selectedPlaylist = null
                                        libTab = tab
                                    },
                                    shape = RoundedCornerShape(50),
                                    label = { Text(tab.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = GhostColors.PrimaryContainer,
                                        selectedLabelColor = GhostColors.OnPrimaryContainer
                                    )
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            FilterChip(
                                selected = false,
                                onClick = { onLbPlayPlaylist(0L, true) },
                                shape = RoundedCornerShape(50),
                                label = { Text("Shuffle") }
                            )
                        }

                        if (libTab == LibraryTab.SONGS) {
                            OutlinedTextField(
                                value = songQuery,
                                onValueChange = { songQuery = it },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                placeholder = { Text("Search song / artist...") },
                                singleLine = true,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (lbSongs.isEmpty()) {
                                Text(
                                    if (!isConnected) "Connect to Redmi Host to browse LiteBeat songs." else "No songs returned yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GhostColors.TextSecondary
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    lbSongs.take(45).forEach { song ->
                                        LbSongRow(song = song, onClick = { onLbPlaySong(song.id, 0L, null) })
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
                                                shape = RoundedCornerShape(16.dp),
                                                color = GhostColors.Surface,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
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
                                        LbSongRow(song = song, onClick = { onLbPlaySong(song.id, activePl.id, null) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Launch on Redmi
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = GhostColors.SurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Quick Launch", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GhostColors.TextPrimary)
                        Text("Tap to open • Long-press to remove", style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                    }
                    Spacer(Modifier.width(12.dp))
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
                            shape = RoundedCornerShape(50),
                            color = GhostColors.Surface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .combinedClickable(
                                    onClick = { onLaunchApp(appEntry.packageName) },
                                    onLongClick = { onRemoveQuickApp(appEntry.packageName) }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Apps, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(appEntry.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = GhostColors.TextPrimary)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = GhostColors.PrimaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .combinedClickable(onClick = { showAddAppDialog = true })
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add App", tint = GhostColors.OnPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = GhostColors.OnPrimaryContainer)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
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
        shape = RoundedCornerShape(16.dp),
        color = GhostColors.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GhostColors.Primary, modifier = Modifier.size(20.dp))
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
