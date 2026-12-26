package com.ghostbridge.app.data.bluetooth

import android.bluetooth.BluetoothSocket
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.PeekBinaryFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

sealed class TransportEvent {
    data class Json(val envelope: BridgeEnvelope) : TransportEvent()
    data class PeekFrame(val frame: PeekBinaryFrame) : TransportEvent()
    data object PeekAck : TransportEvent()
}

/**
 * Dual-mode RFCOMM framing transport:
 * - JSON control lines (`{...}\n`) stay 100% compatible with existing protocol messages.
 * - Binary Peek frames (`0x02` + 13-byte header + raw WebP/JPEG bytes) eliminate Base64 (+33% faster!).
 * - Binary Peek ACK (`0x03`) provides 1-byte zero-overhead backpressure flow control.
 */
class JsonLineTransport(private val socket: BluetoothSocket) : Closeable {
    private val writeMutex = Mutex()
    private val input = DataInputStream(BufferedInputStream(socket.inputStream, 64 * 1024))
    private val output: OutputStream = socket.outputStream
    private val lineBuffer = ByteArrayOutputStream(2048)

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

    suspend fun sendBinaryPeekFrame(frame: PeekBinaryFrame): Boolean = withContext(Dispatchers.IO) {
        if (closed) return@withContext false
        val payload = if (frame.unchanged) EMPTY_BYTES else frame.imageBytes
        if (payload.size > MAX_BINARY_FRAME_BYTES) return@withContext false

        val header = ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN).apply {
            put(MAGIC_PEEK_FRAME)
            put(if (frame.unchanged) 1.toByte() else 0.toByte())
            putShort(frame.screenWidth.coerceIn(0, 65535).toShort())
            putShort(frame.screenHeight.coerceIn(0, 65535).toShort())
            putInt(frame.captureMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
            putInt(payload.size)
        }.array()

        writeMutex.withLock {
            if (closed) return@withLock false
            runCatching {
                output.write(header)
                if (payload.isNotEmpty()) output.write(payload)
                output.flush()
                true
            }.getOrDefault(false)
        }
    }

    suspend fun sendPeekAck(): Boolean = withContext(Dispatchers.IO) {
        if (closed) return@withContext false
        writeMutex.withLock {
            if (closed) return@withLock false
            runCatching {
                output.write(MAGIC_PEEK_ACK.toInt())
                output.flush()
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Reads the next JSON envelope, raw binary Peek frame, or Peek ACK.
     * Returns null on EOF or socket close.
     */
    suspend fun readNextEvent(): TransportEvent? = withContext(Dispatchers.IO) {
        while (!closed) {
            val first = input.read()
            if (first < 0) return@withContext null

            when (first.toByte()) {
                '\n'.code.toByte(), '\r'.code.toByte() -> continue

                MAGIC_PEEK_ACK -> return@withContext TransportEvent.PeekAck

                MAGIC_PEEK_FRAME -> {
                    val flags = input.readUnsignedByte()
                    val width = input.readUnsignedShort()
                    val height = input.readUnsignedShort()
                    val captureMs = input.readInt().toLong().coerceAtLeast(0L)
                    val len = input.readInt()
                    if (len < 0 || len > MAX_BINARY_FRAME_BYTES) return@withContext null
                    val data = if (len > 0) ByteArray(len).also { input.readFully(it) } else EMPTY_BYTES
                    val unchanged = (flags and 1) != 0
                    return@withContext TransportEvent.PeekFrame(
                        PeekBinaryFrame(
                            imageBytes = data,
                            screenWidth = width.coerceAtLeast(1),
                            screenHeight = height.coerceAtLeast(1),
                            sizeBytes = data.size,
                            captureMs = captureMs,
                            unchanged = unchanged
                        )
                    )
                }

                else -> {
                    lineBuffer.reset()
                    lineBuffer.write(first)
                    while (!closed) {
                        val b = input.read()
                        if (b < 0) return@withContext null
                        if (b == '\n'.code) break
                        if (b != '\r'.code) lineBuffer.write(b)
                    }
                    val line = lineBuffer.toString(Charsets.UTF_8.name())
                    if (line.isBlank()) continue
                    val decoded = runCatching { BridgeJson.decodeLine(line) }.getOrNull()
                    if (decoded != null) {
                        return@withContext TransportEvent.Json(decoded)
                    }
                }
            }
        }
        null
    }

    override fun close() {
        closed = true
        runCatching { input.close() }
        runCatching { output.close() }
        runCatching { socket.close() }
    }

    companion object {
        private const val MAGIC_PEEK_FRAME: Byte = 0x02
        private const val MAGIC_PEEK_ACK: Byte = 0x03
        private const val MAX_BINARY_FRAME_BYTES = 512 * 1024
        private val EMPTY_BYTES = ByteArray(0)
    }
}
