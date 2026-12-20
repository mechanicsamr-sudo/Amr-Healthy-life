package com.amr.companion.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.ConversationEntity
import com.amr.companion.data.MemoryBasis
import com.amr.companion.data.MemoryCategory
import com.amr.companion.data.MemoryEntity
import com.amr.companion.data.MemorySource
import com.amr.companion.data.MemoryStatus
import java.time.LocalDate

private enum class StatusFilter { ALL, REVIEW, CONFIRMED }

@Composable
fun MemoryScreen(vm: MainViewModel, projectFilter: String?, openConversation: (Long) -> Unit, openTimeline: () -> Unit) {
    val items by vm.memories.collectAsState()
    val query by vm.memorySearch.collectAsState()
    val toReview by vm.suggestedCount.collectAsState()
    val convs by vm.conversations.collectAsState()
    val convById = remember(convs) { convs.associateBy { it.id } }
    var status by rememberSaveable { mutableStateOf(if (toReview > 0) StatusFilter.REVIEW else StatusFilter.ALL) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var project by rememberSaveable(projectFilter) { mutableStateOf(projectFilter) }
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var deleting by remember { mutableStateOf<MemoryEntity?>(null) }

    val shown = items.filter { m ->
        (status == StatusFilter.ALL || (status == StatusFilter.REVIEW) == (m.status == MemoryStatus.SUGGESTED)) &&
            (category == null || m.category == category) && (project == null || m.project == project)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(query, { vm.memorySearch.value = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.mem_search)) }, singleLine = true, shape = RoundedCornerShape(24.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { vm.memorySearch.value = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.cancel)) } })
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(status == StatusFilter.ALL, { status = StatusFilter.ALL }, { Text(stringResource(R.string.mem_all)) })
                FilterChip(status == StatusFilter.REVIEW, { status = StatusFilter.REVIEW }, { Text(stringResource(R.string.mem_to_review, toReview)) })
                FilterChip(status == StatusFilter.CONFIRMED, { status = StatusFilter.CONFIRMED }, { Text(stringResource(R.string.mem_confirmed)) })
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(category == null, { category = null }, { Text(stringResource(R.string.mem_any_type)) }) }
                items(MemoryCategory.ALL) { c -> FilterChip(category == c, { category = if (category == c) null else c }, { Text(categoryLabel(c)) }) }
            }
            project?.let { p ->
                InputChip(selected = true, onClick = { project = null }, label = { Text(stringResource(R.string.mem_project_filter, p)) },
                    trailingIcon = { Icon(Icons.Outlined.Close, null) }, modifier = Modifier.padding(horizontal = 12.dp))
            }
            if (status == StatusFilter.REVIEW && toReview > 1) {
                TextButton(onClick = vm::confirmAllSuggested, modifier = Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.mem_confirm_all)) }
            }
            if (shown.isEmpty()) {
                EmptyState(stringResource(if (items.isEmpty() && query.isBlank()) R.string.mem_empty else R.string.mem_no_results))
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.id }) { m ->
                        MemoryCard(m, m.sourceConversationId?.takeIf { m.sourceType == MemorySource.CHAT }?.let { convById[it] },
                            onConfirm = { vm.confirmMemory(m) }, onEdit = { editing = m },
                            onDelete = { if (m.status == MemoryStatus.SUGGESTED) vm.deleteMemory(m.id) else deleting = m },
                            onSource = { if (m.sourceType == MemorySource.AUDIO) openTimeline() else m.sourceConversationId?.takeIf { convById.containsKey(it) }?.let(openConversation) })
                    }
                }
            }
        }
        FloatingActionButton(onClick = {
            val now = System.currentTimeMillis()
            editing = MemoryEntity(category = MemoryCategory.NOTE, content = "", basis = MemoryBasis.STATED, status = MemoryStatus.CONFIRMED,
                sourceType = MemorySource.MANUAL, project = project, occurredAt = now, createdAt = now, updatedAt = now)
        }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Outlined.Add, stringResource(R.string.mem_add)) }
    }

    editing?.let { m -> MemoryEditor(m, onDismiss = { editing = null }, onSave = { vm.saveMemory(it); editing = null }) }
    deleting?.let { m ->
        AlertDialog(onDismissRequest = { deleting = null }, text = { Text(stringResource(R.string.mem_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.deleteMemory(m.id); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
fun MemoryCard(m: MemoryEntity, source: ConversationEntity?, onConfirm: () -> Unit, onEdit: (() -> Unit)?, onDelete: () -> Unit, onSource: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val suggested = m.status == MemoryStatus.SUGGESTED
    Surface(shape = RoundedCornerShape(16.dp), color = if (suggested) cs.primary.copy(alpha = 0.08f) else cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(categoryLabel(m.category), style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                if (suggested) Text(stringResource(R.string.mem_badge_review), style = MaterialTheme.typography.labelMedium, color = cs.tertiary)
                Text(if (m.basis == MemoryBasis.INFERRED) stringResource(R.string.mem_inferred, (m.confidence * 100).toInt()) else stringResource(R.string.mem_stated),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            Text(m.content, style = MaterialTheme.typography.bodyLarge)
            val meta = buildList {
                if (m.people.isNotBlank()) add(stringResource(R.string.mem_people, m.people))
                m.project?.let { add(stringResource(R.string.mem_project, it)) }
                m.dueDate?.let { add(stringResource(R.string.mem_due, formatIsoDate(it))) }
                m.owner?.let { add(if (it == "me") stringResource(R.string.t_owner_me) else stringResource(R.string.t_owner, it)) }
            }
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            // Why do you remember this: source + quote
            val src = when {
                m.sourceType == MemorySource.MANUAL -> stringResource(R.string.mem_src_manual, formatDate(m.createdAt))
                m.sourceType == MemorySource.AUDIO -> stringResource(R.string.mem_src_audio, formatDate(m.occurredAt))
                source != null -> stringResource(R.string.mem_src_chat, source.title, formatDate(m.occurredAt))
                else -> stringResource(R.string.mem_src_deleted, formatDate(m.occurredAt))
            }
            val linked = source != null || m.sourceType == MemorySource.AUDIO
            Text(src, style = MaterialTheme.typography.labelSmall, color = if (linked) cs.primary else cs.onSurfaceVariant,
                modifier = if (linked) Modifier.clickable(onClick = onSource) else Modifier)
            if (m.sourceExcerpt.isNotBlank()) Text("“${m.sourceExcerpt}”", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = cs.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (suggested) Button(onClick = onConfirm) { Text(stringResource(R.string.mem_confirm)) }
                if (onEdit != null) TextButton(onClick = onEdit) { Text(stringResource(R.string.mem_edit)) }
                TextButton(onClick = onDelete) { Text(stringResource(if (suggested) R.string.mem_reject else R.string.delete), color = cs.error) }
            }
        }
    }
}

/** Edit or add a record. Saving marks it confirmed: the user has checked it. */
@Composable
private fun MemoryEditor(initial: MemoryEntity, onDismiss: () -> Unit, onSave: (MemoryEntity) -> Unit) {
    var content by remember { mutableStateOf(initial.content) }
    var category by remember { mutableStateOf(initial.category) }
    var people by remember { mutableStateOf(initial.people) }
    var project by remember { mutableStateOf(initial.project.orEmpty()) }
    var due by remember { mutableStateOf(initial.dueDate.orEmpty()) }
    val dueValid = due.isBlank() || runCatching { LocalDate.parse(due.trim()) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.mem_add else R.string.mem_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(content, { content = it }, label = { Text(stringResource(R.string.mem_f_content)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MemoryCategory.ALL.forEach { c -> FilterChip(category == c, { category = c }, { Text(categoryLabel(c)) }) }
                }
                OutlinedTextField(people, { people = it }, label = { Text(stringResource(R.string.mem_f_people)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(project, { project = it }, label = { Text(stringResource(R.string.mem_f_project)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(due, { due = it }, label = { Text(stringResource(R.string.mem_f_due)) }, singleLine = true, isError = !dueValid,
                    placeholder = { Text("2026-12-31") }, modifier = Modifier.fillMaxWidth())
                if (initial.basis == MemoryBasis.INFERRED) Note(stringResource(R.string.mem_edit_note))
            }
        },
        confirmButton = {
            TextButton(enabled = content.isNotBlank() && dueValid, onClick = {
                onSave(initial.copy(
                    content = content.trim(), category = category,
                    people = people.split(';', '،', ',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("; "),
                    project = project.trim().ifEmpty { null }, dueDate = due.trim().ifEmpty { null },
                    // The user has written or checked the text: it is now stated by the user.
                    basis = MemoryBasis.STATED, confidence = 1f,
                ))
            }) { Text(stringResource(R.string.mem_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun reviewCountText(n: Int): String = pluralStringResource(R.plurals.d_review_n, n, n)
