package com.ghostbridge.app.data.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.BridgeEnvelope
import com.ghostbridge.app.data.model.ConnectionState
import com.ghostbridge.app.data.model.ConnectionStatus
import com.ghostbridge.app.data.model.PeekBinaryFrame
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

class HostBluetoothServer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val tag = "BT-Host"
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _connectionState = MutableStateFlow(ConnectionState(ConnectionStatus.IDLE))
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incoming = MutableSharedFlow<BridgeEnvelope>(extraBufferCapacity = 64)
    val incoming: SharedFlow<BridgeEnvelope> = _incoming.asSharedFlow()

    private val _peekAcks = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val peekAcks: SharedFlow<Unit> = _peekAcks.asSharedFlow()

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    @Volatile
    private var activeTransport: JsonLineTransport? = null

    private var acceptJob: Job? = null

    val isClientConnected: Boolean
        get() = activeTransport?.isConnected == true

    fun start() {
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.PERMISSION_MISSING,
                        detail = "Bluetooth permission missing"
                    )
                    delay(3_000L)
                    continue
                }
                val bt = adapter
                if (bt == null || !bt.isEnabled) {
                    _connectionState.value = ConnectionState(
                        status = ConnectionStatus.BLUETOOTH_DISABLED,
                        detail = "Turn on Bluetooth on Host"
                    )
                    delay(3_000L)
                    continue
                }

                val socket = acceptClient(bt)
                if (socket == null) {
                    if (isActive) delay(2_500L)
                    continue
                }

                handleClient(socket)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun acceptClient(bt: BluetoothAdapter): BluetoothSocket? {
        return try {
            closeServerSocket()
            val srv = bt.listenUsingRfcommWithServiceRecord(
                BridgeConstants.SERVICE_NAME,
                BridgeConstants.SPP_UUID
            )
            serverSocket = srv
            _connectionState.value = ConnectionState(
                status = ConnectionStatus.LISTENING,
                detail = "Waiting for Controller via Bluetooth SPP"
            )
            DiagnosticLog.info(tag, "Listening on SPP UUID")
            val client = srv.accept()
            closeServerSocket()
            client
        } catch (e: Exception) {
            closeServerSocket()
            if (acceptJob?.isActive == true) {
                _connectionState.value = ConnectionState(
                    status = ConnectionStatus.ERROR,
                    detail = e.message ?: "RFCOMM listen failed"
                )
                DiagnosticLog.error(tag, "Accept error", e)
            }
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleClient(socket: BluetoothSocket) {
        val remoteName = runCatching { socket.remoteDevice?.name }.getOrNull() ?: "Controller"
        val remoteAddress = runCatching { socket.remoteDevice?.address }.getOrNull()
        val transport = JsonLineTransport(socket)
        activeTransport = transport
        _connectionState.value = ConnectionState(
            status = ConnectionStatus.CONNECTED,
            remoteName = remoteName,
            remoteAddress = remoteAddress,
            detail = "Connected"
        )
        DiagnosticLog.info(tag, "Controller connected: $remoteName ($remoteAddress)")

        try {
            while (currentCoroutineContext().isActive && transport.isConnected) {
                when (val ev = transport.readNextEvent() ?: break) {
                    is TransportEvent.Json -> _incoming.emit(ev.envelope)
                    TransportEvent.PeekAck -> _peekAcks.tryEmit(Unit)
                    is TransportEvent.PeekFrame -> Unit
                }
            }
        } catch (e: Exception) {
            DiagnosticLog.info(tag, "Client disconnected: ${e.message ?: "stream closed"}")
        } finally {
            transport.close()
            if (activeTransport === transport) {
                activeTransport = null
            }
            DiagnosticLog.info(tag, "Client session ended; restarting listener")
            _connectionState.value = ConnectionState(
                status = ConnectionStatus.LISTENING,
                detail = "Restarting listener..."
            )
        }
    }

    suspend fun send(envelope: BridgeEnvelope): Boolean {
        return activeTransport?.send(envelope) ?: false
    }

    suspend fun sendBinaryPeekFrame(frame: PeekBinaryFrame): Boolean {
        return activeTransport?.sendBinaryPeekFrame(frame) ?: false
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        activeTransport?.close()
        activeTransport = null
        closeServerSocket()
        _connectionState.value = ConnectionState(ConnectionStatus.IDLE, detail = "Stopped")
    }

    private fun closeServerSocket() {
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
