package com.rgfs.chatui.llm.llama

import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs the real llama.cpp bridge on the computer. Skipped unless both are set:
 * LLAMA_HOST_LIB, a folder with a desktop build of src/main/cpp (libchatui_llama.so), and
 * LLAMA_TEST_MODEL, a small GGUF chat model (SmolLM2 135M Instruct works).
 */
class LlamaHostTest {
    private val model = System.getenv("LLAMA_TEST_MODEL")?.let(::File)

    @Test
    fun repliesAndContinuesTheContext() = runBlocking {
        assumeTrue(model?.canRead() == true && System.getenv("LLAMA_HOST_LIB") != null)
        // The CPU backends sit in bin/ in a desktop build.
        val engine = LlamaEngine(System.getenv("LLAMA_HOST_LIB") + "/bin")
        engine.load(LocalModel(model!!.path, "test", model.length()), preferGpu = false, contextTokens = 2048)
        val ready = engine.state.value
        assertTrue("$ready", ready is EngineState.Ready)

        val options = ReplyOptions(thinking = false, sampling = null)
        val first = engine.reply(emptyList(), "What is the capital of France?", options).toList()
        val answer = first.filterIsInstance<ReplyEvent.Text>().joinToString("") { it.text }
        println("Reply: $answer\n${engine.lastStats}")
        assertTrue(answer.isNotBlank())
        val firstPrompt = engine.lastStats!!.promptTokens

        val second = engine.reply(listOf(Turn(true, "What is the capital of France?"), Turn(false, answer)), "And of Italy?", options).toList()
        println("Reply: ${second.filterIsInstance<ReplyEvent.Text>().joinToString("") { it.text }}\n${engine.lastStats}")
        // Only the new turn was processed, not the whole chat again.
        assertTrue("${engine.lastStats}", engine.lastStats!!.promptTokens < firstPrompt + 10)

        val summary = engine.complete("Reply with one word.", "Say hello.", maxOutputTokens = 8)
        println("Complete: $summary")
        assertTrue(summary.isNotBlank())
        engine.unload()
    }
}
