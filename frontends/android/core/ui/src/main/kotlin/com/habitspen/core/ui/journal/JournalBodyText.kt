package com.habitspen.core.ui.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.journal.JournalBlock
import com.habitspen.core.domain.journal.JournalSpan
import com.habitspen.core.domain.journal.parseJournalText
import com.habitspen.core.ui.R
import kotlin.math.roundToInt

private const val BULLET = "•"
private const val PART_KIND = "part"

/** As many lines as an ordinary entry has at most, so that TalkBack reads one as a whole. */
private const val PIECE_LINES = 24
private const val FLAT_BULLET = "  •  "
private val BETWEEN_BLOCKS = 8.dp
private val BETWEEN_BULLETS = 4.dp
private val AFTER_BULLET = 8.dp
private val TAG_TARGET = 48.dp

/**
 * An entry's whole text with its marks shown, a bullet and its text in two columns. With [onTag] a
 * tag is a button.
 *
 * @param style the text as it looks without marks.
 */
@Composable
public fun JournalBodyText(
    markdown: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onTag: ((String) -> Unit)? = null,
) {
    val blocks = remember(markdown) { parseJournalText(markdown) }
    Column(modifier = modifier) {
        blocks.forEachIndexed { number, block ->
            Block(block = block, above = roomAbove(blocks, number), style = style, onTag = onTag)
        }
    }
}

/** A piece of an entry as a list shows it. */
public class JournalPart internal constructor(internal val block: JournalBlock, internal val above: Dp)

/**
 * An entry cut for [journalBody]. A long paragraph becomes several pieces, each of whole lines: an
 * entry may be one paragraph of hundreds of lines.
 */
public fun journalParts(markdown: String): List<JournalPart> {
    val blocks = parseJournalText(markdown)
    return blocks.flatMapIndexed { number, block ->
        val pieces = when (block) {
            is JournalBlock.Bullet -> listOf(block)
            is JournalBlock.Paragraph -> cutAtLines(block.spans).map(JournalBlock::Paragraph)
        }
        pieces.mapIndexed { place, piece -> JournalPart(piece, if (place == 0) roomAbove(blocks, number) else 0.dp) }
    }
}

/** [spans] in pieces of [PIECE_LINES] lines. The line break between two pieces goes. */
private fun cutAtLines(spans: List<JournalSpan>): List<List<JournalSpan>> {
    val pieces = arrayListOf(ArrayList<JournalSpan>())
    var lines = 0
    for (span in spans) {
        var start = 0
        var end = span.text.indexOf('\n')
        while (end >= 0) {
            if (++lines == PIECE_LINES) {
                pieces.last().add(span.copy(text = span.text.substring(startIndex = start, endIndex = end)))
                pieces.add(ArrayList())
                lines = 0
                start = end + 1
            }
            end = span.text.indexOf('\n', startIndex = end + 1)
        }
        if (start < span.text.length) pieces.last().add(span.copy(text = span.text.substring(start)))
    }
    return pieces.filter { it.isNotEmpty() }
}

/** The same text as items of a list: only what is seen is built. The line height in [style] must not be trimmed. */
public fun LazyListScope.journalBody(parts: List<JournalPart>, style: TextStyle, onTag: ((String) -> Unit)? = null) {
    items(count = parts.size, contentType = { PART_KIND }) { number ->
        val part = parts[number]
        Block(block = part.block, above = part.above, style = style, onTag = onTag)
    }
}

private fun roomAbove(blocks: List<JournalBlock>, number: Int): Dp = when {
    number == 0 -> 0.dp
    blocks[number] is JournalBlock.Bullet && blocks[number - 1] is JournalBlock.Bullet -> BETWEEN_BULLETS
    else -> BETWEEN_BLOCKS
}

/** A paragraph or a bullet with the room [above] it. */
@Composable
private fun Block(block: JournalBlock, above: Dp, style: TextStyle, onTag: ((String) -> Unit)?) {
    when (block) {
        is JournalBlock.Paragraph -> SpanText(block.spans, style, onTag, Modifier.padding(top = above))

        is JournalBlock.Bullet -> Row(
            modifier = Modifier.padding(top = above),
            horizontalArrangement = Arrangement.spacedBy(AFTER_BULLET),
        ) {
            BasicText(text = BULLET, style = style.copy(fontWeight = FontWeight.Bold))
            SpanText(block.spans, style, onTag, Modifier.weight(1f))
        }
    }
}

/**
 * The start of an entry in one run of text, at most [maxLines] lines. A line too long for its place ends
 * in `…`; where the cut falls on a line break of the writer's own there is none, as in today's app.
 */
