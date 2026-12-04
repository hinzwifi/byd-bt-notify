package com.bydbtnotify.car

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.bydbtnotify.shared.BtProtocol
import com.bydbtnotify.shared.NotifPacket
import com.bydbtnotify.shared.SecureSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class BootStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == BluetoothDevice.ACTION_ACL_CONNECTED
        ) {
            runCatching { BtServerService.start(context) }
        }
    }
}

class BtServerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private var acceptJob: Job? = null
    private var burstJob: Job? = null

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    @Volatile
    private var clientSocket: BluetoothSocket? = null

    @Volatile
    private var clientOutput: BufferedOutputStream? = null

    @Volatile
    private var sessionEncrypted = false

    private var failedAuthAttempts = 0
    private var lockoutUntilMs = 0L

    private lateinit var ttsSpeaker: TtsSpeaker
    private lateinit var chimePlayer: ChimePlayer
    private lateinit var overlayManager: HeadsUpOverlayManager

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundSafe("Waiting for Xiaomi phone over Bluetooth...")

        ttsSpeaker = TtsSpeaker(this)
        chimePlayer = ChimePlayer()
        overlayManager = HeadsUpOverlayManager(
            context = this,
            onSpeakRequested = { packet ->
                ttsSpeaker.speakNotification(packet, privacyMode = false, forceFull = true)
            },
            onReplyRequested = { packet, replyText ->
                if (packet.notifKey.isNotBlank()) {
                    sendToClient(NotifPacket.reply(packet.notifKey, replyText))
                }
            },
            onVoiceReplyRequested = { packet ->
                val intent = Intent(this, VoiceReplyActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(VoiceReplyActivity.EXTRA_NOTIF_KEY, packet.notifKey)
                }
                startActivity(intent)
            },
            onDismissRequested = { packet ->
                if (packet.notifKey.isNotBlank()) {
                    sendToClient(NotifPacket.dismiss(packet.notifKey))
                }
            }
        )

        startServerLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TEST_BANNER -> {
                handleIncomingNotification(
                    NotifPacket(
                        id = "demo-${System.currentTimeMillis()}",
                        type = BtProtocol.TYPE_NOTIFICATION,
                        packageName = "com.whatsapp",
                        appName = "WhatsApp",
                        sender = "Juan Dela Cruz",
                        title = "Juan Dela Cruz",
                        text = "Hey! Are you on your way? See you at the parking lot.",
                        notifKey = "demo-key",
                        canReply = true,
                        category = BtProtocol.CAT_CHAT,
                        accentHex = "#25D366"
                    )
                )
            }
            ACTION_TEST_CALL -> {
                handleIncomingNotification(
                    NotifPacket(
                        id = "call-${System.currentTimeMillis()}",
                        type = BtProtocol.TYPE_NOTIFICATION,
                        packageName = "com.facebook.orca",
                        appName = "Messenger",
                        sender = "Mom",
                        title = "Incoming Voice Call",
                        text = "Messenger audio call ringing on Xiaomi 17 Pro Max",
                        category = BtProtocol.CAT_CALL,
                        accentHex = "#F59E0B",
                        isCall = true
                    )
                )
            }
            ACTION_BURST_SAME_APP -> {
                runDebugBurst(
                    listOf(
                        NotifPacket("b1", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Mom", "Family GC", "Where are you na?", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF"),
                        NotifPacket("b2", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Mom", "Family GC", "Don't forget pandesal!", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF"),
                        NotifPacket("b3", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Ate", "Family GC", "Also iced coffee please!", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF"),
                        NotifPacket("b4", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Dad", "Family GC", "Traffic on EDSA?", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF"),
                        NotifPacket("b5", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Mom", "Family GC", "Drive safely, see you soon!", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF")
                    ),
                    delayMs = 700L
                )
            }
            ACTION_BURST_MULTI_APP -> {
                runDebugBurst(
                    listOf(
                        NotifPacket("m1", BtProtocol.TYPE_NOTIFICATION, "com.facebook.orca", "Messenger", "Marco Reyes", "Marco Reyes", "Bro still on for dinner at 7?", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#0084FF"),
                        NotifPacket("m2", BtProtocol.TYPE_NOTIFICATION, "com.whatsapp", "WhatsApp", "Sarah", "BYD Seal 5 PH", "Anyone tried OverDrive sentry?", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#25D366"),
                        NotifPacket("m3", BtProtocol.TYPE_NOTIFICATION, "com.viber.voip", "Viber", "Boss Alex", "Work Team", "Client approved the proposal!", canReply = true, category = BtProtocol.CAT_CHAT, accentHex = "#7360F2"),
                        NotifPacket("m4", BtProtocol.TYPE_NOTIFICATION, "com.grabtaxi.passenger", "Grab", "GrabFood", "GrabFood", "Driver is 5 mins away.", category = BtProtocol.CAT_DELIVERY, accentHex = "#00B14F"),
                        NotifPacket("m5", BtProtocol.TYPE_NOTIFICATION, "com.globe.gcash.android", "GCash", "GCash", "Payment Received", "Received PHP 1,500.00. OTP ••••••", forcePrivate = true, allowTts = false, category = BtProtocol.CAT_BANK, accentHex = "#007DFE"),
                        NotifPacket("m6", BtProtocol.TYPE_NOTIFICATION, "com.google.android.gm", "Gmail", "ACMobility BYD", "PMS Reminder", "Seal 5 DM-i schedule confirmed.", category = BtProtocol.CAT_GENERAL, accentHex = "#EA4335")
                    ),
                    delayMs = 850L
                )
            }
            ACTION_SIMULATE_HANDSHAKE -> {
                CarNotifStore.updateServerState(
                    status = ServerStatus.CONNECTED,
                    handshakeVerified = true,
                    peerName = "Xiaomi 17 Pro Max",
                    peerAppCount = 12,
                    phoneBatteryPct = 84,
                    phoneCharging = true,
                    lastHeartbeatMs = System.currentTimeMillis(),
                    detail = "Handshake OK • Xiaomi 17 Pro Max • 84%⚡ (12 apps)"
                )
                BydNotifyWidgetProvider.refreshAll(this)
            }
            ACTION_SEND_REPLY -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY).orEmpty()
                val text = intent.getStringExtra(EXTRA_REPLY_TEXT).orEmpty()
                if (key.isNotBlank() && text.isNotBlank()) {
                    scope.launch { sendToClient(NotifPacket.reply(key, text)) }
                }
            }
            ACTION_SEND_DND -> {
                val until = intent.getLongExtra(EXTRA_DND_UNTIL, 0L)
                CarSettingsStore.get(this).setDndUntilMs(until)
                scope.launch { sendToClient(NotifPacket.dnd(until)) }
            }
            ACTION_SEND_CAR_ALERT -> {
                val title = intent.getStringExtra(EXTRA_ALERT_TITLE) ?: "BYD OverDrive Alert"
                val text = intent.getStringExtra(EXTRA_ALERT_TEXT) ?: "Sentry motion detected."
                scope.launch { sendToClient(NotifPacket.carAlert(title, text)) }
            }
            ACTION_SPEAK_ID -> {
                val id = intent.getStringExtra(EXTRA_PACKET_ID)
                val packet = CarNotifStore.history.value.firstOrNull { it.id == id }
                if (packet != null) {
                    ttsSpeaker.speakNotification(packet, privacyMode = false, forceFull = true)
                }
            }
            ACTION_STOP_SPEAK -> {
                burstJob?.cancel()
                ttsSpeaker.stopSpeaking()
                overlayManager.dismiss()
            }
        }
        return START_STICKY
    }

    private fun runDebugBurst(packets: List<NotifPacket>, delayMs: Long) {
        burstJob?.cancel()
        burstJob = scope.launch {
            for ((idx, pkt) in packets.withIndex()) {
                if (!isActive) break
                handleIncomingNotification(
                    pkt.copy(
                        id = "${pkt.id}-${System.currentTimeMillis()}-$idx",
                        timestamp = System.currentTimeMillis()
                    )
                )
                delay(delayMs)
            }
        }
    }

    override fun onDestroy() {
        burstJob?.cancel()
        acceptJob?.cancel()
        closeQuietly()
        overlayManager.dismiss()
        ttsSpeaker.shutdown()
        chimePlayer.release()
        scope.cancel()
        CarNotifStore.updateServerState(ServerStatus.STOPPED, "Receiver stopped")
        BydNotifyWidgetProvider.refreshAll(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    private fun startServerLoop() {
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch {
            while (isActive) {
                val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = btManager?.adapter
                if (adapter == null || !adapter.isEnabled) {
                    CarNotifStore.updateServerState(ServerStatus.STOPPED, "Turn on Car Bluetooth")
                    delay(3000L)
                    continue
                }

                try {
                    val nowMs = System.currentTimeMillis()
                    if (lockoutUntilMs > nowMs) {
                        val rem = ((lockoutUntilMs - nowMs) / 1000L).coerceAtLeast(1L)
                        CarNotifStore.updateServerState(ServerStatus.STOPPED, "Security Lockout (${rem}s) — unauthorized attempts")
                        delay(2000L)
                        continue
                    }

                    val srv = adapter.listenUsingRfcommWithServiceRecord(
                        BtProtocol.SERVICE_NAME,
                        BtProtocol.SERVICE_UUID
                    )
                    serverSocket = srv
                    CarNotifStore.updateServerState(ServerStatus.LISTENING, "Listening on Bluetooth — open Phone app")
                    BydNotifyWidgetProvider.refreshAll(this@BtServerService)
                    updateNotification("Listening for phone...")

                    val sock = srv.accept()
                    val remoteMac = runCatching { sock.remoteDevice?.address.orEmpty() }.getOrDefault("")
                    val settingsNow = CarSettingsStore.get(this@BtServerService).settings.value
                    if (settingsNow.lockedPhoneMac.isNotBlank() &&
                        !remoteMac.equals(settingsNow.lockedPhoneMac, ignoreCase = true)
                    ) {
                        runCatching { sock.close() }
                        failedAuthAttempts++
                        DiagLog.i("SEC", "Blocked unauthorized MAC $remoteMac (attempt $failedAuthAttempts/3)")
                        if (failedAuthAttempts >= 3) {
                            lockoutUntilMs = System.currentTimeMillis() + 60_000L
                            failedAuthAttempts = 0
                            DiagLog.i("SEC", "60s security lockout triggered")
                        }
                        CarNotifStore.updateServerState(
                            ServerStatus.LISTENING,
                            "Blocked unauthorized device ($remoteMac)"
                        )
                        continue
                    }
                    failedAuthAttempts = 0
                    DiagLog.i("BT", "Accepted connection from $remoteMac")

                    synchronized(writeLock) {
                        clientSocket = sock
                        clientOutput = BufferedOutputStream(sock.outputStream)
                    }
                    runCatching { srv.close() }
                    serverSocket = null

                    val peerName = runCatching {
                        sock.remoteDevice?.name ?: remoteMac.ifBlank { "Phone" }
                    }.getOrDefault("Phone")

                    CarNotifStore.updateServerState(
                        status = ServerStatus.CONNECTED,
                        handshakeVerified = false,
                        peerName = peerName,
                        detail = "Connected to $peerName — awaiting handshake..."
                    )
                    readClientLoop(sock, peerName, remoteMac)
                    if (CarSettingsStore.get(this@BtServerService).settings.value.autoClearOnDisconnect) {
                        CarNotifStore.clearHistory()
                        DiagLog.i("PRIV", "Auto-cleared notification history on disconnect")
                    }
                } catch (_: SecurityException) {
                    CarNotifStore.updateServerState(ServerStatus.STOPPED, "Grant Bluetooth permission")
                    delay(4000L)
                } catch (_: Exception) {
                    delay(2000L)
                } finally {
                    closeQuietly()
                }
            }
        }
    }

    private fun readClientLoop(sock: BluetoothSocket, fallbackPeer: String, remoteMac: String) {
        val store = CarSettingsStore.get(this)
        val pairKey = store.settings.value.pairingKeyBase64
        val reqEnc = store.settings.value.requireEncryption
        sessionEncrypted = false

        BufferedReader(InputStreamReader(sock.inputStream, StandardCharsets.UTF_8)).use { reader ->
            while (true) {
                val rawLine = reader.readLine() ?: break
                val line = if (SecureSession.isEncryptedFrame(rawLine)) {
                    val dec = SecureSession.decryptLine(rawLine, pairKey)
                    if (dec == null) {
                        failedAuthAttempts++
                        DiagLog.i("SEC", "AES-256-GCM decrypt failed from $remoteMac ($failedAuthAttempts/3)")
                        if (failedAuthAttempts >= 3) {
                            lockoutUntilMs = System.currentTimeMillis() + 60_000L
                            failedAuthAttempts = 0
                        }
                        break
                    }
                    sessionEncrypted = true
                    dec
                } else {
                    if (reqEnc) {
                        DiagLog.i("SEC", "Rejected unencrypted frame (encryption required)")
                        break
                    }
                    rawLine
                }

                val packet = NotifPacket.fromJsonLine(line) ?: continue
                when (packet.type) {
                    BtProtocol.TYPE_HELLO -> {
                        val carName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                        sendToClient(NotifPacket.helloAck(carName))
                        val phoneName = packet.deviceName.ifBlank { fallbackPeer }
                        if (store.settings.value.autoLockPhone &&
                            store.settings.value.lockedPhoneMac.isBlank() &&
                            remoteMac.isNotBlank()
                        ) {
                            store.pinPhone(remoteMac, phoneName)
                        }
                        val bat = if (packet.batteryPct >= 0) " • ${packet.batteryPct}%${if (packet.isCharging) "⚡" else ""}" else ""
                        val encTag = if (sessionEncrypted) " • AES-256" else ""
                        val lockTag = if (store.settings.value.lockedPhoneMac.isNotBlank()) " 🔒" else ""
                        DiagLog.i("BT", "Handshake OK: $phoneName$bat$encTag")
                        CarNotifStore.updateServerState(
                            status = ServerStatus.CONNECTED,
                            handshakeVerified = true,
                            peerName = phoneName,
                            peerAppCount = packet.appCount,
                            phoneBatteryPct = packet.batteryPct,
                            phoneCharging = packet.isCharging,
                            lastHeartbeatMs = System.currentTimeMillis(),
                            detail = "Handshake OK$lockTag$encTag • $phoneName$bat (${packet.appCount} apps)"
                        )
                        BydNotifyWidgetProvider.refreshAll(this)
                        updateNotification("Handshake OK • $phoneName$bat")
                    }
                    BtProtocol.TYPE_PING -> {
                        CarNotifStore.updateHeartbeat(packet.batteryPct, packet.isCharging)
                        sendToClient(NotifPacket.pong(packet.timestamp))
                        BydNotifyWidgetProvider.refreshAll(this)
                    }
                    BtProtocol.TYPE_NOTIFICATION -> {
                        handleIncomingNotification(packet)
                    }
                }
            }
        }
    }

    private fun sendToClient(packet: NotifPacket) {
        synchronized(writeLock) {
            val out = clientOutput ?: return
            val plain = packet.toJsonLine()
            val wire = if (sessionEncrypted) {
                val key = CarSettingsStore.get(this).settings.value.pairingKeyBase64
                SecureSession.encryptLine(plain, key) ?: return
            } else {
                plain
            }
            runCatching {
                out.write(wire.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
        }
    }

    private fun handleIncomingNotification(packet: NotifPacket) {
        if (CarNotifStore.isConversationMuted(packet)) {
            DiagLog.i("MUTE", "Snoozed alert from ${packet.appName} / ${packet.title}")
            return
        }
        CarNotifStore.addNotification(packet)
        BydNotifyWidgetProvider.refreshAll(this)
        val settings = CarSettingsStore.get(this).settings.value
        val effectivePrivate = settings.privacyMode || packet.forcePrivate
        if (settings.bannerEnabled) {
            overlayManager.show(packet, settings)
        }
        if (settings.chimeEnabled) {
            chimePlayer.playForCategory(packet.category)
        }
        if (settings.ttsEnabled && packet.allowTts) {
            ttsSpeaker.speakNotification(packet, privacyMode = effectivePrivate, speed = settings.ttsSpeed)
        }
    }

    private fun closeQuietly() {
        synchronized(writeLock) {
            runCatching { clientOutput?.close() }
            clientOutput = null
            runCatching { clientSocket?.close() }
            clientSocket = null
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun startForegroundSafe(text: String) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, CarMainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("BYD Notify Receiver")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "BYD Bluetooth Receiver", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "byd_bt_receiver"
        private const val NOTIF_ID = 2001
        const val ACTION_TEST_BANNER = "com.bydbtnotify.car.TEST_BANNER"
        const val ACTION_TEST_CALL = "com.bydbtnotify.car.TEST_CALL"
        const val ACTION_BURST_SAME_APP = "com.bydbtnotify.car.BURST_SAME_APP"
        const val ACTION_BURST_MULTI_APP = "com.bydbtnotify.car.BURST_MULTI_APP"
        const val ACTION_SIMULATE_HANDSHAKE = "com.bydbtnotify.car.SIMULATE_HANDSHAKE"
        const val ACTION_SEND_REPLY = "com.bydbtnotify.car.SEND_REPLY"
        const val ACTION_SEND_DND = "com.bydbtnotify.car.SEND_DND"
        const val ACTION_SEND_CAR_ALERT = "com.bydbtnotify.car.SEND_CAR_ALERT"
        const val ACTION_SPEAK_ID = "com.bydbtnotify.car.SPEAK_ID"
        const val ACTION_STOP_SPEAK = "com.bydbtnotify.car.STOP_SPEAK"
        const val EXTRA_PACKET_ID = "packet_id"
        const val EXTRA_NOTIF_KEY = "notif_key"
        const val EXTRA_REPLY_TEXT = "reply_text"
        const val EXTRA_DND_UNTIL = "dnd_until"
        const val EXTRA_ALERT_TITLE = "alert_title"
        const val EXTRA_ALERT_TEXT = "alert_text"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BtServerService::class.java))
        }

        fun sendAction(context: Context, action: String) {
            context.startForegroundService(Intent(context, BtServerService::class.java).apply { this.action = action })
        }

        fun speakPacket(context: Context, packetId: String) {
            context.startForegroundService(Intent(context, BtServerService::class.java).apply {
                action = ACTION_SPEAK_ID
                putExtra(EXTRA_PACKET_ID, packetId)
            })
        }

        fun sendReply(context: Context, notifKey: String, replyText: String) {
            context.startForegroundService(Intent(context, BtServerService::class.java).apply {
                action = ACTION_SEND_REPLY
                putExtra(EXTRA_NOTIF_KEY, notifKey)
                putExtra(EXTRA_REPLY_TEXT, replyText)
            })
        }

        fun setDndUntil(context: Context, untilMs: Long) {
            context.startForegroundService(Intent(context, BtServerService::class.java).apply {
                action = ACTION_SEND_DND
                putExtra(EXTRA_DND_UNTIL, untilMs)
            })
        }

        fun sendCarAlertToPhone(context: Context, title: String, text: String) {
            context.startForegroundService(Intent(context, BtServerService::class.java).apply {
                action = ACTION_SEND_CAR_ALERT
                putExtra(EXTRA_ALERT_TITLE, title)
                putExtra(EXTRA_ALERT_TEXT, text)
            })
        }
    }
}
