package com.rgfs.chatui.online

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.llm.TokenEstimator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebAndCatalogTest {
    /** The shape of DuckDuckGo's HTML results page, cut down. */
    private val results = """
        <div class="result results_links results_links_deep web-result">
          <h2 class="result__title"><a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fen.wikipedia.org%2Fwiki%2FTram_28&amp;rut=abc">Lisbon <b>tram 28</b> - Wikipedia</a></h2>
          <a class="result__snippet" href="//duckduckgo.com/l/?uddg=x">The <b>28</b> runs from Martim Moniz to Campo de Ourique.</a>
        </div>
        <div class="result"><h2 class="result__title"><a rel="nofollow" class="result__a" href="https://duckduckgo.com/y.js?ad_domain=x">Ad</a></h2>
          <a class="result__snippet" href="x">Buy now</a></div>
        <div class="result"><h2 class="result__title"><a rel="nofollow" class="result__a" href="https://www.visitlisboa.com/tram">Tram 28 guide</a></h2>
          <a class="result__snippet" href="x">Go early.</a></div>
    """.trimIndent()

    private val page = "<html><body><script>x()</script><p>Tram 28 climbs through Alfama, Graça and Baixa on yellow Remodelado cars from the 1930s.</p></body></html>"

    @Test
    fun parsesResultsAndSkipsAds() {
        val parsed = WebSearch.parseResults(results)
        assertEquals(listOf("https://en.wikipedia.org/wiki/Tram_28", "https://www.visitlisboa.com/tram"), parsed.map { it.url })
        assertEquals("Lisbon tram 28 - Wikipedia", parsed[0].title)
        assertEquals("The 28 runs from Martim Moniz to Campo de Ourique.", parsed[0].snippet)
    }

    @Test
    fun quotesThePagesWithWebSources() = runBlocking {
        val web = WebSearch(fetch = { url -> if ("duckduckgo" in url) results else page })
        val retrieval = web.retrieve("tram 28", 600, TokenEstimator(), firstNumber = 3)!!
        assertTrue(retrieval.context, "[3] Lisbon tram 28 - Wikipedia (en.wikipedia.org)" in retrieval.context)
        assertTrue("Remodelado" in retrieval.context)
        assertEquals(Source(Source.WEB, "https://en.wikipedia.org/wiki/Tram_28", "Lisbon tram 28 - Wikipedia"), retrieval.sources.first())
        assertTrue(retrieval.sources.all { it.isWeb })
    }

    @Test
    fun parsesTheKiwixCatalog() {
        val offers = javaClass.classLoader!!.getResourceAsStream("kiwix_catalog.xml").use { KiwixCatalog.parse(it) }
        assertEquals(3, offers.size)
        val first = offers.first()
        assertEquals("Wikipedia 100", first.title)
        assertTrue(first.url, first.url.startsWith("https://") && first.url.endsWith(".zim"))
        assertEquals(first.url.substringAfterLast('/'), first.fileName)
        assertTrue(first.sizeBytes > 0 && first.articleCount > 0)
    }

    @Test
    fun catalogModelsAreDownloadable() {
        ModelCatalog.offers.forEach { offer ->
            assertTrue(offer.url, offer.url.startsWith("https://huggingface.co/") && offer.url.endsWith("/" + offer.fileName))
            assertTrue(offer.fileName.endsWith(".gguf") || offer.fileName.endsWith(".litertlm"))
        }
    }
}
