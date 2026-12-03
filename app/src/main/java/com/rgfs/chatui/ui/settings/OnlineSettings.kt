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
import androidx.compose.ui.graphics.Color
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
internal fun LazyListScope.onlineSection(state: OnlineState, actions: OnlineActions) {
    group("online", R.string.settings_online) {
        SwitchRow(stringResource(R.string.online), R.drawable.ic_language, state.online, actions.setOnline)
        if (!state.online) return@group
        SettingRow(
            title = stringResource(R.string.claude),
            icon = R.drawable.ic_key,
            value = stringResource(if (state.hasClaudeKey) R.string.key_added else R.string.not_set),
            chevron = true,
            onClick = actions.editClaude,
        )
        SettingRow(
            title = stringResource(R.string.server),
            icon = R.drawable.ic_lan,
            value = when {
                state.serverUrl.isNullOrBlank() -> stringResource(R.string.not_set)
                state.serverError != null -> stringResource(R.string.server_unreachable)
                else -> state.serverUrl
            },
            valueColor = if (!state.serverUrl.isNullOrBlank() && state.serverError != null) MaterialTheme.colorScheme.error else Color.Unspecified,
            chevron = true,
            onClick = actions.editServer,
        )
        SettingRow(stringResource(R.string.get_models), R.drawable.ic_download, chevron = true, onClick = actions.openModels)
        SettingRow(stringResource(R.string.get_libraries), R.drawable.ic_menu_book, chevron = true, onClick = actions.openLibraries)
        SwitchRow(stringResource(R.string.wifi_only), R.drawable.ic_wifi, state.wifiOnly, actions.setWifiOnly)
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
