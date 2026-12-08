package com.example.ciis2627.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val JoyRunColors = lightColorScheme(
    primary = Color(0xFF153B31),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9F2E3),
    onPrimaryContainer = Color(0xFF153B31),
    secondaryContainer = Color(0xFFD5F76B),
    onSecondaryContainer = Color(0xFF172E24),
    background = Color(0xFFFCFDFB),
    surface = Color(0xFFFCFDFB),
    onBackground = Color(0xFF163B32),
    onSurface = Color(0xFF163B32),
    surfaceVariant = Color(0xFFF0F4EF),
    onSurfaceVariant = Color(0xFF50665E),
    outline = Color(0xFF73867A),
    outlineVariant = Color(0xFFDAE3D8)
)

private val JoyRunTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
)

@Composable
fun JoyRunTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = JoyRunColors, typography = JoyRunTypography, content = content)
}
