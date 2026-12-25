package com.ghostbridge.app.host.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.KeyEvent
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaArtPayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

object MediaSessionRepository {
    private const val TAG = "Media"

    private val _mediaState = MutableStateFlow(MediaState())
    val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

    private val _albumArt = MutableStateFlow<MediaArtPayload?>(null)
    val albumArt: StateFlow<MediaArtPayload?> = _albumArt.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var listenerRegistered = false
    private var lastArtHash: String = ""

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        updateActiveController(list.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushCurrentState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushCurrentState()
        }

        override fun onSessionDestroyed() {
            refreshSessions()
        }
    }

    fun start(context: Context) {
        appContext = context.applicationContext
        val ctx = appContext ?: return
        if (!PermissionHelper.isNotificationListenerEnabled(ctx)) {
            _mediaState.value = buildEmptyState(ctx)
            return
        }
        val mgr = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = mgr
        val component = ComponentName(ctx, GhostBridgeNotificationListener::class.java)
        if (!listenerRegistered) {
            runCatching {
                mgr.addOnActiveSessionsChangedListener(sessionsChangedListener, component, mainHandler)
                listenerRegistered = true
            }.onFailure {
                DiagnosticLog.error(TAG, "Failed to register media session listener", it)
            }
        }
        refreshSessions()
    }

    fun stop() {
        runCatching {
            if (listenerRegistered) {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            }
        }
        listenerRegistered = false
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
    }

    fun refreshSessions() {
        val ctx = appContext ?: return
        if (!PermissionHelper.isNotificationListenerEnabled(ctx)) {
            _mediaState.value = buildEmptyState(ctx)
            return
        }
        val mgr = sessionManager
            ?: (ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager)?.also {
                sessionManager = it
            }
            ?: return
        val component = ComponentName(ctx, GhostBridgeNotificationListener::class.java)
        val sessions = runCatching { mgr.getActiveSessions(component) }.getOrDefault(emptyList())
        updateActiveController(sessions)
    }

    fun resetArtCache() {
        lastArtHash = ""
        _albumArt.value?.let {
            // Re-emit latest art on reconnect
            lastArtHash = it.hash
        }
    }

    private fun updateActiveController(sessions: List<MediaController>) {
        val chosen = sessions.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: sessions.firstOrNull()

        if (chosen?.sessionToken != activeController?.sessionToken) {
            runCatching { activeController?.unregisterCallback(controllerCallback) }
            activeController = chosen
            runCatching { chosen?.registerCallback(controllerCallback, mainHandler) }
        }
        pushCurrentState()
    }

    fun onVolumeChanged() {
        pushCurrentState()
    }

    /**
     * Dispatches media transport control. Returns (handled, message).
     * When no active MediaSession exists yet (cold start), falls back to AudioManager media key
     * dispatch — callers can additionally run Shizuku `input keyevent 126` if desired.
     */
    fun dispatch(action: MediaAction): Pair<Boolean, String> {
        refreshSessions()
        val ctrl = activeController
        if (ctrl != null) {
            return runCatching {
                val isPlaying = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                when (action) {
                    MediaAction.PLAY_PAUSE -> {
                        if (isPlaying) ctrl.transportControls.pause() else ctrl.transportControls.play()
                    }
                    MediaAction.PLAY -> ctrl.transportControls.play()
                    MediaAction.PAUSE -> ctrl.transportControls.pause()
                    MediaAction.NEXT -> ctrl.transportControls.skipToNext()
                    MediaAction.PREVIOUS -> ctrl.transportControls.skipToPrevious()
                }
                true to "Sent ${action.name}"
            }.getOrElse {
                DiagnosticLog.error(TAG, "Media dispatch failed", it)
                dispatchMediaKeyFallback(action)
            }
        }
        return dispatchMediaKeyFallback(action)
    }

    fun mediaKeycodeFor(action: MediaAction): Int = when (action) {
        MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
        MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
        MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
    }

    private fun dispatchMediaKeyFallback(action: MediaAction): Pair<Boolean, String> {
        val ctx = appContext ?: return false to "Media context unavailable"
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val keyCode = mediaKeycodeFor(action)
        return runCatching {
            val now = SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0))
            DiagnosticLog.info(TAG, "Dispatched media key fallback: $keyCode")
            true to "Dispatched $action"
        }.getOrElse {
            false to "No active media player"
        }
    }

    fun seekTo(positionMs: Long): Pair<Boolean, String> {
        val ctrl = activeController ?: return false to "No active media player"
        return runCatching {
            ctrl.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            true to "Seeked"
        }.getOrElse {
            false to (it.message ?: "Seek failed")
        }
    }

    private fun pushCurrentState() {
        val ctx = appContext ?: return
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        val ctrl = activeController
        if (ctrl == null) {
            _mediaState.value = MediaState(
                hasActiveSession = false,
                volume = volume,
                maxVolume = maxVolume
            )
            return
        }

        val meta = ctrl.metadata
        val pb = ctrl.playbackState
        val pkg = ctrl.packageName.orEmpty()
        val appLabel = runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Unknown Track"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val isPlaying = pb?.state == PlaybackState.STATE_PLAYING
        val basePos = pb?.position?.coerceAtLeast(0L) ?: 0L
        val computedPos = if (isPlaying && pb != null && pb.lastPositionUpdateTime > 0L) {
            val delta = (SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime).coerceAtLeast(0L)
            (basePos + (delta * pb.playbackSpeed).toLong()).coerceAtLeast(0L)
        } else {
            basePos
        }
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        // Compress album art thumbnail once per track change
        val trackKey = "$pkg|$title|$artist|$album"
        var artHash = lastArtHash
        if (trackKey != lastArtHash) {
            val bmp = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (bmp != null) {
                val encoded = encodeThumbnail(bmp, maxPx = 192, quality = 70)
                if (encoded != null) {
                    artHash = trackKey.hashCode().toUInt().toString(16)
                    lastArtHash = trackKey
                    _albumArt.value = MediaArtPayload(hash = artHash, base64Jpeg = encoded)
                }
            } else {
                artHash = ""
                lastArtHash = trackKey
                _albumArt.value = null
            }
        } else {
            artHash = _albumArt.value?.hash.orEmpty()
        }

        _mediaState.value = MediaState(
            hasActiveSession = true,
            packageName = pkg,
            appName = appLabel,
            title = title,
            artist = artist,
            album = album,
            isPlaying = isPlaying,
            durationMs = duration,
            positionMs = if (duration > 0L) computedPos.coerceAtMost(duration) else computedPos,
            positionUpdatedAtMs = System.currentTimeMillis(),
            volume = volume,
            maxVolume = maxVolume,
            albumArtHash = artHash
        )
    }

    private fun encodeThumbnail(source: Bitmap, maxPx: Int, quality: Int): String? {
        return runCatching {
            val w = source.width
            val h = source.height
            if (w <= 0 || h <= 0) return null
            val scale = minOf(maxPx.toFloat() / w, maxPx.toFloat() / h, 1f)
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(source, targetW, targetH, true) else source
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val bytes = baos.toByteArray()
            if (bytes.size > 24 * 1024) return null // Guard Bluetooth packet size
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun buildEmptyState(ctx: Context): MediaState {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return MediaState(
            hasActiveSession = false,
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        )
    }
}
