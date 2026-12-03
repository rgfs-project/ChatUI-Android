package com.rgfs.chatui.online

import com.rgfs.chatui.data.Source
import com.rgfs.chatui.kiwix.HtmlText
import com.rgfs.chatui.kiwix.Retrieval
import com.rgfs.chatui.llm.TokenEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/** One search result. */
data class WebResult(val title: String, val url: String, val snippet: String)

/**
 * Web search (an online add-on): DuckDuckGo's HTML results, then the top pages themselves are
 * read, so the model quotes the pages rather than snippets. Results are cited like library
 * articles; their [Source]s carry the page's address.
 */
class WebSearch(private val fetch: (String) -> String = ::get) {
    suspend fun search(query: String, max: Int = MAX_RESULTS): List<WebResult> = withContext(Dispatchers.IO) {
        parseResults(fetch(SEARCH_URL + URLEncoder.encode(query, "UTF-8"))).take(max)
    }

    /** The readable text of the page at [url]. */
    suspend fun read(url: String): String = withContext(Dispatchers.IO) {
        HtmlText.paragraphs(fetch(url), minChars = 1).joinToString("\n")
    }

    /** Searches, reads the top pages, and quotes them within [budgetTokens], numbered from [firstNumber]. */
    suspend fun retrieve(query: String, budgetTokens: Int, estimator: TokenEstimator, firstNumber: Int = 1): Retrieval? {
        val results = runCatching { search(query) }.getOrElse { return null }
        if (results.isEmpty()) return null
        val pages = coroutineScope {
            results.take(PAGES_READ).map { r ->
                async(Dispatchers.IO) { r to runCatching { HtmlText.paragraphs(fetch(r.url)) }.getOrDefault(emptyList()) }
            }.awaitAll()
        }
        val header = "From a web search for “$query”:"
        val footer = "Use these results when they help and cite them like [1]. Say if they don't answer the question."
        val share = (budgetTokens - estimator.estimate(header + footer)) / pages.size.coerceAtLeast(1)
        val used = mutableListOf<WebResult>()
        val body = pages.mapNotNull { (result, paragraphs) ->
            val text = clip(paragraphs.ifEmpty { listOf(result.snippet) }.joinToString("\n"), share, estimator)
            if (text.isBlank()) return@mapNotNull null
            used += result
            "[${firstNumber + used.size - 1}] ${result.title} (${host(result.url)})\n$text"
        }
        if (used.isEmpty()) return null
        return Retrieval("$header\n\n${body.joinToString("\n\n")}\n\n$footer", used.map { Source(Source.WEB, it.url, it.title) })
    }

    private fun clip(text: String, budget: Int, estimator: TokenEstimator): String {
        val maxChars = (budget * estimator.charsPerToken).toInt().coerceAtLeast(0)
        return if (text.length <= maxChars) text else text.take(maxChars).substringBeforeLast(' ') + "…"
    }

    companion object {
        private const val SEARCH_URL = "https://html.duckduckgo.com/html/?q="
        private const val MAX_RESULTS = 6
        private const val PAGES_READ = 3
        private const val TIMEOUT_MS = 8_000
        private const val MAX_PAGE_BYTES = 1_500_000

        private val result = Regex("""<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        private val snippet = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)

        fun parseResults(html: String): List<WebResult> {
            val snippets = snippet.findAll(html).map { HtmlText.toPlain(it.groupValues[1]).trim() }.toList()
            return result.findAll(html).mapIndexedNotNull { i, m ->
                val url = target(HtmlText.decodeEntities(m.groupValues[1])) ?: return@mapIndexedNotNull null
                // Ads go through DuckDuckGo's own click tracking; leave them out.
                if ("duckduckgo.com/y.js" in url) return@mapIndexedNotNull null
                WebResult(HtmlText.toPlain(m.groupValues[2]).trim(), url, snippets.getOrElse(i) { "" })
            }.toList()
        }

        /** Result links point at "//duckduckgo.com/l/?uddg=<the page>"; returns the page. */
        fun target(href: String): String? {
            val link = if (href.startsWith("//")) "https:$href" else href
            val encoded = Regex("""[?&]uddg=([^&]+)""").find(link)?.groupValues?.get(1)
            // A broken escape ("%ZZ") is kept as written rather than decoded.
            val url = encoded?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) } ?: link
            return url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }

        fun host(url: String): String = runCatching { URL(url).host.removePrefix("www.") }.getOrDefault(url)

        private fun get(url: String): String {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ChatUI")
                setRequestProperty("Accept", "text/html")
            }
            try {
                if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
                val type = connection.contentType.orEmpty()
                if (type.isNotEmpty() && "html" !in type && "text" !in type) throw IOException("Not a web page: $type")
                val bytes = connection.inputStream.use { input -> input.readNBytesCompat(MAX_PAGE_BYTES) }
                return String(bytes, Charsets.UTF_8)
            } finally {
                connection.disconnect()
            }
        }

        private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (out.size() < max) {
                val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
    }
}
