/// Pure Dart Markdown renderer and composer insertion helpers for Journal
/// entries (bold `**text**`, italic `*text*`, bullet lists `- item` / `* item`,
/// and inline `#tag` highlighting).
/// Never interprets HTML or URLs: everything outside supported tokens renders
/// literally as plain text.
library;

import 'package:flutter/material.dart';

import '../core/models.dart';
import 'hp_theme.dart';

sealed class JournalMdInline {
  const JournalMdInline();
}

class JournalMdText extends JournalMdInline {
  const JournalMdText(this.text);
  final String text;
}

class JournalMdBold extends JournalMdInline {
  const JournalMdBold(this.text);
  final String text;
}

class JournalMdItalic extends JournalMdInline {
  const JournalMdItalic(this.text);
  final String text;
}

class JournalMdTag extends JournalMdInline {
  const JournalMdTag(this.tag, this.raw);
  final String tag;
  final String raw;
}

sealed class JournalMdBlock {
  const JournalMdBlock();
}

class JournalMdParagraph extends JournalMdBlock {
  const JournalMdParagraph(this.spans);
  final List<JournalMdInline> spans;
}

class JournalMdBullet extends JournalMdBlock {
  const JournalMdBullet(this.spans);
  final List<JournalMdInline> spans;
}

final _inlineTagRegex = RegExp(
  r'(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])',
);

void _appendTextWithTags(List<JournalMdInline> out, String text) {
  if (text.isEmpty) return;
  var last = 0;
  for (final m in _inlineTagRegex.allMatches(text)) {
    if (m.start > last) {
      out.add(JournalMdText(text.substring(last, m.start)));
    }
    final raw = m.group(0)!;
    final tag = m.group(1)!.toLowerCase();
    out.add(JournalMdTag(tag, raw));
    last = m.end;
  }
  if (last < text.length) {
    out.add(JournalMdText(text.substring(last)));
  }
}

List<JournalMdInline> parseJournalInline(String input) {
  final tokens = <JournalMdInline>[];
  final plain = StringBuffer();

  void flushPlain() {
    if (plain.isEmpty) return;
    _appendTextWithTags(tokens, plain.toString());
    plain.clear();
  }

  var i = 0;
  while (i < input.length) {
    if (i + 1 < input.length && input[i] == '*' && input[i + 1] == '*') {
      final end = input.indexOf('**', i + 2);
      if (end > i + 2) {
        flushPlain();
        tokens.add(JournalMdBold(input.substring(i + 2, end)));
        i = end + 2;
        continue;
      }
      plain.write('**');
      i += 2;
      continue;
    }
    if (input[i] == '*') {
      final end = input.indexOf('*', i + 1);
      if (end > i + 1) {
        flushPlain();
        tokens.add(JournalMdItalic(input.substring(i + 1, end)));
        i = end + 1;
        continue;
      }
    }
    plain.write(input[i]);
    i++;
  }
  flushPlain();
  return tokens;
}

List<JournalMdBlock> parseJournalMarkdown(String source) {
  final blocks = <JournalMdBlock>[];
  final lines = source.replaceAll('\r\n', '\n').split('\n');
  final paraLines = <String>[];

  void flushPara() {
    if (paraLines.isEmpty) return;
    blocks.add(JournalMdParagraph(parseJournalInline(paraLines.join('\n'))));
    paraLines.clear();
  }

  for (final raw in lines) {
    final trimmedLeft = raw.trimLeft();
    if (trimmedLeft.isEmpty) {
      flushPara();
      continue;
    }
    if (trimmedLeft.startsWith('- ') || trimmedLeft.startsWith('* ')) {
      flushPara();
      blocks.add(JournalMdBullet(parseJournalInline(trimmedLeft.substring(2))));
      continue;
    }
    paraLines.add(raw);
  }
  flushPara();
  return blocks;
}

