package com.habitspen.core.designsystem

import com.habitspen.core.designsystem.icons.HpIconCache
import com.habitspen.core.designsystem.icons.HpIconMotion
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole
import com.habitspen.core.testing.SharedFiles
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Reads Flutter's `frontends/mobile/lib/ui/hp_icons.dart` directly and asserts that every
 * icon's parts (path `d`, rect, circle, role, motion, motionIndex) match Kotlin byte-for-byte
 * (SH-09, `stage-b.md §4 #3`).
 */
public class IconShapesTest {

    private val dartSource: String = SharedFiles.readFlutterText("ui/hp_icons.dart")

    @Test
    public fun `every icon part matches Flutter hp_icons dart verbatim`() {
        val expected = parseDartIcons(dartSource)
        assertEquals(expected.keys, HpIconName.entries.map { it.wire }.toSet())

        for (icon in HpIconName.entries) {
            val dartParts = checkNotNull(expected[icon.wire]) { "Missing ${icon.wire} in Dart parse" }
            val kotlinParts = HpIconCache.rawSpecsFor(icon)
            assertEquals(dartParts, kotlinParts, "Shape mismatch for icon ${icon.wire}")
        }
    }

    private fun parseDartIcons(source: String): Map<String, List<HpIconPart>> {
        val enumBody = extractBlock(source = source, marker = "enum HpIconName {", open = '{', close = '}')
        val enumNames = stripComments(enumBody).split(',').map { it.trim() }.filter { it.isNotEmpty() }

        val namedLists = mutableMapOf<String, List<HpIconPart>>()
        val namedRegex = Regex("""const\s+(_\w+)\s*=\s*<_PartSpec>\[""")
        for (match in namedRegex.findAll(source)) {
            val body = extractBalancedFrom(source = source, openIdx = match.range.last, open = '[', close = ']').first
            namedLists[match.groupValues[1]] = parseParts(body)
        }

        val svgBody = stripComments(
            extractBlock(source = source, marker = "const _svgPaths = <HpIconName, String>{", open = '{', close = '}'),
        )
        val svgPaths = parseSvgMap(svgBody)

        val roleBody = stripComments(
            extractBlock(
                source = source,
                marker = "const _roleIcons = <HpIconName, List<_PartSpec>>{",
                open = '{',
                close = '}',
            ),
        )
        val roleIcons = parseRoleMap(roleBody = roleBody, namedLists = namedLists)

        return enumNames.associateWith { name ->
            roleIcons[name]
                ?: svgPaths[name]?.let { listOf(HpIconPart.Path(d = it)) }
                ?: error("Icon $name missing from both _roleIcons and _svgPaths")
        }
    }

    private fun parseSvgMap(body: String): Map<String, String> {
        val entryRegex = Regex("""HpIconName\.(\w+)\s*:""")
        val matches = entryRegex.findAll(body).toList()
        return buildMap {
            matches.forEachIndexed { idx, m ->
                val start = m.range.last + 1
                val end = if (idx + 1 < matches.size) matches[idx + 1].range.first else body.length
                put(
                    key = m.groupValues[1],
                    value = parseDartString(body.substring(startIndex = start, endIndex = end)),
                )
            }
        }
    }

    private fun parseRoleMap(
        roleBody: String,
        namedLists: Map<String, List<HpIconPart>>,
    ): Map<String, List<HpIconPart>> {
        val entryRegex = Regex("""HpIconName\.(\w+)\s*:""")
        val out = mutableMapOf<String, List<HpIconPart>>()
        var pos = 0
        while (true) {
            val match = entryRegex.find(input = roleBody, startIndex = pos) ?: break
            val name = match.groupValues[1]
            var cur = match.range.last + 1
            while (cur < roleBody.length && roleBody[cur].isWhitespace()) cur++
            if (roleBody[cur] == '[') {
                val (listBody, nextPos) = extractBalancedFrom(source = roleBody, openIdx = cur, open = '[', close = ']')
                out[name] = parseParts(listBody)
                pos = nextPos
            } else {
                val ref = Regex("""_\w+""").find(input = roleBody, startIndex = cur)
                    ?: error("Unexpected role map entry for $name")
                out[name] = namedLists.getValue(ref.value)
                pos = ref.range.last + 1
            }
        }
        return out
    }

    private fun parseParts(block: String): List<HpIconPart> {
        val cleaned = stripComments(block)
        val pattern = Regex("""_PartSpec\.(path|rect|circle)\(""")
        val parts = mutableListOf<HpIconPart>()
        var idx = 0
        while (true) {
            val match = pattern.find(input = cleaned, startIndex = idx) ?: break
            val kind = match.groupValues[1]
            val (args, nextIdx) = extractBalancedFrom(
                source = cleaned,
                openIdx = match.range.last,
                open = '(',
                close = ')',
            )
            idx = nextIdx
            parts.add(buildPart(kind = kind, args = args))
        }
        return parts
    }

