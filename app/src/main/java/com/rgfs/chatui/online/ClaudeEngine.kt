package com.rgfs.chatui.online

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigAdaptive
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.ToolSpec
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
import com.fasterxml.jackson.databind.ObjectMapper
import java.util.Base64

/**
 * Claude through the Anthropic API (an online add-on). Replies stream; Claude's reasoning comes
 * back as a summary and shows as thinking; the app's tools (library, chats, files, time) work
 * as they do with local models. The API key comes from [Secrets] for every request, so removing
 * it takes effect at once.
 */
class ClaudeEngine(
    private val secrets: Secrets,
    private val online: () -> Boolean,
    /** For tests: another address for the API. */
    private val baseUrl: String? = null,
) : LlmEngine {
    private val _state = MutableStateFlow<EngineState>(EngineState.NoModel)
    override val state: StateFlow<EngineState> = _state.asStateFlow()
    override val estimator = TokenEstimator()
    override val runtimeName = "Claude API"

    private val json = ObjectMapper()
    private var client: AnthropicClient? = null
    private var clientKey: String? = null

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) {
        _state.value = when {
            !online() -> EngineState.Failed(model, "Turn on online features in Settings to use Claude.")
            secrets.get(Secrets.CLAUDE_API_KEY).isNullOrBlank() -> EngineState.Failed(model, "Add a Claude API key in Settings first.")
            else -> EngineState.Ready(model, Backend.Cloud, supportsThinking = true, contextTokens = CONTEXT_TOKENS, supportsImages = true)
        }
    }

    override suspend fun unload() {
        _state.value = EngineState.NoModel
    }

    private fun client(): AnthropicClient {
        check(online()) { "Online features are off." }
        val key = secrets.get(Secrets.CLAUDE_API_KEY) ?: throw IllegalStateException("Add a Claude API key in Settings first.")
        client?.takeIf { clientKey == key }?.let { return it }
        client?.close()
        return AnthropicOkHttpClient.builder().apiKey(key).apply { baseUrl?.let { baseUrl(it) } }.build().also {
            client = it
            clientKey = key
        }
    }

    private fun modelId(): String = (_state.value as? EngineState.Ready)?.model?.path?.removePrefix(PREFIX) ?: DEFAULT_MODEL

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = flow {
        val messages = mutableListOf<MessageParam>()
        history.forEach { turn ->
            messages += if (turn.fromUser) user(turn.text) else assistant(turn.text)
        }
        val text = options.promptContext?.takeIf { it.isNotBlank() }?.let { "$it\n\n$prompt" } ?: prompt
        messages += if (options.images.isEmpty()) {
            user(text)
        } else {
            val blocks = options.images.map { bytes ->
                ContentBlockParam.ofImage(
                    Base64ImageSource.builder()
                        .mediaType(Base64ImageSource.MediaType.IMAGE_JPEG)
                        .data(Base64.getEncoder().encodeToString(bytes))
                        .build(),
                )
            } + ContentBlockParam.ofText(text)
            MessageParam.ofUserOfContentBlockParams(blocks)
        }
        val tools = options.tools?.specs.orEmpty().map(::toolOf)
        var usage = 0L
        repeat(MAX_TOOL_ROUNDS) {
            val params = MessageCreateParams.builder()
                .model(modelId())
                .maxTokens(MAX_OUTPUT_TOKENS)
                .messages(messages)
                .thinking(ThinkingConfigAdaptive.builder().display(ThinkingConfigAdaptive.Display.SUMMARIZED).build())
                .outputConfig(OutputConfig.builder().effort(if (options.thinking) OutputConfig.Effort.MEDIUM else OutputConfig.Effort.LOW).build())
                .apply {
                    options.systemInstruction?.takeIf { it.isNotBlank() }?.let { system(it) }
                    tools.forEach { addTool(it) }
                }
                .build()
            val accumulator = MessageAccumulator.create()
            translateErrors {
                client().messages().createStreaming(params).use { stream ->
                    val events = stream.stream().iterator()
                    while (events.hasNext()) {
                        // Stopping closes the stream, which ends the request.
                        currentCoroutineContext().ensureActive()
                        val delta = accumulator.accumulate(events.next()).contentBlockDelta().orElse(null)?.delta() ?: continue
                        delta.thinking().orElse(null)?.let { emit(ReplyEvent.Thought(it.thinking())) }
                        delta.text().orElse(null)?.let { emit(ReplyEvent.Text(it.text())) }
                    }
                }
            }
            val message = accumulator.message()
            usage = message.usage().inputTokens() + message.usage().outputTokens()
            val toolUses = message.content().mapNotNull { it.toolUse().orElse(null) }
            if (message.stopReason().orElse(null) != StopReason.TOOL_USE || toolUses.isEmpty() || options.tools == null) {
                emit(ReplyEvent.Usage(usage.toInt()))
                return@flow
            }
            messages += message.toParam()
            val results = toolUses.map { use ->
                val arguments = json.writeValueAsString(use._input().convert(Any::class.java))
                val (result, activity) = options.tools.run(use.name(), arguments)
                emit(ReplyEvent.ToolUsed(activity))
                ContentBlockParam.ofToolResult(ToolResultBlockParam.builder().toolUseId(use.id()).content(result).build())
            }
            messages += MessageParam.ofUserOfContentBlockParams(results)
        }
        emit(ReplyEvent.Usage(usage.toInt()))
    }.flowOn(Dispatchers.IO)

    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String = withContext(Dispatchers.IO) {
        val params = MessageCreateParams.builder()
            .model(modelId())
            // Room for the reasoning Claude does first, plus the answer.
            .maxTokens((maxOutputTokens + COMPLETE_THINKING_TOKENS).toLong())
            .system(system)
            .addUserMessage(prompt)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .build()
        translateErrors {
            client().messages().create(params).content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("").trim()
        }
    }

    private suspend fun <T> translateErrors(block: suspend () -> T): T = try {
        block()
    } catch (e: UnauthorizedException) {
        throw IllegalStateException("Claude refused the API key. Check it in Settings.", e)
    } catch (e: PermissionDeniedException) {
        throw IllegalStateException("This API key can't use ${modelId()}.", e)
    } catch (e: RateLimitException) {
        throw IllegalStateException("Too many requests to Claude right now. Wait a moment and try again.", e)
    } catch (e: OverloadedException) {
        throw IllegalStateException("Claude is busy right now. Try again in a moment.", e)
    } catch (e: AnthropicServiceException) {
        throw IllegalStateException("Claude couldn't answer (error ${e.statusCode()}).", e)
    } catch (e: AnthropicIoException) {
        throw IllegalStateException("Couldn't reach Claude. Check the internet connection.", e)
    }

    private fun user(text: String) = MessageParam.ofUser(text)
    private fun assistant(text: String) = MessageParam.ofAssistant(text)

    private fun toolOf(spec: ToolSpec): Tool {
        @Suppress("UNCHECKED_CAST")
        val schema = json.readValue(spec.parametersJson, Map::class.java) as Map<String, Any?>
        val properties = Tool.InputSchema.Properties.builder()
        (schema["properties"] as? Map<*, *>)?.forEach { (name, value) -> properties.putAdditionalProperty(name.toString(), JsonValue.from(value)) }
        return Tool.builder()
            .name(spec.name)
            .description(spec.description)
            .inputSchema(
                Tool.InputSchema.builder()
                    .properties(properties.build())
                    .required((schema["required"] as? List<*>)?.map { it.toString() }.orEmpty())
                    .build(),
            )
            .build()
    }

    companion object {
        /** Model "files" for Claude are named `claude:<model id>`. */
        const val PREFIX = "claude:"
        const val DEFAULT_MODEL = "claude-opus-5-5"
        val MODEL = LocalModel(PREFIX + DEFAULT_MODEL, "Claude Opus 5.5", 0)
        private const val CONTEXT_TOKENS = 200_000
        private const val MAX_OUTPUT_TOKENS = 16_000L
        private const val COMPLETE_THINKING_TOKENS = 4_000
        private const val MAX_TOOL_ROUNDS = 8
    }
}
