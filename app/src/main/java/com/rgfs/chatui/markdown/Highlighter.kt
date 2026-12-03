package com.rgfs.chatui.markdown

/**
 * A light tokenizer for code blocks: comments, strings, numbers, keywords, types and function
 * names, by language family. It colors; it doesn't parse, so odd code just gets fewer colors.
 */
object Highlighter {
    enum class Kind { Keyword, String, Comment, Number, Type, Function, Tag, Attribute }

    data class Token(val start: Int, val end: Int, val kind: Kind)

    private class Language(
        val keywords: Set<String>,
        val lineComments: List<String> = listOf("//"),
        val blockComment: Pair<String, String>? = "/*" to "*/",
        val quotes: String = "\"'",
        val tripleQuotes: Boolean = false,
    )

    private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()

    private val cLike = words(
        "if else for while do switch case default break continue return goto sizeof typedef struct union enum " +
            "static const volatile extern inline void int char short long float double signed unsigned bool true false NULL nullptr " +
            "class public private protected virtual override template typename namespace using new delete this throw try catch auto constexpr",
    )
    private val languages: Map<String, Language> = buildMap {
        val kotlin = Language(
            words(
                "package import class interface object fun val var if else when for while do return break continue throw try catch finally " +
                    "in is as null true false this super private public protected internal override open abstract sealed data enum " +
                    "companion suspend inline reified lateinit const by init typealias annotation operator infix tailrec vararg value",
            ),
            quotes = "\"'", tripleQuotes = true,
        )
        put("kotlin", kotlin); put("kt", kotlin); put("kts", kotlin)
        val java = Language(
            words(
                "package import class interface enum extends implements new return if else for while do switch case default break continue " +
                    "throw throws try catch finally public private protected static final abstract synchronized volatile transient native " +
                    "void int long short byte char boolean float double true false null this super instanceof var record sealed permits yield",
            ),
        )
        put("java", java)
        val js = Language(
            words(
                "var let const function return if else for while do switch case default break continue throw try catch finally new delete " +
                    "typeof instanceof in of class extends super this import export from as async await yield null undefined true false " +
                    "interface type enum implements public private protected readonly static declare namespace keyof never unknown any void",
            ),
            quotes = "\"'`",
        )
        listOf("js", "javascript", "jsx", "ts", "typescript", "tsx", "mjs").forEach { put(it, js) }
        val python = Language(
            words(
                "def class return if elif else for while break continue pass import from as with try except finally raise lambda yield " +
                    "global nonlocal and or not in is None True False async await assert del match case self print",
            ),
            lineComments = listOf("#"), blockComment = null, tripleQuotes = true,
        )
        put("python", python); put("py", python)
        val c = Language(cLike)
        listOf("c", "h", "cpp", "c++", "cc", "hpp", "cs", "csharp", "objc").forEach { put(it, c) }
        val rust = Language(
            words(
                "fn let mut const static struct enum impl trait pub use mod crate self Self super match if else loop while for in return " +
                    "break continue move ref as where type unsafe async await dyn true false Some None Ok Err",
            ),
        )
        put("rust", rust); put("rs", rust)
        val go = Language(
            words(
                "package import func var const type struct interface map chan go defer select return if else for range switch case default " +
                    "break continue fallthrough goto nil true false make new len cap append",
            ),
            quotes = "\"'`",
        )
        put("go", go); put("golang", go)
        val swift = Language(
            words(
                "import func let var class struct enum protocol extension return if else guard for while repeat switch case default break " +
                    "continue in where throw throws try catch do self Self nil true false public private internal fileprivate open static " +
                    "override init deinit mutating async await some any",
            ),
        )
        put("swift", swift)
        val shell = Language(
            words("if then else elif fi for while until do done case esac in function return local export echo exit set unset source cd"),
            lineComments = listOf("#"), blockComment = null,
        )
        listOf("sh", "bash", "shell", "zsh", "console").forEach { put(it, shell) }
        val sql = Language(
            words(
                "select from where and or not insert into values update set delete create table index view drop alter add primary key " +
                    "foreign references join left right inner outer on group by order having limit offset as distinct null is in like " +
                    "between case when then else end union all exists count sum avg min max integer text real blob default",
            ),
            lineComments = listOf("--"),
        )
        put("sql", sql)
        val json = Language(words("true false null"), lineComments = emptyList(), blockComment = null, quotes = "\"")
        put("json", json)
        val yaml = Language(words("true false null yes no"), lineComments = listOf("#"), blockComment = null)
        put("yaml", yaml); put("yml", yaml); put("toml", yaml)
        val css = Language(words("important"), lineComments = emptyList())
        put("css", css); put("scss", css)
    }

