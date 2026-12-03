package com.rgfs.chatui.markdown

import com.rgfs.chatui.markdown.Highlighter.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlighterTest {
    private fun kinds(code: String, language: String) =
        Highlighter.tokens(code, language).map { code.substring(it.start, it.end) to it.kind }

    @Test
    fun kotlin() {
        val tokens = kinds("val name = \"Ada\" // who\nfun greet(n: Int) = println(n + 1)", "kotlin")
        assertTrue("val" to Kind.Keyword in tokens)
        assertTrue("\"Ada\"" to Kind.String in tokens)
        assertTrue("// who" to Kind.Comment in tokens)
        assertTrue("greet" to Kind.Function in tokens)
        assertTrue("Int" to Kind.Type in tokens)
        assertTrue("1" to Kind.Number in tokens)
        // Words inside strings and comments aren't keywords.
        assertTrue(tokens.none { it.first == "who" })
    }

    @Test
    fun python_andShellComments() {
        val tokens = kinds("def f():\n    \"\"\"Doc for\"\"\"\n    return 0x1F  # done", "py")
        assertEquals(
            listOf("def" to Kind.Keyword, "f" to Kind.Function, "\"\"\"Doc for\"\"\"" to Kind.String, "return" to Kind.Keyword, "0x1F" to Kind.Number, "# done" to Kind.Comment),
            tokens,
        )
    }

    @Test
    fun json_keysAndValues() {
        val tokens = kinds("{\"a\": true, \"n\": 2}", "json")
        assertTrue("true" to Kind.Keyword in tokens)
        assertTrue("\"a\"" to Kind.String in tokens)
        assertTrue("2" to Kind.Number in tokens)
    }

    @Test
    fun html_tagsAttributesAndComments() {
        val tokens = kinds("<!-- c --><a href=\"/x\">link</a>", "html")
        assertEquals(listOf("<!-- c -->" to Kind.Comment, "a" to Kind.Tag, "href" to Kind.Attribute, "\"/x\"" to Kind.String, "a" to Kind.Tag), tokens)
    }

    @Test
    fun unknownLanguage_isLeftPlain_andSqlIsCaseless() {
        assertTrue(Highlighter.tokens("anything at all", "brainfuck").isEmpty())
        assertTrue("SELECT" to Kind.Keyword in kinds("SELECT * FROM t", "sql"))
        // An unterminated string stops at the end of the line.
        assertTrue("\"open" to Kind.String in kinds("x = \"open\ny = 1", "kotlin"))
    }
}
