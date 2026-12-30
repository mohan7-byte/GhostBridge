package com.ghostbridge.app.host.telecom

import android.content.Context
import android.telecom.Call
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.BridgeCallState
import com.ghostbridge.app.data.model.BridgeStateUpdatePayload
import com.ghostbridge.app.data.model.CallActionType
import com.ghostbridge.app.data.model.normalizePhoneLast10
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Host (Redmi) Hybrid Remote Call Audio Bridge state machine:
 * - Mode 1 Outgoing ("Samsung-First Auto-Conference"):
 *   IDLE -> DIALING_CONTROLLER -> CONTROLLER_CONNECTED -> DIALING_TARGET -> MERGING -> BRIDGED
 * - Mode 2 Incoming ("Reject-to-Transfer" via carrier Busy Call Forwarding)
 * - Automatic teardown + auto-unmute on DISCONNECTED or timeout; survives mid-call BT disconnect!
 */
class HostCallBridgeManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val telecom: HostTelecomController
) : GhostBridgeInCallService.BridgeCallListener {

    private val tag = "CallBridgeHost"

    private val _bridgeState = MutableStateFlow(BridgeStateUpdatePayload())
    val bridgeState: StateFlow<BridgeStateUpdatePayload> = _bridgeState.asStateFlow()

    @Volatile
    private var controllerLast10: String = ""

    @Volatile
    private var targetRawNumber: String = ""

    @Volatile
    private var targetLast10: String = ""

    @Volatile
    private var controllerCall: Call? = null

    @Volatile
    private var targetCall: Call? = null

    @Volatile
    private var conferenceCall: Call? = null

    private var controllerTimeoutJob: Job? = null
    private var mergeJob: Job? = null
    private var stateResetJob: Job? = null

    fun attach() {
        GhostBridgeInCallService.bridgeListener = this
    }

    fun detach() {
        if (GhostBridgeInCallService.bridgeListener === this) {
            GhostBridgeInCallService.bridgeListener = null
        }
        controllerTimeoutJob?.cancel()
        mergeJob?.cancel()
        stateResetJob?.cancel()
    }

    suspend fun startOutgoingBridge(targetNumber: String, controllerNumber: String): Pair<Boolean, String> {
        // Check Default Dialer role — NOT GhostBridgeInCallService.instance, because Android
        // only binds InCallService AFTER a call actually starts (so instance is null when idle!).
        if (!PermissionHelper.isDefaultDialer(context)) {
            return failAndReset("Set GhostBridge as Default Phone App on Redmi for Call Bridge")
        }

        val tLast10 = normalizePhoneLast10(targetNumber)
        val cLast10 = normalizePhoneLast10(controllerNumber)
        if (tLast10.length < 3) return failAndReset("Invalid target phone number")
        if (cLast10.length < 6) return failAndReset("Set Controller (Samsung) phone number in Bridge Settings")

        // Reset any stale prior session
        controllerTimeoutJob?.cancel()
        mergeJob?.cancel()
        stateResetJob?.cancel()
        controllerCall = null
        targetCall = null
        conferenceCall = null
        targetRawNumber = targetNumber.trim()
        targetLast10 = tLast10
        controllerLast10 = cLast10

        updateState(BridgeCallState.DIALING_CONTROLLER, "Calling Samsung to bridge audio...", targetRawNumber)

        val (ok, msg) = telecom.placeCall(controllerNumber)
        if (!ok) {
            return failAndReset("Failed calling Samsung: $msg")
        }

        // 20-second timeout waiting for Samsung to auto-answer
        controllerTimeoutJob = scope.launch(Dispatchers.IO) {
            delay(20_000L)
            if (_bridgeState.value.state == BridgeCallState.DIALING_CONTROLLER) {
                DiagnosticLog.error(tag, "DIALING_CONTROLLER timed out after 20s")
                val inc = GhostBridgeInCallService.instance
                if (inc != null) {
                    inc.disconnectAllCalls()
                    inc.setBridgeMuted(false)
                } else {
                    telecom.performAction(CallActionType.REJECT_OR_END)
                }
                failAndReset("Samsung did not answer within 20s")
            }
        }
        return true to "Dialing Samsung..."
    }

    suspend fun handleIncomingBridgeAction(accept: Boolean): Pair<Boolean, String> {
        val inc = GhostBridgeInCallService.instance
        val rejected = if (inc != null) {
            inc.rejectRingingCall()
        } else {
            telecom.performAction(CallActionType.REJECT_OR_END).first
        }
        if (rejected) {
            DiagnosticLog.info(tag, if (accept) "Rejected incoming call to trigger Busy-Forward -> Samsung" else "Rejected incoming call (decline)")
            return true to if (accept) "Forwarding call to Samsung..." else "Declined"
        }
        return false to "No ringing call on Redmi"
    }

    fun hangupAll() {
        DiagnosticLog.info(tag, "Hangup all requested")
        val inc = GhostBridgeInCallService.instance
        inc?.disconnectAllCalls()
        inc?.setBridgeMuted(false)
        clearTracking()
        updateState(BridgeCallState.IDLE, "Call ended", "")
    }

    override fun onCallUpdated(service: GhostBridgeInCallService, call: Call, state: Int) {
        val curPhase = _bridgeState.value.state
        if (curPhase == BridgeCallState.IDLE || curPhase == BridgeCallState.FAILED) return

        val isConf = runCatching { call.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true }.getOrDefault(false)
        val numLast10 = normalizePhoneLast10(GhostBridgeInCallService.callNumber(call))

        // Capture conference parent created by Telecom after merge
        if (isConf) {
            conferenceCall = call
            if (state == Call.STATE_ACTIVE && curPhase == BridgeCallState.MERGING) {
                markBridged(service)
            } else if (state == Call.STATE_DISCONNECTED &&
                (curPhase == BridgeCallState.MERGING || curPhase == BridgeCallState.BRIDGED)
            ) {
                teardownAll(service, "Conference ended")
            }
            return
        }

        // Match controller leg
        if (controllerCall == null && controllerLast10.isNotEmpty() && numLast10 == controllerLast10) {
            controllerCall = call
        } else if (controllerCall == null && curPhase == BridgeCallState.DIALING_CONTROLLER) {
            controllerCall = call
        }

        // Match target leg
        if (call !== controllerCall && targetCall == null && targetLast10.isNotEmpty() && numLast10 == targetLast10) {
            targetCall = call
        } else if (call !== controllerCall && targetCall == null && curPhase == BridgeCallState.DIALING_TARGET) {
            targetCall = call
        }

        val isController = (call === controllerCall)
        val isTarget = (call === targetCall)

        // IMPORTANT: On Android 10 VoLTE, merging puts legs into a conference parent — only treat
        // explicit STATE_DISCONNECTED as a real hangup (and ignore leg transitions if conference parent is ACTIVE!).
        if (state == Call.STATE_DISCONNECTED) {
            val confAlive = conferenceCall?.state == Call.STATE_ACTIVE || conferenceCall?.state == Call.STATE_HOLDING
            if (confAlive && curPhase == BridgeCallState.BRIDGED) {
                return
            }
            when (curPhase) {
                BridgeCallState.DIALING_CONTROLLER -> if (isController) {
                    teardownAll(service, "Samsung call disconnected")
                }
                BridgeCallState.CONTROLLER_CONNECTED,
                BridgeCallState.DIALING_TARGET,
                BridgeCallState.MERGING,
                BridgeCallState.BRIDGED -> if (isController || isTarget) {
                    teardownAll(service, "Call ended")
                }
                else -> Unit
            }
            return
        }

        if (isController && state == Call.STATE_ACTIVE && curPhase == BridgeCallState.DIALING_CONTROLLER) {
            controllerTimeoutJob?.cancel()
            updateState(BridgeCallState.CONTROLLER_CONNECTED, "Samsung connected! Dialing target...", targetRawNumber)
            scope.launch(Dispatchers.IO) {
                delay(350L)
                if (_bridgeState.value.state != BridgeCallState.CONTROLLER_CONNECTED) return@launch
                updateState(BridgeCallState.DIALING_TARGET, "Dialing $targetRawNumber...", targetRawNumber)
                val (ok, msg) = telecom.placeCall(targetRawNumber)
                if (!ok) {
                    teardownAll(service, "Target dial failed: $msg")
                }
            }
        } else if (isTarget && state == Call.STATE_ACTIVE && curPhase == BridgeCallState.DIALING_TARGET) {
            startMergeLoop(service)
        }
    }

    override fun onCallRemoved(call: Call) {
        val curPhase = _bridgeState.value.state
        if (curPhase == BridgeCallState.IDLE || curPhase == BridgeCallState.FAILED) return
        val svc = GhostBridgeInCallService.instance ?: return

        if (call === conferenceCall) {
            conferenceCall = null
            if (svc.getAllCalls().none { it.state != Call.STATE_DISCONNECTED }) {
                teardownAll(svc, "Conference ended")
            }
            return
        }

        val activeRemaining = svc.getAllCalls().filter { it.state != Call.STATE_DISCONNECTED }
        if (activeRemaining.isEmpty()) {
            teardownAll(svc, "Call ended")
        }
    }

    private fun startMergeLoop(service: GhostBridgeInCallService) {
        if (_bridgeState.value.state == BridgeCallState.MERGING || _bridgeState.value.state == BridgeCallState.BRIDGED) {
            return
        }
        updateState(BridgeCallState.MERGING, "Merging calls into conference...", targetRawNumber)
        mergeJob?.cancel()
        mergeJob = scope.launch(Dispatchers.IO) {
            repeat(25) { attempt ->
                if (_bridgeState.value.state != BridgeCallState.MERGING) return@launch

                // Check if Telecom already created an active conference parent
                val conf = service.getAllCalls().firstOrNull {
                    it.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true &&
                        (it.state == Call.STATE_ACTIVE || it.state == Call.STATE_HOLDING)
                }
                if (conf != null) {
                    conferenceCall = conf
                    markBridged(service)
                    return@launch
                }

                val t = targetCall
                val c = controllerCall
                if (t == null || c == null) {
                    delay(200L)
                    return@repeat
                }

                val tCanMerge = runCatching {
                    t.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true ||
                        t.conferenceableCalls.isNotEmpty()
                }.getOrDefault(false)
                val cCanMerge = runCatching {
                    c.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true ||
                        c.conferenceableCalls.isNotEmpty()
                }.getOrDefault(false)

                if (tCanMerge || cCanMerge || attempt >= 4) {
                    val invoked = runCatching {
                        when {
                            t.conferenceableCalls.contains(c) -> {
                                t.conference(c)
                                true
                            }
                            c.conferenceableCalls.contains(t) -> {
                                c.conference(t)
                                true
                            }
                            t.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true -> {
                                t.mergeConference()
                                true
                            }
                            c.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true -> {
                                c.mergeConference()
                                true
                            }
                            else -> {
                                t.conference(c)
                                true
                            }
                        }
                    }.getOrDefault(false)

                    if (invoked) {
                        DiagnosticLog.info(tag, "Conference merge invoked (attempt ${attempt + 1})")
                        delay(450L)
                        val confNow = service.getAllCalls().firstOrNull {
                            it.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true
                        }
                        if (confNow != null) {
                            conferenceCall = confNow
                            markBridged(service)
                            return@launch
                        }
                        // Some MIUI/Qualcomm VoLTE stacks merge without immediately adding PROPERTY_CONFERENCE
                        if (attempt >= 8 && t.state == Call.STATE_ACTIVE && c.state == Call.STATE_ACTIVE) {
                            markBridged(service)
                            return@launch
                        }
                    }
                }
                delay(200L)
            }
            // If loop finishes without merging cleanly, warn user cleanly (keep calls alive so user can decide or hangup)
            if (_bridgeState.value.state == BridgeCallState.MERGING) {
                DiagnosticLog.error(tag, "Carrier did not enable conference merge within 5s")
                updateState(
                    BridgeCallState.FAILED,
                    "Carrier didn't allow conference merge yet — tap Hangup All",
                    targetRawNumber
                )
            }
        }
    }

    private fun markBridged(service: GhostBridgeInCallService) {
        if (_bridgeState.value.state == BridgeCallState.BRIDGED) return
        // Immediately mute Redmi mic so broken phone doesn't pick up room noise!
        service.setBridgeMuted(true)
        DiagnosticLog.info(tag, "Call BRIDGED live; Redmi mic muted")
        updateState(BridgeCallState.BRIDGED, "Bridged Live (Redmi mic muted)", targetRawNumber)
    }

    private fun teardownAll(service: GhostBridgeInCallService, reason: String) {
        DiagnosticLog.info(tag, "Teardown: $reason")
        controllerTimeoutJob?.cancel()
        mergeJob?.cancel()
        service.disconnectAllCalls()
        // Auto-unmute so future direct Redmi-speaker calls never stay stuck muted!
        service.setBridgeMuted(false)
        clearTracking()
        updateState(BridgeCallState.IDLE, reason, "")
    }

    private fun clearTracking() {
        controllerCall = null
        targetCall = null
        conferenceCall = null
        controllerLast10 = ""
        targetLast10 = ""
        targetRawNumber = ""
    }

    private fun failAndReset(message: String): Pair<Boolean, String> {
        DiagnosticLog.error(tag, message)
        clearTracking()
        updateState(BridgeCallState.FAILED, message, "")
        stateResetJob?.cancel()
        stateResetJob = scope.launch(Dispatchers.IO) {
            delay(6_000L)
            if (_bridgeState.value.state == BridgeCallState.FAILED) {
                updateState(BridgeCallState.IDLE, "", "")
            }
        }
        return false to message
    }

    private fun updateState(state: BridgeCallState, message: String, target: String) {
        _bridgeState.value = BridgeStateUpdatePayload(
            state = state,
            message = message,
            targetNumber = target
        )
    }
}
