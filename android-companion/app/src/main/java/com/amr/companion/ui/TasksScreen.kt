package com.amr.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.MemorySource
import com.amr.companion.data.TaskEntity
import com.amr.companion.data.TaskOwner
import com.amr.companion.data.TaskStatus
import java.time.LocalDate

private enum class TaskFilter { ACTIVE, WAITING, DONE }

/** Phase 5: tasks and commitments with status, owner, due date and source. */
@Composable
fun TasksScreen(vm: MainViewModel, openChat: (Long) -> Unit, openTimeline: () -> Unit) {
    val all by vm.tasks.collectAsState()
    val convs by vm.conversations.collectAsState()
    val chatIds = remember(convs) { convs.map { it.id }.toSet() }
    var filter by rememberSaveable { mutableStateOf(TaskFilter.ACTIVE) }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var deleting by remember { mutableStateOf<TaskEntity?>(null) }
    val today = LocalDate.now().toString()

    val suggestions = all.filter { it.suggestedStatus != null }
    val shown = when (filter) {
        TaskFilter.ACTIVE -> all.filter { it.status == TaskStatus.OPEN }
        TaskFilter.WAITING -> all.filter { it.status == TaskStatus.WAITING }
        TaskFilter.DONE -> all.filter { !it.active }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(filter == TaskFilter.ACTIVE, { filter = TaskFilter.ACTIVE }, { Text(stringResource(R.string.t_open_n, all.count { it.status == TaskStatus.OPEN })) })
                    FilterChip(filter == TaskFilter.WAITING, { filter = TaskFilter.WAITING }, { Text(stringResource(R.string.t_waiting_n, all.count { it.status == TaskStatus.WAITING })) })
                    FilterChip(filter == TaskFilter.DONE, { filter = TaskFilter.DONE }, { Text(stringResource(R.string.t_done)) })
                }
            }
            if (suggestions.isNotEmpty()) {
                item { Text(stringResource(R.string.t_suggestions), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary) }
                items(suggestions, key = { "s" + it.id }) { t -> SuggestionCard(vm, t) }
            }
            if (shown.isEmpty()) item { EmptyState(stringResource(if (all.isEmpty()) R.string.t_empty else R.string.t_none_here)) }
            if (filter == TaskFilter.DONE) {
                items(shown, key = { it.id }) { t -> TaskCard(vm, t, today, chatIds, openChat, openTimeline, { editing = t }, { deleting = t }) }
            } else {
                val overdue = shown.filter { (it.dueDate ?: "9") < today }
                val dueToday = shown.filter { it.dueDate == today }
                val later = shown.filter { it.dueDate.let { d -> d != null && d > today } }
                val undated = shown.filter { it.dueDate == null }
                listOf(R.string.tasks_overdue to overdue, R.string.t_today to dueToday, R.string.tasks_upcoming to later, R.string.tasks_undated to undated).forEach { (title, list) ->
                    if (list.isNotEmpty()) {
                        item(key = "h$title") {
                            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                color = if (title == R.string.tasks_overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                        }
                        items(list, key = { it.id }) { t -> TaskCard(vm, t, today, chatIds, openChat, openTimeline, { editing = t }, { deleting = t }) }
                    }
                }
            }
            item { Note(stringResource(R.string.t_note)) }
        }
        FloatingActionButton(onClick = {
            val now = System.currentTimeMillis()
            editing = TaskEntity(title = "", owner = TaskOwner.ME, createdAt = now, updatedAt = now)
        }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Outlined.Add, stringResource(R.string.t_add)) }
    }

    editing?.let { t -> TaskEditor(t, onDismiss = { editing = null }, onSave = { vm.saveTask(it); editing = null }) }
    deleting?.let { t ->
        AlertDialog(onDismissRequest = { deleting = null }, text = { Text(stringResource(R.string.t_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.deleteTask(t.id); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
fun statusLabel(s: String) = stringResource(when (s) {
    TaskStatus.WAITING -> R.string.t_st_waiting
    TaskStatus.DONE -> R.string.t_st_done
    TaskStatus.CANCELLED -> R.string.t_st_cancelled
    else -> R.string.t_st_open
})

@Composable
private fun SuggestionCard(vm: MainViewModel, t: TaskEntity) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.tertiary.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.t_suggest_change, statusLabel(t.status), statusLabel(t.suggestedStatus!!)), style = MaterialTheme.typography.labelMedium, color = cs.tertiary)
            Text(stringResource(if (t.suggestedSourceType == MemorySource.AUDIO) R.string.t_src_audio_short else R.string.t_src_chat_short),
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            if (t.suggestedEvidence.isNotBlank()) Text("“${t.suggestedEvidence}”", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = cs.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = { vm.acceptTaskSuggestion(t) }) { Text(stringResource(R.string.mem_confirm)) }
                TextButton(onClick = { vm.dismissTaskSuggestion(t) }) { Text(stringResource(R.string.t_dismiss)) }
            }
        }
    }
}

