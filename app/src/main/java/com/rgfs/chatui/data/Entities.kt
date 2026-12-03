package com.rgfs.chatui.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "folders",
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "chats",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("folderId"), Index("updatedAt")],
)
data class ChatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val folderId: Long? = null,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One message in a chat. This table is the canonical log: rows are added as the chat goes on and only
 * removed when the user deletes a message or chat. Compaction (step 4) never edits it.
 */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("chatId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long,
    /** "user" or "assistant". */
    val role: String,
    val text: String,
    /** Model reasoning, shown separately and never sent back to the model. */
    val reasoning: String? = null,
    /** How long the model reasoned before answering, in milliseconds. */
    val reasoningMs: Long? = null,
    /** Display name of the model that wrote an assistant message. */
    val model: String? = null,
    val createdAt: Long,
)

/** Full-text index over message text, kept in sync with [MessageEntity] by Room. */
@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "messages_fts")
data class MessageFts(
    @ColumnInfo(name = "text") val text: String,
)

/** A chat in the chat list, with its folder name. */
data class ChatListItem(
    val id: Long,
    val title: String,
    val folderId: Long?,
    val pinned: Boolean,
    val updatedAt: Long,
)

/** A search hit: a chat and a short excerpt around the match. */
data class SearchHit(
    val chatId: Long,
    val title: String,
    val snippet: String?,
)
