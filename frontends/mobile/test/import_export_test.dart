import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/csv_export.dart';
import 'package:habits/data/importers/importers.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';

void main() {
  test('parses shared Habits Pen v2 JSON, Habits CSV, and Journal CSV', () {
    final v2Bytes = File('../../shared/import-cases/habits-pen-v2.json')
        .readAsBytesSync();
    final v2Preview = parseImportBytes(v2Bytes);
    expect(v2Preview.sourceLabel, 'Habits Pen JSON');
    expect(v2Preview.contents.categories, hasLength(1));
    expect(v2Preview.contents.habits, hasLength(1));
    expect(v2Preview.contents.entries, hasLength(1));
    expect(v2Preview.contents.journalEntries, hasLength(1));
    // Remaps UUIDs so nothing collides across accounts.
    expect(
      v2Preview.contents.habits.first.id,
      isNot('22222222-2222-4222-8222-222222222222'),
    );

    final hCsvBytes = File('../../shared/import-cases/habits-sample.csv')
        .readAsBytesSync();
    final hCsvPreview = parseImportBytes(hCsvBytes);
    expect(hCsvPreview.sourceLabel, 'Habits CSV');
    expect(hCsvPreview.contents.categories, hasLength(1));
    expect(hCsvPreview.contents.habits, hasLength(2));
    expect(hCsvPreview.contents.entries, hasLength(3));

    final jCsvBytes = File('../../shared/import-cases/journal-sample.csv')
        .readAsBytesSync();
    final jCsvPreview = parseImportBytes(jCsvBytes);
    expect(jCsvPreview.sourceLabel, 'Journal CSV');
    expect(jCsvPreview.contents.journals, hasLength(1));
    expect(jCsvPreview.contents.journalEntries, hasLength(2));
  });

  test('CSV export includes UTF-8 BOM and escapes formula-starting cells', () {
    final realClock = clock;
    clock = () => DateTime(2026, 12, 8, 12);
    addTearDown(() => clock = realClock);

    final repo = Repository(LocalDb.inMemory());
    repo.ensureMainJournal();
    final h = repo.addHabit(
      name: '=cmd',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: '2026-12-01',
    );
    repo.logEntry(h, '2026-12-08', 100, note: '+note');
    repo.addJournalEntry(day: '2026-12-08', title: '@title', body: '-body');

    final hBytes = buildHabitsCsvBytes(repo.db);
    expect(hBytes.sublist(0, 3), [0xEF, 0xBB, 0xBF]);
    final hCsv = utf8.decode(hBytes);
    expect(hCsv, contains('date,habit,routine,kind,value,note'));
    expect(hCsv, contains("'=cmd"));
    expect(hCsv, contains("'+note"));

    final jBytes = buildJournalCsvBytes(repo.db);
    expect(jBytes.sublist(0, 3), [0xEF, 0xBB, 0xBF]);
    final jCsv = utf8.decode(jBytes);
    expect(jCsv, contains('date,journal,title,body,mood,tags'));
    expect(jCsv, contains("'@title"));
    expect(jCsv, contains("'-body"));
  });
}
