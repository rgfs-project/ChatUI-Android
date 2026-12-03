package com.rgfs.chatui.markdown

/**
 * A small Markdown parser for model replies: the CommonMark blocks and inlines that models write,
 * plus GitHub tables, task lists and strikethrough. It never fails: anything it doesn't recognise
 * stays as text. It is safe mid-stream, since an unclosed code fence runs to the end and an
 * unclosed `**` is shown as written.
 */
sealed interface Block {
    data class Heading(val level: Int, val content: List<Inline>) : Block
    data class Paragraph(val content: List<Inline>) : Block
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : Block
    data class Quote(val blocks: List<Block>) : Block
    /** [closed] is false while a streaming reply is still inside the fence. */
    data class Code(val language: String, val text: String, val closed: Boolean = true) : Block
    data class Table(val header: List<List<Inline>>, val alignments: List<Alignment>, val rows: List<List<List<Inline>>>) : Block
    data object Rule : Block
}

data class ListItem(val blocks: List<Block>, val checked: Boolean? = null)

enum class Alignment { Start, Center, End }

sealed interface Inline {
    data class Text(val text: String) : Inline
    data class Code(val text: String) : Inline
    data class Strong(val content: List<Inline>) : Inline
    data class Emphasis(val content: List<Inline>) : Inline
    data class Strike(val content: List<Inline>) : Inline
    data class Link(val url: String, val content: List<Inline>) : Inline
    /** A numbered source, "[1]", as the library retrieval asks models to cite. */
    data class Citation(val number: Int) : Inline
    data object LineBreak : Inline
}

object Markdown {
    fun parse(text: String): List<Block> = BlockParser(text.replace("\r\n", "\n").replace('\t', ' ').split('\n')).parse()

    /** The text as it would be read aloud: no markup, code blocks named rather than spelled out. */
    fun plain(blocks: List<Block>): String = buildString {
        for (block in blocks) {
            if (isNotEmpty()) append("\n\n")
            when (block) {
                is Block.Heading -> append(plain(block.content))
                is Block.Paragraph -> append(plain(block.content))
                is Block.ListBlock -> block.items.forEachIndexed { i, item ->
                    if (i > 0) append('\n')
                    append(plain(item.blocks))
                }
                is Block.Quote -> append(plain(block.blocks))
                is Block.Code -> append(block.text)
                is Block.Table -> (listOf(block.header) + block.rows).forEachIndexed { i, row ->
                    if (i > 0) append('\n')
                    append(row.joinToString(", ") { plain(it) })
                }
                Block.Rule -> Unit
            }
        }
    }.trim()

    @JvmName("plainInlines")
    fun plain(inlines: List<Inline>): String = buildString {
        for (inline in inlines) {
            when (inline) {
                is Inline.Text -> append(inline.text)
                is Inline.Code -> append(inline.text)
                is Inline.Strong -> append(plain(inline.content))
                is Inline.Emphasis -> append(plain(inline.content))
                is Inline.Strike -> append(plain(inline.content))
                is Inline.Link -> append(plain(inline.content))
                is Inline.Citation -> Unit
                Inline.LineBreak -> append('\n')
            }
        }
    }

    /** Markdown without its markup, for reading aloud. */
    fun toSpeech(text: String): String = plain(parse(text)).replace(Regex(" {2,}"), " ")
}

private val fence = Regex("^ {0,3}(`{3,}|~{3,})\\s*([^`\\s]*)\\s*(.*)$")
private val heading = Regex("^ {0,3}(#{1,6})(?:\\s+(.*?))?\\s*#*\\s*$")

/**
 * A thematic break: up to 3 spaces, then 3 or more of one of * - _, spaces allowed between.
 * A loop, not a regex: a repeated regex group recurses once per character and a long line of
 * dashes from a model would overflow the stack.
 */
