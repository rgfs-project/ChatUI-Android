package com.rgfs.chatui.ui.markdown

import android.content.ClipData
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.takeOrElse
import com.rgfs.chatui.R
import com.rgfs.chatui.markdown.Alignment as ColumnAlignment
import com.rgfs.chatui.markdown.Block
import com.rgfs.chatui.markdown.Highlighter
import com.rgfs.chatui.markdown.Inline
import com.rgfs.chatui.markdown.Markdown
import com.rgfs.chatui.ui.theme.GoogleSansCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Code blocks in these languages, long enough, are documents: a card that opens full screen. */
private val documentLanguages = setOf("markdown", "md", "document", "doc", "text", "txt")
private const val DOCUMENT_MIN_LINES = 12

/**
 * A reply's Markdown: headings, paragraphs, lists, quotes, code cards, tables and documents.
 * [onCitation] is called with n when a "[n]" source marker is tapped.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    onCitation: (Int) -> Unit = {},
    /** Fades in newly streamed text; null shows it all at once. */
    fade: StreamFade? = null,
) {
    val blocks = remember(text) { Markdown.parse(text) }
    if (fade == null) {
        Blocks(blocks, style, onCitation, modifier)
    } else {
        val tails = remember(blocks) { sourceEnds(blocks, text) }
        CompositionLocalProvider(LocalFade provides FadeContext(fade, tails, text)) {
            Blocks(blocks, style, onCitation, modifier)
        }
    }
}

/** The stream's fade, where each text block ends in the source, and the source length. */
private class FadeContext(val fade: StreamFade, val tails: Map<List<Inline>, Int>, val source: String)

private val LocalFade = staticCompositionLocalOf<FadeContext?> { null }

/**
 * For each paragraph and heading, keyed by identity, where its text ends in [source]: found by
 * looking for the block's last few characters, working back from the end, so the markup between
 * blocks doesn't shift which characters fade.
 */
private fun sourceEnds(blocks: List<Block>, source: String): Map<List<Inline>, Int> {
    val leaves = ArrayList<List<Inline>>()
    fun walk(items: List<Block>) {
        for (block in items) when (block) {
            is Block.Heading -> leaves += block.content
            is Block.Paragraph -> leaves += block.content
            is Block.ListBlock -> block.items.forEach { walk(it.blocks) }
            is Block.Quote -> walk(block.blocks)
            else -> Unit
        }
    }
    walk(blocks)
    val result = java.util.IdentityHashMap<List<Inline>, Int>()
    var limit = source.length
    for (leaf in leaves.asReversed()) {
        val plain = buildString { leaf.appendPlain(this) }.trimEnd()
        val tail = plain.takeLast(8)
        val found = if (tail.isEmpty()) -1 else source.lastIndexOf(tail, (limit - tail.length).coerceAtLeast(0))
        val end = if (found >= 0) found + tail.length else limit
        result[leaf] = end
        limit = (end - plain.length).coerceAtLeast(0)
    }
    return result
}

/** The plain text [inlines] render, as they append below. */
private fun List<Inline>.appendPlain(out: StringBuilder) {
    for (inline in this) when (inline) {
        is Inline.Text -> out.append(inline.text)
        is Inline.Code -> out.append(' ').append(inline.text).append(' ')
        is Inline.Strong -> inline.content.appendPlain(out)
        is Inline.Emphasis -> inline.content.appendPlain(out)
        is Inline.Strike -> inline.content.appendPlain(out)
        is Inline.Link -> inline.content.appendPlain(out)
        is Inline.Citation -> out.append("[${inline.number}]")
        Inline.LineBreak -> out.append('\n')
    }
}

/** Dims this block's newest characters while the reply streams. */
@Composable
private fun faded(text: AnnotatedString, content: List<Inline>, style: TextStyle): AnnotatedString {
    val context = LocalFade.current ?: return text
    val end = context.tails[content] ?: return text
    val color = style.color.takeOrElse { LocalContentColor.current }
    // Reading the frame time redraws this block while its characters brighten.
    context.fade.now
    return context.fade.apply(text, end, color, context.source)
}

