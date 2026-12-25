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

    private val _callState = MutableStateFlow(CallStatePayload())
    val callState: StateFlow<CallStatePayload> = _callState.asStateFlow()

    private var listenerRegistered = false
    private var lastKnownNumber = ""
    private var callStartedAtMs = 0L

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            val cleaned = phoneNumber?.trim().orEmpty()
            if (cleaned.isNotEmpty()) {
                lastKnownNumber = cleaned
            }
            val displayNumber = if (cleaned.isNotEmpty()) cleaned else lastKnownNumber
            val status = when (state) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    callStartedAtMs = 0L
                    CallStatus.RINGING
                }
                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    if (callStartedAtMs == 0L) callStartedAtMs = System.currentTimeMillis()
                    CallStatus.ACTIVE
                }
                else -> {
                    callStartedAtMs = 0L
                    lastKnownNumber = ""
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
                isSpeakerOn = audioManager.isSpeakerphoneOn,
                startedAtMs = callStartedAtMs
            )
            DiagnosticLog.info(tag, "Call state -> $status ($displayNumber)")
        }
    }

    @Suppress("DEPRECATION")
    fun startListening() {
        if (listenerRegistered) return
        if (!PermissionHelper.hasPhoneStatePermission(context)) return
        mainHandler.post {
            runCatching {
                telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
                listenerRegistered = true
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
    suspend fun placeCall(rawNumber: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val number = rawNumber.filter { it.isDigit() || it in "+*#," }
        if (number.isBlank()) return@withContext false to "Invalid phone number"
        lastKnownNumber = number

        // Primary: TelecomManager.placeCall
        if (PermissionHelper.hasCallPhonePermission(context) && telecomManager != null) {
            val ok = runCatching {
                telecomManager.placeCall(Uri.fromParts("tel", number, null), Bundle())
                true
            }.getOrDefault(false)
            if (ok) {
                _callState.value = _callState.value.copy(
                    state = CallStatus.DIALING,
                    number = number,
                    contactName = resolveContactName(number)
                )
                return@withContext true to "Dialing $number"
            }
        }

        // Secondary: ACTION_CALL Intent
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

        // Fallback: Shizuku shell am start
        if (shizukuManager.status.value.serviceBound) {
            val out = shizukuManager.execShell("am start -a android.intent.action.CALL -d 'tel:$number'")
            val ok = !out.startsWith("ERROR:") && !out.contains("Error:")
            return@withContext ok to if (ok) "Dialing $number via Shizuku" else out
        }

        false to "Grant CALL_PHONE permission on Host"
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun performAction(action: CallActionType): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        when (action) {
            CallActionType.ACCEPT -> {
                if (PermissionHelper.hasAnswerCallsPermission(context) && telecomManager != null) {
                    val ok = runCatching {
                        telecomManager.acceptRingingCall()
                        true
                    }.getOrDefault(false)
                    if (ok) return@withContext true to "Call accepted"
                }
                if (shizukuManager.status.value.serviceBound) {
                    val out = shizukuManager.execShell("input keyevent KEYCODE_HEADSETHOOK")
                    val ok = !out.startsWith("ERROR:")
                    return@withContext ok to if (ok) "Call accepted (keyevent)" else out
                }
                false to "Grant Answer Calls permission on Host"
            }

            CallActionType.REJECT_OR_END -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    PermissionHelper.hasAnswerCallsPermission(context) &&
                    telecomManager != null
                ) {
                    val ended = runCatching { telecomManager.endCall() }.getOrDefault(false)
                    if (ended) return@withContext true to "Call ended"
                }
                if (shizukuManager.status.value.serviceBound) {
                    val out = shizukuManager.execShell("input keyevent KEYCODE_ENDCALL")
                    val ok = !out.startsWith("ERROR:")
                    return@withContext ok to if (ok) "Call ended (keyevent)" else out
                }
                false to "Could not end call — grant Answer Calls permission"
            }

            CallActionType.TOGGLE_MUTE -> {
                val next = !audioManager.isMicrophoneMute
                runCatching { audioManager.isMicrophoneMute = next }
                _callState.value = _callState.value.copy(isMuted = audioManager.isMicrophoneMute)
                true to "Mic ${if (audioManager.isMicrophoneMute) "Muted" else "Unmuted"}"
            }

            CallActionType.TOGGLE_SPEAKER -> {
                val next = !audioManager.isSpeakerphoneOn
                runCatching { audioManager.isSpeakerphoneOn = next }
                _callState.value = _callState.value.copy(isSpeakerOn = audioManager.isSpeakerphoneOn)
                true to "Speaker ${if (audioManager.isSpeakerphoneOn) "ON" else "OFF"}"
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
