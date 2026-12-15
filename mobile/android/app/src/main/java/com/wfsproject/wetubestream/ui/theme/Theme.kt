package com.wfsproject.wetubestream.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val AccentPresets: List<Pair<Long, String>> = listOf(
    0xFF0033L to "YouTube Red",
    0xF0307EL to "Pink",
    0xAB47BCL to "Purple",
    0x3EA6FFL to "Blue",
    0x00BFA5L to "Teal",
    0x2BA640L to "Green",
    0xFFA000L to "Amber"
)

object YouTubeColors {
    val Red = Color(0xFFFF0033)
    val LiveRed = Color(0xFFCC0000)
    val DarkBg = Color(0xFF0F0F0F)
    val DarkSurface = Color(0xFF0F0F0F)
    val DarkSurfaceElevated = Color(0xFF212121)
    val DarkChip = Color(0xFF272727)
    val DarkTextPrimary = Color(0xFFF1F1F1)
    val DarkTextSecondary = Color(0xFFAAAAAA)
    val DarkDivider = Color(0xFF2A2A2A)

    val LightBg = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceElevated = Color(0xFFF8F8F8)
    val LightChip = Color(0xFFF2F2F2)
    val LightTextPrimary = Color(0xFF0F0F0F)
    val LightTextSecondary = Color(0xFF606060)
    val LightDivider = Color(0xFFE5E5E5)
}

val WeTubeTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun WeTubeTheme(
    themeMode: String,
    accentHex: Long,
    oledBlack: Boolean,
    highContrast: Boolean,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val rawAccent = accentHex and 0xFFFFFFL
    val darkAccent = Color((0xFF000000L or rawAccent).toInt())
    val darkOnAccent = if (rawAccent == 0x3EA6FFL || rawAccent == 0xFFA000L || rawAccent == 0x00BFA5L || rawAccent == 0x2BA640L) {
        Color(0xFF0B0B0D)
    } else {
        Color.White
    }
    // Darken bright accents on light surfaces so primary text & buttons maintain >= 4.5:1 WCAG AA contrast.
    val lightAccent = when (rawAccent) {
        0x3EA6FFL -> Color(0xFF0B6BCB)
        0x00BFA5L -> Color(0xFF00796B)
        0xFFA000L -> Color(0xFFAD5F00)
        0x2BA640L -> Color(0xFF1E7E34)
        0xFF0033L -> Color(0xFFD5002B)
        0xF0307EL -> Color(0xFFC2185B)
        else -> darkAccent
    }
    val lightOnAccent = Color.White

    val scheme = if (dynamicColor && !highContrast && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val ctx = LocalContext.current
        val dynamic = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        if (dark && oledBlack) {
            dynamic.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color.Black
            )
        } else {
            dynamic
        }
    } else if (dark) {
        val bg = if (oledBlack) Color.Black else YouTubeColors.DarkBg
        val surf = if (oledBlack) Color.Black else YouTubeColors.DarkSurface
        val surf2 = if (oledBlack) Color(0xFF1A1A1A) else YouTubeColors.DarkChip
        val elev = if (oledBlack) Color(0xFF121212) else YouTubeColors.DarkSurfaceElevated
        val containerHighest = if (oledBlack) Color(0xFF222226) else Color(0xFF2E2E32)
        val tintedContainer = darkAccent.copy(alpha = 0.22f).compositeOver(surf)
        darkColorScheme(
            primary = darkAccent,
            onPrimary = darkOnAccent,
            primaryContainer = tintedContainer,
            onPrimaryContainer = YouTubeColors.DarkTextPrimary,
            secondary = darkAccent,
            onSecondary = darkOnAccent,
            secondaryContainer = if (oledBlack) Color(0xFF28282E) else Color(0xFF3A3A40),
            onSecondaryContainer = YouTubeColors.DarkTextPrimary,
            background = bg,
            onBackground = YouTubeColors.DarkTextPrimary,
            surface = surf,
            onSurface = YouTubeColors.DarkTextPrimary,
            surfaceVariant = surf2,
            onSurfaceVariant = if (highContrast) Color(0xFFDCDCE2) else YouTubeColors.DarkTextSecondary,
            surfaceContainerLowest = bg,
            surfaceContainerLow = bg,
            surfaceContainer = elev,
            surfaceContainerHigh = surf2,
            surfaceContainerHighest = containerHighest,
            outline = if (highContrast) Color(0xFF646470) else YouTubeColors.DarkDivider,
            outlineVariant = if (highContrast) Color(0xFF4C4C56) else Color(0xFF333338),
            inverseSurface = YouTubeColors.LightSurfaceElevated,
            inverseOnSurface = YouTubeColors.LightTextPrimary
        )
    } else {
        val surf = YouTubeColors.LightSurface
        val tintedContainer = lightAccent.copy(alpha = 0.14f).compositeOver(surf)
        lightColorScheme(
            primary = lightAccent,
            onPrimary = lightOnAccent,
            primaryContainer = tintedContainer,
            onPrimaryContainer = YouTubeColors.LightTextPrimary,
            secondary = lightAccent,
            onSecondary = lightOnAccent,
            secondaryContainer = Color(0xFFE0E2E7),
            onSecondaryContainer = YouTubeColors.LightTextPrimary,
            background = YouTubeColors.LightBg,
            onBackground = YouTubeColors.LightTextPrimary,
            surface = surf,
            onSurface = YouTubeColors.LightTextPrimary,
            surfaceVariant = YouTubeColors.LightChip,
            onSurfaceVariant = if (highContrast) Color(0xFF282828) else YouTubeColors.LightTextSecondary,
            surfaceContainerLowest = YouTubeColors.LightBg,
            surfaceContainerLow = YouTubeColors.LightBg,
            surfaceContainer = YouTubeColors.LightSurfaceElevated,
            surfaceContainerHigh = YouTubeColors.LightChip,
            surfaceContainerHighest = Color(0xFFEAECEF),
            outline = if (highContrast) Color(0xFF848494) else YouTubeColors.LightDivider,
            outlineVariant = if (highContrast) Color(0xFF9A9AA8) else Color(0xFFDADDE2),
            inverseSurface = YouTubeColors.DarkSurfaceElevated,
            inverseOnSurface = YouTubeColors.DarkTextPrimary
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = WeTubeTypography,
        content = content
    )
}
