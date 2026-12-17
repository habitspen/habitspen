import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/models.dart';
import 'package:habits/ui/journal_markdown.dart';

void main() {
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
}
