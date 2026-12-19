package dev.levyvix.anitupi.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Extra colours Material's scheme has no role for (flat surfaces + hairlines). */
data class AniColors(
    val canvas: Color,
    val canvasWeak: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textWeak: Color,
    val textTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val teal: Color,
    val danger: Color,
    val success: Color,
    val isDark: Boolean,
)

val LocalAniColors =
    staticCompositionLocalOf {
        darkAniColors
    }

val darkAniColors =
    AniColors(
        canvas = Color(0xFF0E0E0E),
        canvasWeak = Color(0xFF090909),
        surface = Color(0xFF161616),
        surfaceRaised = Color(0xFF1E1E1E),
        border = Color(0xFF2A2A2A),
        borderStrong = Color(0xFF414141),
        text = Color(0xFFF0F0F0),
        textWeak = Color(0xFFA9A9A9),
        textTertiary = Color(0xFF7C7C7C),
        accent = Color(0xFFFFB454),
        onAccent = Color(0xFF1A1206),
        teal = Color(0xFF62CFC3),
        danger = Color(0xFFFF7A72),
        success = Color(0xFF7CD992),
        isDark = true,
    )

val lightAniColors =
    AniColors(
        canvas = Color(0xFFFAFAF8),
        canvasWeak = Color(0xFFF2F1EE),
        surface = Color(0xFFFFFFFF),
        surfaceRaised = Color(0xFFF6F5F2),
        border = Color(0xFFE4E2DD),
        borderStrong = Color(0xFFC9C6BF),
        text = Color(0xFF161616),
        textWeak = Color(0xFF5C5C5C),
        textTertiary = Color(0xFF7A7A7A),
        accent = Color(0xFFB86A00),
        onAccent = Color(0xFFFFFFFF),
        teal = Color(0xFF0F7F76),
        danger = Color(0xFFC0392B),
        success = Color(0xFF1E7D3A),
        isDark = false,
    )

private fun AniColors.toScheme(): ColorScheme =
    if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = Color(0xFF3A2A12),
            onPrimaryContainer = accent,
            secondary = teal,
            onSecondary = Color(0xFF06201E),
            background = canvas,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceRaised,
            onSurfaceVariant = textWeak,
            outline = borderStrong,
            outlineVariant = border,
            error = danger,
            onError = Color(0xFF2A0A08),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = Color(0xFFFFE7C7),
            onPrimaryContainer = Color(0xFF3A2A12),
            secondary = teal,
            onSecondary = Color.White,
            background = canvas,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceRaised,
            onSurfaceVariant = textWeak,
            outline = borderStrong,
            outlineVariant = border,
            error = danger,
            onError = Color.White,
        )
    }

private val AniTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.6).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.4).sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                letterSpacing = (-0.2).sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                lineHeight = 23.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.1.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                letterSpacing = 0.2.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.3.sp,
            ),
    )

@Composable
fun AniTupiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) darkAniColors else lightAniColors
    androidx.compose.runtime.CompositionLocalProvider(LocalAniColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toScheme(),
            typography = AniTypography,
            content = content,
        )
    }
}

object Dimens {
    val screenPadding = 16.dp
    val cardRadius = 12.dp
    val smallRadius = 8.dp
    val pillRadius = 6.dp
}