@Composable
private fun Blocks(blocks: List<Block>, style: TextStyle, onCitation: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEach { block -> BlockView(block, style, onCitation) }
    }
}

@Composable
private fun BlockView(block: Block, style: TextStyle, onCitation: (Int) -> Unit) {
    when (block) {
        is Block.Heading -> {
            val type = MaterialTheme.typography
            val headingStyle = when (block.level) {
                1 -> type.headlineSmall
                2 -> type.titleLarge
                3 -> type.titleMedium
                else -> type.titleSmall
            }.copy(fontWeight = FontWeight.Medium)
            Text(
                faded(inlines(block.content, onCitation), block.content, headingStyle),
                style = headingStyle,
                modifier = Modifier.padding(top = if (block.level <= 2) 8.dp else 4.dp).semantics { heading() },
            )
        }
        is Block.Paragraph -> Text(faded(inlines(block.content, onCitation), block.content, style), style = style)
        is Block.ListBlock -> ListView(block, style, onCitation)
        is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier.width(4.dp).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Blocks(block.blocks, style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), onCitation)
        }
        is Block.Code -> {
            val lines = block.text.count { it == '\n' } + 1
            if (block.language.lowercase() in documentLanguages && lines >= DOCUMENT_MIN_LINES) {
                DocumentCard(block.text, block.language)
            } else {
                CodeCard(block.language, block.text)
            }
        }
        is Block.Table -> TableView(block, style, onCitation)
        Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun ListView(list: Block.ListBlock, style: TextStyle, onCitation: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.items.forEachIndexed { index, item ->
            Row {
                val markerWidth = if (list.ordered) 28.dp else 20.dp
                Box(Modifier.width(markerWidth), contentAlignment = Alignment.TopStart) {
                    when {
                        item.checked != null -> Icon(
                            painterResource(if (item.checked) R.drawable.ic_check_box else R.drawable.ic_check_box_outline_blank),
                            contentDescription = stringResource(if (item.checked) R.string.done else R.string.not_done),
                            tint = if (item.checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp).size(18.dp),
                        )
                        list.ordered -> Text("${list.start + index}.", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> Text("•", style = style.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Blocks(item.blocks, style, onCitation, Modifier.weight(1f))
            }
        }
    }
}

/** A code block: a card with the language and Copy on top, the code in Google Sans Code below. */
@Composable
fun CodeCard(language: String, code: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.ifEmpty { stringResource(R.string.code) },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                CopyButton(code)
            }
            val highlighted = rememberHighlighted(code, language)
            Text(
                highlighted,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansCode, lineHeight = 1.5.em),
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun CopyButton(text: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    IconButton(onClick = {
        scope.launch { runCatching { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("code", text))) } }
        copied = true
    }) {
        Icon(
            painterResource(if (copied) R.drawable.ic_check else R.drawable.ic_content_copy),
            stringResource(if (copied) R.string.copied else R.string.copy),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun rememberHighlighted(code: String, language: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(code, language, colors) {
        val styles = mapOf(
            Highlighter.Kind.Keyword to SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium),
            Highlighter.Kind.String to SpanStyle(color = colors.tertiary),
            Highlighter.Kind.Comment to SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic),
            Highlighter.Kind.Number to SpanStyle(color = colors.secondary),
            Highlighter.Kind.Type to SpanStyle(color = colors.secondary, fontWeight = FontWeight.Medium),
            Highlighter.Kind.Function to SpanStyle(color = colors.primary),
            Highlighter.Kind.Tag to SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium),
            Highlighter.Kind.Attribute to SpanStyle(color = colors.secondary),
        )
        buildAnnotatedString {
            append(code)
            Highlighter.tokens(code, language).forEach { addStyle(styles.getValue(it.kind), it.start, it.end) }
        }
    }
}

/** A table: header row on a tinted band, columns as wide as their content, sideways scrolling. */
@Composable
private fun TableView(table: Block.Table, style: TextStyle, onCitation: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val columns = table.header.size
    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.outlineVariant),
        color = Color.Transparent,
    ) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Layout(
                content = {
                    val cellStyle = style.merge(MaterialTheme.typography.bodyMedium)
                    (listOf(table.header) + table.rows).forEachIndexed { r, row ->
                        row.forEachIndexed { c, cell ->
                            val align = when (table.alignments.getOrNull(c)) {
                                ColumnAlignment.Center -> TextAlign.Center
                                ColumnAlignment.End -> TextAlign.End
                                else -> TextAlign.Start
                            }
                            Box(
                                Modifier
                                    .background(if (r == 0) colors.surfaceContainerHigh else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    inlines(cell, onCitation),
                                    style = cellStyle.copy(fontWeight = if (r == 0) FontWeight.Medium else cellStyle.fontWeight, textAlign = align),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    // Row dividers, one under each row but the last.
                    repeat(table.rows.size) { HorizontalDivider(color = colors.outlineVariant) }
                },
                modifier = Modifier.widthIn(min = 0.dp),
            ) { measurables, constraints ->
                val cellCount = (table.rows.size + 1) * columns
                val cells = measurables.take(cellCount)
                val dividers = measurables.drop(cellCount)
                val maxCell = 280.dp.roundToPx()
                val minCell = 48.dp.roundToPx()
                val widths = IntArray(columns) { c ->
                    (c until cellCount step columns).maxOf { cells[it].maxIntrinsicWidth(Constraints.Infinity) }.coerceIn(minCell, maxCell)
                }
                val total = widths.sum()
                // Fill the reply's width when the table is narrower than it.
                val available = if (constraints.hasBoundedWidth) constraints.maxWidth else total
                if (total < available) {
                    val extra = available - total
                    for (c in 0 until columns) widths[c] += extra * widths[c] / total
                }
                val placeables = cells.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(widths[i % columns])) }
                val rowHeights = (0 until cellCount / columns).map { r -> (0 until columns).maxOf { placeables[r * columns + it].height } }
                val width = widths.sum()
                val dividerPlaceables = dividers.map { it.measure(Constraints.fixedWidth(width)) }
                val height = rowHeights.sum()
                layout(width, height) {
                    var y = 0
                    rowHeights.forEachIndexed { r, h ->
                        var x = 0
                        for (c in 0 until columns) {
                            placeables[r * columns + c].place(x, y)
                            x += widths[c]
                        }
                        y += h
                        if (r < dividerPlaceables.size) dividerPlaceables[r].place(0, y - dividerPlaceables[r].height)
                    }
                }
            }
        }
    }
}

