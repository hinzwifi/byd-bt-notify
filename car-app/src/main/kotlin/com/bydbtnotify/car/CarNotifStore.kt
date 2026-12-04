package com.bydbtnotify.car

import com.bydbtnotify.shared.NotifPacket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ServerStatus {
    STOPPED,
    LISTENING,
    CONNECTED
}

data class CarServerUiState(
    val status: ServerStatus = ServerStatus.STOPPED,
    val handshakeVerified: Boolean = false,
    val detail: String = "Starting Bluetooth receiver...",
    val peerName: String = "",
    val peerAppCount: Int = 0,
    val lastHeartbeatMs: Long = 0L
)

object CarNotifStore {
    private const val MAX_HISTORY = 50

    private val _serverState = MutableStateFlow(CarServerUiState())
    val serverState: StateFlow<CarServerUiState> = _serverState.asStateFlow()

    private val _history = MutableStateFlow<List<NotifPacket>>(emptyList())
    val history: StateFlow<List<NotifPacket>> = _history.asStateFlow()

    fun updateServerState(
        status: ServerStatus,
        detail: String,
        peerName: String = "",
        handshakeVerified: Boolean = false,
        peerAppCount: Int = 0,
        lastHeartbeatMs: Long = 0L
    ) {
        _serverState.value = CarServerUiState(
            status = status,
            handshakeVerified = handshakeVerified,
            detail = detail,
            peerName = peerName,
            peerAppCount = peerAppCount,
            lastHeartbeatMs = lastHeartbeatMs
        )
    }

    fun markHeartbeat() {
        _serverState.value = _serverState.value.copy(lastHeartbeatMs = System.currentTimeMillis())
    }

    fun addNotification(packet: NotifPacket) {
        val current = _history.value
        val updated = buildList(minOf(current.size + 1, MAX_HISTORY)) {
            add(packet)
            for (item in current) {
                if (size >= MAX_HISTORY) break
                add(item)
            }
        }
        _history.value = updated
    }

    fun clearHistory() {
        _history.value = emptyList()
    }
}
