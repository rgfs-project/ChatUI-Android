package com.rgfs.chatui

import android.app.Application
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.SettingsRepository

/** Holds the app-wide singletons. Small enough that a DI framework isn't needed. */
class ChatApplication : Application() {
    val database by lazy { AppDatabase.create(this) }
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }
}
