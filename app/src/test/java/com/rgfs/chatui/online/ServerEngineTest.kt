package com.rgfs.chatui.online

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServerEngineTest {
    private fun chunk(delta: String) = "data: {\"choices\":[{\"delta\":$delta}]}\n\n"

    private val server = MockServer { path, body ->
        when (path) {
            "/v1/models" -> "application/json" to """{"data":[{"id":"qwen3-4b"},{"id":"gemma-3-4b"}]}"""
            "/v1/chat/completions" -> if (JSONObject(body).getBoolean("stream")) {
                "text/event-stream" to chunk("""{"reasoning_content":"Rome, surely."}""") +
                    chunk("""{"content":"It's "}""") + chunk("""{"content":"Rome."}""") +
                    "data: {\"choices\":[],\"usage\":{\"total_tokens\":42}}\n\ndata: [DONE]\n\n"
            } else {
                "application/json" to """{"choices":[{"message":{"content":"<think>hm</think>Summary."}}]}"""
            }
            else -> "404" to ""
        }
    }

    @Test
    fun listsModelsAndStreamsReplies() = runBlocking {
        server.use { s ->
            assertEquals(listOf("qwen3-4b", "gemma-3-4b"), ServerEngine.listModels(s.url.removePrefix("http://") + "/v1/"))
            val engine = ServerEngine(online = { true })
            engine.load(LocalModel(ServerEngine.pathOf(s.url, "qwen3-4b"), "qwen3-4b", 0), preferGpu = false, contextTokens = 8192)
            assertTrue(engine.state.value is EngineState.Ready)

            val events = engine.reply(listOf(Turn(true, "Hi"), Turn(false, "Hello!")), "Capital of Italy?", ReplyOptions(false, null, systemInstruction = "Be brief.")).toList()
            assertEquals(listOf(ReplyEvent.Thought("Rome, surely."), ReplyEvent.Text("It's "), ReplyEvent.Text("Rome."), ReplyEvent.Usage(42)), events)
            val sent = JSONObject(s.requests.last { it.first == "/v1/chat/completions" }.second)
            assertEquals("qwen3-4b", sent.getString("model"))
            assertEquals(listOf("system", "user", "assistant", "user"), (0 until sent.getJSONArray("messages").length()).map { sent.getJSONArray("messages").getJSONObject(it).getString("role") })

            assertEquals("Summary.", engine.complete("Summarize.", "text", 100))
        }
    }

    @Test
    fun staysOfflineWhileOnlineFeaturesAreOff() = runBlocking {
        val engine = ServerEngine(online = { false })
        engine.load(LocalModel(ServerEngine.pathOf("127.0.0.1:1", "m"), "m", 0), preferGpu = false, contextTokens = 4096)
        assertTrue(engine.state.value is EngineState.Failed)
    }

    @Test
    fun normalizesAddresses() {
        assertEquals("http://192.168.1.20:8080", ServerEngine.normalize("192.168.1.20:8080/v1/"))
        assertEquals("https://example.org", ServerEngine.normalize(" https://example.org/ "))
        assertEquals("http://h:1" to "a/b.gguf", ServerEngine.parse(ServerEngine.pathOf("h:1", "a/b.gguf")))
    }
}
