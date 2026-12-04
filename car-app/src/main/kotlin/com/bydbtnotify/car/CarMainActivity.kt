package com.bydbtnotify.car

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bydbtnotify.shared.NotifPacket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CarMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = darkColorScheme(
                primary = Color(0xFF38BDF8),
                onPrimary = Color(0xFF082F49),
                secondary = Color(0xFF34D399),
                background = Color(0xFF090F1D),
                surface = Color(0xFF111827),
                surfaceVariant = Color(0xFF1E293B)
            )
            MaterialTheme(colorScheme = colors) {
                Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
                    CarTabletDashboard()
                }
            }
        }
    }
}

@Composable
private fun CarTabletDashboard() {
    val context = LocalContext.current
    val settingsStore = remember { CarSettingsStore.get(context) }
    val settings by settingsStore.settings.collectAsState()
    val serverState by CarNotifStore.serverState.collectAsState()
    val history by CarNotifStore.history.collectAsState()

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasBtPerm by remember { mutableStateOf(hasCarBtPermission(context)) }
    var showDebugDialog by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = hasCarBtPermission(context)
        if (hasBtPerm) BtServerService.start(context)
    }

    LaunchedEffect(Unit) {
        hasOverlay = Settings.canDrawOverlays(context)
        hasBtPerm = hasCarBtPermission(context)
        if (hasBtPerm) {
            BtServerService.start(context)
        } else {
            permLauncher.launch(requiredCarPermissions())
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // LEFT PANE: Big Automotive Control Panel
        Column(
            modifier = Modifier
                .weight(0.44f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = when {
                        serverState.handshakeVerified -> Color(0xFF065F46)
                        serverState.status == ServerStatus.CONNECTED -> Color(0xFF0E7490)
                        serverState.status == ServerStatus.LISTENING -> Color(0xFF1E3A8A)
                        else -> Color(0xFF334155)
                    }
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            serverState.handshakeVerified -> Icons.Default.Verified
                            serverState.status == ServerStatus.CONNECTED -> Icons.Default.BluetoothConnected
                            else -> Icons.AutoMirrored.Filled.BluetoothSearching
                        },
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (serverState.handshakeVerified) "BYD NOTIFY • VERIFIED" else "BYD NOTIFY",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = serverState.detail,
                            fontSize = 16.sp,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!hasOverlay) {
                BigActionButton(
                    title = "ALLOW FLOATING BANNER",
                    subtitle = "Tap to grant Display Over Other Apps",
                    icon = Icons.Default.Layers,
                    containerColor = Color(0xFFD97706),
                    contentColor = Color.White,
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                )
            }

            if (!hasBtPerm) {
                BigActionButton(
                    title = "GRANT BLUETOOTH ACCESS",
                    subtitle = "Required to receive notifications",
                    icon = Icons.AutoMirrored.Filled.BluetoothSearching,
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White,
                    onClick = { permLauncher.launch(requiredCarPermissions()) }
                )
            }

            BigToggleCard(
                title = "FLOATING BANNER",
                subtitle = if (settings.bannerEnabled) "ON — Pops up over any app" else "OFF — History list only",
                icon = if (settings.bannerEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                enabled = settings.bannerEnabled,
                activeColor = Color(0xFF0284C7),
                onClick = {
                    hasOverlay = Settings.canDrawOverlays(context)
                    settingsStore.setBannerEnabled(!settings.bannerEnabled)
                }
            )

            BigToggleCard(
                title = "VOICE READ-ALOUD",
                subtitle = if (settings.ttsEnabled) "ON — Speaks incoming alerts" else "OFF — Silent mode",
                icon = if (settings.ttsEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                enabled = settings.ttsEnabled,
                activeColor = Color(0xFF059669),
                onClick = { settingsStore.setTtsEnabled(!settings.ttsEnabled) }
            )

            BigToggleCard(
                title = "PRIVACY MODE",
                subtitle = if (settings.privacyMode) "ON — Sender shown, text hidden" else "OFF — Shows full message",
                icon = if (settings.privacyMode) Icons.Default.Lock else Icons.Default.LockOpen,
                enabled = settings.privacyMode,
                activeColor = Color(0xFF7C3AED),
                onClick = { settingsStore.setPrivacyMode(!settings.privacyMode) }
            )

            Spacer(Modifier.weight(1f))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        hasOverlay = Settings.canDrawOverlays(context)
                        showDebugDialog = true
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(68.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("DEBUG / BURST", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                        CarNotifStore.clearHistory()
                    },
                    modifier = Modifier
                        .weight(0.8f)
                        .height(68.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("CLEAR", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // RIGHT PANE: Large Scrollable Notification Feed
        Column(
            modifier = Modifier
                .weight(0.56f)
                .fillMaxHeight()
                .background(Color(0xFF111827), RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Text(
                text = "RECENT NOTIFICATIONS (${history.size})",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8)
            )
            Spacer(Modifier.height(14.dp))

            if (history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = Color(0xFF475569),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "No notifications yet",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF94A3B8)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap DEBUG / BURST to test single alerts & notification storms",
                            fontSize = 17.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(history, key = { it.id }) { item ->
                        CarNotificationCard(
                            packet = item,
                            privacyMode = settings.privacyMode,
                            onSpeak = { BtServerService.speakPacket(context, item.id) }
                        )
                    }
                }
            }
        }
    }

    if (showDebugDialog) {
        AlertDialog(
            onDismissRequest = { showDebugDialog = false },
            title = { Text("Debug & Stress-Test Scenarios", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DebugScenarioButton("SINGLE TEST ALERT (WhatsApp • Juan)", Color(0xFF0284C7)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_TEST_BANNER)
                    }
                    DebugScenarioButton("SAME-APP BURST (5x Messenger Group)", Color(0xFF7C3AED)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_BURST_SAME_APP)
                    }
                    DebugScenarioButton("MULTI-APP STORM (6x Mixed Apps)", Color(0xFF059669)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_BURST_MULTI_APP)
                    }
                    DebugScenarioButton("SIMULATE PHONE HANDSHAKE", Color(0xFF0F766E)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_SIMULATE_HANDSHAKE)
                    }
                    DebugScenarioButton("STOP VOICE & CANCEL BURST", Color(0xFFB91C1C)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDebugDialog = false }) {
                    Text("CLOSE", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DebugScenarioButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BigToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (enabled) activeColor else Color(0xFF1E293B),
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    subtitle,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BigActionButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 14.sp, color = contentColor.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun CarNotificationCard(
    packet: NotifPacket,
    privacyMode: Boolean,
    onSpeak: () -> Unit
) {
    var revealed by remember(packet.id, privacyMode) { mutableStateOf(!privacyMode) }
    val timeStr = remember(packet.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(packet.timestamp))
    }
    val sender = packet.sender.ifBlank { packet.title.ifBlank { packet.appName } }
    val headerLine = if (packet.title.isNotBlank() && !packet.title.equals(sender, ignoreCase = true)) {
        "$sender • ${packet.title}"
    } else {
        sender
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = packet.appName.ifBlank { "App" }.uppercase(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF38BDF8)
                )
                Text(
                    text = timeStr,
                    fontSize = 15.sp,
                    color = Color(0xFF94A3B8)
                )
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = headerLine,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (revealed) {
                    packet.text.ifBlank { "(No message text)" }
                } else {
                    "Message hidden (Privacy Mode ON)"
                },
                fontSize = 19.sp,
                color = if (revealed) Color(0xFFE2E8F0) else Color(0xFFFBBF24),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onSpeak,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SPEAK", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }

                if (privacyMode) {
                    OutlinedButton(
                        onClick = { revealed = !revealed },
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (revealed) "HIDE" else "REVEAL", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun requiredCarPermissions(): Array<String> {
    val list = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        list.add(Manifest.permission.BLUETOOTH_CONNECT)
        list.add(Manifest.permission.BLUETOOTH_SCAN)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        list.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return list.toTypedArray()
}

private fun hasCarBtPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}
