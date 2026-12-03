package com.rgfs.chatui.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.R

/** What the Online section shows. */
data class OnlineState(
    val online: Boolean = false,
    val hasClaudeKey: Boolean = false,
    val serverUrl: String? = null,
    val serverError: String? = null,
    val wifiOnly: Boolean = true,
)

/** Callbacks of the Online section. */
class OnlineActions(
    val setOnline: (Boolean) -> Unit = {},
    val editClaude: () -> Unit = {},
    val editServer: () -> Unit = {},
    val openModels: () -> Unit = {},
    val openLibraries: () -> Unit = {},
    val setWifiOnly: (Boolean) -> Unit = {},
)

/**
 * Online add-ons, off by default: one switch for all of them, so the app stays offline until the
 * user decides otherwise. Turned on, it offers Claude, a server on the network, model and library
 * downloads, and web search (in the chat's + menu).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.onlineSection(state: OnlineState, actions: OnlineActions) {
    section(R.string.settings_online)
    val count = if (state.online) 6 else 1
    item(key = "online") {
        SegmentedListItem(
            checked = state.online,
            onCheckedChange = actions.setOnline,
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_language), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.online_summary)) },
            trailingContent = { Switch(checked = state.online, onCheckedChange = null) },
        ) { Text(stringResource(R.string.online)) }
    }
    if (!state.online) return
    item(key = "claude") {
        SegmentedListItem(
            onClick = actions.editClaude,
            shapes = ListItemDefaults.segmentedShapes(index = 1, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_key), contentDescription = null) },
            supportingContent = { Text(stringResource(if (state.hasClaudeKey) R.string.claude_key_saved else R.string.claude_key_missing)) },
        ) { Text(stringResource(R.string.claude)) }
    }
    item(key = "server") {
        SegmentedListItem(
            onClick = actions.editServer,
            shapes = ListItemDefaults.segmentedShapes(index = 2, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_lan), contentDescription = null) },
            supportingContent = {
                val error = state.serverError
                when {
                    state.serverUrl.isNullOrBlank() -> Text(stringResource(R.string.server_summary))
                    error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                    else -> Text(state.serverUrl)
                }
            },
        ) { Text(stringResource(R.string.server)) }
    }
    item(key = "getModels") {
        SegmentedListItem(
            onClick = actions.openModels,
            shapes = ListItemDefaults.segmentedShapes(index = 3, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.get_models_summary)) },
            trailingContent = { Icon(painterResource(R.drawable.ic_keyboard_arrow_right), contentDescription = null) },
        ) { Text(stringResource(R.string.get_models)) }
    }
    item(key = "getLibraries") {
        SegmentedListItem(
            onClick = actions.openLibraries,
            shapes = ListItemDefaults.segmentedShapes(index = 4, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.get_libraries_summary)) },
            trailingContent = { Icon(painterResource(R.drawable.ic_keyboard_arrow_right), contentDescription = null) },
        ) { Text(stringResource(R.string.get_libraries)) }
    }
    item(key = "wifiOnly") {
        SegmentedListItem(
            checked = state.wifiOnly,
            onCheckedChange = actions.setWifiOnly,
            shapes = ListItemDefaults.segmentedShapes(index = 5, count = count),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.wifi_only_summary)) },
            trailingContent = { Switch(checked = state.wifiOnly, onCheckedChange = null) },
        ) { Text(stringResource(R.string.wifi_only)) }
    }
}

/** Saves or removes the Claude API key. The key is typed into a password field and never shown again. */
@Composable
internal fun ClaudeKeyDialog(hasKey: Boolean, onSave: (String) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val key = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_key), contentDescription = null) },
        title = { Text(stringResource(R.string.claude)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.claude_key_body))
                OutlinedSecureTextField(
                    state = key,
                    label = { Text(stringResource(if (hasKey) R.string.claude_key_replace else R.string.claude_key_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key.text.toString().trim()); onDismiss() }, enabled = key.text.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            if (hasKey) {
                TextButton(
                    onClick = { onRemove(); onDismiss() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.remove)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** The address of a ChatUI or OpenAI-compatible server, such as 192.168.1.20:8080. */
@Composable
internal fun ServerDialog(url: String?, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val address = rememberTextFieldState(url.orEmpty())
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_lan), contentDescription = null) },
        title = { Text(stringResource(R.string.server)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.server_body))
                OutlinedTextField(
                    state = address,
                    label = { Text(stringResource(R.string.server_address)) },
                    placeholder = { Text("192.168.1.20:8080") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(address.text.toString().trim().ifBlank { null }); onDismiss() }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
