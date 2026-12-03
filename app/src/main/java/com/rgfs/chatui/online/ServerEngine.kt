package com.rgfs.chatui.online

import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.ThinkSplitter
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * A model served by a computer on the network: a ChatUI server, llama.cpp's `llama-server`, or
 * anything else with an OpenAI-compatible `/v1/chat/completions` (an online add-on). Model
 * "files" are named `server:<base URL>#<model id>`.
 */
class ServerEngine(private val online: () -> Boolean) : LlmEngine {
    private val _state = MutableStateFlow<EngineState>(EngineState.NoModel)
    override val state: StateFlow<EngineState> = _state.asStateFlow()
    override val estimator = TokenEstimator()
    override val runtimeName = "Server"

    private var base = ""
    private var modelId = ""

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = withContext(Dispatchers.IO) {
        _state.value = EngineState.Loading(model)
        if (!online()) {
            _state.value = EngineState.Failed(model, "Turn on online features in Settings to use a server.")
            return@withContext
        }
        val (url, id) = parse(model.path)
        base = url
        modelId = id
        _state.value = try {
            listModels(url)
            EngineState.Ready(model, Backend.Cloud, supportsThinking = false, contextTokens = contextTokens, supportsImages = true)
        } catch (e: IOException) {
            EngineState.Failed(model, "Couldn't reach $url: ${e.message}")
        }
    }

    override suspend fun unload() {
        _state.value = EngineState.NoModel
    }

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = flow {
        check(online()) { "Online features are off." }
        val messages = JSONArray()
        options.systemInstruction?.takeIf { it.isNotBlank() }?.let { messages.put(message("system", it)) }
        history.forEach { messages.put(message(if (it.fromUser) "user" else "assistant", it.text)) }
        val text = options.promptContext?.takeIf { it.isNotBlank() }?.let { "$it\n\n$prompt" } ?: prompt
        if (options.images.isEmpty()) {
            messages.put(message("user", text))
        } else {
            val parts = JSONArray()
            options.images.forEach { bytes ->
                parts.put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes))),
                )
            }
            parts.put(JSONObject().put("type", "text").put("text", text))
            messages.put(JSONObject().put("role", "user").put("content", parts))
        }
        val body = request(messages, options.sampling, stream = true)
        val splitter = ThinkSplitter()
        var usage: Int? = null
        val connection = post("$base/v1/chat/completions", body)
        try {
            connection.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    currentCoroutineContext().ensureActive()
                    val event = SseParser.data(line) ?: continue
                    if (event == "[DONE]") break
                    val json = JSONObject(event)
                    json.optJSONObject("usage")?.let { usage = it.optInt("total_tokens").takeIf { n -> n > 0 } }
                    val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                    // llama-server and others send reasoning on its own; some put it in <think> tags.
                    delta.optStringOrNull("reasoning_content")?.let { emit(ReplyEvent.Thought(it)) }
                    delta.optStringOrNull("content")?.let { piece -> splitter.feed(piece).forEach { emit(it) } }
                }
            }
        } finally {
            connection.disconnect()
        }
        splitter.finish().forEach { emit(it) }
        usage?.let { emit(ReplyEvent.Usage(it)) }
    }.flowOn(Dispatchers.IO)

    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String = withContext(Dispatchers.IO) {
        check(online()) { "Online features are off." }
        val messages = JSONArray().put(message("system", system)).put(message("user", prompt))
        val body = request(messages, sampling, stream = false).put("max_tokens", maxOutputTokens)
        val connection = post("$base/v1/chat/completions", body)
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
            ThinkSplitter.answerOf(content).trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun request(messages: JSONArray, sampling: Sampling?, stream: Boolean) = JSONObject()
        .put("model", modelId)
        .put("messages", messages)
        .put("stream", stream)
        .apply {
            if (stream) put("stream_options", JSONObject().put("include_usage", true))
            sampling?.let {
                put("temperature", it.temperature)
                put("top_p", it.topP)
                put("top_k", it.topK)
                it.presencePenalty?.let { p -> put("presence_penalty", p.toDouble()) }
            }
        }

    private fun post(url: String, body: JSONObject): HttpURLConnection {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream, application/json")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray()) }
        if (connection.responseCode !in 200..299) {
            val error = connection.errorStream?.bufferedReader()?.readText().orEmpty().take(300)
            connection.disconnect()
            throw IOException("The server answered ${connection.responseCode}. $error".trim())
        }
        return connection
    }

    private fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    private fun JSONObject.optStringOrNull(name: String): String? =
        if (has(name) && !isNull(name)) optString(name).takeIf { it.isNotEmpty() } else null

    companion object {
        const val PREFIX = "server:"
        private const val TIMEOUT_MS = 5_000
        private const val READ_TIMEOUT_MS = 300_000

        fun pathOf(baseUrl: String, modelId: String) = "$PREFIX${normalize(baseUrl)}#$modelId"

        fun parse(path: String): Pair<String, String> {
            val rest = path.removePrefix(PREFIX)
            return rest.substringBefore('#') to rest.substringAfter('#', "")
        }

        /** "192.168.1.20:8080" → "http://192.168.1.20:8080"; a trailing "/" or "/v1" is dropped. */
        fun normalize(url: String): String {
            var u = url.trim().trimEnd('/')
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
            return u.removeSuffix("/v1")
        }

        /** The model ids the server offers. */
        fun listModels(baseUrl: String): List<String> {
            val connection = (URL("${normalize(baseUrl)}/v1/models").openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            try {
                if (connection.responseCode !in 200..299) throw IOException("The server answered ${connection.responseCode}.")
                val data = JSONObject(connection.inputStream.bufferedReader().readText()).optJSONArray("data") ?: JSONArray()
                return (0 until data.length()).map { data.getJSONObject(it).getString("id") }
            } finally {
                connection.disconnect()
            }
        }
    }
}

/** Server-sent events: the payload of a `data:` line, or null for other lines. */
object SseParser {
    fun data(line: String): String? =
        if (line.startsWith("data:")) line.removePrefix("data:").trimStart() else null
}
