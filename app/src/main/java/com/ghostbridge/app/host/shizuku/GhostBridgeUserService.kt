package com.ghostbridge.app.host.shizuku

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.ImageReader
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process
import android.os.ResultReceiver
import android.util.Base64
import android.util.Xml
import android.view.Surface
import androidx.annotation.Keep
import com.ghostbridge.app.IGhostBridgeUserService
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.lang.reflect.Method
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.system.exitProcess

/**
 * Runs inside a privileged Shizuku process (UID 2000 shell on non-rooted Android 10).
 * Handles SurfaceControl display power, mobile data, tethering, AudioSystem speaker forcing,
 * scrcpy-server lifecycle, and ordered same-domain SELinux TCP <-> LocalSocket("scrcpy") bridging.
 */
@Keep
class GhostBridgeUserService : IGhostBridgeUserService.Stub {

    private val packageRegex = Regex("^[A-Za-z0-9._]+$")
    private val localConnectLock = Any()
    private val logLock = Any()
    private val scrcpyLogBuf = StringBuilder()

    @Volatile
    private var lastError: String = ""

    @Volatile
    private var lastPeekHash: Int = 0

    @Volatile
    private var lastPeekSignature: String = ""

    // Persistent tiny VirtualDisplay + ImageReader for ~15-60ms live BT Peek (zero screencap spawn!)
    private val peekLock = Any()
    private val frameWaitLock = ReentrantLock()
    private val frameAvailableCond = frameWaitLock.newCondition()

    @Volatile
    private var hasNewFrame = false

    private var peekDisplayToken: IBinder? = null
    private var peekImageReader: ImageReader? = null
    private var peekHandlerThread: HandlerThread? = null
    private var peekW: Int = 0
    private var peekH: Int = 0
    private var peekFullW: Int = 0
    private var peekFullH: Int = 0
    private var lastPeekSrcBitmap: Bitmap? = null
    private var peekPxBuf: IntArray? = null
    private var peekRowBuf: ByteArray? = null
    private val peekCompressOut = ByteArrayOutputStream(16 * 1024)
    private var lastPixelHash: Int = 0
    private var lastPixelSig: String = ""
    private var virtualDisplayBroken: Boolean = false

    @Volatile
    private var lastStatus: String = "Initialized (UID ${Process.myUid()})"

    @Volatile
    private var scrcpyProcess: java.lang.Process? = null

    @Volatile
    private var bridgeServerSocket: ServerSocket? = null

    private val bridgeRunning = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val openSockets = CopyOnWriteArrayList<Socket>()
    private val openLocalSockets = CopyOnWriteArrayList<LocalSocket>()

    @Keep
    constructor() : super()

    override fun getUid(): Int = Process.myUid()

    override fun setDisplayPowerMode(mode: Int): Boolean {
        return try {
            val scClass = Class.forName("android.view.SurfaceControl")
            val (token, source) = obtainDisplayToken(scClass)
                ?: throw IllegalStateException("Could not obtain display token on this ROM")

            val setModeMethod = findMethod(
                scClass,
                "setDisplayPowerMode",
                IBinder::class.java,
                Int::class.javaPrimitiveType!!
            ) ?: throw NoSuchMethodException("SurfaceControl.setDisplayPowerMode(IBinder, int) not found")

            setModeMethod.invoke(null, token, mode)
            val label = when (mode) {
                POWER_MODE_OFF -> "OFF"
                POWER_MODE_NORMAL -> "NORMAL"
                else -> "MODE_$mode"
            }
            lastStatus = "Display set to $label via $source"
            lastError = ""
            true
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            lastError = "${cause.javaClass.simpleName}: ${cause.message}"
            lastStatus = "Display power error: $lastError"
            false
        }
    }

    override fun getDisplayPowerStatus(): String = lastStatus

    override fun execShell(command: String): String {
        return try {
            val proc = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()

            val sb = StringBuilder()
            val readerThread = Thread {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (sb.length < 16_384) {
                            sb.appendLine(line)
                        }
                    }
                }
            }.apply { start() }

