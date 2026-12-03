package com.rgfs.chatui

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.rgfs.chatui.attachments.AttachmentStore
import com.rgfs.chatui.attachments.Attachments
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.SettingsRepository
import com.rgfs.chatui.kiwix.KiwixLibrary
import com.rgfs.chatui.kiwix.OfflineLibrary
import com.rgfs.chatui.ledger.Compactor
import com.rgfs.chatui.ledger.Ledger
import com.rgfs.chatui.memory.Memory
import com.rgfs.chatui.llm.LiteRtEngine
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.ModelStore

/** Holds the app-wide singletons. Small enough that a DI framework isn't needed. */
class ChatApplication : Application() {
    val database by lazy { AppDatabase.create(this) }
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }

    /** The loaded model lives as long as the app, not a screen. */
    val llmEngine: LlmEngine by lazy { LiteRtEngine(cacheDir) }
    val modelStore by lazy { ModelStore(this) }
    val ledger by lazy { Ledger(database.ledgerDao()) }
    val compactor by lazy { Compactor(database.ledgerDao(), llmEngine) }

    /** Offline libraries (Kiwix ZIM files). */
    val offlineLibrary: OfflineLibrary by lazy { KiwixLibrary(this, database.zimDao()) }
    val memory by lazy { Memory(database.memoryDao()) }
    val attachments by lazy { Attachments(AttachmentStore(this), database.attachmentDao()) }

    override fun onCreate() {
        super.onCreate()
        // Files of deleted chats and of last session's temporary chats.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { attachments.cleanUp() } }
    }
}