private object rule {
    fun matches(line: String): Boolean {
        val indent = line.indexOfFirst { it != ' ' }
        if (indent !in 0..3) return false
        val mark = line[indent]
        if (mark != '*' && mark != '-' && mark != '_') return false
        var count = 0
        for (i in indent until line.length) {
            when (line[i]) {
                mark -> count++
                ' ', '\t' -> {}
                else -> return false
            }
        }
        return count >= 3
    }
}
private val quote = Regex("^ {0,3}> ?(.*)$")
private val bullet = Regex("^( *)([-*+])( +)(.*)$")
private val ordered = Regex("^( *)(\\d{1,9})([.)])( +)(.*)$")
private val emptyItem = Regex("^( *)([-*+]|\\d{1,9}[.)])$")

/** A table's divider row, such as "| --- | :-: |". Checked cell by cell, for the same reason as [rule]. */
private object tableDivider {
    private val cell = Regex(":?-+:?")
    fun matches(line: String): Boolean {
        var t = line.trim()
        if (t.startsWith('|')) t = t.substring(1)
        if (t.endsWith('|')) t = t.dropLast(1)
        if (t.isBlank()) return false
        return t.split('|').all { cell.matches(it.trim()) }
    }
}
private val task = Regex("^\\[([ xX])]\\s+(.*)$", RegexOption.DOT_MATCHES_ALL)

/** [depth] counts the quotes and lists this text sits in. */
private class BlockParser(private val lines: List<String>, private val depth: Int = 0) {
    /** Deeper quotes and lists stay plain text: each level is a recursive call when parsed and drawn. */
    private val nests = depth < MAX_DEPTH

    private var i = 0

