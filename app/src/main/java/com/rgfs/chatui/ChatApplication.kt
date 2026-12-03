package com.rgfs.chatui

import android.app.Application
import android.net.Uri
import com.rgfs.chatui.online.ClaudeEngine
import com.rgfs.chatui.online.Downloads
import com.rgfs.chatui.online.KeystoreSecrets
import com.rgfs.chatui.online.KiwixCatalog
import com.rgfs.chatui.online.OnlineModels
import com.rgfs.chatui.online.Secrets
import com.rgfs.chatui.online.ServerEngine
import com.rgfs.chatui.online.WebSearch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import android.os.Debug
import com.rgfs.chatui.benchmark.Benchmark
import com.rgfs.chatui.benchmark.BenchmarkStore
import java.io.File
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
import com.rgfs.chatui.llm.RoutingEngine
import com.rgfs.chatui.llm.llama.LlamaEngine
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.ModelStore

/** Holds the app-wide singletons. Small enough that a DI framework isn't needed. */
class ChatApplication : Application() {
    val database by lazy { AppDatabase.create(this) }
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }

    /** The loaded model lives as long as the app, not a screen. */
    val llmEngine: LlmEngine by lazy {
        RoutingEngine(
            LiteRtEngine(cacheDir),
            LlamaEngine(applicationInfo.nativeLibraryDir.orEmpty()),
            claude = ClaudeEngine(secrets, online = { online.value }),
            server = ServerEngine(online = { online.value }),
        )
    }
    val modelStore by lazy { ModelStore(this) }
    val ledger by lazy { Ledger(database.ledgerDao()) }
    val compactor by lazy { Compactor(database.ledgerDao(), llmEngine) }

    /** Offline libraries (Kiwix ZIM files). */
    val offlineLibrary: OfflineLibrary by lazy { KiwixLibrary(this, database.zimDao()) }
    val memory by lazy { Memory(database.memoryDao()) }
    val attachments by lazy { Attachments(AttachmentStore(this), database.attachmentDao()) }
    val benchmarkStore by lazy { BenchmarkStore(File(filesDir, "benchmark.json")) }
    val benchmark by lazy {
        Benchmark(llmEngine, memoryMb = {
            val info = Debug.MemoryInfo()
            Debug.getMemoryInfo(info)
            info.totalPss / 1024
        })
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + com.rgfs.chatui.util.Failures.logOnly)

    /** Online add-ons are on. Off, nothing in the app opens a connection. */
    val online: StateFlow<Boolean> by lazy { settingsRepository.settings.map { it.online }.stateIn(appScope, SharingStarted.Eagerly, false) }
    val secrets: Secrets by lazy { KeystoreSecrets(this) }
    val webSearch by lazy { WebSearch() }
    val kiwixCatalog by lazy { KiwixCatalog() }
    val onlineModels by lazy { OnlineModels(settingsRepository.settings, secrets, appScope) { modelStore.setRemote(it) } }
    val downloads by lazy {
        Downloads(this) { file ->
            if (file.extension.equals("zim", ignoreCase = true)) {
                appScope.launch { runCatching { offlineLibrary.add(Uri.fromFile(file)) } }
            } else {
                modelStore.rescan()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        onlineModels
        // Files of deleted chats and of last session's temporary chats.
        CoroutineScope(SupervisorJob() + Dispatchers.IO + com.rgfs.chatui.util.Failures.logOnly).launch { runCatching { attachments.cleanUp() } }
    }
}
