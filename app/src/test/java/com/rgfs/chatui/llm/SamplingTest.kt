package com.rgfs.chatui.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SamplingTest {
    @Test
    fun displayNames() {
        assertEquals("Gemma 4 E2B", displayName("gemma-4-E2B-it.litertlm"))
        assertEquals("Gemma 4 E4B", displayName("Gemma-4-E4B-it_int4.litertlm"))
        assertEquals("Gemma3 1B", displayName("Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm"))
        assertEquals("Qwen3 0.6B", displayName("Qwen3-0.6B.litertlm"))
        assertEquals("Phi 4 Mini", displayName("phi-4-mini.litertlm"))
        assertEquals("Qwen3 4B UD-Q4_K_XL", displayName("Qwen3-4B-UD-Q4_K_XL.gguf"))
        assertEquals("SmolLM2 135M Q8_0", displayName("SmolLM2-135M-Instruct-Q8_0.gguf"))
    }

    @Test
    fun families() {
        assertEquals(ModelFamily.Gemma, ModelFamily.of("Gemma 4 E2B"))
        assertEquals(ModelFamily.Qwen, ModelFamily.of("Qwen3.5 2B"))
        assertEquals(ModelFamily.Other, ModelFamily.of("Phi 4 Mini"))
    }

    @Test
    fun presets() {
        assertEquals(Sampling(1.0, 0.95, 64), samplingFor(ModelFamily.Gemma, thinking = true))
        assertEquals(20, samplingFor(ModelFamily.Qwen, thinking = true)?.topK)
        assertEquals(0.7, samplingFor(ModelFamily.Qwen, thinking = false)?.temperature)
        assertEquals(1.5f, samplingFor(ModelFamily.Qwen, thinking = false)?.presencePenalty)
        assertNull(samplingFor(ModelFamily.Other, thinking = false))
    }
}
