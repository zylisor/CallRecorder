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

/** The neutral parts of the dark look; only the accent colours change with the chosen palette. */
private fun darkScheme(a: Accent) = darkColorScheme(
    primary = a.darkPrimary,
    onPrimary = a.darkOnPrimary,
    primaryContainer = a.darkPrimaryContainer,
    onPrimaryContainer = a.darkOnPrimaryContainer,
    secondary = a.darkPrimary,
    tertiary = Color(0xFF81C784),
    background = Color(0xFF120F12),
    onBackground = Color(0xFFF1E6EA),
    surface = Color(0xFF1E181B),
    onSurface = Color(0xFFF1E6EA),
    surfaceVariant = Color(0xFF2B2126),
    onSurfaceVariant = Color(0xFFD2BEC6),
    error = Color(0xFFFF8A80),
    outline = Color(0xFF5E4C55)
)

private fun lightScheme(a: Accent) = lightColorScheme(
    primary = a.lightPrimary,
    onPrimary = a.lightOnPrimary,
    primaryContainer = a.lightPrimaryContainer,
    onPrimaryContainer = a.lightOnPrimaryContainer,
    secondary = a.lightPrimary,
    tertiary = Color(0xFF2E7D32),
    background = Color(0xFFFBF7F9),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF6E6EC),
    onSurfaceVariant = Color(0xFF524349),
    error = Color(0xFFB3261E),
    outline = Color(0xFFE0C8D1)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val mode = AppState.themeMode
    val accent = Accents.current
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
    MaterialTheme(colorScheme = if (dark) darkScheme(accent) else lightScheme(accent), content = content)
}