@Composable
private fun TaskCard(
    vm: MainViewModel, t: TaskEntity, today: String, chatIds: Set<Long>,
    openChat: (Long) -> Unit, openTimeline: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(statusLabel(t.status), style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                t.dueDate?.let { Text(stringResource(R.string.mem_due, formatIsoDate(it)), style = MaterialTheme.typography.labelMedium,
                    color = if (t.active && it < today) cs.error else cs.onSurfaceVariant) }
                t.owner?.let { Text(if (it == TaskOwner.ME) stringResource(R.string.t_owner_me) else stringResource(R.string.t_owner, it),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) }
            }
            Text(t.title, style = MaterialTheme.typography.bodyLarge)
            val meta = buildList {
                if (t.people.isNotBlank()) add(stringResource(R.string.mem_people, t.people))
                t.project?.let { add(stringResource(R.string.mem_project, it)) }
            }
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (t.notes.isNotBlank()) Text(t.notes, style = MaterialTheme.typography.bodySmall)
            val canOpen = when (t.sourceType) {
                MemorySource.CHAT -> t.sourceRefId != null && t.sourceRefId in chatIds
                MemorySource.AUDIO -> true
                else -> false
            }
            Text(stringResource(when (t.sourceType) {
                MemorySource.CHAT -> if (canOpen) R.string.t_src_chat else R.string.t_src_chat_deleted
                MemorySource.AUDIO -> R.string.t_src_audio
                else -> R.string.t_src_manual
            }), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            if (canOpen) TextButton(onClick = { if (t.sourceType == MemorySource.AUDIO) openTimeline() else t.sourceRefId?.let(openChat) }) {
                Text(stringResource(R.string.t_open_source))
            }
            if (t.sourceExcerpt.isNotBlank()) Text("“${t.sourceExcerpt}”", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = cs.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (t.active) {
                    Button(onClick = { vm.setTaskStatus(t, TaskStatus.DONE) }) { Text(stringResource(R.string.t_mark_done)) }
                    if (t.status == TaskStatus.OPEN) OutlinedButton(onClick = { vm.setTaskStatus(t, TaskStatus.WAITING) }) { Text(stringResource(R.string.t_mark_waiting)) }
                    else OutlinedButton(onClick = { vm.setTaskStatus(t, TaskStatus.OPEN) }) { Text(stringResource(R.string.t_mark_open)) }
                } else {
                    OutlinedButton(onClick = { vm.setTaskStatus(t, TaskStatus.OPEN) }) { Text(stringResource(R.string.t_reopen)) }
                }
                TextButton(onClick = onEdit) { Text(stringResource(R.string.mem_edit)) }
                if (t.active) TextButton(onClick = { vm.setTaskStatus(t, TaskStatus.CANCELLED) }) { Text(stringResource(R.string.t_cancel_task)) }
                TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = cs.error) }
            }
        }
    }
}

@Composable
private fun TaskEditor(initial: TaskEntity, onDismiss: () -> Unit, onSave: (TaskEntity) -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var mine by remember { mutableStateOf(initial.owner == TaskOwner.ME) }
    var owner by remember { mutableStateOf(initial.owner?.takeIf { it != TaskOwner.ME }.orEmpty()) }
    var people by remember { mutableStateOf(initial.people) }
    var project by remember { mutableStateOf(initial.project.orEmpty()) }
    var due by remember { mutableStateOf(initial.dueDate.orEmpty()) }
    var notes by remember { mutableStateOf(initial.notes) }
    val dueValid = due.isBlank() || runCatching { LocalDate.parse(due.trim()) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.t_add else R.string.mem_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.t_f_title)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(mine, { mine = true }, { Text(stringResource(R.string.t_owner_me)) })
                    FilterChip(!mine, { mine = false }, { Text(stringResource(R.string.t_f_someone)) })
                }
                if (!mine) OutlinedTextField(owner, { owner = it }, label = { Text(stringResource(R.string.t_f_owner)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(people, { people = it }, label = { Text(stringResource(R.string.mem_f_people)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(project, { project = it }, label = { Text(stringResource(R.string.mem_f_project)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(due, { due = it }, label = { Text(stringResource(R.string.mem_f_due)) }, singleLine = true, isError = !dueValid,
                    placeholder = { Text("2026-12-31") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.t_f_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && dueValid && (mine || owner.isNotBlank()), onClick = {
                onSave(initial.copy(
                    title = title.trim(), owner = if (mine) TaskOwner.ME else owner.trim(),
                    people = people.split(';', '،', ',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("; "),
                    project = project.trim().ifEmpty { null }, dueDate = due.trim().ifEmpty { null }, notes = notes.trim(),
                ))
            }) { Text(stringResource(R.string.mem_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
