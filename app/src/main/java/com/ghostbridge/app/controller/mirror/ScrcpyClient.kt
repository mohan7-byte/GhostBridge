package com.ghostbridge.app.controller.mirror

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.view.MotionEvent
import android.view.Surface
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.HotspotMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class MirrorStreamInfo(
    val connected: Boolean = false,
    val controlConnected: Boolean = false,
    val deviceName: String = "",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val stateLabel: String = "Connecting..."
)

class ScrcpyClient(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val tag = "ScrcpyClient"
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _streamInfo = MutableStateFlow(MirrorStreamInfo())
    val streamInfo: StateFlow<MirrorStreamInfo> = _streamInfo.asStateFlow()

    private val running = AtomicBoolean(false)
    private val controlExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var videoSocket: Socket? = null

    @Volatile
    private var controlSocket: Socket? = null

    @Volatile
    private var controlOutput: OutputStream? = null

    @Volatile
    private var mediaCodec: MediaCodec? = null

    @Volatile
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var boundNetwork: Network? = null

    private var streamJob: Job? = null
    private var outputJob: Job? = null
    private var controlDrainJob: Job? = null

    @Volatile
    private var videoWidth = 720

    @Volatile
    private var videoHeight = 1560

    fun start(
        hostIp: String,
        port: Int,
        surface: Surface,
        hotspotMode: HotspotMode,
        ssid: String,
        passphrase: String
    ) {
        stop()
        running.set(true)
        _streamInfo.value = MirrorStreamInfo(stateLabel = "Connecting to Host Wi-Fi...")

        streamJob = scope.launch(Dispatchers.IO) {
            try {
                // Step 1: Acquire Hotspot network if needed
                val targetNetwork = if (hotspotMode == HotspotMode.LOCAL_ONLY && ssid.isNotBlank()) {
                    _streamInfo.value = MirrorStreamInfo(stateLabel = "Approve Wi-Fi prompt for $ssid...")
                    requestLocalOnlyNetwork(ssid, passphrase)
                } else {
                    findWifiNetwork()
                }
                boundNetwork = targetNetwork

                // Step 2: Connect VIDEO socket first
                _streamInfo.value = MirrorStreamInfo(stateLabel = "Connecting video ($hostIp:$port)...")
                val vSock = connectTcpWithRetry(hostIp, port, targetNetwork, maxWaitMs = 20_000L)
                    ?: throw IllegalStateException("Could not reach $hostIp:$port. Connect Wi-Fi to Redmi Hotspot.")
                videoSocket = vSock

                // Step 3: Read dummy byte FIRST so scrcpy-server has strictly accepted video
                // and is now waiting for the control socket!
                val dis = DataInputStream(BufferedInputStream(vSock.getInputStream(), 64 * 1024))
                val dummy = dis.readUnsignedByte()
                if (dummy != 0) {
                    DiagnosticLog.info(tag, "Unexpected dummy byte: $dummy")
                }

                // Step 4: Connect CONTROL socket strictly second
                val cSock = connectTcpWithRetry(hostIp, port, boundNetwork ?: findWifiNetwork(), maxWaitMs = 6_000L)
                var ctrlReady = false
                if (cSock != null) {
                    controlSocket = cSock
                    controlOutput = cSock.getOutputStream()
                    ctrlReady = true
                    controlDrainJob = scope.launch(Dispatchers.IO) {
                        drainControlInput(cSock.getInputStream())
                    }
                    DiagnosticLog.info(tag, "Control socket connected")
                } else {
                    DiagnosticLog.error(tag, "Control socket failed to connect — touch disabled")
                }

                // Step 5: Read device meta (64B) + codec meta (12B)
                val nameBytes = ByteArray(64)
                dis.readFully(nameBytes)
                val deviceName = String(nameBytes, Charsets.UTF_8).trimEnd('\u0000').trim()

                val codecId = dis.readInt()
                val initWidth = dis.readInt()
                val initHeight = dis.readInt()
                videoWidth = initWidth.coerceAtLeast(1)
                videoHeight = initHeight.coerceAtLeast(1)

                DiagnosticLog.info(tag, "Handshake OK: $deviceName codec=0x${codecId.toString(16)} ${videoWidth}x$videoHeight ctrl=$ctrlReady")

                // Step 6: Configure hardware H.264 MediaCodec directly onto SurfaceView
                val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val format = MediaFormat.createVideoFormat(
                    MediaFormat.MIMETYPE_VIDEO_AVC,
                    videoWidth,
                    videoHeight
                ).apply {
                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                }
                codec.configure(format, surface, null, 0)
                codec.start()
                mediaCodec = codec

                _streamInfo.value = MirrorStreamInfo(
                    connected = true,
                    controlConnected = ctrlReady,
                    deviceName = deviceName,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    stateLabel = "Streaming"
                )

                outputJob = scope.launch(Dispatchers.IO) {
                    drainOutputLoop(codec, deviceName)
                }

                var payloadBuf = ByteArray(256 * 1024)
                while (running.get() && isActive) {
                    val ptsAndFlags = dis.readLong()
                    val packetSize = dis.readInt()
                    if (packetSize <= 0 || packetSize > 16 * 1024 * 1024) {
                        throw IllegalStateException("Invalid packet size: $packetSize")
                    }
                    if (payloadBuf.size < packetSize) {
                        payloadBuf = ByteArray(packetSize)
                    }
                    dis.readFully(payloadBuf, 0, packetSize)

                    val isConfig = (ptsAndFlags and FLAG_CONFIG) != 0L
                    val isKeyFrame = (ptsAndFlags and FLAG_KEY_FRAME) != 0L
                    val ptsUs = ptsAndFlags and PTS_MASK

                    queueToDecoder(codec, payloadBuf, packetSize, ptsUs, isConfig, isKeyFrame)
                }
            } catch (e: Throwable) {
                if (running.get()) {
                    DiagnosticLog.error(tag, "Stream error", e)
                    _streamInfo.value = MirrorStreamInfo(
                        connected = false,
                        controlConnected = false,
                        stateLabel = e.message ?: "Stream disconnected"
                    )
                }
            } finally {
                if (running.get()) {
                    cleanupResources()
                }
            }
        }
    }

    private fun drainControlInput(input: InputStream) {
        val buf = ByteArray(4096)
        try {
            while (running.get()) {
                val n = input.read(buf)
                if (n <= 0) break
            }
        } catch (_: Throwable) {
            // Normal close
        } finally {
            if (running.get()) {
                _streamInfo.value = _streamInfo.value.copy(controlConnected = false)
            }
        }
    }

    private fun queueToDecoder(
        codec: MediaCodec,
        data: ByteArray,
        size: Int,
        ptsUs: Long,
        isConfig: Boolean,
        isKeyFrame: Boolean
    ) {
        var offset = 0
        while (running.get() && offset < size) {
            val inIdx = codec.dequeueInputBuffer(10_000L)
            if (inIdx < 0) continue
            val inputBuf = codec.getInputBuffer(inIdx) ?: return
            inputBuf.clear()
            val chunk = minOf(size - offset, inputBuf.remaining())
            inputBuf.put(data, offset, chunk)
            offset += chunk

            var flags = 0
            if (isConfig) flags = flags or MediaCodec.BUFFER_FLAG_CODEC_CONFIG
            if (isKeyFrame && offset >= size) flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
            codec.queueInputBuffer(inIdx, 0, chunk, if (isConfig) 0L else ptsUs, flags)
        }
    }

    private fun drainOutputLoop(codec: MediaCodec, deviceName: String) {
        val info = MediaCodec.BufferInfo()
        while (running.get()) {
            val outIdx = runCatching { codec.dequeueOutputBuffer(info, 15_000L) }.getOrDefault(-1)
            when {
                outIdx >= 0 -> {
                    runCatching { codec.releaseOutputBuffer(outIdx, true) }
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    runCatching {
                        val f = codec.outputFormat
                        // Prefer crop rect so Qualcomm aligned strides (e.g., 1088) never distort touch mapping!
                        val w = if (f.containsKey("crop-left") && f.containsKey("crop-right")) {
                            f.getInteger("crop-right") - f.getInteger("crop-left") + 1
                        } else {
                            f.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        val h = if (f.containsKey("crop-top") && f.containsKey("crop-bottom")) {
                            f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1
                        } else {
                            f.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        if (w > 0 && h > 0) {
                            videoWidth = w
                            videoHeight = h
                            _streamInfo.value = _streamInfo.value.copy(
                                deviceName = deviceName,
                                videoWidth = w,
                                videoHeight = h
                            )
                        }
                    }
                }
            }
        }
    }

    fun sendMotionEvent(event: MotionEvent, viewWidth: Int, viewHeight: Int) {
        if (!running.get() || controlOutput == null) return
        if (viewWidth <= 0 || viewHeight <= 0) return

        val actionMasked = event.actionMasked
        val scAction = when (actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> SC_ACTION_DOWN
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> SC_ACTION_UP
            MotionEvent.ACTION_MOVE -> SC_ACTION_MOVE
            else -> return
        }

        val indices: List<Int> = when (actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL -> (0 until event.pointerCount).toList()
            else -> listOf(event.actionIndex)
        }

        val vw = videoWidth
        val vh = videoHeight

        for (idx in indices) {
            val pointerId = event.getPointerId(idx).toLong()
            val mappedX = ((event.getX(idx) / viewWidth.toFloat()) * vw).toInt().coerceIn(0, (vw - 1).coerceAtLeast(0))
            val mappedY = ((event.getY(idx) / viewHeight.toFloat()) * vh).toInt().coerceIn(0, (vh - 1).coerceAtLeast(0))
            val pressure = if (scAction == SC_ACTION_UP) {
                0
            } else {
                // Ensure non-zero pressure on DOWN/MOVE for panels that report 0
                val p = event.getPressure(idx)
                val effective = if (p <= 0f) 1f else p.coerceIn(0f, 1f)
                (effective * 65535f).toInt().coerceIn(1, 65535)
            }

            // scrcpy v3.1 INJECT_TOUCH_EVENT exact 32-byte big-endian layout
            val buf = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN)
            buf.put(MSG_INJECT_TOUCH_EVENT)
            buf.put(scAction.toByte())
            buf.putLong(pointerId)
            buf.putInt(mappedX)
            buf.putInt(mappedY)
            buf.putShort(vw.toShort())
            buf.putShort(vh.toShort())
            buf.putShort(pressure.toShort())
            buf.putInt(0) // action_button
            buf.putInt(0) // buttons
            sendControlBytes(buf.array())
        }
    }

    fun sendKeycode(keycode: Int) {
        if (!running.get() || controlOutput == null) return
        sendControlBytes(buildKeycodePacket(SC_ACTION_DOWN, keycode))
        sendControlBytes(buildKeycodePacket(SC_ACTION_UP, keycode))
    }

    private fun buildKeycodePacket(action: Int, keycode: Int): ByteArray {
        val buf = ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN)
        buf.put(MSG_INJECT_KEYCODE)
        buf.put(action.toByte())
        buf.putInt(keycode)
        buf.putInt(0)
        buf.putInt(0)
        return buf.array()
    }

    private fun sendControlBytes(bytes: ByteArray) {
        val out = controlOutput ?: return
        controlExecutor.execute {
            val ok = runCatching {
                out.write(bytes)
                out.flush()
                true
            }.getOrDefault(false)
            if (!ok && running.get()) {
                _streamInfo.value = _streamInfo.value.copy(controlConnected = false)
            }
        }
    }

    private suspend fun connectTcpWithRetry(
        hostIp: String,
        port: Int,
        preferredNetwork: Network?,
        maxWaitMs: Long
    ): Socket? {
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (running.get() && System.currentTimeMillis() < deadline) {
            val activeNet = preferredNetwork ?: findWifiNetwork()
            val sock = runCatching {
                val s = if (activeNet != null) {
                    activeNet.socketFactory.createSocket()
                } else {
                    Socket()
                }
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(hostIp, port), 2_200)
                s
            }.getOrNull()
            if (sock != null) return sock
            delay(400L)
        }
        return null
    }

    private suspend fun requestLocalOnlyNetwork(ssid: String, passphrase: String): Network? {
        val manager = cm ?: return null
        val deferred = CompletableDeferred<Network?>()
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .apply {
                if (passphrase.isNotEmpty()) setWpa2Passphrase(passphrase)
            }
            .build()

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!deferred.isCompleted) deferred.complete(network)
            }

            override fun onUnavailable() {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }
        networkCallback = cb
        runCatching { manager.requestNetwork(request, cb) }
            .onFailure { deferred.complete(null) }

        return withTimeoutOrNull(25_000L) { deferred.await() }
    }

    @Suppress("DEPRECATION")
    private fun findWifiNetwork(): Network? {
        val manager = cm ?: return null
        return runCatching {
            manager.allNetworks.firstOrNull { net ->
                manager.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }.getOrNull()
    }

    fun stop() {
        running.set(false)
        streamJob?.cancel()
        streamJob = null
        outputJob?.cancel()
        outputJob = null
        controlDrainJob?.cancel()
        controlDrainJob = null
        cleanupResources()
        _streamInfo.value = MirrorStreamInfo(connected = false, controlConnected = false, stateLabel = "Stopped")
    }

    private fun cleanupResources() {
        controlOutput = null
        runCatching { controlSocket?.close() }
        controlSocket = null
        runCatching { videoSocket?.close() }
        videoSocket = null

        val codec = mediaCodec
        mediaCodec = null
        if (codec != null) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        val cb = networkCallback
        networkCallback = null
        boundNetwork = null
        if (cb != null) {
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        stop()
        controlExecutor.shutdownNow()
    }

    companion object {
        private const val FLAG_CONFIG = 1L shl 63
        private const val FLAG_KEY_FRAME = 1L shl 62
        private const val PTS_MASK = 0x3FFFFFFFFFFFFFFFL

        private const val MSG_INJECT_KEYCODE: Byte = 0
        private const val MSG_INJECT_TOUCH_EVENT: Byte = 2

        private const val SC_ACTION_DOWN = 0
        private const val SC_ACTION_UP = 1
        private const val SC_ACTION_MOVE = 2
    }
}
