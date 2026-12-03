package com.rgfs.chatui.online

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.ToolActivity
import com.rgfs.chatui.llm.ToolSpec
import com.rgfs.chatui.llm.Toolbox
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The Claude engine against a stand-in for the Messages API, streaming as the real one does. */
@RunWith(AndroidJUnit4::class)
class ClaudeEngineTest {
    private fun sse(vararg events: Pair<String, String>) = events.joinToString("") { (type, data) -> "event: $type\ndata: $data\n\n" }

    private fun message(stop: String, vararg blocks: Pair<String, String>): String {
        val events = mutableListOf("message_start" to """{"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":20,"output_tokens":1}}}""")
        blocks.forEachIndexed { i, (kind, value) ->
            when (kind) {
                "thinking" -> {
                    events += "content_block_start" to """{"type":"content_block_start","index":$i,"content_block":{"type":"thinking","thinking":"","signature":""}}"""
                    events += "content_block_delta" to """{"type":"content_block_delta","index":$i,"delta":{"type":"thinking_delta","thinking":"$value"}}"""
                    events += "content_block_delta" to """{"type":"content_block_delta","index":$i,"delta":{"type":"signature_delta","signature":"sig"}}"""
                }
                "text" -> {
                    events += "content_block_start" to """{"type":"content_block_start","index":$i,"content_block":{"type":"text","text":""}}"""
                    events += "content_block_delta" to """{"type":"content_block_delta","index":$i,"delta":{"type":"text_delta","text":"$value"}}"""
                }
                "tool" -> {
                    events += "content_block_start" to """{"type":"content_block_start","index":$i,"content_block":{"type":"tool_use","id":"toolu_1","name":"calculate","input":{}}}"""
                    events += "content_block_delta" to """{"type":"content_block_delta","index":$i,"delta":{"type":"input_json_delta","partial_json":"$value"}}"""
                }
            }
            events += "content_block_stop" to """{"type":"content_block_stop","index":$i}"""
        }
        events += "message_delta" to """{"type":"message_delta","delta":{"stop_reason":"$stop","stop_sequence":null},"usage":{"output_tokens":10}}"""
        events += "message_stop" to """{"type":"message_stop"}"""
        return sse(*events.toTypedArray())
    }

    private val tools = object : Toolbox {
        val calls = mutableListOf<String>()
        override val specs = listOf(ToolSpec("calculate", "Calculate.", """{"type":"object","properties":{"expression":{"type":"string"}},"required":["expression"]}"""))
        override suspend fun run(name: String, arguments: String): Pair<String, ToolActivity> {
            calls += arguments
            return """{"result":"42"}""" to ToolActivity(name, "Calculated 6 * 7 = 42")
        }
    }

    @Test
    fun streamsThinkingAndTextAndRunsTools() = runBlocking {
        var round = 0
        MockServer { _, _ ->
            round++
            "text/event-stream" to if (round == 1) {
                message("tool_use", "thinking" to "Need maths.", "tool" to "{\\\"expression\\\": \\\"6 * 7\\\"}")
            } else {
                message("end_turn", "text" to "It's 42.")
            }
        }.use { server ->
            val secrets = InMemorySecrets().apply { put(Secrets.CLAUDE_API_KEY, "test-key") }
            val engine = ClaudeEngine(secrets, online = { true }, baseUrl = server.url)
            engine.load(ClaudeEngine.MODEL, preferGpu = false, contextTokens = 4096)
            assertTrue(engine.state.value is EngineState.Ready)

            val events = engine.reply(emptyList(), "What is 6 * 7?", ReplyOptions(thinking = true, sampling = null, tools = tools)).toList()
            assertEquals(
                listOf(ReplyEvent.Thought("Need maths."), ReplyEvent.ToolUsed(ToolActivity("calculate", "Calculated 6 * 7 = 42")), ReplyEvent.Text("It's 42.")),
                events.filterNot { it is ReplyEvent.Usage },
            )
            assertEquals("6 * 7", JSONObject(tools.calls.single()).getString("expression"))
            // The second request carries Claude's tool call and the app's result.
            val second = JSONObject(server.requests[1].second)
            assertEquals("claude-opus-5-5", second.getString("model"))
            val messages = second.getJSONArray("messages")
            assertEquals(3, messages.length())
            assertEquals("tool_result", messages.getJSONObject(2).getJSONArray("content").getJSONObject(0).getString("type"))
            assertEquals("adaptive", second.getJSONObject("thinking").getString("type"))
        }
    }

    @Test
    fun needsAKeyAndOnlineFeatures() = runBlocking {
        val engine = ClaudeEngine(InMemorySecrets(), online = { true })
        engine.load(ClaudeEngine.MODEL, preferGpu = false, contextTokens = 4096)
        assertTrue(engine.state.value is EngineState.Failed)
        val offline = ClaudeEngine(InMemorySecrets().apply { put(Secrets.CLAUDE_API_KEY, "k") }, online = { false })
        offline.load(ClaudeEngine.MODEL, preferGpu = false, contextTokens = 4096)
        assertTrue(offline.state.value is EngineState.Failed)
    }
}
