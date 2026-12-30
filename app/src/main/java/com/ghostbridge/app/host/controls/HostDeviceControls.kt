package com.ghostbridge.app.host.controls

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.RingerMode
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HostDeviceControls(private val context: Context) {
    private val tag = "Controls"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @Volatile
    private var torchCameraId: String? = null

    @Volatile
    private var torchEnabled: Boolean = false

    @Volatile
    private var alarmPlayer: MediaPlayer? = null

    @Volatile
    private var savedAlarmVolume: Int? = null

    private var onTorchChangedCallback: ((Boolean) -> Unit)? = null
    private var onAlarmChangedCallback: ((Boolean) -> Unit)? = null

    private val autoStopAlarmRunnable = Runnable { stopFindAlarm() }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                torchEnabled = enabled
                onTorchChangedCallback?.invoke(enabled)
            }
        }
    }

    fun registerListeners(
        onTorchChanged: (Boolean) -> Unit,
        onAlarmChanged: (Boolean) -> Unit
    ) {
        onTorchChangedCallback = onTorchChanged
        onAlarmChangedCallback = onAlarmChanged
        torchCameraId = findFlashCameraId()
        runCatching {
            cameraManager?.registerTorchCallback(torchCallback, mainHandler)
        }
    }

    fun unregisterListeners() {
        runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
        stopFindAlarm()
    }

    private fun findFlashCameraId(): String? {
        val cm = cameraManager ?: return null
        return runCatching {
            val ids = cm.cameraIdList
            // Prefer back-facing camera with flash
            ids.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: ids.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    fun isTorchOn(): Boolean = torchEnabled

    fun setTorch(enabled: Boolean): Pair<Boolean, String> {
        val id = torchCameraId ?: findFlashCameraId().also { torchCameraId = it }
            ?: return false to "No flashlight camera found"
        return runCatching {
            cameraManager?.setTorchMode(id, enabled)
            torchEnabled = enabled
            true to "Torch ${if (enabled) "ON" else "OFF"}"
        }.getOrElse {
            DiagnosticLog.error(tag, "Torch toggle failed", it)
            false to (it.message ?: "Torch error")
        }
    }

    fun getRingerMode(): RingerMode {
        return when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> RingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> RingerMode.VIBRATE
            else -> RingerMode.NORMAL
        }
    }

    fun setRingerMode(mode: RingerMode): Pair<Boolean, String> {
        if (mode == RingerMode.SILENT && !PermissionHelper.isDndAccessGranted(context)) {
            return false to "Grant DND Access on Host to enable Silent mode"
        }
        val target = when (mode) {
            RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        return runCatching {
            audioManager.ringerMode = target
            true to "Ringer set to ${mode.name}"
        }.getOrElse {
            DiagnosticLog.error(tag, "Ringer change failed", it)
            false to (it.message ?: "Failed to set ringer mode")
        }
    }

    fun getMediaVolume(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    fun getMediaMaxVolume(): Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    fun setMediaVolume(volume: Int): Int {
        val max = getMediaMaxVolume()
        val clamped = volume.coerceIn(0, max)
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        }
        return getMediaVolume()
    }

    fun adjustMediaVolume(delta: Int): Int {
        return setMediaVolume(getMediaVolume() + delta)
    }

    suspend fun writeClipboard(text: String): Pair<Boolean, String> = withContext(Dispatchers.Main) {
        runCatching {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("GhostBridge", text))
            DiagnosticLog.info(tag, "Clipboard updated (${text.length} chars)")
            true to "Clipboard pushed to Host"
        }.getOrElse {
            false to (it.message ?: "Clipboard write failed")
        }
    }

    suspend fun readClipboard(): String = withContext(Dispatchers.Main) {
        runCatching {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip ?: return@withContext ""
            if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }

    fun isFindAlarmActive(): Boolean = alarmPlayer?.isPlaying == true

    fun startFindAlarm(): Pair<Boolean, String> {
        stopFindAlarm()
        return runCatching {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            savedAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(
                AudioManager.STREAM_ALARM,
                (maxVol * 0.9f).toInt().coerceAtLeast(1),
                0
            )
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            alarmPlayer = player
            mainHandler.removeCallbacks(autoStopAlarmRunnable)
            mainHandler.postDelayed(autoStopAlarmRunnable, 60_000L)
            onAlarmChangedCallback?.invoke(true)
            DiagnosticLog.info(tag, "Find My Redmi alarm started")
            true to "Alarm ringing on Host"
        }.getOrElse {
            DiagnosticLog.error(tag, "Failed to start alarm", it)
            false to (it.message ?: "Alarm playback failed")
        }
    }

    fun stopFindAlarm() {
        mainHandler.removeCallbacks(autoStopAlarmRunnable)
        val player = alarmPlayer
        alarmPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
            savedAlarmVolume?.let { prev ->
                runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
                }
            }
            savedAlarmVolume = null
            DiagnosticLog.info(tag, "Find My Redmi alarm stopped")
            onAlarmChangedCallback?.invoke(false)
        }
    }

    fun readBattery(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return -1 to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        return pct to charging
    }

    fun isScreenInteractive(): Boolean = powerManager?.isInteractive ?: true

    fun isKeyguardLocked(): Boolean = keyguardManager?.isKeyguardLocked ?: false

    @SuppressLint("MissingPermission")
    fun isMobileDataEnabled(): Boolean {
        // 1. Subscription-aware TelephonyManager.isDataEnabled (accurate on dual-SIM Redmi Android 10)
        runCatching {
            val defaultSubId = SubscriptionManager.getDefaultDataSubscriptionId()
            if (defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && telephonyManager != null) {
                val subTm = telephonyManager.createForSubscriptionId(defaultSubId)
                return subTm.isDataEnabled
            }
        }
        // 2. Direct TelephonyManager.isDataEnabled
        runCatching {
            if (telephonyManager != null) return telephonyManager.isDataEnabled
        }
        // 3. Fallback across dual-SIM Settings.Global keys
        return runCatching {
            val cr = context.contentResolver
            val defaultSubId = SubscriptionManager.getDefaultDataSubscriptionId()
            val subKeyVal = if (defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                Settings.Global.getInt(cr, "mobile_data$defaultSubId", -1)
            } else {
                -1
            }
            when {
                subKeyVal >= 0 -> subKeyVal == 1
                else -> Settings.Global.getInt(cr, "mobile_data", -1) == 1 ||
                    Settings.Global.getInt(cr, "mobile_data0", 0) == 1 ||
                    Settings.Global.getInt(cr, "mobile_data1", 0) == 1
            }
        }.getOrDefault(false)
    }

    fun isWifiEnabled(): Boolean = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)

    fun isHotspotEnabled(): Boolean {
        val wm = wifiManager ?: return false
        return runCatching {
            val m = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            m.isAccessible = true
            (m.invoke(wm) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    fun isUsbTetheringEnabled(): Boolean {
        return runCatching {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces() ?: return false
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                if (name.startsWith("rndis") || name.startsWith("usb") || name.startsWith("ncm")) {
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun readSignalAndNetwork(): Pair<Int, String> {
        val level = runCatching {
            telephonyManager?.signalStrength?.level?.coerceIn(0, 4) ?: 0
        }.getOrDefault(0)

        val networkType = runCatching {
            val cm = connectivityManager
            val active = cm?.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            when {
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    cellularLabel()
                }
                else -> "Cellular"
            }
        }.getOrDefault("Unknown")

        return level to networkType
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun cellularLabel(): String {
        val tm = telephonyManager ?: return "Mobile"
        val raw = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) tm.dataNetworkType else tm.networkType
        }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        return when (raw) {
            TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
            else -> "Mobile"
        }
    }
}
