package com.bydbtnotify.car

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CarSettings(
    val bannerEnabled: Boolean = true,
    val ttsEnabled: Boolean = true,
    val privacyMode: Boolean = false
)

class CarSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(
        CarSettings(
            bannerEnabled = prefs.getBoolean(KEY_BANNER, true),
            ttsEnabled = prefs.getBoolean(KEY_TTS, true),
            privacyMode = prefs.getBoolean(KEY_PRIVACY, false)
        )
    )
    val settings: StateFlow<CarSettings> = _settings.asStateFlow()

    fun setBannerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BANNER, enabled).apply()
        _settings.value = _settings.value.copy(bannerEnabled = enabled)
    }

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS, enabled).apply()
        _settings.value = _settings.value.copy(ttsEnabled = enabled)
    }

    fun setPrivacyMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRIVACY, enabled).apply()
        _settings.value = _settings.value.copy(privacyMode = enabled)
    }

    companion object {
        private const val PREFS_NAME = "byd_bt_notify_car"
        private const val KEY_BANNER = "banner_enabled"
        private const val KEY_TTS = "tts_enabled"
        private const val KEY_PRIVACY = "privacy_mode"

        @Volatile
        private var instance: CarSettingsStore? = null

        fun get(context: Context): CarSettingsStore {
            return instance ?: synchronized(this) {
                instance ?: CarSettingsStore(context).also { instance = it }
            }
        }
    }
}
