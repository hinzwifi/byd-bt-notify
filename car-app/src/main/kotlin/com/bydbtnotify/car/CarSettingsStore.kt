package com.bydbtnotify.car

import android.content.Context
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
    val githubToken: String = "",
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
            githubToken = prefs.getString(KEY_GH_TOKEN, "") ?: "",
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
            .putString(KEY_GH_TOKEN, next.githubToken)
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
    fun setGithubToken(v: String) = update { it.copy(githubToken = v) }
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
        private const val KEY_GH_TOKEN = "github_token"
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
