package com.rgfs.chatui.attachments

import android.graphics.Bitmap
import android.net.Uri
import com.rgfs.chatui.data.AttachmentDao
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.data.AttachmentInChat
import kotlinx.coroutines.flow.Flow

/** Attached and created files: their records in Room and their bytes in [store]. */
class Attachments(private val store: AttachmentStore, private val dao: AttachmentDao) {
    fun forChat(chatId: Long): Flow<List<AttachmentEntity>> = dao.observeForChat(chatId)
    val all: Flow<List<AttachmentInChat>> = dao.observeAll()

    suspend fun import(uri: Uri, temporary: Boolean) = store.import(uri, temporary)
    suspend fun importPhoto(bitmap: Bitmap, temporary: Boolean) = store.importPhoto(bitmap, temporary)
    suspend fun create(name: String, content: String, temporary: Boolean) = store.create(name, content, temporary)
    suspend fun bytes(attachment: AttachmentEntity) = store.bytes(attachment)
    suspend fun discard(attachment: AttachmentEntity) = store.discard(attachment)

    /** Records [attachments] as belonging to the saved message [messageId]. */
    suspend fun save(messageId: Long, attachments: List<AttachmentEntity>) {
        attachments.forEach { dao.insert(it.copy(id = 0, messageId = messageId)) }
    }

    /** Deletes one attachment and its file. */
    suspend fun delete(attachment: AttachmentEntity) {
        dao.delete(attachment.id)
        store.discard(attachment)
    }

    /** Removes files left behind by deleted chats, and those of temporary chats. */
    suspend fun cleanUp() {
        store.prune(dao.paths())
        store.clearTemporary()
    }
}
