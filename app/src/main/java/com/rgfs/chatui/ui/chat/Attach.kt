package com.rgfs.chatui.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rgfs.chatui.R
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.ui.markdown.DocumentViewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The + sheet: Camera, Photos and Files as tiles on top, then the switches for what the reply may
 * use. Camera and Photos are off for models that can't see images.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachSheet(
    supportsImages: Boolean,
    library: Boolean?,
    thinking: Boolean?,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onSetLibrary: (Boolean) -> Unit,
    onAddLibrary: () -> Unit,
    onSetThinking: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    web: Boolean? = null,
    onSetWeb: (Boolean) -> Unit = {},
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        AttachSheetContent(supportsImages, library, thinking, onCamera, onPhotos, onFiles, onSetLibrary, onAddLibrary, onSetThinking, onDismiss, web, onSetWeb)
    }
}

@Composable
internal fun AttachSheetContent(
    supportsImages: Boolean,
    library: Boolean?,
    thinking: Boolean?,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onSetLibrary: (Boolean) -> Unit,
    onAddLibrary: () -> Unit,
    onSetThinking: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** Web search: on, off, or null while online features are off. */
    web: Boolean? = null,
    onSetWeb: (Boolean) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttachTile(R.drawable.ic_photo_camera, stringResource(R.string.camera), supportsImages, Modifier.weight(1f)) { onDismiss(); onCamera() }
            AttachTile(R.drawable.ic_image, stringResource(R.string.photos), supportsImages, Modifier.weight(1f)) { onDismiss(); onPhotos() }
            AttachTile(R.drawable.ic_attach_file, stringResource(R.string.files), true, Modifier.weight(1f)) { onDismiss(); onFiles() }
        }
        Spacer(12.dp)
        // What the reply may use, in one card like a settings group.
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                if (library != null) {
                    SwitchRow(R.drawable.ic_menu_book, stringResource(R.string.search_offline_library), library) { onSetLibrary(it) }
                } else {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.add_offline_library)) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onDismiss(); onAddLibrary() },
                    )
                }
                if (web != null) {
                    SwitchRow(R.drawable.ic_travel_explore, stringResource(R.string.search_the_web), web) { onSetWeb(it) }
                }
                if (thinking != null) {
                    SwitchRow(R.drawable.ic_psychology, stringResource(R.string.think_longer), thinking) { onSetThinking(it) }
                }
            }
        }
    }
}

@Composable
private fun Spacer(height: Dp) = androidx.compose.foundation.layout.Spacer(Modifier.height(height))

@Composable
private fun AttachTile(icon: Int, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.heightIn(min = 88.dp).alpha(if (enabled) 1f else 0.38f),
    ) {
        Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(icon), contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SwitchRow(icon: Int, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

/** Files waiting in the composer: images as thumbnails, other files as name chips, each removable. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PendingAttachments(files: List<AttachmentEntity>, attaching: Boolean, onRemove: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        files.forEach { file ->
            Box {
                if (file.isImage) {
                    Thumbnail(file, 64.dp)
                } else {
                    FileChip(file, modifier = Modifier.height(64.dp).widthIn(max = 200.dp))
                }
                val remove = stringResource(R.string.remove_attachment, file.name)
                Surface(
                    onClick = { onRemove(file.id) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).semantics { contentDescription = remove },
                ) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.padding(4.dp))
                }
            }
        }
        if (attaching) LoadingIndicator(Modifier.size(48.dp))
    }
}

/** A file as a small card: a type badge and its name. */
@Composable
internal fun FileChip(file: AttachmentEntity, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        Row(Modifier.padding(start = 8.dp, end = 32.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FileChipBadge(file.name)
            Column(Modifier.padding(start = 8.dp)) {
                Text(file.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sizeLabel(file.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = modifier) { content() }
    } else {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = modifier) { content() }
    }
}

/** The file type as a small tile: "MD", "TXT", "JSON". */
@Composable
internal fun FileChipBadge(name: String) {
    Box(
        Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(typeBadge(name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
    }
}

internal fun typeBadge(name: String): String = name.substringAfterLast('.', "").uppercase().take(4).ifEmpty { "TXT" }

internal fun sizeLabel(bytes: Long): String = when {
    bytes < 1_000 -> "$bytes B"
    bytes < 1_000_000 -> "${(bytes + 500) / 1_000} KB"
    else -> "%.1f MB".format(bytes / 1_000_000.0)
}

/** An image attachment, cropped square, loaded off the main thread. */
@Composable
internal fun Thumbnail(file: AttachmentEntity, size: Dp, onClick: (() -> Unit)? = null) {
    val bitmap = rememberBitmap(file.path, maxSide = 256)
    Box(
        Modifier
            .size(size)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = file.name, onClick = onClick) else Modifier),
    ) {
        bitmap?.let { Image(it, contentDescription = file.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun rememberBitmap(path: String, maxSide: Int): ImageBitmap? {
    val loaded by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeSampled(path, maxSide)?.asImageBitmap() }
    }
    return loaded
}

private fun decodeSampled(path: String, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

/** A message's files: images in a row of thumbnails, other files as chips. Tapping opens one. */
@Composable
internal fun MessageAttachments(files: List<AttachmentEntity>, alignEnd: Boolean, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf<AttachmentEntity?>(null) }
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (alignEnd) Alignment.End else Alignment.Start),
    ) {
        files.forEach { file ->
            if (file.isImage) {
                Thumbnail(file, 96.dp) { open = file }
            } else {
                FileChip(file, Modifier.height(56.dp).widthIn(max = 240.dp)) { open = file }
            }
        }
    }
    open?.let { file -> AttachmentViewer(file) { open = null } }
}

/** A file full screen: an image to look at, or a text file to read (Markdown rendered). */
@Composable
internal fun AttachmentViewer(file: AttachmentEntity, onClose: () -> Unit) {
    if (file.isImage) {
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            val bitmap = rememberBitmap(file.path, maxSide = 2048)
            Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose)) {
                bitmap?.let { Image(it, contentDescription = file.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = Color.White)
                }
            }
        }
    } else {
        val text by produceState<String?>(file.text, file.path) {
            if (value == null) value = withContext(Dispatchers.IO) { runCatching { java.io.File(file.path).readText() }.getOrNull() }
        }
        val markdown = file.name.substringAfterLast('.').lowercase() in setOf("md", "markdown")
        DocumentViewer(file.name, text.orEmpty(), markdown, onClose)
    }
}
