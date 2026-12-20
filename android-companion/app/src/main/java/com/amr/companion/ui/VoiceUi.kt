package com.amr.companion.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.amr.companion.ChatController.NoticeKind
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.data.AppSettings
import com.amr.companion.data.Recognition
import com.amr.companion.data.SpeakMode
import com.amr.companion.voice.SpeechInput
import com.amr.companion.voice.SpeechOutput
import kotlinx.coroutines.launch

/** Mic button: talk / "done talking" / interrupt the character and talk. Asks for the permission on first use. */
@Composable
fun MicButton(vm: MainViewModel, modifier: Modifier = Modifier) {
    val voice = vm.voice
    val listening by voice.listening.collectAsState()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) voice.micPressed() else voice.permissionDenied()
    }
    val cs = MaterialTheme.colorScheme
    FilledIconButton(
        onClick = { if (voice.hasPermission()) voice.micPressed() else launcher.launch(Manifest.permission.RECORD_AUDIO) },
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (listening) cs.error else cs.primary),
        modifier = modifier,
    ) {
        if (listening) Icon(Icons.Filled.Check, stringResource(R.string.mic_done))
        else Icon(AppIcons.Mic, stringResource(R.string.mic_talk))
    }
}

/** Live transcript while listening, subtitles while speaking, and voice problems with a way to fix them. */
@Composable
fun VoiceStatus(vm: MainViewModel, openSettings: () -> Unit, modifier: Modifier = Modifier, center: Boolean = false) {
    val listening by vm.voice.listening.collectAsState()
    val partial by vm.voice.partial.collectAsState()
    val caption by vm.speech.caption.collectAsState()
    val notice by vm.chat.notice.collectAsState()
    val ctx = LocalContext.current
    val align = if (center) TextAlign.Center else TextAlign.Start
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            listening -> Text(partial.ifBlank { stringResource(R.string.v_listening_hint) }, Modifier.fillMaxWidth(), textAlign = align,
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            caption.isNotBlank() -> Text(caption, Modifier.fillMaxWidth(), textAlign = align, fontStyle = FontStyle.Italic,
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        notice?.let { n ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(noticeText(n.kind, n.code), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        when (n.kind) {
                            NoticeKind.PERMISSION -> TextButton(onClick = {
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
                            }) { Text(stringResource(R.string.open_app_settings)) }
                            NoticeKind.TTS_MISSING -> TextButton(onClick = { openTtsSettings(ctx) }) { Text(stringResource(R.string.s_tts_settings)) }
                            NoticeKind.LANGUAGE_UNAVAILABLE, NoticeKind.NO_RECOGNIZER -> TextButton(onClick = openSettings) { Text(stringResource(R.string.open_settings)) }
                            else -> {}
                        }
                    }
                    IconButton(onClick = { vm.chat.notice.value = null }) { Icon(Icons.Outlined.Close, stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

@Composable
private fun noticeText(kind: NoticeKind, code: Int): String = when (kind) {
    NoticeKind.NO_MATCH -> stringResource(R.string.v_no_match)
    NoticeKind.LANGUAGE_UNAVAILABLE -> stringResource(R.string.v_lang_unavailable)
    NoticeKind.NO_RECOGNIZER -> stringResource(R.string.v_no_recognizer)
    NoticeKind.NETWORK -> stringResource(R.string.v_network)
    NoticeKind.BUSY -> stringResource(R.string.v_busy)
    NoticeKind.PERMISSION -> stringResource(R.string.v_permission)
    NoticeKind.TTS_MISSING -> stringResource(R.string.v_tts_missing)
    NoticeKind.OTHER -> stringResource(R.string.v_error, code)
}

private fun openTtsSettings(ctx: android.content.Context) {
    runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}

/** Settings → Voice. */
@Composable
fun VoiceSettingsSection(vm: MainViewModel, s: AppSettings) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = s.voice
    fun voice(t: (com.amr.companion.data.VoiceSettings) -> com.amr.companion.data.VoiceSettings) = vm.update { it.copy(voice = t(it.voice)) }

    Choice(R.string.s_speak_mode, listOf(SpeakMode.VOICE_TURNS to R.string.sm_voice_turns, SpeakMode.ALWAYS to R.string.sm_always,
        SpeakMode.NEVER to R.string.sm_never), v.speakMode) { m -> voice { it.copy(speakMode = m) } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.v_hands_free), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(checked = v.handsFree, onCheckedChange = { on -> voice { it.copy(handsFree = on) } })
    }
    Note(stringResource(R.string.s_hands_free_note))

    // Recognition engine and language support
    Choice(R.string.s_recognition, listOf(Recognition.ON_DEVICE_FIRST to R.string.rec_on_device_first,
        Recognition.ON_DEVICE_ONLY to R.string.rec_on_device_only), v.recognition) { r -> voice { it.copy(recognition = r) } }
    Note(stringResource(R.string.s_recognition_note))
    val engine by vm.voice.lastEngine.collectAsState()
    Note(stringResource(R.string.s_rec_last, stringResource(when (engine) {
        SpeechInput.Engine.ON_DEVICE -> R.string.eng_on_device
        SpeechInput.Engine.SERVICE -> R.string.eng_service
        null -> R.string.eng_none
    })))
    var support by remember { mutableStateOf<List<Pair<String, SpeechInput.Support>>?>(null) }
    OutlinedButton(onClick = {
        scope.launch { support = listOf("ar-EG", "en-US").map { it to vm.voice.input.onDeviceSupport(it) } }
    }) { Text(stringResource(R.string.s_rec_check)) }
    support?.forEach { (tag, sup) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Note(stringResource(R.string.s_rec_support, tag, stringResource(when (sup) {
                SpeechInput.Support.INSTALLED -> R.string.sup_installed
                SpeechInput.Support.DOWNLOADING -> R.string.sup_pending
                SpeechInput.Support.DOWNLOADABLE -> R.string.sup_downloadable
                SpeechInput.Support.ONLINE_ONLY -> R.string.sup_online
                SpeechInput.Support.UNSUPPORTED -> R.string.sup_unsupported
                SpeechInput.Support.UNKNOWN -> R.string.sup_unknown
            })))
            if (sup == SpeechInput.Support.DOWNLOADABLE) TextButton(onClick = { vm.voice.input.downloadOnDevice(tag) }) { Text(stringResource(R.string.s_rec_download)) }
        }
    }

    // Voices
    var ar by remember { mutableStateOf<List<SpeechOutput.VoiceInfo>>(emptyList()) }
    var en by remember { mutableStateOf<List<SpeechOutput.VoiceInfo>>(emptyList()) }
    LaunchedEffect(Unit) {
        if (vm.speech.awaitReady()) { ar = vm.speech.voices("ar"); en = vm.speech.voices("en") }
    }
    val name = s.character.displayName()
    val sampleAr = stringResource(R.string.voice_test_ar, name)
    val sampleEn = stringResource(R.string.voice_test_en, name)
    VoicePicker(R.string.s_voice_ar, ar, s.character.voiceId) { id -> vm.update { it.copy(character = it.character.copy(voiceId = id)) } }
    OutlinedButton(onClick = { vm.testVoice(sampleAr, arabic = true) }) { Text(stringResource(R.string.s_voice_test_ar)) }
    VoicePicker(R.string.s_voice_en, en, s.character.voiceIdEn) { id -> vm.update { it.copy(character = it.character.copy(voiceIdEn = id)) } }
    OutlinedButton(onClick = { vm.testVoice(sampleEn, arabic = false) }) { Text(stringResource(R.string.s_voice_test_en)) }

    var rate by remember(v.rate) { mutableFloatStateOf(v.rate) }
    Text(stringResource(R.string.s_rate, "%.1f".format(rate)), style = MaterialTheme.typography.labelLarge)
    Slider(rate, { rate = it }, valueRange = 0.6f..1.6f, onValueChangeFinished = { voice { it.copy(rate = rate) } })
    var pitch by remember(v.pitch) { mutableFloatStateOf(v.pitch) }
    Text(stringResource(R.string.s_pitch, "%.1f".format(pitch)), style = MaterialTheme.typography.labelLarge)
    Slider(pitch, { pitch = it }, valueRange = 0.7f..1.4f, onValueChangeFinished = { voice { it.copy(pitch = pitch) } })

    OutlinedButton(onClick = { openTtsSettings(ctx) }) { Text(stringResource(R.string.s_tts_settings)) }
    Note(stringResource(R.string.s_voice_limits))
}

@Composable
private fun VoicePicker(label: Int, voices: List<SpeechOutput.VoiceInfo>, selected: String, onSelect: (String) -> Unit) {
    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == "default" || voices.none { it.name == selected }, onClick = { onSelect("default") },
            label = { Text(stringResource(R.string.voice_default)) })
        voices.forEach { vo ->
            FilterChip(selected = selected == vo.name, onClick = { onSelect(vo.name) },
                label = { Text(vo.name + if (vo.network) " " + stringResource(R.string.voice_network) else "") })
        }
    }
    if (voices.isEmpty()) Note(stringResource(R.string.voice_none_found))
}
