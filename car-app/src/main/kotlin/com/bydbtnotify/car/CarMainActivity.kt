package com.bydbtnotify.car

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.NotifPacket
import com.bydbtnotify.shared.SecureSession
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CarMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CarNotifStore.markAllRead()
        setContent {
            val settingsStore = remember { CarSettingsStore.get(this) }
            val settings by settingsStore.settings.collectAsState()
            val isDark = settings.isDarkNow()
            val tokens = remember(settings.designSystem, isDark, settings.accentPreset) {
                UiStyleTokens.resolve(settings.designSystem, isDark, settings.accentPreset)
            }
            MaterialTheme(colorScheme = tokens.colorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = tokens.colorScheme.background) {
                    CarTabletDashboard(isDark = isDark, tokens = tokens)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        CarNotifStore.markAllRead()
    }

    // Steering-wheel / media key shortcut: read latest notification aloud
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            val latest = CarNotifStore.history.value.firstOrNull()
            if (latest != null) {
                BtServerService.speakPacket(this, latest.id)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun CarTabletDashboard(isDark: Boolean, tokens: DesignTokens) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val settingsStore = remember { CarSettingsStore.get(context) }
    val settings by settingsStore.settings.collectAsState()
    val serverState by CarNotifStore.serverState.collectAsState()
    val history by CarNotifStore.history.collectAsState()

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasBtPerm by remember { mutableStateOf(hasCarBtPermission(context)) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = hasCarBtPermission(context)
        if (hasBtPerm) BtServerService.start(context)
    }

    LaunchedEffect(Unit) {
        hasOverlay = Settings.canDrawOverlays(context)
        hasBtPerm = hasCarBtPermission(context)
        if (hasBtPerm) BtServerService.start(context) else permLauncher.launch(requiredCarPermissions())
    }

    val dndActive = settings.dndUntilMs > System.currentTimeMillis()

    val controlsPane: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = when {
                        serverState.handshakeVerified -> Color(0xFF065F46)
                        serverState.status == ServerStatus.CONNECTED -> tokens.primaryBg
                        serverState.status == ServerStatus.LISTENING -> tokens.primaryBg
                        else -> Color(0xFF334155)
                    }
                ),
                shape = RoundedCornerShape(tokens.cardCorner),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (serverState.handshakeVerified) Icons.Default.CheckCircle else Icons.Default.Notifications,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val bat = if (serverState.phoneBatteryPct >= 0) {
                            " • ${serverState.phoneBatteryPct}%${if (serverState.phoneCharging) "⚡" else ""}"
                        } else ""
                        Text(
                            text = "BYD NOTIFY • ${settings.designSystem.shortName}$bat",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = serverState.detail,
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.94f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { showQrDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Black.copy(alpha = 0.3f), contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) { Text("PAIR QR", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
            }

            if (!hasOverlay) {
                BigActionButton("ALLOW FLOATING BANNER", "Grant Display Over Other Apps", Color(0xFF92400E)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                }
            }

            if (!hasBtPerm) {
                BigActionButton("GRANT BLUETOOTH ACCESS", "Required to receive notifications", Color(0xFF991B1B)) {
                    permLauncher.launch(requiredCarPermissions())
                }
            }

            BigToggleCard(
                title = "FLOATING BANNER",
                subtitle = if (settings.bannerEnabled) "${settings.bannerPosition.name.replace('_', ' ')} • ${if (settings.compactTicker) "Ticker" else "Stacked"}" else "OFF — History only",
                badge = if (settings.bannerEnabled) "🔔" else "🔕",
                enabled = settings.bannerEnabled,
                activeColor = tokens.primaryBg,
                corner = tokens.buttonCorner,
                onClick = {
                    hasOverlay = Settings.canDrawOverlays(context)
                    settingsStore.setBannerEnabled(!settings.bannerEnabled)
                }
            )

            BigToggleCard(
                title = "VOICE READ-ALOUD",
                subtitle = if (settings.ttsEnabled) "ON • ${settings.ttsSpeed}x • EN/Taglish" else "OFF • ${if (settings.chimeEnabled) "Chime only" else "Silent"}",
                badge = if (settings.ttsEnabled) "🔊" else "🔇",
                enabled = settings.ttsEnabled,
                activeColor = Color(0xFF065F46),
                corner = tokens.buttonCorner,
                onClick = { settingsStore.setTtsEnabled(!settings.ttsEnabled) }
            )

            BigToggleCard(
                title = "PRIVACY MODE",
                subtitle = if (settings.privacyMode) "ON — Sender shown, text hidden" else "OFF — Shows full message",
                badge = if (settings.privacyMode) "🔒" else "🔓",
                enabled = settings.privacyMode,
                activeColor = Color(0xFF5B21B6),
                corner = tokens.buttonCorner,
                onClick = { settingsStore.setPrivacyMode(!settings.privacyMode) }
            )

            BigToggleCard(
                title = if (dndActive) "DND DRIVING: ON" else "DND DRIVING (15m)",
                subtitle = if (dndActive) "Silences non-VIP alerts on phone" else "Tap to pause non-VIP alerts",
                badge = "⛔",
                enabled = dndActive,
                activeColor = Color(0xFF78350F),
                corner = tokens.buttonCorner,
                onClick = {
                    val nextUntil = if (dndActive) 0L else System.currentTimeMillis() + 15 * 60_000L
                    BtServerService.setDndUntil(context, nextUntil)
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showSettingsDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.primaryBg, contentColor = tokens.primaryFg),
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("OPTIONS", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        hasOverlay = Settings.canDrawOverlays(context)
                        showDebugDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF115E59), contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("DEBUG", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                        CarNotifStore.clearHistory()
                    },
                    modifier = Modifier.weight(0.75f).height(62.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear", modifier = Modifier.size(22.dp))
                }
            }
        }
    }

    val feedPane: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.colorScheme.surface, RoundedCornerShape(tokens.cardCorner))
                .border(tokens.cardBorderWidth, tokens.cardBorderColor, RoundedCornerShape(tokens.cardCorner))
                .padding(16.dp)
        ) {
            Text(
                text = "RECENT NOTIFICATIONS (${history.size})",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
            )
            Spacer(Modifier.height(10.dp))

            if (history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🔔", fontSize = 42.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("No notifications yet", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        Text("Tap PAIR QR to link phone or DEBUG to test bursts", fontSize = 15.sp, color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155))
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(history, key = { it.id }) { item ->
                        CarNotificationCard(
                            packet = item,
                            privacyMode = settings.privacyMode || item.forcePrivate,
                            isDark = isDark,
                            defaultQuickReply = settings.quickReply1,
                            onSpeak = { BtServerService.speakPacket(context, item.id) },
                            onQuickReply = { replyText ->
                                BtServerService.sendReply(context, item.notifKey, replyText)
                                Toast.makeText(context, "Sent: $replyText", Toast.LENGTH_SHORT).show()
                            },
                            onMute1h = {
                                CarNotifStore.muteConversationFor1Hour(item)
                                Toast.makeText(context, "Muted ${item.title} for 1 hour", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }

    if (isPortrait) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.weight(0.48f).fillMaxWidth()) { controlsPane() }
            Box(Modifier.weight(0.52f).fillMaxWidth()) { feedPane() }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (settings.swapColumns) {
                Box(Modifier.weight(0.55f).fillMaxHeight()) { feedPane() }
                Box(Modifier.weight(0.45f).fillMaxHeight()) { controlsPane() }
            } else {
                Box(Modifier.weight(0.45f).fillMaxHeight()) { controlsPane() }
                Box(Modifier.weight(0.55f).fillMaxHeight()) { feedPane() }
            }
        }
    }

    if (showQrDialog) {
        QrPairDialog(context = context, store = settingsStore, settings = settings, onDismiss = { showQrDialog = false })
    }

    if (showDebugDialog) {
        DebugStressDialog(context = context, onDismiss = { showDebugDialog = false })
    }

    if (showSettingsDialog) {
        CarOptionsDialog(store = settingsStore, settings = settings, onDismiss = { showSettingsDialog = false })
    }
}

@SuppressLint("MissingPermission", "HardwareIds")
@Composable
private fun QrPairDialog(context: Context, store: CarSettingsStore, settings: CarSettings, onDismiss: () -> Unit) {
    val btManager = remember { context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager }
    val detectedMac = remember {
        runCatching { btManager?.adapter?.address }.getOrNull().orEmpty().takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" } ?: ""
    }
    var macInput by remember { mutableStateOf(detectedMac) }
    val carName = remember { "${Build.MANUFACTURER} ${Build.MODEL}".trim() }
    val uri = remember(macInput, settings.pairingKeyBase64) {
        SecureSession.encodeQrUri(macInput.ifBlank { "PAIR_IN_BT_SETTINGS" }, settings.pairingKeyBase64, carName)
    }
    val qrBitmap = remember(uri) { QrGenerator.generate(uri, 380) }
    val fp = remember(settings.pairingKeyBase64) { SecureSession.fingerprint6(settings.pairingKeyBase64) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scan QR on Xiaomi Phone (AES-256)", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (qrBitmap != null) {
                    Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(12.dp)) {
                        Image(bitmap = qrBitmap, contentDescription = "Pairing QR Code", modifier = Modifier.size(220.dp))
                    }
                }
                Text("Key Fingerprint: $fp • AES-256-GCM", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (detectedMac.isBlank()) {
                    OutlinedTextField(
                        value = macInput,
                        onValueChange = { macInput = it },
                        label = { Text("Car Bluetooth MAC (from Settings > About)") },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("PairURI", uri))
                            Toast.makeText(context, "Pair URI copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copy Code") }
                    OutlinedButton(
                        onClick = {
                            store.regeneratePairingKey()
                            Toast.makeText(context, "New AES-256 key generated!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Rotate Key") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", fontSize = 17.sp, fontWeight = FontWeight.Bold) } }
    )
}

@Composable
private fun DebugStressDialog(context: Context, onDismiss: () -> Unit) {
    var showLogs by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (showLogs) "Diagnostic Log (200-Line Cap)" else "Debug & Stress-Test Scenarios", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            if (showLogs) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = DiagLog.dump(),
                        fontSize = 13.sp,
                        modifier = Modifier.height(260.dp).verticalScroll(rememberScrollState())
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("DiagLog", DiagLog.dump()))
                            Toast.makeText(context, "Log copied!", Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.weight(1f)) { Text("Copy Log") }
                        OutlinedButton(onClick = { DiagLog.clear(); showLogs = false }, modifier = Modifier.weight(1f)) { Text("Clear") }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    DebugScenarioButton("SINGLE ALERT (WhatsApp • Replyable)", Color(0xFF075985)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_TEST_BANNER)
                    }
                    DebugScenarioButton("SAME-APP BURST (5x Messenger Group)", Color(0xFF5B21B6)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_BURST_SAME_APP)
                    }
                    DebugScenarioButton("MULTI-APP STORM (6x Mixed + GCash)", Color(0xFF065F46)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_BURST_MULTI_APP)
                    }
                    DebugScenarioButton("INCOMING VOIP CALL (Messenger)", Color(0xFF78350F)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_TEST_CALL)
                    }
                    DebugScenarioButton("SIMULATE HANDSHAKE (84%⚡)", Color(0xFF115E59)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_SIMULATE_HANDSHAKE)
                    }
                    DebugScenarioButton("VIEW DIAGNOSTIC LOG", Color(0xFF334155)) { showLogs = true }
                    DebugScenarioButton("STOP VOICE & DISMISS ALL", Color(0xFF991B1B)) {
                        onDismiss(); BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", fontSize = 17.sp) } }
    )
}

