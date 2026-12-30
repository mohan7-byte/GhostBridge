package com.ghostbridge.app.host.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.CallActionType
import com.ghostbridge.app.data.model.CallLogEntry
import com.ghostbridge.app.data.model.CallLogType
import com.ghostbridge.app.data.model.CallStatePayload
import com.ghostbridge.app.data.model.CallStatus
import com.ghostbridge.app.data.model.ContactEntry
import com.ghostbridge.app.host.shizuku.ShizukuManager
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class HostTelecomController(
    private val context: Context,
    private val shizukuManager: ShizukuManager
) {
    private val tag = "Telecom"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val _callState = MutableStateFlow(CallStatePayload())
    val callState: StateFlow<CallStatePayload> = _callState.asStateFlow()

    private var listenerRegistered = false
    @Volatile
    private var lastKnownNumber = ""
    @Volatile
    private var callStartedAtMs = 0L
    @Volatile
    private var desiredSpeakerOn = false

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            applyTelephonyState(state, phoneNumber)
        }
    }

    private fun applyTelephonyState(state: Int, phoneNumber: String?) {
        // When InCallService is bound & active, let it be the authoritative state source
        if (GhostBridgeInCallService.instance != null && GhostBridgeInCallService.inCallState.value.state != CallStatus.IDLE) {
            val inc = GhostBridgeInCallService.inCallState.value
            val resolved = if (inc.contactName.isBlank() && inc.number.isNotBlank()) {
                inc.copy(contactName = resolveContactName(inc.number))
            } else {
                inc
            }
            _callState.value = resolved
            return
        }
        val cleaned = phoneNumber?.trim().orEmpty()
        if (cleaned.isNotEmpty()) {
            lastKnownNumber = cleaned
        }
        val displayNumber = if (cleaned.isNotEmpty()) cleaned else lastKnownNumber
        val status = when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                callStartedAtMs = 0L
                desiredSpeakerOn = audioManager.isSpeakerphoneOn
                CallStatus.RINGING
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (callStartedAtMs == 0L) callStartedAtMs = System.currentTimeMillis()
                CallStatus.ACTIVE
            }
            else -> {
                callStartedAtMs = 0L
                lastKnownNumber = ""
                desiredSpeakerOn = false
                CallStatus.IDLE
            }
        }
        val contactName = if (status != CallStatus.IDLE && displayNumber.isNotEmpty()) {
            resolveContactName(displayNumber)
        } else {
            ""
        }
        _callState.value = CallStatePayload(
            state = status,
            number = if (status == CallStatus.IDLE) "" else displayNumber,
            contactName = contactName,
            isMuted = audioManager.isMicrophoneMute,
            isSpeakerOn = if (status == CallStatus.IDLE) false else (audioManager.isSpeakerphoneOn || desiredSpeakerOn),
            startedAtMs = callStartedAtMs
        )
        DiagnosticLog.info(tag, "Call state -> $status ($displayNumber)")
    }

    /**
     * Queries live TelephonyManager.callState so the Controller overlay can never stay stuck
     * after a dropped callback or Bluetooth reconnect.
     */
    @Suppress("DEPRECATION")
    fun syncCallState() {
        val incSvc = GhostBridgeInCallService.instance
        if (incSvc != null) {
            val inc = GhostBridgeInCallService.inCallState.value
            val resolved = if (inc.state != CallStatus.IDLE && inc.contactName.isBlank() && inc.number.isNotBlank()) {
                inc.copy(contactName = resolveContactName(inc.number))
            } else {
                inc
            }
            _callState.value = resolved
            return
        }
        val realState = runCatching { telephonyManager?.callState }.getOrNull() ?: return
        val expected = when (realState) {
            TelephonyManager.CALL_STATE_RINGING -> CallStatus.RINGING
            TelephonyManager.CALL_STATE_OFFHOOK -> CallStatus.ACTIVE
            else -> CallStatus.IDLE
        }
        val current = _callState.value
        if (expected == CallStatus.IDLE && current.state != CallStatus.IDLE) {
            // Allow DIALING state a brief grace window while telecom launches
            val age = System.currentTimeMillis() - callStartedAtMs
            if (current.state == CallStatus.DIALING && age in 0..4_500L) return
            applyTelephonyState(TelephonyManager.CALL_STATE_IDLE, "")
        } else if (expected != CallStatus.IDLE && current.state != expected) {
            applyTelephonyState(realState, lastKnownNumber)
        }
    }

    @Suppress("DEPRECATION")
    fun startListening() {
        if (listenerRegistered) {
            syncCallState()
            return
        }
        if (!PermissionHelper.hasPhoneStatePermission(context)) return
        mainHandler.post {
            runCatching {
                telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
                listenerRegistered = true
                syncCallState()
            }.onFailure {
                DiagnosticLog.error(tag, "Failed to listen to PhoneState", it)
            }
        }
    }

    @Suppress("DEPRECATION")
    fun stopListening() {
        if (!listenerRegistered) return
        mainHandler.post {
            runCatching {
                telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
            }
            listenerRegistered = false
        }
    }

    suspend fun searchContacts(query: String, limit: Int): List<ContactEntry> = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasContactsPermission(context)) return@withContext emptyList()
        val maxItems = limit.coerceIn(1, 60)
        val trimmed = query.trim()
        val selection: String?
        val selectionArgs: Array<String>?
        if (trimmed.isEmpty()) {
            selection = null
            selectionArgs = null
        } else {
            selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            val like = "%$trimmed%"
            selectionArgs = arrayOf(like, like)
        }

        val seen = HashSet<String>()
        val results = mutableListOf<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < maxItems) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (num.isEmpty()) continue
                    val normKey = num.replace(Regex("[\\s()-]"), "")
                    if (!seen.add(normKey)) continue
                    results.add(ContactEntry(name = name.ifBlank { num }, number = num))
                }
            }
        }.onFailure {
            DiagnosticLog.error(tag, "Contacts query failed", it)
        }
        results
    }

    suspend fun getRecentCallLog(limit: Int): List<CallLogEntry> = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasCallLogPermission(context)) return@withContext emptyList()
        val maxItems = limit.coerceIn(1, 50)
        val results = mutableListOf<CallLogEntry>()
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                while (cursor.moveToNext() && results.size < maxItems) {
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val cachedName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val rawType = if (typeIdx >= 0) cursor.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                    val type = when (rawType) {
                        CallLog.Calls.OUTGOING_TYPE -> CallLogType.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallLogType.MISSED
                        CallLog.Calls.REJECTED_TYPE -> CallLogType.REJECTED
                        else -> CallLogType.INCOMING
                    }
                    val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val durSec = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    results.add(
                        CallLogEntry(
                            name = cachedName,
                            number = number,
                            type = type,
                            timestampMs = dateMs,
                            durationSec = durSec
                        )
                    )
                }
            }
        }.onFailure {
            DiagnosticLog.error(tag, "Call log query failed", it)
        }
        results
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun placeCall(rawNumber: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val number = rawNumber.filter { it.isDigit() || it in "+*#," }
        if (number.isBlank()) return@withContext false to "Invalid phone number"
        lastKnownNumber = number
        callStartedAtMs = System.currentTimeMillis()
        _callState.value = CallStatePayload(
            state = CallStatus.DIALING,
            number = number,
            contactName = resolveContactName(number),
            startedAtMs = callStartedAtMs
        )

        // Hold a brief partial CPU wakelock (keeps broken screen OFF!) so dialing succeeds while asleep
        val wl = runCatching {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ghostbridge:dial")
                ?.apply { acquire(10_000L) }
        }.getOrNull()

        try {
            // Strategy 1: Shizuku shell am start FIRST when screen is blank/asleep (bypasses MIUI background block)
            if (shizukuManager.status.value.serviceBound) {
                val out = shizukuManager.execShell("am start -a android.intent.action.CALL -d 'tel:$number'")
                if (!out.startsWith("ERROR:") && !out.contains("Error:")) {
                    delay(1_200L)
                    if (runCatching { telephonyManager?.callState }.getOrNull() != TelephonyManager.CALL_STATE_IDLE) {
                        syncCallState()
                        return@withContext true to "Dialing $number"
                    }
                }
            }

            // Strategy 2: TelecomManager.placeCall
            if (PermissionHelper.hasCallPhonePermission(context) && telecomManager != null) {
                val ok = runCatching {
                    telecomManager.placeCall(Uri.fromParts("tel", number, null), Bundle())
                    true
                }.getOrDefault(false)
                if (ok) {
                    delay(1_200L)
                    syncCallState()
                    return@withContext true to "Dialing $number"
                }
            }

            // Strategy 3: ACTION_CALL Intent
            if (PermissionHelper.hasCallPhonePermission(context)) {
                val ok = runCatching {
                    val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (ok) return@withContext true to "Calling $number"
            }

            applyTelephonyState(TelephonyManager.CALL_STATE_IDLE, "")
            false to "Grant CALL_PHONE permission or start Shizuku on Host"
        } finally {
            runCatching { if (wl?.isHeld == true) wl.release() }
        }
    }

    /**
     * Dials a USSD/MMI forwarding code on Redmi, strictly encoding `#` as `%23` so Android
     * doesn't strip the trailing hash on Airtel/Vi/BSNL codes like `**67*<num>#` or `##67#`.
     */
    @SuppressLint("MissingPermission")
    suspend fun dialUssd(rawCode: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleaned = rawCode.trim().filter { it.isDigit() || it in "*#+" }
        if (cleaned.isBlank()) return@withContext false to "Invalid USSD code"
        val encoded = cleaned.replace("#", "%23")

        if (shizukuManager.status.value.serviceBound) {
            val out = shizukuManager.execShell("am start -a android.intent.action.CALL -d 'tel:$encoded'")
            if (!out.startsWith("ERROR:") && !out.contains("Error:")) {
                DiagnosticLog.info(tag, "Dialed USSD via Shizuku: $cleaned")
                return@withContext true to "Sent $cleaned on Redmi"
            }
        }

        if (PermissionHelper.hasCallPhonePermission(context) && telecomManager != null) {
            val ok = runCatching {
                telecomManager.placeCall(Uri.parse("tel:$encoded"), Bundle())
                true
            }.getOrDefault(false)
            if (ok) {
                DiagnosticLog.info(tag, "Dialed USSD via Telecom: $cleaned")
                return@withContext true to "Sent $cleaned on Redmi"
            }
        }
        false to "Grant CALL_PHONE or start Shizuku on Redmi"
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun performAction(action: CallActionType): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        // Primary path: native InCallService (100% MIUI-proof Speakerphone, Mute, Accept, Reject/End!)
        val inc = GhostBridgeInCallService.instance
        if (inc != null) {
            val ok = when (action) {
                CallActionType.ACCEPT -> inc.answerActiveCall()
                CallActionType.REJECT_OR_END -> inc.rejectOrDisconnect()
                CallActionType.TOGGLE_MUTE -> inc.toggleMute()
                CallActionType.TOGGLE_SPEAKER -> inc.toggleSpeaker()
            }
            if (ok) {
                delay(120L)
                syncCallState()
                return@withContext true to "OK"
            }
        }

        when (action) {
            CallActionType.ACCEPT -> {
                if (PermissionHelper.hasAnswerCallsPermission(context) && telecomManager != null) {
                    val ok = runCatching {
                        telecomManager.acceptRingingCall()
                        true
                    }.getOrDefault(false)
                    if (ok) {
                        delay(300L)
                        syncCallState()
                        return@withContext true to "Call accepted"
                    }
                }
                if (shizukuManager.status.value.serviceBound) {
                    val out = shizukuManager.execShell("input keyevent KEYCODE_HEADSETHOOK")
                    delay(300L)
                    syncCallState()
                    val ok = !out.startsWith("ERROR:")
                    return@withContext ok to if (ok) "Call accepted" else out
                }
                false to "Grant Answer Calls permission on Host"
            }

            CallActionType.REJECT_OR_END -> {
                var attempted = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    PermissionHelper.hasAnswerCallsPermission(context) &&
                    telecomManager != null
                ) {
                    attempted = runCatching { telecomManager.endCall() }.getOrDefault(false)
                }
                // Check real state quickly; if still ringing/active, force keyevent ENDCALL via Shizuku
                delay(350L)
                val stillActive = runCatching { telephonyManager?.callState }.getOrNull() != TelephonyManager.CALL_STATE_IDLE
                if ((!attempted || stillActive) && shizukuManager.status.value.serviceBound) {
                    shizukuManager.execShell("input keyevent 6") // KEYCODE_ENDCALL
                    attempted = true
                    delay(450L)
                }
                syncCallState()
                if (runCatching { telephonyManager?.callState }.getOrNull() == TelephonyManager.CALL_STATE_IDLE) {
                    applyTelephonyState(TelephonyManager.CALL_STATE_IDLE, "")
                }
                attempted to if (attempted) "Call ended" else "Could not end call"
            }

            CallActionType.TOGGLE_MUTE -> {
                val next = !audioManager.isMicrophoneMute
                runCatching { audioManager.isMicrophoneMute = next }
                _callState.value = _callState.value.copy(isMuted = audioManager.isMicrophoneMute)
                true to "Mic ${if (audioManager.isMicrophoneMute) "Muted" else "Unmuted"}"
            }

            CallActionType.TOGGLE_SPEAKER -> {
                val currentOn = audioManager.isSpeakerphoneOn || desiredSpeakerOn
                val next = !currentOn
                desiredSpeakerOn = next

                runCatching {
                    if (audioManager.mode == AudioManager.MODE_NORMAL) {
                        audioManager.mode = AudioManager.MODE_IN_CALL
                    }
                    audioManager.isSpeakerphoneOn = next
                }

                delay(150L)
                var actual = audioManager.isSpeakerphoneOn

                if (actual != next && shizukuManager.status.value.serviceBound) {
                    shizukuManager.setSpeakerphoneForce(next)
                    runCatching { audioManager.isSpeakerphoneOn = next }
                    delay(120L)
                    actual = audioManager.isSpeakerphoneOn
                }

                _callState.value = _callState.value.copy(isSpeakerOn = actual || desiredSpeakerOn)
                if (actual != next) {
                    false to "Set GhostBridge as Default Phone App on Redmi for reliable Speakerphone"
                } else {
                    true to "Speaker ${if (next) "ON" else "OFF"}"
                }
            }
        }
    }

    private fun resolveContactName(number: String): String {
        if (!PermissionHelper.hasContactsPermission(context)) return ""
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }
}
