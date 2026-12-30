package dev.kuro.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KuroOn = Color(0xFF7BD88F)
val KuroOff = Color(0xFFE5A15A)

private val colors = darkColorScheme(
    primary = Color(0xFFE8E8EC),
    onPrimary = Color(0xFF0E0E10),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFE8E8EC),
    surface = Color(0xFF18181C),
    onSurface = Color(0xFFE8E8EC),
    surfaceVariant = Color(0xFF222228),
    onSurfaceVariant = Color(0xFFA8A8B3),
)

/** Kuro is always dark. */
@Composable
fun KuroTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
