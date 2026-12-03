package com.rgfs.chatui.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.R
import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.ledger.Grounding
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

/** A small ring in the top bar: how full the context window is. Spins while summarizing. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContextMeterButton(state: ChatUiState, onClick: () -> Unit) {
    val percent = (state.contextFraction * 100).roundToInt()
    val label = if (state.compacting) stringResource(R.string.summarizing) else stringResource(R.string.context_meter_description, percent)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = label }) {
            if (state.compacting) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
            } else {
                CircularProgressIndicator(
                    progress = { state.contextFraction },
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                    color = if (state.contextFraction >= 0.75f) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    gapSize = 2.dp,
                )
            }
        }
    }
}

/** Marks where the word-for-word part of the chat starts. Opens the sheet with the summaries. */
@Composable
fun SummarizedDivider(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_notes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.summarized_up_to_here),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The context window's use, Summarize now, and what the summaries and fact sheet say. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextSheet(state: ChatUiState, onCompact: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ContextSheetContent(state, onCompact)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContextSheetContent(state: ChatUiState, onCompact: () -> Unit) {
    val numbers = NumberFormat.getIntegerInstance()
    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.context), style = MaterialTheme.typography.titleLarge)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.context_usage, numbers.format(state.contextUsed), numbers.format(state.contextTokens)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                LinearWavyProgressIndicator(progress = { state.contextFraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(if (state.temporary) R.string.context_explainer_temporary else R.string.context_explainer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!state.temporary) {
            item {
                if (state.compacting) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 40.dp)) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.summarizing), style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    FilledTonalButton(onClick = onCompact, enabled = state.messages.size > 2 && !state.isGenerating) {
                        Icon(painterResource(R.drawable.ic_compress), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.summarize_now))
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.what_the_model_remembers),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            val ledger = state.ledger
            if (ledger.episodes.isEmpty() && ledger.facts.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.nothing_summarized),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (ledger.facts.isNotEmpty()) {
                item { SectionLabel(R.string.facts) }
                items(ledger.facts, key = { "f${it.id}" }) { FactRow(it) }
            }
            if (ledger.episodes.isNotEmpty()) {
                item { SectionLabel(R.string.summaries) }
                items(ledger.episodes, key = { "e${it.id}" }) { EpisodeCard(it) }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun FactRow(fact: FactEntity) {
    Column {
        Text(
            stringResource(
                when (fact.type) {
                    "decision" -> R.string.fact_type_decision
                    "preference" -> R.string.fact_type_preference
                    "question" -> R.string.fact_type_question
                    else -> R.string.fact_type_fact
                },
            ) + " · " + fact.subject,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(Grounding.strip(fact.text), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EpisodeCard(episode: EpisodeEntity) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(episode.startedAt))
            val tags = listOfNotNull(
                stringResource(R.string.chapter).takeIf { episode.chapter },
                stringResource(R.string.picked_sentences).takeIf { episode.extractive },
            )
            Text(
                (listOf(stringResource(R.string.turns_range, episode.fromTurn, episode.toTurn, date)) + tags).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            episode.summary.lines().filter { it.isNotBlank() }.forEach { line ->
                Text("• " + Grounding.strip(line), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
