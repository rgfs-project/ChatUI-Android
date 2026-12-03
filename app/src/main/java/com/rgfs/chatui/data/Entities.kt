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
    /** Offline-library articles the reply was given, one per line (see [Source]). */
    val sources: String? = null,
    /** What the model did with tools while it answered, one line each ("Checked the time"). */
    val activity: String? = null,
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

/**
 * One block of old turns, summarized once when it left the recent window (Ledger L2). Never edited:
 * a chapter replaces old episodes by pointing them at itself with [supersededBy]; the episodes stay.
 */
@Entity(
    tableName = "episodes",
    foreignKeys = [ForeignKey(entity = ChatEntity::class, parentColumns = ["id"], childColumns = ["chatId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("chatId")],
)
data class EpisodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long,
    /** Turn numbers (1-based message positions in the chat), inclusive. */
    val fromTurn: Int,
    val toTurn: Int,
    /** The same range as message ids, which never shift. */
    val fromMessageId: Long,
    val toMessageId: Long,
    /** When the first turn of the block was written. */
    val startedAt: Long,
    val summary: String,
    /** Picked sentences instead of a model-written summary (the fallback). */
    val extractive: Boolean = false,
    /** A chapter: written from the raw turns of several old episodes. */
    val chapter: Boolean = false,
    /** The chapter that now covers this episode, if any. */
    val supersededBy: Long? = null,
    val createdAt: Long,
)

/** One line of the fact sheet (Ledger L1), with the turn it came from. */
@Entity(
    tableName = "facts",
    foreignKeys = [ForeignKey(entity = ChatEntity::class, parentColumns = ["id"], childColumns = ["chatId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("chatId")],
)
data class FactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long,
    /** "fact", "decision", "preference" or "question". */
    val type: String,
    /** What the fact is about, lowercased; a newer fact on the same subject supersedes this one. */
    val subject: String,
    val text: String,
    val sourceTurn: Int,
    val supersededBy: Long? = null,
    val createdAt: Long,
)

/** A ZIM file (an offline library such as Wikipedia) the user added. It stays where it is. */
@Entity(tableName = "zim_files")
data class ZimEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The document the user picked, with a persisted read permission. */
    val uri: String,
    val fileName: String,
    val title: String,
    val description: String? = null,
    val language: String? = null,
    val articleCount: Int = 0,
    val sizeBytes: Long = 0,
    val hasFullText: Boolean = false,
    /** Searched before replies when the Library chip is on. */
    val enabled: Boolean = true,
    val addedAt: Long,
)

/** An article a reply drew on. */
data class Source(val zimId: Long, val path: String, val title: String) {
    /** A web page found by web search; [path] is its address. */
    val isWeb: Boolean get() = zimId == WEB

    companion object {
        const val WEB = -1L

        fun encode(sources: List<Source>): String? =
            sources.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.zimId}\t${it.path}\t${it.title.replace('\n', ' ').replace('\t', ' ')}" }

        fun decode(text: String?): List<Source> =
            text.orEmpty().lines().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 3) null else parts[0].toLongOrNull()?.let { Source(it, parts[1], parts[2]) }
            }
    }
}

/** Something the user asked the app to remember across chats, in their own words. */
@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val createdAt: Long,
)

/**
 * A file that belongs to a message: an image or text file the user attached, or a file a reply
 * created with the create-file tool. The file itself lives in the app's own storage at [path].
 */
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val messageId: Long = 0,
    /** [KIND_IMAGE] or [KIND_TEXT]. */
    val kind: String,
    val name: String,
    val mime: String,
    val path: String,
    val sizeBytes: Long,
    /** A text file's contents (up to a limit), as the model reads them. */
    val text: String? = null,
    /** Written by a reply rather than attached by the user. */
    val createdByReply: Boolean = false,
    val createdAt: Long,
) {
    val isImage: Boolean get() = kind == KIND_IMAGE

    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_TEXT = "text"
    }
}

/** An attachment with the chat it is in, for the Files screen. */
data class AttachmentInChat(
    @androidx.room.Embedded val attachment: AttachmentEntity,
    val chatId: Long,
    val chatTitle: String,
)
