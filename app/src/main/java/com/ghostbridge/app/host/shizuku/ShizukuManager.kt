package com.ghostbridge.app.host.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.ghostbridge.app.BuildConfig
import com.ghostbridge.app.IGhostBridgeUserService
import com.ghostbridge.app.data.log.DiagnosticLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

data class ShizukuStatus(
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val serviceBound: Boolean = false,
    val uid: Int = -1,
    val lastStatus: String = "Not connected",
    val lastError: String = ""
)

class ShizukuManager {
    private val tag = "Shizuku"
    private val requestCode = 4010

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var userService: IGhostBridgeUserService? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var intentionalWakeUntilMs: Long = 0L

    @Volatile
    var displayBlanked: Boolean = false
        private set

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, GhostBridgeUserService::class.java.name)
        )
            .daemon(true)
            .processNameSuffix("shizuku_svc")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        DiagnosticLog.info(tag, "Shizuku binder received")
        refreshState()
        if (_status.value.permissionGranted) {
            bindServiceIfNeeded()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        DiagnosticLog.error(tag, "Shizuku binder died")
        userService = null
        _status.update {
            it.copy(
                binderAlive = false,
                serviceBound = false,
                uid = -1,
                lastStatus = "Shizuku stopped"
            )
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { reqCode, grantResult ->
            if (reqCode == requestCode) {
                val granted = grantResult == PackageManager.PERMISSION_GRANTED
                DiagnosticLog.info(tag, "Shizuku permission result: granted=$granted")
                refreshState()
                if (granted) {
                    bindServiceIfNeeded()
                }
            }
        }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = IGhostBridgeUserService.Stub.asInterface(service)
            userService = stub
            val uid = runCatching { stub?.uid ?: -1 }.getOrDefault(-1)
            val svcStatus = runCatching { stub?.displayPowerStatus ?: "Bound" }.getOrDefault("Bound")
            DiagnosticLog.info(tag, "UserService bound (UID=$uid)")
            _status.update {
                it.copy(
                    binderAlive = true,
                    permissionGranted = true,
                    serviceBound = true,
                    uid = uid,
                    lastStatus = svcStatus,
                    lastError = ""
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            DiagnosticLog.info(tag, "UserService disconnected")
            userService = null
            _status.update {
                it.copy(
                    serviceBound = false,
                    uid = -1,
                    lastStatus = "UserService disconnected"
                )
            }
        }
    }

    fun initialize() {
        if (initialized) {
            refreshState()
            if (_status.value.binderAlive && _status.value.permissionGranted && userService == null) {
                bindServiceIfNeeded()
            }
            return
        }
        initialized = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }.onFailure {
            DiagnosticLog.error(tag, "Failed to register Shizuku listeners", it)
        }
        refreshState()
        if (_status.value.binderAlive && _status.value.permissionGranted) {
            bindServiceIfNeeded()
        }
    }

    fun release() {
        if (!initialized) return
        initialized = false
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun refreshState() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = if (alive) {
            runCatching {
                if (Shizuku.isPreV11()) {
                    false
                } else {
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                }
            }.getOrDefault(false)
        } else {
            false
        }
        val bound = userService != null && alive && granted
        _status.update {
            it.copy(
                binderAlive = alive,
                permissionGranted = granted,
                serviceBound = bound,
                lastStatus = when {
                    !alive -> "Shizuku is not running"
                    !granted -> "Shizuku permission needed"
                    bound -> it.lastStatus
                    else -> "Ready to bind UserService"
                }
            )
        }
    }

    fun requestPermission() {
        refreshState()
        if (!_status.value.binderAlive) {
            DiagnosticLog.info(tag, "Cannot request permission: Shizuku is not running")
            return
        }
        if (_status.value.permissionGranted) {
            bindServiceIfNeeded()
            return
        }
        runCatching {
            Shizuku.requestPermission(requestCode)
        }.onFailure {
            DiagnosticLog.error(tag, "Shizuku.requestPermission failed", it)
        }
    }

    fun bindServiceIfNeeded() {
        refreshState()
        if (!_status.value.binderAlive || !_status.value.permissionGranted) return
        if (userService != null) return
        runCatching {
            DiagnosticLog.info(tag, "Binding GhostBridgeUserService...")
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure {
            DiagnosticLog.error(tag, "bindUserService failed", it)
            _status.update { s -> s.copy(lastError = it.message ?: "bindUserService failed") }
        }
    }

    fun isIntentionalWakeWindowActive(): Boolean =
        System.currentTimeMillis() < intentionalWakeUntilMs

    suspend fun forceScreenOff(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setDisplayPowerMode(GhostBridgeUserService.POWER_MODE_OFF)
            val msg = if (ok) svc.displayPowerStatus else svc.lastError.ifBlank { "Screen off failed" }
            _status.update {
                it.copy(
                    lastStatus = svc.displayPowerStatus,
                    lastError = if (ok) "" else msg
                )
            }
            if (ok) {
                displayBlanked = true
                DiagnosticLog.info(tag, msg)
            } else {
                DiagnosticLog.error(tag, msg)
            }
            ok to msg
        }.getOrElse {
            val msg = it.message ?: "Remote exception during screen off"
            DiagnosticLog.error(tag, msg, it)
            false to msg
        }
    }

    suspend fun wakeDisplay(graceMs: Long = 5_000L): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        intentionalWakeUntilMs = System.currentTimeMillis() + graceMs
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setDisplayPowerMode(GhostBridgeUserService.POWER_MODE_NORMAL)
            val msg = if (ok) svc.displayPowerStatus else svc.lastError.ifBlank { "Wake display failed" }
            _status.update {
                it.copy(
                    lastStatus = svc.displayPowerStatus,
                    lastError = if (ok) "" else msg
                )
            }
            if (ok) {
                displayBlanked = false
                DiagnosticLog.info(tag, msg)
            } else {
                DiagnosticLog.error(tag, msg)
            }
            ok to msg
        }.getOrElse {
            val msg = it.message ?: "Remote exception during wake display"
            DiagnosticLog.error(tag, msg, it)
            false to msg
        }
    }

    suspend fun testScreenOff3s(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        DiagnosticLog.info(tag, "Starting 3s Screen-Off safety test")
        val (offOk, offMsg) = forceScreenOff()
        if (!offOk) return@withContext (false to offMsg)
        delay(3_000L)
        val (onOk, onMsg) = wakeDisplay(graceMs = 6_000L)
        val combined = if (onOk) "3s test passed ($offMsg)" else "Screen turned off, restore error: $onMsg"
        (onOk to combined)
    }

    suspend fun setMobileData(enabled: Boolean): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setMobileDataEnabled(enabled)
            val msg = if (ok) {
                "Mobile data ${if (enabled) "ON" else "OFF"}"
            } else {
                svc.lastError.ifBlank { "Failed to toggle mobile data" }
            }
            if (ok) DiagnosticLog.info(tag, msg) else DiagnosticLog.error(tag, msg)
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun launchPackage(packageName: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.launchPackage(packageName)
            val msg = if (ok) "Launched $packageName" else svc.lastError.ifBlank { "Could not launch $packageName" }
            if (ok) DiagnosticLog.info(tag, msg) else DiagnosticLog.error(tag, msg)
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun execShell(command: String): String = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext "ERROR: Shizuku UserService not bound"
        runCatching { svc.execShell(command) }
            .getOrElse { "ERROR: ${it.message}" }
    }

    suspend fun setTetheringEnabled(enabled: Boolean): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setTetheringEnabled(enabled)
            val msg = if (ok) {
                "Tethering ${if (enabled) "ON" else "OFF"}"
            } else {
                svc.lastError.ifBlank { "Tethering call rejected" }
            }
            if (ok) DiagnosticLog.info(tag, msg) else DiagnosticLog.error(tag, msg)
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception during tethering")
        }
    }

    suspend fun startScrcpyServer(
        sourceJarPath: String,
        version: String,
        maxSize: Int,
        maxFps: Int,
        bitRate: Int
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.startScrcpyServer(sourceJarPath, version, maxSize, maxFps, bitRate)
            val msg = if (ok) svc.displayPowerStatus else svc.lastError.ifBlank { "scrcpy-server failed" }
            if (ok) DiagnosticLog.info(tag, msg) else DiagnosticLog.error(tag, msg)
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception starting scrcpy")
        }
    }

    suspend fun stopScrcpyServer() = withContext(Dispatchers.IO) {
        runCatching { userService?.stopScrcpyServer() }
    }

    suspend fun isScrcpyRunning(): Boolean = withContext(Dispatchers.IO) {
        runCatching { userService?.isScrcpyRunning == true }.getOrDefault(false)
    }

    suspend fun startTcpBridge(port: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.startTcpBridge(port)
            val msg = if (ok) "TCP bridge listening on :$port" else svc.lastError.ifBlank { "Bridge failed" }
            if (ok) DiagnosticLog.info(tag, msg) else DiagnosticLog.error(tag, msg)
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception starting TCP bridge")
        }
    }

    suspend fun stopTcpBridge() = withContext(Dispatchers.IO) {
        runCatching { userService?.stopTcpBridge() }
    }

    suspend fun getActiveBridgeClients(): Int = withContext(Dispatchers.IO) {
        runCatching { userService?.activeBridgeClients ?: 0 }.getOrDefault(0)
    }

    suspend fun getScrcpyLogs(): String = withContext(Dispatchers.IO) {
        runCatching { userService?.scrcpyLogs.orEmpty() }.getOrDefault("")
    }

    suspend fun setSpeakerphoneForce(enabled: Boolean): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setSpeakerphoneForce(enabled)
            val msg = if (ok) svc.displayPowerStatus else svc.lastError
            if (!ok) DiagnosticLog.error(tag, "setSpeakerphoneForce failed: $msg")
            ok to msg
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun lockPhone(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.lockPhone()
            ok to if (ok) "Phone locked" else svc.lastError.ifBlank { "Lock failed" }
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun wakePhone(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.wakePhone()
            ok to if (ok) "Phone OS woken" else svc.lastError.ifBlank { "Wake OS failed" }
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun setUsbTethering(enabled: Boolean): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.setUsbTetheringEnabled(enabled)
            ok to if (ok) "USB Tethering ${if (enabled) "ON" else "OFF"}" else svc.lastError.ifBlank { "USB tether failed (plug USB cable first)" }
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun listRecentAppsJson(): String = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext "[]"
        runCatching { svc.listRecentApps().orEmpty().ifBlank { "[]" } }.getOrDefault("[]")
    }

    suspend fun closeApp(packageName: String, taskId: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext (false to "Shizuku UserService not bound")
        runCatching {
            val ok = svc.closeApp(packageName, taskId)
            ok to if (ok) "Closed $packageName" else svc.lastError.ifBlank { "Close failed" }
        }.getOrElse {
            false to (it.message ?: "Remote exception")
        }
    }

    suspend fun captureScreenPeek(
        fullW: Int,
        fullH: Int,
        maxWidth: Int,
        quality: Int,
        format: String = "WEBP",
        grayscale: Boolean = false,
        skipUnchanged: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext ""
        runCatching { svc.captureScreenPeekFast(fullW, fullH, maxWidth, quality, format, grayscale, skipUnchanged).orEmpty() }
            .getOrDefault("")
    }

    suspend fun capturePeekBinary(
        fullW: Int,
        fullH: Int,
        maxWidth: Int,
        quality: Int,
        format: String = "WEBP",
        grayscale: Boolean = false,
        skipUnchanged: Boolean = false,
        waitForFrameMs: Int = 0
    ): ByteArray? = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext null
        runCatching {
            svc.capturePeekBinary(fullW, fullH, maxWidth, quality, format, grayscale, skipUnchanged, waitForFrameMs)
        }.getOrNull()
    }

    suspend fun stopPeekDisplay() = withContext(Dispatchers.IO) {
        runCatching { userService?.stopPeekDisplay() }
    }

    suspend fun dumpUiElements(): String = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext "[]"
        runCatching { svc.dumpUiElements().orEmpty().ifBlank { "[]" } }.getOrDefault("[]")
    }

    suspend fun injectTap(x: Int, y: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching { userService?.injectInputTap(x, y) == true }.getOrDefault(false)
    }

    suspend fun injectSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { userService?.injectInputSwipe(x1, y1, x2, y2, durationMs) == true }.getOrDefault(false)
        }

    suspend fun injectText(text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { userService?.injectInputText(text) == true }.getOrDefault(false)
    }

    suspend fun injectKeycode(keycode: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching { userService?.injectKeycode(keycode) == true }.getOrDefault(false)
    }
}
