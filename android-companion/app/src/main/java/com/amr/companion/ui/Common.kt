package com.amr.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.amr.companion.AssistantState
import com.amr.companion.R
import com.amr.companion.data.MemoryCategory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun AssistantState.label(): String = stringResource(when (this) {
    AssistantState.IDLE -> R.string.state_idle
    AssistantState.LISTENING -> R.string.state_listening
    AssistantState.PROCESSING -> R.string.state_processing
    AssistantState.THINKING -> R.string.state_thinking
    AssistantState.SPEAKING -> R.string.state_speaking
    AssistantState.INTERRUPTED -> R.string.state_interrupted
    AssistantState.ERROR -> R.string.state_error
})

/** Small status indicator: coloured dot + label. */
@Composable
fun StatusChip(state: AssistantState, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val color: Color = when (state) {
        AssistantState.LISTENING -> cs.error
        AssistantState.SPEAKING, AssistantState.THINKING, AssistantState.PROCESSING -> cs.primary
        AssistantState.ERROR -> cs.error
        else -> cs.outline
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(state.label(), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
    }
}

@Composable
fun categoryLabel(category: String): String = stringResource(when (category) {
    MemoryCategory.FACT -> R.string.cat_fact
    MemoryCategory.PERSON -> R.string.cat_person
    MemoryCategory.PROJECT -> R.string.cat_project
    MemoryCategory.DECISION -> R.string.cat_decision
    MemoryCategory.COMMITMENT -> R.string.cat_commitment
    MemoryCategory.TASK -> R.string.cat_task
    MemoryCategory.DEADLINE -> R.string.cat_deadline
    MemoryCategory.EVENT -> R.string.cat_event
    MemoryCategory.PREFERENCE -> R.string.cat_preference
    else -> R.string.cat_note
})

fun formatDate(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

fun formatIsoDate(iso: String): String =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(iso)

/** A titled card used on the dashboard and list screens. */
@Composable
fun InfoCard(title: String, icon: ImageVector?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp)) }
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

/** Centered message for an empty list. */
@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
