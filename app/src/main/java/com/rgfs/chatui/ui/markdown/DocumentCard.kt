package com.rgfs.chatui.ui.markdown

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rgfs.chatui.R
import com.rgfs.chatui.markdown.Block
import com.rgfs.chatui.markdown.Markdown
import kotlinx.coroutines.launch

/** What a document card shows: its title (the first heading) and the opening lines. */
internal data class DocumentPreview(val title: String?, val excerpt: String)

internal fun documentPreview(text: String, markdown: Boolean): DocumentPreview {
    if (!markdown) return DocumentPreview(null, text.lines().filter { it.isNotBlank() }.take(3).joinToString("\n"))
    val blocks = Markdown.parse(text)
    val heading = blocks.firstOrNull() as? Block.Heading
    val rest = if (heading != null) blocks.drop(1) else blocks
    return DocumentPreview(heading?.let { Markdown.plain(it.content) }, Markdown.plain(rest.take(3)).replace(Regex("\n{2,}"), "\n"))
}

/** A long document in a reply: a card with its title and first lines that opens full screen. */
@Composable
fun DocumentCard(text: String, language: String) {
    val markdown = language.lowercase() in setOf("markdown", "md", "document", "doc")
    val preview = remember(text) { documentPreview(text, markdown) }
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_description), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(
                    preview.title ?: stringResource(R.string.document),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Icon(painterResource(R.drawable.ic_open_in_full), stringResource(R.string.open), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            Text(
                preview.excerpt,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (open) DocumentViewer(preview.title, text, markdown) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentViewer(title: String?, text: String, markdown: Boolean, onClose: () -> Unit) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title ?: stringResource(R.string.document), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close)) }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { runCatching { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("document", text))) } } }) {
                            Icon(painterResource(R.drawable.ic_content_copy), stringResource(R.string.copy))
                        }
                        IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                            title?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
                            runCatching { context.startActivity(Intent.createChooser(send, null)) }
                        }) {
                            Icon(painterResource(R.drawable.ic_share), stringResource(R.string.share))
                        }
                    },
                )
            },
        ) { padding ->
            val content = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .wrapContentWidth()
                .widthIn(max = 720.dp)
                .padding(PaddingValues(horizontal = 24.dp, vertical = 16.dp))
            if (markdown) {
                MarkdownText(text, content)
            } else {
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = content)
            }
        }
    }
}
