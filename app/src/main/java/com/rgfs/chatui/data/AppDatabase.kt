package com.rgfs.chatui.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, ChatEntity::class, MessageEntity::class, MessageFts::class, EpisodeEntity::class, FactEntity::class, ZimEntity::class, MemoryEntity::class, AttachmentEntity::class],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        // 2: messages.reasoningMs for "Thought for Ns".
        AutoMigration(from = 1, to = 2),
        // 3: episodes and facts for Ledger compaction.
        AutoMigration(from = 2, to = 3),
        // 4: the offline library's ZIM files, and the sources a reply drew on.
        AutoMigration(from = 3, to = 4),
        // 5: the tools a reply used.
        AutoMigration(from = 4, to = 5),
        // 6: memories.
        AutoMigration(from = 5, to = 6),
        // Version 7: attached and created files.
        AutoMigration(from = 6, to = 7),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun zimDao(): ZimDao
    abstract fun memoryDao(): MemoryDao
    abstract fun attachmentDao(): AttachmentDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "chatui.db").build()
    }
}
