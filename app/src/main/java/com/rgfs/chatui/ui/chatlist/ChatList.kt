package com.rgfs.chatui.ui.chatlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Button
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.SearchHit
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.ui.components.MenuAction
import java.time.Year
import java.time.format.DateTimeFormatter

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

/**
 * The chat list inside the navigation rail: a contained search bar, Settings, pinned chats,
 * folders and chats grouped by time, with New chat at the bottom. Temporary chat lives only in a
 * new chat's top bar. Icons, section
 * headers and chat titles share one leading edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val expandedFolders = remember { mutableStateMapOf<Long, Boolean>() }
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    fun isCollapsed(key: String) = collapsed[key] == true
    fun toggle(key: String) { collapsed[key] = !isCollapsed(key) }
    val groups = remember(chats) { groupByTime(chats.filter { !it.pinned && it.folderId == null }) }

    val search = rememberTextFieldState()
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.collect(actions::onQueryChange) }
    val query = search.text.toString()

    Column(modifier.width(320.dp).fillMaxHeight()) {
        // Search pill: search icon at the start, nothing at the end until there is text to clear.
        val keyboard = LocalSoftwareKeyboardController.current
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = androidx.compose.foundation.shape.CircleShape,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BasicTextField(
                    state = search,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { keyboard?.hide() },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                    decorator = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (search.text.isEmpty()) {
                                Text(stringResource(R.string.search_chats), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            field()
                        }
                    },
                )
                if (search.text.isNotEmpty()) {
                    RoundButton(R.drawable.ic_close, stringResource(R.string.clear_search)) {
                        search.clearText()
                        keyboard?.hide()
                    }
                }
            }
        }

        var onlyPinned by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !onlyPinned, onClick = { onlyPinned = false }, label = { Text(stringResource(R.string.filter_all)) })
            FilterChip(selected = onlyPinned, onClick = { onlyPinned = true }, label = { Text(stringResource(R.string.pinned)) })
        }

        // The list scrolls above a fixed footer, so no chat ever hides behind the bottom buttons.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            if (query.isNotBlank()) {
                searchResults(query, searchResults, currentChatId, actions)
                return@LazyColumn
            }

            if (onlyPinned) {
                items(chats.filter { it.pinned }, key = { "o${it.id}" }) { ChatRow(it, it.id == currentChatId, folders, actions, generating = it.id == generatingChatId) }
                return@LazyColumn
            }
            item(key = "files") {
                ListRow(selected = false, onClick = actions::onOpenFiles, icon = R.drawable.ic_folder_open) {
                    Text(stringResource(R.string.files))
                }
            }
            item(key = "memory") {
                ListRow(selected = false, onClick = actions::onOpenMemory, icon = R.drawable.ic_bookmark_add) {
                    Text(stringResource(R.string.memory))
                }
            }

            val pinned = chats.filter { it.pinned }
            if (pinned.isNotEmpty()) {
                sectionHeader("pinned", isCollapsed("pinned"), { toggle("pinned") }) { stringResource(R.string.pinned) }
                if (!isCollapsed("pinned")) {
                    items(pinned, key = { "p${it.id}" }) { ChatRow(it, it.id == currentChatId, folders, actions, generating = it.id == generatingChatId) }
                }
            }

            sectionHeader("folders", isCollapsed("folders"), { toggle("folders") }, action = {
                // Sized and colored to match the section label, not the rows; still a 48dp target.
                IconButton(onClick = { actions.onShowDialog(ChatListDialog.NewFolder()) }) {
                    Icon(
                        painterResource(R.drawable.ic_add),
                        stringResource(R.string.new_folder),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }) { stringResource(R.string.folders) }
            if (!isCollapsed("folders")) folders.forEach { folder ->
                val inFolder = chats.filter { it.folderId == folder.id && !it.pinned }
                val open = expandedFolders[folder.id] ?: inFolder.any { it.id == currentChatId }
                item(key = "f${folder.id}") {
                    FolderRow(folder, expanded = open, onToggle = { expandedFolders[folder.id] = !open }, actions = actions)
                }
                if (open) {
                    items(inFolder, key = { "fc${it.id}" }) { ChatRow(it, it.id == currentChatId, folders, actions, indent = true, generating = it.id == generatingChatId) }
                }
            }

            groups.forEach { (group, inGroup) ->
                val key = group.toString()
                sectionHeader(key, isCollapsed(key), { toggle(key) }) { group.label() }
                if (!isCollapsed(key)) {
                    items(inGroup, key = { "r${it.id}" }) { ChatRow(it, it.id == currentChatId, folders, actions, generating = it.id == generatingChatId) }
                }
            }
        }
        // Settings as a round button, and New chat as a wide pill, in reach of the thumb.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = RowInset + 4.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundButton(R.drawable.ic_settings, stringResource(R.string.settings), size = 56.dp, onClick = actions::onOpenSettings)
            Button(
                onClick = actions::onNewChat,
                modifier = Modifier.weight(1f).height(56.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.new_chat), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** A standard icon button, as in Material's top app bars. */
@Composable
private fun RoundButton(icon: Int, label: String, size: Dp = 48.dp, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        modifier = Modifier.size(size),
    ) {
        Icon(painterResource(icon), label)
    }
}

