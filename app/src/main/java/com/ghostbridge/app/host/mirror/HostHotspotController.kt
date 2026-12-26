package com.ghostbridge.app.host.mirror

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.HotspotMode
import com.ghostbridge.app.host.shizuku.ShizukuManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.NetworkInterface

data class HotspotResult(
    val success: Boolean,
    val mode: HotspotMode = HotspotMode.NONE,
    val hostIp: String = "",
    val ssid: String = "",
    val passphrase: String = "",
    val message: String = ""
)

class HostHotspotController(
    private val context: Context,
    private val shizukuManager: ShizukuManager
) {
    private val tag = "Hotspot"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @Volatile
    private var localReservation: WifiManager.LocalOnlyHotspotReservation? = null

    @Volatile
    private var activeMode: HotspotMode = HotspotMode.NONE

    @Volatile
    private var startedByUs = false

    fun isWifiApEnabled(): Boolean {
        val wm = wifiManager ?: return false
        return runCatching {
            val m = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            m.isAccessible = true
            (m.invoke(wm) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    suspend fun enableHotspot(): HotspotResult = withContext(Dispatchers.IO) {
        // Already running a regular hotspot? Reuse it IMMEDIATELY (zero wait!)
        if (isWifiApEnabled()) {
            val instantIp = findHotspotIp().ifBlank { waitForApIp(timeoutMs = 1_500L) }.ifBlank { "192.168.43.1" }
            activeMode = HotspotMode.REGULAR
            startedByUs = false
            DiagnosticLog.info(tag, "Reusing active Hotspot instantly at $instantIp")
            return@withContext HotspotResult(
                success = true,
                mode = HotspotMode.REGULAR,
                hostIp = instantIp,
                message = "Reusing active Hotspot"
            )
        }

        // Strategy 1: Regular Redmi Hotspot via Shizuku IConnectivityManager.startTethering
        if (shizukuManager.status.value.serviceBound) {
            val (ok, msg) = shizukuManager.setTetheringEnabled(true)
            if (ok) {
                val ip = waitForApIp(timeoutMs = 5_500L)
                if (ip.isNotEmpty()) {
                    activeMode = HotspotMode.REGULAR
                    startedByUs = true
                    DiagnosticLog.info(tag, "Regular Hotspot ON at $ip")
                    return@withContext HotspotResult(
                        success = true,
                        mode = HotspotMode.REGULAR,
                        hostIp = ip,
                        message = "Regular Hotspot enabled"
                    )
                }
                DiagnosticLog.info(tag, "Tethering returned OK but no AP IP appeared; trying LocalOnlyHotspot")
            } else {
                DiagnosticLog.info(tag, "Regular tethering unavailable ($msg); falling back to LocalOnlyHotspot")
            }
        }

        // Strategy 2: Android LocalOnlyHotspot fallback
        startLocalOnlyHotspotFallback()
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun startLocalOnlyHotspotFallback(): HotspotResult {
        val wm = wifiManager ?: return HotspotResult(false, message = "WifiManager unavailable")
        val deferred = CompletableDeferred<HotspotResult>()

        mainHandler.post {
            runCatching {
                wm.startLocalOnlyHotspot(
                    object : WifiManager.LocalOnlyHotspotCallback() {
                        override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                            if (reservation == null) {
                                deferred.complete(HotspotResult(false, message = "LocalOnlyHotspot reservation null"))
                                return
                            }
                            localReservation = reservation
                            val cfg = reservation.wifiConfiguration
                            val ssid = cfg?.SSID?.removeSurrounding("\"").orEmpty()
                            val pass = cfg?.preSharedKey?.removeSurrounding("\"").orEmpty()
                            activeMode = HotspotMode.LOCAL_ONLY
                            startedByUs = true
                            DiagnosticLog.info(tag, "LocalOnlyHotspot started (SSID=$ssid)")
                            deferred.complete(
                                HotspotResult(
                                    success = true,
                                    mode = HotspotMode.LOCAL_ONLY,
                                    hostIp = "192.168.49.1",
                                    ssid = ssid,
                                    passphrase = pass,
                                    message = "LocalOnlyHotspot enabled"
                                )
                            )
                        }

                        override fun onFailed(reason: Int) {
                            val desc = "LocalOnlyHotspot failed (code $reason). Ensure Location is ON."
                            DiagnosticLog.error(tag, desc)
                            deferred.complete(HotspotResult(false, message = desc))
                        }

                        override fun onStopped() {
                            DiagnosticLog.info(tag, "LocalOnlyHotspot stopped")
                            localReservation = null
                            if (activeMode == HotspotMode.LOCAL_ONLY) {
                                activeMode = HotspotMode.NONE
                            }
                        }
                    },
                    mainHandler
                )
            }.onFailure {
                DiagnosticLog.error(tag, "LocalOnlyHotspot exception", it)
                deferred.complete(HotspotResult(false, message = it.message ?: "LocalOnlyHotspot error"))
            }
        }

        val initial = withTimeoutOrNull(10_000L) { deferred.await() }
            ?: return HotspotResult(false, message = "Timed out starting LocalOnlyHotspot")
        if (!initial.success) return initial

        val detectedIp = waitForApIp(timeoutMs = 3_500L).ifBlank { initial.hostIp }
        return initial.copy(hostIp = detectedIp)
    }

    suspend fun disableHotspot(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force && !startedByUs && activeMode == HotspotMode.NONE) return@withContext
        val mode = activeMode
        activeMode = HotspotMode.NONE
        startedByUs = false

        when (mode) {
            HotspotMode.LOCAL_ONLY -> {
                mainHandler.post {
                    runCatching { localReservation?.close() }
                    localReservation = null
                }
                DiagnosticLog.info(tag, "LocalOnlyHotspot closed")
            }

            HotspotMode.REGULAR -> {
                if (shizukuManager.status.value.serviceBound) {
                    shizukuManager.setTetheringEnabled(false)
                }
            }

            HotspotMode.NONE -> {
                if (force && shizukuManager.status.value.serviceBound) {
                    shizukuManager.setTetheringEnabled(false)
                }
            }
        }
    }

    private suspend fun waitForApIp(timeoutMs: Long): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val found = findHotspotIp()
            if (found.isNotEmpty()) return found
            delay(350L)
        }
        return ""
    }

    private fun findHotspotIp(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
            var fallback = ""
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                val isApLike = name.startsWith("wlan") || name.startsWith("ap") ||
                    name.startsWith("swlan") || name.startsWith("softap") || name.startsWith("p2p")
                if (!isApLike) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        // Android regular hotspot & LocalOnlyHotspot typical gateways
                        if (ip.startsWith("192.168.43.") || ip.startsWith("192.168.49.") || ip.endsWith(".1")) {
                            return ip
                        }
                        if (fallback.isEmpty() && name.startsWith("ap")) {
                            fallback = ip
                        }
                    }
                }
            }
            fallback
        }.getOrDefault("")
    }
}
