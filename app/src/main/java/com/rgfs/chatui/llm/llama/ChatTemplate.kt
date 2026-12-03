package com.rgfs.chatui.llm.llama

/** A chat message as chat templates see it: role "system", "user" or "assistant". */
data class ChatMessage(val role: String, val content: String)

/**
 * Formats a conversation when the GGUF file has no chat template llama.cpp can apply. ChatML is
 * what most recent instruction-tuned models (Qwen, SmolLM, Phi) were trained on.
 */
object ChatTemplate {
    fun chatMl(messages: List<ChatMessage>, addAssistant: Boolean): String = buildString {
        for (m in messages) append("<|im_start|>").append(m.role).append('\n').append(m.content).append("<|im_end|>\n")
        if (addAssistant) append("<|im_start|>assistant\n")
    }

    /**
     * What to send when [cached] is already in the context: the rest of [formatted] if it
     * continues the cache, or null when the context must be cleared and everything sent.
     */
    fun continuation(cached: String?, formatted: String): String? =
        if (cached != null && cached.isNotEmpty() && formatted.length > cached.length && formatted.startsWith(cached)) {
            formatted.substring(cached.length)
        } else {
            null
        }
}
