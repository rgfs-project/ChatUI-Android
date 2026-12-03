package com.rgfs.chatui.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, ChatEntity::class, MessageEntity::class, MessageFts::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // 2: messages.reasoningMs for "Thought for Ns".
        AutoMigration(from = 1, to = 2),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "chatui.db").build()
    }
}
