package com.rgfs.chatui.tools

import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.kiwix.HtmlText
import com.rgfs.chatui.kiwix.OfflineLibrary
import com.rgfs.chatui.llm.ToolActivity
import com.rgfs.chatui.llm.ToolSpec
import com.rgfs.chatui.llm.Toolbox
import com.rgfs.chatui.online.WebSearch
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/**
 * The tools the model can call: the offline library (search, read), the web (while online
 * features are on), earlier chats, the clock, a calculator and saving files. Articles it reads become the reply's sources.
 */
class AppToolbox(
    private val library: OfflineLibrary?,
    private val chats: ChatRepository?,
    /** The chat being answered, left out of chat search. */
    private val currentChatId: Long?,
    private val onSource: (Source) -> Unit,
    /** Saves a file the reply writes and returns the name it was saved under; null: no file tool. */
    private val createFile: (suspend (name: String, content: String) -> String)? = null,
    /** Web search, while online features are on; null: no web tools. */
    private val web: WebSearch? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : Toolbox {
    override val specs: List<ToolSpec> = buildList {
        if (library != null) {
            add(
                ToolSpec(
                    KIWIX_SEARCH,
                    "Search the offline library (such as Wikipedia) for articles. Returns titles, paths and short snippets.",
                    """{"type":"object","properties":{"query":{"type":"string","description":"A few keywords, not a question."}},"required":["query"]}""",
                ),
            )
            add(
                ToolSpec(
                    KIWIX_READ,
                    "Read an article from the offline library by the path kiwix_search returned. Returns its text.",
                    """{"type":"object","properties":{"path":{"type":"string","description":"The article's path from kiwix_search."}},"required":["path"]}""",
                ),
            )
        }
        if (web != null) {
            add(
                ToolSpec(
                    WEB_SEARCH,
                    "Search the web. Returns page titles, addresses and snippets. Use it for recent events and anything not in the offline library.",
                    """{"type":"object","properties":{"query":{"type":"string","description":"What to search for."}},"required":["query"]}""",
                ),
            )
            add(
                ToolSpec(
                    WEB_READ,
                    "Read a web page by the address web_search returned. Returns its text.",
                    """{"type":"object","properties":{"url":{"type":"string","description":"The page's address."}},"required":["url"]}""",
                ),
            )
        }
        if (chats != null) {
            add(
                ToolSpec(
                    SEARCH_CHATS,
                    "Search the user's earlier chats in this app. Returns chat titles and matching snippets.",
                    """{"type":"object","properties":{"query":{"type":"string","description":"Keywords to look for."}},"required":["query"]}""",
                ),
            )
        }
        if (createFile != null) {
            add(
                ToolSpec(
                    CREATE_FILE,
                    "Save a text file for the user, such as notes, a list, a letter or code. The user sees it as a file they can open and share. Use it when they ask for a file or document.",
                    """{"type":"object","properties":{"name":{"type":"string","description":"File name with an extension, for example packing-list.md"},"content":{"type":"string","description":"The whole text of the file."}},"required":["name","content"]}""",
                ),
            )
        }
        add(ToolSpec(GET_TIME, "Get the current date, time and time zone on this phone.", """{"type":"object","properties":{}}"""))
        add(
            ToolSpec(
                CALCULATE,
                "Evaluate an arithmetic expression exactly. Supports + - * / ^ %, parentheses, sqrt, abs, round, floor, ln, log, sin, cos, tan, pi, e.",
                """{"type":"object","properties":{"expression":{"type":"string","description":"For example (12.5 * 4) / 3"}},"required":["expression"]}""",
            ),
        )
    }

    /** Search results by path, so kiwix_read knows which file an article is in. */
    private val seen = mutableMapOf<String, Pair<Long, String>>()

    override suspend fun run(name: String, arguments: String): Pair<String, ToolActivity> {
        val args = runCatching { JSONObject(arguments) }.getOrElse { JSONObject() }
        return when (name) {
            KIWIX_SEARCH -> kiwixSearch(args.optString("query"))
            KIWIX_READ -> kiwixRead(args.optString("path").ifEmpty { args.optString("title") })
            SEARCH_CHATS -> searchChats(args.optString("query"))
            GET_TIME -> time()
            CALCULATE -> calculate(args.optString("expression"))
            CREATE_FILE -> createFile(args.optString("name"), args.optString("content"))
            WEB_SEARCH -> webSearch(args.optString("query"))
            WEB_READ -> webRead(args.optString("url"))
            else -> error("""{"error":"There is no tool called $name."}""", ToolActivity(name, name))
        }
    }

    private suspend fun kiwixSearch(query: String): Pair<String, ToolActivity> {
        val activity = ToolActivity(KIWIX_SEARCH, "Searched the library for “$query”")
        val lib = library ?: return error("No library", activity)
        if (query.isBlank()) return error("The query is empty.", activity)
        val hits = lib.search(query, SEARCH_RESULTS)
        hits.forEach { seen[it.path] = it.zimId to it.title }
        val results = JSONArray()
        hits.forEach { results.put(JSONObject().put("title", it.title).put("path", it.path).put("snippet", it.snippet.orEmpty().take(SNIPPET_CHARS))) }
        return JSONObject().put("results", results).apply { if (hits.isEmpty()) put("note", "Nothing found. Try other keywords.") }.toString() to activity
    }

    private suspend fun kiwixRead(path: String): Pair<String, ToolActivity> {
        val lib = library ?: return error("No library", ToolActivity(KIWIX_READ, "Read an article"))
        // Accept a title too: small models often pass that instead of the path.
        val (zimId, title) = seen[path]
            ?: seen.entries.firstOrNull { it.value.second.equals(path, ignoreCase = true) }?.value
            ?: (lib.files.value.firstOrNull { it.enabled }?.id ?: 0L) to path
        val actualPath = seen.entries.firstOrNull { it.value.second.equals(path, ignoreCase = true) }?.key ?: path
        val activity = ToolActivity(KIWIX_READ, "Read “$title”")
        val page = lib.article(zimId, actualPath) ?: lib.search(path, 1).firstOrNull()?.let { hit ->
            lib.article(hit.zimId, hit.path)?.also { seen[hit.path] = hit.zimId to hit.title }
        } ?: return error("No article at “$path”. Use a path from kiwix_search.", activity)
        val text = HtmlText.paragraphs(String(page.data, Charsets.UTF_8), minChars = 1).joinToString("\n")
        onSource(Source(zimId, actualPath, title))
        val clipped = if (text.length > READ_CHARS) text.take(READ_CHARS) + "…" else text
        return JSONObject().put("title", title).put("text", clipped).toString() to activity
    }

    private suspend fun searchChats(query: String): Pair<String, ToolActivity> {
        val activity = ToolActivity(SEARCH_CHATS, "Searched your chats for “$query”")
        val repo = chats ?: return error("No chats", activity)
        val hits = repo.search(query).filter { it.chatId != currentChatId }.take(SEARCH_RESULTS)
        val results = JSONArray()
        hits.forEach { results.put(JSONObject().put("chat", it.title).put("snippet", it.snippet.orEmpty())) }
        return JSONObject().put("results", results).toString() to activity
    }

    private fun time(): Pair<String, ToolActivity> {
        val now = Date(clock())
        val zone = TimeZone.getDefault()
        val result = JSONObject()
            .put("date", DateFormat.getDateInstance(DateFormat.FULL).format(now))
            .put("time", DateFormat.getTimeInstance(DateFormat.SHORT).format(now))
            .put("time_zone", zone.id)
        return result.toString() to ToolActivity(GET_TIME, "Checked the time")
    }

    private fun calculate(expression: String): Pair<String, ToolActivity> {
        return try {
            val value = Calculator.format(Calculator.evaluate(expression))
            JSONObject().put("result", value).toString() to ToolActivity(CALCULATE, "Calculated $expression = $value")
        } catch (e: CalculatorException) {
            error(e.message.orEmpty(), ToolActivity(CALCULATE, "Couldn't calculate $expression"))
        }
    }

    private suspend fun createFile(name: String, content: String): Pair<String, ToolActivity> {
        val save = createFile ?: return error("Files can't be created here.", ToolActivity(CREATE_FILE, "Couldn't create a file"))
        if (content.isBlank()) return error("The file has no content.", ToolActivity(CREATE_FILE, "Couldn't create “$name”"))
        return try {
            val saved = save(name.ifBlank { "file.txt" }, content)
            JSONObject().put("saved", saved).put("characters", content.length).toString() to ToolActivity(CREATE_FILE, "Created “$saved”")
        } catch (e: Exception) {
            error("Couldn't save the file: ${e.message}", ToolActivity(CREATE_FILE, "Couldn't create “$name”"))
        }
    }

    /** Search results by address, so web_read can name the page. */
    private val pages = mutableMapOf<String, String>()

    private suspend fun webSearch(query: String): Pair<String, ToolActivity> {
        val activity = ToolActivity(WEB_SEARCH, "Searched the web for “$query”")
        val search = web ?: return error("Web search is off.", activity)
        if (query.isBlank()) return error("The query is empty.", activity)
        return try {
            val hits = search.search(query)
            hits.forEach { pages[it.url] = it.title }
            val results = JSONArray()
            hits.forEach { results.put(JSONObject().put("title", it.title).put("url", it.url).put("snippet", it.snippet.take(SNIPPET_CHARS))) }
            JSONObject().put("results", results).apply { if (hits.isEmpty()) put("note", "Nothing found. Try other words.") }.toString() to activity
        } catch (e: Exception) {
            error("The search failed: ${e.message}", activity)
        }
    }

    private suspend fun webRead(url: String): Pair<String, ToolActivity> {
        val title = pages[url] ?: WebSearch.host(url)
        val activity = ToolActivity(WEB_READ, "Read “$title”")
        val search = web ?: return error("Web search is off.", activity)
        if (!url.startsWith("http://") && !url.startsWith("https://")) return error("Give a full address from web_search.", activity)
        return try {
            val text = search.read(url)
            if (text.isBlank()) return error("The page has no readable text.", activity)
            onSource(Source(Source.WEB, url, title))
            val clipped = if (text.length > READ_CHARS) text.take(READ_CHARS) + "…" else text
            JSONObject().put("title", title).put("text", clipped).toString() to activity
        } catch (e: Exception) {
            error("Couldn't read the page: ${e.message}", activity)
        }
    }

    private fun error(message: String, activity: ToolActivity) = JSONObject().put("error", message).toString() to activity

    companion object {
        const val KIWIX_SEARCH = "kiwix_search"
        const val KIWIX_READ = "kiwix_read"
        const val SEARCH_CHATS = "search_chats"
        const val CREATE_FILE = "create_file"
        const val WEB_SEARCH = "web_search"
        const val WEB_READ = "web_read"
        const val GET_TIME = "get_time"
        const val CALCULATE = "calculate"
        private const val SEARCH_RESULTS = 5
        private const val SNIPPET_CHARS = 200
        private const val READ_CHARS = 4000
    }
}
