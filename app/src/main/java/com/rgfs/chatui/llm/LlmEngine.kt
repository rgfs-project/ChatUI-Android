package com.rgfs.chatui.llm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** One earlier turn of the conversation, as the model sees it. Reasoning is never sent back. */
data class Turn(val fromUser: Boolean, val text: String)

/** What the engine streams while it writes a reply. */
sealed interface ReplyEvent {
    /** A piece of the model's reasoning (the "thought" channel). */
    data class Thought(val text: String) : ReplyEvent

    /** A piece of the answer itself. */
    data class Text(val text: String) : ReplyEvent

    /** Sent last: how many tokens the conversation now holds, out of the context window. */
    data class Usage(val tokens: Int) : ReplyEvent

    /** The model used a tool; [activity] says what it did, for the reply's activity rows. */
    data class ToolUsed(val activity: ToolActivity) : ReplyEvent
}

/** A tool the model can call: a name, what it does, and its parameters as a JSON schema object. */
data class ToolSpec(val name: String, val description: String, val parametersJson: String)

/** One thing a tool did, as the reply shows it ("Searched the library for “aqueducts”"). */
data class ToolActivity(val tool: String, val label: String)

/** The tools offered for one reply, and what runs them. */
interface Toolbox {
    val specs: List<ToolSpec>

    /** Runs [name] with its JSON [arguments]; returns the JSON result and what to show. */
    suspend fun run(name: String, arguments: String): Pair<String, ToolActivity>
}

/** How fast the last reply was, as the engine measured it. */
data class GenerationStats(
    val promptTokens: Int,
    val promptTokensPerSecond: Double,
    val replyTokens: Int,
    val replyTokensPerSecond: Double,
    /** From the request to the first token, in milliseconds; null if the engine doesn't say. */
    val timeToFirstTokenMs: Double? = null,
)

/** Which processor runs the model. */
enum class Backend { Gpu, Cpu, Cloud }

/** A model file the app can load. */
data class LocalModel(val path: String, val name: String, val sizeBytes: Long) {
    val family: ModelFamily get() = ModelFamily.of(name)

    /** A file on the phone, rather than an online model ("claude:…", "server:…"). */
    val isFile: Boolean get() = path.startsWith("/")
}

sealed interface EngineState {
    data object NoModel : EngineState
    data class Loading(val model: LocalModel) : EngineState
    data class Ready(
        val model: LocalModel,
        val backend: Backend,
        /** The model was trained to reason before answering and accepts a thinking switch. */
        val supportsThinking: Boolean,
        /** The context window it was loaded with, in tokens. */
        val contextTokens: Int,
        /** The model can see images (its vision encoder loaded). */
        val supportsImages: Boolean = false,
        /** The model can hear (its audio encoder loaded), so it can turn speech into text. */
        val supportsAudio: Boolean = false,
    ) : EngineState
    data class Failed(val model: LocalModel, val reason: String) : EngineState
}

/**
 * An on-device language model. One model is loaded at a time and one reply is written at a time.
 * LiteRT-LM is the implementation today; llama.cpp (step 8) will sit behind the same interface.
 */
interface LlmEngine {
    val state: StateFlow<EngineState>

    /** Token counts for the loaded model, calibrated as replies are written. */
    val estimator: TokenEstimator

    /**
     * Loads [model], replacing any loaded model. Tries the GPU first when [preferGpu] is set. The
     * context window is [contextTokens], or the model's own limit if that is smaller.
     */
    suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int = DEFAULT_CONTEXT_TOKENS)

    /** Frees the loaded model. */
    suspend fun unload()

    /**
     * Streams a reply to [prompt] after the earlier [history]. Cancelling the collection stops the
     * model. Throws if no model is ready.
     */
    fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent>

    /**
     * Writes one answer to [prompt] outside any chat, for housekeeping such as summaries. Doesn't
     * think. Cancelling stops the model.
     */
    suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling? = null): String

    /**
     * Writes down the words spoken in [wav] (16 kHz mono WAV), for voice input on phones without
     * Android's speech recognition. Only when the loaded model [EngineState.Ready.supportsAudio].
     */
    suspend fun transcribe(wav: ByteArray): String = throw UnsupportedOperationException("This model can't hear.")

    /** Speeds measured during the last reply, or null if the engine can't tell. */
    val lastStats: GenerationStats? get() = null

    /** The runtime's name, for the benchmark ("LiteRT-LM", "llama.cpp"). */
    val runtimeName: String get() = "LiteRT-LM"

    companion object {
        const val DEFAULT_CONTEXT_TOKENS = 4096

        /** Room kept free for the reply (thinking included). */
        const val REPLY_RESERVE_TOKENS = 1024
    }
}

data class ReplyOptions(
    val thinking: Boolean,
    val sampling: Sampling?,
    /** Standing context before the history: the chat's facts and summaries of older turns. */
    val systemInstruction: String? = null,
    /**
     * Text put before this prompt only (older messages recalled for it). The model sees it, but
     * the next reply's [history] holds the plain prompt.
     */
    val promptContext: String? = null,
    /** Images sent with this prompt (JPEG bytes); ignored by models that can't see. */
    val images: List<ByteArray> = emptyList(),
    /** Tools the model may call while it answers, or null for none. */
    val tools: Toolbox? = null,
)
