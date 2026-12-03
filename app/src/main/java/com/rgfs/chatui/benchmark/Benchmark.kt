package com.rgfs.chatui.benchmark

import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One benchmark run of one model. */
data class BenchmarkResult(
    val model: String,
    val runtime: String,
    /** "GPU" or "CPU". */
    val backend: String,
    val contextTokens: Int,
    val promptTokens: Int,
    val prefillTokensPerSecond: Double,
    val replyTokens: Int,
    val decodeTokensPerSecond: Double,
    val timeToFirstTokenMs: Double,
    /** The app's memory (proportional set size) after the run, in MB; 0 if unknown. */
    val memoryMb: Int,
    val at: Long,
)

/**
 * Times the loaded model on a fixed prompt: how fast it reads (prefill), how fast it writes
 * (decode), how long until the first word, and how much memory the app then uses. The same
 * prompt for every model, so results compare. Uses the engine's own counts where it has them,
 * else the clock and the token estimate.
 */
class Benchmark(
    private val engine: LlmEngine,
    private val memoryMb: () -> Int,
    private val now: () -> Long = System::currentTimeMillis,
    private val clock: () -> Long = System::nanoTime,
) {
    suspend fun run(): BenchmarkResult {
        val ready = engine.state.value as? EngineState.Ready ?: throw IllegalStateException("Load a model first.")
        val options = ReplyOptions(thinking = false, sampling = null)
        // A short warm-up, so the first run doesn't pay for loading weights into memory.
        engine.reply(emptyList(), WARM_UP, options).collect {}
        val start = clock()
        var first = 0L
        val reply = StringBuilder()
        engine.reply(emptyList(), PROMPT, options).collect { event ->
            if (event is ReplyEvent.Text || event is ReplyEvent.Thought) {
                if (first == 0L) first = clock()
                if (event is ReplyEvent.Text) reply.append(event.text)
            }
        }
        val end = clock()
        val measured = engine.lastStats
        val ttftMs = measured?.timeToFirstTokenMs ?: ((first - start) / 1e6)
        val result = if (measured != null) {
            BenchmarkResult(
                model = ready.model.name, runtime = engine.runtimeName, backend = ready.backend.name.uppercase(),
                contextTokens = ready.contextTokens,
                promptTokens = measured.promptTokens, prefillTokensPerSecond = measured.promptTokensPerSecond,
                replyTokens = measured.replyTokens, decodeTokensPerSecond = measured.replyTokensPerSecond,
                timeToFirstTokenMs = ttftMs, memoryMb = memoryMb(), at = now(),
            )
        } else {
            val promptTokens = engine.estimator.estimate(PROMPT)
            val replyTokens = engine.estimator.estimate(reply.toString())
            val decodeSeconds = (end - first).coerceAtLeast(1) / 1e9
            BenchmarkResult(
                model = ready.model.name, runtime = engine.runtimeName, backend = ready.backend.name.uppercase(),
                contextTokens = ready.contextTokens,
                promptTokens = promptTokens, prefillTokensPerSecond = if (ttftMs > 0) promptTokens / (ttftMs / 1000) else 0.0,
                replyTokens = replyTokens, decodeTokensPerSecond = replyTokens / decodeSeconds,
                timeToFirstTokenMs = ttftMs, memoryMb = memoryMb(), at = now(),
            )
        }
        return result
    }

    companion object {
        const val WARM_UP = "Say OK."

        /** About 300 tokens in, a few hundred out, for every model alike. */
        val PROMPT = """
            Read this passage, then answer the question after it in about 150 words.

            Rivers shape the land they cross. Fast water in the mountains cuts narrow valleys and
            carries gravel and sand downhill. Where the slope eases the water slows, drops the
            heavier stones first, and begins to wander in loops called meanders. Over centuries
            the loops migrate across the valley floor, cutting into the outer bank and building
            sand bars on the inner one, until a loop is cut off and left behind as an oxbow lake.
            Floods spread fine silt across the plain, which is why river valleys have long been
            the richest farmland. Near the sea the river slows almost to a stop and lays down the
            rest of its load, building a delta that pushes the coast outward year after year,
            unless waves and tides carry the sediment away as fast as it arrives. People have
            straightened, dammed and walled many rivers to control floods and ship goods, which
            often moves the problems downstream: a dam traps the sediment that once fed the
            delta, and the coast below it begins to retreat.

            Question: explain, step by step, how a meander becomes an oxbow lake, and why a dam
            far upstream can make a coastline shrink.
        """.trimIndent()
    }
}

/** Results of past runs, newest first, kept in a small JSON file so models can be compared later. */
class BenchmarkStore(private val file: File) {
    private val _results = MutableStateFlow(read())
    val results: StateFlow<List<BenchmarkResult>> = _results.asStateFlow()

    suspend fun add(result: BenchmarkResult) = save((listOf(result) + _results.value).take(MAX_RESULTS))

    suspend fun clear() = save(emptyList())

    private suspend fun save(list: List<BenchmarkResult>) {
        _results.value = list
        withContext(Dispatchers.IO) {
            val array = JSONArray()
            list.forEach { r ->
                array.put(
                    JSONObject()
                        .put("model", r.model).put("runtime", r.runtime).put("backend", r.backend)
                        .put("context", r.contextTokens)
                        .put("promptTokens", r.promptTokens).put("prefill", r.prefillTokensPerSecond)
                        .put("replyTokens", r.replyTokens).put("decode", r.decodeTokensPerSecond)
                        .put("ttft", r.timeToFirstTokenMs).put("memory", r.memoryMb).put("at", r.at),
                )
            }
            file.parentFile?.mkdirs()
            file.writeText(array.toString())
        }
    }

    private fun read(): List<BenchmarkResult> = runCatching {
        val array = JSONArray(file.readText())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            BenchmarkResult(
                model = o.getString("model"), runtime = o.getString("runtime"), backend = o.getString("backend"),
                contextTokens = o.optInt("context"),
                promptTokens = o.getInt("promptTokens"), prefillTokensPerSecond = o.getDouble("prefill"),
                replyTokens = o.getInt("replyTokens"), decodeTokensPerSecond = o.getDouble("decode"),
                timeToFirstTokenMs = o.getDouble("ttft"), memoryMb = o.optInt("memory"), at = o.getLong("at"),
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val MAX_RESULTS = 50
    }
}
