package com.rgfs.chatui.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.MemoryEntity
import com.rgfs.chatui.ledger.Budget
import com.rgfs.chatui.llm.Turn
import com.rgfs.chatui.ledger.WorkingViewBuilder
import com.rgfs.chatui.llm.TokenEstimator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTest {
    @Test
    fun suggest_picksStatementsAboutTheUser() {
        assertEquals("My name is Ada.", Memory.suggest("My name is Ada"))
        assertEquals("I prefer metric units.", Memory.suggest("Hi! I prefer metric units. How tall is Everest?"))
        assertEquals("Always answer in French.", Memory.suggest("Remember that always answer in French"))
        assertEquals("I'm allergic to peanuts.", Memory.suggest("I'm allergic to peanuts."))
    }

    @Test
    fun suggest_skipsQuestionsAndOrdinaryMessages() {
        assertNull(Memory.suggest("What is my name?"))
        assertNull(Memory.suggest("Do I like jazz?"))
        assertNull(Memory.suggest("Explain how aqueducts work."))
        assertNull(Memory.suggest("I like"))
    }

    @Test
    fun instruction_listsMemoriesInTheirOwnWords() {
        assertNull(Memory.instruction(emptyList()))
        val text = Memory.instruction(listOf(MemoryEntity(1, "I live in Lisbon.", 0), MemoryEntity(2, "I'm vegan.", 0)))!!
        assertTrue(text.endsWith("- I live in Lisbon.\n- I'm vegan."))
    }

    @Test
    fun remember_ignoresDuplicates_andForgetAllClears() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val memory = Memory(db.memoryDao())
            memory.remember("I live in Lisbon.")
            memory.remember("  i live in lisbon. ")
            memory.remember("I'm vegan.")
            assertEquals(listOf("I live in Lisbon.", "I'm vegan."), memory.all().map { it.text }.sorted())
            memory.forgetAll()
            assertTrue(memory.all().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun pinnedMemory_comesFirstInTheSystemInstruction() {
        val history = listOf(Turn(true, "hi"), Turn(false, "hello"))
        val view = WorkingViewBuilder.build(
            history, "next", emptyList(), emptyList(), emptyList(), Budget(4096), TokenEstimator(),
            pinned = "The user asked you to remember these things about them, in their own words:\n- I'm vegan.",
        )
        assertTrue(view.systemInstruction!!.startsWith("The user asked you to remember"))
    }
}
