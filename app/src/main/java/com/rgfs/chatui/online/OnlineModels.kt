package com.rgfs.chatui.online

import com.rgfs.chatui.data.Settings
import com.rgfs.chatui.llm.LocalModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The online models to offer while online features are on: Claude once a key is saved, and the
 * models a configured server lists. [serverError] says why a server's models are missing.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OnlineModels(
    settings: Flow<Settings>,
    secrets: Secrets,
    scope: CoroutineScope,
    private val listServer: (String) -> List<String> = ServerEngine::listModels,
    publish: (List<LocalModel>) -> Unit,
) {
    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    init {
        combine(settings, secrets.saved) { s, saved -> Triple(s.online, s.serverUrl, Secrets.CLAUDE_API_KEY in saved) }
            .distinctUntilChanged()
            .mapLatest { (online, url, hasKey) ->
                if (!online) return@mapLatest emptyList()
                buildList {
                    if (hasKey) add(ClaudeEngine.MODEL)
                    if (!url.isNullOrBlank()) addAll(serverModels(url))
                }
            }
            .onEach(publish)
            .launchIn(scope)
    }

    private suspend fun serverModels(url: String): List<LocalModel> = withContext(Dispatchers.IO) {
        try {
            val ids = listServer(url)
            _serverError.value = if (ids.isEmpty()) "The server lists no models." else null
            ids.map { LocalModel(ServerEngine.pathOf(url, it), "${it.substringAfterLast('/').removeSuffix(".gguf")} · ${ServerEngine.normalize(url).substringAfter("://")}", 0) }
        } catch (e: IOException) {
            _serverError.value = "Couldn't reach the server: ${e.message}"
            emptyList()
        } catch (e: Exception) {
            _serverError.value = "That doesn't look like an OpenAI-compatible server."
            emptyList()
        }
    }
}
