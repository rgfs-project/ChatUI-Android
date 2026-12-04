package com.rgfs.chatui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.rgfs.chatui.ui.markdown.StreamFade
import org.junit.Test
import kotlin.random.Random

/**
 * Replies are parsed again after every streamed piece, so the parser sees every half-written
 * state of a reply: an unclosed fence, a dangling "**", a table missing its divider. None of it
 * may throw.
 */
class StreamingFuzzTest {
    private val sample = """
        # Sushi

        Sushi is a **staple** Japanese dish made with *vinegared* rice [1] and `nori`.

        ## History
        1. Fermented fish in rice
        2) The Edo period, in [old Tokyo](https://example.com/edo)
           - nested item with ~~strike~~
           - [x] done
           - [ ] not done

        > A quote with **bold
        > across lines**

        | Kind | Price |
        |:-----|------:|
        | Nigiri | ${'$'}3 |
        | Maki | ${'$'}5 |

        ```kotlin
        fun main() { println("hi ${'$'}{1 + 2}") /* comment */ }
        ```

        ---
        Line with a break
        and https://bare.example.org link.
        ```
    """.trimIndent()

    @Test fun everyPrefixOfARichReplyParses() {
        for (i in 0..sample.length) parseAll(sample.substring(0, i))
    }

    @Test fun randomMarkdownishTextParses() {
        val pieces = listOf(
            "#", "##", " ", "  ", "\n", "\n\n", "*", "**", "_", "~~", "`", "```", "```kotlin\n", "[", "]", "(", ")",
            "[1]", "|", "|---|", ":-", "-", "- ", "1. ", "2) ", "> ", "x", "word", "https://a.b", "\t", "\r\n", "[ ] ", "[x] ",
            "---", "***", "\\", "<", ">", "'", "\"", "/*", "*/", "//", "${'$'}{", "}", "{", "0", "é", "😀",
        )
        val random = Random(42)
        repeat(4_000) {
            val text = buildString { repeat(random.nextInt(1, 40)) { append(pieces[random.nextInt(pieces.size)]) } }
            parseAll(text)
        }
    }

    @Test fun fadeNeverThrowsOnOddInput() {
        val random = Random(7)
        repeat(2_000) {
            val fade = StreamFade(random.nextInt(0, 50))
            var length = 0
            repeat(random.nextInt(0, 6)) {
                length += random.nextInt(0, 30)
                fade.add(length, time = it * random.nextLong(0, 400))
            }
            fade.now = random.nextLong(0, 3_000)
            val text = AnnotatedString("x".repeat(random.nextInt(0, 60)) + if (random.nextBoolean()) "\n " else "")
            fade.apply(text, sourceEnd = random.nextInt(-10, 200), color = Color.Black)
            fade.apply(text, sourceEnd = random.nextInt(-10, 200), color = Color.Black, source = "x* `\n".repeat(random.nextInt(0, 30)))
            fade.alphaAt(random.nextInt(-100, 300))
            if (random.nextInt(10) == 0) fade.reset(random.nextInt(0, 20))
        }
    }

    private fun parseAll(text: String) {
        val blocks = Markdown.parse(text)
        fun walk(items: List<Block>) {
            for (block in items) when (block) {
                is Block.Code -> listOf(block.language, "kotlin", "python", "js", "json", "").forEach { Highlighter.tokens(block.text, it) }
                is Block.ListBlock -> block.items.forEach { walk(it.blocks) }
                is Block.Quote -> walk(block.blocks)
                else -> Unit
            }
        }
        walk(blocks)
        Highlighter.tokens(text, "kotlin")
    }
}
