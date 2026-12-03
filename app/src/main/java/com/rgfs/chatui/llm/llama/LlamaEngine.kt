package com.rgfs.chatui.llm.llama

import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.ContextTrimmer
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.GenerationStats
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.ThinkSplitter
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/**
 * Any GGUF model through llama.cpp, on the CPU. Keeps the conversation in llama.cpp's context
 * between replies: when the next request starts with everything already in it, only the new
 * part is processed. No tools or images: those stay with LiteRT-LM.
 */
class LlamaEngine(private val nativeLibraryDir: String) : LlmEngine {
    private val _state = MutableStateFlow<EngineState>(EngineState.NoModel)
    override val state: StateFlow<EngineState> = _state.asStateFlow()
    override val estimator = TokenEstimator()
    override val runtimeName = "llama.cpp"

    @Volatile override var lastStats: GenerationStats? = null
        private set

    /** All native calls run on this one thread: llama.cpp contexts aren't thread-safe. */
    private val native = Executors.newSingleThreadExecutor { Thread(it, "llama.cpp") }.asCoroutineDispatcher()
    private var handle = 0L
    private var contextTokens = LlmEngine.DEFAULT_CONTEXT_TOKENS

    /** The formatted text the context holds, so the next reply can continue it. */
    private var cached: String? = null

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = withContext(native) {
        release()
        estimator.reset()
        _state.value = EngineState.Loading(model)
        if (!File(model.path).canRead()) {
            _state.value = EngineState.Failed(model, "The model file is missing. Add it again from the model menu.")
            return@withContext
        }
        // Anything else would reach llama.cpp's parser, where a bad file can stop the whole app.
        if (!isGguf(File(model.path))) {
            _state.value = EngineState.Failed(model, "This file isn't a GGUF model, or it's incomplete. Download it again.")
            return@withContext
        }
        if (!LlamaNative.ensureLoaded(nativeLibraryDir)) {
            _state.value = EngineState.Failed(model, "GGUF models need an arm64 phone; this build of the app has no llama.cpp for this processor.")
            return@withContext
        }
        loadProblem(File(model.path).length(), memory())?.let {
            _state.value = EngineState.Failed(model, it)
            return@withContext
        }
        val loaded = LlamaNative.load(model.path.toByteArray(), contextTokens, threads())
        if (loaded == 0L) {
            val reason = LlamaNative.lastError()
            _state.value = EngineState.Failed(
                model,
                if (reason != null) "llama.cpp couldn't load this file: $reason" else
                    "llama.cpp couldn't load this file. It may use an architecture this version doesn't know, or need more memory than is free.",
            )
            return@withContext
        }
        handle = loaded
        this@LlamaEngine.contextTokens = LlamaNative.contextSize(loaded)
        _state.value = EngineState.Ready(model, Backend.Cpu, supportsThinking = false, contextTokens = this@LlamaEngine.contextTokens)
    }

    override suspend fun unload() = withContext(native) {
        release()
        _state.value = EngineState.NoModel
    }

    private fun release() {
        if (handle != 0L) LlamaNative.free(handle)
        handle = 0L
        cached = null
    }

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = channelFlow {
        check(_state.value is EngineState.Ready) { "No model is loaded." }
        val system = options.systemInstruction?.takeIf { it.isNotBlank() }
        val context = options.promptContext?.takeIf { it.isNotBlank() }
        val budget = contextTokens - LlmEngine.REPLY_RESERVE_TOKENS - estimator.estimate(system.orEmpty()) - estimator.estimate(context.orEmpty())
        val trimmed = ContextTrimmer.trim(history, prompt, budgetTokens = budget.coerceAtLeast(MIN_BUDGET_TOKENS), estimator = estimator)
        val messages = buildList {
            system?.let { add(ChatMessage("system", it)) }
            trimmed.history.forEach { add(ChatMessage(if (it.fromUser) "user" else "assistant", it.text)) }
            add(ChatMessage("user", if (context != null) "$context\n\n${trimmed.prompt}" else trimmed.prompt))
        }
        val pieces = Channel<ReplyEvent>(Channel.UNLIMITED)
        val forward = launch { pieces.receiveAsFlow().collect { send(it) } }
        try {
            withContext(native) {
                val result = run(messages, options.sampling, maxTokens = 0, pieces)
                result.usage?.let { pieces.trySend(ReplyEvent.Usage(it)) }
            }
        } finally {
            pieces.close()
            forward.join()
        }
    }

    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String = withContext(native) {
        check(handle != 0L) { "No model is loaded." }
        val text = StringBuilder()
        val events = Channel<ReplyEvent>(Channel.UNLIMITED)
        run(listOf(ChatMessage("system", system), ChatMessage("user", prompt)), sampling, maxOutputTokens, events)
        events.close()
        for (event in events) if (event is ReplyEvent.Text) text.append(event.text)
        text.toString().trim()
    }

    private class RunResult(val usage: Int?)

