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

/**
 * Lightweight headless InCallService for the Redmi Host (when GhostBridge is selected as
 * the Default Phone App on Host ONLY). Provides 100% native MIUI-proof Speakerphone,
 * Mute, Accept, Reject/End, and instant DISCONNECTED state callbacks.
 */
class GhostBridgeInCallService : InCallService() {

    private var activeCall: Call? = null

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            DiagnosticLog.info(TAG, "InCall state -> $state")
            publishState(call, state)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            publishState(call, call.state)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        _isBound.value = true
        DiagnosticLog.info(TAG, "InCallService created")
    }

    override fun onDestroy() {
        activeCall?.unregisterCallback(callCallback)
        activeCall = null
        instance = null
        _isBound.value = false
        _inCallState.value = CallStatePayload()
        DiagnosticLog.info(TAG, "InCallService destroyed")
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        activeCall?.unregisterCallback(callCallback)
        activeCall = call
        call.registerCallback(callCallback)
        publishState(call, call.state)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        if (call === activeCall) {
            call.unregisterCallback(callCallback)
            activeCall = null
            _inCallState.value = CallStatePayload(state = CallStatus.IDLE)
        }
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

    private fun publishState(call: Call, rawState: Int) {
        val number = runCatching { call.details?.handle?.schemeSpecificPart.orEmpty() }.getOrDefault("")
        val callerName = runCatching { call.details?.callerDisplayName.orEmpty() }.getOrDefault("")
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

    fun answerActiveCall(): Boolean {
        val call = activeCall ?: return false
        return runCatching {
            call.answer(0)
            true
        }.getOrDefault(false)
    }

    fun rejectOrDisconnect(): Boolean {
        val call = activeCall ?: return false
        return runCatching {
            if (call.state == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
            true
        }.getOrDefault(false)
    }

    fun toggleMute(): Boolean {
        val cur = callAudioState?.isMuted ?: _inCallState.value.isMuted
        val next = !cur
        return runCatching {
            setMuted(next)
            _inCallState.value = _inCallState.value.copy(isMuted = next)
            true
        }.getOrDefault(false)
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

    companion object {
        private const val TAG = "InCallSvc"

        @Volatile
        var instance: GhostBridgeInCallService? = null
            private set

        private val _isBound = MutableStateFlow(false)
        val isBound: StateFlow<Boolean> = _isBound.asStateFlow()

        private val _inCallState = MutableStateFlow(CallStatePayload())
        val inCallState: StateFlow<CallStatePayload> = _inCallState.asStateFlow()
    }
}
