// Writes what today's app answers, for the Kotlin tests to compare with. See pubspec.yaml.
import 'dart:math';

import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/journal_markdown.dart';

import 'answers.dart';

List<Object?> _spans(List<JournalMdInline> inlines, int mask) => [
  for (final node in inlines)
    ...switch (node) {
      JournalMdText(:final text) => [
        [text, mask, null],
      ],
      JournalMdTag(:final tag, :final raw) => [
        [raw, mask, tag],
      ],
      JournalMdBold(:final children) => _spans(children, mask | hpStyleBold),
      JournalMdItalic(:final children) => _spans(children, mask | hpStyleItalic),
      JournalMdUnderline(:final children) => _spans(
        children,
        mask | hpStyleUnderline,
      ),
    },
];

Object _read(String markdown) {
  final writer = JournalRichEditingController.fromMarkdown(markdown);
  return {
    'markdown': markdown,
    'blocks': [
      for (final block in parseJournalMarkdown(markdown))
        switch (block) {
          JournalMdParagraph(:final spans) => {
            'bullet': false,
            'spans': _spans(spans, 0),
          },
          JournalMdBullet(:final spans) => {
            'bullet': true,
            'spans': _spans(spans, 0),
          },
        },
    ],
    'text': writer.text,
    'stored': writer.toMarkdown(),
  };
}

String _randomMarkdown(Random random) {
  const pieces = [
    'a', 'b', 'Word', ' ', ' ', '  ', '*', '*', '**', '**', '***', '_', '__',
    '__', '#', '#Tag', '- ', '* ', '-', '\n', '\n', '\n\n', '\r\n', '\t',
    'é', '😀', '.', '<',
  ];
  return [
    for (var i = random.nextInt(16); i >= 0; i--)
      pieces[random.nextInt(pieces.length)],
  ].join();
}

/// A writer's session: marks switched on a selection and text typed with marks on.
Object _randomSession(Random random) {
  const pieces = ['a', 'word ', ' ', '\n', '- ', '#tag ', 'é', 'two words', '.'];
  final writer = JournalRichEditingController.fromMarkdown('');
  void cursorToStart() =>
      writer.selection = const TextSelection.collapsed(offset: 0);
  final steps = <Object>[];
  for (var step = 0; step < 24; step++) {
    final length = writer.text.length;
    final start = random.nextInt(length + 1);
    final end = min(length, start + random.nextInt(8));
    if (random.nextInt(4) == 0 && end > start) {
      final mark = 1 << random.nextInt(3);
      writer.selection = TextSelection(baseOffset: start, extentOffset: end);
      writer.toggleStyle(mark);
      cursorToStart();
      steps.add({
        'toggle': mark,
        'start': start,
        'end': end,
        'stored': writer.toMarkdown(),
      });
    } else {
      final piece = random.nextInt(5) == 0
          ? ''
          : pieces[random.nextInt(pieces.length)];
      var typing = 0;
      for (final mark in [1, 2, 4]) {
        if (random.nextInt(3) == 0) typing |= mark;
      }
      final next = writer.text.replaceRange(start, end, piece);
      cursorToStart();
      // The marks that are on may be left from the step before: the cursor only takes new
      // ones when it moves. So each is switched until it is as this step wants it.
      if (writer.isBoldActive != (typing & 1 != 0)) writer.toggleBold();
      if (writer.isItalicActive != (typing & 2 != 0)) writer.toggleItalic();
      if (writer.isUnderlineActive != (typing & 4 != 0)) writer.toggleUnderline();
      writer.value = TextEditingValue(
        text: next,
        selection: const TextSelection.collapsed(offset: 0),
      );
      steps.add({'text': next, 'typing': typing, 'stored': writer.toMarkdown()});
    }
  }
  return steps;
}

void main() {
  test('journal text', () {
    final random = Random(24);
    const chosen = [
      'Hello **bold** *italic* __under__ **__both__** #focus',
      '***Wow***',
      '***__all__***',
      '*a***b**',
      '**a***b*',
      '*a**__b__*',
      '*__word__**.*',
      '**a *b***',
      '***a** b*',
      '***a**',
      '  - **item** x\n* two\n-three',
      'a ** ** b __ __ c * * d',
      'Unclosed **bold and *italic <script>alert(1)</script>',
    ];
    saveAnswers('journal-text.json', {
      'read': [
        for (final markdown in chosen) _read(markdown),
        for (var i = 0; i < 800; i++) _read(_randomMarkdown(random)),
      ],
      'sessions': [for (var i = 0; i < 100; i++) _randomSession(random)],
    });
  });
}