            val finished = proc.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                readerThread.join(500)
                lastError = "Command timed out: $command"
                return "TIMEOUT"
            }
            readerThread.join(1_000)
            val code = proc.exitValue()
            val out = sb.toString().trim()
            lastError = if (code != 0) "Exit $code: $out" else ""
            if (out.isEmpty()) "EXIT:$code" else out
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            "ERROR: $lastError"
        }
    }

    override fun launchPackage(packageName: String): Boolean {
        if (!packageRegex.matches(packageName)) {
            lastError = "Invalid package name: $packageName"
            return false
        }
        val out = execShell("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
        if (!out.startsWith("ERROR:") && !out.contains("No activities found") && out != "TIMEOUT") {
            return true
        }
        val resolved = execShell("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $packageName | tail -n 1")
        if (resolved.contains("/")) {
            val safeComponent = resolved.trim()
            val startOut = execShell("am start -n '$safeComponent'")
            return !startOut.startsWith("ERROR:") && !startOut.contains("Error:")
        }
        return false
    }

    override fun setMobileDataEnabled(enabled: Boolean): Boolean {
        val cmd = if (enabled) "svc data enable" else "svc data disable"
        val out = execShell(cmd)
        // Also update MIUI/dual-SIM keys best-effort for consistency
        val flag = if (enabled) "1" else "0"
        runCatching { execShell("settings put global mobile_data $flag") }
        val ok = !out.startsWith("ERROR:") && out != "TIMEOUT" && !out.contains("Killed")
        if (ok) {
            lastStatus = "Mobile data ${if (enabled) "enabled" else "disabled"}"
        }
        return ok
    }

    override fun setSpeakerphoneForce(enabled: Boolean): Boolean {
        return try {
            val audioSys = Class.forName("android.media.AudioSystem")
            val setForceUse = findMethod(
                audioSys,
                "setForceUse",
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!
            ) ?: throw NoSuchMethodException("AudioSystem.setForceUse not found")
            val config = if (enabled) FORCE_SPEAKER else FORCE_NONE
            val res = setForceUse.invoke(null, FOR_COMMUNICATION, config)
            lastStatus = "AudioSystem.setForceUse(FOR_COMMUNICATION, $config) -> $res"
            lastError = ""
            true
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            lastError = "${cause.javaClass.simpleName}: ${cause.message}"
            false
        }
    }

    override fun setTetheringEnabled(enabled: Boolean): Boolean {
        return try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val connBinder = getService.invoke(null, "connectivity") as? IBinder
                ?: throw IllegalStateException("connectivity binder unavailable")

            val stubClass = Class.forName("android.net.IConnectivityManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val iConn = asInterface.invoke(null, connBinder)
                ?: throw IllegalStateException("IConnectivityManager proxy null")

            if (enabled) {
                val m4 = findMethod(
                    iConn.javaClass,
                    "startTethering",
                    Int::class.javaPrimitiveType!!,
                    ResultReceiver::class.java,
                    Boolean::class.javaPrimitiveType!!,
                    String::class.java
                )
                if (m4 != null) {
                    m4.invoke(iConn, TETHERING_WIFI, null, false, "com.android.shell")
                } else {
                    val m3 = findMethod(
                        iConn.javaClass,
                        "startTethering",
                        Int::class.javaPrimitiveType!!,
                        ResultReceiver::class.java,
                        Boolean::class.javaPrimitiveType!!
                    ) ?: throw NoSuchMethodException("startTethering not found on IConnectivityManager")
                    m3.invoke(iConn, TETHERING_WIFI, null, false)
                }
                lastStatus = "Hotspot startTethering invoked"
                lastError = ""
                true
            } else {
                val m2 = findMethod(
                    iConn.javaClass,
                    "stopTethering",
                    Int::class.javaPrimitiveType!!,
                    String::class.java
                )
                if (m2 != null) {
                    m2.invoke(iConn, TETHERING_WIFI, "com.android.shell")
                } else {
                    val m1 = findMethod(
                        iConn.javaClass,
                        "stopTethering",
                        Int::class.javaPrimitiveType!!
                    ) ?: throw NoSuchMethodException("stopTethering not found on IConnectivityManager")
                    m1.invoke(iConn, TETHERING_WIFI)
                }
                lastStatus = "Hotspot stopTethering invoked"
                lastError = ""
                true
            }
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            lastError = "${cause.javaClass.simpleName}: ${cause.message}"
            lastStatus = "Tethering error: $lastError"
            false
        }
    }

    override fun startScrcpyServer(
        sourceJarPath: String,
        version: String,
        maxSize: Int,
        maxFps: Int,
        bitRate: Int
    ): Boolean {
        return try {
            stopScrcpyServer()
            synchronized(logLock) { scrcpyLogBuf.setLength(0) }

            val targetJar = File(SCRCPY_TMP_JAR)
            val sourceFile = File(sourceJarPath)
            if (sourceFile.exists() && (!targetJar.exists() || targetJar.length() != sourceFile.length())) {
                val cpOut = execShell("cp '$sourceJarPath' '$SCRCPY_TMP_JAR' && chmod 644 '$SCRCPY_TMP_JAR'")
                if (cpOut.startsWith("ERROR:") || !targetJar.exists()) {
                    throw IllegalStateException("Failed to copy scrcpy-server.jar: $cpOut")
                }
            } else if (!targetJar.exists()) {
                throw IllegalStateException("scrcpy-server.jar not found at $sourceJarPath")
            }

            // 0 = native full resolution
            val safeSize = if (maxSize <= 0) 0 else maxSize.coerceIn(360, 1920)
            val safeFps = maxFps.coerceIn(15, 60)
            val safeBitRate = bitRate.coerceIn(400_000, 12_000_000)
            val safeVersion = version.filter { it.isDigit() || it == '.' }.ifBlank { "3.1" }

            val cmd = buildString {
                append("CLASSPATH=").append(SCRCPY_TMP_JAR)
                append(" app_process / com.genymobile.scrcpy.Server ").append(safeVersion)
                append(" tunnel_forward=true")
                append(" video_codec=h264")
                append(" max_size=").append(safeSize)
                append(" max_fps=").append(safeFps)
                append(" video_bit_rate=").append(safeBitRate)
                append(" audio=false")
                append(" control=true")
                append(" stay_awake=true")
                append(" power_off_on_close=false")
                append(" send_dummy_byte=true")
                append(" send_device_meta=true")
                append(" send_frame_meta=true")
                append(" log_level=debug")
            }

            val proc = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            scrcpyProcess = proc

            Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            synchronized(logLock) {
                                if (scrcpyLogBuf.length > 6000) {
                                    scrcpyLogBuf.delete(0, 2000)
                                }
                                scrcpyLogBuf.appendLine(line)
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            Thread.sleep(450L)
            if (!proc.isAlive) {
                lastError = "scrcpy-server exited early: ${getScrcpyLogs().trim()}"
                scrcpyProcess = null
                return false
            }

            val sizeLabel = if (safeSize == 0) "Native" else "${safeSize}p"
            lastStatus = "scrcpy-server $safeVersion ($sizeLabel @ ${safeFps}fps)"
            lastError = ""
            true
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            false
        }
    }

    override fun stopScrcpyServer() {
        runCatching { scrcpyProcess?.destroyForcibly() }
        scrcpyProcess = null
        runCatching { execShell("pkill -f com.genymobile.scrcpy.Server") }
        lastStatus = "scrcpy-server stopped"
    }

    override fun isScrcpyRunning(): Boolean = scrcpyProcess?.isAlive == true

    override fun getScrcpyLogs(): String = synchronized(logLock) { scrcpyLogBuf.toString() }

    override fun startTcpBridge(port: Int): Boolean {
        stopTcpBridge()
        return try {
            val safePort = port.coerceIn(1024, 65535)
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", safePort))
            }
            bridgeServerSocket = server
            bridgeRunning.set(true)

            Thread {
                while (bridgeRunning.get()) {
                    val client = try {
                        server.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    // Connect local abstract socket strictly in TCP accept order BEFORE accepting next TCP socket!
                    val local = synchronized(localConnectLock) {
                        connectScrcpyLocalSocket()
                    }
                    if (local == null) {
                        runCatching { client.close() }
                        lastError = "Could not connect to abstract socket 'scrcpy'"
                        continue
                    }
                    Thread { handleBridgeClient(client, local) }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }

            lastStatus = "TCP bridge listening on :$safePort"
            lastError = ""
            true
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            false
        }
    }

    private fun handleBridgeClient(tcp: Socket, local: LocalSocket) {
        activeClients.incrementAndGet()
        openSockets.add(tcp)
        openLocalSockets.add(local)
        try {
            tcp.tcpNoDelay = true
            val tcpIn = tcp.getInputStream()
            val tcpOut = tcp.getOutputStream()
            val localIn = local.inputStream
            val localOut = local.outputStream

            val pumpUp = Thread {
                pumpStream(tcpIn, localOut)
                runCatching { local.shutdownOutput() }
                runCatching { tcp.close() }
                runCatching { local.close() }
            }.apply { isDaemon = true; start() }

            pumpStream(localIn, tcpOut)
            runCatching { tcp.close() }
            runCatching { local.close() }
            pumpUp.join(1_000L)
        } catch (e: Throwable) {
            lastError = "Bridge error: ${e.message}"
        } finally {
            openSockets.remove(tcp)
            openLocalSockets.remove(local)
            runCatching { tcp.close() }
            runCatching { local.close() }
            activeClients.decrementAndGet()
        }
    }

    private fun connectScrcpyLocalSocket(): LocalSocket? {
        repeat(45) {
            if (!bridgeRunning.get()) return null
            val candidate = LocalSocket(LocalSocket.SOCKET_STREAM)
            val ok = runCatching {
                candidate.connect(LocalSocketAddress("scrcpy", LocalSocketAddress.Namespace.ABSTRACT))
                true
            }.getOrDefault(false)
            if (ok) return candidate
            runCatching { candidate.close() }
            Thread.sleep(100L)
        }
        return null
    }

    private fun pumpStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(64 * 1024)
        try {
            while (bridgeRunning.get()) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Throwable) {
            // Normal close on teardown
        }
    }

    override fun stopTcpBridge() {
        bridgeRunning.set(false)
        runCatching { bridgeServerSocket?.close() }
        bridgeServerSocket = null
        openSockets.forEach { runCatching { it.close() } }
        openSockets.clear()
        openLocalSockets.forEach { runCatching { it.close() } }
        openLocalSockets.clear()
        activeClients.set(0)
    }

    override fun getActiveBridgeClients(): Int = activeClients.get()

    override fun getLastError(): String = lastError

    override fun captureScreenPeek(maxWidth: Int, quality: Int): String {
        return captureScreenPeekV2(maxWidth, quality, "WEBP", false, false)
    }

    override fun captureScreenPeekV2(
        maxWidth: Int,
        quality: Int,
        format: String,
        grayscale: Boolean,
        skipUnchanged: Boolean
    ): String {
        return captureScreenPeekFast(0, 0, maxWidth, quality, format, grayscale, skipUnchanged)
    }

    override fun captureScreenPeekFast(
        fullW: Int,
        fullH: Int,
        maxWidth: Int,
        quality: Int,
        format: String,
        grayscale: Boolean,
        skipUnchanged: Boolean
    ): String {
        val raw = capturePeekBinary(fullW, fullH, maxWidth, quality, format, grayscale, skipUnchanged, 0)
            ?: return ""
        if (raw.size < 13) return ""
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        val flags = buf.get().toInt() and 0xFF
        val origW = buf.short.toInt() and 0xFFFF
        val origH = buf.short.toInt() and 0xFFFF
        val elapsedMs = buf.int.toLong() and 0xFFFFFFFFL
        val len = buf.int
        val unchanged = (flags and 1) != 0
        if (unchanged) {
            return "UNCHANGED|$origW|$origH|$len|$elapsedMs"
        }
        val b64 = Base64.encodeToString(raw, 13, len, Base64.NO_WRAP)
        return "$origW|$origH|$len|$elapsedMs|$b64"
    }

    override fun capturePeekBinary(
        fullW: Int,
        fullH: Int,
        maxWidth: Int,
        quality: Int,
        format: String,
        grayscale: Boolean,
        skipUnchanged: Boolean,
        waitForFrameMs: Int
    ): ByteArray? {
        val startedMs = System.currentTimeMillis()
        return try {
            val safeWidth = maxWidth.coerceIn(140, 720)
            val safeQuality = quality.coerceIn(10, 85)
            val useWebp = !format.equals("JPEG", ignoreCase = true)

            // Wait event-driven for SurfaceFlinger to publish a new frame when streaming!
            if (waitForFrameMs > 0 && !virtualDisplayBroken && peekDisplayToken != null && !hasNewFrame) {
                frameWaitLock.lock()
                try {
                    if (!hasNewFrame) {
                        frameAvailableCond.await(waitForFrameMs.toLong(), TimeUnit.MILLISECONDS)
                    }
                } finally {
                    frameWaitLock.unlock()
                }
            }

            var origW = if (fullW > 0) fullW else 1080
            var origH = if (fullH > 0) fullH else 2340
            var bmp: Bitmap? = null
            var fromVirtualDisplayNoNewFrame = false
            var visualHash = 0

            if (!virtualDisplayBroken && fullW in 200..5000 && fullH in 200..5000) {
                val scale = (safeWidth.toFloat() / fullW.toFloat()).coerceAtMost(1f)
                val dstW = ((fullW * scale).toInt() and 1.inv()).coerceAtLeast(2)
                val dstH = ((fullH * scale).toInt() and 1.inv()).coerceAtLeast(2)

                val vdResult = grabFromVirtualDisplay(fullW, fullH, dstW, dstH, grayscale)
                if (vdResult != null) {
                    bmp = vdResult.first
                    fromVirtualDisplayNoNewFrame = vdResult.second
                    visualHash = vdResult.third
                }
            }

            val sig = "$safeWidth|$safeQuality|$useWebp|$grayscale"
            if (fromVirtualDisplayNoNewFrame && skipUnchanged && lastPixelSig.isNotEmpty() && sig == lastPixelSig) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                return packPeekBinary(unchanged = true, origW, origH, elapsed, null, 0)
            }

            // Skip expensive WebP encode if sampled pixels are identical to last frame!
            if (skipUnchanged && !fromVirtualDisplayNoNewFrame && bmp != null && visualHash != 0 &&
                visualHash == lastPixelHash && sig == lastPixelSig
            ) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                return packPeekBinary(unchanged = true, origW, origH, elapsed, null, 0)
            }

            // Fallback: raw `screencap` -> `screencap -p` if VirtualDisplay is unavailable
            val ownsBitmap = bmp == null
            if (bmp == null) {
                val captured = captureRawScaledBitmap(safeWidth, grayscale)
                    ?: capturePngFallbackBitmap(safeWidth, grayscale)
                    ?: run {
                        lastError = "screencap returned empty/undecodable frame"
                        return null
                    }
                origW = captured.first
                origH = captured.second
                bmp = captured.third
            }

            val compressFormat = if (useWebp) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            } else {
                Bitmap.CompressFormat.JPEG
            }

            val compressed: ByteArray
            val compLen: Int
            synchronized(peekCompressOut) {
                peekCompressOut.reset()
                bmp.compress(compressFormat, safeQuality, peekCompressOut)
                compressed = peekCompressOut.toByteArray()
                compLen = compressed.size
            }
            if (ownsBitmap) bmp.recycle()

            val elapsedMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val hash = if (visualHash != 0) visualHash else Arrays.hashCode(compressed)
            if (skipUnchanged && hash == lastPeekHash && sig == lastPeekSignature) {
                lastError = ""
                return packPeekBinary(unchanged = true, origW, origH, elapsedMs, null, 0)
            }
            lastPeekHash = hash
            lastPeekSignature = sig
            lastPixelHash = visualHash
            lastPixelSig = sig

            lastError = ""
            packPeekBinary(unchanged = false, origW, origH, elapsedMs, compressed, compLen)
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            null
        }
    }

    private fun packPeekBinary(
        unchanged: Boolean,
        origW: Int,
        origH: Int,
        elapsedMs: Long,
        imageBytes: ByteArray?,
        imageLen: Int
    ): ByteArray {
        val len = if (unchanged || imageBytes == null) 0 else imageLen
        val out = ByteArray(13 + len)
        val bb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        bb.put(if (unchanged) 1.toByte() else 0.toByte())
        bb.putShort(origW.coerceIn(0, 65535).toShort())
        bb.putShort(origH.coerceIn(0, 65535).toShort())
        bb.putInt(elapsedMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
        bb.putInt(len)
        if (len > 0 && imageBytes != null) {
            System.arraycopy(imageBytes, 0, out, 13, len)
        }
        return out
    }

    /**
     * Returns (bitmap, noNewFrame, fastPixelHash) or null if VirtualDisplay failed and fallback is needed.
     */
    private fun grabFromVirtualDisplay(
        fullW: Int,
        fullH: Int,
        dstW: Int,
        dstH: Int,
        grayscale: Boolean
    ): Triple<Bitmap?, Boolean, Int>? {
        synchronized(peekLock) {
            val needRebuild = peekDisplayToken == null || peekImageReader == null ||
                peekW != dstW || peekH != dstH || peekFullW != fullW || peekFullH != fullH

            if (needRebuild) {
                stopPeekDisplayLocked()
                val created = runCatching { createPeekVirtualDisplayLocked(fullW, fullH, dstW, dstH) }
                    .getOrDefault(false)
                if (!created) {
                    virtualDisplayBroken = true
                    return null
                }
            }

            val reader = peekImageReader ?: return null
            hasNewFrame = false
            var img = runCatching { reader.acquireLatestImage() }.getOrNull()

            // First frame right after creating VirtualDisplay takes ~20-120ms to arrive
            if (img == null && lastPeekSrcBitmap == null) {
                var waited = 0
                while (img == null && waited < 180) {
                    Thread.sleep(10L)
                    waited += 10
                    img = runCatching { reader.acquireLatestImage() }.getOrNull()
                }
            }

            if (img != null) {
                try {
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val pxCount = dstW * dstH

                    // Reuse IntArray & row byte buffer to eliminate GC churn during live stream!
                    val outPx = peekPxBuf?.takeIf { it.size == pxCount }
                        ?: IntArray(pxCount).also { peekPxBuf = it }
                    val rowBytes = peekRowBuf?.takeIf { it.size >= rowStride }
                        ?: ByteArray(rowStride).also { peekRowBuf = it }

                    buffer.rewind()
                    for (y in 0 until dstH) {
                        buffer.get(rowBytes, 0, minOf(rowStride, buffer.remaining()))
                        val dstRow = y * dstW
                        for (x in 0 until dstW) {
                            val off = x * pixelStride
                            val r = rowBytes[off].toInt() and 0xFF
                            val g = rowBytes[off + 1].toInt() and 0xFF
                            val b = rowBytes[off + 2].toInt() and 0xFF
                            outPx[dstRow + x] = if (grayscale) {
                                val lum = (r * 77 + g * 150 + b * 29) ushr 8
                                (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
                            } else {
                                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }

                    // Fast 256-sample visual hash (< 0.05ms) to skip encoding unchanged frames!
                    val step = (pxCount / 256).coerceAtLeast(1)
                    var sampleHash = 17
                    var i = 0
                    while (i < pxCount) {
                        sampleHash = sampleHash * 31 + outPx[i]
                        i += step
                    }

                    // Reuse mutable Bitmap instead of reallocating per frame!
                    var targetBmp = lastPeekSrcBitmap
                    if (targetBmp == null || targetBmp.isRecycled ||
                        targetBmp.width != dstW || targetBmp.height != dstH
                    ) {
                        targetBmp?.recycle()
                        targetBmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
                        lastPeekSrcBitmap = targetBmp
                    }
                    targetBmp.setPixels(outPx, 0, dstW, 0, 0, dstW, dstH)
                    return Triple(targetBmp, false, sampleHash)
                } catch (_: Throwable) {
                    return null
                } finally {
                    runCatching { img.close() }
                }
            }

            // No fresh redraw since last grab — return cached bitmap + signal unchanged
            val cached = lastPeekSrcBitmap
            if (cached != null && !cached.isRecycled) {
                return Triple(cached, true, lastPixelHash)
            }
            return null
        }
    }

    private fun createPeekVirtualDisplayLocked(fullW: Int, fullH: Int, dstW: Int, dstH: Int): Boolean {
        val scClass = Class.forName("android.view.SurfaceControl")
        val createDisplay = findMethod(scClass, "createDisplay", String::class.java, Boolean::class.javaPrimitiveType!!)
            ?: return false
        val openTx = findMethod(scClass, "openTransaction") ?: return false
        val closeTx = findMethod(scClass, "closeTransaction") ?: return false
        val setSurface = findMethod(scClass, "setDisplaySurface", IBinder::class.java, Surface::class.java)
            ?: return false
        val setProj = findMethod(
            scClass,
            "setDisplayProjection",
            IBinder::class.java,
            Int::class.javaPrimitiveType!!,
            Rect::class.java,
            Rect::class.java
        ) ?: return false
        val setLayerStack = findMethod(scClass, "setDisplayLayerStack", IBinder::class.java, Int::class.javaPrimitiveType!!)

        val ht = HandlerThread("gb_peek_reader").apply { start() }
        val reader = ImageReader.newInstance(dstW, dstH, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener(
            {
                frameWaitLock.lock()
                try {
                    hasNewFrame = true
                    frameAvailableCond.signalAll()
                } finally {
                    frameWaitLock.unlock()
                }
            },
            Handler(ht.looper)
        )
        // Use non-secure virtual display (false) so no privileged secure-capture warning fires
        val token = createDisplay.invoke(null, "gb_peek", false) as? IBinder ?: run {
            reader.close()
            ht.quitSafely()
            return false
        }

        openTx.invoke(null)
        try {
            setSurface.invoke(null, token, reader.surface)
            setProj.invoke(null, token, 0, Rect(0, 0, fullW, fullH), Rect(0, 0, dstW, dstH))
            setLayerStack?.invoke(null, token, 0)
        } finally {
            closeTx.invoke(null)
        }

        peekHandlerThread = ht
        peekImageReader = reader
        peekDisplayToken = token
        peekW = dstW
        peekH = dstH
        peekFullW = fullW
        peekFullH = fullH
        hasNewFrame = false
        return true
    }

    override fun stopPeekDisplay() {
        synchronized(peekLock) {
            stopPeekDisplayLocked()
            virtualDisplayBroken = false
            lastPeekHash = 0
            lastPeekSignature = ""
            lastPixelHash = 0
            lastPixelSig = ""
        }
    }

    private fun stopPeekDisplayLocked() {
        frameWaitLock.lock()
        try {
            hasNewFrame = false
            frameAvailableCond.signalAll()
        } finally {
            frameWaitLock.unlock()
        }
        val token = peekDisplayToken
        peekDisplayToken = null
        if (token != null) {
            runCatching {
                val scClass = Class.forName("android.view.SurfaceControl")
                val destroy = findMethod(scClass, "destroyDisplay", IBinder::class.java)
                destroy?.invoke(null, token)
            }
        }
        runCatching { peekImageReader?.close() }
        peekImageReader = null
        runCatching { peekHandlerThread?.quitSafely() }
        peekHandlerThread = null
        lastPeekSrcBitmap?.recycle()
        lastPeekSrcBitmap = null
        peekPxBuf = null
        peekRowBuf = null
        peekW = 0
        peekH = 0
        peekFullW = 0
        peekFullH = 0
    }

    private fun captureRawScaledBitmap(targetMaxWidth: Int, grayscale: Boolean): Triple<Int, Int, Bitmap>? {
        return runCatching {
            val proc = ProcessBuilder("screencap").start()
            val baos = ByteArrayOutputStream(8 * 1024 * 1024)
            val buf = ByteArray(64 * 1024)
            proc.inputStream.use { inp ->
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    baos.write(buf, 0, n)
                }
            }
            if (!proc.waitFor(4, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                return null
            }
            val raw = baos.toByteArray()
            if (raw.size < 16) return null

            val hdr = ByteBuffer.wrap(raw, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            val w = hdr.int
            val h = hdr.int
            val fmt = hdr.int
            if (w !in 100..5000 || h !in 100..5000) return null
            if (fmt != 1 && fmt != 2 && fmt != 5) return null // RGBA_8888 / RGBX_8888 / BGRA_8888

            val pixelBytes = w * h * 4
            val offset = when (raw.size) {
                12 + pixelBytes -> 12
                16 + pixelBytes -> 16 // Android 10/11 optional colorspace uint32
                else -> return null
            }

            val scale = (targetMaxWidth.toFloat() / w.toFloat()).coerceAtMost(1f)
            val dstW = (w * scale).toInt().coerceAtLeast(1)
            val dstH = (h * scale).toInt().coerceAtLeast(1)
            val outPixels = IntArray(dstW * dstH)
            val bgra = (fmt == 5)

            // Direct downsampling straight into tiny IntArray (30x less RAM & zero PNG overhead!)
            for (dy in 0 until dstH) {
                val sy = (dy.toLong() * h / dstH).toInt().coerceIn(0, h - 1)
                val rowOff = offset + sy * w * 4
                val dstRow = dy * dstW
                for (dx in 0 until dstW) {
                    val sx = (dx.toLong() * w / dstW).toInt().coerceIn(0, w - 1)
                    val idx = rowOff + sx * 4
                    val c0 = raw[idx].toInt() and 0xFF
                    val c1 = raw[idx + 1].toInt() and 0xFF
                    val c2 = raw[idx + 2].toInt() and 0xFF
                    val r = if (bgra) c2 else c0
                    val g = c1
                    val b = if (bgra) c0 else c2
                    outPixels[dstRow + dx] = if (grayscale) {
                        val lum = (r * 77 + g * 150 + b * 29) ushr 8
                        (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
                    } else {
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }

            val bmp = Bitmap.createBitmap(outPixels, dstW, dstH, Bitmap.Config.ARGB_8888)
            Triple(w, h, bmp)
        }.getOrNull()
    }

    private fun capturePngFallbackBitmap(targetMaxWidth: Int, grayscale: Boolean): Triple<Int, Int, Bitmap>? {
        return runCatching {
            val proc = ProcessBuilder("screencap", "-p").start()
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            proc.inputStream.use { inp ->
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    baos.write(buf, 0, n)
                }
            }
            proc.waitFor(5, TimeUnit.SECONDS)
            val pngBytes = baos.toByteArray()
            if (pngBytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size, bounds)
            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return null

            var sample = 1
            while (origW / (sample * 2) >= targetMaxWidth) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size, opts) ?: return null

            val scale = (targetMaxWidth.toFloat() / decoded.width.toFloat()).coerceAtMost(1f)
            val dstW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val dstH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(decoded, dstW, dstH, true) else decoded
            if (scaled !== decoded) decoded.recycle()

            if (!grayscale) {
                Triple(origW, origH, scaled)
            } else {
                val px = IntArray(dstW * dstH)
                scaled.getPixels(px, 0, dstW, 0, 0, dstW, dstH)
                scaled.recycle()
                for (i in px.indices) {
                    val c = px[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val lum = (r * 77 + g * 150 + b * 29) ushr 8
                    px[i] = (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
                }
                Triple(origW, origH, Bitmap.createBitmap(px, dstW, dstH, Bitmap.Config.ARGB_8888))
            }
        }.getOrNull()
    }

    override fun dumpUiElements(): String {
        return try {
            val xmlPath = "/data/local/tmp/gb_ui.xml"
            execShell("uiautomator dump $xmlPath")
            val xmlFile = File(xmlPath)
            if (!xmlFile.exists() || xmlFile.length() == 0L) {
                lastError = "uiautomator dump produced no XML"
                return "[]"
            }

            val arr = JSONArray()
            val boundsRegex = Regex("\\[(\\d+),(\\d+)]\\[(\\d+),(\\d+)]")
            val parser = Xml.newPullParser()
            FileInputStream(xmlFile).use { fis ->
                parser.setInput(fis, "UTF-8")
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && arr.length() < 65) {
                    if (event == XmlPullParser.START_TAG && parser.name == "node") {
                        val text = parser.getAttributeValue(null, "text").orEmpty().trim()
                        val desc = parser.getAttributeValue(null, "content-desc").orEmpty().trim()
                        val clickable = parser.getAttributeValue(null, "clickable") == "true"
                        val label = when {
                            text.isNotEmpty() -> text
                            desc.isNotEmpty() -> desc
                            else -> ""
                        }
                        if (label.isNotEmpty() && (clickable || label.length in 2..60)) {
                            val bounds = parser.getAttributeValue(null, "bounds").orEmpty()
                            val m = boundsRegex.find(bounds)
                            if (m != null) {
                                val x1 = m.groupValues[1].toIntOrNull() ?: 0
                                val y1 = m.groupValues[2].toIntOrNull() ?: 0
                                val x2 = m.groupValues[3].toIntOrNull() ?: 0
                                val y2 = m.groupValues[4].toIntOrNull() ?: 0
                                if (x2 > x1 && y2 > y1) {
                                    arr.put(
                                        JSONObject()
                                            .put("label", label.take(64))
                                            .put("x", (x1 + x2) / 2)
                                            .put("y", (y1 + y2) / 2)
                                            .put("clickable", clickable)
                                    )
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            lastError = ""
            arr.toString()
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            "[]"
        }
    }

    override fun injectInputTap(x: Int, y: Int): Boolean {
        val sx = x.coerceIn(0, 4000)
        val sy = y.coerceIn(0, 4000)
        val out = execShell("input tap $sx $sy")
        return !out.startsWith("ERROR:") && out != "TIMEOUT"
    }

    override fun injectInputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
        val dur = durationMs.coerceIn(80, 1500)
        val out = execShell(
            "input swipe ${x1.coerceIn(0, 4000)} ${y1.coerceIn(0, 4000)} " +
                "${x2.coerceIn(0, 4000)} ${y2.coerceIn(0, 4000)} $dur"
        )
        return !out.startsWith("ERROR:") && out != "TIMEOUT"
    }

    override fun injectInputText(text: String): Boolean {
        // Strict safe shell quoting for `input text` (ASCII printable, spaces -> %s)
        val sanitized = buildString {
            for (ch in text.take(200)) {
                when {
                    ch == ' ' -> append("%s")
                    ch.isLetterOrDigit() || ch in "._-/:@+?,!#" -> append(ch)
                }
            }
        }
        if (sanitized.isEmpty()) return false
        val out = execShell("input text '$sanitized'")
        return !out.startsWith("ERROR:") && out != "TIMEOUT"
    }

    override fun injectKeycode(keycode: Int): Boolean {
        val safeCode = keycode.coerceIn(1, 300)
        val out = execShell("input keyevent $safeCode")
        return !out.startsWith("ERROR:") && out != "TIMEOUT"
    }

    override fun lockPhone(): Boolean {
        // KEYCODE_SLEEP (223) always puts device to sleep & locks keyguard without ever waking it!
        val ok = injectKeycode(223)
        if (ok) lastStatus = "Phone locked (KEYCODE_SLEEP)"
        return ok
    }

    override fun wakePhone(): Boolean {
        // KEYCODE_WAKEUP (224) always wakes the OS without ever putting an awake phone to sleep!
        val ok = injectKeycode(224)
        if (ok) lastStatus = "Phone OS woken (KEYCODE_WAKEUP)"
        return ok
    }

    override fun setUsbTetheringEnabled(enabled: Boolean): Boolean {
        // Primary: IConnectivityManager.setUsbTethering(boolean) / (boolean, String)
        val binderOk = try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val connBinder = getService.invoke(null, "connectivity") as? IBinder
                ?: throw IllegalStateException("connectivity binder unavailable")
            val stubClass = Class.forName("android.net.IConnectivityManager\$Stub")
            val iConn = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, connBinder)
                ?: throw IllegalStateException("IConnectivityManager null")

            val m2 = findMethod(iConn.javaClass, "setUsbTethering", Boolean::class.javaPrimitiveType!!, String::class.java)
            val res = if (m2 != null) {
                m2.invoke(iConn, enabled, "com.android.shell")
            } else {
                val m1 = findMethod(iConn.javaClass, "setUsbTethering", Boolean::class.javaPrimitiveType!!)
                    ?: throw NoSuchMethodException("setUsbTethering not found")
                m1.invoke(iConn, enabled)
            }
            val code = (res as? Int) ?: 0
            if (code == 0) {
                lastStatus = "USB Tethering ${if (enabled) "enabled" else "disabled"}"
                lastError = ""
                true
            } else {
                lastError = "USB tether returned code $code (is USB cable plugged in?)"
                false
            }
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            lastError = "${cause.javaClass.simpleName}: ${cause.message}"
            false
        }
        if (binderOk) return true

        // Fallback: svc usb setFunctions
        val cmd = if (enabled) "svc usb setFunctions rndis" else "svc usb setFunctions"
        val out = execShell(cmd)
        val ok = !out.startsWith("ERROR:") && out != "TIMEOUT" && !out.contains("Exception", ignoreCase = true)
        if (ok) {
            lastStatus = "USB Tethering ${if (enabled) "ON" else "OFF"} (svc usb)"
            lastError = ""
        }
        return ok
    }

    override fun listRecentApps(): String {
        return try {
            val out = execShell("dumpsys activity recents")
            val arr = JSONArray()
            val seen = HashSet<String>()
            // Match lines like: "  * Recent #0: TaskRecord{... #123 A=com.foo.bar ...}" or "realActivity=com.foo.bar/.Main"
            val taskRegex = Regex("#(\\d+)\\s+(?:A|I)=([A-Za-z0-9._]+)")
            val taskIdRegex = Regex("\\btaskId=(\\d+)")
            val realActRegex = Regex("realActivity=([A-Za-z0-9._]+)/")
            val lines = out.lines()
            var pendingTaskId = -1
            for (line in lines) {
                val tm = taskIdRegex.find(line)
                if (tm != null) {
                    pendingTaskId = tm.groupValues[1].toIntOrNull() ?: -1
                }
                val m = taskRegex.find(line)
                if (m != null) {
                    val tid = m.groupValues[1].toIntOrNull() ?: -1
                    val pkg = m.groupValues[2]
                    if (packageRegex.matches(pkg) && seen.add(pkg)) {
                        arr.put(JSONObject().put("pkg", pkg).put("taskId", tid))
                    }
                    continue
                }
                val rm = realActRegex.find(line)
                if (rm != null) {
                    val pkg = rm.groupValues[1]
                    if (packageRegex.matches(pkg) && seen.add(pkg)) {
                        arr.put(JSONObject().put("pkg", pkg).put("taskId", pendingTaskId))
                    }
                }
                if (arr.length() >= 40) break
            }
            lastError = ""
            arr.toString()
        } catch (e: Throwable) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            "[]"
        }
    }

    override fun closeApp(packageName: String, taskId: Int): Boolean {
        if (!packageRegex.matches(packageName)) {
            lastError = "Invalid package: $packageName"
            return false
        }
        val out = execShell("am force-stop '$packageName'")
        if (taskId > 0) {
            runCatching { execShell("am task remove $taskId") }
            runCatching { execShell("am stack remove $taskId") }
        }
        return !out.startsWith("ERROR:") && out != "TIMEOUT"
    }

    override fun destroy() {
        stopPeekDisplay()
        stopTcpBridge()
        stopScrcpyServer()
        exitProcess(0)
    }

    private fun obtainDisplayToken(scClass: Class<*>): Pair<IBinder, String>? {
        runCatching {
            val m = findMethod(scClass, "getInternalDisplayToken")
            val token = m?.invoke(null) as? IBinder
            if (token != null) return token to "getInternalDisplayToken"
        }

        runCatching {
            val idsMethod = findMethod(scClass, "getPhysicalDisplayIds")
            val tokenMethod = findMethod(scClass, "getPhysicalDisplayToken", Long::class.javaPrimitiveType!!)
            val ids = idsMethod?.invoke(null) as? LongArray
            if (ids != null && ids.isNotEmpty() && tokenMethod != null) {
                val token = tokenMethod.invoke(null, ids[0]) as? IBinder
                if (token != null) return token to "getPhysicalDisplayToken(${ids[0]})"
            }
        }

        runCatching {
            val m = findMethod(scClass, "getBuiltInDisplay", Int::class.javaPrimitiveType!!)
            val token = m?.invoke(null, 0) as? IBinder
            if (token != null) return token to "getBuiltInDisplay(0)"
        }

        return null
    }

    private fun findMethod(clazz: Class<*>, name: String, vararg params: Class<*>): Method? {
        return runCatching { clazz.getMethod(name, *params) }.getOrElse {
            runCatching {
                clazz.getDeclaredMethod(name, *params).apply { isAccessible = true }
            }.getOrNull()
        }
    }

    companion object {
        const val POWER_MODE_OFF = 0
        const val POWER_MODE_NORMAL = 2
        const val TETHERING_WIFI = 0
        const val FOR_COMMUNICATION = 0
        const val FORCE_NONE = 0
        const val FORCE_SPEAKER = 1
        const val SCRCPY_TMP_JAR = "/data/local/tmp/scrcpy-server.jar"
    }
}
