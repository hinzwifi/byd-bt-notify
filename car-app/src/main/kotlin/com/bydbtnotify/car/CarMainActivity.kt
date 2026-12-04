package com.bydbtnotify.car

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Tune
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
import kotlinx.coroutines.launch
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
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.NotifPacket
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
}

@Composable
private fun CarTabletDashboard(isDark: Boolean, tokens: DesignTokens) {
    val context = LocalContext.current
    val settingsStore = remember { CarSettingsStore.get(context) }
    val settings by settingsStore.settings.collectAsState()
    val serverState by CarNotifStore.serverState.collectAsState()
    val history by CarNotifStore.history.collectAsState()

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasBtPerm by remember { mutableStateOf(hasCarBtPermission(context)) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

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

    val dndActive = settings.dndUntilMs > System.currentTimeMillis()

    val controlsPane: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    modifier = Modifier.padding(18.dp),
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
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        val bat = if (serverState.phoneBatteryPct >= 0) {
                            " • ${serverState.phoneBatteryPct}%${if (serverState.phoneCharging) "⚡" else ""}"
                        } else ""
                        Text(
                            text = "BYD NOTIFY • ${settings.designSystem.shortName}$bat",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = serverState.detail,
                            fontSize = 15.sp,
                            color = Color.White.copy(alpha = 0.94f),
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
                    containerColor = Color(0xFF92400E),
                    contentColor = Color.White,
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    }
                )
            }

            if (!hasBtPerm) {
                BigActionButton(
                    title = "GRANT BLUETOOTH ACCESS",
                    subtitle = "Required to receive notifications",
                    icon = Icons.AutoMirrored.Filled.BluetoothSearching,
                    containerColor = Color(0xFF991B1B),
                    contentColor = Color.White,
                    onClick = { permLauncher.launch(requiredCarPermissions()) }
                )
            }

            BigToggleCard(
                title = "FLOATING BANNER",
                subtitle = if (settings.bannerEnabled) "${settings.bannerPosition.name.replace('_', ' ')} • ${if (settings.compactTicker) "Ticker" else "Stacked"}" else "OFF — History list only",
                icon = if (settings.bannerEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                enabled = settings.bannerEnabled,
                activeColor = tokens.primaryBg,
                onClick = {
                    hasOverlay = Settings.canDrawOverlays(context)
                    settingsStore.setBannerEnabled(!settings.bannerEnabled)
                }
            )

            BigToggleCard(
                title = "VOICE READ-ALOUD",
                subtitle = if (settings.ttsEnabled) "ON — Auto-ducks music" else "OFF — ${if (settings.chimeEnabled) "Chime only" else "Silent"}",
                icon = if (settings.ttsEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                enabled = settings.ttsEnabled,
                activeColor = Color(0xFF065F46),
                onClick = { settingsStore.setTtsEnabled(!settings.ttsEnabled) }
            )

            BigToggleCard(
                title = "PRIVACY MODE",
                subtitle = if (settings.privacyMode) "ON — Sender shown, text hidden" else "OFF — Shows full message",
                icon = if (settings.privacyMode) Icons.Default.Lock else Icons.Default.LockOpen,
                enabled = settings.privacyMode,
                activeColor = Color(0xFF5B21B6),
                onClick = { settingsStore.setPrivacyMode(!settings.privacyMode) }
            )

            BigToggleCard(
                title = if (dndActive) "DND DRIVING: ON" else "DND DRIVING (15m)",
                subtitle = if (dndActive) "Pauses phone alerts (VIPs still pass)" else "Tap to silence non-VIP alerts",
                icon = Icons.Default.DoNotDisturbOn,
                enabled = dndActive,
                activeColor = Color(0xFF78350F),
                onClick = {
                    val nextUntil = if (dndActive) 0L else System.currentTimeMillis() + 15 * 60_000L
                    BtServerService.setDndUntil(context, nextUntil)
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showSettingsDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.primaryBg, contentColor = tokens.primaryFg),
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("OPTIONS", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        hasOverlay = Settings.canDrawOverlays(context)
                        showDebugDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF115E59), contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("DEBUG", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                        CarNotifStore.clearHistory()
                    },
                    modifier = Modifier.weight(0.8f).height(64.dp),
                    shape = RoundedCornerShape(tokens.buttonCorner)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
        }
    }

    val feedPane: @Composable () -> Unit = {
        val feedBg = tokens.colorScheme.surface
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(feedBg, RoundedCornerShape(tokens.cardCorner))
                .border(tokens.cardBorderWidth, tokens.cardBorderColor, RoundedCornerShape(tokens.cardCorner))
                .padding(18.dp)
        ) {
            Text(
                text = "RECENT NOTIFICATIONS (${history.size})",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
            )
            Spacer(Modifier.height(12.dp))

            if (history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No notifications yet", fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("Tap DEBUG to test stacked bursts, calls & quick-replies", fontSize = 16.sp, color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155))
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
                            onSpeak = { BtServerService.speakPacket(context, item.id) },
                            onQuickReply = { replyText ->
                                BtServerService.sendReply(context, item.notifKey, replyText)
                                Toast.makeText(context, "Sent: $replyText", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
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

    if (showDebugDialog) {
        AlertDialog(
            onDismissRequest = { showDebugDialog = false },
            title = { Text("Debug & Stress-Test Scenarios", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DebugScenarioButton("SINGLE ALERT (WhatsApp • Replyable)", Color(0xFF0284C7)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_TEST_BANNER)
                    }
                    DebugScenarioButton("SAME-APP BURST (5x Messenger Group)", Color(0xFF7C3AED)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_BURST_SAME_APP)
                    }
                    DebugScenarioButton("MULTI-APP STORM (6x Mixed + GCash)", Color(0xFF059669)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_BURST_MULTI_APP)
                    }
                    DebugScenarioButton("INCOMING VOIP CALL (Messenger)", Color(0xFFD97706)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_TEST_CALL)
                    }
                    DebugScenarioButton("SIMULATE HANDSHAKE (84%⚡)", Color(0xFF0F766E)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_SIMULATE_HANDSHAKE)
                    }
                    DebugScenarioButton("SEND OVERDRIVE ALERT → PHONE", Color(0xFF4338CA)) {
                        showDebugDialog = false
                        BtServerService.sendCarAlertToPhone(context, "BYD OverDrive Sentry", "Motion detected near front-left camera.")
                        Toast.makeText(context, "OverDrive alert sent to phone", Toast.LENGTH_SHORT).show()
                    }
                    DebugScenarioButton("STOP VOICE & DISMISS ALL", Color(0xFFB91C1C)) {
                        showDebugDialog = false
                        BtServerService.sendAction(context, BtServerService.ACTION_STOP_SPEAK)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDebugDialog = false }) { Text("CLOSE", fontSize = 18.sp) } }
        )
    }

    if (showSettingsDialog) {
        CarOptionsDialog(store = settingsStore, settings = settings, onDismiss = { showSettingsDialog = false })
    }
}

