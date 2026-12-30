package com.ghostbridge.app.host.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.view.KeyEvent
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.MediaAction
import com.ghostbridge.app.data.model.MediaArtPayload
import com.ghostbridge.app.data.model.MediaQueueItem
import com.ghostbridge.app.data.model.MediaQueuePayload
import com.ghostbridge.app.data.model.MediaState
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

object MediaSessionRepository {
    private const val TAG = "Media"

    private val _mediaState = MutableStateFlow(MediaState())
    val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

    private val _albumArt = MutableStateFlow<MediaArtPayload?>(null)
    val albumArt: StateFlow<MediaArtPayload?> = _albumArt.asStateFlow()

    private val _queue = MutableStateFlow(MediaQueuePayload())
    val queue: StateFlow<MediaQueuePayload> = _queue.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val notifIconByPkg = ConcurrentHashMap<String, Bitmap>()
    private val notifArtHashByPkg = ConcurrentHashMap<String, Int>()

    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var listenerRegistered = false

    private var lastTrackKey: String = ""
    private var lastArtSourceSignature: Int = 0
    private var lastArtHashSent: String = ""
    private var retryToken: Int = 0

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        updateActiveController(list.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushCurrentState()
            pushQueueState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushCurrentState()
        }

        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
            pushQueueState(queue)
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
        mainHandler.removeCallbacksAndMessages(null)
        runCatching {
            if (listenerRegistered) {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            }
        }
        listenerRegistered = false
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
    }

    /**
     * Captures album art attached to a player's MediaStyle notification largeIcon as a rock-solid
     * fallback (fixes Metrolist, YouTube Music, and other players that omit METADATA_KEY_ALBUM_ART
     * or load cover art asynchronously!).
     */
    fun onMediaNotificationIcon(packageName: String, bitmap: Bitmap) {
        val scaled = scaleDownCopy(bitmap, maxPx = 224) ?: return
        val sig = quickBitmapSignature(scaled)
        val prevSig = notifArtHashByPkg[packageName]
        if (prevSig == sig && notifIconByPkg[packageName]?.isRecycled == false) {
            scaled.recycle()
            return
        }
        notifArtHashByPkg[packageName] = sig
        notifIconByPkg[packageName] = scaled
        if (activeController?.packageName == packageName) {
            mainHandler.post { pushCurrentState() }
        }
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
        lastArtSourceSignature = 0
        lastArtHashSent = ""
        mainHandler.post { pushCurrentState() }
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
        pushQueueState()
    }

    fun getActivePackageName(): String = activeController?.packageName.orEmpty()

    fun refreshQueue() {
        pushQueueState()
    }

    private fun pushQueueState(overrideQueue: List<MediaSession.QueueItem>? = null) {
        val ctrl = activeController
        if (ctrl == null) {
            _queue.value = MediaQueuePayload()
            return
        }
        val rawQueue = overrideQueue ?: runCatching { ctrl.queue }.getOrNull().orEmpty()
        val activeId = runCatching { ctrl.playbackState?.activeQueueItemId ?: -1L }.getOrDefault(-1L)
        val items = rawQueue.take(50).mapNotNull { qi ->
            val desc = qi.description ?: return@mapNotNull null
            val title = desc.title?.toString()?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            MediaQueueItem(
                queueId = qi.queueId,
                title = title,
                artist = desc.subtitle?.toString()?.trim().orEmpty()
            )
        }
        _queue.value = MediaQueuePayload(
            packageName = ctrl.packageName.orEmpty(),
            activeQueueItemId = activeId,
            items = items
        )
    }

    fun skipToQueueItem(queueId: Long): Pair<Boolean, String> {
        val ctrl = activeController ?: return false to "No active media player"
        return runCatching {
            ctrl.transportControls.skipToQueueItem(queueId)
            true to "Skipped to song"
        }.getOrElse {
            false to (it.message ?: "Skip to queue item failed")
        }
    }

    fun searchAndPlay(query: String, targetPackage: String = ""): Pair<Boolean, String> {
        val q = query.trim()
        if (q.isEmpty()) return false to "Empty search query"
        refreshSessions()
        val ctrl = activeController
        if (ctrl != null && (targetPackage.isBlank() || ctrl.packageName == targetPackage)) {
            val ok = runCatching {
                ctrl.transportControls.playFromSearch(q, Bundle())
                true
            }.getOrDefault(false)
            if (ok) {
                DiagnosticLog.info(TAG, "Sent playFromSearch('$q') to ${ctrl.packageName}")
                return true to "Searching '$q'..."
            }
        }
        val ctx = appContext ?: return false to "Context unavailable"
        val pkg = targetPackage.ifBlank { ctrl?.packageName.orEmpty() }
        return runCatching {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(android.app.SearchManager.QUERY, q)
                if (pkg.isNotBlank()) setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true to "Sent search intent '$q'"
        }.getOrElse {
            false to "Player didn't accept remote search"
        }
    }

    fun onVolumeChanged() {
        pushCurrentState()
    }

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
            val speed = pb.playbackSpeed.takeIf { it > 0f } ?: 1f
            (basePos + (delta * speed).toLong()).coerceAtLeast(0L)
        } else {
            basePos
        }
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        val trackKey = "$pkg|$title|$artist|$album"
        if (trackKey != lastTrackKey) {
            lastTrackKey = trackKey
            lastArtSourceSignature = 0
            lastArtHashSent = ""
            // Schedule async retries because Metrolist / Spotify often deliver cover art 200-1400ms later!
            val myToken = ++retryToken
            mainHandler.postDelayed({ if (retryToken == myToken) pushCurrentState() }, 650L)
            mainHandler.postDelayed({ if (retryToken == myToken) pushCurrentState() }, 1600L)
        }

        // Prefer MediaMetadata bitmaps, falling back to MediaStyle notification largeIcon!
        val metaBmp = runCatching {
            meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()
        val chosenBmp = metaBmp ?: notifIconByPkg[pkg]?.takeIf { !it.isRecycled }

        var artHash = ""
        if (chosenBmp != null) {
            val sourceSig = (trackKey.hashCode() * 31) + quickBitmapSignature(chosenBmp)
            if (sourceSig != lastArtSourceSignature || lastArtHashSent.isEmpty()) {
                val encoded = encodeThumbnailAdaptive(chosenBmp, maxPx = 224)
                if (encoded != null) {
                    val computedHash = "${trackKey.hashCode().toUInt().toString(16)}_${encoded.first}"
                    lastArtSourceSignature = sourceSig
                    lastArtHashSent = computedHash
                    artHash = computedHash
                    _albumArt.value = MediaArtPayload(hash = computedHash, base64Jpeg = encoded.second)
                }
            } else {
                artHash = lastArtHashSent
            }
        } else {
            artHash = ""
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

    private fun scaleDownCopy(source: Bitmap, maxPx: Int): Bitmap? {
        return runCatching {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
            val scale = minOf(maxPx.toFloat() / source.width, maxPx.toFloat() / source.height, 1f)
            val tw = (source.width * scale).toInt().coerceAtLeast(1)
            val th = (source.height * scale).toInt().coerceAtLeast(1)
            if (scale < 1f) {
                Bitmap.createScaledBitmap(source, tw, th, true)
            } else {
                source.copy(Bitmap.Config.ARGB_8888, false)
            }
        }.getOrNull()
    }

    private fun quickBitmapSignature(bmp: Bitmap): Int {
        return runCatching {
            val w = bmp.width
            val h = bmp.height
            var hash = w * 31 + h
            val xs = intArrayOf(w / 5, w / 2, (w * 4) / 5)
            val ys = intArrayOf(h / 5, h / 2, (h * 4) / 5)
            for (y in ys) {
                for (x in xs) {
                    val sx = x.coerceIn(0, (w - 1).coerceAtLeast(0))
                    val sy = y.coerceIn(0, (h - 1).coerceAtLeast(0))
                    hash = hash * 31 + bmp.getPixel(sx, sy)
                }
            }
            hash
        }.getOrDefault(0)
    }

    /**
     * Adaptive WebP/JPEG thumbnail encoder guaranteed to fit inside Bluetooth RFCOMM packets (<= 32 KB).
     * Returns (byteSize, base64).
     */
    private fun encodeThumbnailAdaptive(source: Bitmap, maxPx: Int): Pair<Int, String>? {
        return runCatching {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
            val scale = minOf(maxPx.toFloat() / source.width, maxPx.toFloat() / source.height, 1f)
            val targetW = (source.width * scale).toInt().coerceAtLeast(1)
            val targetH = (source.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(source, targetW, targetH, true) else source

            val webpFmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }

            val attempts = listOf(
                webpFmt to 78,
                webpFmt to 58,
                webpFmt to 40,
                Bitmap.CompressFormat.JPEG to 65,
                Bitmap.CompressFormat.JPEG to 45
            )
            var result: Pair<Int, String>? = null
            for ((fmt, q) in attempts) {
                val baos = ByteArrayOutputStream(8 * 1024)
                scaled.compress(fmt, q, baos)
                val bytes = baos.toByteArray()
                if (bytes.isNotEmpty() && bytes.size <= 32 * 1024) {
                    result = bytes.size to Base64.encodeToString(bytes, Base64.NO_WRAP)
                    break
                }
            }
            if (scaled !== source) scaled.recycle()
            result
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
