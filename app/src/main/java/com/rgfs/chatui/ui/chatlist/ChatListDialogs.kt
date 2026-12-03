package com.rgfs.chatui.ui.chatlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.FolderEntity

/** A dialog or sheet the chat list can show. */
sealed interface ChatListDialog {
    data class RenameChat(val chat: ChatListItem) : ChatListDialog
    data class MoveChat(val chat: ChatListItem) : ChatListDialog
    data class DeleteChat(val chat: ChatListItem) : ChatListDialog
    data class RenameFolder(val folder: FolderEntity) : ChatListDialog
    data class DeleteFolder(val folder: FolderEntity) : ChatListDialog
    /** Creates a folder; if [moveChat] is set, that chat is moved into it. */
    data class NewFolder(val moveChat: ChatListItem? = null) : ChatListDialog
}

/** What the dialogs can change. */
interface ChatListDialogActions {
    fun renameChat(chatId: Long, title: String)
    fun moveToFolder(chatId: Long, folderId: Long?)
    fun deleteChat(chatId: Long)
    fun createFolder(name: String, moveChatId: Long?)
    fun renameFolder(folderId: Long, name: String)
    fun deleteFolder(folderId: Long)
}

@Composable
fun ChatListDialogHost(
    dialog: ChatListDialog?,
    folders: List<FolderEntity>,
    onShow: (ChatListDialog?) -> Unit,
    actions: ChatListDialogActions,
) {
    val dismiss = { onShow(null) }
    when (dialog) {
        null -> Unit

        is ChatListDialog.RenameChat -> NameDialog(
            title = stringResource(R.string.rename_chat),
            initial = dialog.chat.title,
            confirm = stringResource(R.string.rename),
            onDismiss = dismiss,
            onConfirm = {
                actions.renameChat(dialog.chat.id, it)
                dismiss()
            },
        )

        is ChatListDialog.RenameFolder -> NameDialog(
            title = stringResource(R.string.rename_folder),
            initial = dialog.folder.name,
            confirm = stringResource(R.string.rename),
            onDismiss = dismiss,
            onConfirm = {
                actions.renameFolder(dialog.folder.id, it)
                dismiss()
            },
        )

        is ChatListDialog.NewFolder -> NameDialog(
            title = stringResource(R.string.new_folder),
            initial = "",
            confirm = stringResource(R.string.create),
            onDismiss = dismiss,
            onConfirm = {
                actions.createFolder(it, dialog.moveChat?.id)
                dismiss()
            },
        )

        is ChatListDialog.MoveChat -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.move_to_folder)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FolderChoice(stringResource(R.string.no_folder), dialog.chat.folderId == null) {
                        actions.moveToFolder(dialog.chat.id, null)
                        dismiss()
                    }
                    folders.forEach { folder ->
                        FolderChoice(folder.name, dialog.chat.folderId == folder.id) {
                            actions.moveToFolder(dialog.chat.id, folder.id)
                            dismiss()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onShow(ChatListDialog.NewFolder(moveChat = dialog.chat)) }) {
                    Text(stringResource(R.string.new_folder))
                }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        )

        is ChatListDialog.DeleteChat -> AlertDialog(
            onDismissRequest = dismiss,
            icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
            title = { Text(stringResource(R.string.delete_chat_title)) },
            text = { Text(stringResource(R.string.delete_chat_body, dialog.chat.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        actions.deleteChat(dialog.chat.id)
                        dismiss()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        )

        is ChatListDialog.DeleteFolder -> AlertDialog(
            onDismissRequest = dismiss,
            icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
            title = { Text(stringResource(R.string.delete_folder_title)) },
            text = { Text(stringResource(R.string.delete_folder_body, dialog.folder.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        actions.deleteFolder(dialog.folder.id)
                        dismiss()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderChoice(name: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        selected = selected,
        onClick = onClick,
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Text(name)
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val state = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        state.setTextAndSelectAll(initial)
        focus.requestFocus()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                state = state,
                label = { Text(stringResource(R.string.name)) },
                modifier = Modifier.focusRequester(focus),
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(state.text.toString()) },
                enabled = state.text.isNotBlank(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
