package com.rgfs.chatui.kiwix

import android.net.Uri
import com.rgfs.chatui.data.ZimEntity
import kotlinx.coroutines.flow.StateFlow

/** A search result: an article in one of the library's ZIM files. */
data class LibraryHit(val zimId: Long, val path: String, val title: String, val snippet: String?, val score: Int)

/** One file of an article (the page itself, or an image or stylesheet it uses). */
class Resource(val mimeType: String, val data: ByteArray)

class LibraryException(message: String) : Exception(message)

/** The user's offline libraries. [KiwixLibrary] is the real one; tests use a fake. */
interface OfflineLibrary {
    /** Every ZIM file added, enabled or not. */
    val files: StateFlow<List<ZimEntity>>

    /** False if the native library can't load on this device. */
    val available: Boolean

    /** How far a picked file has been copied into the app, 0 to 1, or null when nothing is being copied. */
    val copying: StateFlow<Float?> get() = NotCopying

    suspend fun add(uri: Uri): ZimEntity
    suspend fun remove(file: ZimEntity)
    suspend fun setEnabled(file: ZimEntity, enabled: Boolean)

    /** Full-text search over the enabled files, best first. */
    suspend fun search(query: String, limit: Int): List<LibraryHit>

    /** An article's HTML, following redirects. Null if it isn't there. */
    suspend fun article(zimId: Long, path: String): Resource?

    /** Any file in a ZIM, for the article reader. */
    suspend fun resource(zimId: Long, path: String): Resource?

    /** The path of a ZIM's main page, if it has one. */
    suspend fun mainPage(zimId: Long): String?
}

private val NotCopying: StateFlow<Float?> = kotlinx.coroutines.flow.MutableStateFlow(null)
