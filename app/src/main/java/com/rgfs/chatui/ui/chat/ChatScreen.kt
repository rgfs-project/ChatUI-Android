package com.rgfs.chatui.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.InputChip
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
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.rgfs.chatui.ui.markdown.rememberStreamFade
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.SuggestionChip
import com.rgfs.chatui.ui.components.MenuAction
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.data.Source
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.ui.markdown.MarkdownText
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import com.rgfs.chatui.llm.ModelStore
import com.rgfs.chatui.llm.RoutingEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.EngineState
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
    onSelectModel: (LocalModel) -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit = {},
    onEdit: (messageId: Long, text: String) -> Unit = { _, _ -> },
    onAddModel: () -> Unit = {},
    onSetThinking: (Boolean) -> Unit = {},
    onDismissError: () -> Unit = {},
    onCompact: () -> Unit = {},
    onSetLibrary: (Boolean) -> Unit = {},
    onAddLibrary: () -> Unit = {},
    onOpenSource: (Source) -> Unit = {},
    onRemember: () -> Unit = {},
    onDismissSuggestion: () -> Unit = {},
    onCamera: () -> Unit = {},
    onPhotos: () -> Unit = {},
    onFiles: () -> Unit = {},
    onRemovePending: (Long) -> Unit = {},
    onShowError: (String) -> Unit = {},
    onSetWeb: (Boolean) -> Unit = {},
    /** Writes down recorded speech with the loaded model, on phones without a speech recognizer. */
    onTranscribe: suspend (ByteArray) -> String = { throw UnsupportedOperationException() },
) {
    val transcriber = if (state.supportsAudio) onTranscribe else null
    val listState = rememberLazyListState()
    var showContext by remember { mutableStateOf(false) }
    val speaker = rememberSpeaker()
    var voiceMode by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scope = rememberCoroutineScope()

    // Follow a reply as it streams. Each new piece makes the list taller before it can scroll, so
    // "is the list at the bottom" turns false mid-reply; following stops only when the user drags
    // away, and starts again when they come back to the bottom or send a message.
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            when (it) {
                is DragInteraction.Start -> follow = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> if (!listState.canScrollForward) follow = true
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.collect { if (!it && !listState.isScrollInProgress) follow = true }
    }
    // Text, thinking, sources and tool activity all make the last reply taller.
    val lastMessage = state.messages.lastOrNull()
    val lastFromUser = state.messages.lastOrNull()?.role == Role.User
    LaunchedEffect(state.messages.size) {
        if (lastFromUser) follow = true
        if (state.messages.isNotEmpty() && follow) listState.scrollToEnd(animate = true)
    }
    LaunchedEffect(lastMessage) {
        // Pinned without animation: a new animation per piece would cancel the last and stutter.
        if (state.messages.isNotEmpty() && follow && !listState.isScrollInProgress) listState.scrollToEnd(animate = false)
    }

    // The newest exchange starts at the top of the screen: the last message is at least tall
    // enough to fill the screen below the user's message, so the end of the list is that message
    // at the top with the reply growing inside the space under it. The reply's own height never
    // goes into the sum, so a new line of text changes nothing until the reply outgrows the
    // screen; from then on following the end keeps the newest text in view.
    // Each message's natural height as last laid out, kept while it's scrolled out of view.
    val heights = remember { mutableStateMapOf<Long, Int>() }
    /** The offer to remember something, which can sit between the user's message and the reply. */
    var suggestionHeight by remember { mutableIntStateOf(0) }
    val messages by rememberUpdatedState(state.messages)
    val suggestionFor by rememberUpdatedState(state.memorySuggestion?.messageId)
    val lastMinHeight by remember {
        derivedStateOf {
            val list = messages
            val from = list.indexOfLast { it.role == Role.User }
            if (from < 0) {
                0
            } else {
                val info = listState.layoutInfo
                val above = list.subList(from, list.size - 1)
                val suggestion = if (above.any { it.id == suggestionFor }) suggestionHeight + info.mainAxisItemSpacing else 0
                val content = above.sumOf { heights[it.key] ?: 0 } + info.mainAxisItemSpacing * above.size + suggestion
                val available = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
                (available - content).coerceAtLeast(0)
            }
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
                CenterAlignedTopAppBar(
                    title = { ModelPicker(state, onSelectModel, onAddModel) },
                    navigationIcon = {
                        if (showMenuButton) {
                            // A raised round button, so it reads as a control over the conversation.
                            FloatingControl(CircleShape, Modifier.padding(start = 12.dp)) {
                                IconButton(onClick = onMenu) {
                                    Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu))
                                }
                            }
                        }
                    },
                    actions = {
                      // The chat's actions share one raised pill.
                      FloatingControl(CircleShape, Modifier.padding(end = 12.dp)) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.messages.isEmpty()) {
                            // A new chat can be made temporary before the first message. The tooltip
                            // names the icon on long-press and hover.
                            val label = stringResource(R.string.temporary_chat)
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                tooltip = { PlainTooltip { Text(label) } },
                                state = rememberTooltipState(),
                            ) {
                            // Standard when off; filled when on, so a temporary chat is unmistakable.
                            FilledIconToggleButton(
                                checked = state.temporary,
                                onCheckedChange = onSetTemporary,
                                colors = IconButtonDefaults.filledIconToggleButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            ) {
                                Icon(painterResource(R.drawable.ic_history_toggle_off), label)
                            }
                            }
                        } else {
                            ContextMeterButton(state) { showContext = true }
                            if (showNewChatButton) {
                                IconButton(onClick = onNewChat) {
                                    Icon(painterResource(R.drawable.ic_edit_square), stringResource(R.string.new_chat))
                                }
                            }
                        }
                      }
                      }
                    },
                    scrollBehavior = scrollBehavior,
                )
                state.importProgress?.let { ImportProgress(it) }
                if (state.messages.isEmpty()) {
                    EmptyState(state, onAddModel, Modifier.weight(1f))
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
                            item(key = message.key) {
                                // New messages fade in; nothing slides, so following isn't disturbed.
                                Box(
                                    ReadingWidth
                                        .animateItem(fadeInSpec = tween(300), placementSpec = null, fadeOutSpec = null)
                                        .then(if (i == state.messages.lastIndex) Modifier.heightIn(min = with(density) { lastMinHeight.toDp() }) else Modifier),
                                ) {
                                  Box(Modifier.fillMaxWidth().onSizeChanged { heights[message.key] = it.height }) {
                                    when (message.role) {
                                        Role.User -> UserMessage(message, canEdit = state.canEdit(message), onEdit = { onEdit(message.id, it) })
                                        Role.Assistant -> AssistantMessage(
                                            message,
                                            canRegenerate = i == state.messages.lastIndex && !state.isGenerating,
                                            onRegenerate = onRegenerate,
                                            onOpenSource = onOpenSource,
                                        )
                                    }
                                  }
                                }
                            }
                            if (message.id == state.memorySuggestion?.messageId) {
                                item(key = "remember${message.id}") {
                                    Box(ReadingWidth.onSizeChanged { suggestionHeight = it.height }) {
                                        RememberSuggestion(state.memorySuggestion.text, onRemember, onDismissSuggestion)
                                    }
                                }
                            }
                            if (message.id == state.summarizedUpTo && i < state.messages.lastIndex) {
                                item(key = "summarized") { Box(ReadingWidth) { SummarizedDivider { showContext = true } } }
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
                    onClick = {
                        follow = true
                        scope.launch { listState.scrollToEnd(animate = true) }
                    },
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
                state.error?.let { ErrorCard(it, onDismissError, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = MaxContentWidth)) }
                InputBar(
                    isGenerating = state.isGenerating,
                    canSend = state.canSend,
                    thinking = if (state.supportsThinking) state.thinking else null,
                    onSetThinking = onSetThinking,
                    library = if (state.hasLibrary) state.useLibrary else null,
                    onSetLibrary = onSetLibrary,
                    onAddLibrary = onAddLibrary,
                    onSend = onSend,
                    onStop = onStop,
                    supportsImages = state.supportsImages,
                    pending = state.pending,
                    attaching = state.attaching,
                    onRemovePending = onRemovePending,
                    onCamera = onCamera,
                    onPhotos = onPhotos,
                    onFiles = onFiles,
                    onShowError = onShowError,
                    web = if (state.online) state.webSearch else null,
                    onSetWeb = onSetWeb,
                    onVoiceMode = { voiceMode = true },
                    transcriber = transcriber,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp).widthIn(max = MaxContentWidth),
                )
            }
        }
      }
    }
    if (showContext) {
        ContextSheet(state, onCompact = onCompact, onDismiss = { showContext = false })
    }
    if (voiceMode) {
        CompositionLocalProvider(LocalSpeaker provides speaker) {
            VoiceMode(
                messages = state.messages,
                isGenerating = state.isGenerating,
                canSend = state.canSend,
                onSend = onSend,
                onStop = onStop,
                onClose = { voiceMode = false },
                transcriber = transcriber,
            )
        }
    }
}

