import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/journal_prompts.dart';

void main() {
  test('Dart curated prompts match shared/journal-prompts.json 100%', () {
    final file = File('../../shared/journal-prompts.json');
    expect(file.existsSync(), isTrue);
    final raw = jsonDecode(file.readAsStringSync()) as List<dynamic>;

    expect(curatedJournalPrompts.length, raw.length);
    expect(curatedJournalPrompts.length, 24);

    for (var i = 0; i < raw.length; i++) {
      final json = raw[i] as Map<String, dynamic>;
      final prompt = curatedJournalPrompts[i];
      expect(prompt.id, json['id']);
      expect(prompt.text, json['text']);
      expect(prompt.category, json['category']);
    }
  });
}
