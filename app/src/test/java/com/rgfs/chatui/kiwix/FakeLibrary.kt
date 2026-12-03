package com.rgfs.chatui.kiwix

import android.net.Uri
import com.rgfs.chatui.data.ZimEntity
import kotlinx.coroutines.flow.MutableStateFlow

/** An in-memory library: articles by path, found by any word of their title or text. */
class FakeLibrary(private val articles: Map<String, String> = emptyMap()) : OfflineLibrary {
    override val files = MutableStateFlow(
        if (articles.isEmpty()) emptyList() else listOf(ZimEntity(id = 1, uri = "content://zim/1", fileName = "wiki.zim", title = "Wikipedia", hasFullText = true, articleCount = articles.size, addedAt = 0)),
    )
    override val available = true
    val queries = mutableListOf<String>()

    override suspend fun add(uri: Uri): ZimEntity = error("not used")
    override suspend fun remove(file: ZimEntity) = Unit
    override suspend fun setEnabled(file: ZimEntity, enabled: Boolean) {
        files.value = files.value.map { if (it.id == file.id) it.copy(enabled = enabled) else it }
    }

    override suspend fun search(query: String, limit: Int): List<LibraryHit> {
        queries += query
        val words = query.lowercase().split(" ")
        return articles.entries
            .map { (path, html) -> path to words.count { it in html.lowercase() } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { (path, score) -> LibraryHit(1, path, path.replace('_', ' '), null, score) }
    }

    override suspend fun article(zimId: Long, path: String): Resource? =
        articles[path]?.let { Resource("text/html", it.toByteArray()) }

    override suspend fun resource(zimId: Long, path: String) = article(zimId, path)
    override suspend fun mainPage(zimId: Long): String? = articles.keys.firstOrNull()
}
