package com.amr.companion.ui

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AppSettings

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("dashboard", R.string.nav_dashboard, Icons.Outlined.Home),
    Tab("chat", R.string.nav_chat, AppIcons.Chat),
    Tab("memory", R.string.nav_memory, AppIcons.Memory),
    Tab("tasks", R.string.nav_tasks, Icons.Outlined.CheckCircle),
    Tab("more", R.string.nav_more, Icons.Outlined.Menu),
)
/** Routes reached from "More" keep the More tab highlighted. */
private val moreRoutes = setOf("more", "timeline", "conversations", "projects", "briefing", "reports", "insights", "integrations", "settings")

@Composable
fun CompanionRoot(vm: MainViewModel, settings: AppSettings) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route?.substringBefore('?')
    val toReview by vm.suggestedCount.collectAsState()
    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true; restoreState = true
    }
    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun openChat(conversationId: Long?) {
        if (conversationId == null) vm.chat.newConversation() else vm.chat.select(conversationId)
        go("chat")
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route || (t.route == "more" && current in moreRoutes),
                        onClick = { go(t.route) },
                        icon = {
                            if (t.route == "memory" && toReview > 0) BadgedBox(badge = { Badge { Text("$toReview") } }) { Icon(t.icon, null) }
                            else Icon(t.icon, null)
                        },
                        label = { Text(stringResource(t.label), maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "dashboard", modifier = Modifier.padding(pad)) {
            composable("dashboard") { DashboardScreen(vm, settings, go = ::go, openChat = ::openChat) }
            composable("chat") { ChatScreen(vm, openSettings = { open("settings") }, openMemory = { go("memory") }) }
            composable("memory?project={project}", arguments = listOf(navArgument("project") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                MemoryScreen(vm, projectFilter = e.arguments?.getString("project"), openConversation = { openChat(it) })
            }
            composable("tasks") { TasksScreen(vm, openConversation = { openChat(it) }) }
            composable("more") { MoreScreen(open = ::open) }
            composable("conversations") { ConversationsScreen(vm, openChat = ::openChat) }
            composable("projects") { ProjectsScreen(vm, openProject = { name -> open("memory?project=" + Uri.encode(name)) }) }
            composable("integrations") { IntegrationsScreen() }
            composable("timeline") { PhaseScreen(R.string.more_timeline, R.string.phase_body_timeline, 4, Icons.Outlined.DateRange) }
            composable("briefing") { PhaseScreen(R.string.more_briefing, R.string.phase_body_briefing, 6, Icons.Outlined.Notifications) }
            composable("reports") { PhaseScreen(R.string.more_reports, R.string.phase_body_reports, 6, Icons.AutoMirrored.Outlined.List) }
            composable("insights") { PhaseScreen(R.string.more_insights, R.string.phase_body_insights, 10, Icons.Outlined.Star) }
            composable("settings") { SettingsScreen(vm, settings) }
        }
    }
}
