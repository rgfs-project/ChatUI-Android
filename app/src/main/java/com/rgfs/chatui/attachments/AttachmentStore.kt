package com.rgfs.chatui.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.rgfs.chatui.data.AttachmentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AttachmentException(message: String) : Exception(message)

/**
 * Keeps attached and created files in the app's own storage. Images are shrunk so their longest
 * side is at most [MAX_IMAGE_SIDE] (the model sees no more than that); text files are read in as
 * text. Files of temporary chats go to the cache and are never recorded.
 */
class AttachmentStore(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val saved = File(context.filesDir, "attachments")
    private val temporary = File(context.cacheDir, "temporary")

    /** Copies a picked file in. The result isn't saved to the database yet (messageId 0). */
    suspend fun import(uri: Uri, isTemporary: Boolean): AttachmentEntity = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        val mime = resolver.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        if (mime.startsWith("image/")) {
            val bitmap = decode(uri) ?: throw AttachmentException("Couldn't open “$name” as an image.")
            return@withContext saveImage(bitmap, name, isTemporary)
        }
        if (size > MAX_TEXT_FILE_BYTES) throw AttachmentException("“$name” is too large to read (${size / 1_000_000} MB; the limit is ${MAX_TEXT_FILE_BYTES / 1_000_000} MB).")
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw AttachmentException("Couldn't read “$name”.")
        if (!isTextFile(name, mime) && !looksLikeText(bytes)) {
            throw AttachmentException("“$name” isn't a text file or an image. Only those can be read for now.")
        }
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        val file = newFile(isTemporary, safeName(name))
        file.writeBytes(bytes)
        AttachmentEntity(
            kind = AttachmentEntity.KIND_TEXT, name = name, mime = if (mime == "application/octet-stream") "text/plain" else mime,
            path = file.path, sizeBytes = bytes.size.toLong(), text = text.take(MAX_STORED_TEXT_CHARS), createdAt = clock(),
        )
    }

    /** A photo from the camera. */
    suspend fun importPhoto(bitmap: Bitmap, isTemporary: Boolean): AttachmentEntity = withContext(Dispatchers.IO) {
        saveImage(bitmap, "Photo.jpg", isTemporary)
    }

    /** A file a reply writes with the create-file tool. */
    suspend fun create(name: String, content: String, isTemporary: Boolean): AttachmentEntity = withContext(Dispatchers.IO) {
        val clean = safeName(name).ifEmpty { "file.txt" }
        val file = newFile(isTemporary, clean)
        file.writeText(content)
        val ext = clean.substringAfterLast('.', "").lowercase()
        AttachmentEntity(
            kind = AttachmentEntity.KIND_TEXT, name = clean,
            mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: if (ext == "md") "text/markdown" else "text/plain",
            path = file.path, sizeBytes = file.length(), text = content.take(MAX_STORED_TEXT_CHARS), createdByReply = true, createdAt = clock(),
        )
    }

    suspend fun bytes(attachment: AttachmentEntity): ByteArray = withContext(Dispatchers.IO) { File(attachment.path).readBytes() }

    /** Removes the file of an attachment that was never sent. */
    suspend fun discard(attachment: AttachmentEntity) = withContext(Dispatchers.IO) { File(attachment.path).delete() }

    /** Deletes saved files no attachment refers to any more (their chat was deleted), and all temporary ones. */
    suspend fun prune(kept: Collection<String>) = withContext(Dispatchers.IO) {
        // Each file sits in a folder of its own; a folder holding no kept file goes.
        val keep = kept.mapNotNull { File(it).parentFile?.path }.toSet()
        saved.listFiles()?.forEach { if (it.path !in keep) it.deleteRecursively() }
    }

    /** Clears the files of temporary chats. */
    suspend fun clearTemporary() = withContext(Dispatchers.IO) { temporary.deleteRecursively() }

    private fun saveImage(bitmap: Bitmap, name: String, isTemporary: Boolean): AttachmentEntity {
        val (w, h) = scaledSize(bitmap.width, bitmap.height, MAX_IMAGE_SIDE)
        val scaled = if (w != bitmap.width || h != bitmap.height) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val jpegName = name.substringBeforeLast('.') + ".jpg"
        val file = newFile(isTemporary, safeName(jpegName))
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        return AttachmentEntity(
            kind = AttachmentEntity.KIND_IMAGE, name = jpegName, mime = "image/jpeg",
            path = file.path, sizeBytes = file.length(), createdAt = clock(),
        )
    }

    private fun decode(uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val (w, h) = scaledSize(info.size.width, info.size.height, MAX_IMAGE_SIDE)
                decoder.setTargetSize(w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }
    }.getOrNull()

    private fun newFile(isTemporary: Boolean, name: String): File {
        val dir = File(if (isTemporary) temporary else saved, UUID.randomUUID().toString().take(8))
        dir.mkdirs()
        return File(dir, name)
    }

    companion object {
        const val MAX_IMAGE_SIDE = 1024
        const val JPEG_QUALITY = 85
        const val MAX_TEXT_FILE_BYTES = 4_000_000L
        const val MAX_STORED_TEXT_CHARS = 400_000

        private val textExtensions = setOf(
            "txt", "md", "markdown", "csv", "tsv", "json", "xml", "html", "htm", "yaml", "yml", "toml", "ini", "cfg", "conf", "log",
            "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "cs", "go", "rs", "swift", "rb", "php",
            "sh", "bash", "sql", "css", "scss", "gradle", "properties", "srt", "vtt", "tex", "rst", "org",
        )
        private val textMimes = setOf("application/json", "application/xml", "application/javascript", "application/x-yaml", "application/x-sh", "application/sql")

        fun isTextFile(name: String, mime: String): Boolean =
            mime.startsWith("text/") || mime in textMimes || name.substringAfterLast('.', "").lowercase() in textExtensions

        /** No NUL bytes and valid UTF-8 in the first 8 KB. */
        fun looksLikeText(bytes: ByteArray): Boolean {
            val head = bytes.copyOf(minOf(bytes.size, 8192))
            if (head.any { it == 0.toByte() }) return false
            return runCatching {
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(trimPartialUtf8(head)))
            }.isSuccess
        }

        /** Drops a multi-byte character cut off at the end of [bytes]. */
        private fun trimPartialUtf8(bytes: ByteArray): ByteArray {
            var end = bytes.size
            var back = 0
            while (end > 0 && back < 4 && (bytes[end - 1].toInt() and 0xC0) == 0x80) { end--; back++ }
            if (end > 0 && (bytes[end - 1].toInt() and 0xC0) == 0xC0) end-- else end = bytes.size
            return bytes.copyOf(end)
        }

        fun scaledSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
            val longest = maxOf(width, height)
            if (longest <= maxSide || longest <= 0) return width to height
            val scale = maxSide.toDouble() / longest
            return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
        }

        /** A file name safe for the file system: no folders, no control characters. */
        fun safeName(name: String): String =
            name.substringAfterLast('/').substringAfterLast('\\').filter { it >= ' ' && it !in "<>:\"|?*" }.trim().trimStart('.').take(120)
    }
}
