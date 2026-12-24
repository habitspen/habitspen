import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/models.dart';
import 'package:habits/ui/journal_markdown.dart';

/// What is shown, with the marks of each stretch as `b`, `i` and `u`;
/// neighbours with the same marks are one stretch.
List<List<String>> _spansOf(Iterable<(String, String)> pieces) {
  final out = <List<String>>[];
  for (final (text, marks) in pieces) {
    if (out.isNotEmpty && out.last[1] == marks) {
      out.last[0] += text;
    } else {
      out.add([text, marks]);
    }
  }
  return out;
}

Iterable<(String, String)> _pieces(
  List<JournalMdInline> nodes, [
  Set<String> marks = const {},
]) sync* {
  final shown = ['b', 'i', 'u'].where(marks.contains).join();
  for (final node in nodes) {
    switch (node) {
      case JournalMdText(:final text):
        yield (text, shown);
      case JournalMdTag(:final raw):
        yield (raw, shown);
      case JournalMdBold(:final children):
        yield* _pieces(children, {...marks, 'b'});
      case JournalMdItalic(:final children):
        yield* _pieces(children, {...marks, 'i'});
      case JournalMdUnderline(:final children):
        yield* _pieces(children, {...marks, 'u'});
    }
  }
}

String _letters(int mask) =>
    '${mask & hpStyleBold != 0 ? 'b' : ''}'
    '${mask & hpStyleItalic != 0 ? 'i' : ''}'
    '${mask & hpStyleUnderline != 0 ? 'u' : ''}';

/// What the writer stores for [runs] typed one after the other.
String _stored(List<(String, int)> runs) {
  final writer = JournalRichEditingController.fromMarkdown('');
  writer.value = TextEditingValue(text: runs.map((r) => r.$1).join());
  var start = 0;
  for (final (text, mask) in runs) {
    for (final bit in [hpStyleBold, hpStyleItalic, hpStyleUnderline]) {
      if (mask & bit == 0) continue;
      writer.selection = TextSelection(
        baseOffset: start,
        extentOffset: start + text.length,
      );
      writer.toggleStyle(bit);
    }
    start += text.length;
  }
  final markdown = writer.toMarkdown();
  writer.dispose();
  return markdown;
}

