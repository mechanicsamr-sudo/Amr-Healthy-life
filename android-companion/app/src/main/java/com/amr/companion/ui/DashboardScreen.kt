package com.amr.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amr.companion.AssistantState
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AppSettings
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun DashboardScreen(
    vm: MainViewModel, settings: AppSettings, go: (String) -> Unit, open: (String) -> Unit, openChat: (Long?) -> Unit,
    askToStart: Boolean, onAskHandled: () -> Unit,
) {
    val state by vm.chat.state.collectAsState()
    val toReview by vm.suggestedCount.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val audio by vm.audioConversations.collectAsState()
    val convs by vm.conversations.collectAsState()
    val greet = stringResource(if (LocalTime.now().hour < 12) R.string.greet_morning else R.string.greet_evening)
    val today = LocalDate.now().toString()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text(if (settings.userName.isBlank()) greet else stringResource(R.string.greet_with_name, greet, settings.userName),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Ask bar: text opens the chat; the mic talks right here.
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().clickable { openChat(null) }) {
            Row(Modifier.padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ask_hint), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                MicButton(vm)
            }
        }
        if (state != AssistantState.IDLE) StatusChip(state)
        VoiceStatus(vm, openSettings = { go("settings") }, modifier = Modifier.fillMaxWidth())
        FilterChip(selected = settings.voice.handsFree,
            onClick = { vm.update { it.copy(voice = it.voice.copy(handsFree = !it.voice.handsFree)) } },
            label = { Text(stringResource(R.string.v_hands_free)) })

        ListeningCard(vm, settings, openTimeline = { open("timeline") }, askToStart = askToStart, onAskHandled = onAskHandled)

        InfoCard(stringResource(R.string.d_review_title), AppIcons.Memory, onClick = { go("memory") }) {
            Text(if (toReview > 0) pluralStringResource(R.plurals.d_review_n, toReview, toReview) else stringResource(R.string.d_review_none),
                style = MaterialTheme.typography.bodyMedium)
        }

        InfoCard(stringResource(R.string.d_upcoming_title), Icons.Outlined.CheckCircle, onClick = { go("tasks") }) {
            val active = tasks.filter { it.active }
            val overdue = active.count { (it.dueDate ?: "9") < today }
            val suggested = tasks.count { it.suggestedStatus != null }
            if (active.isEmpty()) Note(stringResource(R.string.d_upcoming_none))
            else Text(stringResource(R.string.d_tasks_counts, active.size, overdue), style = MaterialTheme.typography.bodyMedium,
                color = if (overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (suggested > 0) Text(stringResource(R.string.d_tasks_suggested, suggested), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            active.filter { it.dueDate != null }.take(4).forEach { t ->
                val due = t.dueDate.orEmpty()
                val late = due < today
                Row(verticalAlignment = Alignment.Top) {
                    Text(formatIsoDate(due), Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium,
                        color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text(t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        InfoCard(stringResource(R.string.d_recent_title), AppIcons.Chat, onClick = { go("conversations") }) {
            if (convs.isEmpty()) Note(stringResource(R.string.d_recent_none))
            convs.take(3).forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { openChat(c.id) }.padding(vertical = 4.dp)) {
                    Text(c.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(formatDate(c.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        InfoCard(stringResource(R.string.d_today_title), Icons.Outlined.DateRange, onClick = { open("timeline") }) {
            val zone = java.time.ZoneId.systemDefault()
            val todays = audio.filter { java.time.Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate().toString() == today }
            if (todays.isEmpty()) Note(stringResource(R.string.d_today_none))
            else Text(pluralStringResource(R.plurals.d_today_n, todays.size, todays.size), style = MaterialTheme.typography.bodyMedium)
            todays.filter { it.title.isNotBlank() }.take(3).forEach { Text("• ${it.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Note(stringResource(R.string.d_today_note))
        }
    }
}
