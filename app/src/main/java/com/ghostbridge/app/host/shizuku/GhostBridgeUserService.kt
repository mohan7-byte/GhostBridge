package com.ghostbridge.app.host.shizuku

import android.os.IBinder
import android.os.Process
import androidx.annotation.Keep
import com.ghostbridge.app.IGhostBridgeUserService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside a privileged Shizuku process (UID 2000 shell on non-rooted Android 10).
 * Handles Android 10 SurfaceControl display power calls, shell toggles, and app launches.
 */
@Keep
class GhostBridgeUserService : IGhostBridgeUserService.Stub {

    private val packageRegex = Regex("^[A-Za-z0-9._]+$")

    @Volatile
    private var lastError: String = ""

    @Volatile
    private var lastStatus: String = "Initialized (UID ${Process.myUid()})"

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
            if (code != 0) {
                lastError = "Exit $code: $out"
            } else {
                lastError = ""
            }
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
        // Fallback: resolve main launcher activity via cmd package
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
        val ok = !out.startsWith("ERROR:") && out != "TIMEOUT" && !out.contains("Killed")
        if (ok) {
            lastStatus = "Mobile data ${if (enabled) "enabled" else "disabled"}"
        }
        return ok
    }

    override fun getLastError(): String = lastError

    override fun destroy() {
        exitProcess(0)
    }

    private fun obtainDisplayToken(scClass: Class<*>): Pair<IBinder, String>? {
        // 1. Android 10 (API 29) primary API: getInternalDisplayToken()
        runCatching {
            val m = findMethod(scClass, "getInternalDisplayToken")
            val token = m?.invoke(null) as? IBinder
            if (token != null) return token to "getInternalDisplayToken"
        }

        // 2. Android 10+ multi-display API: getPhysicalDisplayIds() + getPhysicalDisplayToken(long)
        runCatching {
            val idsMethod = findMethod(scClass, "getPhysicalDisplayIds")
            val tokenMethod = findMethod(scClass, "getPhysicalDisplayToken", Long::class.javaPrimitiveType!!)
            val ids = idsMethod?.invoke(null) as? LongArray
            if (ids != null && ids.isNotEmpty() && tokenMethod != null) {
                val token = tokenMethod.invoke(null, ids[0]) as? IBinder
                if (token != null) return token to "getPhysicalDisplayToken(${ids[0]})"
            }
        }

        // 3. Legacy fallback (Android 9 and older OEM forks): getBuiltInDisplay(0)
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
    }
}
