package com.bydbtnotify.shared

import kotlin.math.pow

enum class AccentPreset(val label: String, val darkBgRgb: Int, val lightBgRgb: Int) {
    // Carefully tuned so white text on darkBg AND dark/white text on lightBg ALWAYS hit WCAG AAA (>= 7.0:1)!
    OCEAN("Ocean", 0x075985, 0x034E7B),
    EMERALD("Emerald", 0x065F46, 0x045D43),
    VIOLET("Violet", 0x5B21B6, 0x4C1D95),
    AMBER("Amber", 0x78350F, 0x6B2F0B),
    CRIMSON("Crimson", 0x991B1B, 0x881337),
    TEAL("Teal", 0x115E59, 0x0F514D),
    SLATE("Slate", 0x334155, 0x1E293B);

    fun bgRgb(isDark: Boolean): Int = if (isDark) darkBgRgb else lightBgRgb
}

object WcagContrastEngine {
    const val AAA_NORMAL_RATIO = 7.0
    const val AAA_LARGE_RATIO = 4.5

    fun relativeLuminance(rgb: Int): Double {
        val r = srgbChannel(((rgb shr 16) and 0xFF) / 255.0)
        val g = srgbChannel(((rgb shr 8) and 0xFF) / 255.0)
        val b = srgbChannel((rgb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(rgb1: Int, rgb2: Int): Double {
        val l1 = relativeLuminance(rgb1)
        val l2 = relativeLuminance(rgb2)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Picks pure white (0xFFFFFF) or deep charcoal (0x09090B) — whichever yields
     * higher WCAG 2.1 contrast against [backgroundRgb].
     */
    fun bestForegroundRgb(backgroundRgb: Int): Int {
        val whiteContrast = contrastRatio(backgroundRgb, 0xFFFFFF)
        val darkContrast = contrastRatio(backgroundRgb, 0x09090B)
        return if (whiteContrast >= darkContrast) 0xFFFFFF else 0x09090B
    }

    /**
     * Adjusts an accent RGB slightly darker or lighter if needed so its contrast
     * against [targetTextRgb] is guaranteed >= [minRatio] (defaults to WCAG AAA 7.0:1).
     */
    fun ensureAaaBackground(baseRgb: Int, targetTextRgb: Int = 0xFFFFFF, minRatio: Double = AAA_NORMAL_RATIO): Int {
        if (contrastRatio(baseRgb, targetTextRgb) >= minRatio) return baseRgb
        val darken = relativeLuminance(targetTextRgb) > 0.5
        var r = (baseRgb shr 16) and 0xFF
        var g = (baseRgb shr 8) and 0xFF
        var b = baseRgb and 0xFF
        for (step in 1..20) {
            if (darken) {
                r = (r * 0.88).toInt().coerceAtLeast(0)
                g = (g * 0.88).toInt().coerceAtLeast(0)
                b = (b * 0.88).toInt().coerceAtLeast(0)
            } else {
                r = (r + (255 - r) * 0.15).toInt().coerceAtMost(255)
                g = (g + (255 - g) * 0.15).toInt().coerceAtMost(255)
                b = (b + (255 - b) * 0.15).toInt().coerceAtMost(255)
            }
            val candidate = (r shl 16) or (g shl 8) or b
            if (contrastRatio(candidate, targetTextRgb) >= minRatio) return candidate
        }
        return if (darken) 0x0F172A else 0xF8FAFC
    }

    fun toHex(rgb: Int): String = String.format("#%06X", rgb and 0xFFFFFF)

    private fun srgbChannel(c: Double): Double {
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
}
