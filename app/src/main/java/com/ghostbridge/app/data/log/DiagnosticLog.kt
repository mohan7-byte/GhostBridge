package com.ghostbridge.app.data.log

import com.ghostbridge.app.data.model.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticLog {
    private const val MAX_ENTRIES = 160

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun info(tag: String, message: String) {
        append(tag, message, isError = false)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) {
            "$message (${throwable.javaClass.simpleName}: ${throwable.message})"
        } else {
            message
        }
        append(tag, full, isError = true)
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun formatAll(): String {
        val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return _entries.value.joinToString("\n") { entry ->
            val level = if (entry.isError) "E" else "I"
            "${sdf.format(Date(entry.timestampMs))} [$level/${entry.tag}] ${entry.message}"
        }
    }

    private fun append(tag: String, message: String, isError: Boolean) {
        val item = LogEntry(
            timestampMs = System.currentTimeMillis(),
            tag = tag,
            message = message,
            isError = isError
        )
        if (isError) {
            android.util.Log.e("GB/$tag", message)
        } else {
            android.util.Log.i("GB/$tag", message)
        }
        _entries.update { current ->
            val next = ArrayList<LogEntry>(minOf(current.size + 1, MAX_ENTRIES))
            next.add(item)
            val remaining = MAX_ENTRIES - 1
            if (current.size > remaining) {
                next.addAll(current.subList(0, remaining))
            } else {
                next.addAll(current)
            }
            next
        }
    }
}