@Composable
public fun JournalPreviewText(markdown: String, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    val accent = HpTheme.colors.accentText
    val text = remember(markdown, accent) { flattened(parseJournalText(markdown), accent) }
    // The width at which the cut was found to fall on a line break: there the text is only clipped.
    var clippedAt by remember(text, style, maxLines) { mutableStateOf<Int?>(null) }
    BasicText(
        text = text,
        style = style,
        maxLines = maxLines,
        overflow = if (clippedAt == null) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { laidOut ->
            val width = laidOut.layoutInput.constraints.maxWidth
            if (clippedAt == null && laidOut.isCutAtBreak()) clippedAt = width
            if (clippedAt != null && clippedAt != width) clippedAt = null
        },
        modifier = modifier,
    )
}

private fun TextLayoutResult.isCutAtBreak(): Boolean {
    val last = lineCount - 1
    if (!isLineEllipsized(last)) return false
    return layoutInput.text.getOrNull(getLineEnd(last, visibleEnd = true)) == '\n'
}

private fun flattened(blocks: List<JournalBlock>, accent: Color): AnnotatedString = buildAnnotatedString {
    blocks.forEachIndexed { number, block ->
        if (number > 0) append('\n')
        if (block is JournalBlock.Bullet) {
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
            append(FLAT_BULLET)
            pop()
        }
        block.spans.fastForEach { appendSpan(it, accent) }
    }
}

private fun AnnotatedString.Builder.appendSpan(span: JournalSpan, accent: Color) {
    pushStyle(
        SpanStyle(
            fontWeight = when {
                span.tag != null -> FontWeight.SemiBold
                span.bold -> FontWeight.Bold
                else -> null
            },
            fontStyle = if (span.italic) FontStyle.Italic else null,
            textDecoration = if (span.underline) TextDecoration.Underline else null,
            color = if (span.tag != null) accent else Color.Unspecified,
        ),
    )
    append(span.text)
    pop()
}

private class Tag(val tag: String, val range: TextRange)

@Composable
private fun SpanText(spans: List<JournalSpan>, style: TextStyle, onTag: ((String) -> Unit)?, modifier: Modifier) {
    val accent = HpTheme.colors.accentText
    val text = remember(spans, accent) { buildAnnotatedString { spans.fastForEach { appendSpan(it, accent) } } }
    if (onTag == null) {
        BasicText(text = text, style = style, modifier = modifier)
        return
    }
    val tags = remember(spans) { tagsOf(spans) }
    // Where the text was laid out, so each tag gets a press area of its own around it.
    val laidOut = remember { arrayOfNulls<TextLayoutResult>(1) }
    Layout(
        modifier = modifier,
        content = {
            BasicText(text = text, style = style, onTextLayout = { laidOut[0] = it })
            tags.fastForEach { TagButton(it.tag, onTag) }
        },
    ) { measurables, constraints ->
        val words = measurables.first().measure(constraints)
        val smallest = TAG_TARGET.roundToPx()
        val layout = laidOut[0]
        val buttons = tags.mapIndexedNotNull { number, tag ->
            val bounds = layout?.firstLineOf(tag.range) ?: return@mapIndexedNotNull null
            val width = maxOf(a = smallest, b = bounds.width.roundToInt())
            val height = maxOf(a = smallest, b = bounds.height.roundToInt())
            val button = measurables[number + 1].measure(Constraints.fixed(width, height))
            val left = bounds.center.x.roundToInt() - width / 2
            val top = bounds.center.y.roundToInt() - height / 2
            Triple(first = button, second = left, third = top)
        }
        layout(width = words.width, height = words.height) {
            words.place(x = 0, y = 0)
            buttons.fastForEach { (button, left, top) -> button.place(x = left, y = top) }
        }
    }
}

/** The box around [range] on its first line; a tag cut over two lines is pressed there. */
private fun TextLayoutResult.firstLineOf(range: TextRange): Rect {
    val line = getLineForOffset(range.start)
    var box = getBoundingBox(range.start)
    for (at in range.start + 1 until range.end) {
        if (getLineForOffset(at) != line) break
        val next = getBoundingBox(at)
        box = Rect(
            left = minOf(a = box.left, b = next.left),
            top = box.top,
            right = maxOf(a = box.right, b = next.right),
            bottom = box.bottom,
        )
    }
    return box
}

private fun tagsOf(spans: List<JournalSpan>): List<Tag> {
    val tags = ArrayList<Tag>()
    var at = 0
    spans.fastForEach { span ->
        span.tag?.let { tags.add(Tag(it, TextRange(start = at, end = at + span.text.length))) }
        at += span.text.length
    }
    return tags
}

@Composable
private fun TagButton(tag: String, onTag: (String) -> Unit) {
    val spoken = stringResource(R.string.ui_filter_by_tag, tag)
    Box(
        Modifier
            .clickable(role = Role.Button, interactionSource = null, indication = null) { onTag(tag) }
            .semantics { contentDescription = spoken },
    )
}
