package com.bydbtnotify.phone

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.bydbtnotify.shared.BtProtocol
import com.bydbtnotify.shared.NotifPacket
import com.bydbtnotify.shared.SecureSession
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
    val handshakeVerified: Boolean = false,
    val rttMs: Long? = null,
    val queuedCount: Int = 0,
    val detail: String = "Select your BYD Bluetooth device",
    val sentCount: Int = 0
)

object BtClientManager {
    private const val MAX_OFFLINE_QUEUE = 5
    private const val QUEUE_TTL_MS = 120_000L
    private const val CAR_ALERT_CHANNEL = "byd_car_alerts"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private val queueLock = Any()
    private val offlineQueue = ArrayDeque<NotifPacket>(MAX_OFFLINE_QUEUE)

    private val _state = MutableStateFlow(BtClientUiState())
    val state: StateFlow<BtClientUiState> = _state.asStateFlow()

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var output: BufferedOutputStream? = null

    @Volatile
    private var activePairingKey: String = ""

    private var connectionJob: Job? = null
    private var heartbeatJob: Job? = null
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
                        handshakeVerified = false,
                        rttMs = null,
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
                        handshakeVerified = false,
                        rttMs = null,
                        detail = "Bluetooth is turned off"
                    )
                    delay(3000L)
                    continue
                }

                val connected = tryConnectAndHold(appContext, adapter, mac, name)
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
        heartbeatJob?.cancel()
        heartbeatJob = null
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
        _state.value = _state.value.copy(
            status = BtConnectionStatus.DISCONNECTED,
            handshakeVerified = false,
            rttMs = null,
            detail = "Disconnected"
        )
    }

    @SuppressLint("MissingPermission")
    private fun tryConnectAndHold(
        appContext: Context,
        adapter: BluetoothAdapter,
        mac: String,
        displayName: String
    ): Boolean {
        _state.value = _state.value.copy(
            status = BtConnectionStatus.CONNECTING,
            handshakeVerified = false,
            rttMs = null,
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

            val allowedCount = AllowedAppsStore.get(appContext).allowedPackages.value.size
            activePairingKey = AllowedAppsStore.get(appContext).pairingKey.value
            val phoneModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
            val (batPct, charging) = readBatteryStatus(appContext)
            val helloSentAt = System.currentTimeMillis()
            sendPacketInternal(
                NotifPacket.hello(phoneModel, allowedCount, batPct, charging),
                countAsNotif = false
            )

            _state.value = _state.value.copy(
                status = BtConnectionStatus.CONNECTING,
                handshakeVerified = false,
                detail = "Handshaking with $displayName..."
            )

            heartbeatJob?.cancel()
            heartbeatJob = scope.launch {
                while (isActive) {
                    delay(15_000L)
                    val (pct, chg) = readBatteryStatus(appContext)
                    if (!sendPacketInternal(NotifPacket.ping(System.currentTimeMillis(), pct, chg), countAsNotif = false)) {
                        break
                    }
                }
            }

            BufferedReader(InputStreamReader(localSocket.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val rawLine = reader.readLine() ?: break
                    val key = activePairingKey
                    val decoded = if (key.isNotBlank()) {
                        SecureSession.decryptLine(rawLine, key) ?: continue
                    } else {
                        rawLine
                    }
                    val packet = NotifPacket.fromJsonLine(decoded) ?: continue
                    when (packet.type) {
                        BtProtocol.TYPE_HELLO_ACK -> {
                            val rtt = (System.currentTimeMillis() - helloSentAt).coerceAtLeast(1L)
                            val peer = packet.deviceName.ifBlank { displayName }
                            _state.value = _state.value.copy(
                                status = BtConnectionStatus.CONNECTED,
                                handshakeVerified = true,
                                rttMs = rtt,
                                detail = "Handshake OK • $peer (${rtt} ms)"
                            )
                            flushOfflineQueue()
                        }
                        BtProtocol.TYPE_PONG -> {
                            val rtt = (System.currentTimeMillis() - packet.timestamp).coerceIn(1L, 9999L)
                            _state.value = _state.value.copy(
                                status = BtConnectionStatus.CONNECTED,
                                handshakeVerified = true,
                                rttMs = rtt,
                                detail = "Handshake OK • $displayName (${rtt} ms)"
                            )
                        }
                        BtProtocol.TYPE_PING -> {
                            sendPacketInternal(NotifPacket.pong(packet.timestamp), countAsNotif = false)
                        }
                        BtProtocol.TYPE_REPLY -> {
                            NotifForwarderService.executeReply(packet.notifKey, packet.text)
                        }
                        BtProtocol.TYPE_DISMISS -> {
                            NotifForwarderService.executeDismiss(packet.notifKey)
                        }
                        BtProtocol.TYPE_DND -> {
                            AllowedAppsStore.get(appContext).setDndUntilMs(packet.dndUntilMs)
                        }
                        BtProtocol.TYPE_CAR_ALERT -> {
                            postLocalCarAlert(appContext, packet.title, packet.text)
                        }
                    }
                }
            }
            true
        } catch (_: SecurityException) {
            _state.value = _state.value.copy(
                status = BtConnectionStatus.DISCONNECTED,
                handshakeVerified = false,
                detail = "Grant Bluetooth permission"
            )
            false
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                status = BtConnectionStatus.DISCONNECTED,
                handshakeVerified = false,
                detail = "Waiting for $displayName (open Car app)"
            )
            false
        } finally {
            heartbeatJob?.cancel()
            heartbeatJob = null
            closeSocketQuietly(localSocket)
        }
    }

    fun sendNotification(packet: NotifPacket) {
        scope.launch {
            val sent = sendPacketInternal(packet, countAsNotif = true)
            if (!sent) {
                enqueueOffline(packet)
            }
        }
    }

    fun sendTestNotification() {
        val packet = NotifPacket(
            id = "test-${System.currentTimeMillis()}",
            type = BtProtocol.TYPE_NOTIFICATION,
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            sender = "Xiaomi 17 Pro Max",
            title = "Xiaomi 17 Pro Max",
            text = "v2.0 Handshake verified! Quick-reply, swipe, and battery telemetry active.",
            canReply = true,
            category = BtProtocol.CAT_CHAT,
            accentHex = "#25D366"
        )
        sendNotification(packet)
    }

    private fun enqueueOffline(packet: NotifPacket) {
        synchronized(queueLock) {
            val now = System.currentTimeMillis()
            while (offlineQueue.isNotEmpty() && (now - offlineQueue.first().timestamp) > QUEUE_TTL_MS) {
                offlineQueue.removeFirst()
            }
            while (offlineQueue.size >= MAX_OFFLINE_QUEUE) {
                offlineQueue.removeFirst()
            }
            offlineQueue.addLast(packet)
            _state.value = _state.value.copy(queuedCount = offlineQueue.size)
        }
    }

    private fun flushOfflineQueue() {
        val pending = synchronized(queueLock) {
            val now = System.currentTimeMillis()
            val valid = offlineQueue.filter { (now - it.timestamp) <= QUEUE_TTL_MS }
            offlineQueue.clear()
            _state.value = _state.value.copy(queuedCount = 0)
            valid
        }
        for (pkt in pending) {
            sendPacketInternal(pkt, countAsNotif = true)
        }
    }

    private fun readBatteryStatus(context: Context): Pair<Int, Boolean> {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        } catch (_: Exception) {
            -1 to false
        }
    }

    private fun postLocalCarAlert(context: Context, title: String, text: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(CAR_ALERT_CHANNEL, "BYD Car / OverDrive Alerts", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
            val notif = NotificationCompat.Builder(context, CAR_ALERT_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title.ifBlank { "BYD OverDrive Alert" })
                .setContentText(text.ifBlank { "Sentry / Motion event detected on car." })
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notif)
        } catch (_: Exception) {
        }
    }

    private fun sendPacketInternal(packet: NotifPacket, countAsNotif: Boolean): Boolean {
        return synchronized(writeLock) {
            val out = output ?: return false
            try {
                val plain = packet.toJsonLine()
                val key = activePairingKey
                val wire = if (key.isNotBlank()) {
                    SecureSession.encryptLine(plain, key) ?: return false
                } else {
                    plain
                }
                val bytes = wire.toByteArray(StandardCharsets.UTF_8)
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