/** Scrolls to the end of the last item: timestamps and notices are list items too, so this is not the last message's index. */
private suspend fun LazyListState.scrollToEnd(animate: Boolean) {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    if (animate) animateScrollToItem(last, Int.MAX_VALUE / 2) else scrollToItem(last, Int.MAX_VALUE / 2)
}

/** The blank space after the last reply that lets the newest exchange start at the top. */

/** Keeps lines readable on tablets and foldables; phones use the full width. */
internal val MaxContentWidth = 768.dp
private val ReadingWidth = Modifier.widthIn(max = MaxContentWidth).fillMaxWidth()

/**
 * The model's name in the top bar, with its state below it while it loads or if it failed. The menu
 * lists the model files on the phone and adds new ones.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelPicker(state: ChatUiState, onSelectModel: (LocalModel) -> Unit, onAddModel: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = state.model
    Box {
        TextButton(onClick = { open = true }) {
            Column {
                Text(
                    current?.name ?: stringResource(R.string.no_model),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (state.engine) {
                    is EngineState.Loading -> Text(
                        stringResource(R.string.loading_model),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    is EngineState.Failed -> Text(
                        stringResource(R.string.model_failed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Unit
                }
            }
            Icon(
                painterResource(R.drawable.ic_arrow_drop_down),
                contentDescription = stringResource(R.string.choose_model),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            val models = state.models
            val groups = if (models.isEmpty()) 1 else 2
            if (models.isNotEmpty()) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups)) {
                    models.forEachIndexed { i, model ->
                        val ready = (state.engine as? EngineState.Ready)?.takeIf { it.model.path == model.path }
                        SelectableDropdownMenuItem(
                            selected = model.path == current?.path,
                            onClick = {
                                onSelectModel(model)
                                open = false
                            },
                            text = { Text(model.name) },
                            supportingText = {
                                if (!model.isFile) {
                                    // Online models: no file, and they run elsewhere.
                                    Text(stringResource(if (model.path.startsWith(RoutingEngine.CLAUDE)) R.string.online_claude else R.string.online_server))
                                } else {
                                    val size = ModelStore.gigabytes(model.sizeBytes)
                                    Text(if (ready != null) stringResource(R.string.running_on, size, ready.backend.name.uppercase()) else size)
                                }
                            },
                            shapes = MenuDefaults.itemShape(i, models.size),
                            selectedLeadingIcon = { Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            }
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groups - 1, groups)) {
                DropdownMenuItem(
                    onClick = {
                        open = false
                        onAddModel()
                    },
                    text = { Text(stringResource(R.string.add_model)) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    enabled = state.importProgress == null,
                )
            }
        }
    }
}

/** Copying a picked model file can take a minute: show how far it is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportProgress(progress: Float) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.widthIn(max = MaxContentWidth).fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.importing_model, (progress * 100).toInt()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Something went wrong (a model failed to load, a copy failed): say what, until dismissed. */
@Composable
private fun ErrorCard(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            IconButton(onClick = onDismiss) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.dismiss))
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun EmptyState(state: ChatUiState, onAddModel: () -> Unit, modifier: Modifier = Modifier) {
    val noModel = state.engine == EngineState.NoModel
    val (title, subtitle) = when {
        noModel && state.models.isEmpty() -> R.string.no_model_title to R.string.no_model_subtitle
        noModel -> R.string.no_model to R.string.pick_model_subtitle
        state.temporary -> R.string.temporary_title to R.string.temporary_subtitle
        else -> R.string.empty_title to null
    }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The app's mark above the greeting; its bubble fills about half of the 108dp canvas.
        Icon(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(112.dp),
        )
        Text(
            stringResource(title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 480.dp),
        )
        }
        if (noModel && state.models.isEmpty()) {
            Spacer(Modifier.size(24.dp))
            Button(onClick = onAddModel, enabled = state.importProgress == null) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.add_model))
            }
        }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AssistantMessage(message: Message, canRegenerate: Boolean, onRegenerate: () -> Unit, onOpenSource: (Source) -> Unit) {
    // Each streamed chunk shows dim and brightens; text already there when this appears shows at once.
    val fade = rememberStreamFade(message.text)
    Column(Modifier.fillMaxWidth()) {
        if (message.thought != null) ThoughtSection(message)
        if (message.activity.isNotEmpty()) ActivityRows(message.activity)
        AnimatedContent(
            targetState = message.text.isEmpty() && message.streaming && message.thought == null,
            label = "waiting",
        ) { waiting ->
            if (waiting) {
                // A small loader where the reply will start, until its first words arrive.
                val thinking = stringResource(R.string.thinking)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = thinking }) {
                    LoadingIndicator(Modifier.size(32.dp))
                    if (message.searching) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(R.string.searching_library),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    if (message.text.isNotEmpty()) {
                        MarkdownText(
                            message.text,
                            modifier = Modifier.fillMaxWidth(),
                            onCitation = { n -> message.sources.getOrNull(n - 1)?.let(onOpenSource) },
                            fade = fade,
                        )
                    }
                    if (message.attachments.isNotEmpty()) {
                        MessageAttachments(message.attachments, alignEnd = false, modifier = Modifier.padding(top = 12.dp))
                    }
                    if (message.sources.isNotEmpty() && message.text.isNotEmpty()) {
                        SourceChips(message.sources, onOpenSource)
                    }
                    // The actions' row is there from the first words, empty while the reply streams,
                    // so the buttons fading in at the end move nothing on screen.
                    Box(Modifier.heightIn(min = ReplyActionsHeight)) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !message.streaming,
                            enter = androidx.compose.animation.fadeIn(tween(250)),
                            exit = androidx.compose.animation.fadeOut(tween(0)),
                        ) {
                            ReplyActions(message, canRegenerate, onRegenerate)
                        }
                    }
                }
            }
        }
    }
}

