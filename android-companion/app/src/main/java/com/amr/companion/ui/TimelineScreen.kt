package com.amr.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AudioConversationEntity
import com.amr.companion.data.AudioStatus
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** Daily Timeline: audio conversations from Listening mode, newest first, with summaries and transcripts. */
@Composable
fun TimelineScreen(vm: MainViewModel, openMemory: () -> Unit) {
    val convs by vm.audioConversations.collectAsState()
    val query by vm.transcriptSearch.collectAsState()
    val hits by vm.transcriptHits.collectAsState()
    val busy by vm.summarising.collectAsState()
    val listening by vm.listening.collectAsState()
    var deleting by remember { mutableStateOf<AudioConversationEntity?>(null) }
    val zone = ZoneId.systemDefault()
    val dayFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
    val byDay = convs.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(query, { vm.transcriptSearch.value = it }, Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.tl_search)) }, singleLine = true, shape = RoundedCornerShape(24.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { vm.transcriptSearch.value = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.cancel)) } })
        }
        item { Note(stringResource(R.string.tl_note)) }
        if (query.isNotBlank()) {
            if (hits.isEmpty()) item { EmptyState(stringResource(R.string.mem_no_results)) }
            items(hits, key = { "h" + it.id }) { h ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(formatDate(h.startedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(h.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            if (convs.isEmpty()) item { EmptyState(stringResource(if (listening.running) R.string.tl_empty_running else R.string.tl_empty)) }
            byDay.forEach { (day, list) ->
                item(key = "d$day") { Text(day.format(dayFmt), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                items(list, key = { it.id }) { c -> AudioCard(vm, c, c.id in busy, openMemory) { deleting = c } }
            }
        }
    }
    deleting?.let { c ->
        AlertDialog(onDismissRequest = { deleting = null }, text = { Text(stringResource(R.string.tl_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.deleteAudioConversation(c.id); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun AudioCard(vm: MainViewModel, c: AudioConversationEntity, busy: Boolean, openMemory: () -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable(c.id) { mutableStateOf(false) }
    val t = DateFormat.getTimeInstance(DateFormat.SHORT)
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${t.format(Date(c.startedAt))} – ${t.format(Date(c.endedAt))}", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                Text(pluralStringResource(R.plurals.tl_words, c.wordCount, c.wordCount), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text(stringResource(when {
                    busy -> R.string.tl_st_running
                    c.status == AudioStatus.OPEN -> R.string.tl_st_open
                    c.status == AudioStatus.SUMMARISED -> R.string.tl_st_done
                    c.status == AudioStatus.SHORT -> R.string.tl_st_short
                    c.status == AudioStatus.FAILED -> R.string.tl_st_failed
                    else -> R.string.tl_st_closed
                }), style = MaterialTheme.typography.labelMedium, color = if (c.status == AudioStatus.FAILED) cs.error else cs.tertiary)
            }
            Text(c.title.ifBlank { stringResource(R.string.tl_untitled) }, style = MaterialTheme.typography.titleSmall)
            if (c.summary.isNotBlank()) Text(c.summary, style = MaterialTheme.typography.bodyMedium)
            if (c.status == AudioStatus.SUMMARISED && c.memoryAdded > 0) {
                TextButton(onClick = openMemory) { Text(pluralStringResource(R.plurals.mem_added, c.memoryAdded, c.memoryAdded)) }
            }
            if (open) {
                val segs by remember(c.id) { vm.segments(c.id) }.collectAsState(emptyList())
                segs.forEach { s ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text(t.format(Date(s.startedAt)), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        Text(s.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { open = !open }) { Text(stringResource(if (open) R.string.tl_hide else R.string.tl_transcript)) }
                if (!busy && c.status != AudioStatus.OPEN && c.status != AudioStatus.SUMMARISED) {
                    TextButton(onClick = { vm.summarizeAudio(c.id) }) { Text(stringResource(if (c.status == AudioStatus.FAILED) R.string.retry else R.string.tl_summarize)) }
                }
                if (c.status != AudioStatus.OPEN) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = cs.error) }
            }
        }
    }
}
