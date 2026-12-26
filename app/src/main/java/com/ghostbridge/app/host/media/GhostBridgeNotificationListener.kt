package com.ghostbridge.app.host.media

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.data.model.AlertSourceType
import com.ghostbridge.app.data.model.MirroredNotifAction
import com.ghostbridge.app.host.alerts.HostAlertBus
import com.ghostbridge.app.host.alerts.OtpExtractor
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GhostBridgeNotificationListener : NotificationListenerService() {

    private val ignoredPackages = setOf(
        "android",
        "com.android.systemui",
        "com.ghostbridge.app",
        "com.miui.securitycenter",
        "com.miui.powerkeeper"
    )

    private val iconBase64Cache = ConcurrentHashMap<String, String>()
    private val sentIconPackages = ConcurrentHashMap.newKeySet<String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        DiagnosticLog.info(TAG, "Connected; observing media & 1:1 notifications")
        MediaSessionRepository.start(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        actionStore.clear()
        DiagnosticLog.info(TAG, "Disconnected")
        MediaSessionRepository.stop()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg in ignoredPackages || pkg == packageName) return

        val notif = sbn.notification ?: return
        val flags = notif.flags
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        // Extract album art fallback from MediaStyle notifications (fixes Metrolist & async art players!),
        // then skip mirroring it as a regular alert since Samsung renders a live MediaStyle notification.
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            extractMediaArtBitmap(notif, extras)?.let { bmp ->
                MediaSessionRepository.onMediaNotificationIcon(pkg, bmp)
            }
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val body = extractFullBody(extras)
        if (title.isEmpty() && body.isEmpty()) return

        val appName = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)

        // Capture real Notification.Action buttons (Reply / Mark as Read / etc.)
        val rawActions = notif.actions?.filterNotNull().orEmpty()
        val mirroredActions = mutableListOf<MirroredNotifAction>()
        if (rawActions.isNotEmpty()) {
            actionStore[sbn.key] = rawActions
            rawActions.forEachIndexed { idx, act ->
                val actTitle = act.title?.toString()?.trim().orEmpty()
                if (actTitle.isNotEmpty() && act.actionIntent != null && idx < 3) {
                    val hasReply = !act.remoteInputs.isNullOrEmpty()
                    mirroredActions.add(MirroredNotifAction(index = idx, title = actTitle, hasRemoteInput = hasReply))
                }
            }
        } else {
            actionStore.remove(sbn.key)
        }

        // Include small 48x48 PNG app icon once per package per BT connection
        val iconB64 = if (sentIconPackages.add(pkg)) {
            getOrEncodeAppIcon(pkg)
        } else {
            null
        }

        val otp = OtpExtractor.extract("$title $body")
        HostAlertBus.emit(
            AlertEventPayload(
                id = UUID.randomUUID().toString(),
                sourceType = AlertSourceType.NOTIFICATION,
                appName = appName,
                packageName = pkg,
                sender = appName,
                title = title.ifEmpty { appName },
                body = body,
                subText = subText,
                notifKey = sbn.key,
                otpCode = otp,
                iconBase64 = iconB64,
                actions = mirroredActions,
                timestampMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        actionStore.remove(sbn.key)
        if (sbn.packageName != packageName) {
            HostAlertBus.emitDismissed(sbn.key)
        }
    }

    fun dismissRemote(notifKey: String) {
        if (notifKey.isBlank()) return
        actionStore.remove(notifKey)
        runCatching { cancelNotification(notifKey) }
    }

    fun triggerAction(notifKey: String, actionIndex: Int, replyText: String?): Pair<Boolean, String> {
        val actions = actionStore[notifKey] ?: return false to "Notification action expired"
        val act = actions.getOrNull(actionIndex) ?: return false to "Action not found"
        val pi = act.actionIntent ?: return false to "Action unavailable"
        return runCatching {
            if (!replyText.isNullOrBlank() && !act.remoteInputs.isNullOrEmpty()) {
                val fillIn = Intent()
                val bundle = Bundle()
                for (ri in act.remoteInputs) {
                    bundle.putCharSequence(ri.resultKey, replyText)
                }
                RemoteInput.addResultsToIntent(act.remoteInputs, fillIn, bundle)
                pi.send(this, 0, fillIn)
                true to "Reply sent"
            } else {
                pi.send()
                true to "Action executed"
            }
        }.getOrElse {
            DiagnosticLog.error(TAG, "Action trigger failed", it)
            false to (it.message ?: "Action failed")
        }
    }

    fun resetSentIconCache() {
        sentIconPackages.clear()
    }

    private fun extractFullBody(extras: Bundle): String {
        // Support MessagingStyle (WhatsApp, Telegram, Messages) chat lines cleanly!
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val lines = messages.takeLast(5).mapNotNull { item ->
                val b = item as? Bundle ?: return@mapNotNull null
                val sender = b.getCharSequence("sender")?.toString()?.trim().orEmpty()
                val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
                when {
                    text.isEmpty() -> null
                    sender.isNotEmpty() -> "$sender: $text"
                    else -> text
                }
            }
            if (lines.isNotEmpty()) return lines.joinToString("\n")
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        if (bigText.isNotEmpty()) return bigText
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!textLines.isNullOrEmpty()) {
            return textLines.takeLast(5).joinToString("\n") { it?.toString().orEmpty() }.trim()
        }
        return extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
    }

    private fun extractMediaArtBitmap(notif: Notification, extras: Bundle): Bitmap? {
        return runCatching {
            val largeIcon = notif.getLargeIcon()
            if (largeIcon != null) {
                val drawable = largeIcon.loadDrawable(this)
                if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                    return@runCatching drawable.bitmap
                }
                if (drawable != null) {
                    val w = drawable.intrinsicWidth.coerceIn(64, 256)
                    val h = drawable.intrinsicHeight.coerceIn(64, 256)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, w, h)
                    drawable.draw(canvas)
                    return@runCatching bmp
                }
            }
            @Suppress("DEPRECATION")
            val big = extras.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON_BIG)
            if (big != null && !big.isRecycled) return@runCatching big
            @Suppress("DEPRECATION")
            val small = extras.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
            if (small != null && !small.isRecycled) return@runCatching small
            null
        }.getOrNull()
    }

    private fun getOrEncodeAppIcon(pkg: String): String? {
        iconBase64Cache[pkg]?.let { return it }
        return runCatching {
            val drawable: Drawable = packageManager.getApplicationIcon(pkg)
            val size = 48
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            if (b64.length < 8_192) {
                iconBase64Cache[pkg] = b64
                b64
            } else null
        }.getOrNull()
    }

    companion object {
        private const val TAG = "NotifListener"

        @Volatile
        var instance: GhostBridgeNotificationListener? = null
            private set

        private val actionStore = ConcurrentHashMap<String, List<Notification.Action>>()
    }
}
