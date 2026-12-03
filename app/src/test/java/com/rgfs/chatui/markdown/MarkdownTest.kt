package com.rgfs.chatui.markdown

import com.rgfs.chatui.markdown.Inline.Citation
import com.rgfs.chatui.markdown.Inline.Code
import com.rgfs.chatui.markdown.Inline.Emphasis
import com.rgfs.chatui.markdown.Inline.Link
import com.rgfs.chatui.markdown.Inline.Strike
import com.rgfs.chatui.markdown.Inline.Strong
import com.rgfs.chatui.markdown.Inline.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun inline(text: String) = (Markdown.parse(text).single() as Block.Paragraph).content

    @Test
    fun headingsParagraphsAndRules() {
        val blocks = Markdown.parse("# Title\n\nFirst line\nsame paragraph.\n\n---\n\n### Small ###")
        assertEquals(Block.Heading(1, listOf(Text("Title"))), blocks[0])
        assertEquals(Block.Paragraph(listOf(Text("First line same paragraph."))), blocks[1])
        assertEquals(Block.Rule, blocks[2])
        assertEquals(Block.Heading(3, listOf(Text("Small"))), blocks[3])
        // "#hashtag" isn't a heading.
        assertTrue(Markdown.parse("#hashtag").single() is Block.Paragraph)
    }

    @Test
    fun emphasis() {
        assertEquals(listOf(Text("a "), Strong(listOf(Text("bold"))), Text(" and "), Emphasis(listOf(Text("it"))), Text(".")), inline("a **bold** and *it*."))
        assertEquals(listOf(Strong(listOf(Emphasis(listOf(Text("both")))))), inline("***both***"))
        assertEquals(listOf(Emphasis(listOf(Text("a "), Strong(listOf(Text("b")))))), inline("*a **b***"))
        assertEquals(listOf(Strike(listOf(Text("gone")))), inline("~~gone~~"))
        // Underscores inside words and lone stars stay as text.
        assertEquals(listOf(Text("snake_case_name and 2 * 3 * 4")), inline("snake_case_name and 2 * 3 * 4"))
        // Unclosed, as mid-stream.
        assertEquals("**not yet", Markdown.plain(inline("**not yet")))
    }

    @Test
    fun codeLinksAndCitations() {
        assertEquals(listOf(Text("run "), Code("a*b*c"), Text(" now")), inline("run `a*b*c` now"))
        assertEquals(listOf(Code("has ` tick")), inline("`` has ` tick ``"))
        assertEquals(listOf(Link("https://x.org", listOf(Text("site")))), inline("[site](https://x.org)"))
        assertEquals(listOf(Text("see "), Link("https://kiwix.org/en", listOf(Text("https://kiwix.org/en"))), Text(".")), inline("see https://kiwix.org/en."))
        assertEquals(listOf(Text("Built in 312 BC "), Citation(1), Citation(2), Text(".")), inline("Built in 312 BC [1][2]."))
        assertEquals(listOf(Text("[not a link] *")), inline("\\[not a link] \\*"))
    }

    @Test
    fun fencedCode_keepsItsText_andAnUnclosedFenceRunsToTheEnd() {
        val blocks = Markdown.parse("Before\n```kotlin\nval x = 1\n\nfun f() = x * 2\n```\nAfter")
        assertEquals(Block.Code("kotlin", "val x = 1\n\nfun f() = x * 2"), blocks[1])
        assertEquals(Block.Paragraph(listOf(Text("After"))), blocks[2])
        val streaming = Markdown.parse("```py\nprint('hi')")
        assertEquals(Block.Code("py", "print('hi')", closed = false), streaming.single())
    }

    @Test
    fun lists_nested_ordered_andTasks() {
        val list = Markdown.parse("- one\n- two\n  - nested\n- [x] done\n- [ ] todo").single() as Block.ListBlock
        assertFalse(list.ordered)
        assertEquals(4, list.items.size)
        assertTrue(list.items[1].blocks[1] is Block.ListBlock)
        assertEquals(true, list.items[2].checked)
        assertEquals(false, list.items[3].checked)
        assertEquals(listOf(Text("todo")), (list.items[3].blocks[0] as Block.Paragraph).content)

        val ordered = Markdown.parse("3. three\n4. four\n\n5. five").single() as Block.ListBlock
        assertTrue(ordered.ordered)
        assertEquals(3, ordered.start)
        assertEquals(3, ordered.items.size)

        // Models often indent the nested list by two spaces under "1. ".
        val nested = Markdown.parse("1. **Step**\n  - detail\n2. Next").single() as Block.ListBlock
        assertEquals(2, nested.items.size)
        assertTrue(nested.items[0].blocks[1] is Block.ListBlock)
    }

    @Test
    fun quotes() {
        val quote = Markdown.parse("> Quoted **text**\n> - item").single() as Block.Quote
        assertTrue(quote.blocks[0] is Block.Paragraph)
        assertTrue(quote.blocks[1] is Block.ListBlock)
    }

    @Test
    fun tables_withAlignment_pipesInCode_andShortRows() {
        val table = Markdown.parse("| Name | Year | Note |\n|:---|---:|:-:|\n| Appia | 312 BC | `a|b` |\n| Marcia | 144 BC").single() as Block.Table
        assertEquals(listOf(Alignment.Start, Alignment.End, Alignment.Center), table.alignments)
        assertEquals(2, table.rows.size)
        assertEquals(listOf(Code("a|b")), table.rows[0][2])
        assertEquals(emptyList<Inline>(), table.rows[1][2])
        // A pipe in a sentence isn't a table.
        assertTrue(Markdown.parse("a | b").single() is Block.Paragraph)
    }

    @Test
    fun speech_dropsMarkupAndCitations() {
        val text = "## Aqueducts\n\nThe **Aqua Appia** [1] was *first*.\n\n- One\n- Two"
        assertEquals("Aqueducts\n\nThe Aqua Appia was first.\n\nOne\nTwo", Markdown.toSpeech(text))
    }

    @Test
    fun neverFails_onOddInput() {
        listOf("", "*", "**", "`", "[", "[](", "|", "|-|", "> ", "1.", "-", "```", "~~~\n", "*a _b* c_", "[a](b", "\n\n\n")
            .forEach { Markdown.parse(it) }
    }
}
