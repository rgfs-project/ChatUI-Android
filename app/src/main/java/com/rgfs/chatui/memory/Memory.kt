package com.rgfs.chatui.memory

import com.rgfs.chatui.data.MemoryDao
import com.rgfs.chatui.data.MemoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * What the user asked the app to remember. Nothing is saved without the user tapping Remember:
 * [suggest] only finds sentences worth offering.
 */
class Memory(private val dao: MemoryDao, private val clock: () -> Long = System::currentTimeMillis) {
    val memories: Flow<List<MemoryEntity>> = dao.observeAll()

    suspend fun all(): List<MemoryEntity> = dao.all()

    suspend fun remember(text: String) {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || dao.all().any { it.text.equals(clean, ignoreCase = true) }) return
        dao.insert(MemoryEntity(text = clean, createdAt = clock()))
    }

    suspend fun update(id: Long, text: String) = dao.update(id, text.trim())
    suspend fun forget(id: Long) = dao.delete(id)
    suspend fun forgetAll() = dao.deleteAll()

    companion object {
        // Statements about the user themselves: who they are, what they like, how they want answers.
        private val patterns = listOf(
            "my name is", "call me", "i'm called", "i am called",
            "i prefer", "i'd prefer", "i would prefer", "i like", "i love", "i hate", "i don't like", "i dislike",
            "i'm allergic", "i am allergic", "i'm vegetarian", "i am vegetarian", "i'm vegan", "i am vegan",
            "i live in", "i'm from", "i am from", "i work as", "i work at", "i'm a ", "i am a ", "i'm an ", "i am an ",
            "i speak", "i use ", "i have a ", "i have two", "i have three", "my wife", "my husband", "my partner",
            "my son", "my daughter", "my kids", "my dog", "my cat", "my job", "my birthday",
            "always answer", "always reply", "always use", "never use", "please always", "please never", "remember that",
        )
        private val questionStart = Regex("^(what|who|where|when|why|how|which|can|could|would|should|is|are|do|does|did)\\b", RegexOption.IGNORE_CASE)

        /** The first sentence of [message] worth offering to remember, or null. */
        fun suggest(message: String): String? =
            message.split(Regex("(?<=[.!?])\\s+|\n+"))
                .map { it.trim() }
                .firstOrNull { sentence ->
                    val lower = " " + sentence.lowercase() + " "
                    sentence.length in 8..200 && !sentence.endsWith("?") && !questionStart.containsMatchIn(sentence) &&
                        patterns.any { (" $it").let { p -> p in lower } }
                }
                ?.removePrefix("Remember that ")?.removePrefix("remember that ")
                ?.replaceFirstChar { it.uppercase() }
                ?.let { if (it.last() in ".!") it else "$it." }

        /** The memory as the model reads it, first in its context. */
        fun instruction(memories: List<MemoryEntity>): String? =
            if (memories.isEmpty()) {
                null
            } else {
                "The user asked you to remember these things about them, in their own words:\n" +
                    memories.joinToString("\n") { "- ${it.text}" }
            }
    }
}
