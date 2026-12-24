// What today's app makes of the files a person can import. See pubspec.yaml.
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/importers/importers.dart';

import 'answers.dart';

/// The moment every case is read at.
final _now = DateTime.utc(2026, 12, 24, 9, 30);

const _cases = '../../core/testing/src/main/resources/flutter-answers/imports';

/// The files both apps are held to.
const _shared = '../../../../shared/import-cases';

Map<String, Object?> _answer(File file) {
  final name = file.uri.pathSegments.last;
  try {
    final preview = parseImportBytes(Uint8List.fromList(file.readAsBytesSync()));
    final contents = preview.contents;
    return {
      'file': name,
      'label': preview.sourceLabel,
      'skipped': preview.warnings.length,
      'categories': [for (final c in contents.categories) c.toJson()],
      'habits': [for (final h in contents.habits) h.toJson()],
      'entries': [for (final e in contents.entries) e.toJson()],
      'day_notes': [for (final n in contents.dayNotes) n.toJson()],
      'journals': [for (final j in contents.journals) j.toJson()],
      'journal_entries': [for (final e in contents.journalEntries) e.toJson()],
      'journal_prompts': [for (final p in contents.journalPrompts) p.toJson()],
    };
  } on BackupRefused catch (refused) {
    return {'file': name, 'refused': refused.message};
  } on FormatException {
    // The sheet shows its own words for this one.
    return {'file': name, 'refused': 'Could not read that file.'};
  }
}

void main() {
  clock = () => _now;

  test('files to import', () {
    final files = [
      for (final folder in [_cases, _shared])
        ...Directory(folder).listSync().whereType<File>(),
    ]..sort((a, b) => a.uri.pathSegments.last.compareTo(b.uri.pathSegments.last));
    saveAnswers('imports.json', {
      'files': [for (final file in files) _answer(file)],
    });
  });
}
