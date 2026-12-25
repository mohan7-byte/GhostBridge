package com.ghostbridge.app.host.media

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MediaSessionRepository {
    private const val TAG = "Media"

    private val _mediaState = MutableStateFlow(MediaState())
    val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var listenerRegistered = false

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

    fun dispatch(action: MediaAction): Pair<Boolean, String> {
        refreshSessions()
        val ctrl = activeController ?: return false to "No active media player"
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
            false to (it.message ?: "Media control failed")
        }
    }

    fun seekTo(positionMs: Long): Pair<Boolean, String> {
        val ctrl = activeController ?: return false to "No active media player"
        return runCatching {
            ctrl.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            true to "Seeked to ${positionMs / 1000}s"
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

        val isPlaying = pb?.state == PlaybackState.STATE_PLAYING
        val basePos = pb?.position?.coerceAtLeast(0L) ?: 0L
        val computedPos = if (isPlaying && pb != null && pb.lastPositionUpdateTime > 0L) {
            val delta = (SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime).coerceAtLeast(0L)
            (basePos + (delta * pb.playbackSpeed).toLong()).coerceAtLeast(0L)
        } else {
            basePos
        }
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        _mediaState.value = MediaState(
            hasActiveSession = true,
            packageName = pkg,
            appName = appLabel,
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: "Unknown Track",
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: "",
            album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            isPlaying = isPlaying,
            durationMs = duration,
            positionMs = if (duration > 0L) computedPos.coerceAtMost(duration) else computedPos,
            positionUpdatedAtMs = System.currentTimeMillis(),
            volume = volume,
            maxVolume = maxVolume
        )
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
