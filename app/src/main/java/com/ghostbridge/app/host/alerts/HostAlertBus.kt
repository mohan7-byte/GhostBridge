package com.ghostbridge.app.host.alerts

import com.ghostbridge.app.data.model.AlertEventPayload
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object HostAlertBus {
    private val _events = MutableSharedFlow<AlertEventPayload>(extraBufferCapacity = 32)
    val events: SharedFlow<AlertEventPayload> = _events.asSharedFlow()

    private val _dismissedKeys = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val dismissedKeys: SharedFlow<String> = _dismissedKeys.asSharedFlow()

    private val recentKeys = LinkedHashMap<String, Long>()
    private const val DEDUP_WINDOW_MS = 4_000L

    @Synchronized
    fun emit(event: AlertEventPayload) {
        val now = System.currentTimeMillis()
        val iter = recentKeys.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value > DEDUP_WINDOW_MS) iter.remove()
        }

        val dedupKey = if (!event.otpCode.isNullOrBlank()) {
            "otp:${event.otpCode}"
        } else {
            "${event.sourceType}:${event.packageName}:${event.sender}:${event.title}:${event.body.take(80)}"
        }

        val lastSeen = recentKeys[dedupKey]
        if (lastSeen != null && (now - lastSeen) < DEDUP_WINDOW_MS) {
            return
        }
        recentKeys[dedupKey] = now
        _events.tryEmit(event)
    }

    fun emitDismissed(notifKey: String) {
        if (notifKey.isNotBlank()) {
            _dismissedKeys.tryEmit(notifKey)
        }
    }
}
