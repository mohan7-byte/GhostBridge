package com.ghostbridge.app.data.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.BluetoothDeviceInfo
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.BridgeJson
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.MessageType
import com.ghostbridge.app.data.model.PeekBinaryFrame
import com.ghostbridge.app.data.model.PingPayload
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ControllerBluetoothClient(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val tag = "BT-Ctrl"
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _connectionState = MutableStateFlow(ConnectionState(ConnectionStatus.IDLE))
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incoming = MutableSharedFlow<BridgeEnvelope>(extraBufferCapacity = 64)
    val incoming: SharedFlow<BridgeEnvelope> = _incoming.asSharedFlow()

    private val _incomingPeekFrames = MutableSharedFlow<PeekBinaryFrame>(extraBufferCapacity = 8)
    val incomingPeekFrames: SharedFlow<PeekBinaryFrame> = _incomingPeekFrames.asSharedFlow()

    @Volatile
    private var activeTransport: JsonLineTransport? = null

    @Volatile
    private var lastReceivedAtMs: Long = 0L

    @Volatile
    private var targetMac: String? = null

    @Volatile
    private var keepReconnecting: Boolean = false

    private var connectionJob: Job? = null

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDeviceInfo> {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) return emptyList()
        val bt = adapter ?: return emptyList()
        return runCatching {
            bt.bondedDevices
                .map { device ->
                    BluetoothDeviceInfo(
                        name = device.name ?: "Unknown Device",
                        address = device.address
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    fun connect(macAddress: String, autoReconnect: Boolean = true) {
        if (targetMac == macAddress && connectionJob?.isActive == true && activeTransport?.isConnected == true) {
            return
        }
        targetMac = macAddress
        keepReconnecting = autoReconnect
        connectionJob?.cancel()
        activeTransport?.close()
        activeTransport = null

        connectionJob = scope.launch(Dispatchers.IO) {
            var attempt = 0
            while (isActive && targetMac == macAddress) {
                if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.PERMISSION_MISSING,
                        remoteAddress = macAddress,
                        detail = "Grant Bluetooth permission"
                    )
                    delay(3_000L)
                    continue
                }
                val bt = adapter
                if (bt == null || !bt.isEnabled) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.BLUETOOTH_DISABLED,
                        remoteAddress = macAddress,
                        detail = "Bluetooth is turned off"
                    )
                    if (!keepReconnecting) break
                    delay(3_000L)
                    continue
                }

                val device = runCatching { bt.getRemoteDevice(macAddress) }.getOrNull()
                if (device == null) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.ERROR,
                        remoteAddress = macAddress,
                        detail = "Invalid Bluetooth MAC address"
                    )
                    break
                }

                val deviceName = getDeviceNameSafe(device)
                _connectionState.value = ConnectionState(
                    status = if (attempt == 0) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING,
                    remoteName = deviceName,
                    remoteAddress = macAddress,
                    detail = if (attempt == 0) "Connecting to $deviceName..." else "Reconnecting (attempt ${attempt + 1})...",
                    retryCount = attempt
                )

                val socket = openSocketWithFallback(bt, device)
                if (socket == null) {
                    if (!keepReconnecting || !isActive) {
                        _connectionState.value = ConnectionState(
                            status = ConnectionStatus.ERROR,
                            remoteName = deviceName,
                            remoteAddress = macAddress,
                            detail = "Could not connect. Is GhostBridge Host running?"
                        )
                        break
                    }
                    val backoff = BridgeConstants.RECONNECT_BACKOFF_MS[
                        minOf(attempt, BridgeConstants.RECONNECT_BACKOFF_MS.lastIndex)
                    ]
                    attempt++
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.RECONNECTING,
                        remoteName = deviceName,
                        remoteAddress = macAddress,
                        detail = "Retrying in ${backoff / 1000}s...",
                        retryCount = attempt
                    )
                    delay(backoff)
                    continue
                }

                attempt = 0
                runSession(socket, deviceName, macAddress)

                if (!keepReconnecting || !isActive) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.IDLE,
                        remoteName = deviceName,
                        remoteAddress = macAddress,
                        detail = "Disconnected"
                    )
                    break
                }
                delay(BridgeConstants.RECONNECT_BACKOFF_MS[0])
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getDeviceNameSafe(device: BluetoothDevice): String {
        return runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: device.address
    }

    @SuppressLint("MissingPermission")
    private fun openSocketWithFallback(bt: BluetoothAdapter, device: BluetoothDevice): BluetoothSocket? {
        if (PermissionHelper.hasBluetoothScanPermission(context)) {
            runCatching { bt.cancelDiscovery() }
        }
        // Primary: standard SPP UUID
        val primary = runCatching {
            val s = device.createRfcommSocketToServiceRecord(BridgeConstants.SPP_UUID)
            s.connect()
            s
        }.onFailure {
            DiagnosticLog.info(tag, "Primary SPP connect failed: ${it.message}")
        }.getOrNull()

        if (primary != null) return primary

        // Fallback: insecure RFCOMM socket to same UUID
        return runCatching {
            val s = device.createInsecureRfcommSocketToServiceRecord(BridgeConstants.SPP_UUID)
            s.connect()
            s
        }.onFailure {
            DiagnosticLog.error(tag, "Insecure SPP connect failed", it)
        }.getOrNull()
    }

    private suspend fun runSession(socket: BluetoothSocket, name: String, address: String) {
        val transport = JsonLineTransport(socket)
        activeTransport = transport
        lastReceivedAtMs = System.currentTimeMillis()
        _connectionState.value = ConnectionState(
            status = ConnectionStatus.CONNECTED,
            remoteName = name,
            remoteAddress = address,
            detail = "Connected"
        )
        DiagnosticLog.info(tag, "Connected to Host: $name ($address)")

        // Request initial snapshot immediately
        transport.send(BridgeJson.emptyEnvelope(MessageType.REQUEST_TELEMETRY))

        val heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && transport.isConnected) {
                delay(BridgeConstants.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                if (now - lastReceivedAtMs > BridgeConstants.HEARTBEAT_TIMEOUT_MS) {
                    DiagnosticLog.info(tag, "Heartbeat timed out; resetting socket")
                    transport.close()
                    break
                }
                transport.send(BridgeJson.envelope(MessageType.PING, PingPayload(now)))
            }
        }

        try {
            while (currentCoroutineContext().isActive && transport.isConnected) {
                val event = transport.readNextEvent() ?: break
                lastReceivedAtMs = System.currentTimeMillis()
                when (event) {
                    is TransportEvent.PeekFrame -> _incomingPeekFrames.tryEmit(event.frame)
                    TransportEvent.PeekAck -> Unit
                    is TransportEvent.Json -> {
                        val env = event.envelope
                        if (env.type == MessageType.PONG) {
                            val sentAt = runCatching {
                                BridgeJson.decodePayload<PingPayload>(env).sentAtMs
                            }.getOrNull()
                            if (sentAt != null && sentAt > 0L) {
                                val rtt = (System.currentTimeMillis() - sentAt).coerceAtLeast(0L)
                                _connectionState.value = _connectionState.value.copy(lastPingMs = rtt)
                            }
                        } else {
                            _incoming.emit(env)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            DiagnosticLog.info(tag, "Session closed: ${e.message}")
        } finally {
            heartbeatJob.cancel()
            transport.close()
            if (activeTransport === transport) {
                activeTransport = null
            }
        }
    }

    suspend fun send(envelope: BridgeEnvelope): Boolean {
        return activeTransport?.send(envelope) ?: false
    }

    suspend fun sendPeekAck(): Boolean {
        return activeTransport?.sendPeekAck() ?: false
    }

    fun disconnect() {
        keepReconnecting = false
        targetMac = null
        connectionJob?.cancel()
        connectionJob = null
        activeTransport?.close()
        activeTransport = null
        _connectionState.value = ConnectionState(ConnectionStatus.IDLE, detail = "Disconnected")
    }
}
