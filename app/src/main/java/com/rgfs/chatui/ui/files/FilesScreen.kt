package com.rgfs.chatui.ui.files

import androidx.compose.material3.SnackbarHost
import com.rgfs.chatui.ui.components.rememberMessageSnackbar
import com.rgfs.chatui.util.Failures
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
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
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.R
import com.rgfs.chatui.attachments.Attachments
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.data.AttachmentInChat
import com.rgfs.chatui.ui.chat.AttachmentViewer
import com.rgfs.chatui.ui.chat.FileChipBadge
import com.rgfs.chatui.ui.chat.Thumbnail
import com.rgfs.chatui.ui.chat.sizeLabel
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.ui.components.MenuAction
import com.rgfs.chatui.ui.settings.section
import com.rgfs.chatui.ui.settings.segmentColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class FilesViewModel(private val attachments: Attachments) : ViewModel() {
    /** A file that couldn't be deleted, or null. */
    val error = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val failed = Failures.handler { error.value = it }

    val files: StateFlow<List<AttachmentInChat>> = attachments.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun delete(file: AttachmentEntity) = viewModelScope.launch(failed) { attachments.delete(file) }
}

/** Every file in saved chats: those replies created first, then those the user attached. */
@Composable
fun FilesScreen(viewModel: FilesViewModel, onBack: () -> Unit, onOpenChat: (Long) -> Unit) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    val errorMessage by viewModel.error.collectAsStateWithLifecycle()
    FilesContent(files, onBack, onOpenChat, { viewModel.delete(it) }, errorMessage, { viewModel.error.value = null })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FilesContent(
    files: List<AttachmentInChat>,
    onBack: () -> Unit,
    onOpenChat: (Long) -> Unit,
    onDelete: (AttachmentEntity) -> Unit,
    error: String? = null,
    onErrorShown: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var open by remember { mutableStateOf<AttachmentEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<AttachmentEntity?>(null) }
    val context = LocalContext.current
    val snackbar = rememberMessageSnackbar(error, onErrorShown)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.files)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (files.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.files_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            val (created, attached) = files.partition { it.attachment.createdByReply }
            group(R.string.files_created, created, { open = it }, onOpenChat, { share(context, it) }, { confirmDelete = it })
            group(R.string.files_attached, attached, { open = it }, onOpenChat, { share(context, it) }, { confirmDelete = it })
        }
    }
    open?.let { AttachmentViewer(it) { open = null } }
    confirmDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_file_title, file.name)) },
            text = { Text(stringResource(R.string.delete_file_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(file)
                        confirmDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.group(
    title: Int,
    files: List<AttachmentInChat>,
    onOpen: (AttachmentEntity) -> Unit,
    onOpenChat: (Long) -> Unit,
    onShare: (AttachmentEntity) -> Unit,
    onDelete: (AttachmentEntity) -> Unit,
) {
    if (files.isEmpty()) return
    section(title)
    files.forEachIndexed { i, item ->
        val file = item.attachment
        item(key = file.id) {
            var menu by remember { mutableStateOf(false) }
            SegmentedListItem(
                onClick = { onOpen(file) },
                shapes = ListItemDefaults.segmentedShapes(index = i, count = files.size),
                colors = segmentColors(),
                leadingContent = { if (file.isImage) Thumbnail(file, 40.dp) else FileChipBadge(file.name) },
                supportingContent = { Text("${item.chatTitle} · ${sizeLabel(file.sizeBytes)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more_options)) }
                        ActionMenu(
                            expanded = menu,
                            onDismiss = { menu = false },
                            groups = listOf(
                                listOf(
                                    MenuAction(stringResource(R.string.share), R.drawable.ic_share) {
                                        menu = false
                                        onShare(file)
                                    },
                                    MenuAction(stringResource(R.string.go_to_chat), R.drawable.ic_chat_bubble) {
                                        menu = false
                                        onOpenChat(item.chatId)
                                    },
                                ),
                                listOf(
                                    MenuAction(stringResource(R.string.delete), R.drawable.ic_delete, destructive = true) {
                                        menu = false
                                        onDelete(file)
                                    },
                                ),
                            ),
                        )
                    }
                },
            ) { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private fun share(context: Context, file: AttachmentEntity) = runCatching {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(file.path))
    val send = Intent(Intent.ACTION_SEND)
        .setType(file.mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, file.name))
}
