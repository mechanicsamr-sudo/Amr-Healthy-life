package com.amr.companion.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.UsageCost
import com.amr.companion.data.AppLanguage
import com.amr.companion.data.AppSettings
import com.amr.companion.data.AssistantProfile
import com.amr.companion.data.Effort
import com.amr.companion.data.Personality
import com.amr.companion.data.ReplyLanguage
import com.amr.companion.data.ReplyLength
import com.amr.companion.data.SpeakingStyle
import com.amr.companion.data.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: MainViewModel, s: AppSettings) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val a = s.assistant
    fun asst(t: (AssistantProfile) -> AssistantProfile) = vm.update { it.copy(assistant = t(it.assistant)) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmMemDelete by remember { mutableStateOf(false) }
    var confirmAudioDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionCard(R.string.s_assistant) {
            Choice(R.string.s_reply_lang, listOf(ReplyLanguage.EGYPTIAN_ARABIC to R.string.rl_egyptian, ReplyLanguage.ENGLISH to R.string.rl_english,
                ReplyLanguage.MIXED to R.string.rl_mixed), a.replyLanguage) { v -> asst { it.copy(replyLanguage = v) } }
            Choice(R.string.s_personality, listOf(Personality.WARM to R.string.p_warm, Personality.MOTIVATING to R.string.p_motivating,
                Personality.ANALYTICAL to R.string.p_analytical, Personality.CALM to R.string.p_calm), a.personality) { p -> asst { it.copy(personality = p) } }
            Choice(R.string.s_style, listOf(SpeakingStyle.FRIENDLY to R.string.st_friendly, SpeakingStyle.PROFESSIONAL to R.string.st_professional,
                SpeakingStyle.CONCISE to R.string.st_concise), a.speakingStyle) { v -> asst { it.copy(speakingStyle = v) } }
            Choice(R.string.s_reply_len, listOf(ReplyLength.SHORT to R.string.len_short, ReplyLength.BALANCED to R.string.len_balanced,
                ReplyLength.DETAILED to R.string.len_detailed), a.replyLength) { v -> asst { it.copy(replyLength = v) } }
        }

        SectionCard(R.string.s_memory) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.s_mem_auto), Modifier.weight(1f))
                Switch(s.memory.autoSuggest, { on -> vm.update { it.copy(memory = it.memory.copy(autoSuggest = on)) } })
            }
            Note(stringResource(R.string.s_mem_auto_note))
            OutlinedButton(onClick = { confirmMemDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.s_mem_delete_all), color = MaterialTheme.colorScheme.error)
            }
        }

        SectionCard(R.string.s_voice) { VoiceSettingsSection(vm, s) }

        SectionCard(R.string.l_s_title) { ListeningSettingsSection(vm, s, confirmDeleteAll = { confirmAudioDelete = true }) }

        SectionCard(R.string.s_app) {
            var you by remember(s.userName) { mutableStateOf(s.userName) }
            OutlinedTextField(you, { you = it; vm.update { st -> st.copy(userName = it.take(40)) } }, label = { Text(stringResource(R.string.your_name)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Choice(R.string.s_language, listOf(AppLanguage.ARABIC to R.string.rl_egyptian, AppLanguage.ENGLISH to R.string.rl_english), s.language) { l ->
                vm.update { it.copy(language = l) }; vm.applyLocale(l.tag)
            }
            Choice(R.string.s_theme, listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.DARK to R.string.theme_dark), s.theme) { t ->
                vm.update { it.copy(theme = t) }
            }
        }

        SectionCard(R.string.s_ai) { AiKeySection(vm, s) }

        SectionCard(R.string.s_usage) {
            val u by vm.usage.collectAsState()
            Note(stringResource(R.string.s_usage_body, u.replies.toInt(), "%,d".format(u.inputTokens), "%,d".format(u.outputTokens),
                "%.2f".format(UsageCost.estimate(s.model, u.inputTokens, u.outputTokens))))
        }

        SectionCard(R.string.s_data) {
            OutlinedButton(onClick = {
                scope.launch {
                    val f = vm.exportFile()
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.s_export)) }
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.s_delete_all), color = MaterialTheme.colorScheme.error)
            }
        }

        SectionCard(R.string.s_privacy) { Note(stringResource(R.string.s_privacy_body)) }
        SectionCard(R.string.s_about) {
            val v = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
            Note(stringResource(R.string.s_about_body, v))
        }
    }

    if (confirmAudioDelete) AlertDialog(
        onDismissRequest = { confirmAudioDelete = false },
        text = { Text(stringResource(R.string.l_s_delete_confirm)) },
        confirmButton = { TextButton(onClick = { vm.deleteAllTranscripts(); confirmAudioDelete = false }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmAudioDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmMemDelete) AlertDialog(
        onDismissRequest = { confirmMemDelete = false },
        text = { Text(stringResource(R.string.s_mem_delete_confirm)) },
        confirmButton = { TextButton(onClick = { vm.deleteAllMemory(); confirmMemDelete = false }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmMemDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        text = { Text(stringResource(R.string.s_delete_confirm)) },
        confirmButton = { TextButton(onClick = { vm.deleteAll(); confirmDelete = false }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun AiKeySection(vm: MainViewModel, s: AppSettings, showModel: Boolean = true) {
    val masked by vm.maskedKey.collectAsState()
    val test by vm.test.collectAsState()
    var key by remember { mutableStateOf("") }
    @Suppress("DEPRECATION") val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val save: () -> Unit = { vm.saveKey(key.trim()); key = ""; keyboard?.hide() }
    Note(masked?.let { stringResource(R.string.s_key_set, it) } ?: stringResource(R.string.s_key_none))
    OutlinedTextField(key, { key = it.trim() }, label = { Text(stringResource(R.string.api_key)) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (key.isNotBlank()) save() else keyboard?.hide() }),
        supportingText = if (key.isNotBlank() && !key.startsWith("sk-ant-")) ({ Text(stringResource(R.string.s_key_format)) }) else null,
        modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { clipboard.getText()?.text?.trim()?.let { key = it } }) { Text(stringResource(R.string.s_key_paste)) }
        Button(onClick = save, enabled = key.isNotBlank()) { Text(stringResource(R.string.s_key_save)) }
        if (masked != null) OutlinedButton(onClick = vm::removeKey) { Text(stringResource(R.string.s_key_remove)) }
    }
    if (masked != null) {
        OutlinedButton(onClick = { vm.testConnection() }, enabled = test !is MainViewModel.TestResult.Running) { Text(stringResource(R.string.s_key_test)) }
        when (val t = test) {
            MainViewModel.TestResult.Running -> Note(stringResource(R.string.s_key_testing))
            is MainViewModel.TestResult.Ok -> Text(stringResource(R.string.s_key_ok, t.model), color = MaterialTheme.colorScheme.primary)
            is MainViewModel.TestResult.Fail -> Text("${t.kind}: ${t.detail.take(200)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            null -> {}
        }
    }
    if (showModel) {
        ChoiceText(R.string.s_model, UsageCost.models.keys.toList(), s.model) { m -> vm.update { it.copy(model = m) } }
        Choice(R.string.s_effort, listOf(Effort.LOW to R.string.eff_low, Effort.MEDIUM to R.string.eff_medium, Effort.HIGH to R.string.eff_high), s.effort) { e ->
            vm.update { it.copy(effort = e) }
        }
    }
}
