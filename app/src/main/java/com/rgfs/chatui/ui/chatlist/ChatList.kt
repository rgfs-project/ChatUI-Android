package com.rgfs.chatui.ui.chatlist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.SearchHit
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.ui.components.MenuAction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Everything the chat list can ask the app to do. */
interface ChatListActions {
    fun onQueryChange(query: String)
    fun onNewChat()
    fun onOpenChat(id: Long)
    fun onSetPinned(chat: ChatListItem, pinned: Boolean)
    /** Rename, move, delete and new-folder dialogs. */
    fun onShowDialog(dialog: ChatListDialog)
    fun onOpenSettings()
    fun onOpenFiles() {}
    fun onOpenMemory() {}
}

private enum class Tab(val label: Int) { Recent(R.string.recent), Pinned(R.string.pinned), Folders(R.string.folders) }

/**
 * The chat list: the app's name with Search and Settings, three tabs (Recent, Pinned, Folders),
 * one tinted card per chat, and New chat at the bottom. Everything starts on one 16dp edge.
 */
@Composable
fun ChatList(
    chats: List<ChatListItem>,
    folders: List<FolderEntity>,
    currentChatId: Long?,
    searchResults: List<SearchHit>,
    actions: ChatListActions,
    /** The chat whose reply is being written, marked with a dot. */
    generatingChatId: Long? = null,
    modifier: Modifier = Modifier,
) {
    val search = rememberTextFieldState()
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.collect(actions::onQueryChange) }
    val query = search.text.toString()
    var searching by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.Recent) }
    val expandedFolders = remember { mutableStateMapOf<Long, Boolean>() }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().height(64.dp).padding(start = Edge, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (searching) {
                        SearchField(search, Modifier.weight(1f))
                        PlainIconButton(R.drawable.ic_close, stringResource(R.string.clear_search)) {
                            search.clearText()
                            searching = false
                        }
                    } else {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        PlainIconButton(R.drawable.ic_search, stringResource(R.string.search_chats)) { searching = true }
                        PlainIconButton(R.drawable.ic_settings, stringResource(R.string.settings), onClick = actions::onOpenSettings)
                    }
                }

                if (!searching) Tabs(tab) { tab = it }

                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = Edge, end = Edge, top = 8.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        query.isNotBlank() -> searchResults(query, searchResults, actions)
                        searching -> Unit
                        tab == Tab.Recent -> chatCards(chats.filter { it.folderId == null || it.pinned }, folders, actions, generatingChatId, R.string.no_chats)
                        tab == Tab.Pinned -> chatCards(chats.filter { it.pinned }, folders, actions, generatingChatId, R.string.no_pinned)
                        else -> folderCards(chats, folders, expandedFolders, actions, generatingChatId)
                    }
                }
            }

            Button(
                onClick = actions::onNewChat,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp).height(56.dp),
                shape = CircleShape,
                contentPadding = PaddingValues(start = 20.dp, end = 24.dp),
            ) {
                Icon(painterResource(R.drawable.ic_edit_square), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.new_chat), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The left edge every line of the list starts on. */
private val Edge = 16.dp

/** Card fills, in turn: the scheme's containers, so the list is colorful but stays in the theme. */
@Composable
private fun cardColors(index: Int): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    // In dark themes the tertiary container is too bright beside the others; use a grey instead.
    val dark = c.surface.luminance() < 0.5f
    return when (index % 4) {
        0 -> c.primaryContainer to c.onPrimaryContainer
        1 -> if (dark) c.surfaceContainerHighest to c.onSurface else c.tertiaryContainer to c.onTertiaryContainer
        2 -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.surfaceContainerHigh to c.onSurface
    }
}

@Composable
private fun SearchField(state: androidx.compose.foundation.text.input.TextFieldState, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Focus alone doesn't always raise the keyboard, so ask for it too once the field is laid out.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focus.requestFocus()
        keyboard?.show()
    }
    BasicTextField(
        state = state,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { keyboard?.hide() },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.focusRequester(focus),
        decorator = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) {
                    Text(stringResource(R.string.search_chats), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                field()
            }
        },
    )
}

/** A plain 48dp icon button, as in Material's top app bars. */
@Composable
private fun PlainIconButton(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
        Icon(painterResource(icon), label)
    }
}