    private fun buildPart(kind: String, args: String): HpIconPart {
        val role = when (Regex("""\brole:\s*HpIconRole\.(\w+)""").find(args)?.groupValues?.get(1)) {
            "f" -> HpIconRole.F
            "fFillOnly" -> HpIconRole.F_FILL_ONLY
            "o" -> HpIconRole.O
            "os" -> HpIconRole.OS
            "ko" -> HpIconRole.KO
            else -> HpIconRole.STROKE
        }
        val motion = when (Regex("""\bmotion:\s*HpIconMotion\.(\w+)""").find(args)?.groupValues?.get(1)) {
            "dp" -> HpIconMotion.DP
            "rb" -> HpIconMotion.RB
            "br" -> HpIconMotion.BR
            "k1" -> HpIconMotion.K1
            "k2" -> HpIconMotion.K2
            else -> HpIconMotion.NONE
        }
        val motionIndex = Regex("""\bmotionIndex:\s*(\d+)""").find(args)?.groupValues?.get(1)?.toInt() ?: 0
        val positional = args.split(Regex(""",\s*(?:role|motion|motionIndex)\s*:"""), limit = 2)[0]
        return when (kind) {
            "path" -> HpIconPart.Path(
                d = parseDartString(positional),
                role = role,
                motion = motion,
                motionIndex = motionIndex,
            )

            "rect" -> {
                val n = positional.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { it.toFloat() }
                HpIconPart.Rect(
                    x = n[0],
                    y = n[1],
                    width = n[2],
                    height = n[3],
                    radius = n[4],
                    role = role,
                    motion = motion,
                    motionIndex = motionIndex,
                )
            }

            "circle" -> {
                val n = positional.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { it.toFloat() }
                HpIconPart.Circle(
                    cx = n[0],
                    cy = n[1],
                    radius = n[2],
                    role = role,
                    motion = motion,
                    motionIndex = motionIndex,
                )
            }

            else -> error("Unknown part kind $kind")
        }
    }

    private fun extractBlock(source: String, marker: String, open: Char, close: Char): String {
        val idx = source.indexOf(marker)
        check(idx >= 0) { "Marker not found: $marker" }
        return extractBalancedFrom(source = source, openIdx = idx + marker.length - 1, open = open, close = close).first
    }

    private fun extractBalancedFrom(source: String, openIdx: Int, open: Char, close: Char): Pair<String, Int> {
        var depth = 0
        var i = openIdx
        while (i < source.length) {
            val ch = source[i]
            val skipped = skipQuoteOrComment(text = source, index = i)
            if (skipped != i) {
                i = skipped
                continue
            }
            if (ch == open) {
                depth++
            } else if (ch == close) {
                depth--
                if (depth == 0) return source.substring(startIndex = openIdx + 1, endIndex = i) to (i + 1)
            }
            i++
        }
        error("Unbalanced $open$close at $openIdx")
    }

    private fun stripComments(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '/' && i + 1 < text.length && text[i + 1] == '/') {
                val nl = text.indexOf(char = '\n', startIndex = i)
                i = if (nl == -1) text.length else nl
            } else {
                val endQuote = if (text[i] == '\'' || text[i] == '"') findQuotedEnd(text = text, start = i) else i + 1
                out.append(text, i, endQuote)
                i = endQuote
            }
        }
        return out.toString()
    }

    private fun skipQuoteOrComment(text: String, index: Int): Int {
        val ch = text[index]
        if (ch == '\'' || ch == '"') return findQuotedEnd(text = text, start = index)
        if (ch == '/' && index + 1 < text.length && text[index + 1] == '/') {
            val nl = text.indexOf(char = '\n', startIndex = index)
            return if (nl == -1) text.length else nl + 1
        }
        return index
    }

    private fun findQuotedEnd(text: String, start: Int): Int {
        val quote = text[start]
        var i = start + 1
        while (i < text.length) {
            if (text[i] == '\\') {
                i += 2
            } else if (text[i] == quote) {
                return i + 1
            } else {
                i++
            }
        }
        return text.length
    }

    private fun parseDartString(expr: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            if (ch == '\'' || ch == '"') {
                val quote = ch
                i++
                while (i < expr.length && expr[i] != quote) {
                    if (expr[i] == '\\' && i + 1 < expr.length) {
                        out.append(expr[++i])
                    } else {
                        out.append(expr[i])
                    }
                    i++
                }
            }
            i++
        }
        return out.toString()
    }
}
