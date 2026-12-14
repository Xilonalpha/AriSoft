package com.arisoft.companion.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val AriSoftBlack       = Color(0xFF070B14)
val AriSoftDarkNavy    = Color(0xFF0D1425)
val AriSoftSurface     = Color(0xFF111B2E)
val AriSoftSurfaceHigh = Color(0xFF1A2540)
val AriSoftBorder      = Color(0xFF1E3054)

val AriSoftBlue        = Color(0xFF4F8EF7)
val AriSoftBlueBright  = Color(0xFF70A9FF)
val AriSoftPurple      = Color(0xFF9B5DE5)
val AriSoftViolet      = Color(0xFF7B2FBE)
val AriSoftCyan        = Color(0xFF00D4FF)
val AriSoftGreen       = Color(0xFF00E5A0)
val AriSoftAmber       = Color(0xFFFFB703)
val AriSoftRed         = Color(0xFFFF4D6D)

val AriSoftTextPrimary   = Color(0xFFE8F0FE)
val AriSoftTextSecondary = Color(0xFF8DA3C7)
val AriSoftTextMuted     = Color(0xFF4A6080)

private val AriSoftDarkColorScheme = darkColorScheme(
    primary          = AriSoftBlue,
    onPrimary        = Color.White,
    primaryContainer = Color(0xFF1A3A6E),
    secondary        = AriSoftPurple,
    onSecondary      = Color.White,
    tertiary         = AriSoftCyan,
    background       = AriSoftBlack,
    onBackground     = AriSoftTextPrimary,
    surface          = AriSoftSurface,
    onSurface        = AriSoftTextPrimary,
    surfaceVariant   = AriSoftSurfaceHigh,
    onSurfaceVariant = AriSoftTextSecondary,
    outline          = AriSoftBorder,
    error            = AriSoftRed
)

val AriSoftTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize   = 28.sp,
        color      = AriSoftTextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 22.sp,
        color      = AriSoftTextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 18.sp,
        color      = AriSoftTextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize   = 15.sp,
        color      = AriSoftTextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize   = 15.sp,
        lineHeight = 22.sp,
        color      = AriSoftTextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize   = 13.sp,
        lineHeight = 19.sp,
        color      = AriSoftTextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize   = 11.sp,
        color      = AriSoftTextMuted
    )
)

@Composable
fun AriSoftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AriSoftDarkColorScheme,
        typography  = AriSoftTypography,
        content     = content
    )
}
