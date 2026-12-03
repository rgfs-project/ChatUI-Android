package com.rgfs.chatui.ui.settings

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
    var removing by remember { mutableStateOf<ZimEntity?>(null) }
    // ZIM files have no registered MIME type, so the picker shows all files.
    val pickLibrary = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::addLibrary)
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    val errorMessage by viewModel.error.collectAsStateWithLifecycle()
    val snackbar = rememberMessageSnackbar(errorMessage) { viewModel.error.value = null }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            section(R.string.settings_appearance)
            val modes = ThemeMode.entries
            modes.forEachIndexed { i, mode ->
                item(key = "theme$mode") {
                    SegmentedListItem(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        shapes = ListItemDefaults.segmentedShapes(index = i, count = modes.size + 1),
                        colors = segmentColors(),
                        leadingContent = { RadioButton(selected = settings.themeMode == mode, onClick = null) },
                    ) {
                        Text(
                            stringResource(
                                when (mode) {
                                    ThemeMode.System -> R.string.theme_system
                                    ThemeMode.Light -> R.string.theme_light
                                    ThemeMode.Dark -> R.string.theme_dark
                                },
                            ),
                        )
                    }
                }
            }
            item(key = "dynamic") {
                val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                SegmentedListItem(
                    checked = settings.dynamicColor && supported,
                    onCheckedChange = { viewModel.setDynamicColor(it) },
                    enabled = supported,
                    shapes = ListItemDefaults.segmentedShapes(index = modes.size, count = modes.size + 1),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_palette), contentDescription = null) },
                    supportingContent = {
                        Text(stringResource(if (supported) R.string.dynamic_color_summary else R.string.dynamic_color_unsupported))
                    },
                    trailingContent = { Switch(checked = settings.dynamicColor && supported, onCheckedChange = null) },
                ) {
                    Text(stringResource(R.string.dynamic_color))
                }
            }

            section(R.string.settings_model)
            item(key = "gpu") {
                SegmentedListItem(
                    checked = settings.useGpu,
                    onCheckedChange = { viewModel.setUseGpu(it) },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_memory), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.use_gpu_summary)) },
                    trailingContent = { Switch(checked = settings.useGpu, onCheckedChange = null) },
                ) {
                    Text(stringResource(R.string.use_gpu))
                }
            }
            item(key = "tools") {
                SegmentedListItem(
                    checked = settings.useTools,
                    onCheckedChange = { viewModel.setUseTools(it) },
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_build), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.use_tools_summary)) },
                    trailingContent = { Switch(checked = settings.useTools, onCheckedChange = null) },
                ) {
                    Text(stringResource(R.string.use_tools))
                }
            }
            item(key = "benchmark") {
                SegmentedListItem(
                    onClick = onOpenBenchmark,
                    shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_speed), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.benchmark_summary)) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_keyboard_arrow_right), contentDescription = null) },
                ) {
                    Text(stringResource(R.string.benchmark))
                }
            }

            section(R.string.settings_long_chats)
            item(key = "contextSize") {
                ChoiceItem(
                    title = stringResource(R.string.context_size),
                    summary = stringResource(R.string.context_size_summary),
                    icon = R.drawable.ic_data_usage,
                    value = settings.contextTokens,
                    options = Settings.CONTEXT_SIZES,
                    label = { stringResource(R.string.context_size_value, it / 1024) },
                    onSelect = { viewModel.setContextTokens(it) },
                    index = 0,
                    count = 3,
                )
            }
            item(key = "autoCompact") {
                SegmentedListItem(
                    checked = settings.autoCompact,
                    onCheckedChange = { viewModel.setAutoCompact(it) },
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_compress), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.auto_summarize_summary)) },
                    trailingContent = { Switch(checked = settings.autoCompact, onCheckedChange = null) },
                ) {
                    Text(stringResource(R.string.auto_summarize))
                }
            }
            item(key = "recentKept") {
                ChoiceItem(
                    title = stringResource(R.string.recent_kept),
                    summary = null,
                    icon = R.drawable.ic_notes,
                    value = settings.recentExchanges,
                    options = Settings.RECENT_EXCHANGES,
                    label = { stringResource(R.string.recent_kept_value, it) },
                    onSelect = { viewModel.setRecentExchanges(it) },
                    index = 2,
                    count = 3,
                )
            }

            section(R.string.settings_library)
            val libraryCount = libraries.size + 1
            libraries.forEachIndexed { i, file ->
                item(key = "zim${file.id}") {
                    LibraryItem(
                        file = file,
                        shapes = ListItemDefaults.segmentedShapes(index = i, count = libraryCount),
                        onOpen = { viewModel.openLibrary(file, onOpenArticle) },
                        onEnabledChange = { viewModel.setLibraryEnabled(file, it) },
                        onRemove = { removing = file },
                    )
                }
            }
            item(key = "addZim") {
                SegmentedListItem(
                    onClick = { launchOrSay({ pickLibrary.launch(arrayOf("*/*")) }, { viewModel.error.value = it }) },
                    enabled = viewModel.libraryAvailable && !addingLibrary,
                    shapes = ListItemDefaults.segmentedShapes(index = libraries.size, count = libraryCount),
                    colors = segmentColors(),
                    leadingContent = {
                        if (addingLibrary) LoadingIndicator(Modifier.size(24.dp)) else Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                    },
                    supportingContent = {
                        val message = libraryError ?: when {
                            !viewModel.libraryAvailable -> stringResource(R.string.library_unavailable)
                            addingLibrary -> stringResource(R.string.adding_library)
                            else -> stringResource(R.string.add_zim_summary)
                        }
                        Text(message, color = if (libraryError != null) MaterialTheme.colorScheme.error else Color.Unspecified)
                    },
                ) {
                    Text(stringResource(R.string.add_zim))
                }
            }

            section(R.string.settings_chats)
            item(key = "memory") {
                SegmentedListItem(
                    onClick = onOpenMemory,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_bookmark_add), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.memory_summary)) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_keyboard_arrow_right), contentDescription = null) },
                ) {
                    Text(stringResource(R.string.memory))
                }
            }
            item(key = "files") {
                SegmentedListItem(
                    onClick = onOpenFiles,
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_folder_open), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.files_summary)) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_keyboard_arrow_right), contentDescription = null) },
                ) {
                    Text(stringResource(R.string.files))
                }
            }
            item(key = "deleteAll") {
                SegmentedListItem(
                    onClick = { confirmDeleteAll = true },
                    shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                    colors = segmentColors(),
                    leadingContent = {
                        Icon(painterResource(R.drawable.ic_delete_forever), contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    supportingContent = { Text(stringResource(R.string.delete_all_chats_summary)) },
                ) {
                    Text(stringResource(R.string.delete_all_chats), color = MaterialTheme.colorScheme.error)
                }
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

            section(R.string.settings_about)
            item(key = "version") {
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.version, version)) },
                ) {
                    Text(stringResource(R.string.app_name))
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

/** A ZIM file: title, size and article count; a switch for searching it; ⋮ to open or remove it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryItem(
    file: ZimEntity,
    shapes: ListItemShapes,
    onOpen: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    SegmentedListItem(
        checked = file.enabled && file.hasFullText,
        onCheckedChange = onEnabledChange,
        enabled = file.hasFullText,
        shapes = shapes,
        colors = segmentColors(),
        leadingContent = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) },
        supportingContent = {
            Text(
                if (file.hasFullText) {
                    stringResource(R.string.zim_details, ModelStore.gigabytes(file.sizeBytes), NumberFormat.getIntegerInstance().format(file.articleCount))
                } else {
                    stringResource(R.string.zim_no_index)
                },
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = file.enabled && file.hasFullText, onCheckedChange = null, enabled = file.hasFullText)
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
        },
    ) {
        Text(file.title)
    }
}

/** A row that shows its current value and opens a menu of the others. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChoiceItem(
    title: String,
    summary: String?,
    icon: Int,
    value: Int,
    options: List<Int>,
    label: @Composable (Int) -> String,
    onSelect: (Int) -> Unit,
    index: Int,
    count: Int,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SegmentedListItem(
            onClick = { open = true },
            shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(icon), contentDescription = null) },
            supportingContent = {
                Column {
                    Text(label(value), color = MaterialTheme.colorScheme.primary)
                    if (summary != null) Text(summary)
                }
            },
        ) {
            Text(title)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    onClick = {
                        onSelect(option)
                        open = false
                    },
                    trailingIcon = if (option == value) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** Segmented groups sit on a container so they read as one group; the chosen theme uses the secondary container. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun segmentColors() = ListItemDefaults.colors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
)

internal fun LazyListScope.section(title: Int) {
    item(key = "section$title") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
        )
    }
}
