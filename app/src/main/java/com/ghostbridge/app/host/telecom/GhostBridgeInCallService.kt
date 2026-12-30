package com.ghostbridge.app.host.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.CallStatePayload
import com.ghostbridge.app.data.model.CallStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Multi-call headless InCallService for the Redmi Host (Default Phone App on Host ONLY).
 * Tracks all simultaneous Telecom calls (including conference parent calls created on merge)
 * so both standard single calls and Hybrid Remote Call Audio Bridge conferences work reliably.
 */
class GhostBridgeInCallService : InCallService() {

    private val trackedCalls = CopyOnWriteArrayList<Call>()

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            DiagnosticLog.info(TAG, "InCall state -> $state (${callNumber(call)})")
            notifyBridge(call, state)
            publishPrimaryState()
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            notifyBridge(call, call.state)
            publishPrimaryState()
        }

        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) {
            notifyBridge(call, call.state)
        }

        override fun onChildrenChanged(call: Call, children: MutableList<Call>) {
            notifyBridge(call, call.state)
            publishPrimaryState()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        _isBound.value = true
        DiagnosticLog.info(TAG, "InCallService created")
    }

    override fun onDestroy() {
        trackedCalls.forEach { runCatching { it.unregisterCallback(callCallback) } }
        trackedCalls.clear()
        instance = null
        _isBound.value = false
        _inCallState.value = CallStatePayload()
        DiagnosticLog.info(TAG, "InCallService destroyed")
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        if (!trackedCalls.contains(call)) {
            trackedCalls.add(call)
            call.registerCallback(callCallback)
        }
        DiagnosticLog.info(TAG, "Call added (${callNumber(call)}, state=${call.state}, total=${trackedCalls.size})")
        notifyBridge(call, call.state)
        publishPrimaryState()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        runCatching { call.unregisterCallback(callCallback) }
        trackedCalls.remove(call)
        DiagnosticLog.info(TAG, "Call removed (${callNumber(call)}, remaining=${trackedCalls.size})")
        bridgeListener?.onCallRemoved(call)
        publishPrimaryState()
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState == null) return
        val cur = _inCallState.value
        _inCallState.value = cur.copy(
            isMuted = audioState.isMuted,
            isSpeakerOn = audioState.route == CallAudioState.ROUTE_SPEAKER
        )
    }

    private fun notifyBridge(call: Call, state: Int) {
        bridgeListener?.onCallUpdated(this, call, state)
    }

    private fun pickPrimaryCall(): Call? {
        val list = trackedCalls.filter { it.state != Call.STATE_DISCONNECTED }
        if (list.isEmpty()) return null
        return list.firstOrNull { it.state == Call.STATE_RINGING }
            ?: list.firstOrNull { it.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true && it.state == Call.STATE_ACTIVE }
            ?: list.firstOrNull { it.state == Call.STATE_ACTIVE }
            ?: list.firstOrNull { it.state == Call.STATE_DIALING || it.state == Call.STATE_CONNECTING }
            ?: list.firstOrNull()
    }

    private fun publishPrimaryState() {
        val call = pickPrimaryCall()
        if (call == null) {
            _inCallState.value = CallStatePayload(state = CallStatus.IDLE)
            return
        }
        val rawState = call.state
        val isConf = call.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true
        val number = if (isConf) {
            val childNums = call.children.mapNotNull { callNumber(it).takeIf { n -> n.isNotBlank() } }
            if (childNums.isNotEmpty()) childNums.joinToString(" & ") else "Conference"
        } else {
            callNumber(call)
        }
        val callerName = if (isConf) {
            "Bridged Conference"
        } else {
            runCatching { call.details?.callerDisplayName.orEmpty() }.getOrDefault("")
        }
        val status = when (rawState) {
            Call.STATE_RINGING -> CallStatus.RINGING
            Call.STATE_DIALING, Call.STATE_CONNECTING -> CallStatus.DIALING
            Call.STATE_ACTIVE, Call.STATE_HOLDING -> CallStatus.ACTIVE
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> CallStatus.IDLE
            else -> CallStatus.IDLE
        }
        val audio = callAudioState
        val connectTime = runCatching { call.details?.connectTimeMillis ?: 0L }.getOrDefault(0L)
        _inCallState.value = if (status == CallStatus.IDLE) {
            CallStatePayload(state = CallStatus.IDLE)
        } else {
            CallStatePayload(
                state = status,
                number = number,
                contactName = callerName,
                isMuted = audio?.isMuted ?: false,
                isSpeakerOn = audio?.route == CallAudioState.ROUTE_SPEAKER,
                startedAtMs = if (connectTime > 0L) connectTime else System.currentTimeMillis()
            )
        }
    }

    fun getAllCalls(): List<Call> = trackedCalls.toList()

    fun setBridgeMuted(muted: Boolean): Boolean {
        return runCatching {
            setMuted(muted)
            _inCallState.value = _inCallState.value.copy(isMuted = muted)
            true
        }.getOrDefault(false)
    }

    fun answerActiveCall(): Boolean {
        val call = trackedCalls.firstOrNull { it.state == Call.STATE_RINGING } ?: pickPrimaryCall() ?: return false
        return runCatching {
            call.answer(0)
            true
        }.getOrDefault(false)
    }

    fun rejectRingingCall(): Boolean {
        val call = trackedCalls.firstOrNull { it.state == Call.STATE_RINGING } ?: return false
        return runCatching {
            call.reject(false, null)
            true
        }.getOrDefault(false)
    }

    fun rejectOrDisconnect(): Boolean {
        val call = pickPrimaryCall() ?: return false
        return runCatching {
            if (call.state == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
            true
        }.getOrDefault(false)
    }

    fun disconnectAllCalls() {
        val snapshot = trackedCalls.toList()
        snapshot.forEach { call ->
            runCatching {
                when (call.state) {
                    Call.STATE_RINGING -> call.reject(false, null)
                    Call.STATE_DISCONNECTED -> Unit
                    else -> call.disconnect()
                }
            }
        }
    }

    fun toggleMute(): Boolean {
        val cur = callAudioState?.isMuted ?: _inCallState.value.isMuted
        val next = !cur
        return setBridgeMuted(next)
    }

    fun toggleSpeaker(): Boolean {
        val cur = (callAudioState?.route == CallAudioState.ROUTE_SPEAKER) || _inCallState.value.isSpeakerOn
        val next = !cur
        return runCatching {
            val targetRoute = if (next) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE
            setAudioRoute(targetRoute)
            _inCallState.value = _inCallState.value.copy(isSpeakerOn = next)
            true
        }.getOrDefault(false)
    }

    interface BridgeCallListener {
        fun onCallUpdated(service: GhostBridgeInCallService, call: Call, state: Int)
        fun onCallRemoved(call: Call)
    }

    companion object {
        private const val TAG = "InCallSvc"

        @Volatile
        var instance: GhostBridgeInCallService? = null
            private set

        @Volatile
        var bridgeListener: BridgeCallListener? = null

        private val _isBound = MutableStateFlow(false)
        val isBound: StateFlow<Boolean> = _isBound.asStateFlow()

        private val _inCallState = MutableStateFlow(CallStatePayload())
        val inCallState: StateFlow<CallStatePayload> = _inCallState.asStateFlow()

        fun callNumber(call: Call): String =
            runCatching { call.details?.handle?.schemeSpecificPart.orEmpty() }.getOrDefault("")
    }
}
