package com.rgfs.chatui.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.rememberWideNavigationRailState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rgfs.chatui.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatApp(viewModel: ChatViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val railState = rememberWideNavigationRailState()
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
        ChatScreen(
            state = state,
            onMenu = { scope.launch { railState.expand() } },
            onNewChat = viewModel::newChat,
            onSelectModel = viewModel::selectModel,
            onSend = viewModel::send,
            onStop = viewModel::stop,
        )
        ModalWideNavigationRail(
            state = railState,
            hideOnCollapse = true,
        ) {
            Text(
                stringResource(R.string.chats),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp),
            )
            WideNavigationRailItem(
                railExpanded = true,
                selected = state.currentChatId == null,
                onClick = {
                    viewModel.newChat()
                    scope.launch { railState.collapse() }
                },
                icon = { Icon(painterResource(R.drawable.ic_edit_square), contentDescription = null) },
                label = { Text(stringResource(R.string.new_chat)) },
            )
            state.chats.forEach { chat ->
                WideNavigationRailItem(
                    railExpanded = true,
                    selected = state.currentChatId == chat.id,
                    onClick = {
                        viewModel.openChat(chat.id)
                        scope.launch { railState.collapse() }
                    },
                    icon = { Icon(painterResource(R.drawable.ic_chat_bubble), contentDescription = null) },
                    label = { Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    onSelectModel: (String) -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scope = rememberCoroutineScope()

    // Follow new text while the user is at the bottom.
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    val lastText = state.messages.lastOrNull()?.text
    LaunchedEffect(state.messages.size, lastText) {
        if (state.messages.isNotEmpty() && (atBottom || state.messages.last().text.isEmpty())) {
            listState.animateScrollToItem(state.messages.lastIndex, Int.MAX_VALUE / 2)
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {
                TopAppBar(
                    title = { ModelPicker(state, onSelectModel) },
                    navigationIcon = {
                        IconButton(onClick = onMenu) {
                            Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu))
                        }
                    },
                    actions = {
                        IconButton(onClick = onNewChat) {
                            Icon(painterResource(R.drawable.ic_edit_square), stringResource(R.string.new_chat))
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
                if (state.messages.isEmpty()) {
                    EmptyState(Modifier.weight(1f))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        // Room at the bottom so the last message can scroll above the floating input bar.
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(state.messages, key = { it.id }) { message ->
                            when (message.role) {
                                Role.User -> UserMessage(message)
                                Role.Assistant -> AssistantMessage(message)
                            }
                        }
                    }
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = !atBottom && state.messages.isNotEmpty(),
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.animateScrollToItem(state.messages.lastIndex, Int.MAX_VALUE / 2) } },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_downward), stringResource(R.string.scroll_to_bottom))
                    }
                }
                InputBar(
                    isGenerating = state.isGenerating,
                    onSend = onSend,
                    onStop = onStop,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}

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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.availableModels.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelectModel(name)
                        open = false
                    },
                    trailingIcon = if (name == state.modelName) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(R.string.empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(96.dp))
    }
}

@Composable
private fun UserMessage(message: Message) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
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
private fun AssistantMessage(message: Message) {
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
            Text(
                message.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth(),
            )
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

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 4.dp).heightIn(min = 56.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            IconButton(onClick = { /* Attachments arrive in step 6. */ }, modifier = Modifier.padding(bottom = 4.dp)) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.attach))
            }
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
                        TrailingAction.Mic -> IconButton(onClick = { /* Voice input arrives in step 6. */ }) {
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

private enum class TrailingAction { Mic, Send, Stop }
