package com.ghostbridge.app.data.bluetooth

import java.util.UUID

object BridgeConstants {
    const val SERVICE_NAME = "GhostBridgeSPP"
    val SPP_UUID: UUID = UUID.fromString("7c2f9b10-4b6a-4f9e-9c83-2d51a6e7b801")
    const val HEARTBEAT_INTERVAL_MS = 15_000L
    const val HEARTBEAT_TIMEOUT_MS = 45_000L
    val RECONNECT_BACKOFF_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
}
