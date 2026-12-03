package com.rgfs.chatui.online

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A model the app offers to download. */
data class ModelOffer(
    val name: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val runtime: String,
    val note: String,
)

/**
 * The models offered for download: Google's LiteRT-LM builds (fastest, on the GPU) and Unsloth's
 * GGUF quantizations for llama.cpp. Sizes are what Hugging Face lists for each file.
 */
object ModelCatalog {
    private fun hf(repo: String, file: String) = "https://huggingface.co/$repo/resolve/main/$file"

    val offers = listOf(
        ModelOffer("Gemma 4 E2B", "gemma-4-E2B-it.litertlm", hf("litert-community/gemma-4-E2B-it-litert-lm", "gemma-4-E2B-it.litertlm"), 2_588_147_712, "LiteRT-LM", "Fast on most phones; sees images; uses tools"),
        ModelOffer("Gemma 4 E4B", "gemma-4-E4B-it.litertlm", hf("litert-community/gemma-4-E4B-it-litert-lm", "gemma-4-E4B-it.litertlm"), 3_659_530_240, "LiteRT-LM", "Smarter, slower; for phones with 8 GB or more"),
        ModelOffer("Qwen3 0.6B", "Qwen3-0.6B.litertlm", hf("litert-community/Qwen3-0.6B", "Qwen3-0.6B.litertlm"), 613_722_264, "LiteRT-LM", "Tiny and quick; reasons before answering"),
        ModelOffer("Qwen3.5 2B", "Qwen3.5-2B-UD-Q4_K_XL.gguf", hf("unsloth/Qwen3.5-2B-GGUF", "Qwen3.5-2B-UD-Q4_K_XL.gguf"), 1_339_752_704, "llama.cpp", "Small, reasons in <think> tags"),
        ModelOffer("Qwen3.5 4B", "Qwen3.5-4B-UD-Q4_K_XL.gguf", hf("unsloth/Qwen3.5-4B-GGUF", "Qwen3.5-4B-UD-Q4_K_XL.gguf"), 2_912_109_728, "llama.cpp", "Strong for its size; reasons first"),
        ModelOffer("Qwen3 4B Instruct 2507", "Qwen3-4B-Instruct-2507-UD-Q4_K_XL.gguf", hf("unsloth/Qwen3-4B-Instruct-2507-GGUF", "Qwen3-4B-Instruct-2507-UD-Q4_K_XL.gguf"), 2_546_340_960, "llama.cpp", "Answers straight away, no reasoning"),
        ModelOffer("Gemma 3 4B", "gemma-3-4b-it-UD-Q4_K_XL.gguf", hf("unsloth/gemma-3-4b-it-GGUF", "gemma-3-4b-it-UD-Q4_K_XL.gguf"), 2_544_288_896, "llama.cpp", "Good writing; many languages"),
        ModelOffer("Phi 4 Mini", "Phi-4-mini-instruct-Q4_K_M.gguf", hf("unsloth/Phi-4-mini-instruct-GGUF", "Phi-4-mini-instruct-Q4_K_M.gguf"), 2_491_874_272, "llama.cpp", "Good at maths and reasoning"),
    )
}

/** A ZIM file in the Kiwix catalog. */
data class ZimOffer(
    val title: String,
    val summary: String,
    val language: String,
    val sizeBytes: Long,
    val articleCount: Long,
    /** The direct download address of the .zim file. */
    val url: String,
    val fileName: String,
    /** "maxi" or "full" (everything), "nopic" (no pictures), "mini" (introductions only), or empty. */
    val flavour: String = "",
)

/** Searches the Kiwix catalog (library.kiwix.org, OPDS). */
class KiwixCatalog(private val open: (String) -> InputStream = ::get) {
    suspend fun search(query: String, language: String?, count: Int = 40): List<ZimOffer> = withContext(Dispatchers.IO) {
        val url = buildString {
            append(BASE).append("/catalog/v2/entries?count=").append(count)
            if (query.isNotBlank()) append("&q=").append(URLEncoder.encode(query, "UTF-8"))
            language?.let { append("&lang=").append(it) }
        }
        open(url).use(::parse)
    }

    companion object {
        private const val BASE = "https://opds.library.kiwix.org"
        private const val ACQUISITION = "http://opds-spec.org/acquisition/open-access"

        fun parse(input: InputStream): List<ZimOffer> {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")
            val offers = mutableListOf<ZimOffer>()
            var inEntry = false
            var title = ""
            var summary = ""
            var language = ""
            var articles = 0L
            var link: String? = null
            var size = 0L
            var flavour = ""
            var tag: String? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name
                        when (parser.name) {
                            "entry" -> {
                                inEntry = true
                                title = ""; summary = ""; language = ""; articles = 0; link = null; size = 0; flavour = ""
                            }
                            "link" -> if (inEntry && parser.getAttributeValue(null, "rel") == ACQUISITION) {
                                link = parser.getAttributeValue(null, "href")
                                size = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0
                            }
                        }
                    }
                    XmlPullParser.TEXT -> if (inEntry) {
                        val text = parser.text.trim()
                        when (tag) {
                            "title" -> title += text
                            "summary" -> summary += text
                            "language" -> language += text
                            "articleCount" -> articles = text.toLongOrNull() ?: articles
                            "flavour" -> flavour += text
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "entry" && inEntry) {
                            inEntry = false
                            // The catalog links a Metalink file; the .zim is at the same address without ".meta4".
                            val zim = link?.removeSuffix(".meta4")
                            if (zim != null && zim.endsWith(".zim")) {
                                offers += ZimOffer(title, summary, language, size, articles, zim, zim.substringAfterLast('/'), flavour)
                            }
                        }
                        tag = null
                    }
                }
            }
            return offers
        }

        private fun get(url: String): InputStream {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
            }
            if (connection.responseCode !in 200..299) {
                connection.disconnect()
                throw IOException("The Kiwix catalog answered ${connection.responseCode}.")
            }
            return connection.inputStream
        }
    }
}
