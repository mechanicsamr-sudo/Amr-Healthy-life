package com.amr.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.avatar.AvatarAppearance
import com.amr.companion.avatar.AvatarState
import com.amr.companion.avatar.PortraitAvatarRenderer
import com.amr.companion.data.AppLanguage
import com.amr.companion.data.AppSettings
import com.amr.companion.data.Gender

@Composable
fun OnboardingScreen(vm: MainViewModel, s: AppSettings) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val masked by vm.maskedKey.collectAsState()
    Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(12.dp))
        when (step) {
            0 -> {
                Text(stringResource(R.string.ob_welcome), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.ob_welcome_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.ob_language), style = MaterialTheme.typography.titleMedium)
                listOf(AppLanguage.ARABIC to "العربية", AppLanguage.ENGLISH to "English").forEach { (l, label) ->
                    Surface(shape = RoundedCornerShape(14.dp),
                        color = if (s.language == l) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().clickable { vm.update { it.copy(language = l) }; vm.applyLocale(l.tag) }) {
                        Text(label, Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            1 -> {
                Text(stringResource(R.string.ob_character), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Gender.FEMALE to R.string.female, Gender.MALE to R.string.male).forEach { (g, label) ->
                        val sel = s.character.gender == g
                        Surface(shape = RoundedCornerShape(18.dp),
                            color = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.weight(1f).clickable { vm.update { it.copy(character = it.character.copy(gender = g)) } }) {
                            Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                PortraitAvatarRenderer.Avatar(AvatarAppearance.Placeholder(g == Gender.FEMALE), if (sel) AvatarState.LISTENING else AvatarState.IDLE, 0f, Modifier.fillMaxWidth())
                                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                Note(stringResource(R.string.placeholder_note))
                var name by remember { mutableStateOf(s.character.name) }
                OutlinedTextField(name, { name = it; vm.update { st -> st.copy(character = st.character.copy(name = it.take(30))) } },
                    label = { Text(stringResource(R.string.char_name)) }, placeholder = { Text(s.character.displayName()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                var you by remember { mutableStateOf(s.userName) }
                OutlinedTextField(you, { you = it; vm.update { st -> st.copy(userName = it.take(40)) } },
                    label = { Text(stringResource(R.string.your_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Note(stringResource(R.string.s_memory_note))
            }
            else -> {
                Text(stringResource(R.string.ob_key), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.ob_key_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                AiKeySection(vm, s, showModel = false)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    // Fixed action bar: stays visible above the keyboard instead of scrolling under it.
    Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) TextButton(onClick = { step -= 1 }) { Text(stringResource(R.string.back)) }
            Button(
                onClick = { if (step < 2) step += 1 else vm.update { it.copy(onboardingDone = true) } },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(when {
                    step < 2 -> R.string.next
                    masked == null -> R.string.skip
                    else -> R.string.finish
                }))
            }
        }
    }
    }
}
