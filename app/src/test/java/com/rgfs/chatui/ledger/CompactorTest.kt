package com.rgfs.chatui.ledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Answers summaries with whatever [answer] returns for the prompt. */
private class ScriptedEngine(var answer: (String) -> String) : LlmEngine {
    override val state = MutableStateFlow<EngineState>(EngineState.Ready(LocalModel("/m", "M", 1), Backend.Cpu, false, 4096))
    override val estimator = TokenEstimator()
    val prompts = mutableListOf<String>()
    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = Unit
    override suspend fun unload() = Unit
    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = emptyFlow()
    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String {
        prompts += prompt
        return answer(prompt)
    }
}

@RunWith(AndroidJUnit4::class)
class CompactorTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ChatRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        repo = ChatRepository(db.chatDao())
    }

    @After
    fun tearDown() = db.close()

    private fun chat(exchanges: Int, words: Int = 10): Long = runBlocking {
        val id = repo.createChat("Long chat")
        for (i in 1..exchanges) {
            repo.addMessage(id, "user", "Question $i: " + "lorem ".repeat(words))
            repo.addMessage(id, "assistant", "Answer $i: " + "ipsum ".repeat(words))
        }
        id
    }

    private fun firstTurn(prompt: String) = Regex("Turns (\\d+)").find(prompt)!!.groupValues[1]

    @Test
    fun compact_coversOldTurns_keepsRecent_andSavesFacts() = runBlocking {
        val id = chat(exchanges = 6)
        val engine = ScriptedEngine { p ->
            val t = firstTurn(p)
            "SUMMARY\n- Question $t was asked [t$t]\nFACTS\n- decision | lorem | Lorem it is [t$t]"
        }
        val covered = Compactor(db.ledgerDao(), engine).compact(id, keepRecent = 4, contextTokens = 4096)

        assertEquals(8, covered)
        val episodes = db.ledgerDao().activeEpisodes(id)
        assertEquals(1, episodes.first().fromTurn)
        assertEquals(8, episodes.last().toTurn)
        assertTrue(episodes.none { it.extractive })
        // One fact per subject survives: the newest.
        assertEquals(1, db.ledgerDao().activeFacts(id).size)
        // Nothing new to do.
        assertEquals(0, Compactor(db.ledgerDao(), engine).compact(id, keepRecent = 4, contextTokens = 4096))
    }

    @Test
    fun compact_fallsBackToExtractive_whenTheModelMakesThingsUp() = runBlocking {
        val id = chat(exchanges = 4)
        val engine = ScriptedEngine { "SUMMARY\n- Napoleon arrived in 1805 [t1]\nFACTS\n" }
        Compactor(db.ledgerDao(), engine).compact(id, keepRecent = 2, contextTokens = 4096)

        val episode = db.ledgerDao().activeEpisodes(id).single()
        assertTrue(episode.extractive)
        assertTrue(episode.summary.startsWith("- Asked: Question 1:"))
        assertFalse(episode.summary.contains("Napoleon"))
    }

    @Test
    fun compact_cutsBlocksAtExchanges_andMergesChaptersWhenTheLedgerOverflows() = runBlocking {
        // About 1,000 tokens per exchange: each block is one or two exchanges.
        val id = chat(exchanges = 24, words = 300)
        val long = "lorem ".repeat(120)
        val engine = ScriptedEngine { p ->
            val t = firstTurn(p)
            "SUMMARY\n- $long [t$t]\n- Question $t [t$t]\nFACTS\n"
        }
        Compactor(db.ledgerDao(), engine).compact(id, keepRecent = 4, contextTokens = 4096)

        val active = db.ledgerDao().activeEpisodes(id)
        assertTrue(active.any { it.chapter })
        // Every block starts with a question, and together they cover turns 1-44 without gaps.
        assertTrue(active.all { it.fromTurn % 2 == 1 })
        assertEquals(1, active.first().fromTurn)
        assertEquals(44, active.last().toTurn)
        active.zipWithNext().forEach { (a, b) -> assertEquals(a.toTurn + 1, b.fromTurn) }
    }

    @Test
    fun ledger_recallsOldTurnsByKeyword_onlyFromSummarizedOnes() = runBlocking {
        val id = runBlocking {
            val c = repo.createChat("Trip")
            repo.addMessage(c, "user", "My passport number ends in 4471.")
            repo.addMessage(c, "assistant", "Noted.")
            repo.addMessage(c, "user", "Plan a day in Lisbon.")
            repo.addMessage(c, "assistant", "Sure: trams and pastries.")
            repo.addMessage(c, "user", "And the passport again?")
            repo.addMessage(c, "assistant", "It ends in 4471.")
            c
        }
        val engine = ScriptedEngine { p -> val t = firstTurn(p); "SUMMARY\n- Travel planning [t$t]\nFACTS\n" }
        Compactor(db.ledgerDao(), engine).compact(id, keepRecent = 2, contextTokens = 4096)
        val history = db.ledgerDao().messages(id).map { Turn(it.role == "user", it.text) }

        val view = Ledger(db.ledgerDao()).view(id, history, "What was my passport number?", Budget(4096), TokenEstimator())

        assertEquals(4, view.coveredUpTo)
        assertTrue(view.promptContext!!.contains("[Turn 1, me]: My passport number ends in 4471."))
        // Turn 5 mentions the passport too, but it's still in the recent turns.
        assertFalse(view.promptContext!!.contains("Turn 5"))
    }
}