/** Space from the rail's edge to a row (12dp), and from a row's edge to its content (16dp). */
private val RowInset = 12.dp
private val ContentStart = 16.dp

/** One touch target tall: Android's 48dp minimum. */
private val RowHeight = 48.dp

/** Navigation drawer items are 56dp tall in Material 3. */
private val ItemHeight = 56.dp

@Composable
private fun TimeGroup.label(): String = when (this) {
    TimeGroup.Today -> stringResource(R.string.today)
    TimeGroup.Yesterday -> stringResource(R.string.yesterday)
    TimeGroup.Previous7Days -> stringResource(R.string.previous_7_days)
    TimeGroup.Previous30Days -> stringResource(R.string.previous_30_days)
    is TimeGroup.Month -> {
        val locale = LocalConfiguration.current.locales[0]
        val pattern = if (month.year == Year.now().value) "LLLL" else "LLLL yyyy"
        month.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
}

private fun LazyListScope.searchResults(
    query: String,
    results: List<SearchHit>,
    currentChatId: Long?,
    actions: ChatListActions,
) {
    if (results.isEmpty()) {
        item(key = "noresults") {
            Text(
                stringResource(R.string.no_results, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = RowInset + ContentStart, vertical = 16.dp),
            )
        }
    }
    items(results, key = { "s${it.chatId}" }) { hit ->
        ListRow(
            selected = hit.chatId == currentChatId,
            onClick = { actions.onOpenChat(hit.chatId) },
            height = null,
            supporting = hit.snippet?.let { snippet -> { Text(snippet, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        ) {
            Text(hit.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A section title. Tapping it folds the section away; the chevron shows which way. */
private fun LazyListScope.sectionHeader(
    key: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
    action: (@Composable () -> Unit)? = null,
    label: @Composable () -> String,
) {
    item(key = "h$key") {
        val rotation by animateFloatAsState(if (collapsed) -90f else 0f, label = "chevron")
        val text = label()
        val state = stringResource(if (collapsed) R.string.collapsed else R.string.expanded)
        Row(
            Modifier.fillMaxWidth().padding(start = RowInset, end = RowInset, top = 8.dp).heightIn(min = RowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .clickable(
                        onClickLabel = stringResource(if (collapsed) R.string.expand_section else R.string.collapse_section, text),
                    ) { onToggle() }
                    .semantics { stateDescription = state }
                    .padding(start = ContentStart, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (collapsed) Icon(
                    painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).size(18.dp).graphicsLayer { rotationZ = rotation },
                )
            }
            Spacer(Modifier.weight(1f))
            action?.invoke()
        }
    }
}

@Composable
private fun ChatRow(
    chat: ChatListItem,
    selected: Boolean,
    folders: List<FolderEntity>,
    actions: ChatListActions,
    indent: Boolean = false,
    generating: Boolean = false,
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box {
        ListRow(
            selected = selected,
            onClick = { actions.onOpenChat(chat.id) },
            onLongClick = { menu = true },
            indent = indent,
            interactionSource = interaction,
            // The options button shows on the open chat and on a hovered or focused row, so mouse
            // and keyboard users reach it; touch users can also long-press any row.
            trailing = if (selected || hovered || focused || menu) {
                {
                    IconButton(onClick = { menu = true }) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert),
                            stringResource(R.string.chat_options, chat.title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else if (generating) {
                { GeneratingDot() }
            } else null,
        ) {
            Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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

/** Marks a chat whose reply is still being written, while the user is elsewhere. */
@Composable
private fun GeneratingDot() {
    val label = stringResource(R.string.writing_reply)
    Box(
        Modifier
            .padding(end = ContentStart)
            .size(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun FolderRow(folder: FolderEntity, expanded: Boolean, onToggle: () -> Unit, actions: ChatListActions) {
    var menu by rememberSaveable { mutableStateOf(false) }
    Box {
        ListRow(
            selected = false,
            onClick = onToggle,
            onLongClick = { menu = true },
            trailing = {
                Icon(
                    painterResource(if (expanded) R.drawable.ic_keyboard_arrow_down else R.drawable.ic_keyboard_arrow_right),
                    contentDescription = stringResource(if (expanded) R.string.collapse_folder else R.string.expand_folder),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Centered where the 20dp ⋮ and + sit inside their 48dp buttons.
                    modifier = Modifier.padding(end = 14.dp).size(20.dp),
                )
            },
        ) {
            Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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

/**
 * A chat-list row: Material 3's selectable [ListItem] with its own selection colors, shapes and
 * 16sp label, plus long-press for the options menu. Rows sit on the rail's container, so only the
 * resting container is made transparent.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListRow(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    icon: Int? = null,
    indent: Boolean = false,
    height: androidx.compose.ui.unit.Dp? = ItemHeight,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    ListItem(
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick?.let {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                it()
            }
        },
        onLongClickLabel = onLongClick?.let { stringResource(R.string.more_options) },
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = supporting,
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
        interactionSource = interactionSource,
        contentPadding = PaddingValues(
            // Chats inside a folder are inset one step to show they belong to it.
            start = if (indent) ContentStart + 16.dp else ContentStart,
            end = if (trailing != null) 0.dp else ContentStart,
            top = 4.dp,
            bottom = 4.dp,
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = RowInset)
            .then(if (height != null) Modifier.heightIn(min = height) else Modifier),
        content = content,
    )
}