    /** Formats, continues or restarts the context, and streams the reply into [out]. */
    private suspend fun run(messages: List<ChatMessage>, sampling: Sampling?, maxTokens: Int, out: Channel<ReplyEvent>): RunResult {
        val job = coroutineContext[Job]
        val formatted = format(messages, addAssistant = true)
        val continued = ChatTemplate.continuation(cached, formatted)
        val input = if (continued != null) {
            continued
        } else {
            LlamaNative.clear(handle)
            formatted
        }
        cached = null
        val splitter = ThinkSplitter()
        val raw = StringBuilder()
        val stats = LlamaNative.generate(
            handle, input.toByteArray(),
            temperature = sampling?.temperature?.toFloat() ?: DEFAULT_TEMPERATURE,
            topK = sampling?.topK ?: DEFAULT_TOP_K,
            topP = sampling?.topP?.toFloat() ?: DEFAULT_TOP_P,
            minP = DEFAULT_MIN_P,
            presencePenalty = sampling?.presencePenalty ?: 0f,
            maxTokens = maxTokens,
        ) { bytes ->
            val piece = String(bytes, Charsets.UTF_8)
            raw.append(piece)
            splitter.feed(piece).forEach { out.trySend(it) }
            job?.isActive != false
        }
        splitter.finish().forEach { out.trySend(it) }
        val (promptTokens, replyTokens, prefillUs, decodeUs, status) = stats.toList() + List(5 - stats.size) { 0L }
        if (status < 0) {
            throw IllegalStateException("llama.cpp stopped with error $status.")
        }
        if (status == LlamaNative.STATUS_CONTEXT_FULL && promptTokens > 0 && replyTokens == 0L) {
            throw IllegalStateException("The chat no longer fits in the context window. Summarize it or start a new chat.")
        }
        // Only a reply that ended by itself leaves the context exactly as the text says.
        if (status == LlamaNative.STATUS_OK) cached = formatted + raw
        if (job?.isActive == false) throw CancellationException("Stopped")
        lastStats = GenerationStats(
            promptTokens = promptTokens.toInt(),
            promptTokensPerSecond = if (prefillUs > 0) promptTokens * 1e6 / prefillUs else 0.0,
            replyTokens = replyTokens.toInt(),
            replyTokensPerSecond = if (decodeUs > 0) replyTokens * 1e6 / decodeUs else 0.0,
            timeToFirstTokenMs = prefillUs / 1000.0,
        )
        // Exact counts calibrate the estimate other parts of the app use.
        if (promptTokens > 0 && continued == null) estimator.calibrate(input.length, promptTokens.toInt())
        return RunResult(LlamaNative.used(handle))
    }

    private fun format(messages: List<ChatMessage>, addAssistant: Boolean): String {
        val applied = LlamaNative.applyTemplate(
            handle,
            messages.map { it.role }.toTypedArray(),
            messages.map { it.content.toByteArray() }.toTypedArray(),
            addAssistant,
        )
        return applied?.let { String(it, Charsets.UTF_8) } ?: ChatTemplate.chatMl(messages, addAssistant)
    }

    private fun threads(): Int = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, MAX_THREADS)

    private operator fun List<Long>.component5() = this[4]

    companion object {
        const val EXTENSION = "gguf"
        private const val MIN_BUDGET_TOKENS = 256
        /** More threads than the phone's big and middle cores only slows decoding down. */
        private const val MAX_THREADS = 6
        private const val DEFAULT_TEMPERATURE = 0.7f
        private const val DEFAULT_TOP_K = 40
        private const val DEFAULT_TOP_P = 0.95f
        private const val DEFAULT_MIN_P = 0.05f
    }
}

/** The file starts with the GGUF magic and a version llama.cpp reads (2 or 3), and is big enough to hold a model. */
internal fun isGguf(file: File): Boolean = runCatching {
    if (file.length() < 1024) return@runCatching false
    file.inputStream().use { input ->
        val header = ByteArray(8)
        if (input.read(header) != 8) return@runCatching false
        val magic = header[0] == 'G'.code.toByte() && header[1] == 'G'.code.toByte() && header[2] == 'U'.code.toByte() && header[3] == 'F'.code.toByte()
        val version = (header[4].toInt() and 0xFF) or ((header[5].toInt() and 0xFF) shl 8) or ((header[6].toInt() and 0xFF) shl 16) or ((header[7].toInt() and 0xFF) shl 24)
        magic && version in 2..3
    }
}.getOrDefault(false)

/** The phone's total memory in bytes, from /proc/meminfo, or null if it can't be read. */
internal fun memory(): Long? = runCatching {
    File("/proc/meminfo").useLines { lines ->
        lines.firstOrNull { it.startsWith("MemTotal:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLong()?.times(1024)
    }
}.getOrNull()

/**
 * Why a model of this size won't fit, or null if it might. The weights alone must leave room for
 * Android, the app and the conversation, so a file over three quarters of the phone's memory can't run.
 */
internal fun loadProblem(fileBytes: Long, totalMemory: Long?): String? {
    if (totalMemory == null || totalMemory <= 0 || fileBytes <= totalMemory * 3 / 4) return null
    return "This model needs about %.1f GB of memory and this phone has %.1f GB. Pick a smaller model or a smaller quantization."
        .format(fileBytes / 1e9, totalMemory / 1e9)
}