    fun parse(): List<Block> {
        val blocks = mutableListOf<Block>()
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.isBlank() -> i++
                fence.matches(line) -> blocks += code()
                heading.matches(line) -> {
                    val m = heading.find(line)!!
                    blocks += Block.Heading(m.groupValues[1].length, InlineParser.parse(m.groupValues[2]))
                    i++
                }
                rule.matches(line) -> { blocks += Block.Rule; i++ }
                nests && quote.matches(line) -> blocks += quoteBlock()
                nests && listStart(line) != null -> blocks += list()
                isTableStart(i) -> blocks += table()
                else -> blocks += paragraph()
            }
        }
        return blocks
    }

    private fun code(): Block.Code {
        val m = fence.find(lines[i])!!
        val marker = m.groupValues[1]
        val indent = lines[i].indexOfFirst { it != ' ' }
        val language = m.groupValues[2]
        i++
        val body = mutableListOf<String>()
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trimStart()
            if (trimmed.startsWith(marker[0].toString().repeat(marker.length)) && trimmed.trimEnd().all { it == marker[0] }) {
                i++
                return Block.Code(language, body.joinToString("\n"))
            }
            body += line.drop(minOf(indent, line.length - line.trimStart().length))
            i++
        }
        return Block.Code(language, body.joinToString("\n"), closed = false)
    }

    private fun quoteBlock(): Block.Quote {
        val inner = mutableListOf<String>()
        while (i < lines.size) {
            val m = quote.find(lines[i])
            when {
                m != null -> inner += m.groupValues[1]
                // A lazy continuation: plain text right after a quoted line belongs to it.
                lines[i].isNotBlank() && inner.lastOrNull()?.isNotBlank() == true && startsBlock(i).not() -> inner += lines[i]
                else -> break
            }
            i++
        }
        return Block.Quote(BlockParser(inner, depth + 1).parse())
    }

    private data class Marker(val indent: Int, val ordered: Boolean, val number: Int, val contentIndent: Int, val first: String, val delimiter: Char)

    private fun listStart(line: String): Marker? {
        bullet.find(line)?.let { m ->
            if (rule.matches(line)) return null
            val indent = m.groupValues[1].length
            val spaces = m.groupValues[3].length.let { if (it > 4) 1 else it }
            return Marker(indent, false, 1, indent + 1 + spaces, m.groupValues[4], m.groupValues[2][0])
        }
        ordered.find(line)?.let { m ->
            val indent = m.groupValues[1].length
            val spaces = m.groupValues[4].length.let { if (it > 4) 1 else it }
            return Marker(indent, true, m.groupValues[2].toInt(), indent + m.groupValues[2].length + 1 + spaces, m.groupValues[5], m.groupValues[3][0])
        }
        emptyItem.find(line)?.let { m ->
            val marker = m.groupValues[2]
            val isOrdered = marker.last() in ".)"
            return Marker(m.groupValues[1].length, isOrdered, if (isOrdered) marker.dropLast(1).toInt() else 1, m.groupValues[1].length + marker.length + 1, "", marker.last())
        }
        return null
    }

    private fun list(): Block.ListBlock {
        val first = listStart(lines[i])!!
        val items = mutableListOf<ListItem>()
        while (i < lines.size) {
            val marker = listStart(lines[i]) ?: break
            if (marker.ordered != first.ordered || marker.delimiter != first.delimiter && !first.ordered || marker.indent > first.indent + 3) break
            i++
            val body = mutableListOf(marker.first)
            while (i < lines.size) {
                val line = lines[i]
                if (line.isBlank()) {
                    // A blank line ends the item unless indented content follows.
                    val next = (i + 1 until lines.size).firstOrNull { lines[it].isNotBlank() } ?: break
                    if (indentOf(lines[next]) >= marker.contentIndent) {
                        repeat(next - i) { body += "" }
                        i = next
                        continue
                    }
                    break
                }
                val indent = indentOf(line)
                when {
                    indent >= marker.contentIndent -> body += line.drop(marker.contentIndent)
                    // Models often indent nested lists by two spaces under "1. ": take any deeper list marker.
                    indent > marker.indent && listStart(line) != null -> body += line.drop(minOf(indent, marker.contentIndent))
                    listStart(line) != null || startsBlock(i) -> break
                    else -> body += line.trim() // lazy continuation of the item's paragraph
                }
                i++
            }
            var blocks = BlockParser(body, depth + 1).parse()
            var checked: Boolean? = null
            val lead = blocks.firstOrNull()
            if (lead is Block.Paragraph) {
                val firstText = (lead.content.firstOrNull() as? Inline.Text)?.text
                val m = firstText?.let { task.find(it) }
                if (m != null) {
                    checked = m.groupValues[1] != " "
                    blocks = listOf(Block.Paragraph(listOf(Inline.Text(m.groupValues[2])) + lead.content.drop(1))) + blocks.drop(1)
                }
            }
            items += ListItem(blocks, checked)
            // A blank line between items keeps the list going.
            if (i < lines.size && lines[i].isBlank()) {
                val next = (i until lines.size).firstOrNull { lines[it].isNotBlank() }
                if (next != null && listStart(lines[next])?.let { it.ordered == first.ordered && it.indent <= first.indent + 3 } == true) i = next else break
            }
        }
        return Block.ListBlock(first.ordered, first.number, items)
    }

    private fun indentOf(line: String) = line.length - line.trimStart(' ').length

    private fun isTableStart(at: Int): Boolean =
        at + 1 < lines.size && lines[at].contains('|') && tableDivider.matches(lines[at + 1]) &&
            cells(lines[at]).size == cells(lines[at + 1]).size

    private fun cells(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val out = mutableListOf<String>()
        val cell = StringBuilder()
        var inCode = false
        var k = 0
        while (k < s.length) {
            val c = s[k]
            when {
                c == '\\' && k + 1 < s.length && s[k + 1] == '|' -> { cell.append('|'); k++ }
                c == '`' -> { inCode = !inCode; cell.append(c) }
                c == '|' && !inCode -> { out += cell.toString().trim(); cell.clear() }
                else -> cell.append(c)
            }
            k++
        }
        out += cell.toString().trim()
        return out
    }

    private fun table(): Block.Table {
        val header = cells(lines[i])
        val alignments = cells(lines[i + 1]).map {
            when {
                it.startsWith(":") && it.endsWith(":") -> Alignment.Center
                it.endsWith(":") -> Alignment.End
                else -> Alignment.Start
            }
        }
        i += 2
        val rows = mutableListOf<List<List<Inline>>>()
        while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|') && !startsBlock(i)) {
            val row = cells(lines[i])
            rows += List(header.size) { InlineParser.parse(row.getOrElse(it) { "" }) }
            i++
        }
        return Block.Table(header.map { InlineParser.parse(it) }, alignments, rows)
    }

    private fun startsBlock(at: Int): Boolean {
        val line = lines[at]
        return fence.matches(line) || heading.matches(line) || rule.matches(line) || (nests && quote.matches(line)) || isTableStart(at)
    }

    private fun paragraph(): Block.Paragraph {
        val text = StringBuilder()
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) break
            if (text.isNotEmpty() && (startsBlock(i) || nests && listStart(line)?.let { !it.ordered || it.number == 1 } == true)) break
            if (text.isNotEmpty()) text.append('\n')
            text.append(if (line.endsWith("  ")) line.trim() + " " else line.trim())
            i++
        }
        return Block.Paragraph(InlineParser.parse(text.toString()))
    }
}