    private val markup = setOf("html", "xml", "svg", "vue")

    fun tokens(code: String, language: String): List<Token> {
        val lang = language.lowercase()
        if (lang in markup) return markupTokens(code)
        val spec = languages[lang] ?: return emptyList()
        // SQL keywords aren't case-sensitive.
        val caseless = lang == "sql"
        val out = mutableListOf<Token>()
        var k = 0
        while (k < code.length) {
            val c = code[k]
            val lineComment = spec.lineComments.firstOrNull { code.startsWith(it, k) }
            when {
                lineComment != null -> {
                    val end = code.indexOf('\n', k).let { if (it < 0) code.length else it }
                    out += Token(k, end, Kind.Comment); k = end
                }
                spec.blockComment != null && code.startsWith(spec.blockComment.first, k) -> {
                    val end = code.indexOf(spec.blockComment.second, k + 2).let { if (it < 0) code.length else it + spec.blockComment.second.length }
                    out += Token(k, end, Kind.Comment); k = end
                }
                spec.tripleQuotes && (code.startsWith("\"\"\"", k) || code.startsWith("'''", k)) -> {
                    val q = code.substring(k, k + 3)
                    val end = code.indexOf(q, k + 3).let { if (it < 0) code.length else it + 3 }
                    out += Token(k, end, Kind.String); k = end
                }
                c in spec.quotes -> {
                    var e = k + 1
                    while (e < code.length && code[e] != c && (code[e] != '\n' || c == '`')) e += if (code[e] == '\\') 2 else 1
                    val end = if (e < code.length && code[e] == c) e + 1 else minOf(e, code.length)
                    // A lone apostrophe in a language where ' isn't a char literal: skip it.
                    if (c == '\'' && lang in setOf("rust") && end - k > 4) { k++; continue }
                    out += Token(k, end, Kind.String); k = end
                }
                c.isDigit() && (k == 0 || !code[k - 1].isLetterOrDigit() && code[k - 1] != '_') -> {
                    var e = k
                    while (e < code.length && (code[e].isLetterOrDigit() || code[e] == '.' || code[e] == '_')) e++
                    out += Token(k, e, Kind.Number); k = e
                }
                c.isLetter() || c == '_' || c == '$' || c == '@' -> {
                    var e = k + 1
                    while (e < code.length && (code[e].isLetterOrDigit() || code[e] == '_' || code[e] == '$')) e++
                    val word = code.substring(k, e)
                    val next = (e until code.length).firstOrNull { !code[it].isWhitespace() || code[it] == '\n' }?.let { code[it] }
                    val kind = when {
                        (if (caseless) word.lowercase() else word) in spec.keywords -> Kind.Keyword
                        word.startsWith("@") -> Kind.Attribute
                        lang == "json" && next == ':' -> Kind.Attribute
                        (lang == "yaml" || lang == "yml" || lang == "toml") && next == ':' -> Kind.Attribute
                        next == '(' -> Kind.Function
                        word[0].isUpperCase() && word.length > 1 && word.any { it.isLowerCase() } -> Kind.Type
                        else -> null
                    }
                    if (kind != null) out += Token(k, e, kind)
                    k = e
                }
                else -> k++
            }
        }
        return out
    }

    private fun markupTokens(code: String): List<Token> {
        val out = mutableListOf<Token>()
        var k = 0
        while (k < code.length) {
            when {
                code.startsWith("<!--", k) -> {
                    val end = code.indexOf("-->", k).let { if (it < 0) code.length else it + 3 }
                    out += Token(k, end, Kind.Comment); k = end
                }
                code[k] == '<' && k + 1 < code.length && (code[k + 1].isLetter() || code[k + 1] == '/' || code[k + 1] == '!' || code[k + 1] == '?') -> {
                    var e = k + 1
                    while (e < code.length && code[e] in "/!?") e++
                    val nameStart = e
                    while (e < code.length && (code[e].isLetterOrDigit() || code[e] in "-:_")) e++
                    out += Token(nameStart, e, Kind.Tag)
                    while (e < code.length && code[e] != '>') {
                        when {
                            code[e] == '"' || code[e] == '\'' -> {
                                val q = code[e]
                                val end = code.indexOf(q, e + 1).let { if (it < 0) code.length else it + 1 }
                                out += Token(e, end, Kind.String); e = end
                            }
                            code[e].isLetter() -> {
                                val s = e
                                while (e < code.length && (code[e].isLetterOrDigit() || code[e] in "-:_")) e++
                                out += Token(s, e, Kind.Attribute)
                            }
                            else -> e++
                        }
                    }
                    k = e + 1
                }
                else -> k++
            }
        }
        return out
    }
}
