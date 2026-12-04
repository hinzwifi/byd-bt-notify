package com.bydbtnotify.phone

import android.content.Context
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.FilterConfig
import com.bydbtnotify.shared.NotificationFilterEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class AllowedAppsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _allowedPackages = MutableStateFlow(loadSet(KEY_ALLOWED_PKGS))
    val allowedPackages: StateFlow<Set<String>> = _allowedPackages.asStateFlow()

    private val _privatePackages = MutableStateFlow(
        if (prefs.contains(KEY_PRIVATE_PKGS)) loadSet(KEY_PRIVATE_PKGS)
        else NotificationFilterEngine.DEFAULT_BANK_PRIVATE_PACKAGES
    )
    val privatePackages: StateFlow<Set<String>> = _privatePackages.asStateFlow()

    private val _silentTtsPackages = MutableStateFlow(loadSet(KEY_SILENT_TTS_PKGS))
    val silentTtsPackages: StateFlow<Set<String>> = _silentTtsPackages.asStateFlow()

    private val _targetDeviceAddress = MutableStateFlow(prefs.getString(KEY_TARGET_ADDR, "") ?: "")
    val targetDeviceAddress: StateFlow<String> = _targetDeviceAddress.asStateFlow()

    private val _targetDeviceName = MutableStateFlow(prefs.getString(KEY_TARGET_NAME, "") ?: "")
    val targetDeviceName: StateFlow<String> = _targetDeviceName.asStateFlow()

    private val _redactOtp = MutableStateFlow(prefs.getBoolean(KEY_REDACT_OTP, true))
    val redactOtp: StateFlow<Boolean> = _redactOtp.asStateFlow()

    private val _blockPromos = MutableStateFlow(prefs.getBoolean(KEY_BLOCK_PROMOS, true))
    val blockPromos: StateFlow<Boolean> = _blockPromos.asStateFlow()

    private val _vipSendersCsv = MutableStateFlow(prefs.getString(KEY_VIP_CSV, "") ?: "")
    val vipSendersCsv: StateFlow<String> = _vipSendersCsv.asStateFlow()

    private val _dndUntilMs = MutableStateFlow(prefs.getLong(KEY_DND_UNTIL, 0L))
    val dndUntilMs: StateFlow<Long> = _dndUntilMs.asStateFlow()

    private val _designSystem = MutableStateFlow(
        runCatching {
            PhoneUiDesignSystem.valueOf(prefs.getString(KEY_DESIGN, PhoneUiDesignSystem.MATERIAL_3.name) ?: PhoneUiDesignSystem.MATERIAL_3.name)
        }.getOrDefault(PhoneUiDesignSystem.MATERIAL_3)
    )
    val designSystem: StateFlow<PhoneUiDesignSystem> = _designSystem.asStateFlow()

    private val _accentPreset = MutableStateFlow(
        runCatching {
            AccentPreset.valueOf(prefs.getString(KEY_ACCENT, AccentPreset.OCEAN.name) ?: AccentPreset.OCEAN.name)
        }.getOrDefault(AccentPreset.OCEAN)
    )
    val accentPreset: StateFlow<AccentPreset> = _accentPreset.asStateFlow()

    private val _pairingKey = MutableStateFlow(prefs.getString(KEY_PAIRING_KEY, "") ?: "")
    val pairingKey: StateFlow<String> = _pairingKey.asStateFlow()

    private fun loadSet(key: String): Set<String> =
        prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    fun isAllowed(packageName: String): Boolean = _allowedPackages.value.contains(packageName)
    fun isPrivateApp(packageName: String): Boolean = _privatePackages.value.contains(packageName)
    fun isTtsAllowed(packageName: String): Boolean = !_silentTtsPackages.value.contains(packageName)

    fun setAllowed(packageName: String, allowed: Boolean) {
        val next = _allowedPackages.value.toMutableSet()
        if (allowed) next.add(packageName) else next.remove(packageName)
        prefs.edit().putStringSet(KEY_ALLOWED_PKGS, next).apply()
        _allowedPackages.value = next
    }

    fun togglePrivate(packageName: String) {
        val next = _privatePackages.value.toMutableSet()
        if (!next.add(packageName)) next.remove(packageName)
        prefs.edit().putStringSet(KEY_PRIVATE_PKGS, next).apply()
        _privatePackages.value = next
    }

    fun toggleSilentTts(packageName: String) {
        val next = _silentTtsPackages.value.toMutableSet()
        if (!next.add(packageName)) next.remove(packageName)
        prefs.edit().putStringSet(KEY_SILENT_TTS_PKGS, next).apply()
        _silentTtsPackages.value = next
    }

    fun applyPhEssentialsPreset(installedPackages: Set<String>): Int {
        val matched = NotificationFilterEngine.PH_ESSENTIAL_PACKAGES.intersect(installedPackages)
        if (matched.isEmpty()) return 0
        val nextAllowed = _allowedPackages.value + matched
        val nextPrivate = _privatePackages.value + NotificationFilterEngine.DEFAULT_BANK_PRIVATE_PACKAGES
        prefs.edit()
            .putStringSet(KEY_ALLOWED_PKGS, nextAllowed)
            .putStringSet(KEY_PRIVATE_PKGS, nextPrivate)
            .apply()
        _allowedPackages.value = nextAllowed
        _privatePackages.value = nextPrivate
        return matched.size
    }

    fun setTargetDevice(address: String, name: String) {
        prefs.edit()
            .putString(KEY_TARGET_ADDR, address)
            .putString(KEY_TARGET_NAME, name)
            .apply()
        _targetDeviceAddress.value = address
        _targetDeviceName.value = name
    }

    fun setRedactOtp(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDACT_OTP, enabled).apply()
        _redactOtp.value = enabled
    }

    fun setBlockPromos(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_PROMOS, enabled).apply()
        _blockPromos.value = enabled
    }

    fun setVipSendersCsv(csv: String) {
        prefs.edit().putString(KEY_VIP_CSV, csv).apply()
        _vipSendersCsv.value = csv
    }

    fun setDndUntilMs(untilMs: Long) {
        prefs.edit().putLong(KEY_DND_UNTIL, untilMs).apply()
        _dndUntilMs.value = untilMs
    }

    fun setDesignSystem(style: PhoneUiDesignSystem) {
        prefs.edit().putString(KEY_DESIGN, style.name).apply()
        _designSystem.value = style
    }

    fun setAccentPreset(accent: AccentPreset) {
        prefs.edit().putString(KEY_ACCENT, accent.name).apply()
        _accentPreset.value = accent
    }

    fun setPairingKey(keyBase64: String) {
        prefs.edit().putString(KEY_PAIRING_KEY, keyBase64.trim()).apply()
        _pairingKey.value = keyBase64.trim()
    }

    fun currentFilterConfig(): FilterConfig {
        val vips = _vipSendersCsv.value
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return FilterConfig(
            redactOtp = _redactOtp.value,
            blockPromos = _blockPromos.value,
            vipSenders = vips,
            dndUntilMs = _dndUntilMs.value
        )
    }

    fun exportConfigJson(): String {
        val obj = JSONObject()
        obj.put("version", 2)
        obj.put("allowed", JSONArray(_allowedPackages.value.sorted()))
        obj.put("private", JSONArray(_privatePackages.value.sorted()))
        obj.put("silentTts", JSONArray(_silentTtsPackages.value.sorted()))
        obj.put("redactOtp", _redactOtp.value)
        obj.put("blockPromos", _blockPromos.value)
        obj.put("vipCsv", _vipSendersCsv.value)
        return obj.toString(2)
    }

    fun importConfigJson(raw: String): Boolean {
        return try {
            val obj = JSONObject(raw)
            fun jsonArrayToSet(key: String): Set<String> {
                val arr = obj.optJSONArray(key) ?: return emptySet()
                val out = HashSet<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) out.add(v)
                }
                return out
            }
            val allowed = jsonArrayToSet("allowed")
            val priv = jsonArrayToSet("private")
            val silent = jsonArrayToSet("silentTts")
            val redact = obj.optBoolean("redactOtp", true)
            val promos = obj.optBoolean("blockPromos", true)
            val vip = obj.optString("vipCsv", "")
            prefs.edit()
                .putStringSet(KEY_ALLOWED_PKGS, allowed)
                .putStringSet(KEY_PRIVATE_PKGS, priv)
                .putStringSet(KEY_SILENT_TTS_PKGS, silent)
                .putBoolean(KEY_REDACT_OTP, redact)
                .putBoolean(KEY_BLOCK_PROMOS, promos)
                .putString(KEY_VIP_CSV, vip)
                .apply()
            _allowedPackages.value = allowed
            _privatePackages.value = priv
            _silentTtsPackages.value = silent
            _redactOtp.value = redact
            _blockPromos.value = promos
            _vipSendersCsv.value = vip
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val PREFS_NAME = "byd_bt_notify_phone"
        private const val KEY_ALLOWED_PKGS = "allowed_packages"
        private const val KEY_PRIVATE_PKGS = "private_packages"
        private const val KEY_SILENT_TTS_PKGS = "silent_tts_packages"
        private const val KEY_TARGET_ADDR = "target_bt_address"
        private const val KEY_TARGET_NAME = "target_bt_name"
        private const val KEY_REDACT_OTP = "redact_otp"
        private const val KEY_BLOCK_PROMOS = "block_promos"
        private const val KEY_VIP_CSV = "vip_senders_csv"
        private const val KEY_DND_UNTIL = "dnd_until_ms"
        private const val KEY_DESIGN = "design_system"
        private const val KEY_ACCENT = "accent_preset"
        private const val KEY_PAIRING_KEY = "aes_pairing_key"

        @Volatile
        private var instance: AllowedAppsStore? = null

        fun get(context: Context): AllowedAppsStore {
            return instance ?: synchronized(this) {
                instance ?: AllowedAppsStore(context).also { instance = it }
            }
        }
    }
}
