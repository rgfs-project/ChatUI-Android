package com.rgfs.chatui.ui.chatlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.WideNavigationRailItem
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
 * The chat list shown in the navigation rail: search, New chat, Temporary chat, pinned chats,
 * folders, recent chats, and Settings. One scrolling list so long histories fit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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

    LazyColumn(
        modifier = modifier.width(320.dp).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "search") {
            TextField(
                value = query,
                onValueChange = actions::onQueryChange,
                placeholder = { Text(stringResource(R.string.search_chats)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { actions.onQueryChange("") }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
                        }
                    }
                } else null,
                singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (query.isNotBlank()) {
            searchResults(query, searchResults, currentChatId, actions)
            return@LazyColumn
        }

        item(key = "new") {
            WideNavigationRailItem(
                railExpanded = true,
                selected = currentChatId == null && !temporary,
                onClick = actions::onNewChat,
                icon = { Icon(painterResource(R.drawable.ic_edit_square), contentDescription = null) },
                label = { Text(stringResource(R.string.new_chat)) },
            )
        }
        item(key = "temporary") {
            WideNavigationRailItem(
                railExpanded = true,
                selected = temporary,
                onClick = actions::onTemporaryChat,
                icon = { Icon(painterResource(R.drawable.ic_history_toggle_off), contentDescription = null) },
                label = { Text(stringResource(R.string.temporary_chat)) },
            )
        }

        val pinned = chats.filter { it.pinned }
        if (pinned.isNotEmpty()) {
            sectionHeader("pinned", R.string.pinned)
            items(pinned, key = { "p${it.id}" }) { chat ->
                ChatRow(chat, selected = chat.id == currentChatId, actions = actions)
            }
        }

        sectionHeader("folders", R.string.folders) {
            IconButton(onClick = actions::onNewFolder) {
                Icon(painterResource(R.drawable.ic_create_new_folder), stringResource(R.string.new_folder))
            }
        }
        folders.forEach { folder ->
            val inFolder = chats.filter { it.folderId == folder.id && !it.pinned }
            val open = expandedFolders[folder.id] ?: false
            item(key = "f${folder.id}") {
                FolderRow(
                    folder = folder,
                    count = inFolder.size,
                    expanded = open,
                    onToggle = { expandedFolders[folder.id] = !open },
                    onMenu = { actions.onFolderMenu(folder) },
                )
            }
            if (open) {
                items(inFolder, key = { "fc${it.id}" }) { chat ->
                    ChatRow(chat, selected = chat.id == currentChatId, actions = actions, indent = true)
                }
            }
        }

        val recent = chats.filter { !it.pinned && it.folderId == null }
        if (recent.isNotEmpty()) {
            sectionHeader("recent", R.string.recent)
            items(recent, key = { "r${it.id}" }) { chat ->
                ChatRow(chat, selected = chat.id == currentChatId, actions = actions)
            }
        }

        item(key = "settings") {
            Column {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                WideNavigationRailItem(
                    railExpanded = true,
                    selected = false,
                    onClick = actions::onOpenSettings,
                    icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                    label = { Text(stringResource(R.string.settings)) },
                )
                Spacer(Modifier.size(16.dp))
            }
        }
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
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
    }
    items(results, key = { "s${it.chatId}" }) { hit ->
        ListRow(
            selected = hit.chatId == currentChatId,
            onClick = { actions.onOpenChat(hit.chatId) },
            onLongClick = null,
            icon = R.drawable.ic_chat_bubble,
        ) {
            Column {
                Text(hit.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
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

private fun LazyListScope.sectionHeader(key: String, label: Int, action: (@Composable () -> Unit)? = null) {
    item(key = "h$key") {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp).heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
    }
}

@Composable
private fun ChatRow(chat: ChatListItem, selected: Boolean, actions: ChatListActions, indent: Boolean = false) {
    ListRow(
        selected = selected,
        onClick = { actions.onOpenChat(chat.id) },
        onLongClick = { actions.onChatMenu(chat) },
        icon = null,
        indent = indent,
        trailing = {
            IconButton(onClick = { actions.onChatMenu(chat) }) {
                Icon(
                    painterResource(R.drawable.ic_more_vert),
                    stringResource(R.string.chat_options, chat.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun FolderRow(folder: FolderEntity, count: Int, expanded: Boolean, onToggle: () -> Unit, onMenu: () -> Unit) {
    ListRow(
        selected = false,
        onClick = onToggle,
        onLongClick = onMenu,
        icon = R.drawable.ic_folder,
        trailing = {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
 * navigation item (secondary container, fully rounded) when selected.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListRow(
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    icon: Int?,
    indent: Boolean = false,
    trailing: @Composable () -> Unit = {},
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
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(20.dp)) } },
        trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) { trailing() } },
        shapes = ListItemDefaults.shapes(shape = RoundedCornerShape(50)),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        modifier = Modifier.fillMaxWidth().padding(start = if (indent) 32.dp else 12.dp, end = 12.dp),
        content = content,
    )
}
