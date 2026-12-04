package com.bydbtnotify.shared

import org.junit.Assert.assertTrue
import org.junit.Test

class WcagContrastEngineTest {

    @Test
    fun allAccentPresetsPassWcagAaaInDarkAndLightModes() {
        for (preset in AccentPreset.entries) {
            for (isDark in listOf(true, false)) {
                val bg = WcagContrastEngine.ensureAaaBackground(preset.bgRgb(isDark), 0xFFFFFF)
                val fg = WcagContrastEngine.bestForegroundRgb(bg)
                val ratio = WcagContrastEngine.contrastRatio(bg, fg)
                assertTrue(
                    "Preset ${preset.label} (dark=$isDark) ratio=$ratio must be >= 7.0 (WCAG AAA)",
                    ratio >= WcagContrastEngine.AAA_NORMAL_RATIO
                )
            }
        }
    }

    @Test
    fun darkAndLightSurfacesPassWcagAaaTextContrast() {
        // Dark surface #0F172A with #FFFFFF text
        assertTrue(WcagContrastEngine.contrastRatio(0x0F172A, 0xFFFFFF) >= 7.0)
        // Light surface #FFFFFF with #0F172A text
        assertTrue(WcagContrastEngine.contrastRatio(0xFFFFFF, 0x0F172A) >= 7.0)
    }
}
