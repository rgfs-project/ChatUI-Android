package com.rgfs.chatui.data

import kotlinx.coroutines.flow.Flow

class ChatRepository(private val dao: ChatDao) {
    val chats: Flow<List<ChatListItem>> = dao.observeChats()
    val folders: Flow<List<FolderEntity>> = dao.observeFolders()

    fun messages(chatId: Long): Flow<List<MessageEntity>> = dao.observeMessages(chatId)
    fun chat(chatId: Long): Flow<ChatEntity?> = dao.observeChat(chatId)

    suspend fun createChat(firstMessage: String): Long {
        val now = System.currentTimeMillis()
        return dao.insertChat(ChatEntity(title = titleFrom(firstMessage), createdAt = now, updatedAt = now))
    }

    suspend fun addMessage(
        chatId: Long,
        role: String,
        text: String,
        reasoning: String? = null,
        model: String? = null,
        reasoningMs: Long? = null,
        sources: List<Source> = emptyList(),
        activity: List<String> = emptyList(),
    ): Long {
        val now = System.currentTimeMillis()
        val id = dao.insertMessage(
            MessageEntity(chatId = chatId, role = role, text = text, reasoning = reasoning, reasoningMs = reasoningMs, model = model, createdAt = now, sources = Source.encode(sources), activity = activity.takeIf { it.isNotEmpty() }?.joinToString("\n")),
        )
        dao.touch(chatId, now)
        return id
    }

    suspend fun deleteMessage(id: Long) = dao.deleteMessage(id)

    /** Rewrites a message and forgets everything after it, so the chat goes on from there. */
    suspend fun editMessage(chatId: Long, id: Long, text: String) {
        dao.deleteMessagesAfter(chatId, id)
        dao.updateMessageText(id, text)
        dao.touch(chatId, System.currentTimeMillis())
    }
    suspend fun rename(chatId: Long, title: String) = dao.rename(chatId, title.trim().ifEmpty { "Untitled chat" })
    suspend fun setPinned(chatId: Long, pinned: Boolean) = dao.setPinned(chatId, pinned)
    suspend fun moveToFolder(chatId: Long, folderId: Long?) = dao.moveToFolder(chatId, folderId)
    suspend fun deleteChat(chatId: Long) = dao.deleteChat(chatId)
    suspend fun deleteAllChats() = dao.deleteAllChats()

    suspend fun createFolder(name: String): Long =
        dao.insertFolder(FolderEntity(name = name.trim().ifEmpty { "New folder" }, createdAt = System.currentTimeMillis()))
    suspend fun renameFolder(id: Long, name: String) = dao.renameFolder(id, name.trim().ifEmpty { "Folder" })
    suspend fun deleteFolder(id: Long) = dao.deleteFolder(id)

    /** Searches chat titles and message text. One result per chat, title matches first. */
    suspend fun search(query: String): List<SearchHit> {
        val words = query.split(Regex("\\s+")).map { it.filter(Char::isLetterOrDigit) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val match = words.joinToString(" ") { "$it*" }
        val like = "%" + query.trim().replace("%", "").replace("_", "") + "%"
        return dao.search(like, match).distinctBy { it.chatId }
    }

    companion object {
        /** A provisional title from the first message; a model-written title can replace it later. */
        fun titleFrom(text: String): String {
            val line = text.trim().lineSequence().firstOrNull().orEmpty().replace(Regex("\\s+"), " ")
            return when {
                line.isEmpty() -> "New chat"
                line.length <= 48 -> line
                else -> line.take(48).substringBeforeLast(' ').ifEmpty { line.take(48) } + "…"
            }
        }
    }
}
