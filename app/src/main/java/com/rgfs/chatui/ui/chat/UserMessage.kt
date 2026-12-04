package com.rgfs.chatui.ui.chat

import android.content.ClipData
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.R
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.ui.components.MenuAction
import kotlinx.coroutines.launch

/**
 * A message the user sent: attachments, then the text in a bubble. Tapping or long-pressing the
 * bubble offers Copy and Edit; Edit turns the bubble into a text field with Cancel and Send.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UserMessage(message: Message, canEdit: Boolean = false, onEdit: (String) -> Unit = {}) {
    var editing by rememberSaveable(message.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (message.attachments.isNotEmpty()) {
            MessageAttachments(message.attachments, alignEnd = true, modifier = Modifier.padding(start = 48.dp, bottom = if (message.text.isEmpty()) 0.dp else 8.dp))
        }
        if (editing && canEdit) {
            EditMessage(message.text, onCancel = { editing = false }, onSend = { editing = false; onEdit(it) })
        } else if (message.text.isNotEmpty()) {
            val clipboard = LocalClipboard.current
            val haptics = LocalHapticFeedback.current
            val scope = rememberCoroutineScope()
            var menu by remember { mutableStateOf(false) }
            val options = stringResource(R.string.message_options)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(Modifier.padding(start = 48.dp)) {
                    // M3 Messaging kit: a sent bubble is `secondary`, 20dp corners with an 8dp tail at the bottom end.
                    val bubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 8.dp, bottomStart = 20.dp)
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        shape = bubble,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .clip(bubble)
                            .combinedClickable(
                                onClickLabel = options,
                                onLongClickLabel = options,
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menu = true
                                },
                                onClick = { menu = true },
                            ),
                    ) {
                        Text(
                            message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    ActionMenu(
                        expanded = menu,
                        onDismiss = { menu = false },
                        groups = listOf(
                            listOfNotNull(
                                MenuAction(stringResource(R.string.copy), R.drawable.ic_content_copy) {
                                    menu = false
                                    scope.launch { runCatching { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("message", message.text))) } }
                                },
                                if (canEdit) {
                                    MenuAction(stringResource(R.string.edit), R.drawable.ic_edit) { menu = false; editing = true }
                                } else {
                                    null
                                },
                            ),
                        ),
                    )
                }
            }
        }
    }
}

/** The bubble as a text field: Send answers the rewritten message again. */
@Composable
private fun EditMessage(initial: String, onCancel: () -> Unit, onSend: (String) -> Unit) {
    val text = rememberTextFieldState(initial)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(bottom = 8.dp, end = 8.dp)) {
            TextField(
                state = text,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 10),
                textStyle = MaterialTheme.typography.bodyLarge,
                label = { Text(stringResource(R.string.edit_message)) },
                supportingText = { Text(stringResource(R.string.edit_message_hint)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { onSend(text.text.toString()) }, enabled = text.text.isNotBlank()) {
                    Text(stringResource(R.string.send))
                }
            }
        }
    }
}
