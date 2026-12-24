package com.mremotedroid.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// AMN Conseil
private val Blue = Color(0xFF22407F)
private val Teal = Color(0xFF2AA39C)
private val TealLight = Color(0xFF7FD3C4)

private val LightColors = lightColorScheme(
    primary = Blue,
    secondary = Teal
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    secondary = Color(0xFF94A3B8)
)

@Composable
fun MRemoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
