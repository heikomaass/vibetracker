package de.maass.zeiterfassung.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6FB2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD2E4FF),
    onPrimaryContainer = Color(0xFF001C38),
    secondary = Color(0xFF535F70),
    background = Color(0xFFFBFEFF),
    surface = Color(0xFFFBFEFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA1C9FF),
    onPrimary = Color(0xFF00315C),
    primaryContainer = Color(0xFF004882),
    onPrimaryContainer = Color(0xFFD2E4FF),
    secondary = Color(0xFFBBC7DB),
    background = Color(0xFF111418),
    surface = Color(0xFF111418),
)

/** Colors for positive/negative balances, tuned separately for light and dark. */
@Immutable
data class BalanceColors(val positive: Color, val negative: Color)

private val LightBalanceColors = BalanceColors(positive = Color(0xFF1B6E2E), negative = Color(0xFFB3261E))
private val DarkBalanceColors = BalanceColors(positive = Color(0xFF8CD99A), negative = Color(0xFFF2B8B5))

val LocalBalanceColors = staticCompositionLocalOf { LightBalanceColors }

@Composable
fun ZeiterfassungTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(
        LocalBalanceColors provides if (darkTheme) DarkBalanceColors else LightBalanceColors,
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
