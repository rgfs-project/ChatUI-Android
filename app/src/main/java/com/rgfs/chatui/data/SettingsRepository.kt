package com.rgfs.chatui.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    /** The model file to load at start, or null before one is added. */
    val modelPath: String? = null,
    /** Run the model on the GPU when the phone supports it, else the CPU. */
    val useGpu: Boolean = true,
    /** Let models that can reason think before they answer. */
    val thinking: Boolean = false,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val modelPath = stringPreferencesKey("model_path")
        val useGpu = booleanPreferencesKey("use_gpu")
        val thinking = booleanPreferencesKey("thinking")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { prefs ->
        Settings(
            themeMode = prefs[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.System,
            dynamicColor = prefs[Keys.dynamicColor] ?: true,
            modelPath = prefs[Keys.modelPath],
            useGpu = prefs[Keys.useGpu] ?: true,
            thinking = prefs[Keys.thinking] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.dynamicColor] = enabled }
    suspend fun setModelPath(path: String?) = context.dataStore.edit { if (path == null) it.remove(Keys.modelPath) else it[Keys.modelPath] = path }
    suspend fun setUseGpu(enabled: Boolean) = context.dataStore.edit { it[Keys.useGpu] = enabled }
    suspend fun setThinking(enabled: Boolean) = context.dataStore.edit { it[Keys.thinking] = enabled }
}
