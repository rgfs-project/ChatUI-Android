package com.rgfs.chatui.ledger

import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.data.LedgerDao
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.TokenEstimator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** A block's notes: summary lines and facts, each citing its turns. */
data class Notes(val summary: List<String>, val facts: List<NoteFact>, val extractive: Boolean)

data class NoteFact(val type: String, val subject: String, val text: String, val turn: Int)

/**
 * Writes the ledger. Old turns that left the recent window are cut into blocks of about
 * [BLOCK_TOKENS], whole exchanges each, and the model writes a summary and facts for every block.
 * Lines that fail [Grounding] are dropped; if too few survive, picked sentences from the turns
 * stand in (extractive). When the summaries outgrow their share of the window, the oldest are
 * merged into a chapter written again from the raw turns.
 */
class Compactor(
    private val dao: LedgerDao,
    private val engine: LlmEngine,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val estimator: TokenEstimator get() = engine.estimator

    /**
     * Summarizes the turns before the last [keepRecent] ones that aren't summarized yet. Returns
     * how many turns it newly covered. Safe to cancel between blocks.
     */
    suspend fun compact(chatId: Long, keepRecent: Int, contextTokens: Int): Int {
        val budget = Budget(contextTokens)
        val turns = dao.messages(chatId).numbered()
        val covered = dao.activeEpisodes(chatId).filter { it.toTurn <= turns.size }.maxOfOrNull { it.toTurn } ?: 0
        // Stop where the kept recent turns start with a question.
        var end = turns.size - keepRecent
        while (end > covered && end < turns.size && !turns[end].fromUser) end--
        if (end - covered < MIN_BLOCK_TURNS) return 0
        val blocks = blocks(turns.subList(covered, end))
        var newlyCovered = 0
        for (block in blocks) {
            coroutineContext.ensureActive()
            val notes = notesFor(block, maxInputTokens(budget))
            save(chatId, block, notes)
            newlyCovered += block.size
        }
        mergeChapters(chatId, turns, budget)
        return newlyCovered
    }

    /** Cuts [turns] into blocks of whole exchanges of about [BLOCK_TOKENS]. */
    internal fun blocks(turns: List<LedgerTurn>): List<List<LedgerTurn>> {
        val exchanges = mutableListOf<MutableList<LedgerTurn>>()
        for (t in turns) {
            if (t.fromUser || exchanges.isEmpty()) exchanges += mutableListOf(t) else exchanges.last() += t
        }
        val blocks = mutableListOf<MutableList<LedgerTurn>>()
        var tokens = 0
        for (exchange in exchanges) {
            val cost = exchange.sumOf { estimator.estimate(it.text) }
            if (blocks.isEmpty() || tokens >= BLOCK_TOKENS || (tokens + cost > BLOCK_TOKENS * 3 / 2 && tokens > 0)) {
                blocks += mutableListOf<LedgerTurn>()
                tokens = 0
            }
            blocks.last() += exchange
            tokens += cost
        }
        return blocks
    }

    private fun maxInputTokens(budget: Budget) = (budget.available - INSTRUCTION_TOKENS - OUTPUT_TOKENS).coerceAtLeast(512)

    private suspend fun notesFor(block: List<LedgerTurn>, maxInput: Int): Notes {
        val range = block.first().number..block.last().number
        val source = block.joinToString("\n") { it.text }
        val written = try {
            engine.complete(SYSTEM, notesPrompt(transcript(block, maxInput), range), OUTPUT_TOKENS, SUMMARY_SAMPLING)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        return written?.let { validate(parse(it), range, source) } ?: Notes(extractive(block), emptyList(), extractive = true)
    }

    private suspend fun save(chatId: Long, block: List<LedgerTurn>, notes: Notes) {
        val now = clock()
        dao.insertEpisode(
            EpisodeEntity(
                chatId = chatId,
                fromTurn = block.first().number,
                toTurn = block.last().number,
                fromMessageId = block.first().id,
                toMessageId = block.last().id,
                startedAt = block.first().createdAt,
                summary = notes.summary.joinToString("\n"),
                extractive = notes.extractive,
                createdAt = now,
            ),
        )
        for (f in notes.facts) {
            val id = dao.insertFact(FactEntity(chatId = chatId, type = f.type, subject = f.subject, text = f.text, sourceTurn = f.turn, createdAt = now))
            // The newest word on a subject wins.
            dao.supersedeFacts(chatId, f.subject, id)
        }
    }

    /** Merges the oldest summaries into chapters while the ledger is over its share. */
    private suspend fun mergeChapters(chatId: Long, turns: List<LedgerTurn>, budget: Budget) {
        repeat(MAX_CHAPTER_ROUNDS) {
            val active = dao.activeEpisodes(chatId)
            val size = active.sumOf { estimator.estimate(WorkingViewBuilder.episodeBlock(it)) + 1 }
            if (size <= budget.ledger || active.size < 2) return
            coroutineContext.ensureActive()
            val merged = active.take(maxOf(2, active.size / 2))
            val range = merged.first().fromTurn..merged.last().toTurn
            val raw = turns.filter { it.number in range }
            if (raw.isEmpty()) return
            val source = raw.joinToString("\n") { it.text }
            val maxInput = maxInputTokens(budget)
            // Written from the raw turns when they fit; otherwise from the summaries, still checked against the raw turns.
            val input = if (raw.sumOf { estimator.estimate(it.text) + 6 } <= maxInput) {
                transcript(raw, maxInput)
            } else {
                merged.joinToString("\n\n") { "Turns ${it.fromTurn}–${it.toTurn}:\n${it.summary}" }
            }
            val written = try {
                engine.complete(SYSTEM, chapterPrompt(input, range), OUTPUT_TOKENS, SUMMARY_SAMPLING)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val notes = written?.let { validate(parse(it), range, source) }
            val summary = notes?.summary
                ?: merged.mapNotNull { it.summary.lines().firstOrNull { l -> l.isNotBlank() } }.take(MAX_SUMMARY_LINES)
            val chapterId = dao.insertEpisode(
                EpisodeEntity(
                    chatId = chatId,
                    fromTurn = range.first,
                    toTurn = range.last,
                    fromMessageId = merged.first().fromMessageId,
                    toMessageId = merged.last().toMessageId,
                    startedAt = merged.first().startedAt,
                    summary = summary.joinToString("\n"),
                    extractive = notes == null,
                    chapter = true,
                    createdAt = clock(),
                ),
            )
            dao.supersedeEpisodes(merged.map { it.id }, chapterId)
        }
    }

    /** The turns as the model reads them, each cut from the middle if the block is too long. */
    private fun transcript(block: List<LedgerTurn>, maxTokens: Int): String {
        val total = block.sumOf { estimator.estimate(it.text) }
        val scale = if (total > maxTokens) maxTokens.toFloat() / total else 1f
        return block.joinToString("\n\n") { t ->
            val who = if (t.fromUser) "user" else "assistant"
            val keep = (t.text.length * scale).toInt().coerceAtLeast(80)
            val text = if (t.text.length <= keep) t.text else t.text.take(keep / 2) + " […] " + t.text.takeLast(keep / 2)
            "[t${t.number} $who]\n$text"
        }
    }

    companion object {
        const val BLOCK_TOKENS = 1500
        private const val MIN_BLOCK_TURNS = 2
        private const val OUTPUT_TOKENS = 400
        private const val INSTRUCTION_TOKENS = 250
        private const val MAX_SUMMARY_LINES = 6
        private const val MAX_FACTS = 5
        private const val MAX_CHAPTER_ROUNDS = 3
        private val FACT_TYPES = setOf("fact", "decision", "preference", "question")

        /** Summaries should repeat, not create. */
        private val SUMMARY_SAMPLING = Sampling(temperature = 0.2, topP = 0.9, topK = 40)

        private const val SYSTEM =
            "You write short, exact notes about part of a conversation so it can be remembered later. " +
                "Only state what the turns say. Never add names, numbers or dates that aren't in them."

        private const val FORMAT = """Write the notes in exactly this format:
SUMMARY
- one short line per point, ending with the turn it comes from, like [t12] or [t12-13]
FACTS
- type | subject | statement [t12]

Types: fact, decision, preference, question (a question still open). The subject is one to three words.
Write at most 6 summary lines and 5 facts. Leave FACTS empty if there are none."""

        fun notesPrompt(transcript: String, range: IntRange) =
            "Turns ${range.first}–${range.last} of the conversation:\n\n$transcript\n\n$FORMAT"

        fun chapterPrompt(input: String, range: IntRange) =
            "Turns ${range.first}–${range.last} of the conversation, to be summarized as one chapter:\n\n$input\n\n$FORMAT"

        /** Reads the model's notes; tolerant of bullets, case and stray text. */
        fun parse(text: String): Notes {
            val summary = mutableListOf<String>()
            val facts = mutableListOf<NoteFact>()
            var section = ""
            for (raw in text.lines()) {
                val line = raw.trim().trim('*', '#').trim()
                when {
                    line.equals("SUMMARY", true) || line.equals("SUMMARY:", true) -> section = "s"
                    line.equals("FACTS", true) || line.equals("FACTS:", true) -> section = "f"
                    !(raw.trim().startsWith("-") || raw.trim().startsWith("•") || raw.trim().startsWith("*")) -> Unit
                    section == "s" -> summary += "- " + Grounding.strip(raw.trim()).let { stripped ->
                        // Keep the citations, which strip() removed.
                        val cites = Regex("""\[\s*t\d+(?:\s*[-–]\s*t?\d+)?\s*]""", RegexOption.IGNORE_CASE).findAll(raw).joinToString(" ") { it.value }
                        if (cites.isEmpty()) stripped else "$stripped $cites"
                    }
                    section == "f" -> {
                        val parts = raw.trim().removePrefix("-").removePrefix("•").removePrefix("*").split("|").map { it.trim() }
                        if (parts.size >= 3) {
                            val turn = Grounding.citations(parts.drop(2).joinToString("|")).firstOrNull()?.first ?: continue
                            facts += NoteFact(
                                type = parts[0].lowercase(),
                                subject = parts[1].lowercase().take(40),
                                text = parts.drop(2).joinToString(" | "),
                                turn = turn,
                            )
                        }
                    }
                }
            }
            return Notes(summary, facts, extractive = false)
        }

        /** Keeps the grounded lines; null when too few survive to trust the rest. */
        fun validate(notes: Notes, range: IntRange, source: String): Notes? {
            val good = notes.summary.filter { Grounding.citesWithin(it, range) && Grounding.grounded(it, source) }
            if (good.isEmpty() || good.size * 2 < notes.summary.size) return null
            val facts = notes.facts.filter {
                it.type in FACT_TYPES && it.turn in range && it.subject.isNotBlank() &&
                    Grounding.grounded(it.text, source) && Grounding.grounded(it.subject, source)
            }
            return Notes(good.take(MAX_SUMMARY_LINES), facts.take(MAX_FACTS), extractive = false)
        }

        /** The fallback: each question's first sentence, and the last answer's. */
        fun extractive(block: List<LedgerTurn>): List<String> {
            val lines = block.map { t -> (if (t.fromUser) "Asked: " else "Answered: ") + firstSentence(t.text) + " [t${t.number}]" }
            if (lines.size <= MAX_SUMMARY_LINES) return lines.map { "- $it" }
            val questions = block.indices.filter { block[it].fromUser }.map { lines[it] }
            return (questions.take(MAX_SUMMARY_LINES - 1) + lines.last()).map { "- $it" }
        }

        private fun firstSentence(text: String): String {
            val plain = text.replace(Regex("[`#*_>]+"), "").replace(Regex("\\s+"), " ").trim()
            val end = Regex("""[.!?](\s|$)""").find(plain)?.range?.first
            val sentence = if (end != null && end < 160) plain.substring(0, end + 1) else plain
            return if (sentence.length <= 160) sentence else sentence.take(159).trimEnd() + "…"
        }
    }
}
