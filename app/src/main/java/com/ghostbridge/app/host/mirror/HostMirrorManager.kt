package com.ghostbridge.app.host.mirror

import android.content.Context
import android.util.DisplayMetrics
import android.view.WindowManager
import com.ghostbridge.app.BuildConfig
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.HotspotMode
import com.ghostbridge.app.data.model.MirrorPhase
import com.ghostbridge.app.data.model.MirrorStatusPayload
import com.ghostbridge.app.data.model.StartMirrorPayload
import com.ghostbridge.app.host.shizuku.ShizukuManager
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
import java.io.File
import java.io.FileOutputStream

class HostMirrorManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val shizukuManager: ShizukuManager
) {
    private val tag = "MirrorHost"
    private val hotspot = HostHotspotController(context, shizukuManager)

    private val _status = MutableStateFlow(MirrorStatusPayload())
    val status: StateFlow<MirrorStatusPayload> = _status.asStateFlow()

    private var watchdogJob: Job? = null

    @Volatile
    private var autoStopHotspotOnExit: Boolean = false

    fun isHotspotActive(): Boolean = hotspot.isWifiApEnabled()

    suspend fun toggleHotspot(enabled: Boolean): Pair<Boolean, String> {
        return if (enabled) {
            val res = hotspot.enableHotspot()
            res.success to res.message
        } else {
            hotspot.disableHotspot(force = true)
            true to "Hotspot turned OFF"
        }
    }

    suspend fun startMirror(config: StartMirrorPayload) {
        if (!shizukuManager.status.value.serviceBound) {
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ERROR,
                message = "Shizuku UserService is not bound on Host"
            )
            return
        }

        val alreadyHotspotOn = hotspot.isWifiApEnabled()
        if (!alreadyHotspotOn) {
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ENABLING_HOTSPOT,
                message = "Enabling Hotspot on Redmi..."
            )
        }

        val hs = hotspot.enableHotspot()
        if (!hs.success) {
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ERROR,
                message = hs.message
            )
            return
        }

        _status.value = MirrorStatusPayload(
            phase = MirrorPhase.STARTING_SCRCPY,
            message = if (alreadyHotspotOn) {
                "Hotspot already ON — launching scrcpy instantly..."
            } else {
                "Launching scrcpy-server v${BuildConfig.SCRCPY_SERVER_VERSION}..."
            },
            hostIp = hs.hostIp,
            port = MIRROR_PORT,
            hotspotMode = hs.mode,
            ssid = hs.ssid,
            passphrase = hs.passphrase
        )

        val jarPath = extractScrcpyAsset()
        if (jarPath == null) {
            if (!alreadyHotspotOn) hotspot.disableHotspot(force = false)
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ERROR,
                message = "Missing scrcpy-server.jar asset in APK"
            )
            return
        }

        val (srvOk, srvMsg) = shizukuManager.startScrcpyServer(
            sourceJarPath = jarPath,
            version = BuildConfig.SCRCPY_SERVER_VERSION,
            maxSize = config.maxSize,
            maxFps = config.maxFps,
            bitRate = config.bitRate
        )
        if (!srvOk) {
            if (!alreadyHotspotOn) hotspot.disableHotspot(force = false)
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ERROR,
                message = srvMsg
            )
            return
        }

        val (bridgeOk, bridgeMsg) = shizukuManager.startTcpBridge(MIRROR_PORT)
        if (!bridgeOk) {
            shizukuManager.stopScrcpyServer()
            if (!alreadyHotspotOn) hotspot.disableHotspot(force = false)
            _status.value = MirrorStatusPayload(
                phase = MirrorPhase.ERROR,
                message = bridgeMsg
            )
            return
        }

        // Keep broken physical screen blanked immediately after scrcpy starts
        shizukuManager.forceScreenOff()

        val logs = shizukuManager.getScrcpyLogs()
        val hint = if (logs.contains("INJECT_EVENTS", ignoreCase = true) ||
            logs.contains("SecurityException", ignoreCase = true)
        ) {
            "MIUI blocked touch injection — toggle USB debugging (Security settings) & reboot Redmi."
        } else {
            ""
        }

        val (w, h) = getDisplayDimensions()
        _status.value = MirrorStatusPayload(
            phase = MirrorPhase.READY,
            message = if (hs.mode == HotspotMode.LOCAL_ONLY) {
                "LocalOnlyHotspot ready (${hs.ssid})"
            } else {
                "Hotspot ready at ${hs.hostIp}:$MIRROR_PORT"
            },
            hostIp = hs.hostIp,
            port = MIRROR_PORT,
            hotspotMode = hs.mode,
            ssid = hs.ssid,
            passphrase = hs.passphrase,
            screenWidth = w,
            screenHeight = h,
            scrcpyLogHint = hint
        )
        DiagnosticLog.info(tag, "Mirror ready at ${hs.hostIp}:$MIRROR_PORT (mode=${hs.mode})")
        startIdleWatchdog()
    }

    fun setAutoStopHotspot(enabled: Boolean) {
        autoStopHotspotOnExit = enabled
    }

    suspend fun stopMirror(reason: String = "Stopped by Controller", stopHotspot: Boolean = autoStopHotspotOnExit) {
        watchdogJob?.cancel()
        watchdogJob = null
        if (_status.value.phase == MirrorPhase.IDLE) return

        _status.value = _status.value.copy(phase = MirrorPhase.STOPPING, message = reason)
        DiagnosticLog.info(tag, "Stopping mirror: $reason (stopHotspot=$stopHotspot)")
        shizukuManager.stopTcpBridge()
        shizukuManager.stopScrcpyServer()
        if (stopHotspot) {
            hotspot.disableHotspot(force = true)
        }
        _status.value = MirrorStatusPayload(phase = MirrorPhase.IDLE, message = reason)
    }

    private fun startIdleWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch(Dispatchers.IO) {
            var sawClient = false
            var emptySinceMs = System.currentTimeMillis()
            while (isActive) {
                delay(2_500L)
                val running = shizukuManager.isScrcpyRunning()
                if (!running) {
                    val logs = shizukuManager.getScrcpyLogs()
                    if (logs.isNotBlank()) DiagnosticLog.error(tag, "scrcpy stopped: ${logs.takeLast(300)}")
                    stopMirror("scrcpy-server exited")
                    break
                }
                // Check for MIUI INJECT_EVENTS error while streaming
                if (_status.value.scrcpyLogHint.isBlank()) {
                    val logs = shizukuManager.getScrcpyLogs()
                    if (logs.contains("INJECT_EVENTS", ignoreCase = true) ||
                        logs.contains("SecurityException", ignoreCase = true)
                    ) {
                        val msg = "MIUI blocked touch input — enable USB debugging (Security settings) & reboot Redmi."
                        DiagnosticLog.error(tag, msg)
                        _status.value = _status.value.copy(scrcpyLogHint = msg)
                    }
                }
                val clients = shizukuManager.getActiveBridgeClients()
                if (clients > 0) {
                    sawClient = true
                    emptySinceMs = System.currentTimeMillis()
                } else {
                    val timeout = if (sawClient) 20_000L else 60_000L
                    if (System.currentTimeMillis() - emptySinceMs > timeout) {
                        stopMirror("Auto-shutdown after idle timeout")
                        break
                    }
                }
            }
        }
    }

    private suspend fun extractScrcpyAsset(): String? = withContext(Dispatchers.IO) {
        val baseDir = context.getExternalFilesDir(null) ?: context.cacheDir
        val outFile = File(baseDir, "scrcpy-server.jar")
        runCatching {
            context.assets.open("scrcpy-server.jar").use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            outFile.setReadable(true, false)
            outFile.absolutePath
        }.onFailure {
            DiagnosticLog.error(tag, "Failed to extract scrcpy-server.jar asset", it)
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getDisplayDimensions(): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return 1080 to 2340
        val dm = DisplayMetrics()
        wm.defaultDisplay?.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    companion object {
        const val MIRROR_PORT = 27183
    }
}
