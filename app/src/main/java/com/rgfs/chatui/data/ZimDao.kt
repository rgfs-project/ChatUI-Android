package com.rgfs.chatui.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ZimDao {
    @Query("SELECT * FROM zim_files ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<ZimEntity>>

    @Query("SELECT * FROM zim_files ORDER BY title COLLATE NOCASE")
    suspend fun all(): List<ZimEntity>

    @Query("SELECT * FROM zim_files WHERE uri = :uri")
    suspend fun byUri(uri: String): ZimEntity?

    @Insert
    suspend fun insert(file: ZimEntity): Long

    @Query("UPDATE zim_files SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM zim_files WHERE id = :id")
    suspend fun delete(id: Long)
}
