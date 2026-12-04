package com.bydbtnotify.car

import android.content.Context
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.SecureSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Calendar

enum class BannerPosition { TOP_CENTER, TOP_LEFT, TOP_RIGHT }
enum class CarThemeMode { AUTO, DARK, LIGHT }

data class CarSettings(
    val bannerEnabled: Boolean = true,
    val ttsEnabled: Boolean = true,
    val privacyMode: Boolean = false,
    val compactTicker: Boolean = false,
    val miniBubbleEnabled: Boolean = true,
    val chimeEnabled: Boolean = true,
    val bannerPosition: BannerPosition = BannerPosition.TOP_CENTER,
    val bannerDurationSec: Int = 9,
    val themeMode: CarThemeMode = CarThemeMode.AUTO,
    val designSystem: UiDesignSystem = UiDesignSystem.MATERIAL_3,
    val accentPreset: AccentPreset = AccentPreset.OCEAN,
    val swapColumns: Boolean = false,
    val lockedPhoneMac: String = "",
    val lockedPhoneName: String = "",
    val autoLockPhone: Boolean = true,
    val pairingKeyBase64: String = "",
    val requireEncryption: Boolean = false,
    val quickReply1: String = "Driving, call later",
    val quickReply2: String = "On my way",
    val quickReply3: String = "👍",
    val ttsSpeed: Float = 1.0f,
    val autoClearOnDisconnect: Boolean = false,
    val nightDimmerEnabled: Boolean = true,
    val dndUntilMs: Long = 0L
) {
    fun isDarkNow(): Boolean = when (themeMode) {
        CarThemeMode.DARK -> true
        CarThemeMode.LIGHT -> false
        CarThemeMode.AUTO -> {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour < 6 || hour >= 18
        }
    }

    fun isNightDimNow(): Boolean {
        if (!nightDimmerEnabled) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 19 || hour < 6
    }

    fun quickReplies(): List<String> = listOf(quickReply1, quickReply2, quickReply3).filter { it.isNotBlank() }
}

class CarSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<CarSettings> = _settings.asStateFlow()

    private fun load(): CarSettings {
        val pos = runCatching {
            BannerPosition.valueOf(prefs.getString(KEY_POS, BannerPosition.TOP_CENTER.name) ?: BannerPosition.TOP_CENTER.name)
        }.getOrDefault(BannerPosition.TOP_CENTER)
        val theme = runCatching {
            CarThemeMode.valueOf(prefs.getString(KEY_THEME, CarThemeMode.AUTO.name) ?: CarThemeMode.AUTO.name)
        }.getOrDefault(CarThemeMode.AUTO)
        val ds = runCatching {
            UiDesignSystem.valueOf(prefs.getString(KEY_DESIGN, UiDesignSystem.MATERIAL_3.name) ?: UiDesignSystem.MATERIAL_3.name)
        }.getOrDefault(UiDesignSystem.MATERIAL_3)
        val accent = runCatching {
            AccentPreset.valueOf(prefs.getString(KEY_ACCENT, AccentPreset.OCEAN.name) ?: AccentPreset.OCEAN.name)
        }.getOrDefault(AccentPreset.OCEAN)
        var pairKey = prefs.getString(KEY_PAIR_KEY, "") ?: ""
        if (pairKey.isBlank()) {
            pairKey = SecureSession.generateKeyBase64()
            prefs.edit().putString(KEY_PAIR_KEY, pairKey).apply()
        }
        return CarSettings(
            bannerEnabled = prefs.getBoolean(KEY_BANNER, true),
            ttsEnabled = prefs.getBoolean(KEY_TTS, true),
            privacyMode = prefs.getBoolean(KEY_PRIVACY, false),
            compactTicker = prefs.getBoolean(KEY_COMPACT, false),
            miniBubbleEnabled = prefs.getBoolean(KEY_BUBBLE, true),
            chimeEnabled = prefs.getBoolean(KEY_CHIME, true),
            bannerPosition = pos,
            bannerDurationSec = prefs.getInt(KEY_DURATION, 9),
            themeMode = theme,
            designSystem = ds,
            accentPreset = accent,
            swapColumns = prefs.getBoolean(KEY_SWAP_COLS, false),
            lockedPhoneMac = prefs.getString(KEY_LOCKED_MAC, "") ?: "",
            lockedPhoneName = prefs.getString(KEY_LOCKED_NAME, "") ?: "",
            autoLockPhone = prefs.getBoolean(KEY_AUTO_LOCK, true),
            pairingKeyBase64 = pairKey,
            requireEncryption = prefs.getBoolean(KEY_REQ_ENC, false),
            quickReply1 = prefs.getString(KEY_QR1, "Driving, call later") ?: "Driving, call later",
            quickReply2 = prefs.getString(KEY_QR2, "On my way") ?: "On my way",
            quickReply3 = prefs.getString(KEY_QR3, "👍") ?: "👍",
            ttsSpeed = prefs.getFloat(KEY_TTS_SPEED, 1.0f),
            autoClearOnDisconnect = prefs.getBoolean(KEY_AUTO_CLEAR, false),
            nightDimmerEnabled = prefs.getBoolean(KEY_NIGHT_DIM, true),
            dndUntilMs = prefs.getLong(KEY_DND, 0L)
        )
    }

    fun update(transform: (CarSettings) -> CarSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putBoolean(KEY_BANNER, next.bannerEnabled)
            .putBoolean(KEY_TTS, next.ttsEnabled)
            .putBoolean(KEY_PRIVACY, next.privacyMode)
            .putBoolean(KEY_COMPACT, next.compactTicker)
            .putBoolean(KEY_BUBBLE, next.miniBubbleEnabled)
            .putBoolean(KEY_CHIME, next.chimeEnabled)
            .putString(KEY_POS, next.bannerPosition.name)
            .putInt(KEY_DURATION, next.bannerDurationSec)
            .putString(KEY_THEME, next.themeMode.name)
            .putString(KEY_DESIGN, next.designSystem.name)
            .putString(KEY_ACCENT, next.accentPreset.name)
            .putBoolean(KEY_SWAP_COLS, next.swapColumns)
            .putString(KEY_LOCKED_MAC, next.lockedPhoneMac)
            .putString(KEY_LOCKED_NAME, next.lockedPhoneName)
            .putBoolean(KEY_AUTO_LOCK, next.autoLockPhone)
            .putString(KEY_PAIR_KEY, next.pairingKeyBase64)
            .putBoolean(KEY_REQ_ENC, next.requireEncryption)
            .putString(KEY_QR1, next.quickReply1)
            .putString(KEY_QR2, next.quickReply2)
            .putString(KEY_QR3, next.quickReply3)
            .putFloat(KEY_TTS_SPEED, next.ttsSpeed)
            .putBoolean(KEY_AUTO_CLEAR, next.autoClearOnDisconnect)
            .putBoolean(KEY_NIGHT_DIM, next.nightDimmerEnabled)
            .putLong(KEY_DND, next.dndUntilMs)
            .apply()
        _settings.value = next
    }

    fun setBannerEnabled(v: Boolean) = update { it.copy(bannerEnabled = v) }
    fun setTtsEnabled(v: Boolean) = update { it.copy(ttsEnabled = v) }
    fun setPrivacyMode(v: Boolean) = update { it.copy(privacyMode = v) }
    fun setCompactTicker(v: Boolean) = update { it.copy(compactTicker = v) }
    fun setMiniBubbleEnabled(v: Boolean) = update { it.copy(miniBubbleEnabled = v) }
    fun setChimeEnabled(v: Boolean) = update { it.copy(chimeEnabled = v) }
    fun setBannerPosition(v: BannerPosition) = update { it.copy(bannerPosition = v) }
    fun setBannerDurationSec(v: Int) = update { it.copy(bannerDurationSec = v) }
    fun setThemeMode(v: CarThemeMode) = update { it.copy(themeMode = v) }
    fun setDesignSystem(v: UiDesignSystem) = update { it.copy(designSystem = v) }
    fun setAccentPreset(v: AccentPreset) = update { it.copy(accentPreset = v) }
    fun setSwapColumns(v: Boolean) = update { it.copy(swapColumns = v) }
    fun setAutoLockPhone(v: Boolean) = update { it.copy(autoLockPhone = v) }
    fun pinPhone(mac: String, name: String) = update { it.copy(lockedPhoneMac = mac, lockedPhoneName = name) }
    fun unpinPhone() = update { it.copy(lockedPhoneMac = "", lockedPhoneName = "") }
    fun regeneratePairingKey() = update { it.copy(pairingKeyBase64 = SecureSession.generateKeyBase64(), lockedPhoneMac = "", lockedPhoneName = "") }
    fun setRequireEncryption(v: Boolean) = update { it.copy(requireEncryption = v) }
    fun setQuickReplies(r1: String, r2: String, r3: String) = update { it.copy(quickReply1 = r1, quickReply2 = r2, quickReply3 = r3) }
    fun setTtsSpeed(v: Float) = update { it.copy(ttsSpeed = v) }
    fun setAutoClearOnDisconnect(v: Boolean) = update { it.copy(autoClearOnDisconnect = v) }
    fun setNightDimmerEnabled(v: Boolean) = update { it.copy(nightDimmerEnabled = v) }
    fun setDndUntilMs(v: Long) = update { it.copy(dndUntilMs = v) }

    fun exportJson(): String {
        val s = _settings.value
        return JSONObject().apply {
            put("banner", s.bannerEnabled)
            put("tts", s.ttsEnabled)
            put("privacy", s.privacyMode)
            put("compact", s.compactTicker)
            put("bubble", s.miniBubbleEnabled)
            put("chime", s.chimeEnabled)
            put("pos", s.bannerPosition.name)
            put("dur", s.bannerDurationSec)
            put("theme", s.themeMode.name)
        }.toString(2)
    }

    fun importJson(raw: String): Boolean = runCatching {
        val o = JSONObject(raw)
        update {
            it.copy(
                bannerEnabled = o.optBoolean("banner", it.bannerEnabled),
                ttsEnabled = o.optBoolean("tts", it.ttsEnabled),
                privacyMode = o.optBoolean("privacy", it.privacyMode),
                compactTicker = o.optBoolean("compact", it.compactTicker),
                miniBubbleEnabled = o.optBoolean("bubble", it.miniBubbleEnabled),
                chimeEnabled = o.optBoolean("chime", it.chimeEnabled),
                bannerPosition = runCatching { BannerPosition.valueOf(o.optString("pos", it.bannerPosition.name)) }.getOrDefault(it.bannerPosition),
                bannerDurationSec = o.optInt("dur", it.bannerDurationSec),
                themeMode = runCatching { CarThemeMode.valueOf(o.optString("theme", it.themeMode.name)) }.getOrDefault(it.themeMode)
            )
        }
        true
    }.getOrDefault(false)

    companion object {
        private const val PREFS_NAME = "byd_bt_notify_car"
        private const val KEY_BANNER = "banner_enabled"
        private const val KEY_TTS = "tts_enabled"
        private const val KEY_PRIVACY = "privacy_mode"
        private const val KEY_COMPACT = "compact_ticker"
        private const val KEY_BUBBLE = "mini_bubble"
        private const val KEY_CHIME = "chime_enabled"
        private const val KEY_POS = "banner_pos"
        private const val KEY_DURATION = "banner_dur"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_DESIGN = "design_system"
        private const val KEY_ACCENT = "accent_preset"
        private const val KEY_SWAP_COLS = "swap_columns"
        private const val KEY_LOCKED_MAC = "locked_phone_mac"
        private const val KEY_LOCKED_NAME = "locked_phone_name"
        private const val KEY_AUTO_LOCK = "auto_lock_phone"
        private const val KEY_PAIR_KEY = "aes_pair_key"
        private const val KEY_REQ_ENC = "require_enc"
        private const val KEY_QR1 = "quick_reply_1"
        private const val KEY_QR2 = "quick_reply_2"
        private const val KEY_QR3 = "quick_reply_3"
        private const val KEY_TTS_SPEED = "tts_speed"
        private const val KEY_AUTO_CLEAR = "auto_clear_disconnect"
        private const val KEY_NIGHT_DIM = "night_dimmer"
        private const val KEY_DND = "dnd_until"

        @Volatile
        private var instance: CarSettingsStore? = null

        fun get(context: Context): CarSettingsStore {
            return instance ?: synchronized(this) {
                instance ?: CarSettingsStore(context).also { instance = it }
            }
        }
    }
}
