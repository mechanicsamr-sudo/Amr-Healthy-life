package com.amr.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.ConversationEntity
import java.time.LocalDate

/** Commitments, tasks and deadlines from confirmed memory. Full task tracking comes later. */
@Composable
fun TasksScreen(vm: MainViewModel, openConversation: (Long) -> Unit) {
    val items by vm.actionable.collectAsState()
    val convs by vm.conversations.collectAsState()
    val convById = remember(convs) { convs.associateBy { it.id } }
    val today = LocalDate.now().toString()
    var deleting by remember { mutableStateOf<Long?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item { Note(stringResource(R.string.tasks_note)) }
        if (items.isEmpty()) item { EmptyState(stringResource(R.string.tasks_empty)) }
        val overdue = items.filter { it.dueDate != null && it.dueDate!! < today }
        val upcoming = items.filter { it.dueDate != null && it.dueDate!! >= today }
        val undated = items.filter { it.dueDate == null }
        listOf(R.string.tasks_overdue to overdue, R.string.tasks_upcoming to upcoming, R.string.tasks_undated to undated).forEach { (title, list) ->
            if (list.isNotEmpty()) {
                item {
                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        color = if (title == R.string.tasks_overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                items(list, key = { it.id }) { m ->
                    MemoryCard(m, m.sourceConversationId?.let { convById[it] }, onConfirm = { vm.confirmMemory(m) }, onEdit = null,
                        onDelete = { deleting = m.id },
                        onSource = { m.sourceConversationId?.takeIf { convById.containsKey(it) }?.let(openConversation) })
                }
            }
        }
    }
    deleting?.let { id ->
        AlertDialog(onDismissRequest = { deleting = null }, text = { Text(stringResource(R.string.mem_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.deleteMemory(id); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
fun ProjectsScreen(vm: MainViewModel, openProject: (String) -> Unit) {
    val projects by vm.projects.collectAsState()
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item { Note(stringResource(R.string.projects_note)) }
        if (projects.isEmpty()) item { EmptyState(stringResource(R.string.projects_empty)) }
        items(projects, key = { it.name }) { p ->
            RowCard(p.name, pluralStringResource(R.plurals.projects_count, p.count, p.count) + " · " + formatDate(p.lastUpdated), Icons.Outlined.Build) { openProject(p.name) }
        }
    }
}

@Composable
fun ConversationsScreen(vm: MainViewModel, openChat: (Long?) -> Unit) {
    val convs by vm.conversations.collectAsState()
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item { TextButton(onClick = { openChat(null) }) { Text(stringResource(R.string.new_chat)) } }
        if (convs.isEmpty()) item { EmptyState(stringResource(R.string.d_recent_none)) }
        items(convs, key = { it.id }) { c ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clickable { openChat(c.id) }) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(formatDate(c.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deleting = c }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                }
            }
        }
    }
    deleting?.let { c ->
        AlertDialog(onDismissRequest = { deleting = null }, text = { Text(stringResource(R.string.conv_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.deleteConversation(c.id); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

private data class MoreItem(val route: String, val title: Int, val status: Int, val icon: ImageVector)

@Composable
fun MoreScreen(open: (String) -> Unit) {
    val rows = listOf(
        MoreItem("timeline", R.string.more_timeline, R.string.status_phase4, Icons.Outlined.DateRange),
        MoreItem("conversations", R.string.more_conversations, R.string.status_available, AppIcons.Chat),
        MoreItem("projects", R.string.more_projects, R.string.status_available_memory, Icons.Outlined.Build),
        MoreItem("briefing", R.string.more_briefing, R.string.status_phase6, Icons.Outlined.Notifications),
        MoreItem("reports", R.string.more_reports, R.string.status_phase6, Icons.AutoMirrored.Outlined.List),
        MoreItem("insights", R.string.more_insights, R.string.status_phase10, Icons.Outlined.Star),
        MoreItem("integrations", R.string.more_integrations, R.string.status_see_details, Icons.Outlined.Share),
        MoreItem("settings", R.string.nav_settings, R.string.status_none, Icons.Outlined.Settings),
    )
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.route }) { r -> RowCard(stringResource(r.title), if (r.status == R.string.status_none) null else stringResource(r.status), r.icon) { open(r.route) } }
    }
}

private data class Source(val title: Int, val status: Int, val detail: Int, val icon: ImageVector)

/** Every information source, with its real status and coverage. */
@Composable
fun IntegrationsScreen() {
    val sources = listOf(
        Source(R.string.int_chat, R.string.status_available, R.string.int_chat_d, AppIcons.Chat),
        Source(R.string.int_listening, R.string.status_phase4, R.string.int_listening_d, AppIcons.Mic),
        Source(R.string.int_calls, R.string.status_phase9, R.string.int_calls_d, Icons.Outlined.Call),
        Source(R.string.int_whatsapp, R.string.status_phase8, R.string.int_whatsapp_d, AppIcons.Chat),
        Source(R.string.int_email, R.string.status_phase8, R.string.int_email_d, Icons.Outlined.Email),
        Source(R.string.int_calendar, R.string.status_phase8, R.string.int_calendar_d, Icons.Outlined.DateRange),
        Source(R.string.int_docs, R.string.status_phase8, R.string.int_docs_d, Icons.Outlined.Share),
        Source(R.string.int_lifeos, R.string.status_phase5, R.string.int_lifeos_d, Icons.AutoMirrored.Outlined.List),
    )
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item { Note(stringResource(R.string.int_note)) }
        items(sources, key = { it.title }) { s ->
            InfoCard(stringResource(s.title), s.icon) {
                Text(stringResource(s.status), style = MaterialTheme.typography.labelMedium,
                    color = if (s.status == R.string.status_available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                Text(stringResource(s.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RowCard(title: String, subtitle: String?, icon: ImageVector, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.background)
}
