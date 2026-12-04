package com.rgfs.chatui.ui.settings

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.TopAppBar
import com.rgfs.chatui.ui.components.SearchPill
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.SnackbarHost
import com.rgfs.chatui.ui.components.rememberMessageSnackbar
import com.rgfs.chatui.util.Failures
import com.rgfs.chatui.ui.launchOrSay
import com.rgfs.chatui.memory.Memory
import com.rgfs.chatui.data.MemoryEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import java.text.NumberFormat
import com.rgfs.chatui.ui.components.MenuAction
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.llm.ModelStore
import com.rgfs.chatui.kiwix.OfflineLibrary
import com.rgfs.chatui.data.ZimEntity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ListItemShapes
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.Settings
import com.rgfs.chatui.data.SettingsRepository
import com.rgfs.chatui.data.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import com.rgfs.chatui.online.InMemorySecrets
import com.rgfs.chatui.online.Secrets
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val chatRepository: ChatRepository,
    private val library: OfflineLibrary,
    private val memory: Memory,
    private val secrets: Secrets = InMemorySecrets(),
    /** Why the server's models aren't listed, or null. */
    val serverError: StateFlow<String?> = MutableStateFlow(null),
) : ViewModel() {
    val hasClaudeKey: StateFlow<Boolean> = secrets.saved.map { Secrets.CLAUDE_API_KEY in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Secrets.CLAUDE_API_KEY in secrets.saved.value)
    fun setOnline(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setOnline(enabled) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setWifiOnly(enabled) }
    fun setServerUrl(url: String?) = viewModelScope.launch(failed) { settingsRepository.setServerUrl(url) }
    fun saveClaudeKey(key: String) = viewModelScope.launch(Dispatchers.IO + failed) { secrets.put(Secrets.CLAUDE_API_KEY, key) }
    fun removeClaudeKey() = viewModelScope.launch(Dispatchers.IO + failed) { secrets.remove(Secrets.CLAUDE_API_KEY) }

    val memories: StateFlow<List<MemoryEntity>> = memory.memories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun setUseMemory(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setUseMemory(enabled) }
    fun addMemory(text: String) = viewModelScope.launch(failed) { memory.remember(text) }
    fun updateMemory(id: Long, text: String) = viewModelScope.launch(failed) { memory.update(id, text) }
    fun forget(id: Long) = viewModelScope.launch(failed) { memory.forget(id) }
    fun forgetAll() = viewModelScope.launch(failed) { memory.forgetAll() }

    val settings: StateFlow<Settings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())
    val libraries: StateFlow<List<ZimEntity>> = library.files
    val libraryAvailable: Boolean get() = library.available

    /** Something that went wrong in Settings, shown once, or null. */
    val error = MutableStateFlow<String?>(null)
    private val failed = Failures.handler { error.value = it }

    /** A message about a library that couldn't be added, or null. */
    val libraryError = MutableStateFlow<String?>(null)
    val addingLibrary = MutableStateFlow(false)
    val copyingLibrary: StateFlow<Float?> = library.copying

    fun addLibrary(uri: Uri) = viewModelScope.launch(failed) {
        libraryError.value = null
        addingLibrary.value = true
        try {
            library.add(uri)
            settingsRepository.setUseLibrary(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            libraryError.value = e.message ?: "Couldn't add the library."
        } finally {
            addingLibrary.value = false
        }
    }

    fun removeLibrary(file: ZimEntity) = viewModelScope.launch(failed) { library.remove(file) }
    fun setLibraryEnabled(file: ZimEntity, enabled: Boolean) = viewModelScope.launch(failed) { library.setEnabled(file, enabled) }

    /** Opens a library at its main page. */
    fun openLibrary(file: ZimEntity, open: (Long, String, String) -> Unit) = viewModelScope.launch(failed) {
        library.mainPage(file.id)?.let { open(file.id, it, file.title) }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch(failed) { settingsRepository.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setDynamicColor(enabled) }
    fun setUseGpu(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setUseGpu(enabled) }
    fun setUseTools(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setUseTools(enabled) }
    fun setContextTokens(tokens: Int) = viewModelScope.launch(failed) { settingsRepository.setContextTokens(tokens) }
    fun setAutoCompact(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setAutoCompact(enabled) }
    fun setRecentExchanges(count: Int) = viewModelScope.launch(failed) { settingsRepository.setRecentExchanges(count) }
    fun deleteAllChats() = viewModelScope.launch(failed) { chatRepository.deleteAllChats() }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onAllChatsDeleted: () -> Unit,
    onOpenArticle: (Long, String, String) -> Unit = { _, _, _ -> },
    onOpenMemory: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onOpenBenchmark: () -> Unit = {},
    onOpenModels: () -> Unit = {},
    onOpenCatalog: () -> Unit = {},
) {
    val hasClaudeKey by viewModel.hasClaudeKey.collectAsStateWithLifecycle()
    val serverError by viewModel.serverError.collectAsStateWithLifecycle()
    var editClaude by remember { mutableStateOf(false) }
    var editServer by remember { mutableStateOf(false) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val libraries by viewModel.libraries.collectAsStateWithLifecycle()
    val libraryError by viewModel.libraryError.collectAsStateWithLifecycle()
    val addingLibrary by viewModel.addingLibrary.collectAsStateWithLifecycle()
    val copying by viewModel.copyingLibrary.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<ZimEntity?>(null) }
    // ZIM files have no registered MIME type, so the picker shows all files.
    val pickLibrary = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::addLibrary)
    }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    val errorMessage by viewModel.error.collectAsStateWithLifecycle()
    val snackbar = rememberMessageSnackbar(errorMessage) { viewModel.error.value = null }
    LaunchedEffect(libraryError) {
        libraryError?.let {
            viewModel.error.value = it
            viewModel.libraryError.value = null
        }
    }
    val listState = rememberLazyListState()
    val search = rememberTextFieldState()
    val query = search.text.toString().trim()
    Scaffold(
        containerColor = settingsPageColor(),
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.fillMaxSize(),
        topBar = {
            // The large title is part of the page; once it scrolls away, the bar names the page.
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
            SettingsBackBar(stringResource(R.string.settings), showTitle = scrolled, onBack = onBack)
        },
    ) { padding ->
        CompositionLocalProvider(LocalSettingsQuery provides query) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            pageHeader(R.string.settings, R.string.settings_subtitle)
            item(key = "search") { SearchPill(search, stringResource(R.string.search_settings), Modifier.padding(bottom = 12.dp)) }

            val onlineTitle = context.getString(R.string.use_online)
            if (query.isEmpty() || onlineTitle.contains(query, ignoreCase = true)) {
                item(key = "online") {
                    HighlightSwitch(onlineTitle, stringResource(R.string.use_online_summary), settings.online) { viewModel.setOnline(it) }
                }
            }

            group("yourData", R.string.settings_your_data) {
                SettingRow(stringResource(R.string.memory), R.drawable.ic_bookmark_add, value = stringResource(R.string.memory_summary), onClick = onOpenMemory)
                SettingRow(stringResource(R.string.files), R.drawable.ic_folder_open, value = stringResource(R.string.files_summary), onClick = onOpenFiles)
                SettingRow(
                    stringResource(R.string.delete_all_chats),
                    R.drawable.ic_delete_forever,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { confirmDeleteAll = true },
                )
            }

            group("model", R.string.settings_models) {
                SwitchRow(stringResource(R.string.use_gpu), R.drawable.ic_memory, settings.useGpu, { viewModel.setUseGpu(it) }, value = stringResource(R.string.use_gpu_summary))
                SwitchRow(stringResource(R.string.use_tools), R.drawable.ic_build, settings.useTools, { viewModel.setUseTools(it) }, value = stringResource(R.string.use_tools_summary))
                SettingRow(stringResource(R.string.benchmark), R.drawable.ic_speed, value = stringResource(R.string.benchmark_summary), onClick = onOpenBenchmark)
            }

            group("library", R.string.settings_library) {
                libraries.forEach { file ->
                    LibraryRow(
                        file = file,
                        onOpen = { viewModel.openLibrary(file, onOpenArticle) },
                        onEnabledChange = { viewModel.setLibraryEnabled(file, it) },
                        onRemove = { removing = file },
                    )
                }
                SettingRow(
                    title = stringResource(if (addingLibrary) R.string.adding_library else R.string.add_zim),
                    icon = R.drawable.ic_add,
                    value = when {
                        !viewModel.libraryAvailable -> stringResource(R.string.library_unavailable)
                        copying != null -> stringResource(R.string.copying_library, (copying!! * 100).toInt())
                        else -> null
                    },
                    enabled = viewModel.libraryAvailable && !addingLibrary,
                    onClick = { launchOrSay({ pickLibrary.launch(arrayOf("*/*")) }, { viewModel.error.value = it }) },
                ) {
                    if (addingLibrary) {
                        copying?.let { CircularProgressIndicator(progress = { it }, modifier = Modifier.size(24.dp)) }
                            ?: LoadingIndicator(Modifier.size(24.dp))
                    }
                }
            }

            group("appearance", R.string.settings_appearance) {
                ChoiceRow(
                    title = stringResource(R.string.theme),
                    icon = R.drawable.ic_dark_mode,
                    value = settings.themeMode,
                    options = ThemeMode.entries,
                    label = {
                        stringResource(
                            when (it) {
                                ThemeMode.System -> R.string.theme_system
                                ThemeMode.Light -> R.string.theme_light
                                ThemeMode.Dark -> R.string.theme_dark
                            },
                        )
                    },
                    onSelect = { viewModel.setThemeMode(it) },
                )
                val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                SwitchRow(
                    stringResource(R.string.dynamic_color),
                    R.drawable.ic_palette,
                    settings.dynamicColor && supported,
                    { viewModel.setDynamicColor(it) },
                    enabled = supported,
                    value = stringResource(R.string.dynamic_color_summary),
                )
            }

            group("longChats", R.string.settings_long_chats) {
                ChoiceRow(
                    title = stringResource(R.string.context_size),
                    icon = R.drawable.ic_data_usage,
                    value = settings.contextTokens,
                    options = Settings.CONTEXT_SIZES,
                    label = { stringResource(R.string.context_size_value, it / 1024) },
                    onSelect = { viewModel.setContextTokens(it) },
                )
                SwitchRow(stringResource(R.string.auto_summarize), R.drawable.ic_compress, settings.autoCompact, { viewModel.setAutoCompact(it) })
                ChoiceRow(
                    title = stringResource(R.string.recent_kept),
                    icon = R.drawable.ic_notes,
                    value = settings.recentExchanges,
                    options = Settings.RECENT_EXCHANGES,
                    label = { stringResource(R.string.recent_kept_value, it) },
                    onSelect = { viewModel.setRecentExchanges(it) },
                )
            }

            onlineSection(
                OnlineState(settings.online, hasClaudeKey, settings.serverUrl, serverError, settings.wifiOnly),
                OnlineActions(
                    setOnline = { viewModel.setOnline(it) },
                    editClaude = { editClaude = true },
                    editServer = { editServer = true },
                    openModels = onOpenModels,
                    openLibraries = onOpenCatalog,
                    setWifiOnly = { viewModel.setWifiOnly(it) },
                ),
            )

            group("about", R.string.settings_about) {
                SettingRow(stringResource(R.string.version_label), R.drawable.ic_info, value = version)
            }
        }
        }
    }

    if (editClaude) {
        ClaudeKeyDialog(hasClaudeKey, onSave = { viewModel.saveClaudeKey(it) }, onRemove = { viewModel.removeClaudeKey() }, onDismiss = { editClaude = false })
    }
    if (editServer) {
        ServerDialog(settings.serverUrl, onSave = { viewModel.setServerUrl(it) }, onDismiss = { editServer = false })
    }

    removing?.let { file ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.remove_library_title, file.title)) },
            text = { Text(stringResource(R.string.remove_library_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeLibrary(file)
                    removing = null
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            icon = { Icon(painterResource(R.drawable.ic_delete_forever), contentDescription = null) },
            title = { Text(stringResource(R.string.delete_all_chats_title)) },
            text = { Text(stringResource(R.string.delete_all_chats_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllChats()
                        confirmDeleteAll = false
                        onAllChatsDeleted()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.delete_all)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** A ZIM file: its title and size, a switch for searching it, and ⋮ to open or remove it. */
private fun SettingsGroupScope.LibraryRow(file: ZimEntity, onOpen: () -> Unit, onEnabledChange: (Boolean) -> Unit, onRemove: () -> Unit) = row(file.title) { shapes ->
    var menu by remember { mutableStateOf(false) }
    val on = file.enabled && file.hasFullText
    SettingItem(
        shapes = shapes,
        title = file.title,
        icon = R.drawable.ic_menu_book,
        value = if (file.hasFullText) ModelStore.gigabytes(file.sizeBytes) else stringResource(R.string.zim_no_index),
        enabled = file.hasFullText,
        checked = on,
        onCheckedChange = onEnabledChange,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingSwitch(on, file.hasFullText)
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more_options))
                }
                ActionMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    groups = listOf(
                        listOf(MenuAction(stringResource(R.string.open_library), R.drawable.ic_menu_book, onClick = onOpen)),
                        listOf(MenuAction(stringResource(R.string.remove), R.drawable.ic_delete, destructive = true, onClick = onRemove)),
                    ),
                )
            }
        }
    }
}

/**
 * The phone's own Settings top bar: a round back button and a large title on the left that
 * shrinks into the bar as the page scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val page = settingsPageColor()
    LargeTopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            BackButton(onBack)
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = page, scrolledContainerColor = page),
    )
}

/** The round tonal back button at the top of every Settings page. */
@Composable
internal fun BackButton(onBack: () -> Unit) {
    FilledTonalIconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, end = 8.dp)) {
        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
    }
}

/** A page's top bar when the large title is in the page itself: the back button, and the title once scrolled. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsBackBar(title: String, showTitle: Boolean, onBack: () -> Unit) {
    val page = settingsPageColor()
    TopAppBar(
        title = {
            AnimatedVisibility(showTitle, enter = fadeIn(), exit = fadeOut()) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = { BackButton(onBack) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = page, scrolledContainerColor = page),
    )
}

/** Segmented groups sit on a container so they read as one group; the chosen theme uses the secondary container. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun segmentColors() = ListItemDefaults.colors(
    containerColor = settingsCardColor(),
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
)

internal fun LazyListScope.section(title: Int) {
    item(key = "section$title") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
        )
    }
}
