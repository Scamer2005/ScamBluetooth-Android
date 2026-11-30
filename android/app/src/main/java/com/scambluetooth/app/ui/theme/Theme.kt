package com.scambluetooth.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ScamColors {
    val BackgroundAnthracite = Color(0xFF0D0F14)
    val SurfaceGraphite = Color(0xFF161A22)
    val SurfaceElevated = Color(0xFF1E232E)
    val SurfaceMuted = Color(0xFF12151C)
    val BorderSubtle = Color(0xFF282F3E)
    val BorderStrong = Color(0xFF384256)

    val ElectricBlue = Color(0xFF2979FF)
    val ElectricBlueSoft = Color(0x222979FF)
    val ActiveGreen = Color(0xFF22C55E)
    val ActiveGreenSoft = Color(0x2222C55E)
    val ErrorRed = Color(0xFFEF4444)
    val ErrorRedSoft = Color(0x22EF4444)
    val WarningAmber = Color(0xFFF59E0B)
    val WarningAmberSoft = Color(0x22F59E0B)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val ScamDarkColorScheme = darkColorScheme(
    primary = ScamColors.ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = ScamColors.ElectricBlueSoft,
    onPrimaryContainer = Color(0xFF93C5FD),
    secondary = ScamColors.ActiveGreen,
    onSecondary = Color(0xFF052E16),
    background = ScamColors.BackgroundAnthracite,
    onBackground = ScamColors.TextPrimary,
    surface = ScamColors.SurfaceGraphite,
    onSurface = ScamColors.TextPrimary,
    surfaceVariant = ScamColors.SurfaceElevated,
    onSurfaceVariant = ScamColors.TextSecondary,
    outline = ScamColors.BorderSubtle,
    error = ScamColors.ErrorRed,
    onError = Color.White,
    errorContainer = ScamColors.ErrorRedSoft,
    onErrorContainer = Color(0xFFFCA5A5)
)

private val ScamTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    )
)

val TabularNumberStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

@Composable
fun ScamBluetoothTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScamDarkColorScheme,
        typography = ScamTypography,
        content = content
    )
}
