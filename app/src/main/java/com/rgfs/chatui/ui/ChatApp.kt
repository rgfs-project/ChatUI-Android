package com.rgfs.chatui.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.window.core.layout.WindowSizeClass
import com.rgfs.chatui.ChatApplication
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.ui.chat.ChatScreen
import com.rgfs.chatui.ui.chat.ChatViewModel
import com.rgfs.chatui.ui.chatlist.ChatList
import com.rgfs.chatui.ui.chatlist.ChatListActions
import com.rgfs.chatui.ui.chatlist.ChatListDialog
import com.rgfs.chatui.ui.chatlist.ChatListDialogActions
import com.rgfs.chatui.ui.chatlist.ChatListDialogHost
import com.rgfs.chatui.ui.settings.SettingsScreen
import com.rgfs.chatui.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch

private const val ROUTE_CHAT = "chat"
private const val ROUTE_SETTINGS = "settings"

val AppViewModelFactory = viewModelFactory {
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        ChatViewModel(app.chatRepository, app.llmEngine, app.modelStore, app.settingsRepository, app.ledger, app.compactor)
    }
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        SettingsViewModel(app.settingsRepository, app.chatRepository)
    }
}

@Composable
fun ChatApp() {
    val nav = rememberNavController()
    val chatViewModel: ChatViewModel = viewModel(factory = AppViewModelFactory)
    NavHost(navController = nav, startDestination = ROUTE_CHAT) {
        composable(ROUTE_CHAT) {
            ChatRoute(chatViewModel, onOpenSettings = { nav.navigate(ROUTE_SETTINGS) { launchSingleTop = true } })
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                viewModel = viewModel(factory = AppViewModelFactory),
                onBack = { nav.popBackStack() },
                onAllChatsDeleted = { chatViewModel.newChat() },
            )
        }
    }
}

/**
 * The chat screen with its chat list: a modal wide navigation rail on phones, and a permanent
 * expanded rail beside the chat on expanded widths (tablets, unfolded foldables).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatRoute(viewModel: ChatViewModel, onOpenSettings: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<ChatListDialog?>(null) }
    val pendingDialog: (ChatListDialog) -> Unit = { dialog = it }
    val scope = rememberCoroutineScope()

    val expanded = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val railState = rememberWideNavigationRailState()
    val closeRail: () -> Unit = { if (!expanded) scope.launch { railState.collapse() } }
    // .litertlm files have no MIME type of their own, so the picker shows all files.
    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importModel)
    }

    val listActions = remember(viewModel, expanded) {
        object : ChatListActions {
            override fun onQueryChange(query: String) { viewModel.searchQuery.value = query }
            override fun onNewChat() { viewModel.newChat(); closeRail() }
            override fun onOpenChat(id: Long) { viewModel.openChat(id); closeRail() }
            override fun onSetPinned(chat: ChatListItem, pinned: Boolean) { viewModel.setPinned(chat.id, pinned) }
            override fun onShowDialog(dialog: ChatListDialog) { pendingDialog(dialog) }
            override fun onOpenSettings() { closeRail(); onOpenSettings() }
        }
    }
    val dialogActions = remember(viewModel) {
        object : ChatListDialogActions {
            override fun renameChat(chatId: Long, title: String) { viewModel.renameChat(chatId, title) }
            override fun moveToFolder(chatId: Long, folderId: Long?) { viewModel.moveToFolder(chatId, folderId) }
            override fun deleteChat(chatId: Long) { viewModel.deleteChat(chatId) }
            override fun createFolder(name: String, moveChatId: Long?) { viewModel.createFolder(name, moveChatId) }
            override fun renameFolder(folderId: Long, name: String) { viewModel.renameFolder(folderId, name) }
            override fun deleteFolder(folderId: Long) { viewModel.deleteFolder(folderId) }
        }
    }

    val chatList: @Composable () -> Unit = {
        ChatList(
            chats = state.chats,
            folders = state.folders,
            currentChatId = state.currentChatId,
            searchResults = results,
            generatingChatId = state.generatingChatId,
            actions = listActions,
        )
    }
    val chat: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            ChatScreen(
                state = state,
                showMenuButton = !expanded,
                showNewChatButton = !expanded,
                onMenu = { scope.launch { railState.expand() } },
                onNewChat = viewModel::newChat,
                onSetTemporary = viewModel::setTemporary,
                onSelectModel = viewModel::selectModel,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onRegenerate = viewModel::regenerate,
                onAddModel = { pickModel.launch(arrayOf("*/*")) },
                onSetThinking = { viewModel.setThinking(it) },
                onDismissError = viewModel::dismissError,
                onCompact = viewModel::compactNow,
            )
        }
    }

    if (expanded) {
        val permanentState = rememberWideNavigationRailState(initialValue = WideNavigationRailValue.Expanded)
        Row(Modifier.fillMaxSize()) {
            WideNavigationRail(state = permanentState) { chatList() }
            chat(Modifier.weight(1f))
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            chat(Modifier.fillMaxSize())
            ModalWideNavigationRail(state = railState, hideOnCollapse = true) { chatList() }
        }
    }

    ChatListDialogHost(dialog = dialog, folders = state.folders, onShow = { dialog = it }, actions = dialogActions)
}
