package de.maass.zeiterfassung.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.ui.absence.AbsenceScreen
import de.maass.zeiterfassung.ui.day.DayScreen
import de.maass.zeiterfassung.ui.overview.OverviewScreen
import de.maass.zeiterfassung.ui.settings.SettingsScreen
import de.maass.zeiterfassung.ui.today.TodayScreen
import java.time.LocalDate

private enum class TopLevel(val route: String, val label: String, @DrawableRes val icon: Int) {
    TODAY("today", "Heute", R.drawable.ic_stat_timer),
    OVERVIEW("overview", "Übersicht", R.drawable.ic_calendar),
    ABSENCE("absence", "Abwesenheit", R.drawable.ic_event_busy),
    SETTINGS("settings", "Einstellungen", R.drawable.ic_settings),
}

object Routes {
    const val DAY_ARG = "date"
    const val DAY = "day/{$DAY_ARG}"
    fun day(date: LocalDate) = "day/$date"
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = TopLevel.entries.any { it.route == currentRoute }
    val openDay: (LocalDate) -> Unit = { navController.navigate(Routes.day(it)) }

    Scaffold(
        // Insets are handled by the screens' own Scaffolds and the NavigationBar.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopLevel.entries.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(painterResource(item.icon), contentDescription = null) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Reserve the bottom bar's space; it already covers the system navigation bar.
        val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
        NavHost(
            navController = navController,
            startDestination = TopLevel.TODAY.route,
            modifier = Modifier
                .padding(bottom)
                .consumeWindowInsets(bottom),
        ) {
            composable(TopLevel.TODAY.route) { TodayScreen(onOpenDay = openDay) }
            composable(TopLevel.OVERVIEW.route) { OverviewScreen(onOpenDay = openDay) }
            composable(TopLevel.ABSENCE.route) { AbsenceScreen() }
            composable(TopLevel.SETTINGS.route) { SettingsScreen() }
            composable(
                Routes.DAY,
                arguments = listOf(navArgument(Routes.DAY_ARG) { type = NavType.StringType }),
            ) {
                DayScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
