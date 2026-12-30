package com.ghostbridge.app.host.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.MediaBrowseItem
import com.ghostbridge.app.data.model.MediaBrowseResultPayload

/**
 * Lightweight, safe probe using standard Android MediaBrowserCompat (Android Auto interface)
 * so players like Metrolist (Media3 MediaLibrarySession) can expose playlists/library items
 * if they allow third-party callers. Never crashes or blocks if restricted.
 */
class HostMediaBrowserClient(private val context: Context) {

    private val tag = "MediaBrowserHost"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var browser: MediaBrowserCompat? = null
    private var connectedPkg: String = ""

    fun browse(
        preferredPackage: String,
        parentId: String,
        onResult: (MediaBrowseResultPayload) -> Unit
    ) {
        val pkg = preferredPackage.ifBlank {
            MediaSessionRepository.getActivePackageName()
        }.ifBlank { "com.metrolist.music" }

        val comp = resolveBrowserComponent(pkg)
        if (comp == null) {
            onResult(
                MediaBrowseResultPayload(
                    packageName = pkg,
                    parentId = parentId,
                    available = false,
                    message = "$pkg doesn't expose a MediaBrowser service"
                )
            )
            return
        }

        mainHandler.post {
            val existing = browser
            if (existing != null && existing.isConnected && connectedPkg == pkg) {
                subscribeAndDeliver(existing, pkg, parentId.ifBlank { existing.root }, onResult)
                return@post
            }
            disconnectInternal()
            var delivered = false
            val connCb = object : MediaBrowserCompat.ConnectionCallback() {
                override fun onConnected() {
                    val b = browser ?: return
                    connectedPkg = pkg
                    val targetParent = parentId.ifBlank { b.root }
                    subscribeAndDeliver(b, pkg, targetParent) { res ->
                        if (!delivered) {
                            delivered = true
                            onResult(res)
                        }
                    }
                }

                override fun onConnectionFailed() {
                    DiagnosticLog.info(tag, "MediaBrowser refused connection for $pkg")
                    if (!delivered) {
                        delivered = true
                        onResult(
                            MediaBrowseResultPayload(
                                packageName = pkg,
                                parentId = parentId,
                                available = false,
                                message = "$pkg blocked external browsing (Queue still works!)"
                            )
                        )
                    }
                }
            }
            runCatching {
                browser = MediaBrowserCompat(context.applicationContext, comp, connCb, null).apply {
                    connect()
                }
            }.onFailure {
                onResult(
                    MediaBrowseResultPayload(
                        packageName = pkg,
                        parentId = parentId,
                        available = false,
                        message = it.message ?: "Browse connect failed"
                    )
                )
            }
        }
    }

    fun playFromMediaId(packageName: String, mediaId: String, onDone: (Boolean, String) -> Unit) {
        mainHandler.post {
            val b = browser
            if (b != null && b.isConnected && (packageName.isBlank() || connectedPkg == packageName)) {
                runCatching {
                    val ctrl = MediaControllerCompat(context.applicationContext, b.sessionToken)
                    ctrl.transportControls.playFromMediaId(mediaId, null)
                    onDone(true, "Playing item")
                }.onFailure {
                    onDone(false, it.message ?: "playFromMediaId failed")
                }
            } else {
                onDone(false, "Browser not connected — open Queue or Search")
            }
        }
    }

    fun disconnect() {
        mainHandler.post { disconnectInternal() }
    }

    private fun disconnectInternal() {
        runCatching { browser?.disconnect() }
        browser = null
        connectedPkg = ""
    }

    private fun subscribeAndDeliver(
        b: MediaBrowserCompat,
        pkg: String,
        parentId: String,
        onResult: (MediaBrowseResultPayload) -> Unit
    ) {
        val cb = object : MediaBrowserCompat.SubscriptionCallback() {
            override fun onChildrenLoaded(pid: String, children: MutableList<MediaBrowserCompat.MediaItem>) {
                runCatching { b.unsubscribe(pid, this) }
                val items = children.take(50).map { mi ->
                    val d = mi.description
                    MediaBrowseItem(
                        mediaId = mi.mediaId.orEmpty(),
                        title = d.title?.toString()?.trim().orEmpty().ifBlank { mi.mediaId.orEmpty() },
                        subtitle = d.subtitle?.toString()?.trim().orEmpty(),
                        browsable = mi.isBrowsable,
                        playable = mi.isPlayable
                    )
                }
                onResult(
                    MediaBrowseResultPayload(
                        packageName = pkg,
                        parentId = pid,
                        available = true,
                        message = "${items.size} items",
                        items = items
                    )
                )
            }

            override fun onError(pid: String) {
                runCatching { b.unsubscribe(pid, this) }
                onResult(
                    MediaBrowseResultPayload(
                        packageName = pkg,
                        parentId = pid,
                        available = false,
                        message = "$pkg blocked folder '$pid' (Android Auto allowlist)"
                    )
                )
            }
        }
        runCatching { b.subscribe(parentId, cb) }.onFailure {
            onResult(
                MediaBrowseResultPayload(
                    packageName = pkg,
                    parentId = parentId,
                    available = false,
                    message = it.message ?: "Subscribe failed"
                )
            )
        }
    }

    private fun resolveBrowserComponent(pkg: String): ComponentName? {
        val pm = context.packageManager
        val intent = Intent("android.media.browse.MediaBrowserService").setPackage(pkg)
        val matches = runCatching { pm.queryIntentServices(intent, 0) }.getOrDefault(emptyList())
        val svc = matches.firstOrNull()?.serviceInfo ?: return null
        return ComponentName(svc.packageName, svc.name)
    }
}
