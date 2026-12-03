package com.rgfs.chatui.llm

import kotlin.math.ceil

/**
 * Estimates token counts from text length. LiteRT-LM has no tokenizer call, but a conversation
 * reports how many tokens it holds, so after each reply the engine tells [calibrate] how many
 * characters became how many tokens, and the estimate follows the loaded model's tokenizer.
 *
 * It starts at 3.5 characters per token: a little below English's usual 4, so the first estimates
 * err on the side of a fuller context.
 */
class TokenEstimator(initialCharsPerToken: Float = DEFAULT_CHARS_PER_TOKEN) {
    @Volatile
    var charsPerToken: Float = initialCharsPerToken
        private set

    fun estimate(text: String): Int = if (text.isEmpty()) 0 else ceil(text.length / charsPerToken).toInt()

    /** Folds in a measurement: [chars] of text took [tokens] tokens (chat template included). */
    fun calibrate(chars: Int, tokens: Int) {
        if (chars < MIN_SAMPLE_CHARS || tokens <= 0) return
        val measured = (chars.toFloat() / tokens).coerceIn(MIN_CHARS_PER_TOKEN, MAX_CHARS_PER_TOKEN)
        // Moving average: one odd message (code, another language) doesn't swing it far.
        charsPerToken = charsPerToken * (1 - WEIGHT) + measured * WEIGHT
    }

    fun reset() {
        charsPerToken = DEFAULT_CHARS_PER_TOKEN
    }

    companion object {
        const val DEFAULT_CHARS_PER_TOKEN = 3.5f
        private const val MIN_CHARS_PER_TOKEN = 1.5f
        private const val MAX_CHARS_PER_TOKEN = 6f
        private const val MIN_SAMPLE_CHARS = 200
        private const val WEIGHT = 0.3f
    }
}