@Composable
private fun CarOptionsDialog(store: CarSettingsStore, settings: CarSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var otaStatus by remember { mutableStateOf("") }
    var otaRelease by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var otaBusy by remember { mutableStateOf(false) }
    var r1 by remember(settings.quickReply1) { mutableStateOf(settings.quickReply1) }
    var r2 by remember(settings.quickReply2) { mutableStateOf(settings.quickReply2) }
    var r3 by remember(settings.quickReply3) { mutableStateOf(settings.quickReply3) }

    val currentVer = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "3.0.0" }.getOrDefault("3.0.0")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme, Security & OTA (v$currentVer)", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OptionToggleRow("Swap Columns (Controls Left ↔ Right)", settings.swapColumns) { store.setSwapColumns(it) }

                Text("UI Design System", fontWeight = FontWeight.Bold)
                UiDesignSystem.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { ds ->
                            val selected = settings.designSystem == ds
                            Button(
                                onClick = { store.setDesignSystem(ds) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) Color(0xFF075985) else Color(0xFF334155),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) { Text(ds.shortName, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }

                Text("Theme Color (WCAG AAA 7:1 Auto Light/Dark)", fontWeight = FontWeight.Bold)
                AccentPreset.entries.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            val swatch = Color(0xFF000000L or preset.darkBgRgb.toLong())
                            Button(
                                onClick = { store.setAccentPreset(preset) },
                                colors = ButtonDefaults.buttonColors(containerColor = swatch, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).border(if (selected) 2.5.dp else 0.dp, Color.White, RoundedCornerShape(10.dp))
                            ) { Text(preset.label, fontSize = 12.sp, maxLines = 1) }
                        }
                    }
                }

                Text("Day / Night Theme & TTS Speed", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CarThemeMode.entries.forEach { mode ->
                        Button(
                            onClick = { store.setThemeMode(mode) },
                            colors = ButtonDefaults.buttonColors(containerColor = if (settings.themeMode == mode) Color(0xFF075985) else Color(0xFF334155)),
                            modifier = Modifier.weight(1f)
                        ) { Text(mode.name, fontSize = 12.sp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.9f to "0.9x", 1.0f to "1.0x", 1.15f to "1.15x", 1.3f to "1.3x").forEach { (spd, lbl) ->
                        Button(
                            onClick = { store.setTtsSpeed(spd) },
                            colors = ButtonDefaults.buttonColors(containerColor = if (settings.ttsSpeed == spd) Color(0xFF065F46) else Color(0xFF334155)),
                            modifier = Modifier.weight(1f)
                        ) { Text(lbl, fontSize = 12.sp) }
                    }
                }

                Text("Banner Position & Duration", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BannerPosition.entries.forEach { pos ->
                        Button(
                            onClick = { store.setBannerPosition(pos) },
                            colors = ButtonDefaults.buttonColors(containerColor = if (settings.bannerPosition == pos) Color(0xFF075985) else Color(0xFF334155)),
                            modifier = Modifier.weight(1f)
                        ) { Text(pos.name.removePrefix("TOP_"), fontSize = 12.sp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5 to "5s", 9 to "9s", 14 to "14s", 0 to "Sticky").forEach { (sec, lbl) ->
                        Button(
                            onClick = { store.setBannerDurationSec(sec) },
                            colors = ButtonDefaults.buttonColors(containerColor = if (settings.bannerDurationSec == sec) Color(0xFF075985) else Color(0xFF334155)),
                            modifier = Modifier.weight(1f)
                        ) { Text(lbl, fontSize = 12.sp) }
                    }
                }

                OptionToggleRow("Compact 1-Line Ticker (Nav-Safe)", settings.compactTicker) { store.setCompactTicker(it) }
                OptionToggleRow("Floating Unread Mini-Bubble", settings.miniBubbleEnabled) { store.setMiniBubbleEnabled(it) }
                OptionToggleRow("Subtle Category Chime", settings.chimeEnabled) { store.setChimeEnabled(it) }
                OptionToggleRow("Night Dimmer (78% Opacity after 7PM)", settings.nightDimmerEnabled) { store.setNightDimmerEnabled(it) }
                OptionToggleRow("Auto-Clear History on Disconnect", settings.autoClearOnDisconnect) { store.setAutoClearOnDisconnect(it) }
                OptionToggleRow("Auto-Lock to First Verified Phone", settings.autoLockPhone) { store.setAutoLockPhone(it) }
                OptionToggleRow("Require AES-256 QR Encryption", settings.requireEncryption) { store.setRequireEncryption(it) }

                if (settings.lockedPhoneMac.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Locked: ${settings.lockedPhoneName.ifBlank { settings.lockedPhoneMac }}", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            store.unpinPhone()
                            Toast.makeText(context, "Phone lock cleared", Toast.LENGTH_SHORT).show()
                        }) { Text("UNPAIR") }
                    }
                }

                Text("Custom Quick-Reply Presets", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = r1, onValueChange = { r1 = it; store.setQuickReplies(r1, r2, r3) }, label = { Text("Reply 1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = r2, onValueChange = { r2 = it; store.setQuickReplies(r1, r2, r3) }, label = { Text("Reply 2") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = r3, onValueChange = { r3 = it; store.setQuickReplies(r1, r2, r3) }, label = { Text("Reply 3") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Text("GitHub OTA Updates (SHA-256 Verified)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !otaBusy,
                        onClick = {
                            otaBusy = true; otaStatus = "Checking GitHub..."
                            scope.launch {
                                val res = GitHubOtaUpdater.checkLatest(currentVer)
                                otaBusy = false
                                res.onSuccess { info ->
                                    otaRelease = info
                                    otaStatus = if (info.isNewer) "Update ready: ${info.tagName}" else "Up to date (${info.tagName})"
                                }.onFailure { otaStatus = "Error: ${it.message}" }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Check OTA") }
                    if (otaRelease?.isNewer == true) {
                        Button(
                            enabled = !otaBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46)),
                            onClick = {
                                val info = otaRelease ?: return@Button
                                otaBusy = true; otaStatus = "Downloading & verifying SHA-256..."
                                scope.launch {
                                    val res = GitHubOtaUpdater.downloadAndInstall(context, info)
                                    otaBusy = false
                                    otaStatus = res.fold(onSuccess = { "Verified! Installer opened." }, onFailure = { "Failed: ${it.message}" })
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Install") }
                    }
                }
                if (otaStatus.isNotBlank()) Text(otaStatus, fontSize = 13.sp, color = Color(0xFF38BDF8))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("DONE", fontSize = 17.sp, fontWeight = FontWeight.Bold) } }
    )
}

@Composable
private fun OptionToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DebugScenarioButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun BigToggleCard(
    title: String,
    subtitle: String,
    badge: String,
    enabled: Boolean,
    activeColor: Color,
    corner: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (enabled) activeColor else Color(0xFF1E293B),
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(corner),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth().height(72.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(badge, fontSize = 24.sp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BigActionButton(title: String, subtitle: String, containerColor: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = Modifier.fillMaxWidth().height(66.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun CarNotificationCard(
    packet: NotifPacket,
    privacyMode: Boolean,
    isDark: Boolean,
    defaultQuickReply: String,
    onSpeak: () -> Unit,
    onQuickReply: (String) -> Unit,
    onMute1h: () -> Unit
) {
    var revealed by remember(packet.id, privacyMode) { mutableStateOf(!privacyMode) }
    val timeStr = remember(packet.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(packet.timestamp))
    }
    val sender = packet.sender.ifBlank { packet.title.ifBlank { packet.appName } }
    val headerLine = if (packet.title.isNotBlank() && !packet.title.equals(sender, ignoreCase = true)) {
        "$sender • ${packet.title}"
    } else sender
    val accent = remember(packet.accentHex) {
        runCatching { Color(android.graphics.Color.parseColor(packet.accentHex)) }.getOrDefault(Color(0xFF075985))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().border(2.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = (if (packet.isCall) "📞 VOIP CALL • " else "") + packet.appName.ifBlank { "App" }.uppercase(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(timeStr, fontSize = 13.sp, color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569))
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = headerLine,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else Color(0xFF09090B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (revealed) packet.text.ifBlank { "(No message text)" } else "Message hidden (Privacy Mode ON)",
                fontSize = 17.sp,
                color = if (revealed) (if (isDark) Color(0xFFF1F5F9) else Color(0xFF1E293B)) else Color(0xFFB45309),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSpeak, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("SPEAK", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                if (packet.canReply && packet.notifKey.isNotBlank()) {
                    OutlinedButton(onClick = { onQuickReply(defaultQuickReply) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("REPLY", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(onClick = onMute1h, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("MUTE 1H", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                if (privacyMode) {
                    OutlinedButton(onClick = { revealed = !revealed }, modifier = Modifier.weight(0.9f).height(48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text(if (revealed) "HIDE" else "SHOW", fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
    } else true
}
