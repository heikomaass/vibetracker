package de.maass.zeiterfassung

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import de.maass.zeiterfassung.data.ThemeSettings
import de.maass.zeiterfassung.data.UiPreferences
import de.maass.zeiterfassung.notebook.NotebookTracker
import de.maass.zeiterfassung.ui.navigation.AppNavigation
import de.maass.zeiterfassung.ui.theme.ThemeMode
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var uiPreferences: UiPreferences
    @Inject lateinit var notebookTracker: NotebookTracker

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val theme by uiPreferences.theme.collectAsStateWithLifecycle(ThemeSettings())
            val darkTheme = when (theme.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Keep status/navigation bar icons readable when the app theme differs from the system.
            DisposableEffect(darkTheme) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            ZeiterfassungTheme(themeMode = theme.mode, dynamicColor = theme.dynamicColor) {
                AppNavigation()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Show the notebook's latest state right away instead of waiting for the 15-minute sync.
        lifecycleScope.launch { notebookTracker.sync() }
    }
}
