package com.bydbtnotify.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.bydbtnotify.shared.BtProtocol
import com.bydbtnotify.shared.NotifPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

enum class BtConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

data class BtClientUiState(
    val status: BtConnectionStatus = BtConnectionStatus.DISCONNECTED,
    val detail: String = "Select your BYD Bluetooth device",
    val sentCount: Int = 0
)

object BtClientManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()

    private val _state = MutableStateFlow(BtClientUiState())
    val state: StateFlow<BtClientUiState> = _state.asStateFlow()

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var output: BufferedOutputStream? = null

    private var connectionJob: Job? = null
    private val sentCounter = AtomicInteger(0)

    fun start(context: Context) {
        val appContext = context.applicationContext
        if (connectionJob?.isActive == true) return
        connectionJob = scope.launch {
            var backoffMs = 2000L
            while (isActive) {
                val store = AllowedAppsStore.get(appContext)
                val mac = store.targetDeviceAddress.value
                val name = store.targetDeviceName.value.ifBlank { mac }

                if (mac.isBlank()) {
                    _state.value = _state.value.copy(
                        status = BtConnectionStatus.DISCONNECTED,
                        detail = "No car device selected"
                    )
                    delay(2000L)
                    continue
                }

                val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter: BluetoothAdapter? = btManager?.adapter
                if (adapter == null || !adapter.isEnabled) {
                    _state.value = _state.value.copy(
                        status = BtConnectionStatus.DISCONNECTED,
                        detail = "Bluetooth is turned off"
                    )
                    delay(3000L)
                    continue
                }

                val connected = tryConnectAndHold(adapter, mac, name)
                backoffMs = if (connected) 2000L else (backoffMs * 2).coerceAtMost(15000L)
                delay(backoffMs)
            }
        }
    }

    fun triggerImmediateReconnect(context: Context) {
        stop()
        start(context)
    }

    fun stop() {
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
        _state.value = _state.value.copy(
            status = BtConnectionStatus.DISCONNECTED,
            detail = "Disconnected"
        )
    }

    @SuppressLint("MissingPermission")
    private fun tryConnectAndHold(adapter: BluetoothAdapter, mac: String, displayName: String): Boolean {
        _state.value = _state.value.copy(
            status = BtConnectionStatus.CONNECTING,
            detail = "Connecting to $displayName..."
        )
        var localSocket: BluetoothSocket? = null
        return try {
            val device = adapter.getRemoteDevice(mac)
            localSocket = device.createRfcommSocketToServiceRecord(BtProtocol.SERVICE_UUID)
            localSocket.connect()

            val bos = BufferedOutputStream(localSocket.outputStream)
            synchronized(writeLock) {
                socket = localSocket
                output = bos
            }

            _state.value = _state.value.copy(
                status = BtConnectionStatus.CONNECTED,
                detail = "Connected to $displayName"
            )

            // Block reading until peer disconnects
            BufferedReader(InputStreamReader(localSocket.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val packet = NotifPacket.fromJsonLine(line)
                    if (packet?.type == BtProtocol.TYPE_PING) {
                        sendPacketInternal(NotifPacket.pong(), countAsNotif = false)
                    }
                }
            }
            true
        } catch (e: SecurityException) {
            _state.value = _state.value.copy(
                status = BtConnectionStatus.DISCONNECTED,
                detail = "Grant Bluetooth permission"
            )
            false
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                status = BtConnectionStatus.DISCONNECTED,
                detail = "Waiting for $displayName (open Car app)"
            )
            false
        } finally {
            closeSocketQuietly(localSocket)
        }
    }

    fun sendNotification(packet: NotifPacket) {
        scope.launch {
            sendPacketInternal(packet, countAsNotif = true)
        }
    }

    fun sendTestNotification() {
        val packet = NotifPacket(
            id = "test-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_NOTIFICATION,
            packageName = "com.bydbtnotify.phone",
            appName = "BYD Notify",
            title = "Xiaomi 17 Pro Max",
            text = "Bluetooth notification forwarding is working! Tap to dismiss or read aloud."
        )
        sendNotification(packet)
    }

    private fun sendPacketInternal(packet: NotifPacket, countAsNotif: Boolean): Boolean {
        return synchronized(writeLock) {
            val out = output ?: return false
            try {
                val bytes = packet.toJsonLine().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                out.flush()
                if (countAsNotif) {
                    val count = sentCounter.incrementAndGet()
                    _state.value = _state.value.copy(sentCount = count)
                }
                true
            } catch (_: Exception) {
                closeSocketQuietly()
                false
            }
        }
    }

    private fun closeSocketQuietly(specific: BluetoothSocket? = null) {
        synchronized(writeLock) {
            val target = specific ?: socket
            if (specific == null || specific === socket) {
                try {
                    output?.close()
                } catch (_: Exception) {
                }
                output = null
                socket = null
            }
            try {
                target?.close()
            } catch (_: Exception) {
            }
        }
    }
}
