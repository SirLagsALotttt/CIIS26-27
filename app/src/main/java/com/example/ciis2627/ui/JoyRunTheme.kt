package com.example.ciis2627.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val JoyGreen = Color(0xFF123F31)
val JoyLime = Color(0xFFBDEB65)
val JoyBackground = Color(0xFFF6F8F4)

private val colors = lightColorScheme(
    primary = JoyGreen,
    onPrimary = Color.White,
    secondary = JoyLime,
    background = JoyBackground,
    surface = Color.White
)

@Composable
fun JoyRunTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
