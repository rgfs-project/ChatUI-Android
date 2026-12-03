package com.rgfs.chatui.kiwix

import com.rgfs.chatui.data.Source
import com.rgfs.chatui.llm.TokenEstimator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KiwixLogicTest {
    @Test
    fun htmlText_keepsProse_dropsScriptsTablesAndReferences() {
        val html = """
            <html><head><title>T</title><style>p{}</style></head><body>
            <h1>Aqua Appia</h1>
            <p>The <b>Aqua Appia</b> was the first Roman aqueduct<sup>[1]</sup>, built in 312&nbsp;BC.</p>
            <table class="infobox"><tr><td>Length</td><td>16.4 km</td></tr></table>
            <script>alert(1)</script>
            <p>It ran mostly underground &amp; supplied the Forum Boarium. &#8212; &#x2192;</p>
            </body></html>
        """.trimIndent()
        val text = HtmlText.toPlain(html)
        assertEquals(
            listOf(
                "Aqua Appia",
                "The Aqua Appia was the first Roman aqueduct, built in 312 BC.",
                "It ran mostly underground & supplied the Forum Boarium. — →",
            ),
            text.lines(),
        )
        assertEquals(2, HtmlText.paragraphs(html, minChars = 40).size)
    }

    @Test
    fun source_roundTrips() {
        val sources = listOf(Source(1, "A/Aqua_Appia", "Aqua Appia"), Source(2, "Roman_aqueduct", "Roman\naqueduct"))
        val decoded = Source.decode(Source.encode(sources))
        assertEquals(sources[0], decoded[0])
        assertEquals("Roman aqueduct", decoded[1].title)
        assertTrue(Source.decode(null).isEmpty())
        assertNull(Source.encode(emptyList()))
    }

    private val articles = mapOf(
        "Aqua_Appia" to "<p>The Aqua Appia was the first Roman aqueduct, built in 312 BC by the censor Appius Claudius Caecus.</p>" +
            "<p>Its source was near the Via Praenestina, and it ran for about 16 km, almost all of it underground.</p>" +
            "<p>Nothing in this paragraph is relevant to the question that was asked at all, it is just filler text.</p>",
        "Roman_aqueduct" to "<p>The Romans built aqueducts throughout their Republic and later Empire, to bring water into cities.</p>",
        "Pizza" to "<p>Pizza is a dish of Italian origin consisting of a flat base of leavened wheat-based dough.</p>",
    )

    @Test
    fun retriever_quotesTheBestPassages_withNumberedSources() = runBlocking {
        val retrieval = Retriever(FakeLibrary(articles)).retrieve("Who built the first Roman aqueduct?", 600, TokenEstimator())!!
        assertEquals(listOf("Aqua Appia", "Roman aqueduct"), retrieval.sources.map { it.title })
        assertTrue(retrieval.context.contains("[1] Aqua Appia\nThe Aqua Appia was the first Roman aqueduct"))
        assertTrue(retrieval.context.contains("[2] Roman aqueduct"))
        assertFalse(retrieval.context.contains("Pizza"))
        assertFalse(retrieval.context.contains("filler"))
    }

    @Test
    fun retriever_staysInsideItsBudget() = runBlocking {
        val estimator = TokenEstimator()
        val retrieval = Retriever(FakeLibrary(articles)).retrieve("Roman aqueduct Appia source underground", 160, estimator)!!
        assertTrue(estimator.estimate(retrieval.context) <= 160)
    }

    @Test
    fun retriever_returnsNothing_withoutMatches() = runBlocking {
        assertNull(Retriever(FakeLibrary(articles)).retrieve("quantum chromodynamics", 600, TokenEstimator()))
        assertNull(Retriever(FakeLibrary()).retrieve("Roman aqueduct", 600, TokenEstimator()))
    }
}
