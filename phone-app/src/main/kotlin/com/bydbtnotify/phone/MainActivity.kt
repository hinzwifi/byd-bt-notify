package com.bydbtnotify.phone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.bydbtnotify.shared.AccentPreset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val store = remember { AllowedAppsStore.get(this) }
            val designSystem by store.designSystem.collectAsState()
            val accentPreset by store.accentPreset.collectAsState()
            val tokens = remember(designSystem, accentPreset) {
                PhoneUiStyleTokens.resolve(designSystem, accentPreset)
            }
            MaterialTheme(colorScheme = tokens.colorScheme) {
                PhoneDashboardScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneDashboardScreen() {
    val context = LocalContext.current
    val store = remember { AllowedAppsStore.get(context) }
    val allowedPackages by store.allowedPackages.collectAsState()
    val privatePackages by store.privatePackages.collectAsState()
    val silentTtsPackages by store.silentTtsPackages.collectAsState()
    val targetAddress by store.targetDeviceAddress.collectAsState()
    val targetName by store.targetDeviceName.collectAsState()
    val dndUntilMs by store.dndUntilMs.collectAsState()
    val btState by BtClientManager.state.collectAsState()

    var hasBtPermission by remember { mutableStateOf(checkBtPermissions(context)) }
    var hasNotifAccess by remember { mutableStateOf(checkNotifListenerEnabled(context)) }
    var ignoringBattery by remember { mutableStateOf(checkBatteryIgnored(context)) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var showSelectedOnly by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPermission = checkBtPermissions(context)
        if (hasBtPermission && targetAddress.isNotBlank()) {
            BtBridgeService.start(context)
        }
    }

    LaunchedEffect(Unit) {
        hasBtPermission = checkBtPermissions(context)
        hasNotifAccess = checkNotifListenerEnabled(context)
        ignoringBattery = checkBatteryIgnored(context)
        if (hasBtPermission && targetAddress.isNotBlank()) {
            BtBridgeService.start(context)
        }
        installedApps = loadLaunchableApps(context)
    }

    val filteredApps = remember(installedApps, searchQuery, showSelectedOnly, allowedPackages) {
        installedApps.filter { app ->
            val matchesQuery = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            val matchesFilter = !showSelectedOnly || allowedPackages.contains(app.packageName)
            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("BYD Notify v2.0", fontWeight = FontWeight.Bold)
                        val dndActive = dndUntilMs > System.currentTimeMillis()
                        Text(
                            if (dndActive) "DND ACTIVE (VIPs only) • ${allowedPackages.size} apps"
                            else "${allowedPackages.size} apps • Tap 🔒 for per-app privacy",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (dndActive) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showRulesDialog = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "Filters & Backup")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = when {
                        btState.handshakeVerified -> Color(0xFF064E3B)
                        btState.status == BtConnectionStatus.CONNECTING -> Color(0xFF1E3A8A)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    btState.handshakeVerified -> "Connected & Verified"
                                    btState.status == BtConnectionStatus.CONNECTING -> "Connecting..."
                                    else -> "Not Connected"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (btState.queuedCount > 0) "${btState.detail} • ${btState.queuedCount} queued" else btState.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        if (btState.sentCount > 0) {
                            Surface(color = Color.Black.copy(alpha = 0.25f), shape = RoundedCornerShape(12.dp)) {
                                Text(
                                    "Sent: ${btState.sentCount}",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (!hasBtPermission) {
                                    permissionLauncher.launch(requiredRuntimePermissions())
                                } else {
                                    showDevicePicker = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (targetName.isBlank()) "Pick BYD Car" else targetName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (hasBtPermission && targetAddress.isNotBlank()) {
                                    BtBridgeService.start(context)
                                    BtClientManager.sendTestNotification()
                                }
                            },
                            enabled = btState.status == BtConnectionStatus.CONNECTED
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test")
                        }
                    }
                }
            }

            if (!hasBtPermission || !hasNotifAccess || !ignoringBattery) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Required Setup (No Root)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        if (!hasBtPermission) {
                            SetupRow("Bluetooth & Notification Permissions", "Grant") {
                                permissionLauncher.launch(requiredRuntimePermissions())
                            }
                        }
                        if (!hasNotifAccess) {
                            SetupRow("Notification Access (to forward alerts)", "Open") {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        }
                        if (!ignoringBattery) {
                            SetupRow("Disable Battery Saver (for HyperOS)", "Allow") {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Search + PH Essentials Preset + Filter
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search apps to forward...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = showSelectedOnly,
                    onClick = { showSelectedOnly = !showSelectedOnly },
                    label = { Text("Selected (${allowedPackages.size})") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        val count = store.applyPhEssentialsPreset(installedApps.map { it.packageName }.toSet())
                        Toast.makeText(context, "Enabled $count PH Essential apps!", Toast.LENGTH_SHORT).show()
                    },
                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("PH Essentials") }
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    hasBtPermission = checkBtPermissions(context)
                    hasNotifAccess = checkNotifListenerEnabled(context)
                    ignoringBattery = checkBatteryIgnored(context)
                }) { Text("Refresh") }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    val checked = allowedPackages.contains(app.packageName)
                    val isPriv = privatePackages.contains(app.packageName)
                    val isMutedTts = silentTtsPackages.contains(app.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { store.setAllowed(app.packageName, !checked) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (app.icon != null) {
                            Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(38.dp))
                        } else {
                            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (checked) {
                            IconButton(onClick = { store.togglePrivate(app.packageName) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = if (isPriv) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = "Per-app Privacy",
                                    tint = if (isPriv) Color(0xFFA78BFA) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = { store.toggleSilentTts(app.packageName) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = if (isMutedTts) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Per-app TTS",
                                    tint = if (isMutedTts) Color(0xFFF87171) else Color(0xFF34D399),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Switch(checked = checked, onCheckedChange = { store.setAllowed(app.packageName, it) })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                }
            }
        }
    }

    if (showDevicePicker) {
        PairedDevicePickerDialog(
            context = context,
            currentAddress = targetAddress,
            onSelect = { address, name ->
                store.setTargetDevice(address, name)
                showDevicePicker = false
                BtBridgeService.start(context)
                BtClientManager.triggerImmediateReconnect(context)
            },
            onDismiss = { showDevicePicker = false }
        )
    }

    if (showRulesDialog) {
        SmartRulesAndBackupDialog(store = store, onDismiss = { showRulesDialog = false })
    }
}

@Composable
private fun SmartRulesAndBackupDialog(store: AllowedAppsStore, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val redactOtp by store.redactOtp.collectAsState()
    val blockPromos by store.blockPromos.collectAsState()
    val vipCsv by store.vipSendersCsv.collectAsState()
    val designSystem by store.designSystem.collectAsState()
    val accentPreset by store.accentPreset.collectAsState()
    var vipInput by remember(vipCsv) { mutableStateOf(vipCsv) }
    var otaStatus by remember { mutableStateOf("") }
    var otaRelease by remember { mutableStateOf<PhoneOtaReleaseInfo?>(null) }
    var otaBusy by remember { mutableStateOf(false) }

    val currentVer = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.2.0" }.getOrDefault("2.2.0")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme, Filters & OTA (v$currentVer)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("UI Design System", fontWeight = FontWeight.SemiBold)
                PhoneUiDesignSystem.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { ds ->
                            FilterChip(
                                selected = designSystem == ds,
                                onClick = { store.setDesignSystem(ds) },
                                label = { Text(ds.displayName.substringBefore(" ("), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text("Theme Color (WCAG AAA 7:1)", fontWeight = FontWeight.SemiBold)
                AccentPreset.entries.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { preset ->
                            FilterChip(
                                selected = accentPreset == preset,
                                onClick = { store.setAccentPreset(preset) },
                                label = { Text(preset.label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-Redact OTP Codes", fontWeight = FontWeight.SemiBold)
                        Text("Masks 4–8 digit verification codes", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = redactOtp, onCheckedChange = { store.setRedactOtp(it) })
                }
                Text("Theme Color (WCAG AAA 7:1)", fontWeight = FontWeight.SemiBold)
                AccentPreset.entries.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { preset ->
                            FilterChip(
                                selected = accentPreset == preset,
                                onClick = { store.setAccentPreset(preset) },
                                label = { Text(preset.label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Block Promo / Sale Spam", fontWeight = FontWeight.SemiBold)
                        Text("Skips vouchers & flash sales", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = blockPromos, onCheckedChange = { store.setBlockPromos(it) })
                }
                OutlinedTextField(
                    value = vipInput,
                    onValueChange = {
                        vipInput = it
                        store.setVipSendersCsv(it)
                    },
                    label = { Text("VIP Senders (bypass DND)") },
                    placeholder = { Text("Mom, Dad, Wife") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !otaBusy,
                        onClick = {
                            otaBusy = true
                            otaStatus = "Checking GitHub..."
                            scope.launch {
                                val res = PhoneGitHubOtaUpdater.checkLatest(currentVer)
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
                            onClick = {
                                val info = otaRelease ?: return@Button
                                otaBusy = true
                                otaStatus = "Downloading..."
                                scope.launch {
                                    val res = PhoneGitHubOtaUpdater.downloadAndInstall(context, info)
                                    otaBusy = false
                                    otaStatus = res.fold(
                                        onSuccess = { "Installer opened!" },
                                        onFailure = { "Error: ${it.message}" }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Install") }
                    }
                }
                if (otaStatus.isNotBlank()) {
                    Text(otaStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BYDNotifyConfig", store.exportConfigJson()))
                            Toast.makeText(context, "Config JSON copied to clipboard!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export JSON") }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val ok = store.importConfigJson(clip)
                            Toast.makeText(context, if (ok) "Config imported!" else "Invalid JSON in clipboard", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Import JSON") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun SetupRow(label: String, actionText: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(actionText) }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun PairedDevicePickerDialog(
    context: Context,
    currentAddress: String,
    onSelect: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val devices: List<BluetoothDevice> = remember {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter?.bondedDevices?.sortedByDescending {
            it.name?.contains("BYD", ignoreCase = true) == true
        } ?: emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Paired Car Bluetooth") },
        text = {
            if (devices.isEmpty()) {
                Text("No paired Bluetooth devices found. Pair your Xiaomi with your BYD car in Bluetooth settings first.")
            } else {
                LazyColumn(modifier = Modifier.height(280.dp)) {
                    items(devices, key = { it.address }) { dev ->
                        val devName = dev.name ?: "Unknown Device"
                        val selected = dev.address.equals(currentAddress, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(dev.address, devName) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = if (selected) Color(0xFF34D399) else MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(devName, fontWeight = FontWeight.SemiBold)
                                Text(dev.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private fun requiredRuntimePermissions(): Array<String> {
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

private fun checkBtPermissions(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun checkNotifListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    return flat.contains(context.packageName)
}

private fun checkBatteryIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private suspend fun loadLaunchableApps(context: Context): List<InstalledAppItem> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, 0)
    val seen = HashSet<String>()
    val items = ArrayList<InstalledAppItem>(resolved.size)
    for (ri in resolved) {
        val pkg = ri.activityInfo?.packageName ?: continue
        if (pkg == context.packageName || !seen.add(pkg)) continue
        val label = ri.loadLabel(pm)?.toString() ?: pkg
        val icon = drawableToImageBitmap(ri.loadIcon(pm))
        items.add(InstalledAppItem(pkg, label, icon))
    }
    items.sortBy { it.label.lowercase() }
    items
}

private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap? {
    return try {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val w = drawable.intrinsicWidth.coerceIn(48, 96)
        val h = drawable.intrinsicHeight.coerceIn(48, 96)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
