package com.kharcha.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// Calm indigo base. Green only for money coming in; amber for things that need a look.
private val Light = lightColorScheme(
    primary = Color(0xFF3A4C8C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF),
    onPrimaryContainer = Color(0xFF0F1B4A),
    secondary = Color(0xFF555D73),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFE2F2),
    onSecondaryContainer = Color(0xFF1B2133),
    tertiary = Color(0xFF8A5A00),
    tertiaryContainer = Color(0xFFFFE6BF),
    onTertiaryContainer = Color(0xFF2C1A00),
    background = Color(0xFFF8F8FC),
    onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFF8F8FC),
    onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF4A4D5B),
    surfaceContainerLow = Color(0xFFF1F2F8),
    surfaceContainer = Color(0xFFEEEFF6),
    surfaceContainerHigh = Color(0xFFE6E8F1),
    surfaceContainerHighest = Color(0xFFDFE1EB),
    outline = Color(0xFF7A7D8C),
    outlineVariant = Color(0xFFC6C8D4),
    error = Color(0xFFB3412E),
    errorContainer = Color(0xFFFBE7DF),
    onErrorContainer = Color(0xFF5C1A0E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB6C4FF),
    onPrimary = Color(0xFF14255C),
    primaryContainer = Color(0xFF2C3C74),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFFC0C5DA),
    secondaryContainer = Color(0xFF3D4457),
    onSecondaryContainer = Color(0xFFDFE2F2),
    tertiary = Color(0xFFF7BD5C),
    tertiaryContainer = Color(0xFF4A3300),
    onTertiaryContainer = Color(0xFFFFE6BF),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE3E3EA),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE3E3EA),
    surfaceVariant = Color(0xFF44464F),
    onSurfaceVariant = Color(0xFFC5C6D3),
    surfaceContainerLow = Color(0xFF1A1C22),
    surfaceContainer = Color(0xFF1D1F26),
    surfaceContainerHigh = Color(0xFF272930),
    surfaceContainerHighest = Color(0xFF32343B),
    outline = Color(0xFF8F909D),
    outlineVariant = Color(0xFF44464F),
    error = Color(0xFFF2A28F),
    errorContainer = Color(0xFF5A2A20),
    onErrorContainer = Color(0xFFFBE7DF),
)

object MoneyColors {
    val inLight = Color(0xFF237A55)
    val inDark = Color(0xFF7FD4A8)
    val others = Color(0xFFD08A1E)
}

enum class ThemeMode(val label: String) { SYSTEM("Match phone"), LIGHT("Light"), DARK("Dark") }

object ThemeSettings {
    private const val PREFS = "settings"
    private const val KEY = "theme_mode"
    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set

    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        mode = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
    }

    fun set(context: Context, value: ThemeMode) {
        mode = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
    }
}

@Composable
fun isDark(): Boolean = when (ThemeSettings.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun moneyInColor(): Color = if (isDark()) MoneyColors.inDark else MoneyColors.inLight

@Composable
fun KharchaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark()) Dark else Light, content = content)
}
