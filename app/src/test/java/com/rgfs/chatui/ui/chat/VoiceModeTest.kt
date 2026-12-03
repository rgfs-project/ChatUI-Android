package com.rgfs.chatui.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Voice mode reads a reply out only once it's finished, and never an older one. */
class VoiceModeTest {
    private fun user(id: Long) = Message(id, Role.User, "question $id")
    private fun reply(id: Long, streaming: Boolean = false) = Message(id, Role.Assistant, "answer $id", streaming = streaming)

    @Test
    fun waitsForTheNewReply() {
        val before = listOf(user(1), reply(2))
        // Just sent: the chat hasn't changed yet, so the old reply must not be read again.
        assertNull(finishedReply(before, sentAfter = 2, isGenerating = false))
        // The question is in, the reply is being written.
        assertNull(finishedReply(before + user(3), sentAfter = 2, isGenerating = true))
        assertNull(finishedReply(before + user(3) + reply(4, streaming = true), sentAfter = 2, isGenerating = true))
        assertNull(finishedReply(before + user(3) + reply(4, streaming = true), sentAfter = 2, isGenerating = false))
        // Done: read it.
        assertEquals(4L, finishedReply(before + user(3) + reply(4), sentAfter = 2, isGenerating = false)?.id)
    }

    @Test
    fun firstMessageOfAChat() {
        assertNull(finishedReply(emptyList(), sentAfter = -1, isGenerating = false))
        assertNull(finishedReply(listOf(user(1)), sentAfter = -1, isGenerating = true))
        assertEquals(2L, finishedReply(listOf(user(1), reply(2)), sentAfter = -1, isGenerating = false)?.id)
    }
}
