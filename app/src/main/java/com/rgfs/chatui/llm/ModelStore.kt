package com.rgfs.chatui.llm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

class ModelImportException(message: String) : Exception(message)

/**
 * The model files on this phone. A picked file is copied into the app's own storage, because
 * LiteRT-LM maps the model from a file path, and a picked document only gives a stream. The folder
 * is excluded from backups: models are gigabytes.
 */
class ModelStore(private val context: Context) {
    private val dir = File(context.noBackupFilesDir, "models").apply { mkdirs() }

    private val _models = MutableStateFlow(scan())
    val models: StateFlow<List<LocalModel>> = _models.asStateFlow()

    fun find(path: String): LocalModel? = _models.value.firstOrNull { it.path == path }

    /** Copies the picked [uri] into app storage, reporting progress from 0 to 1. */
    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): LocalModel = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0)
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        val fileName = name?.let { File(it).name } ?: throw ModelImportException("Couldn't read the file's name.")
        if (!fileName.endsWith(".$EXTENSION", ignoreCase = true)) {
            throw ModelImportException("Choose a .$EXTENSION model file. “$fileName” isn't one.")
        }
        if (size > 0 && dir.usableSpace < size + FREE_SPACE_MARGIN) {
            throw ModelImportException("Not enough free storage. This model needs ${gigabytes(size)}.")
        }
        val target = File(dir, fileName)
        val partial = File(dir, "$fileName.part")
        try {
            val input = resolver.openInputStream(uri) ?: throw ModelImportException("Couldn't open the file.")
            input.use { source ->
                partial.outputStream().use { sink ->
                    val buffer = ByteArray(1 shl 20)
                    var copied = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        copied += read
                        if (size > 0) onProgress((copied.toFloat() / size).coerceIn(0f, 1f))
                    }
                }
            }
            target.delete()
            if (!partial.renameTo(target)) throw ModelImportException("Couldn't save the model.")
        } finally {
            partial.delete()
        }
        refresh()
        find(target.path) ?: throw ModelImportException("Couldn't save the model.")
    }

    fun delete(model: LocalModel) {
        File(model.path).delete()
        refresh()
    }

    private fun refresh() {
        _models.value = scan()
    }

    private fun scan(): List<LocalModel> =
        dir.listFiles { f -> f.isFile && f.extension.equals(EXTENSION, ignoreCase = true) }
            .orEmpty()
            .map { LocalModel(path = it.path, name = displayName(it.name), sizeBytes = it.length()) }
            .sortedBy { it.name.lowercase() }

    companion object {
        const val EXTENSION = "litertlm"
        private const val FREE_SPACE_MARGIN = 200L shl 20

        fun gigabytes(bytes: Long): String = "%.1f GB".format(bytes / 1e9)
    }
}
