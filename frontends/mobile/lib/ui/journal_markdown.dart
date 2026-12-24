/// Pure Dart Markdown renderer, composer insertion helpers, and live rich-text
/// editing controller for Journal entries (bold `**text**`, italic `*text*`,
/// underline `__text__`, bullet lists `- item` / `* item`, and inline `#tag`
/// highlighting).
/// Never interprets HTML or URLs: everything outside supported tokens renders
/// literally as plain text.
library;

import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../core/models.dart';
import 'hp_theme.dart';

const int hpStyleBold = 1;
const int hpStyleItalic = 2;
const int hpStyleUnderline = 4;

sealed class JournalMdInline {
  const JournalMdInline();
}

class JournalMdText extends JournalMdInline {
  const JournalMdText(this.text);
  final String text;
}

String _flattenInline(List<JournalMdInline> inlines) => [
  for (final n in inlines)
    switch (n) {
      JournalMdText(:final text) => text,
      JournalMdTag(:final raw) => raw,
      JournalMdBold(:final children) => _flattenInline(children),
      JournalMdItalic(:final children) => _flattenInline(children),
      JournalMdUnderline(:final children) => _flattenInline(children),
    },
].join();

class JournalMdBold extends JournalMdInline {
  const JournalMdBold(this.children);
  final List<JournalMdInline> children;
  String get text => _flattenInline(children);
}

class JournalMdItalic extends JournalMdInline {
  const JournalMdItalic(this.children);
  final List<JournalMdInline> children;
  String get text => _flattenInline(children);
}

