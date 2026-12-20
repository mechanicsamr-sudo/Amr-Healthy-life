package com.amr.companion.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amr.companion.ChatController
import com.amr.companion.MainViewModel
import com.amr.companion.R
import com.amr.companion.ai.AiError
import com.amr.companion.avatar.PortraitAvatarRenderer
import com.amr.companion.data.AppSettings
import com.amr.companion.data.MessageEntity
import com.amr.companion.data.MessageRole
import com.amr.companion.data.MessageStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MainViewModel, settings: AppSettings, openSettings: () -> Unit) {
    val chat = vm.chat
    val messages by chat.messages.collectAsState(initial = emptyList())
    val state by chat.avatarState.collectAsState()
    val level by chat.speechLevel.collectAsState()
    val busy by chat.busy.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val ch = settings.character
    val ctx = LocalContext.current

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // Header: small live avatar + state, conversation controls
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PortraitAvatarRenderer.Avatar(ch.appearance(), state, level, Modifier.size(64.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(ch.displayName(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(state.label(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { showHistory = true }, enabled = !busy) { Icon(Icons.Outlined.List, stringResource(R.string.history)) }
            IconButton(onClick = { chat.newConversation() }, enabled = !busy) { Icon(Icons.Outlined.Add, stringResource(R.string.new_chat)) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                Text(stringResource(R.string.empty_chat, ch.displayName()), Modifier.align(Alignment.Center).padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            LazyColumn(state = listState, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(messages, key = { it.id }) { m -> MessageBubble(m, ch.displayName(), onRetry = { chat.retryLast() }, onSettings = openSettings, isLast = m.id == messages.last().id) }
            }
        }

        // Input row. Stop is always one tap away while a reply is running.
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = { Toast.makeText(ctx, R.string.voice_phase2, Toast.LENGTH_LONG).show() }) {
                Icon(AppIcons.MicOff, stringResource(R.string.voice_phase2), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; chat.userTyping(it.isNotBlank()) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.talk_hint, ch.displayName())) },
                maxLines = 6,
                shape = RoundedCornerShape(24.dp),
            )
            Spacer(Modifier.width(6.dp))
            if (busy) {
                FilledIconButton(onClick = { chat.stop() }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Icon(AppIcons.Stop, stringResource(R.string.stop))
                }
            } else {
                FilledIconButton(onClick = { chat.send(input); input = "" }, enabled = input.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send))
                }
            }
        }
    }

    if (showHistory) {
        val convs by chat.conversations().collectAsState(initial = emptyList())
        ModalBottomSheet(onDismissRequest = { showHistory = false }) {
            Text(stringResource(R.string.history), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
            LazyColumn {
                items(convs, key = { it.id }) { c ->
                    TextButton(onClick = { chat.select(c.id); showHistory = false }, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        Text(c.title, Modifier.fillMaxWidth(), maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun MessageBubble(m: MessageEntity, name: String, onRetry: () -> Unit, onSettings: () -> Unit, isLast: Boolean) {
    val user = m.role == MessageRole.USER
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        when (m.status) {
            MessageStatus.ERROR -> {
                val kind = ChatController.errorKind(m.text)
                val msg = when (kind) {
                    AiError.Kind.NO_API_KEY -> stringResource(R.string.err_no_key)
                    AiError.Kind.INVALID_KEY -> stringResource(R.string.err_invalid_key)
                    AiError.Kind.PERMISSION -> stringResource(R.string.err_permission)
                    AiError.Kind.RATE_LIMIT -> stringResource(R.string.err_rate)
                    AiError.Kind.OVERLOADED, AiError.Kind.SERVER -> stringResource(R.string.err_overloaded)
                    AiError.Kind.NETWORK -> stringResource(R.string.err_network)
                    else -> stringResource(R.string.err_other, m.text.substringAfter('\n').take(160))
                }
                Surface(shape = RoundedCornerShape(16.dp), color = cs.error.copy(alpha = 0.12f), modifier = Modifier.widthIn(max = 340.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(msg, color = cs.error)
                        if (isLast) Row {
                            if (kind == AiError.Kind.NO_API_KEY || kind == AiError.Kind.INVALID_KEY || kind == AiError.Kind.PERMISSION)
                                OutlinedButton(onClick = onSettings) { Text(stringResource(R.string.open_settings)) }
                            else OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
            else -> {
                val text = when {
                    m.status == MessageStatus.REFUSED -> stringResource(R.string.reply_refused, name)
                    m.status == MessageStatus.STOPPED && m.text.isBlank() -> stringResource(R.string.reply_stopped)
                    m.status == MessageStatus.STREAMING && m.text.isBlank() -> "…"
                    m.status == MessageStatus.STOPPED -> m.text + " " + stringResource(R.string.reply_stopped)
                    else -> m.text
                }
                Surface(
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (user) 18.dp else 4.dp, bottomEnd = if (user) 4.dp else 18.dp),
                    color = if (user) cs.primary.copy(alpha = 0.18f) else cs.surfaceVariant,
                    modifier = Modifier.widthIn(max = 340.dp),
                ) {
                    SelectionContainer { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}
