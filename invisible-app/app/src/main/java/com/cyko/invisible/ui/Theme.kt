package com.cyko.invisible.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF0B1220),
    primaryContainer = Color(0xFF1E2A3D),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFB8C4D6),
    background = Color(0xFF101318),
    onBackground = Color(0xFFE3E6EC),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFE3E6EC),
    surfaceVariant = Color(0xFF1B2028),
    onSurfaceVariant = Color(0xFFAAB2BF),
    surfaceContainer = Color(0xFF171B22),
    surfaceContainerHigh = Color(0xFF1D222A),
    outline = Color(0xFF3A414D),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF4A1F1C),
    onErrorContainer = Color(0xFFFFDAD6),
    tertiary = Color(0xFFF2C46D),
)

/** Theme plus a root Surface, so text outside cards gets the light content colour. */
@Composable
fun InvisibleTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
}
