package com.rgfs.chatui.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextTrimmerTest {
    private fun user(text: String) = Turn(fromUser = true, text)
    private fun model(text: String) = Turn(fromUser = false, text)

    @Test
    fun keepsEverything_whenItFits() {
        val history = listOf(user("hi"), model("hello"))
        val result = ContextTrimmer.trim(history, "how are you?", budgetTokens = 1000)
        assertEquals(history, result.history)
        assertEquals("how are you?", result.prompt)
        assertEquals(0, result.droppedTurns)
    }

    @Test
    fun dropsOldestExchanges_whole() {
        val long = "x".repeat(400) // 100 tokens
        val history = listOf(user(long), model(long), user(long), model(long), user("short"), model("short"))
        // Room for the prompt and the last two exchanges, not the first.
        val result = ContextTrimmer.trim(history, "next", budgetTokens = 260, estimator = TokenEstimator(4f))
        assertEquals(history.drop(2), result.history)
        assertEquals(2, result.droppedTurns)
        assertTrue(result.history.first().fromUser)
    }

    @Test
    fun neverStartsWithAReply() {
        val history = listOf(user("a".repeat(40)), model("b".repeat(4000)), user("c"), model("d"))
        val result = ContextTrimmer.trim(history, "e", budgetTokens = 100)
        assertEquals(listOf(user("c"), model("d")), result.history)
    }

    @Test
    fun cutsAnOversizedPromptFromTheMiddle() {
        val prompt = "START " + "y".repeat(10_000) + " END?"
        val result = ContextTrimmer.trim(listOf(user("old"), model("reply")), prompt, budgetTokens = 200)
        assertTrue(result.history.isEmpty())
        assertTrue(result.prompt.startsWith("START"))
        assertTrue(result.prompt.endsWith("END?"))
        assertTrue(TokenEstimator().estimate(result.prompt) <= 200)
    }
}
