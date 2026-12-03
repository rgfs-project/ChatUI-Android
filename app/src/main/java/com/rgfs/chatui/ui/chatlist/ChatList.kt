package com.rgfs.chatui.ui.chatlist

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import java.time.format.DateTimeFormatter
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.SearchHit

/** Everything the chat list can ask the app to do. */
interface ChatListActions {
    fun onQueryChange(query: String)
    fun onNewChat()
    fun onTemporaryChat()
    fun onOpenChat(id: Long)
    fun onChatMenu(chat: ChatListItem)
    fun onFolderMenu(folder: FolderEntity)
    fun onNewFolder()
    fun onOpenSettings()
}

/**
 * The chat list shown in the navigation rail. A fixed search field on top, one scrolling list
 * (New chat, Temporary chat, pinned chats, folders, chats grouped by time), and Settings fixed at
 * the bottom. Icons, section headers and chat titles all start on the same line ([ContentStart]).
 */
@Composable
fun ChatList(
    chats: List<ChatListItem>,
    folders: List<FolderEntity>,
    currentChatId: Long?,
    temporary: Boolean,
    query: String,
    searchResults: List<SearchHit>,
    actions: ChatListActions,
    modifier: Modifier = Modifier,
) {
    val expandedFolders = remember { mutableStateMapOf<Long, Boolean>() }
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    fun isCollapsed(key: String) = collapsed[key] == true
    fun toggle(key: String) { collapsed[key] = !isCollapsed(key) }
    val groups = remember(chats) { groupByTime(chats.filter { !it.pinned && it.folderId == null }) }

    var searching by rememberSaveable { mutableStateOf(false) }

    Column(modifier.width(320.dp).fillMaxHeight()) {
        if (searching || query.isNotEmpty()) {
            SearchField(query, actions::onQueryChange, onClose = {
                actions.onQueryChange("")
                searching = false
            })
        } else {
            Header(onSearch = { searching = true })
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            if (query.isNotBlank()) {
                searchResults(query, searchResults, currentChatId, actions)
                return@LazyColumn
            }

            item(key = "new") {
                ListRow(selected = currentChatId == null && !temporary, onClick = actions::onNewChat, icon = R.drawable.ic_edit_square, modifier = Modifier.height(RowHeight)) {
                    Text(stringResource(R.string.new_chat), style = MaterialTheme.typography.labelLarge)
                }
            }
            item(key = "temporary") {
                ListRow(selected = temporary, onClick = actions::onTemporaryChat, icon = R.drawable.ic_history_toggle_off, modifier = Modifier.height(RowHeight)) {
                    Text(stringResource(R.string.temporary_chat), style = MaterialTheme.typography.labelLarge)
                }
            }

            val pinned = chats.filter { it.pinned }
            if (pinned.isNotEmpty()) {
                sectionHeader("pinned", isCollapsed("pinned"), { toggle("pinned") }) { stringResource(R.string.pinned) }
                if (!isCollapsed("pinned")) {
                    items(pinned, key = { "p${it.id}" }) { ChatRow(it, it.id == currentChatId, actions) }
                }
            }

            sectionHeader("folders", isCollapsed("folders"), { toggle("folders") }, action = {
                IconButton(onClick = actions::onNewFolder) {
                    Icon(
                        painterResource(R.drawable.ic_add),
                        stringResource(R.string.new_folder),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }) { stringResource(R.string.folders) }
            if (!isCollapsed("folders")) folders.forEach { folder ->
                val inFolder = chats.filter { it.folderId == folder.id && !it.pinned }
                val open = expandedFolders[folder.id] ?: inFolder.any { it.id == currentChatId }
                item(key = "f${folder.id}") {
                    FolderRow(
                        folder = folder,
                        expanded = open,
                        onToggle = { expandedFolders[folder.id] = !open },
                        onMenu = { actions.onFolderMenu(folder) },
                    )
                }
                if (open) {
                    items(inFolder, key = { "fc${it.id}" }) { ChatRow(it, it.id == currentChatId, actions, indent = true) }
                }
            }

            groups.forEach { (group, inGroup) ->
                val key = group.toString()
                sectionHeader(key, isCollapsed(key), { toggle(key) }) { group.label() }
                if (!isCollapsed(key)) {
                    items(inGroup, key = { "r${it.id}" }) { ChatRow(it, it.id == currentChatId, actions) }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ListRow(
            selected = false,
            onClick = actions::onOpenSettings,
            icon = R.drawable.ic_settings,
            modifier = Modifier.padding(vertical = 8.dp).height(RowHeight),
        ) {
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Left edge shared by the title, row icons, section headers and chat titles. */
private val RowInset = 12.dp
private val ContentStart = 12.dp

/** Every row is one touch target tall (Android's 48dp minimum). */
private val RowHeight = 48.dp

@Composable
private fun Header(onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = RowInset + ContentStart, end = RowInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSearch) {
            Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search_chats))
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search_chats)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = RowInset).focusRequester(focus),
    )
}

@Composable
private fun TimeGroup.label(): String = when (this) {
    TimeGroup.Today -> stringResource(R.string.today)
    TimeGroup.Yesterday -> stringResource(R.string.yesterday)
    TimeGroup.Previous7Days -> stringResource(R.string.previous_7_days)
    TimeGroup.Previous30Days -> stringResource(R.string.previous_30_days)
    is TimeGroup.Month -> {
        val locale = LocalConfiguration.current.locales[0]
        val pattern = if (month.year == java.time.Year.now().value) "LLLL" else "LLLL yyyy"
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
            icon = R.drawable.ic_chat_bubble,
        ) {
            Column {
                Text(hit.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                hit.snippet?.let {
                    Text(
                        it,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * A section title. Tapping it folds the section away; the chevron shows which way.
 */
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
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = RowInset, end = RowInset, top = 12.dp)
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .clickable(onClickLabel = stringResource(if (collapsed) R.string.expand_section else R.string.collapse_section, text)) { onToggle() }
                    .padding(start = ContentStart, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp).size(18.dp).graphicsLayer { rotationZ = rotation },
                )
            }
            Spacer(Modifier.weight(1f))
            action?.invoke()
        }
    }
}

@Composable
private fun ChatRow(chat: ChatListItem, selected: Boolean, actions: ChatListActions, indent: Boolean = false) {
    ListRow(
        selected = selected,
        onClick = { actions.onOpenChat(chat.id) },
        modifier = Modifier.height(RowHeight),
        onLongClick = { actions.onChatMenu(chat) },
        indent = indent,
        // The options button shows on the open chat only, to keep the list calm; long-press works on every row.
        trailing = if (selected) {
            {
                IconButton(onClick = { actions.onChatMenu(chat) }) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.chat_options, chat.title))
                }
            }
        } else null,
    ) {
        Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FolderRow(folder: FolderEntity, expanded: Boolean, onToggle: () -> Unit, onMenu: () -> Unit) {
    ListRow(
        selected = false,
        onClick = onToggle,
        onLongClick = onMenu,
        icon = R.drawable.ic_folder,
        modifier = Modifier.height(RowHeight),
        trailing = {
            IconButton(onClick = onToggle) {
                Icon(
                    painterResource(if (expanded) R.drawable.ic_keyboard_arrow_down else R.drawable.ic_keyboard_arrow_right),
                    contentDescription = stringResource(if (expanded) R.string.collapse_folder else R.string.expand_folder),
                )
            }
        },
    ) {
        Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * A chat-list row: Material 3's selectable [ListItem] with long-press for actions, styled like a
 * navigation drawer item (fully rounded, secondary container when selected).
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
    trailing: (@Composable () -> Unit)? = null,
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
        trailingContent = trailing?.let { { Row(verticalAlignment = Alignment.CenterVertically) { it() } } },
        shapes = ListItemDefaults.shapes(shape = CircleShape),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            leadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            trailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        contentPadding = PaddingValues(
            // Chats inside a folder line up with the folder's name.
            start = if (indent) ContentStart + 24.dp + 16.dp else ContentStart,
            end = if (trailing != null) 0.dp else ContentStart,
        ),
        modifier = modifier.fillMaxWidth().padding(horizontal = RowInset),
        content = content,
    )
}
