package com.rgfs.chatui.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY id")
    suspend fun messages(chatId: Long): List<MessageEntity>

    /** Episodes and chapters still in use, oldest first. */
    @Query("SELECT * FROM episodes WHERE chatId = :chatId AND supersededBy IS NULL ORDER BY fromTurn")
    suspend fun activeEpisodes(chatId: Long): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE chatId = :chatId AND supersededBy IS NULL ORDER BY fromTurn")
    fun observeActiveEpisodes(chatId: Long): Flow<List<EpisodeEntity>>

    @Insert
    suspend fun insertEpisode(episode: EpisodeEntity): Long

    @Query("UPDATE episodes SET supersededBy = :chapterId WHERE id IN (:ids)")
    suspend fun supersedeEpisodes(ids: List<Long>, chapterId: Long)

    @Query("SELECT * FROM facts WHERE chatId = :chatId AND supersededBy IS NULL ORDER BY sourceTurn, id")
    suspend fun activeFacts(chatId: Long): List<FactEntity>

    @Query("SELECT * FROM facts WHERE chatId = :chatId AND supersededBy IS NULL ORDER BY sourceTurn, id")
    fun observeActiveFacts(chatId: Long): Flow<List<FactEntity>>

    @Insert
    suspend fun insertFact(fact: FactEntity): Long

    @Query("UPDATE facts SET supersededBy = :newId WHERE chatId = :chatId AND subject = :subject AND supersededBy IS NULL AND id != :newId")
    suspend fun supersedeFacts(chatId: Long, subject: String, newId: Long)

    /** Old messages of a chat matching an FTS query, up to [maxId], in a time range; newest first. */
    @Query(
        """
        SELECT m.* FROM messages_fts
        JOIN messages m ON m.id = messages_fts.rowid
        WHERE messages_fts MATCH :match AND m.chatId = :chatId AND m.id <= :maxId
          AND m.createdAt BETWEEN :from AND :to
        ORDER BY m.id DESC
        LIMIT :limit
        """,
    )
    suspend fun searchTurns(chatId: Long, match: String, maxId: Long, from: Long, to: Long, limit: Int): List<MessageEntity>

    /** Old messages of a chat in a time range, up to [maxId]; oldest first. */
    @Query("SELECT * FROM messages WHERE chatId = :chatId AND id <= :maxId AND createdAt BETWEEN :from AND :to ORDER BY id LIMIT :limit")
    suspend fun turnsBetween(chatId: Long, maxId: Long, from: Long, to: Long, limit: Int): List<MessageEntity>
}
