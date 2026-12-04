package com.bydbtnotify.phone

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.WcagContrastEngine

enum class PhoneUiDesignSystem(val displayName: String) {
    MATERIAL_3("Material Design 3"),
    COMPOSE_UNSTYLED("Compose Unstyled"),
    LUMO_UI("Lumo UI"),
    FLUENT_2("Microsoft Fluent 2"),
    ONE_UI("Samsung One UI"),
    CUPERTINO("Apple HIG (Cupertino)")
}

data class PhoneDesignTokens(
    val colorScheme: ColorScheme,
    val cardCorner: Dp,
    val buttonCorner: Dp
)

object PhoneUiStyleTokens {
    fun resolve(style: PhoneUiDesignSystem, accent: AccentPreset = AccentPreset.OCEAN): PhoneDesignTokens {
        val aaaBg = WcagContrastEngine.ensureAaaBackground(accent.bgRgb(true), 0xFFFFFF)
        val aaaFg = WcagContrastEngine.bestForegroundRgb(aaaBg)
        val primary = Color(0xFF000000L or aaaBg.toLong())
        val onPrimary = Color(0xFF000000L or aaaFg.toLong())
        return when (style) {
            PhoneUiDesignSystem.MATERIAL_3 -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF0B1120), surface = Color(0xFF111827), surfaceVariant = Color(0xFF1E293B)),
                16.dp, 14.dp
            )
            PhoneUiDesignSystem.COMPOSE_UNSTYLED -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF09090B), surface = Color(0xFF18181B), surfaceVariant = Color(0xFF27272A)),
                6.dp, 6.dp
            )
            PhoneUiDesignSystem.LUMO_UI -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF0F1020), surface = Color(0xFF1A1C33), surfaceVariant = Color(0xFF262947)),
                14.dp, 12.dp
            )
            PhoneUiDesignSystem.FLUENT_2 -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF1F1F1F), surface = Color(0xFF2B2B2B), surfaceVariant = Color(0xFF383838)),
                8.dp, 6.dp
            )
            PhoneUiDesignSystem.ONE_UI -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF000000), surface = Color(0xFF17171A), surfaceVariant = Color(0xFF25252A)),
                24.dp, 20.dp
            )
            PhoneUiDesignSystem.CUPERTINO -> PhoneDesignTokens(
                darkColorScheme(primary = primary, onPrimary = onPrimary, background = Color(0xFF000000), surface = Color(0xFF1C1C1E), surfaceVariant = Color(0xFF2C2C2E)),
                14.dp, 12.dp
            )
        }
    }
}