@Composable
private fun CarOptionsDialog(store: CarSettingsStore, settings: CarSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var otaStatus by remember { mutableStateOf("") }
    var otaRelease by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var otaBusy by remember { mutableStateOf(false) }

    val currentVer = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.2.0" }.getOrDefault("2.2.0")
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
                            ) {
                                Text(ds.shortName, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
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
                                modifier = Modifier
                                    .weight(1f)
                                    .border(if (selected) 2.5.dp else 0.dp, Color.White, RoundedCornerShape(10.dp))
                            ) {
                                Text(preset.label, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }

                Text("Anti-Hijack Bluetooth Phone Lock", fontWeight = FontWeight.Bold)
                OptionToggleRow("Auto-Lock to First Verified Phone", settings.autoLockPhone) { store.setAutoLockPhone(it) }
                if (settings.lockedPhoneMac.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Locked to: ${settings.lockedPhoneName.ifBlank { settings.lockedPhoneMac }}",
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            store.unpinPhone()
                            Toast.makeText(context, "Phone lock cleared — ready to pair new phone", Toast.LENGTH_SHORT).show()
                        }) { Text("UNPAIR") }
                    }
                }

                Text("Banner Position (Avoid Waze Top Bar)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerPosition.entries.forEach { pos ->
                        val selected = settings.bannerPosition == pos
                        Button(
                            onClick = { store.setBannerPosition(pos) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Color(0xFF0284C7) else Color(0xFF334155)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(pos.name.removePrefix("TOP_"), fontSize = 13.sp)
                        }
                    }
                }

                Text("Auto-Dismiss Duration", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5 to "5s", 9 to "9s", 14 to "14s", 0 to "Sticky").forEach { (sec, label) ->
                        val selected = settings.bannerDurationSec == sec
                        Button(
                            onClick = { store.setBannerDurationSec(sec) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Color(0xFF0284C7) else Color(0xFF334155)
                            ),
                            modifier = Modifier.weight(1f)
                        ) { Text(label, fontSize = 13.sp) }
                    }
                }

                Text("Day / Night Theme", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CarThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        Button(
                            onClick = { store.setThemeMode(mode) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Color(0xFF0284C7) else Color(0xFF334155)
                            ),
                            modifier = Modifier.weight(1f)
                        ) { Text(mode.name, fontSize = 13.sp) }
                    }
                }

                OptionToggleRow("Compact 1-Line Ticker (Nav-Safe)", settings.compactTicker) { store.setCompactTicker(it) }
                OptionToggleRow("Floating Unread Mini-Bubble", settings.miniBubbleEnabled) { store.setMiniBubbleEnabled(it) }
                OptionToggleRow("Subtle Category Chime", settings.chimeEnabled) { store.setChimeEnabled(it) }

                Text("GitHub OTA Updates (Public • hinzwifi/byd-bt-notify)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !otaBusy,
                        onClick = {
                            otaBusy = true
                            otaStatus = "Checking GitHub..."
                            scope.launch {
                                val res = GitHubOtaUpdater.checkLatest(currentVer)
                                otaBusy = false
                                res.onSuccess { info ->
                                    otaRelease = info
                                    otaStatus = if (info.isNewer) "Update ready: ${info.tagName}" else "Up to date (${info.tagName})"
                                }.onFailure { err ->
                                    otaStatus = "Error: ${err.message}"
                                }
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
                                otaBusy = true
                                otaStatus = "Downloading ${info.tagName}..."
                                scope.launch {
                                    val res = GitHubOtaUpdater.downloadAndInstall(context, info)
                                    otaBusy = false
                                    otaStatus = res.fold(
                                        onSuccess = { "Installer opened!" },
                                        onFailure = { "Download failed: ${it.message}" }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Install ${otaRelease?.tagName}") }
                    }
                }
                if (otaStatus.isNotBlank()) {
                    Text(otaStatus, fontSize = 13.sp, color = Color(0xFF38BDF8))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("CarConfig", store.exportJson()))
                            Toast.makeText(context, "Car settings copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export JSON") }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val ok = store.importJson(cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty())
                            Toast.makeText(context, if (ok) "Car settings imported!" else "Invalid JSON", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Import JSON") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("DONE", fontSize = 18.sp, fontWeight = FontWeight.Bold) } }
    )
}

@Composable
private fun OptionToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DebugScenarioButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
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
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        modifier = Modifier.fillMaxWidth().height(76.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth().height(70.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 14.sp, color = contentColor.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun CarNotificationCard(
    packet: NotifPacket,
    privacyMode: Boolean,
    isDark: Boolean,
    onSpeak: () -> Unit,
    onQuickReply: (String) -> Unit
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
        runCatching { Color(android.graphics.Color.parseColor(packet.accentHex)) }.getOrDefault(Color(0xFF38BDF8))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = (if (packet.isCall) "📞 VOIP CALL • " else "") + packet.appName.ifBlank { "App" }.uppercase(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(timeStr, fontSize = 14.sp, color = Color(0xFF94A3B8))
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = headerLine,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (revealed) packet.text.ifBlank { "(No message text)" } else "Message hidden (Privacy Mode ON)",
                fontSize = 18.sp,
                color = if (revealed) (if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155)) else Color(0xFFD97706),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onSpeak,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("SPEAK", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                if (packet.canReply && packet.notifKey.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onQuickReply("Driving, call you later") },
                        modifier = Modifier.weight(1.2f).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("QUICK REPLY", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                }

                if (privacyMode) {
                    OutlinedButton(
                        onClick = { revealed = !revealed },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (revealed) "HIDE" else "REVEAL", fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
