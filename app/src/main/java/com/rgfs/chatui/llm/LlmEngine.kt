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
}

/** Which processor runs the model. */
enum class Backend { Gpu, Cpu }

/** A model file the app can load. */
data class LocalModel(val path: String, val name: String, val sizeBytes: Long) {
    val family: ModelFamily get() = ModelFamily.of(name)
}

sealed interface EngineState {
    data object NoModel : EngineState
    data class Loading(val model: LocalModel) : EngineState
    data class Ready(
        val model: LocalModel,
        val backend: Backend,
        /** The model was trained to reason before answering and accepts a thinking switch. */
        val supportsThinking: Boolean,
    ) : EngineState
    data class Failed(val model: LocalModel, val reason: String) : EngineState
}

/**
 * An on-device language model. One model is loaded at a time and one reply is written at a time.
 * LiteRT-LM is the implementation today; llama.cpp (step 8) will sit behind the same interface.
 */
interface LlmEngine {
    val state: StateFlow<EngineState>

    /** Loads [model], replacing any loaded model. Tries the GPU first when [preferGpu] is set. */
    suspend fun load(model: LocalModel, preferGpu: Boolean)

    /** Frees the loaded model. */
    suspend fun unload()

    /**
     * Streams a reply to [prompt] after the earlier [history]. Cancelling the collection stops the
     * model. Throws if no model is ready.
     */
    fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent>
}

data class ReplyOptions(
    val thinking: Boolean,
    val sampling: Sampling?,
)
