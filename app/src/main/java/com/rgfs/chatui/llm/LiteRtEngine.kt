package com.rgfs.chatui.llm

import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import com.google.ai.edge.litertlm.Backend as LiteRtBackend

/**
 * [LlmEngine] on Google's LiteRT-LM. The GPU is tried first (prefill is several times faster there);
 * phones without a usable GPU driver fall back to the CPU.
 *
 * A LiteRT-LM conversation keeps its KV cache between turns, so the open conversation is reused when
 * the next reply continues the same history; anything else (another chat, Regenerate, trimmed
 * history, Stop) starts a fresh conversation from the saved turns.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiteRtEngine(
    private val cacheDir: File,
    /** The context window. Phones run small ones for speed and memory, see PLAN.md. */
    private val contextTokens: Int = DEFAULT_CONTEXT_TOKENS,
) : LlmEngine {
    private val _state = MutableStateFlow<EngineState>(EngineState.NoModel)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    /** Native calls run one at a time on their own thread. */
    private val native = Dispatchers.IO.limitedParallelism(1)

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var conversationKey: ConversationKey? = null

    private data class ConversationKey(val history: List<Turn>, val sampling: Sampling?)

    override suspend fun load(model: LocalModel, preferGpu: Boolean) = withContext(native) {
        closeAll()
        _state.value = EngineState.Loading(model)
        if (!File(model.path).canRead()) {
            _state.value = EngineState.Failed(model, "The model file is missing. Add it again from the model menu.")
            return@withContext
        }
        val supportsThinking = try {
            ModelInfo.from(model.path).use { (it as? ModelInfo.Llm)?.supportsThinking() == true }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            _state.value = EngineState.Failed(model, "This file isn't a LiteRT-LM model (${t.message ?: t.javaClass.simpleName}).")
            return@withContext
        }
        var lastError: Throwable? = null
        for (backend in if (preferGpu) listOf(Backend.Gpu, Backend.Cpu) else listOf(Backend.Cpu)) {
            try {
                val candidate = Engine(
                    EngineConfig(
                        modelPath = model.path,
                        backend = if (backend == Backend.Gpu) LiteRtBackend.GPU() else LiteRtBackend.CPU(),
                        maxNumTokens = contextTokens,
                        // Compiled GPU programs are cached here, which makes the next load faster.
                        cacheDir = cacheDir.path,
                    ),
                )
                candidate.initialize()
                engine = candidate
                _state.value = EngineState.Ready(model, backend, supportsThinking)
                return@withContext
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // UnsatisfiedLinkError and driver errors included: try the next backend.
                lastError = t
            }
        }
        _state.value = EngineState.Failed(model, "Couldn't load the model: ${lastError?.message ?: lastError?.javaClass?.simpleName}")
    }

    override suspend fun unload() = withContext(native) {
        closeAll()
        _state.value = EngineState.NoModel
    }

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = flow {
        val ready = _state.value as? EngineState.Ready ?: error("No model is loaded.")
        val trimmed = ContextTrimmer.trim(history, prompt, budgetTokens = contextTokens - REPLY_RESERVE_TOKENS)
        val open = conversationFor(trimmed.history, options.sampling)
        val answer = StringBuilder()
        var finished = false
        try {
            open.sendMessageAsync(
                trimmed.prompt,
                repetitionPenaltyConfig = options.sampling?.presencePenalty?.let { RepetitionPenaltyConfig(presencePenalty = it) },
                thinkingConfig = if (ready.supportsThinking) ThinkingConfig(enableThinking = options.thinking) else null,
            ).collect { message ->
                message.channels[THOUGHT_CHANNEL]?.takeIf { it.isNotEmpty() }?.let { emit(ReplyEvent.Thought(it)) }
                val text = message.toString()
                if (text.isNotEmpty()) {
                    answer.append(text)
                    emit(ReplyEvent.Text(text))
                }
            }
            finished = true
        } finally {
            if (finished) {
                // The conversation now holds this exchange; the next reply can continue from it.
                conversationKey = ConversationKey(
                    trimmed.history + Turn(fromUser = true, trimmed.prompt) + Turn(fromUser = false, answer.toString()),
                    options.sampling,
                )
            } else {
                // Stopped or failed: LiteRT-LM can't roll a conversation back, so start clean next time.
                runCatching { open.cancelProcess() }
                closeConversation()
            }
        }
    }.flowOn(native)

    private fun conversationFor(history: List<Turn>, sampling: Sampling?): Conversation {
        val key = ConversationKey(history, sampling)
        conversation?.let { if (key == conversationKey && it.isAlive) return it }
        closeConversation()
        val loaded = engine ?: error("No model is loaded.")
        return loaded.createConversation(
            ConversationConfig(
                initialMessages = history.map { if (it.fromUser) Message.user(it.text) else Message.model(it.text) },
                samplerConfig = sampling?.let { SamplerConfig(topK = it.topK, topP = it.topP, temperature = it.temperature) },
            ),
        ).also {
            conversation = it
            conversationKey = key
        }
    }

    private fun closeConversation() {
        conversation?.let { runCatching { it.close() } }
        conversation = null
        conversationKey = null
    }

    private fun closeAll() {
        closeConversation()
        engine?.let { runCatching { it.close() } }
        engine = null
    }

    companion object {
        const val DEFAULT_CONTEXT_TOKENS = 4096

        /** Room kept free for the reply (thinking included). */
        const val REPLY_RESERVE_TOKENS = 1024

        /** LiteRT-LM streams reasoning in this channel, separate from the answer. */
        private const val THOUGHT_CHANNEL = "thought"
    }
}
