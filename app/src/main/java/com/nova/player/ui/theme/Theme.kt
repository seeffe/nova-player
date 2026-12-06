package com.nova.player.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.nova.player.data.Prefs

object ThemeState {
    var mode by mutableIntStateOf(0)
    var dynamic by mutableStateOf(false)

    fun load() {
        mode = Prefs.theme
        dynamic = Prefs.dynamicColor
    }
}

// Palette shared with «Тарелка»: dark green-black surfaces, lime accent.
val Accent = Color(0xFF9BD56D)
val AccentInk = Color(0xFF0F1A08)
val AccentSoft = Color(0xFF1F3318)
val Muted = Color(0xFF8D9A8A)
val Warn = Color(0xFFE3B45C)
val Bad = Color(0xFFF07A6A)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = AccentInk,
    primaryContainer = AccentSoft,
    onPrimaryContainer = Color(0xFFCFEFB4),
    secondary = Color(0xFF7FCFB4),
    onSecondary = Color(0xFF06231A),
    secondaryContainer = Color(0xFF1A2C16),
    onSecondaryContainer = Color(0xFFCFEFB4),
    tertiary = Warn,
    onTertiary = Color(0xFF2A1C00),
    error = Bad,
    onError = Color(0xFF2C1714),
    errorContainer = Color(0xFF2C1714),
    onErrorContainer = Color(0xFFFFD9D3),
    background = Color(0xFF101410),
    onBackground = Color(0xFFE4EBE0),
    surface = Color(0xFF101410),
    onSurface = Color(0xFFE4EBE0),
    surfaceVariant = Color(0xFF1E261E),
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Color(0xFF0B0E0B),
    surfaceContainerLow = Color(0xFF141914),
    surfaceContainer = Color(0xFF171D17),
    surfaceContainerHigh = Color(0xFF1E261E),
    surfaceContainerHighest = Color(0xFF253025),
    surfaceTint = Accent,
    outline = Color(0xFF3B4A3B),
    outlineVariant = Color(0xFF2A352A),
    inverseSurface = Color(0xFFE4EBE0),
    inverseOnSurface = Color(0xFF171D17),
    inversePrimary = Color(0xFF3F6B22),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3F6B22),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFEFB4),
    onPrimaryContainer = Color(0xFF0F1A08),
    secondary = Color(0xFF2F6B57),
    secondaryContainer = Color(0xFFD6EEDF),
    onSecondaryContainer = Color(0xFF06231A),
    background = Color(0xFFF6F8F2),
    surface = Color(0xFFF6F8F2),
    surfaceVariant = Color(0xFFE2E9DC),
    onSurfaceVariant = Color(0xFF44513F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4EB),
    surfaceContainer = Color(0xFFEAF0E5),
    surfaceContainerHigh = Color(0xFFE4EBDF),
    surfaceContainerHighest = Color(0xFFDEE5D9),
)

@Composable
fun isAppDark(): Boolean = when (ThemeState.mode) {
    1 -> true
    2 -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun NovaTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val dark = forceDark || isAppDark()
    val ctx = LocalContext.current
    val scheme = when {
        forceDark -> DarkColors
        ThemeState.dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
