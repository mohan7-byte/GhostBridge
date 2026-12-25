package com.ghostbridge.app.data.bluetooth

import android.bluetooth.BluetoothSocket
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStream

class JsonLineTransport(private val socket: BluetoothSocket) : Closeable {
    private val writeMutex = Mutex()
    private val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
    private val output: OutputStream = socket.outputStream

    @Volatile
    private var closed = false

    val isConnected: Boolean
        get() = !closed && socket.isConnected

    suspend fun send(envelope: BridgeEnvelope): Boolean = withContext(Dispatchers.IO) {
        if (closed) return@withContext false
        val line = BridgeJson.encodeLine(envelope) + "\n"
        val bytes = line.toByteArray(Charsets.UTF_8)
        writeMutex.withLock {
            if (closed) return@withLock false
            runCatching {
                output.write(bytes)
                output.flush()
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Reads the next valid newline-delimited JSON envelope.
     * Returns null when the stream reaches EOF or the socket closes.
     */
    suspend fun readNext(): BridgeEnvelope? = withContext(Dispatchers.IO) {
        while (!closed) {
            val line = reader.readLine() ?: return@withContext null
            if (line.isBlank()) continue
            val decoded = runCatching { BridgeJson.decodeLine(line) }.getOrNull()
            if (decoded != null) {
                return@withContext decoded
            }
        }
        null
    }

    override fun close() {
        closed = true
        runCatching { reader.close() }
        runCatching { output.close() }
        runCatching { socket.close() }
    }
}