/** An icon button's touch target: the height of the row of actions under a reply. */
private val ReplyActionsHeight = 48.dp

/** Offers to remember something the user said about themselves. Nothing is saved without a tap. */
@Composable
private fun RememberSuggestion(text: String, onRemember: () -> Unit, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        SuggestionChip(
            onClick = onRemember,
            label = { Text(stringResource(R.string.remember_suggestion, text), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            icon = { Icon(painterResource(R.drawable.ic_bookmark_add), contentDescription = null, modifier = Modifier.size(SuggestionChipDefaults.IconSize)) },
            modifier = Modifier.weight(1f, fill = false),
        )
        IconButton(onClick = onDismiss) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.dismiss), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** What the model did with tools before answering, one quiet line each. */
@Composable
private fun ActivityRows(activity: List<String>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        activity.forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 24.dp)) {
                Icon(
                    painterResource(if (line.startsWith("Searched") || line.startsWith("Read")) R.drawable.ic_travel_explore else R.drawable.ic_build),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(line, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The library articles a reply was given, numbered as the reply cites them. Tap to read one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceChips(sources: List<Source>, onOpen: (Source) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sources.forEachIndexed { i, source ->
            AssistChip(
                onClick = { onOpen(source) },
                label = {
                    Text(
                        stringResource(R.string.source_label, i + 1, source.title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    val icon = if (source.isWeb) R.drawable.ic_travel_explore else R.drawable.ic_menu_book
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                },
                modifier = Modifier.widthIn(max = 280.dp),
            )
        }
    }
}

/**
 * The model's reasoning, collapsed under "Thinking…" while it thinks and "Thought for 4s" after.
 * Tap to read it; it is shown, saved and searched, but never sent back to the model.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThoughtSection(message: Message) {
    var expanded by rememberSaveable(message.key) { mutableStateOf(false) }
    val thinking = message.streaming && message.thoughtMillis == null
    val rotation by animateFloatAsState(if (expanded) 0f else -90f, label = "chevron")
    val label = if (thinking) {
        stringResource(R.string.thinking)
    } else {
        stringResource(R.string.thought_for, formatDuration(message.thoughtMillis ?: 0))
    }
    val state = stringResource(if (expanded) R.string.hide_thinking else R.string.show_thinking)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier
                .offset(x = (-12).dp)
                .clip(CircleShape)
                .clickable(onClickLabel = state) { expanded = !expanded }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (thinking) {
                LoadingIndicator(Modifier.size(24.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                painterResource(R.drawable.ic_keyboard_arrow_down),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(20.dp).graphicsLayer { rotationZ = rotation },
            )
        }
        AnimatedVisibility(visible = expanded) {
            val line = MaterialTheme.colorScheme.outlineVariant
            Text(
                message.thought.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height)) }
                    .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** "4s", "1m 12s". */
private fun formatDuration(millis: Long): String {
    val seconds = ((millis + 500) / 1000).coerceAtLeast(1)
    return if (seconds < 60) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s"
}

@Composable
private fun InputBar(
    isGenerating: Boolean,
    canSend: Boolean,
    /** The Think toggle's state, or null when the model can't reason. */
    thinking: Boolean?,
    onSetThinking: (Boolean) -> Unit,
    /** Searching the offline library: on, off, or null when there's no library. */
    library: Boolean?,
    onSetLibrary: (Boolean) -> Unit,
    onAddLibrary: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    supportsImages: Boolean = false,
    pending: List<AttachmentEntity> = emptyList(),
    attaching: Boolean = false,
    onRemovePending: (Long) -> Unit = {},
    onCamera: () -> Unit = {},
    onPhotos: () -> Unit = {},
    onFiles: () -> Unit = {},
    onShowError: (String) -> Unit = {},
    /** Searching the web: on, off, or null while online features are off. */
    web: Boolean? = null,
    onSetWeb: (Boolean) -> Unit = {},
    /** Opens hands-free voice mode; shown in place of Send while there's nothing typed. */
    onVoiceMode: (() -> Unit)? = null,
    transcriber: (suspend (ByteArray) -> String)? = null,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val text = rememberTextFieldState()
    val haptics = LocalHapticFeedback.current
    val hasText = text.text.isNotBlank() || pending.isNotEmpty()
    val (voice, startVoice) = rememberVoiceInput(
        onResult = { heard ->
            val before = text.text.toString()
            text.setTextAndPlaceCursorAtEnd(if (before.isBlank()) heard else before.trimEnd() + " " + heard)
        },
        onError = onShowError,
        transcriber = transcriber,
    )
    val attachLabel = stringResource(R.string.attach)

    // One pill, as in most chat apps: + on the left, the text, then the mic and a round Send
    // (Stop while a reply is written). Tools that are on sit above the text as small chips.
    // A tonal container, Material's way to set a surface apart, rather than an outline.
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(32.dp),
        shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            if (pending.isNotEmpty() || attaching) PendingAttachments(pending, attaching, onRemovePending)
            if (voice.listening) {
                ListeningPanel(voice.level, voice.partial, onCancel = { voice.cancel() }, onDone = { voice.stop() })
                return@Column
            }
            if (web == true || library == true || thinking == true) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (web == true) ToolChip(R.string.web, R.drawable.ic_travel_explore) { onSetWeb(false) }
                    if (library == true) ToolChip(R.string.library, R.drawable.ic_menu_book) { onSetLibrary(false) }
                    if (thinking == true) ToolChip(R.string.think, R.drawable.ic_psychology) { onSetThinking(false) }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                // Everything on one centre line: +, the text, the mic and Send.
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    RoundIcon(R.drawable.ic_add, attachLabel) { menuOpen = true }
                    if (menuOpen) {
                        AttachSheet(
                            supportsImages = supportsImages,
                            library = library,
                            thinking = thinking,
                            onCamera = onCamera,
                            onPhotos = onPhotos,
                            onFiles = onFiles,
                            onSetLibrary = onSetLibrary,
                            onAddLibrary = onAddLibrary,
                            onSetThinking = onSetThinking,
                            onDismiss = { menuOpen = false },
                            web = web,
                            onSetWeb = onSetWeb,
                        )
                    }
                }
                TextField(
                    state = text,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.input_hint), maxLines = 1) },
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 16.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                if (!isGenerating) {
                    RoundIcon(R.drawable.ic_mic, stringResource(R.string.voice_input), onClick = startVoice)
                    Spacer(Modifier.width(4.dp))
                }
                AnimatedContent(targetState = isGenerating, label = "send") { generating ->
                    if (generating) {
                        FilledTonalIconButton(onClick = onStop, modifier = Modifier.size(SendSize)) {
                            Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop))
                        }
                    } else if (!hasText && onVoiceMode != null) {
                        FilledTonalIconButton(onClick = onVoiceMode, enabled = canSend, modifier = Modifier.size(SendSize)) {
                            Icon(painterResource(R.drawable.ic_graphic_eq), stringResource(R.string.voice_mode))
                        }
                    } else {
                        FilledTonalIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onSend(text.text.toString())
                                text.clearText()
                            },
                            // Off with nothing to send, without a model, while another chat's reply
                            // is being written, or while a file is copied in.
                            enabled = hasText && canSend && !attaching,
                            modifier = Modifier.size(SendSize),
                        ) {
                            Icon(painterResource(R.drawable.ic_arrow_forward), stringResource(R.string.send))
                        }
                    }
                }
            }
        }
    }
}

/** A control raised over the conversation: surface container high with a soft shadow. */
@Composable
private fun FloatingControl(shape: androidx.compose.ui.graphics.Shape, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = shape, shadowElevation = 2.dp, modifier = modifier, content = content)
}

/** A standard icon button in the composer: Send is its only filled action. */
@Composable
private fun RoundIcon(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        modifier = Modifier.size(SendSize),
    ) {
        Icon(painterResource(icon), label)
    }
}

/** A tool that's on, such as Web: tap it to turn it off. */
@Composable
private fun ToolChip(label: Int, icon: Int, onClick: () -> Unit) {
    val name = stringResource(label)
    InputChip(
        selected = true,
        onClick = onClick,
        label = { Text(name) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) },
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_attachment, name), modifier = Modifier.size(InputChipDefaults.IconSize)) },
        border = null,
        shape = CircleShape,
    )
}

/** The filled Send and Stop button: a large circle, the composer's main action. */
private val SendSize = 48.dp
