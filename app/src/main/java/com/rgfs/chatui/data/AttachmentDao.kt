package com.rgfs.chatui.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AttachmentDao {
    @Query("SELECT a.* FROM attachments a JOIN messages m ON a.messageId = m.id WHERE m.chatId = :chatId ORDER BY a.id")
    fun observeForChat(chatId: Long): Flow<List<AttachmentEntity>>

    @Query(
        "SELECT a.*, c.id AS chatId, c.title AS chatTitle FROM attachments a " +
            "JOIN messages m ON a.messageId = m.id JOIN chats c ON m.chatId = c.id ORDER BY a.createdAt DESC, a.id DESC",
    )
    fun observeAll(): Flow<List<AttachmentInChat>>

    @Insert
    suspend fun insert(attachment: AttachmentEntity): Long

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT path FROM attachments")
    suspend fun paths(): List<String>
}
