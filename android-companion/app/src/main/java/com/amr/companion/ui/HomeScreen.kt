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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.avatar.PortraitAvatarRenderer
import com.amr.companion.data.AppSettings
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.LocalDate

@Composable
fun HomeScreen(vm: MainViewModel, settings: AppSettings, openChat: () -> Unit, openTab: (String) -> Unit) {
    val state by vm.chat.avatarState.collectAsState()
    val level by vm.chat.speechLevel.collectAsState()
    val ch = settings.character
    val listening by vm.voice.listening.collectAsState()
    val busy by vm.chat.busy.collectAsState()
    val greet = stringResource(if (LocalTime.now().hour < 12) R.string.greet_morning else R.string.greet_evening)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (settings.userName.isBlank()) greet else stringResource(R.string.greet_with_name, greet, settings.userName),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(),
        )
        Text(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))

        // Tap the character: "done talking" while listening, stop while she/he talks, otherwise open the chat.
        PortraitAvatarRenderer.Avatar(ch.appearance(), state, level,
            Modifier.widthIn(max = 380.dp).fillMaxWidth().clickable {
                when {
                    listening -> vm.voice.micPressed()
                    busy -> vm.chat.stop()
                    else -> openChat()
                }
            })
        Text(ch.displayName(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(state.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        if (ch.appearance != "custom") {
            Text(stringResource(R.string.placeholder_note), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
        VoiceStatus(vm, openSettings = { openTab("settings") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), center = true)
        Spacer(Modifier.height(12.dp))

        // Talk bar: text opens the chat; the mic talks to the character right here.
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().clickable(onClick = openChat)) {
            Row(Modifier.padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.talk_hint, ch.displayName()), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                MicButton(vm)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = settings.voice.handsFree,
                onClick = { vm.update { it.copy(voice = it.voice.copy(handsFree = !it.voice.handsFree)) } },
                label = { Text(stringResource(R.string.v_hands_free)) })
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniCard(Icons.Outlined.DateRange, R.string.nav_day, 4, Modifier.weight(1f)) { openTab("day") }
            MiniCard(AppIcons.Memory, R.string.nav_memory, 3, Modifier.weight(1f)) { openTab("memory") }
            MiniCard(Icons.Outlined.Star, R.string.phase_title_insights, 7, Modifier.weight(1f)) { openTab("insights") }
        }
    }
}

@Composable
private fun MiniCard(icon: ImageVector, title: Int, phase: Int, modifier: Modifier, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(stringResource(R.string.phase_badge, phase), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
