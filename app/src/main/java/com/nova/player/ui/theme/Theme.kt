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

val Accent = Color(0xFFFF6B3D)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5C2414),
    onPrimaryContainer = Color(0xFFFFDBCF),
    secondary = Color(0xFFFFB59D),
    onSecondary = Color(0xFF3B0D00),
    secondaryContainer = Color(0xFF3A2A25),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFFFC66B),
    background = Color(0xFF0F1014),
    onBackground = Color(0xFFE6E1E5),
    surface = Color(0xFF0F1014),
    onSurface = Color(0xFFE6E1E5),
    surfaceVariant = Color(0xFF26282F),
    onSurfaceVariant = Color(0xFFC3C6CF),
    surfaceContainerLowest = Color(0xFF0A0B0E),
    surfaceContainerLow = Color(0xFF15161B),
    surfaceContainer = Color(0xFF191A20),
    surfaceContainerHigh = Color(0xFF202128),
    surfaceContainerHighest = Color(0xFF2A2C33),
    outline = Color(0xFF5B5E66),
    outlineVariant = Color(0xFF34363D),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFE2522A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCF),
    onPrimaryContainer = Color(0xFF3B0D00),
    secondary = Color(0xFF77574C),
    secondaryContainer = Color(0xFFFFDBCF),
    onSecondaryContainer = Color(0xFF2C160E),
    background = Color(0xFFFBF8F6),
    surface = Color(0xFFFBF8F6),
    surfaceVariant = Color(0xFFF1E5E0),
    onSurfaceVariant = Color(0xFF53433E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F1EE),
    surfaceContainer = Color(0xFFF2ECE9),
    surfaceContainerHigh = Color(0xFFECE6E3),
    surfaceContainerHighest = Color(0xFFE6E0DD),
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
