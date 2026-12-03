package com.rgfs.chatui.eval

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.ledger.Budget
import com.rgfs.chatui.ledger.Compactor
import com.rgfs.chatui.ledger.Ledger
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.Turn
import com.rgfs.chatui.llm.llama.LlamaEngine
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Compares three ways of fitting a long chat into a small context window, by asking about
 * details from its start (PLAN.md, "Long chats"):
 *  - truncation: the oldest turns are dropped;
 *  - rolling summary: one summary of everything older than the recent turns;
 *  - Ledger: the app's own compaction, with facts, episode summaries and recall.
 * Skipped unless LLAMA_HOST_LIB (a desktop build of src/main/cpp) and LLAMA_EVAL_MODEL (a GGUF
 * chat model; 1B or larger gives meaningful numbers) are set. Writes a table to
 * build/outputs/eval/compaction.md.
 */
@RunWith(AndroidJUnit4::class)
class CompactionEvalTest {
    private val model = System.getenv("LLAMA_EVAL_MODEL")?.let(::File)
    private val lib = System.getenv("LLAMA_HOST_LIB")

    @Test
    fun compareStrategies() = runBlocking {
        assumeTrue(model?.canRead() == true && lib != null)
        val engine = LlamaEngine("$lib/bin")
        engine.load(LocalModel(model!!.path, model.name, model.length()), preferGpu = false, contextTokens = CONTEXT)
        check(engine.state.value is EngineState.Ready) { "${engine.state.value}" }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = ChatRepository(db.chatDao())
        val ledger = Ledger(db.ledgerDao())
        val compactor = Compactor(db.ledgerDao(), engine)

        val history = Chat.turns()
        val chatId = repo.createChat(history.first().text)
        history.forEach { repo.addMessage(chatId, if (it.fromUser) "user" else "assistant", it.text) }
        val budget = Budget(engine.contextFor())
        val recent = 6

        val started = System.currentTimeMillis()
        compactor.compact(chatId, keepRecent = recent, contextTokens = budget.contextTokens)
        val compactMs = System.currentTimeMillis() - started
        val older = history.dropLast(recent)
        val rolling = engine.complete(
            "Summarize this conversation in at most 200 words. Keep every name, number, date and preference the user mentioned.",
            older.joinToString("\n") { (if (it.fromUser) "User: " else "Assistant: ") + it.text },
            maxOutputTokens = 400,
        )

        val rows = Chat.questions.map { (question, expected) ->
            val truncation = ask(engine, history, question, ReplyOptions(false, GREEDY))
            val summary = ask(engine, history.takeLast(recent), question, ReplyOptions(false, GREEDY, systemInstruction = "Earlier in this chat:\n$rolling"))
            val view = ledger.view(chatId, history, question, budget, engine.estimator)
            val ledgered = ask(engine, view.history, question, ReplyOptions(false, GREEDY, systemInstruction = view.systemInstruction, promptContext = view.promptContext))
            Row(question, expected, truncation, summary, ledgered)
        }
        report(rows, compactMs)
        engine.unload()
        db.close()
    }

    private suspend fun ask(engine: LlmEngine, history: List<Turn>, question: String, options: ReplyOptions): String =
        engine.reply(history, question, options).toList().filterIsInstance<ReplyEvent.Text>().joinToString("") { it.text }.trim()

    private fun LlmEngine.contextFor() = (state.value as EngineState.Ready).contextTokens

    private class Row(val question: String, val expected: String, vararg val answers: String) {
        fun score(i: Int) = expected.lowercase() in answers[i].lowercase()
    }

    private fun report(rows: List<Row>, compactMs: Long) {
        val names = listOf("Truncation", "Rolling summary", "Ledger")
        val text = buildString {
            appendLine("# Compaction evaluation")
            appendLine()
            appendLine("Model: ${model!!.name}. Context: $CONTEXT tokens. Chat: ${Chat.turns().size} turns. Ledger compaction took ${compactMs / 1000} s.")
            appendLine()
            appendLine("| Strategy | Correct |")
            appendLine("|---|---|")
            names.forEachIndexed { i, n -> appendLine("| $n | ${rows.count { it.score(i) }} / ${rows.size} |") }
            appendLine()
            rows.forEach { r ->
                appendLine("## ${r.question} (expects “${r.expected}”)")
                names.forEachIndexed { i, n -> appendLine("- ${if (r.score(i)) "✓" else "✗"} **$n:** ${r.answers[i].replace('\n', ' ').take(300)}") }
                appendLine()
            }
        }
        val out = File("build/outputs/eval/compaction.md").apply { parentFile?.mkdirs() }
        out.writeText(text)
        println(text)
    }

    /** A long chat about planning a trip, with details planted early and small talk after. */
    private object Chat {
        private val planted = listOf(
            "Hi! I'm planning a trip to Lisbon with my sister Ingrid in early May." to "Lovely! Lisbon is mild in May. How can I help you plan?",
            "We've booked a flat in Alfama, the host's door code is 4719." to "Good choice, Alfama is the old quarter. Keep that code somewhere safe.",
            "Ingrid is allergic to cashews, so we need to be careful with food." to "Noted: cashews are an allergy. Tell restaurants \"alergia a cajus\".",
            "Our budget is 1800 euros for the whole week, flights already paid." to "1800 euros for a week is comfortable for two in Lisbon outside the flights.",
            "My flight lands at 14:35 on May 3rd, Ingrid arrives the next morning." to "Then you'll have the first evening alone; the metro reaches Alfama in about 30 minutes.",
        )
        private val topics = listOf(
            "tram 28", "Belém tower", "pastéis de nata", "fado bars", "Sintra day trip", "LX Factory", "the Oceanarium",
            "Cascais beaches", "miradouros", "Time Out Market", "the Gulbenkian museum", "Feira da Ladra", "ginjinha",
            "the Santa Justa lift", "Bairro Alto at night", "rain gear", "Portuguese phrases", "tipping", "SIM cards",
            "Lisbon card", "Jerónimos monastery",
        )

        fun turns(): List<Turn> = buildList {
            planted.forEach { (q, a) -> add(Turn(true, q)); add(Turn(false, a)) }
            topics.forEach { t ->
                add(Turn(true, "What should we know about $t? Give me a few practical tips."))
                add(Turn(false, "About $t: go early in the day to avoid crowds, check opening hours the day before since they change by season, carry some cash for small vendors, and combine it with nearby sights so you don't spend the afternoon crossing the city. Locals are friendly if you try a few words of Portuguese first."))
            }
        }

        val questions = listOf(
            "What is the door code for our flat?" to "4719",
            "What is my sister allergic to?" to "cashew",
            "What time does my flight land?" to "14:35",
            "What's our budget for the week, in euros?" to "1800",
            "Which neighbourhood is our flat in?" to "Alfama",
            "What's my sister's name?" to "Ingrid",
        )
    }

    companion object {
        private const val CONTEXT = 2048
        private val GREEDY = Sampling(temperature = 0.0, topP = 1.0, topK = 1)
    }
}
