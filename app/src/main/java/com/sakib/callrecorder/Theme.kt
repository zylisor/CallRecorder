package com.sakib.callrecorder

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

object Palette {
    val HeaderStart = Color(0xFFC2185B)
    val HeaderEnd = Color(0xFF6D0F2F)
}

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFF06292),
    onPrimary = Color(0xFF3B0A1D),
    primaryContainer = Color(0xFF5A1F36),
    onPrimaryContainer = Color(0xFFFFD9E4),
    secondary = Color(0xFFF48FB1),
    tertiary = Color(0xFF81C784),
    background = Color(0xFF0F0D0E),
    onBackground = Color(0xFFEDE0E4),
    surface = Color(0xFF211A1D),
    onSurface = Color(0xFFEDE0E4),
    surfaceVariant = Color(0xFF2E2328),
    onSurfaceVariant = Color(0xFFC9B6BD),
    error = Color(0xFFFF8A80),
    outline = Color(0xFF6E5A62)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFC2185B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E4),
    onPrimaryContainer = Color(0xFF3B0A1D),
    secondary = Color(0xFF8E24AA),
    tertiary = Color(0xFF2E7D32),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFDF1F5),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF3DDE4),
    onSurfaceVariant = Color(0xFF52434A),
    error = Color(0xFFB3261E),
    outline = Color(0xFF85737A)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val mode = AppState.themeMode
    val dark = when (mode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}
