package com.amr.companion.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AppSettings

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", R.string.nav_home, Icons.Outlined.Face),
    Tab("chat", R.string.nav_chat, AppIcons.Chat),
    Tab("day", R.string.nav_day, Icons.Outlined.DateRange),
    Tab("memory", R.string.nav_memory, AppIcons.Memory),
    Tab("settings", R.string.nav_settings, Icons.Outlined.Settings),
)

@Composable
fun CompanionRoot(vm: MainViewModel, settings: AppSettings) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true; restoreState = true
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route || (t.route == "home" && current == "insights"),
                        onClick = { go(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label), maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(vm, settings, openChat = { go("chat") }, openTab = ::go) }
            composable("chat") { ChatScreen(vm, settings, openSettings = { go("settings") }) }
            composable("day") { PhaseScreen(R.string.phase_title_day, R.string.phase_body_day, 4, Icons.Outlined.DateRange) }
            composable("memory") { PhaseScreen(R.string.phase_title_memory, R.string.phase_body_memory, 3, AppIcons.Memory) }
            composable("insights") { PhaseScreen(R.string.phase_title_insights, R.string.phase_body_insights, 7, Icons.Outlined.Star) }
            composable("settings") { SettingsScreen(vm, settings) }
        }
    }
}
