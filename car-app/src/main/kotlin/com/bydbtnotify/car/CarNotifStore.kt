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
    val phoneBatteryPct: Int = -1,
    val phoneCharging: Boolean = false,
    val lastHeartbeatMs: Long = 0L
)

object CarNotifStore {
    private const val MAX_HISTORY = 50

    private val _serverState = MutableStateFlow(CarServerUiState())
    val serverState: StateFlow<CarServerUiState> = _serverState.asStateFlow()

    private val _history = MutableStateFlow<List<NotifPacket>>(emptyList())
    val history: StateFlow<List<NotifPacket>> = _history.asStateFlow()

    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    private val mutedConversations = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun conversationKey(packet: NotifPacket): String =
        "${packet.packageName}|${packet.title.ifBlank { packet.sender }}"

    fun muteConversationFor1Hour(packet: NotifPacket) {
        val key = conversationKey(packet)
        mutedConversations[key] = System.currentTimeMillis() + 3_600_000L
        if (mutedConversations.size > 40) {
            val now = System.currentTimeMillis()
            mutedConversations.entries.removeIf { it.value <= now }
        }
    }

    fun isConversationMuted(packet: NotifPacket): Boolean {
        val until = mutedConversations[conversationKey(packet)] ?: return false
        if (until <= System.currentTimeMillis()) {
            mutedConversations.remove(conversationKey(packet))
            return false
        }
        return true
    }

    fun updateServerState(
        status: ServerStatus,
        detail: String,
        peerName: String = "",
        handshakeVerified: Boolean = false,
        peerAppCount: Int = 0,
        phoneBatteryPct: Int = -1,
        phoneCharging: Boolean = false,
        lastHeartbeatMs: Long = 0L
    ) {
        _serverState.value = CarServerUiState(
            status = status,
            handshakeVerified = handshakeVerified,
            detail = detail,
            peerName = peerName,
            peerAppCount = peerAppCount,
            phoneBatteryPct = phoneBatteryPct,
            phoneCharging = phoneCharging,
            lastHeartbeatMs = lastHeartbeatMs
        )
    }

    fun updateHeartbeat(batteryPct: Int, charging: Boolean) {
        val cur = _serverState.value
        _serverState.value = cur.copy(
            phoneBatteryPct = if (batteryPct >= 0) batteryPct else cur.phoneBatteryPct,
            phoneCharging = if (batteryPct >= 0) charging else cur.phoneCharging,
            lastHeartbeatMs = System.currentTimeMillis()
        )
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
        _unreadCount.value = _unreadCount.value + 1
    }

    fun markAllRead() {
        _unreadCount.value = 0
    }

    fun clearHistory() {
        _history.value = emptyList()
        _unreadCount.value = 0
    }
}
