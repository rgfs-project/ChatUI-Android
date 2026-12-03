package com.rgfs.chatui.benchmark

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.GenerationStats
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

private class TimedEngine(private val stats: GenerationStats?) : LlmEngine {
    val prompts = mutableListOf<String>()
    override val state = MutableStateFlow<EngineState>(
        EngineState.Ready(LocalModel("/m/qwen.gguf", "Qwen3 4B", 1), Backend.Cpu, supportsThinking = false, contextTokens = 4096),
    )
    override val estimator = TokenEstimator()
    override val runtimeName = "llama.cpp"
    override var lastStats: GenerationStats? = null
    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = Unit
    override suspend fun unload() = Unit
    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?) = ""
    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = flow {
        prompts += prompt
        emit(ReplyEvent.Text("Rivers slow down and drop their load."))
        lastStats = stats
    }
}

@RunWith(AndroidJUnit4::class)
class BenchmarkTest {
    @Test
    fun usesTheEnginesOwnCounts() = runBlocking {
        val engine = TimedEngine(GenerationStats(320, 600.0, 280, 12.5, 540.0))
        val result = Benchmark(engine, memoryMb = { 3_000 }, now = { 42L }).run()
        // A warm-up first, then the fixed prompt.
        assertEquals(listOf(Benchmark.WARM_UP, Benchmark.PROMPT), engine.prompts)
        assertEquals(
            BenchmarkResult("Qwen3 4B", "llama.cpp", "CPU", 4096, 320, 600.0, 280, 12.5, 540.0, 3_000, 42L),
            result,
        )
    }

    @Test
    fun timesItWhenTheEngineCant() = runBlocking {
        var t = 0L
        val result = Benchmark(TimedEngine(null), memoryMb = { 0 }, clock = { t.also { t += 500_000_000 } }).run()
        assertEquals(500.0, result.timeToFirstTokenMs, 0.001)
        assertTrue(result.promptTokens > 200)
        assertTrue(result.decodeTokensPerSecond > 0)
    }

    @Test
    fun storeKeepsResultsNewestFirst() = runBlocking {
        val file = File(Files.createTempDirectory("bench").toFile(), "benchmark.json")
        val store = BenchmarkStore(file)
        val a = BenchmarkResult("A", "LiteRT-LM", "GPU", 4096, 300, 700.0, 250, 20.0, 400.0, 4000, 1)
        store.add(a)
        store.add(a.copy(model = "B", at = 2))
        assertEquals(listOf("B", "A"), BenchmarkStore(file).results.value.map { it.model })
        store.clear()
        assertEquals(emptyList<BenchmarkResult>(), BenchmarkStore(file).results.value)
    }
}