/// Extracts inline `#tags` from [body] and appends normalized [legacyTags] not
/// already present, capped at [maxJournalTags] (10).
List<String> mergeEntryTags(String body, Iterable<String> legacyTags) {
  final inline = extractInlineTags(body);
  return normalizeJournalTags([...inline, ...legacyTags]);
}

/// Stored `entry.tags` that do not already appear inline in `entry.body`.
List<String> legacyTagsNotInBody(JournalEntry entry) {
  if (entry.tags.isEmpty) return const [];
  final inline = extractInlineTags(entry.body).toSet();
  return [
    for (final t in entry.tags)
      if (!inline.contains(t)) t,
  ];
}

/// Combined unique tags from both `entry.body` and `entry.tags` (capped at 10).
List<String> allEntryTags(JournalEntry entry) =>
    mergeEntryTags(entry.body, entry.tags);

/// Renders a journal entry body with ≥14 px Urbanist text and zero HTML
/// interpretation.
class JournalMarkdownBody extends StatelessWidget {
  const JournalMarkdownBody(
    this.text, {
    super.key,
    this.fontSize = 15,
    this.color,
    this.lineHeight = 1.5,
    this.maxLines,
    this.onTagTap,
  });

  final String text;
  final double fontSize;
  final Color? color;
  final double lineHeight;
  final int? maxLines;
  final ValueChanged<String>? onTagTap;

  List<InlineSpan> _buildSpans(
    List<JournalMdInline> inlines,
    TextStyle base,
    HpTokens tokens, {
    required bool interactiveTags,
  }) => [
    for (final span in inlines)
      switch (span) {
        JournalMdText(:final text) => TextSpan(text: text),
        JournalMdBold(:final text) => TextSpan(
          text: text,
          style: base.copyWith(fontWeight: FontWeight.w700),
        ),
        JournalMdItalic(:final text) => TextSpan(
          text: text,
          style: base.copyWith(fontStyle: FontStyle.italic),
        ),
        JournalMdTag(:final tag, :final raw) =>
          interactiveTags && onTagTap != null
              ? WidgetSpan(
                  alignment: PlaceholderAlignment.baseline,
                  baseline: TextBaseline.alphabetic,
                  child: Semantics(
                    button: true,
                    label: 'Filter by tag $tag',
                    child: GestureDetector(
                      onTap: () => onTagTap!(tag),
                      child: Text(
                        raw,
                        style: base.copyWith(
                          fontWeight: FontWeight.w600,
                          color: tokens.acct,
                        ),
                      ),
                    ),
                  ),
                )
              : TextSpan(
                  text: raw,
                  style: base.copyWith(
                    fontWeight: FontWeight.w600,
                    color: tokens.acct,
                  ),
                ),
      },
  ];

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final resolvedColor = color ?? tokens.ink;
    final base = HpType.body(
      fontSize,
      weight: FontWeight.w500,
      color: resolvedColor,
      height: lineHeight,
    );
    final blocks = parseJournalMarkdown(text);
    if (blocks.isEmpty) return const SizedBox.shrink();

