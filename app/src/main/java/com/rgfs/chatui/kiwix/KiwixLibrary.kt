package com.rgfs.chatui.kiwix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.rgfs.chatui.data.ZimDao
import com.rgfs.chatui.data.ZimEntity
import com.rgfs.chatui.llm.ModelStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.kiwix.libkiwix.JNIKiwix
import org.kiwix.libzim.Archive
import org.kiwix.libzim.FdInput
import org.kiwix.libzim.Query
import org.kiwix.libzim.Searcher

/**
 * ZIM files through libkiwix. A file stays where the user keeps it (Wikipedia is tens of
 * gigabytes): the app holds a persisted read permission and opens it by file descriptor.
 * Native calls run one at a time on their own thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KiwixLibrary(private val context: Context, private val dao: ZimDao) : OfflineLibrary {
    private val native = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.rgfs.chatui.util.Failures.logOnly)

    override val files: StateFlow<List<ZimEntity>> = dao.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val available: Boolean by lazy {
        // Loads libzim, libkiwix and their JNI wrappers.
        runCatching { JNIKiwix(context) }.isSuccess
    }

    private class Open(val archive: Archive, val descriptor: ParcelFileDescriptor)

    private val open = mutableMapOf<Long, Open>()

    override suspend fun add(uri: Uri): ZimEntity = withContext(native) {
        if (!available) throw LibraryException("Offline libraries aren't supported on this phone.")
        dao.byUri(uri.toString())?.let { return@withContext it }
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = displayName(uri) ?: uri.lastPathSegment ?: "Library"
        if (!name.endsWith(".zim", ignoreCase = true)) {
            release(uri)
            throw LibraryException("Choose a .zim file. “$name” isn't one.")
        }
        // libzim reopens the file by path rather than reading the descriptor it's given, and Android
        // won't let an app reopen someone else's non-media file that way. If that fails, copy the file
        // into the app's own library folder, which it can always open, and keep the copy.
        var stored = uri
        val opened = try {
            openArchive(uri)
        } catch (e: Exception) {
            if (uri.scheme == "file") {
                release(uri)
                throw LibraryException("Couldn't open “$name”: ${e.message ?: e.javaClass.simpleName}")
            }
            val copy = try {
                copyIn(uri, name)
            } catch (c: CancellationException) {
                throw c
            } catch (c: Exception) {
                release(uri)
                throw LibraryException("Couldn't copy “$name” into the app: ${c.message ?: c.javaClass.simpleName}")
            }
            release(uri)
            stored = Uri.fromFile(copy)
            try {
                openArchive(stored)
            } catch (o: Exception) {
                copy.delete()
                throw LibraryException("Couldn't open “$name”: ${o.message ?: o.javaClass.simpleName}")
            }
        }
        dao.byUri(stored.toString())?.let {
            runCatching { opened.archive.dispose() }
            runCatching { opened.descriptor.close() }
            return@withContext it
        }
        val archive = opened.archive
        val entity = ZimEntity(
            uri = stored.toString(),
            fileName = name,
            title = metadata(archive, "Title") ?: name.removeSuffix(".zim"),
            description = metadata(archive, "Description"),
            language = metadata(archive, "Language"),
            articleCount = runCatching { archive.articleCount }.getOrDefault(0),
            sizeBytes = opened.descriptor.statSize.coerceAtLeast(0),
            hasFullText = runCatching { archive.hasFulltextIndex() }.getOrDefault(false),
            addedAt = System.currentTimeMillis(),
        )
        val id = dao.insert(entity)
        open[id] = opened
        entity.copy(id = id)
    }

    override suspend fun remove(file: ZimEntity) = withContext(native) {
        close(file.id)
        dao.delete(file.id)
        val uri = Uri.parse(file.uri)
        release(uri)
        // A library the app downloaded is the app's own file: removing it frees the space.
        val own = context.getExternalFilesDir(null)?.path
        if (uri.scheme == "file" && own != null && uri.path?.startsWith(own) == true) java.io.File(uri.path!!).delete()
    }

    override suspend fun setEnabled(file: ZimEntity, enabled: Boolean) = dao.setEnabled(file.id, enabled)

    override suspend fun search(query: String, limit: Int): List<LibraryHit> = withContext(native) {
        if (!available || query.isBlank()) return@withContext emptyList()
        val targets = dao.all().filter { it.enabled && it.hasFullText }.mapNotNull { f -> archive(f.id)?.let { f.id to it } }
        if (targets.isEmpty()) return@withContext emptyList()
        val searcher = Searcher(targets.map { it.second }.toTypedArray())
        val q = Query(query)
        try {
            val search = searcher.search(q)
            val results = search.getResults(0, limit)
            val hits = mutableListOf<LibraryHit>()
            try {
                while (results.hasNext()) {
                    // The getters describe the result that next() returns and moves past.
                    val fileIndex = runCatching { results.fileIndex }.getOrDefault(0)
                    val snippet = runCatching { results.snippet }.getOrNull()?.let(HtmlText::toPlain)?.takeIf { it.isNotBlank() }
                    val score = runCatching { results.score }.getOrDefault(0)
                    val entry = results.next()
                    hits += LibraryHit(
                        zimId = targets.getOrNull(fileIndex)?.first ?: targets.first().first,
                        path = entry.path,
                        title = entry.title,
                        snippet = snippet,
                        score = score,
                    )
                }
            } finally {
                results.dispose()
                search.dispose()
            }
            hits
        } finally {
            q.dispose()
            searcher.dispose()
        }
    }

    override suspend fun article(zimId: Long, path: String): Resource? = withContext(native) {
        val archive = archive(zimId) ?: return@withContext null
        runCatching {
            val entry = archive.getEntryByPath(path)
            val item = entry.getItem(true)
            Resource(item.mimetype, item.data.data)
        }.getOrNull()
    }

    override suspend fun resource(zimId: Long, path: String): Resource? = article(zimId, path)

    override suspend fun mainPage(zimId: Long): String? = withContext(native) {
        val archive = archive(zimId) ?: return@withContext null
        runCatching { archive.mainEntry.getItem(true).path }.getOrNull()
    }

    private suspend fun archive(id: Long): Archive? {
        open[id]?.let { return it.archive }
        val file = dao.all().firstOrNull { it.id == id } ?: return null
        return runCatching { openArchive(Uri.parse(file.uri)) }.getOrNull()?.also { open[id] = it }?.archive
    }

    private val copyProgress = MutableStateFlow<Float?>(null)
    override val copying: StateFlow<Float?> = copyProgress

    /** Copies a picked file into the app's library folder, reporting progress; removes a partial copy on failure. */
    private suspend fun copyIn(uri: Uri, name: String): File = withContext(Dispatchers.IO) {
        val dir = context.getExternalFilesDir("libraries")?.apply { mkdirs() } ?: throw LibraryException("No storage for libraries.")
        val target = File(dir, name.replace('/', '_'))
        val partial = File(dir, "${target.name}.part")
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        if (size > 0 && dir.usableSpace < size + 64L * 1024 * 1024) {
            throw LibraryException("Not enough free space. It needs ${ModelStore.gigabytes(size)}.")
        }
        copyProgress.value = 0f
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw LibraryException("Couldn't read the file.")
            input.use { src ->
                partial.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 20)
                    var copied = 0L
                    while (true) {
                        ensureActive()
                        val n = src.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        copied += n
                        if (size > 0) copyProgress.value = (copied.toFloat() / size).coerceIn(0f, 1f)
                    }
                }
            }
            if (!partial.renameTo(target)) throw LibraryException("Couldn't save the copy.")
            target
        } catch (e: Throwable) {
            partial.delete()
            throw e
        } finally {
            copyProgress.value = null
        }
    }

    private fun openArchive(uri: Uri): Open {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: throw LibraryException("Couldn't open the file.")
        try {
            val archive = Archive(FdInput(descriptor.fileDescriptor, 0, descriptor.statSize))
            return Open(archive, descriptor)
        } catch (e: Throwable) {
            descriptor.close()
            throw e
        }
    }

    private fun close(id: Long) {
        open.remove(id)?.let {
            runCatching { it.archive.dispose() }
            runCatching { it.descriptor.close() }
        }
    }

    private fun release(uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun metadata(archive: Archive, key: String): String? =
        runCatching { archive.getMetadata(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
}
