package com.amr.companion.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amr.companion.ListeningHub
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AppSettings
import com.amr.companion.data.ListenLanguage
import com.amr.companion.voice.LongFormRecognizer
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** Dashboard card: start/stop Listening mode and see what it is doing. */
@Composable
fun ListeningCard(vm: MainViewModel, settings: AppSettings, openTimeline: () -> Unit, askToStart: Boolean, onAskHandled: () -> Unit) {
    val st by vm.listening.collectAsState()
    val ctx = LocalContext.current
    var consent by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val mic = r[Manifest.permission.RECORD_AUDIO] ?: (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val notif = r[Manifest.permission.POST_NOTIFICATIONS] ?: (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        if (mic && notif) vm.startListening() else denied = true
    }
    fun start() {
        val need = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            .filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) vm.startListening() else perms.launch(need.toTypedArray())
    }
    LaunchedEffect(askToStart) { if (askToStart) { if (!st.running) consent = true; onAskHandled() } }

    InfoCard(stringResource(R.string.d_listening_title), AppIcons.Mic, onClick = openTimeline) {
        if (st.running) {
            val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(st.endsAt))
            Text(when {
                ListeningHub.Pause.CALL in st.pauses -> stringResource(R.string.l_paused_call)
                st.pauses.isNotEmpty() -> stringResource(R.string.l_paused_voice)
                st.recognizer == LongFormRecognizer.State.STARTING -> stringResource(R.string.l_starting)
                else -> stringResource(R.string.l_running, st.segments, until)
            }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { st.level }, modifier = Modifier.fillMaxWidth())
            st.mode?.let { Note(stringResource(R.string.l_engine, stringResource(modeLabel(it)))) }
            if (st.lastText.isNotBlank()) Text("“${st.lastText}”", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = vm::stopListening, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(stringResource(R.string.l_stop))
            }
        } else {
            Text(stringResource(R.string.l_off), style = MaterialTheme.typography.bodyMedium)
            st.failure?.let { Text(stringResource(failureText(it)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (denied) Text(stringResource(R.string.l_perm_denied), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Button(onClick = { consent = true }) { Text(stringResource(R.string.l_start)) }
            Note(stringResource(R.string.l_start_note, settings.listening.maxHours, stringResource(langLabel(settings.listening.language))))
        }
    }

    if (consent) {
        var agreed by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { consent = false },
            title = { Text(stringResource(R.string.l_consent_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.l_consent_body))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(agreed, { agreed = it })
                        Text(stringResource(R.string.l_consent_check))
                    }
                }
            },
            confirmButton = { TextButton(enabled = agreed, onClick = { consent = false; denied = false; start() }) { Text(stringResource(R.string.l_start)) } },
            dismissButton = { TextButton(onClick = { consent = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

fun modeLabel(m: LongFormRecognizer.Mode) = when (m) {
    LongFormRecognizer.Mode.PIPE_ON_DEVICE -> R.string.l_mode_pipe
    LongFormRecognizer.Mode.MIC_ON_DEVICE -> R.string.l_mode_mic
    LongFormRecognizer.Mode.MIC_SERVICE -> R.string.l_mode_service
}

private fun failureText(f: ListeningHub.Failure) = when (f) {
    ListeningHub.Failure.NO_RECOGNIZER -> R.string.l_fail_none
    ListeningHub.Failure.PERMISSION -> R.string.l_perm_denied
    ListeningHub.Failure.START_REFUSED -> R.string.l_fail_refused
    ListeningHub.Failure.ALL_PATHS_FAILED -> R.string.l_fail_all
}

private fun langLabel(l: ListenLanguage) = if (l == ListenLanguage.ARABIC_EG) R.string.rl_egyptian else R.string.rl_english

/** Settings → Listening. */
@Composable
fun ListeningSettingsSection(vm: MainViewModel, s: AppSettings, confirmDeleteAll: () -> Unit) {
    val l = s.listening
    val running by vm.listening.collectAsState()
    fun set(t: (com.amr.companion.data.ListeningSettings) -> com.amr.companion.data.ListeningSettings) = vm.update { it.copy(listening = t(it.listening)) }

    Choice(R.string.l_s_language, listOf(ListenLanguage.ARABIC_EG to R.string.rl_egyptian, ListenLanguage.ENGLISH to R.string.rl_english), l.language) { v -> set { it.copy(language = v) } }
    Note(stringResource(R.string.l_s_language_note))
    ChoiceText(R.string.l_s_max, listOf("1", "2", "4", "8"), l.maxHours.toString()) { v -> set { it.copy(maxHours = v.toInt()) } }
    ChoiceText(R.string.l_s_gap, listOf("2", "3", "5", "10"), l.gapMinutes.toString()) { v -> set { it.copy(gapMinutes = v.toInt()) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.l_s_auto), Modifier.weight(1f))
        Switch(l.autoSummarize, { on -> set { it.copy(autoSummarize = on) } })
    }
    Note(stringResource(R.string.l_s_auto_note))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.l_s_schedule), Modifier.weight(1f))
        Switch(l.scheduleEnabled, { on -> set { it.copy(scheduleEnabled = on) } })
    }
    if (l.scheduleEnabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField(R.string.l_s_from, l.scheduleStart, Modifier.weight(1f)) { m -> set { it.copy(scheduleStart = m) } }
            TimeField(R.string.l_s_to, l.scheduleEnd, Modifier.weight(1f)) { m -> set { it.copy(scheduleEnd = m) } }
        }
        if (l.scheduleEnd <= l.scheduleStart) Text(stringResource(R.string.l_s_time_order), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Egyptian work week order: Saturday first.
            listOf(6, 7, 1, 2, 3, 4, 5).forEach { d ->
                FilterChip(d in l.scheduleDays, { set { it.copy(scheduleDays = if (d in it.scheduleDays) it.scheduleDays - d else it.scheduleDays + d) } },
                    { Text(DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, locale)) })
            }
        }
    }
    Note(stringResource(R.string.l_s_schedule_note))
    OutlinedButton(onClick = confirmDeleteAll, enabled = !running.running, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.l_s_delete_all), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun TimeField(label: Int, minutes: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember(minutes) { mutableStateOf("%02d:%02d".format(Locale.US, minutes / 60, minutes % 60)) }
    val parsed = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").matchEntire(text.trim())?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
    OutlinedTextField(text, { text = it; Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").matchEntire(it.trim())?.let { m -> onChange(m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()) } },
        label = { Text(stringResource(label)) }, singleLine = true, isError = parsed == null, placeholder = { Text("09:00") },
        modifier = modifier.padding(vertical = 2.dp))
}
