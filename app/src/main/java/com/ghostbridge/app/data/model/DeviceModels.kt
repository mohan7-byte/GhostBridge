package com.ghostbridge.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class DeviceRole {
    UNSET,
    HOST,
    CONTROLLER
}

@Serializable
enum class RingerMode {
    NORMAL,
    VIBRATE,
    SILENT
}

@Serializable
enum class ConnectionStatus {
    IDLE,
    LISTENING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    BLUETOOTH_DISABLED,
    PERMISSION_MISSING,
    ERROR
}

data class ConnectionState(
    val status: ConnectionStatus = ConnectionStatus.IDLE,
    val remoteName: String? = null,
    val remoteAddress: String? = null,
    val detail: String = "",
    val lastPingMs: Long? = null,
    val retryCount: Int = 0
)

data class BluetoothDeviceInfo(
    val name: String,
    val address: String
)

data class LogEntry(
    val timestampMs: Long,
    val tag: String,
    val message: String,
    val isError: Boolean = false
)
