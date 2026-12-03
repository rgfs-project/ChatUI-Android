package com.rgfs.chatui.ledger

import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.llm.Turn
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerLogicTest {
    private val source = "We picked Room 2.8 for storage on 3 March. Maria asked for dark mode."

    @Test
    fun grounding_needsCitationsInsideTheBlock() {
        assertTrue(Grounding.citesWithin("- Picked Room [t5]", 5..8))
        assertTrue(Grounding.citesWithin("- Picked Room [t5-7]", 5..8))
        assertFalse(Grounding.citesWithin("- Picked Room [t9]", 5..8))
        assertFalse(Grounding.citesWithin("- Picked Room", 5..8))
    }

    @Test
    fun grounding_rejectsInventedNamesAndNumbers() {
        assertTrue(Grounding.grounded("- They picked Room 2.8 on 3 March [t5]", source))
        assertTrue(Grounding.grounded("- Maria wants dark mode [t6]", source))
        assertTrue(Grounding.grounded("- Discussed storage [t5]", source))
        assertFalse(Grounding.grounded("- Bob agreed [t6]", source))
        assertFalse(Grounding.grounded("- They picked Room 2.9 [t5]", source))
        assertFalse(Grounding.grounded("- They asked Jonathan about it [t5]", source))
    }

    @Test
    fun parse_readsSummaryAndFacts() {
        val notes = Compactor.parse(
            """
            **SUMMARY**
            - Picked Room 2.8 for storage [t5]
            * Maria asked for dark mode [t6]
            FACTS
            - decision | storage | Use Room 2.8 [t5]
            - preference | theme | Dark mode [t6]
            - broken line
            """.trimIndent(),
        )
        assertEquals(2, notes.summary.size)
        assertTrue(notes.summary[0].endsWith("[t5]"))
        assertEquals(listOf("storage", "theme"), notes.facts.map { it.subject })
        assertEquals(6, notes.facts[1].turn)
    }

    @Test
    fun validate_dropsBadLines_andGivesUpWhenMostAreBad() {
        val good = Notes(listOf("- Picked Room 2.8 [t5]", "- Maria asked for dark mode [t6]", "- Bob agreed [t6]"), emptyList(), false)
        val kept = Compactor.validate(good, 5..6, source)!!
        assertEquals(2, kept.summary.size)

        val bad = Notes(listOf("- Picked Room 2.8 [t5]", "- Bob agreed [t6]", "- On 4 April [t6]", "- Nothing [t9]"), emptyList(), false)
        assertNull(Compactor.validate(bad, 5..6, source))
    }

    @Test
    fun validate_keepsOnlyGroundedFactsOfKnownTypes() {
        val notes = Notes(
            listOf("- Picked Room [t5]"),
            listOf(
                NoteFact("decision", "storage", "Use Room 2.8 [t5]", 5),
                NoteFact("rumour", "storage", "Use Room [t5]", 5),
                NoteFact("fact", "storage", "Use Room 3.0 [t5]", 5),
                NoteFact("fact", "storage", "Use Room [t9]", 9),
            ),
            false,
        )
        assertEquals(listOf("Use Room 2.8 [t5]"), Compactor.validate(notes, 5..6, source)!!.facts.map { it.text })
    }

    @Test
    fun extractive_quotesFirstSentencesWithCitations() {
        val block = listOf(
            LedgerTurn(3, 3, true, "How do **aqueducts** work? I mean the slope.", 0),
            LedgerTurn(4, 4, false, "They rely on gravity. A gentle slope keeps water moving.", 0),
        )
        assertEquals(
            listOf("- Asked: How do aqueducts work? [t3]", "- Answered: They rely on gravity. [t4]"),
            Compactor.extractive(block),
        )
    }

    @Test
    fun viewBuilder_putsSummariesFactsAndRecallAroundTheRecentTurns() {
        val history = (1..8).map { Turn(fromUser = it % 2 == 1, text = "turn $it") }
        val episode = EpisodeEntity(chatId = 1, fromTurn = 1, toTurn = 4, fromMessageId = 1, toMessageId = 4, startedAt = 0, summary = "- Talked about turn one [t1]", createdAt = 0)
        val fact = FactEntity(chatId = 1, type = "decision", subject = "storage", text = "Use Room [t2]", sourceTurn = 2, createdAt = 0)
        val recalled = LedgerTurn(1, 1, true, "turn 1", 0)
        val view = WorkingViewBuilder.build(history, "next", listOf(episode), listOf(fact), listOf(recalled), Budget(4096), TokenEstimator())

        assertEquals(4, view.coveredUpTo)
        assertEquals(history.drop(4), view.history)
        assertTrue(view.systemInstruction!!.contains("- [decision] storage: Use Room (turn 2)"))
        assertTrue(view.systemInstruction!!.contains("Turns 1–4"))
        assertFalse(view.systemInstruction!!.contains("[t1]"))
        assertTrue(view.promptContext!!.contains("[Turn 1, me]: turn 1"))
        assertEquals(listOf(1), view.recalledTurns)
    }

    @Test
    fun viewBuilder_withoutLedger_isThePlainChat() {
        val history = listOf(Turn(true, "hi"), Turn(false, "hello"))
        val view = WorkingViewBuilder.build(history, "next", emptyList(), emptyList(), emptyList(), Budget(4096), TokenEstimator())
        assertNull(view.systemInstruction)
        assertNull(view.promptContext)
        assertEquals(history, view.history)
    }

    @Test
    fun viewBuilder_keepsTheNewestSummariesWhenTheyOverflowTheirShare() {
        val long = "- " + "word ".repeat(150) + "[t1]"
        val episodes = (0 until 10).map { i ->
            EpisodeEntity(chatId = 1, fromTurn = i * 2 + 1, toTurn = i * 2 + 2, fromMessageId = 0, toMessageId = 0, startedAt = 0, summary = long, createdAt = 0)
        }
        val history = (1..22).map { Turn(it % 2 == 1, "t$it") }
        val view = WorkingViewBuilder.build(history, "next", episodes, emptyList(), emptyList(), Budget(4096), TokenEstimator())
        val system = view.systemInstruction!!
        assertTrue(system.contains("Turns 19–20"))
        assertFalse(system.contains("Turns 1–2 "))
        assertTrue(system.contains("oldest summaries are left out"))
    }

    @Test
    fun recall_keywordsAndTimeWords() {
        assertEquals(listOf("roman", "aqueducts", "slope"), Recall.keywords("What did you say about the Roman aqueducts' slope?"))
        val now = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 10, 15, 0) }.timeInMillis
        val yesterday = Recall.timeRange("what did we discuss yesterday", now)!!
        val startOfToday = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        assertEquals(startOfToday - 86_400_000, yesterday.first)
        assertNotNull(Recall.timeRange("3 days ago you said", now))
        assertNull(Recall.timeRange("tell me a story", now))
        assertEquals("roman* OR aqueducts*", Recall.matchQuery(listOf("roman", "aqueducts")))
    }

    @Test
    fun recall_ranksByMatchesThenNewest() {
        val a = LedgerTurn(1, 1, true, "roman roads", 0)
        val b = LedgerTurn(2, 2, true, "roman aqueducts", 0)
        val c = LedgerTurn(3, 3, true, "roman baths", 0)
        assertEquals(listOf(b, c, a), Recall.rank(listOf(a, b, c), listOf("roman", "aqueducts"), emptySet()))
        assertEquals(a, Recall.rank(listOf(a, b, c), listOf("roman", "aqueducts"), setOf(1)).first())
    }
}
