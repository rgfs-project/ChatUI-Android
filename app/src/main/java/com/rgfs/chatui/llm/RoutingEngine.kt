package com.rgfs.chatui.llm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * One engine to the rest of the app: `.gguf` files go to llama.cpp, `claude:` models to the
 * Claude API, `server:` models to a server on the network, everything else to LiteRT-LM. Only
 * one model is loaded at a time; switching runtimes unloads the other.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutingEngine(
    private val liteRt: LlmEngine,
    private val llama: LlmEngine,
    private val claude: LlmEngine? = null,
    private val server: LlmEngine? = null,
) : LlmEngine {
    private val current = MutableStateFlow(liteRt)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + com.rgfs.chatui.util.Failures.logOnly)

    override val state: StateFlow<EngineState> =
        current.flatMapLatest { it.state }.stateIn(scope, SharingStarted.Eagerly, liteRt.state.value)

    override val estimator: TokenEstimator get() = current.value.estimator
    override val lastStats: GenerationStats? get() = current.value.lastStats
    override val runtimeName: String get() = current.value.runtimeName

    fun engineFor(model: LocalModel): LlmEngine = when {
        model.path.startsWith(CLAUDE) && claude != null -> claude
        model.path.startsWith(SERVER) && server != null -> server
        model.path.endsWith(".gguf", ignoreCase = true) -> llama
        else -> liteRt
    }

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) {
        val next = engineFor(model)
        val previous = current.value
        if (previous !== next) previous.unload()
        current.value = next
        next.load(model, preferGpu, contextTokens)
    }

    override suspend fun unload() = current.value.unload()

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> =
        current.value.reply(history, prompt, options)

    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String =
        current.value.complete(system, prompt, maxOutputTokens, sampling)

    override suspend fun transcribe(wav: ByteArray): String = current.value.transcribe(wav)

    companion object {
        const val CLAUDE = "claude:"
        const val SERVER = "server:"
    }
}
