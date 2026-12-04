package com.rgfs.chatui.llm

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
 * the next reply continues the same history under the same system instruction; anything else
 * (another chat, Regenerate, a new summary, Stop) starts a fresh conversation from the saved turns.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalApi::class)
class LiteRtEngine(private val cacheDir: File) : LlmEngine {
    private val _state = MutableStateFlow<EngineState>(EngineState.NoModel)
    override val state: StateFlow<EngineState> = _state.asStateFlow()
    override val estimator = TokenEstimator()

    /** The context window. Phones run small ones for speed and memory, see PLAN.md. */
    private var contextTokens = LlmEngine.DEFAULT_CONTEXT_TOKENS

    /** Native calls run one at a time on their own thread. */
    private val native = Dispatchers.IO.limitedParallelism(1)

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var conversationKey: ConversationKey? = null

    private data class ConversationKey(val system: String?, val history: List<Turn>, val sampling: Sampling?, val tools: List<String>)

    @Volatile override var lastStats: GenerationStats? = null
        private set

    /** Where the open conversation's tool calls report to; replaced for each reply. */
    @Volatile private var toolEvents: Channel<ReplyEvent>? = null
    @Volatile private var toolbox: Toolbox? = null

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = withContext(native) {
        closeAll()
        estimator.reset()
        _state.value = EngineState.Loading(model)
        if (!File(model.path).canRead()) {
            _state.value = EngineState.Failed(model, "The model file is missing. Add it again from the model menu.")
            return@withContext
        }
        var modelLimit = 0
        var hasVision = false
        var hasAudio = false
        val supportsThinking = try {
            ModelInfo.from(model.path).use { info ->
                val llm = info as? ModelInfo.Llm
                modelLimit = llm?.let { runCatching { it.maxContextTokens() }.getOrNull() } ?: 0
                hasVision = runCatching { info.inputModalities().vision }.getOrDefault(false)
                hasAudio = runCatching { info.inputModalities().audio }.getOrDefault(false)
                llm?.supportsThinking() == true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            _state.value = EngineState.Failed(model, "This file isn't a LiteRT-LM model (${t.message ?: t.javaClass.simpleName}).")
            return@withContext
        }
        // Records prefill and decode speeds for the benchmark; it only times what runs anyway.
        runCatching { ExperimentalFlags.enableBenchmark = true }
        this@LiteRtEngine.contextTokens = if (modelLimit > 0) minOf(contextTokens, modelLimit) else contextTokens
        var lastError: Throwable? = null
        // With vision and hearing first when the model has them; if an encoder won't load (or
        // there isn't memory for it), the model without it is still useful.
        val senses = listOf(hasVision to hasAudio, hasVision to false, false to false).distinct()
        val attempts = (if (preferGpu) listOf(Backend.Gpu, Backend.Cpu) else listOf(Backend.Cpu))
            .flatMap { backend -> senses.map { (vision, audio) -> Triple(backend, vision, audio) } }
        for ((backend, vision, audio) in attempts) {
            try {
                val chosen = if (backend == Backend.Gpu) LiteRtBackend.GPU() else LiteRtBackend.CPU()
                val candidate = Engine(
                    EngineConfig(
                        modelPath = model.path,
                        backend = chosen,
                        visionBackend = if (vision) (if (backend == Backend.Gpu) LiteRtBackend.GPU() else LiteRtBackend.CPU()) else null,
                        // The audio encoder runs on the CPU, as in Google's own on-device samples.
                        audioBackend = if (audio) LiteRtBackend.CPU() else null,
                        maxNumTokens = this@LiteRtEngine.contextTokens,
                        maxNumImages = if (vision) MAX_IMAGES else null,
                        // Compiled GPU programs are cached here, which makes the next load faster.
                        cacheDir = cacheDir.path,
                    ),
                )
                candidate.initialize()
                engine = candidate
                _state.value = EngineState.Ready(model, backend, supportsThinking, this@LiteRtEngine.contextTokens, supportsImages = vision, supportsAudio = audio)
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

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = channelFlow {
        val ready = _state.value as? EngineState.Ready ?: error("No model is loaded.")
        val system = options.systemInstruction?.takeIf { it.isNotBlank() }
        val context = options.promptContext?.takeIf { it.isNotBlank() }
        // The ledger already fitted the chat into the window; this is the safety net.
        val budget = contextTokens - LlmEngine.REPLY_RESERVE_TOKENS -
            estimator.estimate(system.orEmpty()) - estimator.estimate(context.orEmpty())
        val trimmed = ContextTrimmer.trim(history, prompt, budgetTokens = budget.coerceAtLeast(MIN_BUDGET_TOKENS), estimator = estimator)
        val open = conversationFor(system, trimmed.history, options.sampling, options.tools)
        // Tool calls run on LiteRT-LM's callback thread; they report here.
        val events = Channel<ReplyEvent>(Channel.UNLIMITED)
        toolEvents = events
        toolbox = options.tools
        val forward = launch { events.receiveAsFlow().collect { send(it) } }
        val sent = if (context != null) "$context\n\n${trimmed.prompt}" else trimmed.prompt
        val answer = StringBuilder()
        var thought = false
        var finished = false
        try {
            val images = if (ready.supportsImages) options.images.take(MAX_IMAGES) else emptyList()
            val input = if (images.isEmpty()) {
                Contents.of(sent)
            } else {
                Contents.of(images.map { Content.ImageBytes(it) } + Content.Text(sent))
            }
            open.sendMessageAsync(
                input,
                repetitionPenaltyConfig = options.sampling?.presencePenalty?.let { RepetitionPenaltyConfig(presencePenalty = it) },
                thinkingConfig = if (ready.supportsThinking) ThinkingConfig(enableThinking = options.thinking) else null,
            ).collect { message ->
                message.channels[THOUGHT_CHANNEL]?.takeIf { it.isNotEmpty() }?.let {
                    thought = true
                    send(ReplyEvent.Thought(it))
                }
                val text = message.toString()
                if (text.isNotEmpty()) {
                    answer.append(text)
                    send(ReplyEvent.Text(text))
                }
            }
            finished = true
            lastStats = runCatching { open.getBenchmarkInfo() }.getOrNull()?.let { info ->
                GenerationStats(
                    promptTokens = info.lastPrefillTokenCount,
                    promptTokensPerSecond = info.lastPrefillTokensPerSecond,
                    replyTokens = info.lastDecodeTokenCount,
                    replyTokensPerSecond = info.lastDecodeTokensPerSecond,
                    timeToFirstTokenMs = info.timeToFirstTokenInSecond * 1000,
                )
            }
            val tokens = runCatching { open.getTokenCount() }.getOrDefault(0)
            if (tokens > 0) {
                // Reasoning tokens would skew the ratio, so only plain replies calibrate.
                if (!thought) {
                    val chars = system.orEmpty().length + trimmed.history.sumOf { it.text.length } + sent.length + answer.length
                    val turns = trimmed.history.size + 2
                    estimator.calibrate(chars, tokens - turns * ContextTrimmer.TURN_OVERHEAD_TOKENS)
                }
                send(ReplyEvent.Usage(tokens))
            }
        } finally {
            toolEvents = null
            events.close()
            forward.join()
            if (finished) {
                // The conversation now holds this exchange; the next reply can continue from it.
                conversationKey = ConversationKey(
                    system,
                    trimmed.history + Turn(fromUser = true, trimmed.prompt) + Turn(fromUser = false, answer.toString()),
                    options.sampling,
                    options.tools.names(),
                )
            } else {
                // Stopped or failed: LiteRT-LM can't roll a conversation back, so start clean next time.
                runCatching { open.cancelProcess() }
                closeConversation()
            }
        }
    }.flowOn(native)

    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String = withContext(native) {
        val ready = _state.value as? EngineState.Ready ?: error("No model is loaded.")
        val loaded = engine ?: error("No model is loaded.")
        // One conversation at a time: the chat's own is rebuilt for its next reply.
        closeConversation()
        val oneShot = loaded.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = sampling?.let { SamplerConfig(topK = it.topK, topP = it.topP, temperature = it.temperature) },
                maxOutputToken = maxOutputTokens,
            ),
        )
        val answer = StringBuilder()
        var finished = false
        try {
            oneShot.sendMessageAsync(
                prompt,
                thinkingConfig = if (ready.supportsThinking) ThinkingConfig(enableThinking = false) else null,
            ).collect { answer.append(it.toString()) }
            finished = true
        } finally {
            if (!finished) runCatching { oneShot.cancelProcess() }
            runCatching { oneShot.close() }
        }
        answer.toString()
    }

    override suspend fun transcribe(wav: ByteArray): String = withContext(native) {
        val ready = _state.value as? EngineState.Ready ?: error("No model is loaded.")
        check(ready.supportsAudio) { "This model can't hear." }
        val loaded = engine ?: error("No model is loaded.")
        // One conversation at a time: the chat's own is rebuilt for its next reply.
        closeConversation()
        val oneShot = loaded.createConversation(
            ConversationConfig(
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                maxOutputToken = TRANSCRIPT_MAX_TOKENS,
            ),
        )
        val text = StringBuilder()
        var finished = false
        try {
            oneShot.sendMessageAsync(
                Contents.of(listOf(Content.AudioBytes(wav), Content.Text(TRANSCRIBE_PROMPT))),
                thinkingConfig = if (ready.supportsThinking) ThinkingConfig(enableThinking = false) else null,
            ).collect { text.append(it.toString()) }
            finished = true
        } finally {
            if (!finished) runCatching { oneShot.cancelProcess() }
            runCatching { oneShot.close() }
        }
        Transcript.clean(text.toString())
    }

    private fun conversationFor(system: String?, history: List<Turn>, sampling: Sampling?, tools: Toolbox?): Conversation {
        val key = ConversationKey(system, history, sampling, tools.names())
        conversation?.let { if (key == conversationKey && it.isAlive) return it }
        closeConversation()
        val loaded = engine ?: error("No model is loaded.")
        return loaded.createConversation(
            ConversationConfig(
                systemInstruction = system?.let { Contents.of(it) },
                initialMessages = history.map { if (it.fromUser) Message.user(it.text) else Message.model(it.text) },
                samplerConfig = sampling?.let { SamplerConfig(topK = it.topK, topP = it.topP, temperature = it.temperature) },
                tools = tools?.specs.orEmpty().map { tool(BridgedTool(it)) },
            ),
        ).also {
            conversation = it
            conversationKey = key
        }
    }

    private fun Toolbox?.names(): List<String> = this?.specs?.map { it.name }.orEmpty()

    /**
     * A tool as LiteRT-LM sees it. It always calls the current reply's [Toolbox], so a conversation
     * kept for the next reply still reaches that reply's tools.
     */
    private inner class BridgedTool(private val spec: ToolSpec) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = JSONObject()
            .put("name", spec.name)
            .put("description", spec.description)
            .put("parameters", JSONObject(spec.parametersJson))
            .toString()

        override fun execute(paramsJsonString: String): String {
            val box = toolbox ?: return """{"error":"Tools aren't available right now."}"""
            return try {
                // LiteRT-LM waits for the answer on its own callback thread.
                val (result, activity) = runBlocking { box.run(spec.name, paramsJsonString) }
                toolEvents?.trySend(ReplyEvent.ToolUsed(activity))
                result
            } catch (e: Exception) {
                JSONObject().put("error", e.message ?: e.javaClass.simpleName).toString()
            }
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
        private const val MIN_BUDGET_TOKENS = 256

        /** A 30-second recording is a few hundred words at most. */
        private const val TRANSCRIPT_MAX_TOKENS = 512
        private const val TRANSCRIBE_PROMPT =
            "Transcribe this audio exactly, in the language spoken. Reply with only the words spoken, nothing else."

        /** Images per message; more would crowd out the rest of a small context window. */
        const val MAX_IMAGES = 4

        /** LiteRT-LM streams reasoning in this channel, separate from the answer. */
        private const val THOUGHT_CHANNEL = "thought"
    }
}