    if (maxLines != null) {
      final flat = <InlineSpan>[];
      for (var i = 0; i < blocks.length; i++) {
        if (i > 0) flat.add(const TextSpan(text: '\n'));
        switch (blocks[i]) {
          case JournalMdParagraph(:final spans):
            flat.addAll(
              _buildSpans(spans, base, tokens, interactiveTags: false),
            );
          case JournalMdBullet(:final spans):
            flat.add(
              TextSpan(
                text: '  •  ',
                style: base.copyWith(
                  fontWeight: FontWeight.w700,
                  color: resolvedColor,
                ),
              ),
            );
            flat.addAll(
              _buildSpans(spans, base, tokens, interactiveTags: false),
            );
        }
      }
      return Text.rich(
        TextSpan(style: base, children: flat),
        maxLines: maxLines,
        overflow: TextOverflow.ellipsis,
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < blocks.length; i++) ...[
          if (i > 0)
            SizedBox(
              height:
                  blocks[i] is JournalMdBullet &&
                      blocks[i - 1] is JournalMdBullet
                  ? 4
                  : 8,
            ),
          switch (blocks[i]) {
            JournalMdParagraph(:final spans) => Text.rich(
              TextSpan(
                style: base,
                children: _buildSpans(
                  spans,
                  base,
                  tokens,
                  interactiveTags: true,
                ),
              ),
            ),
            JournalMdBullet(:final spans) => Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: Text(
                    '•',
                    style: base.copyWith(
                      fontWeight: FontWeight.w700,
                      color: resolvedColor,
                    ),
                  ),
                ),
                Expanded(
                  child: Text.rich(
                    TextSpan(
                      style: base,
                      children: _buildSpans(
                        spans,
                        base,
                        tokens,
                        interactiveTags: true,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          },
        ],
      ],
    );
  }
}

TextEditingValue _wrapSelection(
  TextEditingValue value,
  String marker,
  String placeholder,
) {
  final text = value.text;
  final sel = value.selection;
  final start = sel.isValid ? sel.start.clamp(0, text.length) : text.length;
  final end = sel.isValid ? sel.end.clamp(0, text.length) : text.length;
  final a = start < end ? start : end;
  final b = start < end ? end : start;

  if (a == b) {
    final inserted = '$marker$placeholder$marker';
    final next = text.replaceRange(a, b, inserted);
    return TextEditingValue(
      text: next,
      selection: TextSelection(
        baseOffset: a + marker.length,
        extentOffset: a + marker.length + placeholder.length,
      ),
    );
  }

  final selected = text.substring(a, b);
  final next = text.replaceRange(a, b, '$marker$selected$marker');
  return TextEditingValue(
    text: next,
    selection: TextSelection(
      baseOffset: a + marker.length,
      extentOffset: a + marker.length + selected.length,
    ),
  );
}

TextEditingValue applyMarkdownBold(TextEditingValue value) =>
    _wrapSelection(value, '**', 'bold');

TextEditingValue applyMarkdownItalic(TextEditingValue value) =>
    _wrapSelection(value, '*', 'italic');

TextEditingValue applyMarkdownBullet(TextEditingValue value) {
  final text = value.text;
  final sel = value.selection;
  final pos = sel.isValid
      ? sel.extentOffset.clamp(0, text.length)
      : text.length;
  final lineStart = pos == 0 ? 0 : text.lastIndexOf('\n', pos - 1) + 1;
  final lineEndIdx = text.indexOf('\n', pos);
  final lineEnd = lineEndIdx == -1 ? text.length : lineEndIdx;
  final line = text.substring(lineStart, lineEnd);

  if (line.startsWith('- ')) {
    final next = text.replaceRange(lineStart, lineStart + 2, '');
    final nextPos = (pos - 2).clamp(lineStart, next.length);
    return TextEditingValue(
      text: next,
      selection: TextSelection.collapsed(offset: nextPos),
    );
  }

  final next = text.replaceRange(lineStart, lineStart, '- ');
  return TextEditingValue(
    text: next,
    selection: TextSelection.collapsed(offset: pos + 2),
  );
}

/// Inserts `#` (with a leading space if the character before the cursor is
/// non-whitespace) and places the cursor right after `#`.
TextEditingValue insertHashTag(TextEditingValue value) {
  final text = value.text;
  final sel = value.selection;
  final start = sel.isValid ? sel.start.clamp(0, text.length) : text.length;
  final end = sel.isValid ? sel.end.clamp(0, text.length) : text.length;
  final a = start < end ? start : end;
  final b = start < end ? end : start;
  final needsSpace = a > 0 && !RegExp(r'\s').hasMatch(text[a - 1]);
  final inserted = needsSpace ? ' #' : '#';
  final next = text.replaceRange(a, b, inserted);
  return TextEditingValue(
    text: next,
    selection: TextSelection.collapsed(offset: a + inserted.length),
  );
}
