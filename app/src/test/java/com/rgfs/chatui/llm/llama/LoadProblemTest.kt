package com.rgfs.chatui.llm.llama

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LoadProblemTest {
    private val gb = 1_000_000_000L

    @Test fun fitsWhenWellUnderMemory() = assertNull(loadProblem(4 * gb, 8 * gb))

    @Test fun refusesWhenOverThreeQuarters() = assertNotNull(loadProblem(7 * gb, 8 * gb))

    @Test fun tryAnywayWhenMemoryIsUnknown() = assertNull(loadProblem(40 * gb, null))
}
