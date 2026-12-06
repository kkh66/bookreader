package com.bookreader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.bookreader.app.data.ThemeMode

/** Whether this appearance setting is dark right now (System follows the device) */
@Composable
fun ThemeMode.isDark(): Boolean = isDark(isSystemInDarkTheme())

/** Same as [isDark] outside Compose, given whether the device is in night mode */
fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/**
 * Paper & Ink editorial palette: warm paper background, soft warm-gray cards, charcoal ink text,
 * and a restrained terracotta bookmark accent for progress, active tabs, and bookmarks
 * surfaceVariant = card background, onSurfaceVariant = secondary text, outlineVariant = dividers
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFFB84A39),
    onPrimary = Color.White,
    background = Color(0xFFFAF9F6),
    onBackground = Color(0xFF1C1B19),
    surface = Color(0xFFFAF9F6),
    onSurface = Color(0xFF1C1B19),
    surfaceVariant = Color(0xFFF1EFEA),
    onSurfaceVariant = Color(0xFF7B776F),
    surfaceContainer = Color(0xFFFAF9F6),
    outlineVariant = Color(0xFFE5E2DA),
    inverseSurface = Color(0xFF1C1B19),
    inverseOnSurface = Color(0xFFFAF9F6),
    secondaryContainer = Color(0xFFE8E4DC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD66A58),
    onPrimary = Color(0xFF1A1110),
    background = Color(0xFF111112),
    onBackground = Color(0xFFEEEDE9),
    surface = Color(0xFF111112),
    onSurface = Color(0xFFEEEDE9),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF94938F),
    surfaceContainer = Color(0xFF111112),
    outlineVariant = Color(0xFF2C2C2E),
    inverseSurface = Color(0xFFEEEDE9),
    inverseOnSurface = Color(0xFF141414),
    secondaryContainer = Color(0xFF28282B),
)

@Composable
fun BookReaderTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
