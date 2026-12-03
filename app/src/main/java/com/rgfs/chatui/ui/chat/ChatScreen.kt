package com.rgfs.chatui.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.Year
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.FilledTonalIconButton
import com.rgfs.chatui.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    showMenuButton: Boolean,
    onMenu: () -> Unit,
    /** False when a permanent sidebar already shows its New chat button. */
    showNewChatButton: Boolean = true,
    onNewChat: () -> Unit,
    onSetTemporary: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val speaker = rememberSpeaker()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scope = rememberCoroutineScope()

    // Follow new text while the user is at the bottom.
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    val lastText = state.messages.lastOrNull()?.text
    LaunchedEffect(state.messages.size, lastText) {
        if (state.messages.isNotEmpty() && (atBottom || state.messages.last().text.isEmpty())) {
            listState.scrollToEnd(animate = true)
        }
    }

    // The composer floats over the list. Its height (keyboard, navigation bar and up to six lines of
    // text included) becomes the list's bottom padding, so it never covers the last message.
    val density = LocalDensity.current
    var composerHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(composerHeight) {
        val info = listState.layoutInfo
        if (info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1) listState.scrollToEnd(animate = false)
    }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
      CompositionLocalProvider(LocalSpeaker provides speaker) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {
                TopAppBar(
                    title = { ModelPicker(state, onSelectModel) },
                    navigationIcon = {
                        if (showMenuButton) {
                            IconButton(onClick = onMenu) {
                                Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu))
                            }
                        }
                    },
                    actions = {
                        if (state.messages.isEmpty()) {
                            // A new chat can be made temporary before the first message. The tooltip
                            // names the icon on long-press and hover.
                            val label = stringResource(R.string.temporary_chat)
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                tooltip = { PlainTooltip { Text(label) } },
                                state = rememberTooltipState(),
                            ) {
                            FilledTonalIconToggleButton(
                                checked = state.temporary,
                                onCheckedChange = onSetTemporary,
                                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                            ) {
                                Icon(painterResource(R.drawable.ic_history_toggle_off), label)
                            }
                            }
                        } else if (showNewChatButton) {
                            IconButton(onClick = onNewChat) {
                                Icon(painterResource(R.drawable.ic_edit_square), stringResource(R.string.new_chat))
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
                if (state.messages.isEmpty()) {
                    EmptyState(state.temporary, Modifier.weight(1f))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = with(density) { composerHeight.toDp() } + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (state.temporary) {
                            item(key = "temporary") { Box(ReadingWidth) { TemporaryNotice() } }
                        }
                        state.messages.forEachIndexed { i, message ->
                            val previous = state.messages.getOrNull(i - 1)
                            if (previous == null || message.createdAt - previous.createdAt > TIMESTAMP_GAP_MS) {
                                item(key = "t${message.id}") { Timestamp(message.createdAt) }
                            }
                            item(key = message.id) {
                                Box(ReadingWidth) {
                                    when (message.role) {
                                        Role.User -> UserMessage(message)
                                        Role.Assistant -> AssistantMessage(
                                            message,
                                            canRegenerate = i == state.messages.lastIndex && !state.isGenerating,
                                            onRegenerate = onRegenerate,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Jump back to the newest message, just above the composer.
            AnimatedVisibility(
                visible = !atBottom && state.messages.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { composerHeight.toDp() } + 8.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.scrollToEnd(animate = true) } },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_downward), stringResource(R.string.scroll_to_bottom))
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { composerHeight = it.height }
                    // Opaque, so scrolled messages never show through around the controls.
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                InputBar(
                    isGenerating = state.isGenerating,
                    onSend = onSend,
                    onStop = onStop,
                    modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = MaxContentWidth),
                )
                Text(
                    stringResource(R.string.disclaimer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
        }
      }
    }
}

/** Scrolls to the end of the last item: timestamps and notices are list items too, so this is not the last message's index. */
private suspend fun LazyListState.scrollToEnd(animate: Boolean) {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    if (animate) animateScrollToItem(last, Int.MAX_VALUE / 2) else scrollToItem(last, Int.MAX_VALUE / 2)
}

/** A new timestamp is shown above a message written this long after the one before it. */
private const val TIMESTAMP_GAP_MS = 30 * 60 * 1000L

/** A centered date and time above a conversation, like "Fri, Oct 30, 12:18 AM", in the phone's locale and clock format. */
@Composable
private fun Timestamp(millis: Long) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val text = remember(millis, locale) {
        val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        val clock = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
        val year = if (time.year != Year.now().value) "y" else ""
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEMMMd$year$clock")
        time.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Keeps lines readable on tablets and foldables; phones use the full width. */
internal val MaxContentWidth = 768.dp
private val ReadingWidth = Modifier.widthIn(max = MaxContentWidth).fillMaxWidth()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelPicker(state: ChatUiState, onSelectModel: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(state.modelName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Icon(
                painterResource(R.drawable.ic_keyboard_arrow_down),
                contentDescription = stringResource(R.string.choose_model),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            val models = state.availableModels
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                models.forEachIndexed { i, name ->
                    SelectableDropdownMenuItem(
                        selected = name == state.modelName,
                        onClick = {
                            onSelectModel(name)
                            open = false
                        },
                        text = { Text(name) },
                        shapes = MenuDefaults.itemShape(i, models.size),
                        selectedLeadingIcon = { Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun EmptyState(temporary: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(if (temporary) R.string.temporary_title else R.string.empty_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(if (temporary) R.string.temporary_subtitle else R.string.empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(96.dp))
    }
}

@Composable
private fun TemporaryNotice() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_history_toggle_off),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            stringResource(R.string.temporary_notice),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UserMessage(message: Message) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.widthIn(max = 320.dp).padding(start = 48.dp),
        ) {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AssistantMessage(message: Message, canRegenerate: Boolean, onRegenerate: () -> Unit) {
    AnimatedContent(
        targetState = message.text.isEmpty() && message.streaming,
        label = "thinking",
    ) { waiting ->
        if (waiting) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(40.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.thinking),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Text(message.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth())
                if (!message.streaming) {
                    ReplyActions(message, canRegenerate, onRegenerate)
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    isGenerating: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = rememberTextFieldState()
    val haptics = LocalHapticFeedback.current
    val hasText = text.text.isNotBlank()
    val attachLabel = stringResource(R.string.attach)

    // Attach sits in its own circle beside the pill, so the pill holds only what you type and the send button.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        // A medium (56dp) tonal icon button, as tall as the empty input pill.
        FilledTonalIconButton(
            onClick = { /* The attach menu (camera, photos, files, Kiwix, thinking) arrives in steps 5 and 7. */ },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
        ) {
            Icon(painterResource(R.drawable.ic_add), attachLabel)
        }
        Spacer(Modifier.size(8.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.weight(1f),
        ) {
        Row(
            Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            TextField(
                state = text,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.input_hint)) },
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Box(Modifier.padding(bottom = 4.dp, end = 4.dp)) {
                AnimatedContent(
                    targetState = when {
                        isGenerating -> TrailingAction.Stop
                        hasText -> TrailingAction.Send
                        else -> TrailingAction.Mic
                    },
                    label = "trailing",
                ) { action ->
                    when (action) {
                        TrailingAction.Mic -> FilledTonalIconButton(onClick = { /* Voice input arrives in step 7. */ }) {
                            Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.voice_input))
                        }
                        TrailingAction.Send -> FilledIconButton(onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onSend(text.text.toString())
                            text.clearText()
                        }) {
                            Icon(painterResource(R.drawable.ic_send), stringResource(R.string.send))
                        }
                        TrailingAction.Stop -> FilledIconButton(onClick = onStop) {
                            Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop))
                        }
                    }
                }
            }
        }
    }
}
}

private enum class TrailingAction { Mic, Send, Stop }