class JournalMdUnderline extends JournalMdInline {
  const JournalMdUnderline(this.children);
  final List<JournalMdInline> children;
  String get text => _flattenInline(children);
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

// The writer's buttons put asterisks side by side: `***Wow***` is bold and
// italic, `*a***b**` is italic "a" followed by bold "b". The rules below read
// such runs; `markdown.ts` (web) and `JournalText.kt` (Kotlin app) follow the
// same ones, and all three are tested with `shared/journal-format-cases.json`.

/// How many asterisks stand side by side from [at] on, counted up to four: the
/// rules need no more, and a very long row of them stays quick to read.
int _starsAt(String input, int at) {
  var end = at;
  while (end < input.length && end < at + 4 && input[end] == '*') {
    end++;
  }
  return end - at;
}

bool _isSpaceAt(String input, int at) => input[at].trim().isEmpty;

/// Whether the `***` at [at] is italic around bold, as in `***a** b*`: the next
/// asterisks close the bold alone.
bool _opensItalicFirst(String input, int at) {
  if (_starsAt(input, at) != 3) return false;
  final next = input.indexOf('*', at + 3);
  return next != -1 && _starsAt(input, next) == 2;
}

/// Whether the `**` at [at], inside italic, ends one italic stretch and starts
/// the next, as in `*a**__b__*`: no spaces around it and `__` on one side only.
bool _splitsItalic(String input, int at) {
  if (at == 0 || at + 2 >= input.length) return false;
  if (_isSpaceAt(input, at - 1) || _isSpaceAt(input, at + 2)) return false;
  final underlineBefore = at >= 2 && input.startsWith('__', at - 2);
  final underlineAfter = input.startsWith('__', at + 2);
  return underlineBefore != underlineAfter;
}

/// Where the `**` that closes bold starts. If italic was opened inside, the
/// first asterisk of a run of three or more closes that italic.
int _findClosingBold(String input, int from) {
  var italicOpen = false;
  var i = from;
  while (i < input.length) {
    if (input[i] != '*') {
      i++;
      continue;
    }
    final stars = _starsAt(input, i);
    if (stars == 1) {
      italicOpen =
          !italicOpen && i + 1 < input.length && !_isSpaceAt(input, i + 1);
      i++;
    } else if (italicOpen && stars >= 3) {
      return i + 1;
    } else if (i > from) {
      return i;
    } else {
      i++;
    }
  }
  return -1;
}

/// Where the `*` that closes italic stands. A `**` pair is bold inside the
/// italic and is stepped over.
int _findClosingItalic(String input, int from) {
  var boldOpen = false;
  var i = from;
  while (i < input.length) {
    if (input[i] != '*') {
      i++;
      continue;
    }
    final stars = _starsAt(input, i);
    if (stars == 1) {
      if (i > from) return i;
      i++;
    } else if (stars >= 3 && i > from) {
      return boldOpen ? i + 2 : i;
    } else if (stars == 2 && !boldOpen && i > from && _splitsItalic(input, i)) {
      return i;
    } else {
      boldOpen = !boldOpen;
      i += 2;
    }
  }
  return -1;
}

/// Where the `__` that closes underline starts, after at least one character.
int _findClosingUnderline(String input, int from) =>
    from < input.length ? input.indexOf('__', from + 1) : -1;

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
    if (input.startsWith('**', i) && !_opensItalicFirst(input, i)) {
      final end = _findClosingBold(input, i + 2);
      if (end > i + 2) {
        final inner = input.substring(i + 2, end);
        if (inner.trim().isNotEmpty) {
          flushPlain();
          tokens.add(JournalMdBold(parseJournalInline(inner)));
          i = end + 2;
          continue;
        }
      }
      plain.write('**');
      i += 2;
      continue;
    }
    if (input.startsWith('__', i)) {
      // Do not treat double underscores inside a #tag as underline markers.
      final end = _findClosingUnderline(input, i + 2);
      if (end > i + 2) {
        final inner = input.substring(i + 2, end);
        if (inner.trim().isNotEmpty) {
          flushPlain();
          tokens.add(JournalMdUnderline(parseJournalInline(inner)));
          i = end + 2;
          continue;
        }
      }
      plain.write('__');
      i += 2;
      continue;
    }
    if (input[i] == '*') {
      final end = _findClosingItalic(input, i + 1);
      if (end > i + 1) {
        final inner = input.substring(i + 1, end);
        if (inner.trim().isNotEmpty) {
          flushPlain();
          tokens.add(JournalMdItalic(parseJournalInline(inner)));
          i = end + 1;
          continue;
        }
      }
      plain.write('*');
      i++;
      continue;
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
    TextStyle currentStyle,
    HpTokens tokens, {
    required bool interactiveTags,
  }) => [
    for (final span in inlines)
      switch (span) {
        JournalMdText(:final text) => TextSpan(text: text, style: currentStyle),
        JournalMdBold(:final children) => TextSpan(
          children: _buildSpans(
            children,
            currentStyle.copyWith(fontWeight: FontWeight.w700),
            tokens,
            interactiveTags: interactiveTags,
          ),
        ),
        JournalMdItalic(:final children) => TextSpan(
          children: _buildSpans(
            children,
            currentStyle.copyWith(fontStyle: FontStyle.italic),
            tokens,
            interactiveTags: interactiveTags,
          ),
        ),
        JournalMdUnderline(:final children) => TextSpan(
          children: _buildSpans(
            children,
            currentStyle.copyWith(
              decoration: TextDecoration.underline,
              decorationColor: currentStyle.color,
            ),
            tokens,
            interactiveTags: interactiveTags,
          ),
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
                        style: currentStyle.copyWith(
                          fontWeight: FontWeight.w600,
                          color: tokens.acct,
                        ),
                      ),
                    ),
                  ),
                )
              : TextSpan(
                  text: raw,
                  style: currentStyle.copyWith(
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

/// Live rich-text [TextEditingController] for the Journal composer: displays
/// bold, italic, underline, and `#tags` inline with zero raw Markdown symbols
/// (`**`, `*`, `__`) shown while writing, while serializing cleanly to and from
/// plain-text Markdown for storage, sync, backups, and web parity.
class JournalRichEditingController extends TextEditingController {
  JournalRichEditingController._({
    required String plainText,
    required List<int> styles,
  }) : _styles = List<int>.of(styles),
       _lastText = plainText,
       super(text: plainText);

  factory JournalRichEditingController.fromMarkdown(String markdown) {
    final normalized = markdown.replaceAll('\r\n', '\n');
    final buf = StringBuffer();
    final styles = <int>[];

    void emitInlines(List<JournalMdInline> inlines, int mask) {
      for (final node in inlines) {
        switch (node) {
          case JournalMdText(:final text):
            buf.write(text);
            for (var i = 0; i < text.length; i++) {
              styles.add(mask);
            }
          case JournalMdTag(:final raw):
            buf.write(raw);
            for (var i = 0; i < raw.length; i++) {
              styles.add(mask);
            }
          case JournalMdBold(:final children):
            emitInlines(children, mask | hpStyleBold);
          case JournalMdItalic(:final children):
            emitInlines(children, mask | hpStyleItalic);
          case JournalMdUnderline(:final children):
            emitInlines(children, mask | hpStyleUnderline);
        }
      }
    }

    final lines = normalized.split('\n');
    for (var l = 0; l < lines.length; l++) {
      if (l > 0) {
        buf.write('\n');
        styles.add(0);
      }
      final line = lines[l];
      if (line.isEmpty) continue;
      // Preserve leading bullet prefix literally so `- item` stays a bullet.
      final trimmedLeft = line.trimLeft();
      if (trimmedLeft.startsWith('- ') || trimmedLeft.startsWith('* ')) {
        final leadingSpaces = line.length - trimmedLeft.length;
        final prefix = line.substring(0, leadingSpaces + 2);
        buf.write(prefix);
        for (var i = 0; i < prefix.length; i++) {
          styles.add(0);
        }
        emitInlines(parseJournalInline(trimmedLeft.substring(2)), 0);
      } else {
        emitInlines(parseJournalInline(line), 0);
      }
    }

    return JournalRichEditingController._(
      plainText: buf.toString(),
      styles: styles,
    );
  }

  List<int> _styles;
  String _lastText;
  int _activeMask = 0;

  bool get isBoldActive => _isStyleActive(hpStyleBold);
  bool get isItalicActive => _isStyleActive(hpStyleItalic);
  bool get isUnderlineActive => _isStyleActive(hpStyleUnderline);

  bool _isStyleActive(int bit) {
    final sel = selection;
    if (!sel.isValid || sel.isCollapsed) {
      return (_activeMask & bit) != 0;
    }
    final a = math.min(sel.start, sel.end).clamp(0, _styles.length);
    final b = math.max(sel.start, sel.end).clamp(0, _styles.length);
    var sawChar = false;
    for (var i = a; i < b; i++) {
      if (text.codeUnitAt(i) == 0x0A) continue;
      sawChar = true;
      if ((_styles[i] & bit) == 0) return false;
    }
    return sawChar;
  }

  void toggleBold() => toggleStyle(hpStyleBold);
  void toggleItalic() => toggleStyle(hpStyleItalic);
  void toggleUnderline() => toggleStyle(hpStyleUnderline);

  void toggleStyle(int bit) {
    final sel = selection;
    if (!sel.isValid || sel.isCollapsed) {
      _activeMask ^= bit;
      notifyListeners();
      return;
    }
    final a = math.min(sel.start, sel.end).clamp(0, _styles.length);
    final b = math.max(sel.start, sel.end).clamp(0, _styles.length);
    if (a == b) {
      _activeMask ^= bit;
      notifyListeners();
      return;
    }
    final turnOff = _isStyleActive(bit);
    for (var i = a; i < b; i++) {
      if (text.codeUnitAt(i) == 0x0A) continue;
      if (turnOff) {
        _styles[i] &= ~bit;
      } else {
        _styles[i] |= bit;
      }
    }
    if (turnOff) {
      _activeMask &= ~bit;
    } else {
      _activeMask |= bit;
    }
    notifyListeners();
  }

  @override
  set value(TextEditingValue newValue) {
    final nextText = newValue.text;
    final textChanged = nextText != _lastText;
    if (textChanged) {
      final oldLen = _lastText.length;
      final newLen = nextText.length;
      final minLen = math.min(oldLen, newLen);
      var prefix = 0;
      while (prefix < minLen &&
          _lastText.codeUnitAt(prefix) == nextText.codeUnitAt(prefix)) {
        prefix++;
      }
      var suffix = 0;
      while (suffix < (minLen - prefix) &&
          _lastText.codeUnitAt(oldLen - 1 - suffix) ==
              nextText.codeUnitAt(newLen - 1 - suffix)) {
        suffix++;
      }
      final removedLen = oldLen - prefix - suffix;
      final insertedLen = newLen - prefix - suffix;

      // Keep the word's style when IME autocorrect replaces characters inside
      // an existing styled run; otherwise apply the active typing mask.
      final fillMask =
          removedLen > 0 && prefix < _styles.length && _activeMask == 0
          ? _styles[prefix]
          : _activeMask;

      final nextStyles = <int>[
        ..._styles.sublist(0, prefix),
        for (var i = 0; i < insertedLen; i++)
          nextText.codeUnitAt(prefix + i) == 0x0A ? 0 : fillMask,
        ..._styles.sublist(oldLen - suffix),
      ];
      _styles = nextStyles;
      _lastText = nextText;
      if (insertedLen > 0 &&
          nextText.codeUnitAt(prefix + insertedLen - 1) == 0x0A) {
        _activeMask = 0;
      }
    } else if (newValue.selection != value.selection) {
      final prevSel = value.selection;
      final sel = newValue.selection;
      // Only sync typing style to the surrounding text when the user actually
      // moves an already-valid cursor; gaining focus on an empty/unfocused
      // field (invalid -> 0) must preserve any toggled B/I/U mask.
      if (prevSel.isValid && sel.isValid && sel.isCollapsed) {
        final pos = sel.start.clamp(0, _styles.length);
        if (pos > 0 && nextText.codeUnitAt(pos - 1) != 0x0A) {
          _activeMask = _styles[pos - 1];
        } else {
          _activeMask = 0;
        }
      }
    }
    super.value = newValue;
  }

  /// Serializes the styled plain text back into canonical Markdown
  /// (`**bold**`, `*italic*`, `__underline__`) while keeping `- ` bullet
  /// prefixes and leading/trailing spaces outside inline markers.
  String toMarkdown() {
    if (text.isEmpty) return '';
    final out = StringBuffer();
    var lineStart = 0;
    while (lineStart <= text.length) {
      final nl = text.indexOf('\n', lineStart);
      final lineEnd = nl == -1 ? text.length : nl;
      if (lineStart > 0) out.write('\n');
      _serializeLine(out, lineStart, lineEnd);
      if (nl == -1) break;
      lineStart = nl + 1;
    }
    return out.toString();
  }

  void _serializeLine(StringBuffer out, int start, int end) {
    if (start >= end) return;
    final line = text.substring(start, end);
    var cursor = start;
    final trimmedLeft = line.trimLeft();
    if (trimmedLeft.startsWith('- ') || trimmedLeft.startsWith('* ')) {
      final prefixLen = (line.length - trimmedLeft.length) + 2;
      out.write(line.substring(0, prefixLen));
      cursor += prefixLen;
    }
    var i = cursor;
    while (i < end) {
      final mask = i < _styles.length ? _styles[i] : 0;
      var j = i + 1;
      while (j < end && (j < _styles.length ? _styles[j] : 0) == mask) {
        j++;
      }
      final seg = text.substring(i, j);
      if (mask == 0 || seg.trim().isEmpty) {
        out.write(seg);
      } else {
        // Keep leading and trailing spaces outside markers so parsers always
        // recognize the formatted run cleanly.
        final leadSpaces = seg.length - seg.trimLeft().length;
        final trailSpaces = seg.length - seg.trimRight().length;
        final core = seg.substring(leadSpaces, seg.length - trailSpaces);
        if (leadSpaces > 0) out.write(seg.substring(0, leadSpaces));
        final open = StringBuffer();
        final close = StringBuffer();
        if ((mask & hpStyleBold) != 0) open.write('**');
        if ((mask & hpStyleItalic) != 0) open.write('*');
        if ((mask & hpStyleUnderline) != 0) open.write('__');
        if ((mask & hpStyleUnderline) != 0) close.write('__');
        if ((mask & hpStyleItalic) != 0) close.write('*');
        if ((mask & hpStyleBold) != 0) close.write('**');
        out.write(open.toString());
        out.write(core);
        out.write(close.toString());
        if (trailSpaces > 0) {
          out.write(seg.substring(seg.length - trailSpaces));
        }
      }
      i = j;
    }
  }

  @override
  TextSpan buildTextSpan({
    required BuildContext context,
    TextStyle? style,
    required bool withComposing,
  }) {
    final base = style ?? const TextStyle();
    final t = text;
    if (t.isEmpty) return TextSpan(style: base, text: '');
    final tokens = context.hp;

    // Collect inline #tag spans so tags highlight live in accent colour.
    final tagRanges = <(int, int)>[];
    for (final m in _inlineTagRegex.allMatches(t)) {
      tagRanges.add((m.start, m.end));
    }

    bool inTag(int idx) {
      for (final r in tagRanges) {
        if (idx >= r.$1 && idx < r.$2) return true;
        if (r.$1 > idx) break;
      }
      return false;
    }

    final composing = value.composing;
    final hasComposing =
        withComposing && composing.isValid && !composing.isCollapsed;

    final children = <TextSpan>[];
    var i = 0;
    while (i < t.length) {
      final mask = i < _styles.length ? _styles[i] : 0;
      final isTag = inTag(i);
      final isComp = hasComposing && i >= composing.start && i < composing.end;
      var j = i + 1;
      while (j < t.length) {
        final nextMask = j < _styles.length ? _styles[j] : 0;
        final nextTag = inTag(j);
        final nextComp =
            hasComposing && j >= composing.start && j < composing.end;
        if (nextMask != mask || nextTag != isTag || nextComp != isComp) break;
        j++;
      }
      var spanStyle = base;
      if ((mask & hpStyleBold) != 0) {
        spanStyle = spanStyle.copyWith(fontWeight: FontWeight.w700);
      }
      if ((mask & hpStyleItalic) != 0) {
        spanStyle = spanStyle.copyWith(fontStyle: FontStyle.italic);
      }
      if ((mask & hpStyleUnderline) != 0 || isComp) {
        spanStyle = spanStyle.copyWith(
          decoration: TextDecoration.underline,
          decorationColor: isTag ? tokens.acct : spanStyle.color,
        );
      }
      if (isTag) {
        spanStyle = spanStyle.copyWith(
          color: tokens.acct,
          fontWeight: (mask & hpStyleBold) != 0
              ? FontWeight.w700
              : FontWeight.w600,
        );
      }
      children.add(TextSpan(text: t.substring(i, j), style: spanStyle));
      i = j;
    }
    return TextSpan(style: base, children: children);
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

TextEditingValue applyMarkdownUnderline(TextEditingValue value) =>
    _wrapSelection(value, '__', 'underline');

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
