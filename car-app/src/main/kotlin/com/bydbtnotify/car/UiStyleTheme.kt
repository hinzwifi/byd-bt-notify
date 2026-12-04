package com.bydbtnotify.car

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    fun resolve(style: UiDesignSystem, isDark: Boolean): DesignTokens {
        return when (style) {
            UiDesignSystem.MATERIAL_3 -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFF38BDF8), onPrimary = Color(0xFF082F49),
                    secondary = Color(0xFF34D399), background = Color(0xFF090F1D),
                    surface = Color(0xFF111827), surfaceVariant = Color(0xFF1E293B)
                ) else lightColorScheme(
                    primary = Color(0xFF0284C7), onPrimary = Color.White,
                    secondary = Color(0xFF059669), background = Color(0xFFF1F5F9),
                    surface = Color.White, surfaceVariant = Color(0xFFE2E8F0)
                ),
                cardCorner = 20.dp, buttonCorner = 16.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1),
                bannerBgHex = if (isDark) "#F50F172A" else "#F7FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#0F172A",
                bannerBodyHex = if (isDark) "#E2E8F0" else "#334155",
                bannerCornerDp = 20, accentHex = "#38BDF8"
            )

            UiDesignSystem.COMPOSE_UNSTYLED -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFFF8FAFC), onPrimary = Color(0xFF09090B),
                    secondary = Color(0xFFA1A1AA), background = Color(0xFF09090B),
                    surface = Color(0xFF18181B), surfaceVariant = Color(0xFF27272A)
                ) else lightColorScheme(
                    primary = Color(0xFF18181B), onPrimary = Color.White,
                    secondary = Color(0xFF52525B), background = Color(0xFFFAFAFA),
                    surface = Color.White, surfaceVariant = Color(0xFFF4F4F5)
                ),
                cardCorner = 8.dp, buttonCorner = 6.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF3F3F46) else Color(0xFFD4D4D8),
                bannerBgHex = if (isDark) "#F518181B" else "#F7FFFFFF",
                bannerTitleHex = if (isDark) "#FAFAFA" else "#09090B",
                bannerBodyHex = if (isDark) "#D4D4D8" else "#3F3F46",
                bannerCornerDp = 8, accentHex = if (isDark) "#FAFAFA" else "#18181B"
            )

            UiDesignSystem.LUMO_UI -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFF818CF8), onPrimary = Color(0xFF1E1B4B),
                    secondary = Color(0xFFA78BFA), background = Color(0xFF0F1020),
                    surface = Color(0xFF1A1C33), surfaceVariant = Color(0xFF262947)
                ) else lightColorScheme(
                    primary = Color(0xFF4F46E5), onPrimary = Color.White,
                    secondary = Color(0xFF7C3AED), background = Color(0xFFF5F6FF),
                    surface = Color.White, surfaceVariant = Color(0xFFE8EAFF)
                ),
                cardCorner = 14.dp, buttonCorner = 12.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF3B3F6B) else Color(0xFFC7D2FE),
                bannerBgHex = if (isDark) "#F51A1C33" else "#F7FFFFFF",
                bannerTitleHex = if (isDark) "#F8FAFC" else "#1E1B4B",
                bannerBodyHex = if (isDark) "#C7D2FE" else "#3730A3",
                bannerCornerDp = 14, accentHex = "#6366F1"
            )

            UiDesignSystem.FLUENT_2 -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFF4CC2FF), onPrimary = Color(0xFF001E2E),
                    secondary = Color(0xFF60CDFF), background = Color(0xFF1F1F1F),
                    surface = Color(0xFF2B2B2B), surfaceVariant = Color(0xFF383838)
                ) else lightColorScheme(
                    primary = Color(0xFF0078D4), onPrimary = Color.White,
                    secondary = Color(0xFF106EBE), background = Color(0xFFF3F3F3),
                    surface = Color(0xFFFAFAFA), surfaceVariant = Color(0xFFEAEAEA)
                ),
                cardCorner = 10.dp, buttonCorner = 8.dp, cardBorderWidth = 1.dp,
                cardBorderColor = if (isDark) Color(0xFF4A4A4A) else Color(0xFFD1D1D1),
                bannerBgHex = if (isDark) "#F22B2B2B" else "#F5FAFAFA",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#1B1B1B",
                bannerBodyHex = if (isDark) "#D6D6D6" else "#424242",
                bannerCornerDp = 10, accentHex = "#0078D4"
            )

            UiDesignSystem.ONE_UI -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFF3E91FF), onPrimary = Color.White,
                    secondary = Color(0xFF0381FE), background = Color(0xFF000000),
                    surface = Color(0xFF17171A), surfaceVariant = Color(0xFF25252A)
                ) else lightColorScheme(
                    primary = Color(0xFF1259FF), onPrimary = Color.White,
                    secondary = Color(0xFF0381FE), background = Color(0xFFF6F6F8),
                    surface = Color.White, surfaceVariant = Color(0xFFEBEBF0)
                ),
                cardCorner = 26.dp, buttonCorner = 22.dp, cardBorderWidth = 0.dp,
                cardBorderColor = Color.Transparent,
                bannerBgHex = if (isDark) "#F717171A" else "#F7FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#111111",
                bannerBodyHex = if (isDark) "#D4D4D8" else "#3F3F46",
                bannerCornerDp = 26, accentHex = "#1259FF"
            )

            UiDesignSystem.CUPERTINO -> DesignTokens(
                colorScheme = if (isDark) darkColorScheme(
                    primary = Color(0xFF0A84FF), onPrimary = Color.White,
                    secondary = Color(0xFF30D158), background = Color(0xFF000000),
                    surface = Color(0xFF1C1C1E), surfaceVariant = Color(0xFF2C2C2E)
                ) else lightColorScheme(
                    primary = Color(0xFF007AFF), onPrimary = Color.White,
                    secondary = Color(0xFF34C759), background = Color(0xFFF2F2F7),
                    surface = Color.White, surfaceVariant = Color(0xFFE5E5EA)
                ),
                cardCorner = 16.dp, buttonCorner = 12.dp, cardBorderWidth = 0.5.dp,
                cardBorderColor = if (isDark) Color(0xFF38383A) else Color(0xFFC6C6C8),
                bannerBgHex = if (isDark) "#ED1C1C1E" else "#F2FFFFFF",
                bannerTitleHex = if (isDark) "#FFFFFF" else "#000000",
                bannerBodyHex = if (isDark) "#EBEBF5" else "#3C3C43",
                bannerCornerDp = 16, accentHex = "#0A84FF"
            )
        }
    }
}