/** Inline Markdown as styled text: bold, italic, code, links, and tappable [n] citations. */
@Composable
private fun inlines(content: List<Inline>, onCitation: (Int) -> Unit): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val linkStyles = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
    val citationStyles = TextLinkStyles(SpanStyle(color = colors.primary, fontSize = 0.8.em, fontWeight = FontWeight.Medium))
    val codeStyle = SpanStyle(fontFamily = GoogleSansCode, fontSize = 0.9.em, background = colors.surfaceContainerHighest)
    return remember(content, colors) {
        buildAnnotatedString {
            fun add(items: List<Inline>) {
                for (inline in items) {
                    when (inline) {
                        is Inline.Text -> append(inline.text)
                        is Inline.Code -> withStyle(codeStyle) { append(" ${inline.text} ") }
                        is Inline.Strong -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { add(inline.content) }
                        is Inline.Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { add(inline.content) }
                        is Inline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { add(inline.content) }
                        is Inline.Link -> withLink(LinkAnnotation.Url(inline.url, linkStyles)) { add(inline.content) }
                        is Inline.Citation -> withLink(
                            LinkAnnotation.Clickable("cite:${inline.number}", citationStyles) { onCitation(inline.number) },
                        ) { append("[${inline.number}]") }
                        Inline.LineBreak -> append('\n')
                    }
                }
            }
            add(content)
        }
    }
}

