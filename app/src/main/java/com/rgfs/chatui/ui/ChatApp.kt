package com.rgfs.chatui.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.ui.library.ArticleScreen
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
import com.rgfs.chatui.ui.files.FilesScreen
import com.rgfs.chatui.ui.files.FilesViewModel
import com.rgfs.chatui.ui.online.CatalogScreen
import com.rgfs.chatui.ui.online.DownloadsViewModel
import com.rgfs.chatui.ui.online.GetModelsScreen
import com.rgfs.chatui.ui.settings.BenchmarkScreen
import com.rgfs.chatui.ui.settings.BenchmarkViewModel
import com.rgfs.chatui.ui.settings.MemoryScreen
import com.rgfs.chatui.ui.settings.SettingsScreen
import com.rgfs.chatui.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch

private const val ROUTE_CHAT = "chat"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_MEMORY = "memory"
private const val ROUTE_BENCHMARK = "benchmark"
private const val ROUTE_GET_MODELS = "get_models"
private const val ROUTE_CATALOG = "catalog"
private const val ROUTE_FILES = "files"
private const val ROUTE_ARTICLE = "article/{zimId}?path={path}&title={title}"

private fun articleRoute(zimId: Long, path: String, title: String) =
    "article/$zimId?path=${Uri.encode(path)}&title=${Uri.encode(title)}"

val AppViewModelFactory = viewModelFactory {
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        ChatViewModel(app.chatRepository, app.llmEngine, app.modelStore, app.settingsRepository, app.ledger, app.compactor, app.offlineLibrary, app.memory, app.attachments, app.webSearch)
    }
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        FilesViewModel(app.attachments)
    }
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        DownloadsViewModel(
            app.downloads, app.kiwixCatalog, app.modelStore.models, app.offlineLibrary.files, app.settingsRepository.settings,
            modelDir = { app.modelStore.downloadDir },
            libraryDir = { app.getExternalFilesDir("libraries")?.apply { mkdirs() } },
        )
    }
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        BenchmarkViewModel(app.llmEngine, app.benchmark, app.benchmarkStore)
    }
    initializer {
        val app = this[APPLICATION_KEY] as ChatApplication
        SettingsViewModel(app.settingsRepository, app.chatRepository, app.offlineLibrary, app.memory, app.secrets, app.onlineModels.serverError)
    }
}

@Composable
fun ChatApp() {
    val nav = rememberNavController()
    val chatViewModel: ChatViewModel = viewModel(factory = AppViewModelFactory)
    val context = LocalContext.current
    val app = context.applicationContext as ChatApplication
    val openArticle: (Long, String, String) -> Unit = { id, path, title -> nav.navigate(articleRoute(id, path, title)) }
    NavHost(navController = nav, startDestination = ROUTE_CHAT) {
        composable(ROUTE_CHAT) {
            ChatRoute(
                chatViewModel,
                onOpenSettings = { nav.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
                onOpenFiles = { nav.navigate(ROUTE_FILES) { launchSingleTop = true } },
                onOpenMemory = { nav.navigate(ROUTE_MEMORY) { launchSingleTop = true } },
                onOpenSource = { source ->
                    if (source.isWeb) {
                        // Web pages open in the browser the user chose.
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.path))) }
                    } else {
                        openArticle(source.zimId, source.path, source.title)
                    }
                },
            )
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                viewModel = viewModel(factory = AppViewModelFactory),
                onBack = { nav.popBackStack() },
                onAllChatsDeleted = { chatViewModel.newChat() },
                onOpenArticle = openArticle,
                onOpenMemory = { nav.navigate(ROUTE_MEMORY) },
                onOpenFiles = { nav.navigate(ROUTE_FILES) },
                onOpenBenchmark = { nav.navigate(ROUTE_BENCHMARK) },
                onOpenModels = { nav.navigate(ROUTE_GET_MODELS) },
                onOpenCatalog = { nav.navigate(ROUTE_CATALOG) },
            )
        }
        composable(ROUTE_FILES) {
            FilesScreen(
                viewModel = viewModel(factory = AppViewModelFactory),
                onBack = { nav.popBackStack() },
                onOpenChat = { id ->
                    chatViewModel.openChat(id)
                    nav.popBackStack(ROUTE_CHAT, inclusive = false)
                },
            )
        }
        composable(ROUTE_GET_MODELS) {
            GetModelsScreen(viewModel = viewModel(factory = AppViewModelFactory), onBack = { nav.popBackStack() })
        }
        composable(ROUTE_CATALOG) {
            CatalogScreen(viewModel = viewModel(factory = AppViewModelFactory), onBack = { nav.popBackStack() })
        }
        composable(ROUTE_BENCHMARK) {
            BenchmarkScreen(viewModel = viewModel(factory = AppViewModelFactory), onBack = { nav.popBackStack() })
        }
        composable(ROUTE_MEMORY) {
            MemoryScreen(viewModel = viewModel(factory = AppViewModelFactory), onBack = { nav.popBackStack() })
        }
        composable(
            ROUTE_ARTICLE,
            arguments = listOf(
                navArgument("zimId") { type = NavType.LongType },
                navArgument("path") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val args = entry.arguments
            ArticleScreen(
                library = app.offlineLibrary,
                zimId = args?.getLong("zimId") ?: 0,
                path = args?.getString("path").orEmpty(),
                title = args?.getString("title").orEmpty(),
                onBack = { nav.popBackStack() },
            )
        }
    }
}