/** Inline markup. Unmatched delimiters stay as text. */
private object InlineParser {
    private val url = Regex("https?://[^\\s<>()\\[\\]]+[^\\s<>()\\[\\].,;:!?'\"*_~]")
    private val citation = Regex("\\[(\\d{1,2})]")

    fun parse(text: String): List<Inline> {
        val out = mutableListOf<Inline>()
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) {
                out += Inline.Text(buffer.toString())
                buffer.clear()
            }
        }
        var k = 0
        while (k < text.length) {
            val c = text[k]
            when {
                c == '\\' && k + 1 < text.length && text[k + 1] in "\\`*_{}[]()#+-.!|~<>" -> { buffer.append(text[k + 1]); k += 2 }
                c == ' ' -> { flush(); out += Inline.LineBreak; k++ }
                // A soft line break reads as a space.
                c == '\n' -> { buffer.append(' '); k++ }
                c == '`' -> {
                    val run = text.substring(k).takeWhile { it == '`' }.length
                    val close = text.indexOf("`".repeat(run), k + run).takeIf { it >= 0 && (it + run >= text.length || text[it + run] != '`') }
                    if (close != null) {
                        flush()
                        val inner = text.substring(k + run, close).replace('\n', ' ')
                        out += Inline.Code(if (inner.length > 2 && inner.startsWith(' ') && inner.endsWith(' ') && inner.isNotBlank()) inner.substring(1, inner.length - 1) else inner)
                        k = close + run
                    } else {
                        buffer.append("`".repeat(run))
                        k += run
                    }
                }
                c == '[' -> {
                    val cite = citation.matchAt(text, k)
                    val link = if (cite == null) link(text, k) else null
                    when {
                        cite != null -> { flush(); out += Inline.Citation(cite.groupValues[1].toInt()); k = cite.range.last + 1 }
                        link != null -> { flush(); out += link.first; k = link.second }
                        else -> { buffer.append(c); k++ }
                    }
                }
                c == '<' && text.startsWith("http", k + 1) -> {
                    val end = text.indexOf('>', k)
                    if (end > 0 && text.substring(k + 1, end).none { it.isWhitespace() }) {
                        flush()
                        val u = text.substring(k + 1, end)
                        out += Inline.Link(u, listOf(Inline.Text(u)))
                        k = end + 1
                    } else {
                        buffer.append(c); k++
                    }
                }
                c == 'h' && (k == 0 || !text[k - 1].isLetterOrDigit()) && url.matchAt(text, k) != null -> {
                    val m = url.matchAt(text, k)!!
                    flush()
                    out += Inline.Link(m.value, listOf(Inline.Text(m.value)))
                    k = m.range.last + 1
                }
                c == '*' || c == '_' || c == '~' -> {
                    val match = emphasis(text, k)
                    if (match != null) {
                        flush()
                        out += match.first
                        k = match.second
                    } else {
                        val run = text.substring(k).takeWhile { it == c }
                        buffer.append(run)
                        k += run.length
                    }
                }
                else -> { buffer.append(c); k++ }
            }
        }
        flush()
        return out
    }

    /** `[text](url)`: the link and where parsing continues, or null. */
    private fun link(text: String, start: Int): Pair<Inline, Int>? {
        var depth = 0
        var k = start
        while (k < text.length) {
            when (text[k]) {
                '\\' -> k++
                '[' -> depth++
                ']' -> { depth--; if (depth == 0) break }
            }
            k++
        }
        if (k >= text.length || k + 1 >= text.length || text[k + 1] != '(') return null
        val close = text.indexOf(')', k + 2).takeIf { it > 0 } ?: return null
        val target = text.substring(k + 2, close).trim().substringBefore(' ').removeSurrounding("<", ">")
        if (target.isEmpty() || target.any { it == '\n' }) return null
        return Inline.Link(target, parse(text.substring(start + 1, k))) to close + 1
    }

    /** Bold, italic or strikethrough opening at [start], with its matching close. */
    private fun emphasis(text: String, start: Int): Pair<Inline, Int>? {
        val c = text[start]
        val run = text.substring(start).takeWhile { it == c }.length
        val after = text.getOrNull(start + run)
        // An opener must be followed by a non-space; an underscore inside a word is just a letter.
        if (after == null || after.isWhitespace()) return null
        if (c == '_' && start > 0 && text[start - 1].isLetterOrDigit()) return null
        val sizes = when (c) {
            '~' -> if (run >= 2) listOf(2) else return null
            else -> when {
                run >= 3 -> listOf(3, 2, 1)
                run == 2 -> listOf(2, 1)
                else -> listOf(1)
            }
        }
        for (size in sizes) {
            val delimiter = c.toString().repeat(size)
            var from = start + size
            while (true) {
                val close = closing(text, delimiter, from) ?: break
                val inner = text.substring(start + size, close)
                if (inner.isNotBlank()) {
                    val content = parse(inner)
                    val node = when {
                        c == '~' -> Inline.Strike(content)
                        size == 3 -> Inline.Strong(listOf(Inline.Emphasis(content)))
                        size == 2 -> Inline.Strong(content)
                        else -> Inline.Emphasis(content)
                    }
                    return node to close + size
                }
                from = close + size
            }
        }
        return null
    }

    /**
     * The next closing [delimiter] after [from]: preceded by a non-space, not inside code. A run of
     * exactly the delimiter's length closes it; a longer run of three or more closes with its last
     * characters ("*a **b***"); a "**" never closes a single "*".
     */
    private fun closing(text: String, delimiter: String, from: Int): Int? {
        val c = delimiter[0]
        var k = from
        while (k < text.length) {
            when {
                text[k] == '\\' -> k += 2
                text[k] == '`' -> {
                    val end = text.indexOf('`', k + 1)
                    k = if (end < 0) k + 1 else end + 1
                }
                text[k] == c -> {
                    val runEnd = k + text.substring(k).takeWhile { it == c }.length
                    val length = runEnd - k
                    val okBefore = k > 0 && !text[k - 1].isWhitespace()
                    val next = text.getOrNull(runEnd)
                    val okAfter = c != '_' || next == null || !next.isLetterOrDigit()
                    if (okBefore && okAfter) {
                        if (length == delimiter.length) return k
                        if (length > delimiter.length && length >= 3) return runEnd - delimiter.length
                    }
                    k = runEnd
                }
                else -> k++
            }
        }
        return null
    }
}

private const val MAX_DEPTH = 12