/** Recent, Pinned and Folders: a 36dp pill marks the one shown, each a full 48dp target. */
@Composable
private fun Tabs(selected: Tab, onSelect: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEach { tab ->
            val on = tab == selected
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .selectable(selected = on, onClick = { onSelect(tab) }, role = Role.Tab, indication = null, interactionSource = null),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(tab.label),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.empty(text: Int) {
    item(key = "empty") {
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

private fun LazyListScope.chatCards(
    chats: List<ChatListItem>,
    folders: List<FolderEntity>,
    actions: ChatListActions,
    generatingChatId: Long?,
    emptyText: Int,
    keyPrefix: String = "c",
) {
    if (chats.isEmpty()) empty(emptyText)
    itemsIndexed(chats, key = { _, chat -> "$keyPrefix${chat.id}" }) { i, chat ->
        ChatCard(chat, i, folders, actions, generating = chat.id == generatingChatId)
    }
}

private fun LazyListScope.folderCards(
    chats: List<ChatListItem>,
    folders: List<FolderEntity>,
    expanded: MutableMap<Long, Boolean>,
    actions: ChatListActions,
    generatingChatId: Long?,
) {
    if (folders.isEmpty()) empty(R.string.no_folders)
    folders.forEachIndexed { i, folder ->
        val inFolder = chats.filter { it.folderId == folder.id }
        val open = expanded[folder.id] == true
        item(key = "f${folder.id}") {
            FolderCard(folder, inFolder.size, i, open, onToggle = { expanded[folder.id] = !open }, actions = actions)
        }
        if (open) chatCards(inFolder, folders, actions, generatingChatId, R.string.no_chats, keyPrefix = "f${folder.id}c")
    }
    item(key = "newFolder") {
        TextButton(onClick = { actions.onShowDialog(ChatListDialog.NewFolder()) }, modifier = Modifier.padding(top = 4.dp)) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.new_folder))
        }
    }
}

private fun LazyListScope.searchResults(query: String, results: List<SearchHit>, actions: ChatListActions) {
    if (results.isEmpty()) {
        item(key = "noresults") {
            Text(
                stringResource(R.string.no_results, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
    itemsIndexed(results, key = { _, hit -> "s${hit.chatId}" }) { i, hit ->
        Card(i, onClick = { actions.onOpenChat(hit.chatId) }, title = hit.title, meta = hit.snippet)
    }
}

/** "11:35" today, "Yesterday", then the date. */
@Composable
private fun whenLabel(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val locale = LocalConfiguration.current.locales[0]
    return when (day.toLocalDate()) {
        today -> day.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
}

@Composable
private fun ChatCard(chat: ChatListItem, index: Int, folders: List<FolderEntity>, actions: ChatListActions, generating: Boolean) {
    var menu by rememberSaveable { mutableStateOf(false) }
    Box {
        Card(
            index,
            onClick = { actions.onOpenChat(chat.id) },
            onLongClick = { menu = true },
            title = chat.title,
            meta = whenLabel(chat.updatedAt),
            trailing = when {
                generating -> { { GeneratingDot() } }
                chat.pinned -> { { Icon(painterResource(R.drawable.ic_push_pin), stringResource(R.string.pinned), modifier = Modifier.size(18.dp)) } }
                else -> null
            },
        )
        ActionMenu(
            expanded = menu,
            onDismiss = { menu = false },
            groups = listOf(
                listOf(
                    MenuAction(stringResource(if (chat.pinned) R.string.unpin else R.string.pin), R.drawable.ic_push_pin) {
                        actions.onSetPinned(chat, !chat.pinned)
                    },
                    MenuAction(stringResource(R.string.rename), R.drawable.ic_edit) {
                        actions.onShowDialog(ChatListDialog.RenameChat(chat))
                    },
                    MenuAction(stringResource(R.string.move_to_folder), R.drawable.ic_drive_file_move) {
                        actions.onShowDialog(
                            if (folders.isEmpty()) ChatListDialog.NewFolder(moveChat = chat) else ChatListDialog.MoveChat(chat),
                        )
                    },
                ),
                listOf(
                    MenuAction(stringResource(R.string.delete), R.drawable.ic_delete, destructive = true) {
                        actions.onShowDialog(ChatListDialog.DeleteChat(chat))
                    },
                ),
            ),
        )
    }
}

@Composable
private fun FolderCard(folder: FolderEntity, count: Int, index: Int, open: Boolean, onToggle: () -> Unit, actions: ChatListActions) {
    var menu by rememberSaveable { mutableStateOf(false) }
    Box {
        Card(
            index,
            onClick = onToggle,
            onLongClick = { menu = true },
            title = folder.name,
            meta = count.toString(),
            leading = R.drawable.ic_folder_open,
            trailing = {
                Icon(
                    painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = stringResource(if (open) R.string.collapse_folder else R.string.expand_folder),
                    modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
                )
            },
        )
        ActionMenu(
            expanded = menu,
            onDismiss = { menu = false },
            groups = listOf(
                listOf(
                    MenuAction(stringResource(R.string.rename), R.drawable.ic_edit) {
                        actions.onShowDialog(ChatListDialog.RenameFolder(folder))
                    },
                ),
                listOf(
                    MenuAction(stringResource(R.string.delete_folder), R.drawable.ic_delete, destructive = true) {
                        actions.onShowDialog(ChatListDialog.DeleteFolder(folder))
                    },
                ),
            ),
        )
    }
}

/** One tinted card: an 80dp-tall, 28dp-round row with a title and one line under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Card(
    index: Int,
    onClick: () -> Unit,
    title: String,
    meta: String?,
    onLongClick: (() -> Unit)? = null,
    leading: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val (container, content) = cardColors(index)
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(container)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        it()
                    }
                },
                onLongClickLabel = onLongClick?.let { stringResource(R.string.more_options) },
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            if (leading != null) Icon(painterResource(leading), contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta != null) {
                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            trailing?.invoke()
        }
    }
}

/** Marks a chat whose reply is still being written, while the user is elsewhere. */
@Composable
private fun GeneratingDot() {
    val label = stringResource(R.string.writing_reply)
    Box(
        Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(LocalContentColor.current)
            .semantics { contentDescription = label },
    )
}