/**
 * The chat screen with its chat list: a full page over the chat on phones, and a permanent
 * column beside the chat on expanded widths (tablets, unfolded foldables).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatRoute(
    viewModel: ChatViewModel,
    onOpenSettings: () -> Unit,
    onOpenSource: (Source) -> Unit,
    onOpenFiles: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<ChatListDialog?>(null) }
    val pendingDialog: (ChatListDialog) -> Unit = { dialog = it }
    val scope = rememberCoroutineScope()

    val expanded = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    var listOpen by rememberSaveable { mutableStateOf(false) }
    val closeRail: () -> Unit = { listOpen = false }
    // .litertlm files have no MIME type of their own, so the picker shows all files.
    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importModel)
    }
    val pickLibrary = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.addLibrary(it) }
    }
    // The system photo picker: no storage permission needed.
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
        if (uris.isNotEmpty()) viewModel.attach(uris)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.attach(uris)
    }
    // The camera app takes the photo; the app never asks for the camera permission.
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        bitmap?.let(viewModel::attachPhoto)
    }

    val listActions = remember(viewModel, expanded) {
        object : ChatListActions {
            override fun onQueryChange(query: String) { viewModel.searchQuery.value = query }
            override fun onNewChat() { viewModel.newChat(); closeRail() }
            override fun onOpenChat(id: Long) { viewModel.openChat(id); closeRail() }
            override fun onSetPinned(chat: ChatListItem, pinned: Boolean) { viewModel.setPinned(chat.id, pinned) }
            override fun onShowDialog(dialog: ChatListDialog) { pendingDialog(dialog) }
            override fun onOpenSettings() { closeRail(); onOpenSettings() }
            override fun onOpenFiles() { closeRail(); onOpenFiles() }
            override fun onOpenMemory() { closeRail(); onOpenMemory() }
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
                onMenu = { listOpen = true },
                onNewChat = viewModel::newChat,
                onSetTemporary = viewModel::setTemporary,
                onSelectModel = viewModel::selectModel,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onRegenerate = viewModel::regenerate,
                onEdit = viewModel::edit,
                onAddModel = { launchOrSay({ pickModel.launch(arrayOf("*/*")) }, viewModel::showError) },
                onSetThinking = { viewModel.setThinking(it) },
                onDismissError = viewModel::dismissError,
                onCompact = viewModel::compactNow,
                onSetLibrary = { viewModel.setUseLibrary(it) },
                onAddLibrary = { launchOrSay({ pickLibrary.launch(arrayOf("*/*")) }, viewModel::showError) },
                onOpenSource = onOpenSource,
                onRemember = viewModel::rememberSuggestion,
                onDismissSuggestion = viewModel::dismissSuggestion,
                onCamera = {
                    launchOrSay({ takePhoto.launch(null) }, viewModel::showError, "There's no camera app on this phone.")
                },
                onPhotos = { launchOrSay({ pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, viewModel::showError) },
                onFiles = { launchOrSay({ pickFiles.launch(arrayOf("text/*", "image/*", "application/json", "application/xml", "application/octet-stream")) }, viewModel::showError) },
                onRemovePending = viewModel::removePending,
                onShowError = viewModel::showError,
                onSetWeb = { viewModel.setWebSearch(it) },
            )
        }
    }

    if (expanded) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(360.dp).fillMaxHeight().statusBarsPadding()) { chatList() }
            chat(Modifier.weight(1f))
        }
    } else {
        // On phones the list is a full page over the chat; Back returns to the chat.
        Box(Modifier.fillMaxSize()) {
            chat(Modifier.fillMaxSize())
            AnimatedVisibility(
                visible = listOpen,
                enter = slideInHorizontally { -it } + fadeIn(),
                exit = slideOutHorizontally { -it } + fadeOut(),
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).statusBarsPadding()) { chatList() }
            }
            BackHandler(enabled = listOpen) { listOpen = false }
        }
    }

    ChatListDialogHost(dialog = dialog, folders = state.folders, onShow = { dialog = it }, actions = dialogActions)
}

/** Photos per message, as many as the model takes. */
private const val MAX_PHOTOS = 4

/**
 * Opens another app (a file picker, the camera, a share sheet). A phone without one, or one that
 * refuses, gets [missing] or the reason instead of a crash.
 */
internal fun launchOrSay(open: () -> Unit, say: (String) -> Unit, missing: String = "There's no app on this phone that can do that.") {
    try {
        open()
    } catch (_: android.content.ActivityNotFoundException) {
        say(missing)
    } catch (e: RuntimeException) {
        say("Couldn't open it: ${e.message ?: e.javaClass.simpleName}")
    }
}
