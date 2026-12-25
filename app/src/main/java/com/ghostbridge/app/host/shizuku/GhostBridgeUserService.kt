package com.ghostbridge.app.host.shizuku

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.IBinder
import android.os.Process
import android.os.ResultReceiver
import androidx.annotation.Keep
import com.ghostbridge.app.IGhostBridgeUserService
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.lang.reflect.Method
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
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

    override fun destroy() {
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
