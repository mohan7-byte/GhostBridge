package com.ghostbridge.app.controller

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaArtPayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.ui.permissions.PermissionHelper

/**
 * Displays a real Android MediaStyle notification in Samsung's notification shade & lockscreen
 * mirrored 1:1 from Redmi's active MediaSession with:
 * - Reliable Album Art (small LRU cache + immediate re-post when async art arrives)
 * - Interactive Seekbar / Timeline (ACTION_SEEK_TO + elapsedRealtime anchor)
 * - Prev / Play-Pause / Next controls
 */
class MediaNotificationController(private val context: Context) {

    private val tag = "MediaNotif"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nm = context.getSystemService(NotificationManager::class.java)

    private var session: MediaSessionCompat? = null
    private val artCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > 4
        }
    }

    private var latestState: MediaState? = null
    private var latestOnAction: ((MediaAction) -> Unit)? = null
    private var latestOnSeek: ((Long) -> Unit)? = null

    init {
        runCatching { createChannel() }
    }

    fun updateArt(art: MediaArtPayload): Bitmap? {
        val bytes = runCatching { Base64.decode(art.base64Jpeg, Base64.NO_WRAP) }.getOrNull() ?: return null
        val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
        mainHandler.post {
            artCache[art.hash] = bmp
            val st = latestState
            val act = latestOnAction
            val sk = latestOnSeek
            if (st != null && st.hasActiveSession && act != null && sk != null &&
                (st.albumArtHash.isEmpty() || st.albumArtHash == art.hash)
            ) {
                renderNotificationOnMain(st, bmp, act, sk)
            }
        }
        return bmp
    }

    fun updateMedia(
        state: MediaState,
        onAction: (MediaAction) -> Unit,
        onSeek: (Long) -> Unit
    ) {
        mainHandler.post {
            latestState = state
            latestOnAction = onAction
            latestOnSeek = onSeek
            val art = if (state.albumArtHash.isNotEmpty()) {
                artCache[state.albumArtHash]?.takeIf { !it.isRecycled }
            } else {
                null
            }
            renderNotificationOnMain(state, art, onAction, onSeek)
        }
    }

    private fun renderNotificationOnMain(
        state: MediaState,
        art: Bitmap?,
        onAction: (MediaAction) -> Unit,
        onSeek: (Long) -> Unit
    ) {
        runCatching {
            if (!PermissionHelper.hasPostNotificationsPermission(context)) return@runCatching
            if (!state.hasActiveSession) {
                cancelInternal()
                return@runCatching
            }

            val ms = ensureSessionOnMain(onAction, onSeek)
            val safeDuration = state.durationMs.coerceAtLeast(0L)
            val safePos = if (safeDuration > 0L) {
                state.positionMs.coerceIn(0L, safeDuration)
            } else {
                state.positionMs.coerceAtLeast(0L)
            }

            ms.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, state.title.ifBlank { "Playing" })
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, state.artist.ifBlank { state.appName })
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, state.album)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, safeDuration)
                    .apply {
                        if (art != null) {
                            putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                            putBitmap(MediaMetadataCompat.METADATA_KEY_ART, art)
                            putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
                        }
                    }
                    .build()
            )
            // ACTION_SEEK_TO + elapsedRealtime anchor is REQUIRED for Samsung/Android 10 timeline seekbar!
            val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                (if (safeDuration > 0L) PlaybackStateCompat.ACTION_SEEK_TO else 0L)

            ms.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(actions)
                    .setState(
                        if (state.isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                        safePos,
                        if (state.isPlaying) 1f else 0f,
                        SystemClock.elapsedRealtime()
                    )
                    .build()
            )
            ms.isActive = true

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val playPauseIcon = if (state.isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            val playPauseLabel = if (state.isPlaying) "Pause" else "Play"

            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setColor(0xFF38BDF8.toInt())
                .setContentTitle(state.title.ifBlank { "Playing" })
                .setContentText(
                    listOf(state.artist, state.appName)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                )
                .setSubText("Redmi")
                .setLargeIcon(art)
                .setContentIntent(openPi)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setOngoing(state.isPlaying)
                .addAction(android.R.drawable.ic_media_previous, "Previous", actionPendingIntent(1, MediaAction.PREVIOUS))
                .addAction(playPauseIcon, playPauseLabel, actionPendingIntent(2, MediaAction.PLAY_PAUSE))
                .addAction(android.R.drawable.ic_media_next, "Next", actionPendingIntent(3, MediaAction.NEXT))
                .setStyle(
                    MediaStyle()
                        .setMediaSession(ms.sessionToken)
                        .setShowActionsInCompactView(0, 1, 2)
                )
                .build()

            nm?.notify(NOTIF_ID, notif)
        }.onFailure {
            DiagnosticLog.error(tag, "Media notification update failed", it)
        }
    }

    fun cancel() {
        mainHandler.post {
            latestState = null
            runCatching { cancelInternal() }
        }
    }

    private fun cancelInternal() {
        nm?.cancel(NOTIF_ID)
        session?.isActive = false
    }

    private fun ensureSessionOnMain(
        onAction: (MediaAction) -> Unit,
        onSeek: (Long) -> Unit
    ): MediaSessionCompat {
        session?.let { return it }
        return MediaSessionCompat(context, "GhostBridgeRemoteMedia").apply {
            setCallback(
                object : MediaSessionCompat.Callback() {
                    override fun onPlay() = (latestOnAction ?: onAction)(MediaAction.PLAY)
                    override fun onPause() = (latestOnAction ?: onAction)(MediaAction.PAUSE)
                    override fun onSkipToNext() = (latestOnAction ?: onAction)(MediaAction.NEXT)
                    override fun onSkipToPrevious() = (latestOnAction ?: onAction)(MediaAction.PREVIOUS)
                    override fun onSeekTo(pos: Long) = (latestOnSeek ?: onSeek)(pos)
                },
                mainHandler
            )
            session = this
        }
    }

    private fun actionPendingIntent(reqCode: Int, action: MediaAction): PendingIntent {
        val intent = Intent(context, MediaNotifActionReceiver::class.java).apply {
            putExtra(MediaNotifActionReceiver.EXTRA_MEDIA_ACTION, action.name)
        }
        return PendingIntent.getBroadcast(
            context,
            NOTIF_ID + reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Redmi Music Mirror",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Live mirrored media player controls from Host phone."
            setShowBadge(false)
        }
        nm?.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "ghostbridge_media_mirror"
        private const val NOTIF_ID = 4001
    }
}
