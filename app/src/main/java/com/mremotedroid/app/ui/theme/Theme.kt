package com.mremotedroid.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mremotedroid.app.R

// AMN Conseil: blue #22407F, night #15254A, teal #2AA39C. Teal text is darkened to stay readable.
private val LightColors = lightColorScheme(
    primary = Color(0xFF22407F), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E8F6), onPrimaryContainer = Color(0xFF15254A),
    secondary = Color(0xFF17746E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F0EE), onSecondaryContainer = Color(0xFF135F5A),
    tertiary = Color(0xFF7A3A00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE9D1), onTertiaryContainer = Color(0xFF7A3A00),
    error = Color(0xFFA3262F), onError = Color.White,
    background = Color(0xFFF2F5F9), onBackground = Color(0xFF15254A),
    surface = Color(0xFFF2F5F9), onSurface = Color(0xFF15254A),
    surfaceVariant = Color(0xFFE8EDF5), onSurfaceVariant = Color(0xFF56637D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8EDF5),
    outline = Color(0xFF7C89A3), outlineVariant = Color(0xFFDDE4EE),
    inverseSurface = Color(0xFF15254A), inverseOnSurface = Color(0xFFF2F5F9)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD3C4), onPrimary = Color(0xFF0B1326),
    primaryContainer = Color(0xFF22345C), onPrimaryContainer = Color(0xFFEEF3FB),
    secondary = Color(0xFF7FD3C4), onSecondary = Color(0xFF0B1326),
    secondaryContainer = Color(0xFF173C46), onSecondaryContainer = Color(0xFF9BE3D6),
    tertiary = Color(0xFFFFBE7A), onTertiary = Color(0xFF3A1D00),
    tertiaryContainer = Color(0xFF41301F), onTertiaryContainer = Color(0xFFFFBE7A),
    error = Color(0xFFFF9AA0), onError = Color(0xFF4A0A10),
    background = Color(0xFF0B1326), onBackground = Color(0xFFEEF3FB),
    surface = Color(0xFF0B1326), onSurface = Color(0xFFEEF3FB),
    surfaceVariant = Color(0xFF1D2A48), onSurfaceVariant = Color(0xFFA3B1CB),
    surfaceContainerLowest = Color(0xFF15203A), surfaceContainerLow = Color(0xFF15203A),
    surfaceContainer = Color(0xFF15203A), surfaceContainerHigh = Color(0xFF1A2745),
    surfaceContainerHighest = Color(0xFF24314F),
    outline = Color(0xFF7C8BA8), outlineVariant = Color(0xFF2A385A),
    inverseSurface = Color(0xFFEEF3FB), inverseOnSurface = Color(0xFF0B1326)
)

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(
    R.font.instrument_sans,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

private val Instrument = FontFamily(face(400), face(500), face(600), face(700))

private val AppTypography = Typography().run {
    fun TextStyle.on(weight: FontWeight? = null) =
        if (weight == null) copy(fontFamily = Instrument) else copy(fontFamily = Instrument, fontWeight = weight)
    copy(
        displayLarge = displayLarge.on(), displayMedium = displayMedium.on(FontWeight.Bold), displaySmall = displaySmall.on(FontWeight.Bold),
        headlineLarge = headlineLarge.on(FontWeight.Bold), headlineMedium = headlineMedium.on(FontWeight.Bold),
        headlineSmall = headlineSmall.on(FontWeight.Bold),
        titleLarge = titleLarge.on(FontWeight.Bold), titleMedium = titleMedium.on(FontWeight.SemiBold), titleSmall = titleSmall.on(FontWeight.SemiBold),
        bodyLarge = bodyLarge.on(), bodyMedium = bodyMedium.on(), bodySmall = bodySmall.on(),
        labelLarge = labelLarge.on(FontWeight.SemiBold), labelMedium = labelMedium.on(FontWeight.SemiBold), labelSmall = labelSmall.on()
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MRemoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes
    ) {
        // text outside any Surface would otherwise be black, unreadable on the dark theme
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
    }
}
