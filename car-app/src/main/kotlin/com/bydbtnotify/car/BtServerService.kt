package com.bydbtnotify.car

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class BootStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            BtServerService.start(context)
        }
    }
}

class BtServerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    @Volatile
    private var clientSocket: BluetoothSocket? = null

    private lateinit var ttsSpeaker: TtsSpeaker
    private lateinit var overlayManager: HeadsUpOverlayManager

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundSafe("Waiting for Xiaomi phone over Bluetooth...")

        ttsSpeaker = TtsSpeaker(this)
        overlayManager = HeadsUpOverlayManager(this) { packet ->
            ttsSpeaker.speakNotification(packet, privacyMode = false, forceFull = true)
        }

        startServerLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TEST_BANNER -> {
                val sample = NotifPacket(
                    id = "demo-${System.currentTimeMillis()}",
                    type = BtProtocol.TYPE_NOTIFICATION,
                    packageName = "com.whatsapp",
                    appName = "WhatsApp",
                    title = "Sample Message",
                    text = "Hey! Are you on your way? See you at the parking lot."
                )
                handleIncomingNotification(sample)
            }
            ACTION_SPEAK_ID -> {
                val id = intent.getStringExtra(EXTRA_PACKET_ID)
                val packet = CarNotifStore.history.value.firstOrNull { it.id == id }
                if (packet != null) {
                    ttsSpeaker.speakNotification(packet, privacyMode = false, forceFull = true)
                }
            }
            ACTION_STOP_SPEAK -> {
                ttsSpeaker.stopSpeaking()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        acceptJob?.cancel()
        closeQuietly()
        overlayManager.dismiss()
        ttsSpeaker.shutdown()
        scope.cancel()
        CarNotifStore.updateServerState(ServerStatus.STOPPED, "Receiver stopped")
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
                    val srv = adapter.listenUsingRfcommWithServiceRecord(
                        BtProtocol.SERVICE_NAME,
                        BtProtocol.SERVICE_UUID
                    )
                    serverSocket = srv
                    CarNotifStore.updateServerState(
                        ServerStatus.LISTENING,
                        "Listening on Bluetooth — open Phone app"
                    )
                    updateNotification("Listening for phone...")

                    val sock = srv.accept()
                    clientSocket = sock
                    // Close listening socket while a client is connected
                    try {
                        srv.close()
                    } catch (_: Exception) {
                    }
                    serverSocket = null

                    val peerName = try {
                        sock.remoteDevice?.name ?: sock.remoteDevice?.address ?: "Phone"
                    } catch (_: SecurityException) {
                        "Phone"
                    }
                    CarNotifStore.updateServerState(
                        ServerStatus.CONNECTED,
                        "Connected to $peerName",
                        peerName
                    )
                    updateNotification("Connected to $peerName")

                    readClientLoop(sock)
                } catch (_: SecurityException) {
                    CarNotifStore.updateServerState(
                        ServerStatus.STOPPED,
                        "Grant Bluetooth permission in Car app"
                    )
                    delay(4000L)
                } catch (_: Exception) {
                    delay(2000L)
                } finally {
                    closeQuietly()
                }
            }
        }
    }

    private fun readClientLoop(sock: BluetoothSocket) {
        BufferedReader(InputStreamReader(sock.inputStream, StandardCharsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val packet = NotifPacket.fromJsonLine(line) ?: continue
                if (packet.type == BtProtocol.TYPE_NOTIFICATION) {
                    handleIncomingNotification(packet)
                }
            }
        }
    }

    private fun handleIncomingNotification(packet: NotifPacket) {
        CarNotifStore.addNotification(packet)
        val settings = CarSettingsStore.get(this).settings.value
        if (settings.bannerEnabled) {
            overlayManager.show(packet, privacyMode = settings.privacyMode)
        }
        if (settings.ttsEnabled) {
            ttsSpeaker.speakNotification(packet, privacyMode = settings.privacyMode)
        }
    }

    private fun closeQuietly() {
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientSocket = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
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
            this,
            0,
            Intent(this, CarMainActivity::class.java),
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
        val channel = NotificationChannel(
            CHANNEL_ID,
            "BYD Bluetooth Receiver",
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "byd_bt_receiver"
        private const val NOTIF_ID = 2001
        const val ACTION_TEST_BANNER = "com.bydbtnotify.car.TEST_BANNER"
        const val ACTION_SPEAK_ID = "com.bydbtnotify.car.SPEAK_ID"
        const val ACTION_STOP_SPEAK = "com.bydbtnotify.car.STOP_SPEAK"
        const val EXTRA_PACKET_ID = "packet_id"

        fun start(context: Context) {
            val intent = Intent(context, BtServerService::class.java)
            context.startForegroundService(intent)
        }

        fun sendTest(context: Context) {
            val intent = Intent(context, BtServerService::class.java).apply {
                action = ACTION_TEST_BANNER
            }
            context.startForegroundService(intent)
        }

        fun speakPacket(context: Context, packetId: String) {
            val intent = Intent(context, BtServerService::class.java).apply {
                action = ACTION_SPEAK_ID
                putExtra(EXTRA_PACKET_ID, packetId)
            }
            context.startForegroundService(intent)
        }

        fun stopSpeaking(context: Context) {
            val intent = Intent(context, BtServerService::class.java).apply {
                action = ACTION_STOP_SPEAK
            }
            context.startForegroundService(intent)
        }
    }
}
