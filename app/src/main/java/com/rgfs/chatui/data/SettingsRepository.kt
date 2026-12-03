package com.rgfs.chatui.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.catch
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    /** The model file to load at start, or null before one is added. */
    val modelPath: String? = null,
    /** Run the model on the GPU when the phone supports it, else the CPU. */
    val useGpu: Boolean = true,
    /** Let models that can reason think before they answer. */
    val thinking: Boolean = false,
    /** The context window in tokens. Bigger remembers more word for word but is slower and uses more memory. */
    val contextTokens: Int = 4096,
    /** Summarize older turns in the background once a chat nears the window. */
    val autoCompact: Boolean = true,
    /** Exchanges (a message and its reply) always kept word for word. */
    val recentExchanges: Int = 3,
    /** Search the offline library before answering. */
    val useLibrary: Boolean = true,
    /** Let models that support it call tools (library, chats, time, calculator). */
    val useTools: Boolean = true,
    /** Give the model what the user asked it to remember. */
    val useMemory: Boolean = true,
    /** Online add-ons (downloads, web search, Claude, a server). Off: the app never uses the network. */
    val online: Boolean = false,
    /** Search the web before answering (needs [online]). */
    val webSearch: Boolean = false,
    /** Download large files only over Wi-Fi. */
    val wifiOnly: Boolean = true,
    /** A ChatUI or OpenAI-compatible server on the network, or null. */
    val serverUrl: String? = null,
) {
    companion object {
        val CONTEXT_SIZES = listOf(4096, 8192, 16384, 32768)
        val RECENT_EXCHANGES = listOf(2, 3, 5, 8)
    }
}

// A damaged settings file is replaced with the defaults rather than stopping the app.
private val Context.dataStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val modelPath = stringPreferencesKey("model_path")
        val useGpu = booleanPreferencesKey("use_gpu")
        val thinking = booleanPreferencesKey("thinking")
        val contextTokens = intPreferencesKey("context_tokens")
        val autoCompact = booleanPreferencesKey("auto_compact")
        val recentExchanges = intPreferencesKey("recent_exchanges")
        val useLibrary = booleanPreferencesKey("use_library")
        val useTools = booleanPreferencesKey("use_tools")
        val useMemory = booleanPreferencesKey("use_memory")
        val online = booleanPreferencesKey("online")
        val webSearch = booleanPreferencesKey("web_search")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val serverUrl = stringPreferencesKey("server_url")
    }

    val settings: Flow<Settings> = context.dataStore.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }.map { prefs ->
        Settings(
            themeMode = prefs[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.System,
            dynamicColor = prefs[Keys.dynamicColor] ?: false,
            modelPath = prefs[Keys.modelPath],
            useGpu = prefs[Keys.useGpu] ?: true,
            thinking = prefs[Keys.thinking] ?: false,
            contextTokens = prefs[Keys.contextTokens]?.takeIf { it in Settings.CONTEXT_SIZES } ?: 4096,
            autoCompact = prefs[Keys.autoCompact] ?: true,
            recentExchanges = prefs[Keys.recentExchanges]?.takeIf { it in Settings.RECENT_EXCHANGES } ?: 3,
            useLibrary = prefs[Keys.useLibrary] ?: true,
            useTools = prefs[Keys.useTools] ?: true,
            useMemory = prefs[Keys.useMemory] ?: true,
            online = prefs[Keys.online] ?: false,
            webSearch = prefs[Keys.webSearch] ?: false,
            wifiOnly = prefs[Keys.wifiOnly] ?: true,
            serverUrl = prefs[Keys.serverUrl],
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.dynamicColor] = enabled }
    suspend fun setModelPath(path: String?) = context.dataStore.edit { if (path == null) it.remove(Keys.modelPath) else it[Keys.modelPath] = path }
    suspend fun setUseGpu(enabled: Boolean) = context.dataStore.edit { it[Keys.useGpu] = enabled }
    suspend fun setThinking(enabled: Boolean) = context.dataStore.edit { it[Keys.thinking] = enabled }
    suspend fun setContextTokens(tokens: Int) = context.dataStore.edit { it[Keys.contextTokens] = tokens }
    suspend fun setAutoCompact(enabled: Boolean) = context.dataStore.edit { it[Keys.autoCompact] = enabled }
    suspend fun setRecentExchanges(count: Int) = context.dataStore.edit { it[Keys.recentExchanges] = count }
    suspend fun setUseLibrary(enabled: Boolean) = context.dataStore.edit { it[Keys.useLibrary] = enabled }
    suspend fun setUseTools(enabled: Boolean) = context.dataStore.edit { it[Keys.useTools] = enabled }
    suspend fun setUseMemory(enabled: Boolean) = context.dataStore.edit { it[Keys.useMemory] = enabled }
    suspend fun setOnline(enabled: Boolean) = context.dataStore.edit { it[Keys.online] = enabled }
    suspend fun setWebSearch(enabled: Boolean) = context.dataStore.edit { it[Keys.webSearch] = enabled }
    suspend fun setWifiOnly(enabled: Boolean) = context.dataStore.edit { it[Keys.wifiOnly] = enabled }
    suspend fun setServerUrl(url: String?) = context.dataStore.edit { if (url.isNullOrBlank()) it.remove(Keys.serverUrl) else it[Keys.serverUrl] = url }
}
