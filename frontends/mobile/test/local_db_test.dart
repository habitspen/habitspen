import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/local_db.dart';
import 'package:sqlite3/sqlite3.dart';

void main() {
  test('v5 -> v6 migration preserves existing rows & dirty edits, creates journal tables, and clears meta.cursor', () {
    final dir = Directory.systemTemp.createTempSync('hp_local_db_test_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final path = '${dir.path}/habits.db';

    // Build a real v5 SQLite file on disk.
    final raw = sqlite3.open(path);
    raw.execute(LocalDb.version1Schema);
    raw.userVersion = 1;
    for (final table in ['categories', 'habits', 'entries', 'day_notes']) {
      raw.execute(
        'ALTER TABLE $table ADD COLUMN known INTEGER NOT NULL DEFAULT 0',
      );
    }
    raw.execute('ALTER TABLE categories ADD COLUMN start_time TEXT');
    raw.execute("ALTER TABLE habits ADD COLUMN icon TEXT NOT NULL DEFAULT ''");
    raw.execute(
      "ALTER TABLE habits ADD COLUMN tile_size TEXT NOT NULL DEFAULT 'compact'",
    );
    raw.execute(
      "ALTER TABLE habits ADD COLUMN category_ids TEXT NOT NULL DEFAULT '[]'",
    );
    raw.execute(
      'ALTER TABLE categories ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 127',
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN sound TEXT NOT NULL DEFAULT 'chime'",
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN vibration TEXT NOT NULL DEFAULT 'pulse'",
    );
    raw.userVersion = 5;

    raw.execute(
      "INSERT INTO meta (key, value) VALUES ('cursor', '42'), ('database_id', 'db-123')",
    );
    raw.execute(
      "INSERT INTO habits (id, name, description, kind, weight, schedule, color, position, start_date, updated_at, deleted, dirty, known) "
      "VALUES ('h1', 'Read', '', 'check', 2, '[{\"start\":\"2026-01-01\",\"weekdays\":127}]', 'blue', 0, '2026-01-01', 1000, 0, 1, 0)",
    );
    raw.execute(
      "INSERT INTO entries (habit_id, day, value, note, updated_at, deleted, dirty, known) "
      "VALUES ('h1', '2026-01-01', 100, 'Chapter 1', 1001, 0, 0, 1)",
    );
    raw.close();

    // Open via LocalDb -> triggers _migrateTo6().
    final db = LocalDb.open(path);
    addTearDown(db.close);

    // Existing habits, entries, database_id, and dirty rows are preserved.
    expect(db.habits().map((h) => h.id), ['h1']);
    expect(db.entry('h1', '2026-01-01')?.note, 'Chapter 1');
    expect(db.meta('database_id'), 'db-123');
    // J6: cursor is cleared so upgrading phones download web/MCP journal rows.
    expect(db.meta('cursor'), isNull);
    expect(db.dirtyRows().habits.map((h) => h.id), ['h1']);
    expect(db.dirtyCount(), 1);

    // Both journal tables exist and are usable.
    expect(db.journalEntries(), isEmpty);
    expect(db.journalPrompts(), isEmpty);
  });

  test('v6 -> v7 migration keeps dirty rows, clears cursor, adds journals & journal_id, and entries default to main journal', () {
    final dir = Directory.systemTemp.createTempSync('hp_local_db_v7_test_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final path = '${dir.path}/habits.db';

    // Build a real v6 SQLite file on disk.
    final raw = sqlite3.open(path);
    raw.execute(LocalDb.version1Schema);
    raw.userVersion = 1;
    for (final table in ['categories', 'habits', 'entries', 'day_notes']) {
      raw.execute(
        'ALTER TABLE $table ADD COLUMN known INTEGER NOT NULL DEFAULT 0',
      );
    }
    raw.execute('ALTER TABLE categories ADD COLUMN start_time TEXT');
    raw.execute("ALTER TABLE habits ADD COLUMN icon TEXT NOT NULL DEFAULT ''");
    raw.execute(
      "ALTER TABLE habits ADD COLUMN tile_size TEXT NOT NULL DEFAULT 'compact'",
    );
    raw.execute(
      "ALTER TABLE habits ADD COLUMN category_ids TEXT NOT NULL DEFAULT '[]'",
    );
    raw.execute(
      'ALTER TABLE categories ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 127',
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN sound TEXT NOT NULL DEFAULT 'chime'",
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN vibration TEXT NOT NULL DEFAULT 'pulse'",
    );
    raw.execute('''
      CREATE TABLE journal_entries (
        id TEXT PRIMARY KEY,
        day TEXT NOT NULL,
        entry_at INTEGER NOT NULL,
        body TEXT NOT NULL,
        mood TEXT,
        tags TEXT NOT NULL DEFAULT '[]',
        habit_id TEXT,
        category_id TEXT,
        prompt_text TEXT NOT NULL DEFAULT '',
        source_label TEXT NOT NULL DEFAULT '',
        updated_at INTEGER NOT NULL,
        deleted INTEGER NOT NULL,
        dirty INTEGER NOT NULL,
        known INTEGER NOT NULL DEFAULT 0
      )
    ''');
    raw.execute('''
      CREATE TABLE journal_prompts (
        id TEXT PRIMARY KEY,
        text TEXT NOT NULL,
        position INTEGER NOT NULL,
        updated_at INTEGER NOT NULL,
        deleted INTEGER NOT NULL,
        dirty INTEGER NOT NULL,
        known INTEGER NOT NULL DEFAULT 0
      )
    ''');
    raw.userVersion = 6;

    raw.execute(
      "INSERT INTO meta (key, value) VALUES ('cursor', '99'), ('database_id', 'db-v6')",
    );
    raw.execute(
      "INSERT INTO journal_entries (id, day, entry_at, body, updated_at, deleted, dirty, known) "
      "VALUES ('je-1', '2026-12-01', 1000, 'Dirty entry', 1000, 0, 1, 0)",
    );
    raw.close();

    // Open via LocalDb -> triggers _migrateTo7().
    final db = LocalDb.open(path);
    addTearDown(db.close);

    expect(db.meta('database_id'), 'db-v6');
    expect(db.meta('cursor'), isNull);
    expect(db.dirtyRows().journalEntries.map((e) => e.id), ['je-1']);
    expect(db.journalEntry('je-1')?.journalId, isNull);

    // Once the main journal arrives, entries with null journal_id appear in it.
    db.putJournal(
      const Journal(
        id: 'j-main',
        name: 'Journal',
        color: 'orange',
        isMain: true,
        updatedAt: 2000,
      ),
      dirty: false,
      known: true,
    );
    expect(
      db.journalEntriesForJournal('j-main', isMain: true).map((e) => e.id),
      ['je-1'],
    );
    expect(db.journalEntryCount('j-main', isMain: true), 1);
  });

  test('v7 -> v8 migration adds end_time, icon, title, clears cursor, and keeps rows, dirty flags, purchases, and Appearance settings', () {
    final dir = Directory.systemTemp.createTempSync('hp_local_db_v8_test_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final path = '${dir.path}/habits.db';

    // Build a real v7 SQLite file on disk (before Prompt 07 columns).
    final raw = sqlite3.open(path);
    raw.execute(LocalDb.version1Schema);
    for (final table in ['categories', 'habits', 'entries', 'day_notes']) {
      raw.execute(
        'ALTER TABLE $table ADD COLUMN known INTEGER NOT NULL DEFAULT 0',
      );
    }
    raw.execute('ALTER TABLE categories ADD COLUMN start_time TEXT');
    raw.execute("ALTER TABLE habits ADD COLUMN icon TEXT NOT NULL DEFAULT ''");
    raw.execute(
      "ALTER TABLE habits ADD COLUMN tile_size TEXT NOT NULL DEFAULT 'compact'",
    );
    raw.execute(
      "ALTER TABLE habits ADD COLUMN category_ids TEXT NOT NULL DEFAULT '[]'",
    );
    raw.execute(
      'ALTER TABLE categories ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 127',
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN sound TEXT NOT NULL DEFAULT 'chime'",
    );
    raw.execute(
      "ALTER TABLE categories ADD COLUMN vibration TEXT NOT NULL DEFAULT 'pulse'",
    );
    raw.execute('''
        CREATE TABLE journals (
          id TEXT PRIMARY KEY,
          name TEXT NOT NULL,
          color TEXT NOT NULL,
          is_main INTEGER NOT NULL DEFAULT 0,
          updated_at INTEGER NOT NULL,
          deleted INTEGER NOT NULL,
          dirty INTEGER NOT NULL,
          known INTEGER NOT NULL DEFAULT 0
        )
      ''');
    raw.execute('''
        CREATE TABLE journal_entries (
          id TEXT PRIMARY KEY,
          day TEXT NOT NULL,
          entry_at INTEGER NOT NULL,
          body TEXT NOT NULL,
          mood TEXT,
          tags TEXT NOT NULL DEFAULT '[]',
          habit_id TEXT,
          category_id TEXT,
          prompt_text TEXT NOT NULL DEFAULT '',
          source_label TEXT NOT NULL DEFAULT '',
          journal_id TEXT,
          updated_at INTEGER NOT NULL,
          deleted INTEGER NOT NULL,
          dirty INTEGER NOT NULL,
          known INTEGER NOT NULL DEFAULT 0
        )
      ''');
    raw.execute('''
        CREATE TABLE journal_prompts (
          id TEXT PRIMARY KEY,
          text TEXT NOT NULL,
          position INTEGER NOT NULL,
          updated_at INTEGER NOT NULL,
          deleted INTEGER NOT NULL,
          dirty INTEGER NOT NULL,
          known INTEGER NOT NULL DEFAULT 0
        )
      ''');
    raw.userVersion = 7;

    raw.execute('''
        INSERT INTO meta (key, value) VALUES
          ('cursor', '250'),
          ('database_id', 'db-v7'),
          ('pending_play_purchases', '[{"purchaseToken":"tok-pending"}]'),
          ('theme', 'dark'),
          ('celebrations', '0'),
          ('reduce_motion', '1'),
          ('haptics', '0')
      ''');
    raw.execute(
      "INSERT INTO categories (id, name, color, position, start_time, weekdays, sound, vibration, updated_at, deleted, dirty, known) "
      "VALUES ('c1', 'Morning', 'orange', 0, '06:30', 127, 'chime', 'pulse', 1000, 0, 1, 1)",
    );
    raw.execute(
      "INSERT INTO habits (id, name, description, kind, weight, schedule, color, position, start_date, updated_at, deleted, dirty, known) "
      "VALUES ('h1', 'Read', '', 'check', 2, '[{\"start\":\"2026-01-01\",\"weekdays\":127}]', 'blue', 0, '2026-01-01', 1000, 0, 1, 0)",
    );
    raw.execute(
      "INSERT INTO journals (id, name, color, is_main, updated_at, deleted, dirty, known) "
      "VALUES ('j1', 'Journal', 'orange', 1, 1000, 0, 0, 1)",
    );
    raw.execute(
      "INSERT INTO journal_entries (id, day, entry_at, body, journal_id, updated_at, deleted, dirty, known) "
      "VALUES ('je1', '2026-12-01', 1000, 'Before upgrade', 'j1', 1000, 0, 1, 0)",
    );
    raw.close();

    // Open via LocalDb -> triggers _migrateTo8().
    final db = LocalDb.open(path);
    addTearDown(db.close);

    // Cursor is cleared so existing phones pull web-added end_time/icon/title.
    expect(db.meta('cursor'), isNull);
    // database_id, pending purchases, and Appearance settings survive intact.
    expect(db.meta('database_id'), 'db-v7');
    expect(
      db.meta('pending_play_purchases'),
      '[{"purchaseToken":"tok-pending"}]',
    );
    expect(db.meta('theme'), 'dark');
    expect(db.meta('celebrations'), '0');
    expect(db.meta('reduce_motion'), '1');
    expect(db.meta('haptics'), '0');

    // Existing rows keep their dirty flags and receive clean v8 defaults.
    final cat = db.category('c1');
    expect(cat, isNotNull);
    expect(cat!.startTime, '06:30');
    expect(cat.endTime, isNull);
    expect(cat.icon, '');
    final entry = db.journalEntry('je1');
    expect(entry, isNotNull);
    expect(entry!.title, '');
    expect(entry.body, 'Before upgrade');

    final dirty = db.dirtyRows();
    expect(dirty.categories.map((c) => c.id), ['c1']);
    expect(dirty.habits.map((h) => h.id), ['h1']);
    expect(dirty.journalEntries.map((e) => e.id), ['je1']);

    // New v8 fields round-trip cleanly and blank properly on deletion.
    db.putCategory(
      cat.copyWith(endTime: '08:00', icon: 'sunrise', updatedAt: 2000),
      dirty: true,
    );
    final updatedCat = db.category('c1')!;
    expect(updatedCat.endTime, '08:00');
    expect(updatedCat.icon, 'sunrise');
    expect(updatedCat.toJson()['end_time'], '08:00');
    expect(updatedCat.toJson()['icon'], 'sunrise');

    // Clearing startTime clears orphan endTime automatically.
    final orphanCleared = updatedCat.copyWith(clearStartTime: true);
    expect(orphanCleared.startTime, isNull);
    expect(orphanCleared.endTime, isNull);

    final deletedCat = updatedCat.deletion(3000);
    expect(deletedCat.endTime, isNull);
    expect(deletedCat.icon, '');
    expect(deletedCat.deleted, isTrue);

    db.putJournalEntry(
      entry.copyWith(title: 'Morning reflections', updatedAt: 2000),
      dirty: true,
    );
    final updatedEntry = db.journalEntry('je1')!;
    expect(updatedEntry.title, 'Morning reflections');
    expect(updatedEntry.toJson()['title'], 'Morning reflections');

    final deletedEntry = updatedEntry.deletion(3000);
    expect(deletedEntry.title, '');
    expect(deletedEntry.body, '');
    expect(deletedEntry.deleted, isTrue);

    // Bulk deleteJournalEntries blanks title as well as body.
    db.deleteJournalEntries('j1');
    final wiped = db.journalEntry('je1')!;
    expect(wiped.deleted, isTrue);
    expect(wiped.title, '');
    expect(wiped.body, '');
  });
}