void main() {
  test('reads the shared examples as the website and the Kotlin app do', () {
    final file = jsonDecode(
      File('../../shared/journal-format-cases.json').readAsStringSync(),
    ) as Map<String, dynamic>;
    for (final c in (file['cases'] as List).cast<Map<String, dynamic>>()) {
      final text = c['text'] as String;
      expect(
        _spansOf(_pieces(parseJournalInline(text))),
        c['spans'],
        reason: text,
      );
    }
  });

  test('every mix of bold, italic and underline side by side comes back', () {
    const words = ['one', '.', 'é', 'two'];
    // Eight kinds of writing in each of four places: 8 to the fourth.
    for (var n = 0; n < 4096; n++) {
      final runs = [
        for (var i = 0; i < words.length; i++) (words[i], (n >> (3 * i)) & 7),
      ];
      final stored = _stored(runs);
      expect(
        _spansOf(_pieces(parseJournalInline(stored))),
        _spansOf(runs.map((r) => (r.$1, _letters(r.$2)))),
        reason: stored,
      );
      final reopened = JournalRichEditingController.fromMarkdown(stored);
      expect(reopened.text, words.join(), reason: stored);
      expect(reopened.toMarkdown(), stored);
      reopened.dispose();
    }
  });

  test('parses bold, italic, bullet lists, and inline #tags', () {
    final blocks = parseJournalMarkdown(
      'Hello **world** and *friend* #Focus\n- First **item** #morning_run\n* Second *item*',
    );
    expect(blocks, hasLength(3));
    expect(blocks[0], isA<JournalMdParagraph>());
    expect(blocks[1], isA<JournalMdBullet>());
    expect(blocks[2], isA<JournalMdBullet>());

    final p = (blocks[0] as JournalMdParagraph).spans;
    expect(p.map((s) => s.runtimeType).toList(), [
      JournalMdText,
      JournalMdBold,
      JournalMdText,
      JournalMdItalic,
      JournalMdText,
      JournalMdTag,
    ]);
    expect((p[1] as JournalMdBold).text, 'world');
    expect((p[3] as JournalMdItalic).text, 'friend');
    expect((p[5] as JournalMdTag).tag, 'focus');
    expect((p[5] as JournalMdTag).raw, '#Focus');

    final b1 = (blocks[1] as JournalMdBullet).spans;
    expect(b1.last, isA<JournalMdTag>());
    expect((b1.last as JournalMdTag).tag, 'morning_run');
  });

  test('unclosed markers and XSS payloads render as literal text', () {
    final blocks = parseJournalMarkdown(
      'Unclosed **bold and *italic <script>alert(1)</script> javascript:void(0)',
    );
    expect(blocks, hasLength(1));
    final spans = (blocks.single as JournalMdParagraph).spans;
    expect(spans, hasLength(1));
    expect(spans.single, isA<JournalMdText>());
    expect(
      (spans.single as JournalMdText).text,
      'Unclosed **bold and *italic <script>alert(1)</script> javascript:void(0)',
    );
  });

  test(
    'mergeEntryTags, legacyTagsNotInBody, and insertHashTag work as expected',
    () {
      final merged = mergeEntryTags('Great run #Fitness #morning #fitness', [
        'legacy',
        'fitness',
        'extra',
      ]);
      expect(merged, ['fitness', 'morning', 'legacy', 'extra']);

      const entry = JournalEntry(
        id: 'e1',
        day: '2026-12-08',
        entryAt: 1000,
        body: 'Steady work #focus',
        tags: ['focus', 'legacy_tag'],
      );
      expect(legacyTagsNotInBody(entry), ['legacy_tag']);
      expect(allEntryTags(entry), ['focus', 'legacy_tag']);

      const afterWord = TextEditingValue(
        text: 'Hello',
        selection: TextSelection.collapsed(offset: 5),
      );
      final inserted = insertHashTag(afterWord);
      expect(inserted.text, 'Hello #');
      expect(inserted.selection, const TextSelection.collapsed(offset: 7));

      const afterSpace = TextEditingValue(
        text: 'Hello ',
        selection: TextSelection.collapsed(offset: 6),
      );
      final insertedSpace = insertHashTag(afterSpace);
      expect(insertedSpace.text, 'Hello #');
      expect(insertedSpace.selection, const TextSelection.collapsed(offset: 7));
    },
  );

  testWidgets(
    'JournalMarkdownBody renders paragraphs, bullets, maxLines, and onTagTap',
    (tester) async {
      String? tappedTag;
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: Column(
              children: [
                JournalMarkdownBody(
                  'Line **one** #work\n- Bullet *two*',
                  onTagTap: (t) => tappedTag = t,
                ),
                const JournalMarkdownBody(
                  'Clamped **preview** line\n- Second line',
                  maxLines: 2,
                ),
              ],
            ),
          ),
        ),
      );
      expect(find.text('•'), findsOneWidget);
      expect(
        find.byWidgetPredicate(
          (w) => w is RichText && w.text.toPlainText().contains('Line one'),
        ),
        findsOneWidget,
      );
      expect(
        find.byWidgetPredicate(
          (w) =>
              w is RichText &&
              w.maxLines == 2 &&
              w.text.toPlainText().contains('Clamped preview line'),
        ),
        findsOneWidget,
      );

      await tester.tap(find.text('#work'));
      await tester.pump();
      expect(tappedTag, 'work');
    },
  );

  test('composer formatting helpers insert bold, italic, and bullets', () {
    const empty = TextEditingValue(
      text: '',
      selection: TextSelection.collapsed(offset: 0),
    );
    final b1 = applyMarkdownBold(empty);
    expect(b1.text, '**bold**');
    expect(b1.selection, const TextSelection(baseOffset: 2, extentOffset: 6));

    const selected = TextEditingValue(
      text: 'hello world',
      selection: TextSelection(baseOffset: 6, extentOffset: 11),
    );
    final i1 = applyMarkdownItalic(selected);
    expect(i1.text, 'hello *world*');
    expect(i1.selection, const TextSelection(baseOffset: 7, extentOffset: 12));

    const line = TextEditingValue(
      text: 'first\nsecond',
      selection: TextSelection.collapsed(offset: 8),
    );
    final bul = applyMarkdownBullet(line);
    expect(bul.text, 'first\n- second');
    expect(bul.selection, const TextSelection.collapsed(offset: 10));

    // Toggling off removes '- '
    final unbul = applyMarkdownBullet(bul);
    expect(unbul.text, 'first\nsecond');
  });

  test(
    'parses __underline__ and nested bold/italic/underline combinations',
    () {
      final blocks = parseJournalMarkdown(
        'Plain __under__ and **__bold-under__** and ***__all__*** #tag',
      );
      expect(blocks, hasLength(1));
      final spans = (blocks.single as JournalMdParagraph).spans;
      expect(spans.whereType<JournalMdUnderline>(), hasLength(1));
      expect(spans.whereType<JournalMdUnderline>().first.text, 'under');
      expect(spans.whereType<JournalMdBold>(), hasLength(2));
      expect(spans.whereType<JournalMdTag>().first.tag, 'tag');
    },
  );

  test('JournalRichEditingController formats live without raw markers and round-trips Markdown', () {
    // Load Markdown -> visible plain text has zero **, *, or __ markers.
    final ctrl = JournalRichEditingController.fromMarkdown(
      'Hello **bold** *italic* __under__ **__both__** #focus',
    );
    addTearDown(ctrl.dispose);
    expect(ctrl.text, 'Hello bold italic under both #focus');
    expect(
      ctrl.toMarkdown(),
      'Hello **bold** *italic* __under__ **__both__** #focus',
    );

    // Selection range toggle: underline "Hello"
    ctrl.selection = const TextSelection(baseOffset: 0, extentOffset: 5);
    expect(ctrl.isUnderlineActive, isFalse);
    ctrl.toggleUnderline();
    expect(ctrl.isUnderlineActive, isTrue);
    expect(ctrl.toMarkdown(), startsWith('__Hello__ '));

    // Toggle underline off again
    ctrl.toggleUnderline();
    expect(ctrl.isUnderlineActive, isFalse);
    expect(ctrl.toMarkdown(), startsWith('Hello '));

    // Collapsed cursor typing with pending bold + italic
    final fresh = JournalRichEditingController.fromMarkdown('');
    addTearDown(fresh.dispose);
    fresh.toggleBold();
    fresh.toggleItalic();
    expect(fresh.isBoldActive, isTrue);
    expect(fresh.isItalicActive, isTrue);
    fresh.value = const TextEditingValue(
      text: 'Wow',
      selection: TextSelection.collapsed(offset: 3),
    );
    expect(fresh.text, 'Wow');
    expect(fresh.toMarkdown(), '***Wow***');

    // Turn off italic, keep typing bold only
    fresh.toggleItalic();
    fresh.value = const TextEditingValue(
      text: 'Wow ok',
      selection: TextSelection.collapsed(offset: 6),
    );
    expect(fresh.toMarkdown(), '***Wow*** **ok**');
  });
}
