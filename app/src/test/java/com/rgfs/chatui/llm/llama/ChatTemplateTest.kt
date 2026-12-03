package com.rgfs.chatui.llm.llama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatTemplateTest {
    @Test
    fun chatMl() {
        val text = ChatTemplate.chatMl(listOf(ChatMessage("system", "Be brief."), ChatMessage("user", "Hi")), addAssistant = true)
        assertEquals("<|im_start|>system\nBe brief.<|im_end|>\n<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n", text)
    }

    @Test
    fun continuesTheCachedText() {
        assertEquals("<|im_end|>\nnext", ChatTemplate.continuation("abc", "abc<|im_end|>\nnext"))
    }

    @Test
    fun restartsWhenTheTextDiffers() {
        assertNull(ChatTemplate.continuation(null, "abc"))
        assertNull(ChatTemplate.continuation("abc", "abc"))
        assertNull(ChatTemplate.continuation("abd", "abc and more"))
    }
}
