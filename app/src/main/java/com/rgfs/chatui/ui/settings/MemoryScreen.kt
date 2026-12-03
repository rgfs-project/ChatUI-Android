package com.rgfs.chatui.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rgfs.chatui.R
import com.rgfs.chatui.data.MemoryEntity

/** Everything the user asked the app to remember: edit, forget, add, or turn memory off. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MemoryScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // null: closed; an id of 0: adding; otherwise the memory being edited.
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var confirmForgetAll by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.memory)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "use") {
                SegmentedListItem(
                    checked = settings.useMemory,
                    onCheckedChange = { viewModel.setUseMemory(it) },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentColors(),
                    supportingContent = { Text(stringResource(R.string.use_memory_summary)) },
                    trailingContent = { Switch(checked = settings.useMemory, onCheckedChange = null) },
                ) { Text(stringResource(R.string.use_memory)) }
            }
            section(R.string.memory)
            if (memories.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.memory_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            val count = memories.size + 1
            memories.forEachIndexed { i, memory ->
                item(key = memory.id) {
                    SegmentedListItem(
                        onClick = { editing = memory },
                        shapes = ListItemDefaults.segmentedShapes(index = i, count = count),
                        colors = segmentColors(),
                        trailingContent = {
                            IconButton(onClick = { viewModel.forget(memory.id) }) {
                                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.forget))
                            }
                        },
                    ) { Text(memory.text) }
                }
            }
            item(key = "add") {
                SegmentedListItem(
                    onClick = { editing = MemoryEntity(id = 0, text = "", createdAt = 0) },
                    shapes = ListItemDefaults.segmentedShapes(index = memories.size, count = count),
                    colors = segmentColors(),
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                ) { Text(stringResource(R.string.add_memory)) }
            }
            if (memories.isNotEmpty()) {
                item(key = "forgetAll") {
                    TextButton(
                        onClick = { confirmForgetAll = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.padding(top = 16.dp),
                    ) { Text(stringResource(R.string.forget_everything)) }
                }
            }
        }
    }

    editing?.let { memory ->
        val text = rememberTextFieldState()
        LaunchedEffect(memory.id) { text.setTextAndPlaceCursorAtEnd(memory.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (memory.id == 0L) R.string.add_memory else R.string.edit_memory)) },
            text = {
                OutlinedTextField(
                    state = text,
                    placeholder = { Text(stringResource(R.string.memory_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val value = text.text.toString()
                        if (memory.id == 0L) viewModel.addMemory(value) else viewModel.updateMemory(memory.id, value)
                        editing = null
                    },
                    enabled = text.text.isNotBlank(),
                ) { Text(stringResource(if (memory.id == 0L) R.string.add else R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (confirmForgetAll) {
        AlertDialog(
            onDismissRequest = { confirmForgetAll = false },
            title = { Text(stringResource(R.string.forget_everything_title)) },
            text = { Text(stringResource(R.string.forget_everything_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.forgetAll()
                        confirmForgetAll = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.forget_everything)) }
            },
            dismissButton = { TextButton(onClick = { confirmForgetAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
