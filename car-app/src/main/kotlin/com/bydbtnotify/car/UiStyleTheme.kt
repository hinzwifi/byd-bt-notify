package com.bydbtnotify.car

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bydbtnotify.shared.AccentPreset
import com.bydbtnotify.shared.WcagContrastEngine

enum class UiDesignSystem(val displayName: String, val shortName: String) {
    MATERIAL_3("Material Design 3", "Material 3"),
    COMPOSE_UNSTYLED("Compose Unstyled", "Unstyled"),
    LUMO_UI("Lumo UI", "Lumo"),
    FLUENT_2("Microsoft Fluent 2", "Fluent 2"),
    ONE_UI("Samsung One UI", "One UI"),
    CUPERTINO("Apple HIG (Cupertino)", "Cupertino")
}

data class DesignTokens(
    val colorScheme: ColorScheme,
    val primaryBg: Color,
    val primaryFg: Color,
    val cardCorner: Dp,
    val buttonCorner: Dp,
    val cardBorderWidth: Dp,
    val cardBorderColor: Color,
    val bannerBgHex: String,
    val bannerTitleHex: String,
    val bannerBodyHex: String,
    val bannerCornerDp: Int,
    val accentHex: String
)

object UiStyleTokens {
    fun resolve(
        style: UiDesignSystem,
        isDark: Boolean,
        accent: AccentPreset = AccentPreset.OCEAN
    ): DesignTokens {
        // Mathematically guaranteed WCAG 2.1 AAA (>= 7.0:1) contrast for primary controls
        val aaaBgRgb = WcagContrastEngine.ensureAaaBackground(accent.bgRgb(isDark), 0xFFFFFF)
        val aaaFgRgb = WcagContrastEngine.bestForegroundRgb(aaaBgRgb)
        val primaryColor = Color(0xFF000000L or aaaBgRgb.toLong())
        val onPrimaryColor = Color(0xFF000000L or aaaFgRgb.toLong())
        val accentHex = WcagContrastEngine.toHex(aaaBgRgb)

        return when (style) {
            UiDesignSystem.MATERIAL_3 -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF065F46), background = Color(0xFF090F1D),
                    surface = Color(0xFF111827), surfaceVariant = Color(0xFF1E293B),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF065F46), background = Color(0xFFF1F5F9),
                    surface = Color.White, surfaceVariant = Color(0xFFE2E8F0),
                    onBackground = Color(0xFF09090B), onSurface = Color(0xFF09090B)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 20.dp, buttonCorner = 16.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1),
                bannerBgHex = if (isDark) "#F70F172A" else "#F8FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#09090B",
                bannerBodyHex = if (isDark) "#F1F5F9" else "#1E293B",
                bannerCornerDp = 20, accentHex = accentHex
            )

            UiDesignSystem.COMPOSE_UNSTYLED -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF3F3F46), background = Color(0xFF09090B),
                    surface = Color(0xFF18181B), surfaceVariant = Color(0xFF27272A),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF52525B), background = Color(0xFFFAFAFA),
                    surface = Color.White, surfaceVariant = Color(0xFFF4F4F5),
                    onBackground = Color(0xFF09090B), onSurface = Color(0xFF09090B)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 8.dp, buttonCorner = 6.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF52525B) else Color(0xFFD4D4D8),
                bannerBgHex = if (isDark) "#F718181B" else "#F8FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#09090B",
                bannerBodyHex = if (isDark) "#E4E4E7" else "#27272A",
                bannerCornerDp = 8, accentHex = accentHex
            )

            UiDesignSystem.LUMO_UI -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF5B21B6), background = Color(0xFF0F1020),
                    surface = Color(0xFF1A1C33), surfaceVariant = Color(0xFF262947),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF4C1D95), background = Color(0xFFF5F6FF),
                    surface = Color.White, surfaceVariant = Color(0xFFE8EAFF),
                    onBackground = Color(0xFF0F1020), onSurface = Color(0xFF0F1020)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 14.dp, buttonCorner = 12.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF4338CA) else Color(0xFFC7D2FE),
                bannerBgHex = if (isDark) "#F71A1C33" else "#F8FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#0F1020",
                bannerBodyHex = if (isDark) "#E0E7FF" else "#1E1B4B",
                bannerCornerDp = 14, accentHex = accentHex
            )

            UiDesignSystem.FLUENT_2 -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF0369A1), background = Color(0xFF1F1F1F),
                    surface = Color(0xFF2B2B2B), surfaceVariant = Color(0xFF383838),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF0369A1), background = Color(0xFFF3F3F3),
                    surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFEAEAEA),
                    onBackground = Color(0xFF111111), onSurface = Color(0xFF111111)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 10.dp, buttonCorner = 8.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF525252) else Color(0xFFD1D1D1),
                bannerBgHex = if (isDark) "#F52B2B2B" else "#F8FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#111111",
                bannerBodyHex = if (isDark) "#E5E5E5" else "#262626",
                bannerCornerDp = 10, accentHex = accentHex
            )

            UiDesignSystem.ONE_UI -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF1E40AF), background = Color(0xFF000000),
                    surface = Color(0xFF17171A), surfaceVariant = Color(0xFF25252A),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF1E40AF), background = Color(0xFFF6F6F8),
                    surface = Color.White, surfaceVariant = Color(0xFFEBEBF0),
                    onBackground = Color(0xFF09090B), onSurface = Color(0xFF09090B)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 26.dp, buttonCorner = 22.dp, cardBorderWidth = 0.dp,
                cardBorderColor = Color.Transparent,
                bannerBgHex = if (isDark) "#F717171A" else "#F8FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#09090B",
                bannerBodyHex = if (isDark) "#E4E4E7" else "#18181B",
                bannerCornerDp = 26, accentHex = accentHex
            )

            UiDesignSystem.CUPERTINO -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF15803D), background = Color(0xFF000000),
                    surface = Color(0xFF1C1C1E), surfaceVariant = Color(0xFF2C2C2E),
                    onBackground = Color.White, onSurface = Color.White
                ) else lightColorScheme(
                    primary = primaryColor, onPrimary = onPrimaryColor,
                    secondary = Color(0xFF15803D), background = Color(0xFFF2F2F7),
                    surface = Color.White, surfaceVariant = Color(0xFFE5E5EA),
                    onBackground = Color(0xFF000000), onSurface = Color(0xFF000000)
                ),
                primaryBg = primaryColor, primaryFg = onPrimaryColor,
                cardCorner = 16.dp, buttonCorner = 12.dp, cardBorderWidth = 0.5.dp,
                cardBorderColor = if (isDark) Color(0xFF38383A) else Color(0xFFC6C6C8),
                bannerBgHex = if (isDark) "#F21C1C1E" else "#F7FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#000000",
                bannerBodyHex = if (isDark) "#F2F2F7" else "#1C1C1E",
                bannerCornerDp = 16, accentHex = accentHex
            )
        }
    }
}
