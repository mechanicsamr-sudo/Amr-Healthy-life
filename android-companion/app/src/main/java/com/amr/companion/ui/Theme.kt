package com.amr.companion.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.amr.companion.data.ThemeMode

private val Dark = darkColorScheme(
    primary = Color(0xFFC9A45C), onPrimary = Color(0xFF1B1407),
    secondary = Color(0xFF7FA7E0), onSecondary = Color(0xFF0B1422),
    background = Color(0xFF0B0F14), onBackground = Color(0xFFE8EAEE),
    surface = Color(0xFF121821), onSurface = Color(0xFFE8EAEE),
    surfaceVariant = Color(0xFF1A222D), onSurfaceVariant = Color(0xFFA3ADBB),
    surfaceContainer = Color(0xFF151C26), outline = Color(0xFF2C3644),
    error = Color(0xFFFF6B6E),
)
private val Light = lightColorScheme(
    primary = Color(0xFF8A6A2F), onPrimary = Color.White,
    secondary = Color(0xFF3B5F95), onSecondary = Color.White,
    background = Color(0xFFF6F4EF), onBackground = Color(0xFF1A1C20),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A1C20),
    surfaceVariant = Color(0xFFEDEAE3), onSurfaceVariant = Color(0xFF5B5F66),
    surfaceContainer = Color(0xFFF1EEE8), outline = Color(0xFFD5D0C6),
    error = Color(0xFFC62828),
)

@Composable
fun CompanionTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
