import 'dart:convert';
import 'dart:math' show max;

import 'package:sqlite3/sqlite3.dart';

import '../core/models.dart';

/// Everything changed on the phone that the server has not confirmed yet.
class DirtyRows {
  const DirtyRows(
    this.categories,
    this.habits,
    this.entries,
    this.dayNotes, [
    this.known = const {},
    this.journalPrompts = const [],
    this.journalEntries = const [],
    this.journals = const [],
    this.groups = const [],
  ]);

  final List<HabitCategory> categories;

  /// Groups (from 4.1.0); they go up right after categories, before habits.
  final List<HabitGroup> groups;
  final List<Habit> habits;
  final List<Entry> entries;
  final List<DayNote> dayNotes;
  final List<Journal> journals;
  final List<JournalPrompt> journalPrompts;
  final List<JournalEntry> journalEntries;

  /// Keys ([categoryKey] and the like) of the rows the server has had
  /// before. They go up with `known: true`: if the server no longer has
  /// one, it was deleted and its deletion marker purged, and the server
  /// refuses it instead of creating it again.
  final Set<String> known;

  static String categoryKey(String id) => 'c:$id';
  static String groupKey(String id) => 'g:$id';
  static String habitKey(String id) => 'h:$id';
  static String entryKey(String habitId, String day) => 'e:$habitId:$day';
  static String dayNoteKey(String day) => 'n:$day';
  static String journalKey(String id) => 'j:$id';
  static String journalPromptKey(String id) => 'jp:$id';
  static String journalEntryKey(String id) => 'je:$id';

  Map<String, dynamic> _row(Map<String, dynamic> json, String key) =>
      known.contains(key) ? {...json, 'known': true} : json;

  int get count =>
      categories.length +
      groups.length +
      habits.length +
      entries.length +
      dayNotes.length +
      journals.length +
      journalPrompts.length +
      journalEntries.length;

  static const empty = DirtyRows([], [], [], []);

  Map<String, dynamic> toJson() => {
    'categories': [
      for (final c in categories) _row(c.toJson(), categoryKey(c.id)),
    ],
    'groups': [for (final g in groups) _row(g.toJson(), groupKey(g.id))],
    'habits': [for (final h in habits) _row(h.toJson(), habitKey(h.id))],
    'entries': [
      for (final e in entries) _row(e.toJson(), entryKey(e.habitId, e.day)),
    ],
    'day_notes': [
      for (final n in dayNotes) _row(n.toJson(), dayNoteKey(n.day)),
    ],
    'journals': [for (final j in journals) _row(j.toJson(), journalKey(j.id))],
    'journal_prompts': [
      for (final p in journalPrompts) _row(p.toJson(), journalPromptKey(p.id)),
    ],
    'journal_entries': [
      for (final j in journalEntries) _row(j.toJson(), journalEntryKey(j.id)),
    ],
  };

  /// These rows in uploads of at most [maxRows] rows and about [maxBytes] of
  /// JSON each (the server takes 500 rows per request). Categories go first,
  /// then groups, habits, entries, day notes, journals, journal prompts, and journal
  /// entries, so whatever a row refers to is sent in the same upload or an
  /// earlier one.
  List<DirtyRows> split({int maxRows = 500, int maxBytes = 512 * 1024}) {
    final batches = <DirtyRows>[];
    var c = <HabitCategory>[],
        g = <HabitGroup>[],
        h = <Habit>[],
        e = <Entry>[],
        n = <DayNote>[],
        j = <Journal>[],
        jp = <JournalPrompt>[],
        je = <JournalEntry>[];
    var rows = 0, bytes = 0;
    void close() {
      if (rows == 0) return;
      batches.add(DirtyRows(c, h, e, n, known, jp, je, j, g));
      c = [];
      g = [];
      h = [];
      e = [];
      n = [];
      j = [];
      jp = [];
      je = [];
      rows = bytes = 0;
    }

    void add(Map<String, dynamic> json, void Function() put) {
      final size = utf8.encode(jsonEncode(json)).length + 1;
      if (rows > 0 && (rows + 1 > maxRows || bytes + size > maxBytes)) close();
      put();
      rows++;
      bytes += size;
    }

    for (final row in categories) {
      add(row.toJson(), () => c.add(row));
    }
    for (final row in groups) {
      add(row.toJson(), () => g.add(row));
    }
    for (final row in habits) {
      add(row.toJson(), () => h.add(row));
    }
    for (final row in entries) {
      add(row.toJson(), () => e.add(row));
    }
    for (final row in dayNotes) {
      add(row.toJson(), () => n.add(row));
    }
    for (final row in journals) {
      add(row.toJson(), () => j.add(row));
    }
    for (final row in journalPrompts) {
      add(row.toJson(), () => jp.add(row));
    }
    for (final row in journalEntries) {
      add(row.toJson(), () => je.add(row));
    }
    close();
    return batches;
  }
}

/// The phone's own copy of the data, in a SQLite file. The app reads and
/// writes here first, which is what makes it work without a connection.
///
/// Every table mirrors the server's and adds two flags:
/// - `dirty`: 1 means "changed here, not yet uploaded".
/// - `known`: 1 means the server has had this record (it confirmed an upload
///   of it, or sent it); 0 means it never has (created here, not yet
///   confirmed); 2 means "had it, but the phone is starting fresh and the
///   server hasn't sent it again yet" (see [startFresh]).
class LocalDb {
  LocalDb._(Database raw) : _db = _CountingDb(raw) {
    _createSchema();
    _migrate();
  }

  /// Opens the phone's database file. Write-ahead logging with `NORMAL`
  /// syncing: a save appends to the log instead of rewriting pages and
  /// waiting for the storage twice, so a tick (written on the UI thread)
  /// costs far less on the slow storage of cheap phones. A crash of the app
  /// loses nothing; only a sudden power loss can drop the last moments of
  /// edits, and the database is never damaged (sqlite.org/wal.html).
  factory LocalDb.open(String path) {
    final raw = sqlite3.open(path);
    raw.select('PRAGMA journal_mode = WAL'); // answers with the new mode
    raw.execute('PRAGMA synchronous = NORMAL');
    return LocalDb._(raw);
  }
  factory LocalDb.inMemory() => LocalDb._(sqlite3.openInMemory());

  final _CountingDb _db;

  /// Goes up by one on every write that can change what the app shows
  /// (including writes made from outside [Repository], such as sync,
  /// restores and tests). [Repository] keeps its in-memory copies only while
  /// this number is unchanged. Sync's bookkeeping (the `meta` table, and the
  /// `dirty`/`known` flags in [markUploaded] and [startFresh]) doesn't
  /// count: nothing on screen depends on it, and counting it made every
  /// sync round, even an empty one, throw away and rebuild every figure.
  int get writeCount => _db.writes;

  /// Every write statement, bookkeeping included (for tests).
  int get allWrites => _db.writes + _db.bookkeeping;

  /// The tables as app versions before 1.3.0 made them (user version 1);
  /// [_migrate] brings them up to date.
  static const version1Schema = '''
      CREATE TABLE categories (
        id TEXT PRIMARY KEY, name TEXT NOT NULL, color TEXT NOT NULL,
        position INTEGER NOT NULL, updated_at INTEGER NOT NULL,
        deleted INTEGER NOT NULL, dirty INTEGER NOT NULL);
      CREATE TABLE habits (
        id TEXT PRIMARY KEY, category_id TEXT, name TEXT NOT NULL,
        description TEXT NOT NULL, kind TEXT NOT NULL, weight INTEGER NOT NULL,
        schedule TEXT NOT NULL, reminder_time TEXT, color TEXT NOT NULL,
        position INTEGER NOT NULL, start_date TEXT NOT NULL, archived_on TEXT,
        updated_at INTEGER NOT NULL, deleted INTEGER NOT NULL, dirty INTEGER NOT NULL);
      CREATE TABLE entries (
        habit_id TEXT NOT NULL, day TEXT NOT NULL, value INTEGER NOT NULL,
        note TEXT NOT NULL, updated_at INTEGER NOT NULL,
        deleted INTEGER NOT NULL, dirty INTEGER NOT NULL,
        PRIMARY KEY (habit_id, day));
      CREATE INDEX entries_by_day ON entries (day);
      CREATE TABLE day_notes (
        day TEXT PRIMARY KEY, note TEXT NOT NULL, updated_at INTEGER NOT NULL,
        deleted INTEGER NOT NULL, dirty INTEGER NOT NULL);
      CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
''';

  void _createSchema() {
    if (_db.userVersion >= 1) return;
    _db.execute(version1Schema);
    _db.userVersion = 1;
  }

  /// Brings the tables up to date, one version at a time.
  void _migrate() {
    _migrateTo2();
    _migrateTo3();
    _migrateTo4();
    _migrateTo5();
    _migrateTo6();
    _migrateTo7();
    _migrateTo8();
    _migrateTo9();
  }

  /// Version 9 (app 4.1.0): groups (`groups`, `habits.group_id`). Clears
  /// `meta.cursor` (keeping `database_id`, dirty rows and the rest of `meta`)
  /// so the first sync after upgrading downloads groups made on the web.
  void _migrateTo9() {
    if (_db.userVersion >= 9) return;
    transaction(() {
      _db.execute('''
        CREATE TABLE groups (
          id TEXT PRIMARY KEY,
          name TEXT NOT NULL,
          position INTEGER NOT NULL DEFAULT 0,
          updated_at INTEGER NOT NULL,
          deleted INTEGER NOT NULL,
          dirty INTEGER NOT NULL,
          known INTEGER NOT NULL DEFAULT 0
        )
      ''');
      _db.execute('ALTER TABLE habits ADD COLUMN group_id TEXT');
      _db.execute("DELETE FROM meta WHERE key = 'cursor'");
      _db.userVersion = 9;
    });
  }

  /// Version 8 (app 3.1.0): routine `end_time` & `icon`, journal entry `title`.
  /// Clears `meta.cursor` (keeping `database_id`, all dirty rows, the rest of
  /// `meta`, and Appearance settings intact) so phones
  /// upgrading from `< 8` pull any web-added `end_time`, `icon`, or `title`.
  void _migrateTo8() {
    if (_db.userVersion >= 8) return;
    transaction(() {
      _db.execute('ALTER TABLE categories ADD COLUMN end_time TEXT');
      _db.execute(
        "ALTER TABLE categories ADD COLUMN icon TEXT NOT NULL DEFAULT ''",
      );
      _db.execute(
        "ALTER TABLE journal_entries ADD COLUMN title TEXT NOT NULL DEFAULT ''",
      );
      _db.execute("DELETE FROM meta WHERE key = 'cursor'");
      _db.userVersion = 8;
    });
  }

  /// Version 7 (app 3.0.0): multiple journals + `journal_entries.journal_id`.
  /// Keeps dirty rows & `database_id`, and clears `meta.cursor` so the first
  /// sync after upgrading downloads the account's journals.
  void _migrateTo7() {
    if (_db.userVersion >= 7) return;
    transaction(() {
      _db.execute('''
        CREATE TABLE journals (
          id TEXT PRIMARY KEY,
          name TEXT NOT NULL,
          color TEXT NOT NULL DEFAULT 'orange',
          is_main INTEGER NOT NULL DEFAULT 0,
          position INTEGER NOT NULL DEFAULT 0,
          updated_at INTEGER NOT NULL,
          deleted INTEGER NOT NULL,
          dirty INTEGER NOT NULL,
          known INTEGER NOT NULL DEFAULT 0
        )
      ''');
      _db.execute('ALTER TABLE journal_entries ADD COLUMN journal_id TEXT');
      _db.execute(
        'CREATE INDEX journal_entries_by_journal ON journal_entries (journal_id, day, entry_at)',
      );
      _db.execute("DELETE FROM meta WHERE key = 'cursor'");
      _db.userVersion = 7;
    });
  }

  /// Version 6 (app 2.1.0): offline-first journal entries & custom prompts.
  /// Clears `meta.cursor` (keeping `database_id` and all dirty rows intact) so
  /// phones upgrading from 2.0.0 pull existing web/MCP journal rows on first sync.
  void _migrateTo6() {
    if (_db.userVersion >= 6) return;
    transaction(() {
      _db.execute('''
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
      _db.execute(
        'CREATE INDEX journal_entries_by_day ON journal_entries (day, entry_at)',
      );
      _db.execute(
        'CREATE INDEX journal_entries_by_habit ON journal_entries (habit_id)',
      );
      _db.execute('''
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
      _db.execute("DELETE FROM meta WHERE key = 'cursor'");
      _db.userVersion = 6;
    });
  }

  /// Version 5 (app 2.0.0): a routine's reminder days, sound and vibration.
  void _migrateTo5() {
    if (_db.userVersion >= 5) return;
    transaction(() {
      _db.execute(
        'ALTER TABLE categories ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 127',
      );
      _db.execute(
        "ALTER TABLE categories ADD COLUMN sound TEXT NOT NULL DEFAULT 'chime'",
      );
      _db.execute(
        "ALTER TABLE categories ADD COLUMN vibration TEXT NOT NULL DEFAULT 'pulse'",
      );
      _db.userVersion = 5;
    });
  }

  /// Version 4 (app 1.9.0): a habit's icon, Today tile size, and routine list.
  void _migrateTo4() {
    if (_db.userVersion >= 4) return;
    transaction(() {
      _db.execute(
        "ALTER TABLE habits ADD COLUMN icon TEXT NOT NULL DEFAULT ''",
      );
      _db.execute(
        "ALTER TABLE habits ADD COLUMN tile_size TEXT NOT NULL DEFAULT 'compact'",
      );
      _db.execute(
        "ALTER TABLE habits ADD COLUMN category_ids TEXT NOT NULL DEFAULT '[]'",
      );
      final rows = _db.select(
        'SELECT id, category_id FROM habits WHERE deleted = 0 AND category_id IS NOT NULL',
      );
      for (final row in rows) {
        _db.execute('UPDATE habits SET category_ids = ? WHERE id = ?', [
          jsonEncode([row['category_id'] as String]),
          row['id'] as String,
        ]);
      }
      _db.userVersion = 4;
    });
  }

  /// Version 3 (app 1.6.0): a collection's start time.
  void _migrateTo3() {
    if (_db.userVersion >= 3) return;
    transaction(() {
      _db.execute('ALTER TABLE categories ADD COLUMN start_time TEXT');
      _db.userVersion = 3;
    });
  }

  /// Version 2 (app 1.3.0): the `known` flag, and deleted rows lose their
  /// text, as they do on the server. A row waiting to upload may be new or
  /// an edit; it counts as new (known 0), so nothing made offline is lost.
  void _migrateTo2() {
    if (_db.userVersion >= 2) return;
    transaction(() {
      for (final table in const [
        'categories',
        'habits',
        'entries',
        'day_notes',
      ]) {
        _db.execute(
          'ALTER TABLE $table ADD COLUMN known INTEGER NOT NULL DEFAULT 0',
        );
        _db.execute('UPDATE $table SET known = 1 WHERE dirty = 0');
      }
      _db.execute(
        "UPDATE entries SET deleted = 1 WHERE habit_id IN "
        "(SELECT id FROM habits WHERE deleted = 1)",
      );
      _blankDeleted();
      _db.userVersion = 2;
    });
  }

  /// Deleted rows keep only their key and time (the models' `deletion`).
  void _blankDeleted() {
    _db.execute(
      "UPDATE categories SET name = '', color = 'gray', position = 0 "
      "WHERE deleted = 1",
    );
    _db.execute(
      "UPDATE habits SET name = '', description = '', category_id = NULL, "
      "weight = 2, reminder_time = NULL, color = 'blue', position = 0, "
      "archived_on = NULL, "
      "schedule = '[{\"start\":\"' || start_date || '\",\"weekdays\":127}]' "
      "WHERE deleted = 1",
    );
    _db.execute("UPDATE entries SET note = '', value = 0 WHERE deleted = 1");
    _db.execute("UPDATE day_notes SET note = '' WHERE deleted = 1");
  }

  /// Closes the file (tests; the app keeps it open while it runs).
  void close() => _db.close();

  /// Runs [body] so that either all of its writes happen or none do.
  T transaction<T>(T Function() body) {
    _db.executeBookkeeping('BEGIN');
    try {
      final result = body();
      _db.executeBookkeeping('COMMIT');
      return result;
    } catch (_) {
      _db.executeBookkeeping('ROLLBACK');
      rethrow;
    }
  }

  /// Removes all data, e.g. when signing out.
  void wipe() => transaction(() {
    for (final table in [
      'categories',
      'groups',
      'habits',
      'entries',
      'day_notes',
      'journals',
      'journal_prompts',
      'journal_entries',
      'meta',
    ]) {
      _db.execute('DELETE FROM $table');
    }
  });

  // ---------------------------------------------------------------- settings

  static const planMetaKey = 'plan';

  String? meta(String key) {
    final rows = _db.select('SELECT value FROM meta WHERE key = ?', [key]);
    return rows.isEmpty ? null : rows.first['value'] as String;
  }

  void setMeta(String key, String? value) {
    if (value == null) {
      _db.executeBookkeeping('DELETE FROM meta WHERE key = ?', [key]);
    } else {
      _db.executeBookkeeping(
        'INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)',
        [key, value],
      );
    }
  }

  // ---------------------------------------------------------------- reading

  static HabitCategory _category(Row r) {
    final start = r['start_time'] as String?;
    return HabitCategory(
      id: r['id'] as String,
      name: r['name'] as String,
      color: r['color'] as String,
      position: r['position'] as int,
      startTime: start,
      endTime: start == null ? null : r['end_time'] as String?,
      icon: normalizeRoutineIcon(r['icon'] as String?),
      weekdays: normalizeRoutineWeekdays(r['weekdays'] as int?),
      sound: normalizeRoutineSound(r['sound'] as String?),
      vibration: normalizeRoutineVibration(r['vibration'] as String?),
      updatedAt: r['updated_at'] as int,
      deleted: r['deleted'] == 1,
    );
  }

  static Habit _habit(Row r) {
    final rawIds = (jsonDecode(r['category_ids'] as String) as List)
        .whereType<String>()
        .toList();
    final ids = normalizeCategoryIds(rawIds, r['category_id'] as String?);
    return Habit(
      id: r['id'] as String,
      categoryId: ids.isEmpty ? null : ids.first,
      categoryIds: ids,
      groupId: r['group_id'] as String?,
      name: r['name'] as String,
      description: r['description'] as String,
      kind: HabitKind.parse(r['kind'] as String),
      weight: r['weight'] as int,
      schedule: [
        for (final s in jsonDecode(r['schedule'] as String) as List)
          Segment.fromJson(s as Map<String, dynamic>),
      ],
      reminderTime: r['reminder_time'] as String?,
      color: r['color'] as String,
      icon: r['icon'] as String,
      tileSize: normalizeTileSize(r['tile_size'] as String),
      position: r['position'] as int,
      startDate: r['start_date'] as String,
      archivedOn: r['archived_on'] as String?,
      updatedAt: r['updated_at'] as int,
      deleted: r['deleted'] == 1,
    );
  }

  static HabitGroup _group(Row r) => HabitGroup(
    id: r['id'] as String,
    name: r['name'] as String,
    position: r['position'] as int,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  static Entry _entry(Row r) => Entry(
    habitId: r['habit_id'] as String,
    day: r['day'] as String,
    value: r['value'] as int,
    note: r['note'] as String,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  static DayNote _dayNote(Row r) => DayNote(
    day: r['day'] as String,
    note: r['note'] as String,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  static Journal _journal(Row r) => Journal(
    id: r['id'] as String,
    name: r['name'] as String,
    color: r['color'] as String? ?? 'orange',
    isMain: r['is_main'] == 1,
    position: r['position'] as int,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  static JournalEntry _journalEntry(Row r) => JournalEntry(
    id: r['id'] as String,
    day: r['day'] as String,
    entryAt: r['entry_at'] as int,
    title: r['title'] as String? ?? '',
    body: r['body'] as String,
    journalId: r['journal_id'] as String?,
    mood: JournalMood.parse(r['mood'] as String?),
    tags: normalizeJournalTags(
      (jsonDecode(r['tags'] as String) as List).whereType<String>(),
    ),
    habitId: r['habit_id'] as String?,
    categoryId: r['category_id'] as String?,
    promptText: r['prompt_text'] as String,
    sourceLabel: r['source_label'] as String,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  static JournalPrompt _journalPrompt(Row r) => JournalPrompt(
    id: r['id'] as String,
    text: r['text'] as String,
    position: r['position'] as int,
    updatedAt: r['updated_at'] as int,
    deleted: r['deleted'] == 1,
  );

  /// Categories that are not deleted, in display order.
  List<HabitCategory> categories() => _db
      .select(
        'SELECT * FROM categories WHERE deleted = 0 ORDER BY position, name',
      )
      .map(_category)
      .toList();

  /// Groups that are not deleted, in the person's order.
  List<HabitGroup> groups() => _db
      .select('SELECT * FROM groups WHERE deleted = 0 ORDER BY position, name, id')
      .map(_group)
      .toList();

  /// The stored group even if it is marked deleted, or null if there is none.
  HabitGroup? group(String id) {
    final rows = _db.select('SELECT * FROM groups WHERE id = ?', [id]);
    return rows.isEmpty ? null : _group(rows.first);
  }

  /// Every group row, deletions included (the stored-rows ceiling).
  int totalGroupRows() =>
      _db.select('SELECT COUNT(*) AS n FROM groups').first['n'] as int;

  /// Habits that are not deleted (archived ones included), in display order.
  List<Habit> habits() => _db
      .select('SELECT * FROM habits WHERE deleted = 0 ORDER BY position, name')
      .map(_habit)
      .toList();

  /// The stored row even if it is marked deleted, or null if there is none.
  HabitCategory? category(String id) {
    final rows = _db.select('SELECT * FROM categories WHERE id = ?', [id]);
    return rows.isEmpty ? null : _category(rows.first);
  }

  Habit? habit(String id) {
    final rows = _db.select('SELECT * FROM habits WHERE id = ?', [id]);
    return rows.isEmpty ? null : _habit(rows.first);
  }

  Entry? entry(String habitId, String day) {
    final rows = _db.select(
      'SELECT * FROM entries WHERE habit_id = ? AND day = ?',
      [habitId, day],
    );
    return rows.isEmpty ? null : _entry(rows.first);
  }

  DayNote? dayNote(String day) {
    final rows = _db.select('SELECT * FROM day_notes WHERE day = ?', [day]);
    return rows.isEmpty ? null : _dayNote(rows.first);
  }

  List<Journal> journals() => _db
      .select(
        'SELECT * FROM journals WHERE deleted = 0 '
        'ORDER BY is_main DESC, position, name, id',
      )
      .map(_journal)
      .toList();

  Journal? journal(String id) {
    final rows = _db.select('SELECT * FROM journals WHERE id = ?', [id]);
    return rows.isEmpty ? null : _journal(rows.first);
  }

  Journal? mainJournal() {
    final rows = _db.select(
      'SELECT * FROM journals WHERE deleted = 0 AND is_main = 1 LIMIT 1',
    );
    return rows.isEmpty ? null : _journal(rows.first);
  }

  int totalJournalRows() =>
      _db.select('SELECT COUNT(*) AS n FROM journals').first['n'] as int;

  List<JournalEntry> journalEntries() => _db
      .select(
        'SELECT * FROM journal_entries WHERE deleted = 0 '
        'ORDER BY day DESC, entry_at DESC, id DESC',
      )
      .map(_journalEntry)
      .toList();

  List<JournalEntry> journalEntriesForJournal(
    String journalId, {
    bool isMain = false,
  }) => _db
      .select(
        isMain
            ? 'SELECT * FROM journal_entries WHERE deleted = 0 AND '
                  '(journal_id = ? OR journal_id IS NULL) '
                  'ORDER BY day DESC, entry_at DESC, id DESC'
            : 'SELECT * FROM journal_entries WHERE deleted = 0 AND '
                  'journal_id = ? '
                  'ORDER BY day DESC, entry_at DESC, id DESC',
        [journalId],
      )
      .map(_journalEntry)
      .toList();

  int journalEntryCount(String journalId, {bool isMain = false}) =>
      _db.select(
            isMain
                ? 'SELECT COUNT(*) AS n FROM journal_entries WHERE deleted = 0 '
                      'AND (journal_id = ? OR journal_id IS NULL)'
                : 'SELECT COUNT(*) AS n FROM journal_entries WHERE deleted = 0 '
                      'AND journal_id = ?',
            [journalId],
          ).first['n']
          as int;

  JournalEntry? journalEntry(String id) {
    final rows = _db.select('SELECT * FROM journal_entries WHERE id = ?', [id]);
    return rows.isEmpty ? null : _journalEntry(rows.first);
  }

  List<JournalEntry> journalEntriesForHabit(String habitId) => _db
      .select(
        'SELECT * FROM journal_entries WHERE habit_id = ? AND deleted = 0 '
        'ORDER BY day DESC, entry_at DESC, id DESC',
        [habitId],
      )
      .map(_journalEntry)
      .toList();

  List<JournalEntry> journalEntriesForCategory(String categoryId) => _db
      .select(
        'SELECT * FROM journal_entries WHERE category_id = ? AND deleted = 0 '
        'ORDER BY day DESC, entry_at DESC, id DESC',
        [categoryId],
      )
      .map(_journalEntry)
      .toList();

  List<JournalEntry> journalEntriesOn(String day) => _db
      .select(
        'SELECT * FROM journal_entries WHERE day = ? AND deleted = 0 '
        'ORDER BY entry_at DESC, id DESC',
        [day],
      )
      .map(_journalEntry)
      .toList();

  List<JournalPrompt> journalPrompts() => _db
      .select(
        'SELECT * FROM journal_prompts WHERE deleted = 0 '
        'ORDER BY position, text, id',
      )
      .map(_journalPrompt)
      .toList();

  JournalPrompt? journalPrompt(String id) {
    final rows = _db.select('SELECT * FROM journal_prompts WHERE id = ?', [id]);
    return rows.isEmpty ? null : _journalPrompt(rows.first);
  }

  /// What was logged on [day], by habit id.
  Map<String, Entry> entriesOn(String day) => {
    for (final row in _db.select(
      'SELECT * FROM entries WHERE day = ? AND deleted = 0',
      [day],
    ))
      row['habit_id'] as String: _entry(row),
  };

  /// Everything logged for one habit, newest first.
  List<Entry> entriesFor(String habitId) => _db
      .select(
        'SELECT * FROM entries WHERE habit_id = ? AND deleted = 0 '
        'ORDER BY day DESC',
        [habitId],
      )
      .map(_entry)
      .toList();

  /// Logged values as habit id -> day -> value, optionally limited to a range.
  Map<String, Map<String, int>> values({String? from, String? to}) {
    final result = <String, Map<String, int>>{};
    final rows = _db.select(
      'SELECT habit_id, day, value FROM entries WHERE deleted = 0 '
      'AND (?1 IS NULL OR day >= ?1) AND (?2 IS NULL OR day <= ?2)',
      [from, to],
    );
    for (final row in rows) {
      (result[row['habit_id'] as String] ??= {})[row['day'] as String] =
          row['value'] as int;
    }
    return result;
  }

  // ---------------------------------------------------------------- writing

  /// Insert or replace a row. `known` stays as it was, unless [known] says
  /// the server has the record (it sent it, or confirmed it).
  static String _put(String table, List<String> columns, String key) {
    final values = List.filled(columns.length + 2, '?').join(', ');
    final keys = key.split(', ');
    final updates = [
      for (final c in [...columns, 'dirty'])
        if (!keys.contains(c)) '$c = excluded.$c',
    ].join(', ');
    // A row the same as the stored one is left alone, so writing it changes
    // nothing (`changes()` is 0): the server sends a phone's own upload back
    // in the same reply, and that copy must not count as a change.
    final differs = [
      for (final c in [...columns, 'dirty'])
        if (!keys.contains(c)) '$table.$c IS NOT excluded.$c',
      '(excluded.known = 1 AND $table.known IS NOT 1)',
    ].join(' OR ');
    return 'INSERT INTO $table (${columns.join(', ')}, dirty, known) '
        'VALUES ($values) ON CONFLICT ($key) DO UPDATE SET $updates, '
        'known = CASE WHEN excluded.known = 1 THEN 1 ELSE $table.known END '
        'WHERE $differs';
  }

  static final _putCategory = _put('categories', [
    'id', 'name', 'color', 'position', 'start_time', 'end_time', 'icon',
    'weekdays', 'sound', 'vibration', 'updated_at', 'deleted', //
  ], 'id');
  static final _putGroup = _put('groups', [
    'id', 'name', 'position', 'updated_at', 'deleted', //
  ], 'id');
  static final _putHabit = _put('habits', [
    'id', 'category_id', 'category_ids', 'group_id', 'name', 'description',
    'kind', 'weight', 'schedule', 'reminder_time', 'color', 'icon',
    'tile_size', 'position', 'start_date', 'archived_on', 'updated_at',
    'deleted', //
  ], 'id');
  static final _putEntry = _put('entries', [
    'habit_id', 'day', 'value', 'note', 'updated_at', 'deleted', //
  ], 'habit_id, day');
  static final _putDayNote = _put('day_notes', [
    'day', 'note', 'updated_at', 'deleted', //
  ], 'day');
  static final _putJournal = _put('journals', [
    'id', 'name', 'color', 'is_main', 'position', 'updated_at', 'deleted', //
  ], 'id');
  static final _putJournalEntry = _put('journal_entries', [
    'id', 'day', 'entry_at', 'title', 'body', 'journal_id', 'mood', 'tags',
    'habit_id', 'category_id', 'prompt_text', 'source_label', 'updated_at',
    'deleted', //
  ], 'id');
  static final _putJournalPrompt = _put('journal_prompts', [
    'id', 'text', 'position', 'updated_at', 'deleted', //
  ], 'id');

  void putCategory(
    HabitCategory c, {
    required bool dirty,
    bool known = false,
  }) => _db.executeUpsert(_putCategory, [
    c.id,
    c.name,
    c.color,
    c.position,
    c.deleted ? null : c.startTime,
    c.deleted || c.startTime == null ? null : c.endTime,
    c.deleted ? '' : normalizeRoutineIcon(c.icon),
    c.deleted ? defaultRoutineWeekdays : normalizeRoutineWeekdays(c.weekdays),
    c.deleted ? defaultRoutineSound : normalizeRoutineSound(c.sound),
    c.deleted
        ? defaultRoutineVibration
        : normalizeRoutineVibration(c.vibration),
    c.updatedAt,
    c.deleted ? 1 : 0,
    dirty ? 1 : 0,
    known ? 1 : 0,
  ]);

  void putGroup(HabitGroup g, {required bool dirty, bool known = false}) =>
      _db.executeUpsert(_putGroup, [
        g.id,
        g.deleted ? '' : g.name,
        g.deleted ? 0 : g.position,
        g.updatedAt,
        g.deleted ? 1 : 0,
        dirty ? 1 : 0,
        known ? 1 : 0,
      ]);

  void putHabit(Habit h, {required bool dirty, bool known = false}) {
    final ids = h.deleted ? const <String>[] : h.effectiveCategoryIds;
    _db.executeUpsert(_putHabit, [
      h.id,
      ids.isEmpty ? null : ids.first,
      jsonEncode(ids),
      h.deleted ? null : h.groupId,
      h.name,
      h.description,
      h.kind.name,
      h.weight,
      jsonEncode([for (final s in h.schedule) s.toJson()]),
      h.reminderTime,
      h.color,
      h.deleted ? '' : h.icon,
      h.deleted ? 'compact' : normalizeTileSize(h.tileSize),
      h.position,
      h.startDate,
      h.archivedOn,
      h.updatedAt,
      h.deleted ? 1 : 0,
      dirty ? 1 : 0,
      known ? 1 : 0,
    ]);
  }

  void putEntry(Entry e, {required bool dirty, bool known = false}) =>
      _db.executeUpsert(_putEntry, [
        e.habitId,
        e.day,
        e.value,
        e.note,
        e.updatedAt,
        e.deleted ? 1 : 0,
        dirty ? 1 : 0,
        known ? 1 : 0,
      ]);

  void putDayNote(DayNote n, {required bool dirty, bool known = false}) =>
      _db.executeUpsert(_putDayNote, [
        n.day,
        n.note,
        n.updatedAt,
        n.deleted ? 1 : 0,
        dirty ? 1 : 0,
        known ? 1 : 0,
      ]);

  void putJournal(Journal j, {required bool dirty, bool known = false}) =>
      _db.executeUpsert(_putJournal, [
        j.id,
        j.deleted ? '' : j.name,
        j.deleted ? 'orange' : j.color,
        j.deleted ? 0 : (j.isMain ? 1 : 0),
        j.deleted ? 0 : j.position,
        j.updatedAt,
        j.deleted ? 1 : 0,
        dirty ? 1 : 0,
        known ? 1 : 0,
      ]);

  void putJournalEntry(
    JournalEntry e, {
    required bool dirty,
    bool known = false,
  }) => _db.executeUpsert(_putJournalEntry, [
    e.id,
    e.day,
    e.entryAt,
    e.deleted ? '' : e.title,
    e.deleted ? '' : e.body,
    e.deleted ? null : e.journalId,
    e.deleted ? null : e.mood?.name,
    e.deleted ? '[]' : jsonEncode(e.tags),
    e.deleted ? null : e.habitId,
    e.deleted ? null : e.categoryId,
    e.deleted ? '' : e.promptText,
    e.deleted ? '' : e.sourceLabel,
    e.updatedAt,
    e.deleted ? 1 : 0,
    dirty ? 1 : 0,
    known ? 1 : 0,
  ]);

  void deleteJournalEntries(String journalId) => _db.execute(
    "UPDATE journal_entries SET deleted = 1, title = '', body = '', "
    "mood = NULL, tags = '[]', habit_id = NULL, category_id = NULL, "
    "prompt_text = '', source_label = '', journal_id = NULL, dirty = 0 "
    'WHERE journal_id = ?',
    [journalId],
  );

  void putJournalPrompt(
    JournalPrompt p, {
    required bool dirty,
    bool known = false,
  }) => _db.executeUpsert(_putJournalPrompt, [
    p.id,
    p.deleted ? '' : p.text,
    p.deleted ? 0 : p.position,
    p.updatedAt,
    p.deleted ? 1 : 0,
    dirty ? 1 : 0,
    known ? 1 : 0,
  ]);

  /// The log of a habit deleted here goes with it, as on the server (which
  /// sends the same deletions back; they replace these).
  void deleteLog(String habitId) => _db.execute(
    "UPDATE entries SET deleted = 1, note = '', value = 0 WHERE habit_id = ?",
    [habitId],
  );

  // ---------------------------------------------------------------- sync

  DirtyRows dirtyRows() {
    final known = <String>{};
    for (final row in _db.select(
      "SELECT 'c:' || id AS k FROM categories WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'g:' || id FROM groups WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'h:' || id FROM habits WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'e:' || habit_id || ':' || day FROM entries "
      "WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'n:' || day FROM day_notes WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'j:' || id FROM journals WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'jp:' || id FROM journal_prompts WHERE dirty = 1 AND known > 0 "
      "UNION ALL SELECT 'je:' || id FROM journal_entries WHERE dirty = 1 AND known > 0",
    )) {
      known.add(row['k'] as String);
    }
    return DirtyRows(
      _db
          .select('SELECT * FROM categories WHERE dirty = 1')
          .map(_category)
          .toList(),
      _db.select('SELECT * FROM habits WHERE dirty = 1').map(_habit).toList(),
      _db.select('SELECT * FROM entries WHERE dirty = 1').map(_entry).toList(),
      _db
          .select('SELECT * FROM day_notes WHERE dirty = 1')
          .map(_dayNote)
          .toList(),
      known,
      _db
          .select('SELECT * FROM journal_prompts WHERE dirty = 1')
          .map(_journalPrompt)
          .toList(),
      _db
          .select('SELECT * FROM journal_entries WHERE dirty = 1')
          .map(_journalEntry)
          .toList(),
      _db
          .select('SELECT * FROM journals WHERE dirty = 1')
          .map(_journal)
          .toList(),
      _db.select('SELECT * FROM groups WHERE dirty = 1').map(_group).toList(),
    );
  }

  int dirtyCount() {
    var count = 0;
    for (final table in _synced) {
      count +=
          _db
                  .select('SELECT COUNT(*) AS n FROM $table WHERE dirty = 1')
                  .first['n']
              as int;
    }
    return count;
  }

  /// The server has confirmed [sent], so it has those records now. Rows
  /// edited again since they were sent (their timestamp moved on) stay
  /// marked for the next upload.
  void markUploaded(DirtyRows sent) {
    for (final c in sent.categories) {
      _db.executeBookkeeping(
        'UPDATE categories SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [c.id, c.updatedAt],
      );
    }
    for (final g in sent.groups) {
      _db.executeBookkeeping(
        'UPDATE groups SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [g.id, g.updatedAt],
      );
    }
    for (final h in sent.habits) {
      _db.executeBookkeeping(
        'UPDATE habits SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [h.id, h.updatedAt],
      );
    }
    for (final e in sent.entries) {
      _db.executeBookkeeping(
        'UPDATE entries SET dirty = 0, known = 1 WHERE habit_id = ? AND day = ? AND updated_at = ?',
        [e.habitId, e.day, e.updatedAt],
      );
    }
    for (final n in sent.dayNotes) {
      _db.executeBookkeeping(
        'UPDATE day_notes SET dirty = 0, known = 1 WHERE day = ? AND updated_at = ?',
        [n.day, n.updatedAt],
      );
    }
    for (final j in sent.journals) {
      _db.executeBookkeeping(
        'UPDATE journals SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [j.id, j.updatedAt],
      );
    }
    for (final p in sent.journalPrompts) {
      _db.executeBookkeeping(
        'UPDATE journal_prompts SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [p.id, p.updatedAt],
      );
    }
    for (final j in sent.journalEntries) {
      _db.executeBookkeeping(
        'UPDATE journal_entries SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?',
        [j.id, j.updatedAt],
      );
    }
  }

  /// Whether the stored row is still the version that was sent (it wasn't
  /// changed again here since).
  bool _stillAsSent(String table, String where, List<Object?> key, int sentAt) {
    final rows = _db.select('SELECT updated_at FROM $table WHERE $where', key);
    return rows.isNotEmpty && rows.first['updated_at'] == sentAt;
  }

  // The server refused a row this phone sent (it breaks one of the server's
  // rules). The phone stops sending it: it takes the server's version, or
  // removes the row when the server has none. A row changed again here since
  // it was sent is left alone; that newer change goes up next time.

  void settleRejectedCategory(HabitCategory sent, HabitCategory? server) {
    if (!_stillAsSent('categories', 'id = ?', [sent.id], sent.updatedAt)) {
      return;
    }
    server == null
        ? _db.execute('DELETE FROM categories WHERE id = ?', [sent.id])
        : putCategory(server, dirty: false, known: true);
  }

  void settleRejectedGroup(HabitGroup sent, HabitGroup? server) {
    if (!_stillAsSent('groups', 'id = ?', [sent.id], sent.updatedAt)) return;
    server == null
        ? _db.execute('DELETE FROM groups WHERE id = ?', [sent.id])
        : putGroup(server, dirty: false, known: true);
  }

  void settleRejectedHabit(Habit sent, Habit? server) {
    if (!_stillAsSent('habits', 'id = ?', [sent.id], sent.updatedAt)) return;
    server == null
        ? _db.execute('DELETE FROM habits WHERE id = ?', [sent.id])
        : putHabit(server, dirty: false, known: true);
  }

  void settleRejectedEntry(Entry sent, Entry? server) {
    final key = [sent.habitId, sent.day];
    if (!_stillAsSent(
      'entries',
      'habit_id = ? AND day = ?',
      key,
      sent.updatedAt,
    )) {
      return;
    }
    server == null
        ? _db.execute('DELETE FROM entries WHERE habit_id = ? AND day = ?', key)
        : putEntry(server, dirty: false, known: true);
  }

  void settleRejectedDayNote(DayNote sent, DayNote? server) {
    if (!_stillAsSent('day_notes', 'day = ?', [sent.day], sent.updatedAt)) {
      return;
    }
    server == null
        ? _db.execute('DELETE FROM day_notes WHERE day = ?', [sent.day])
        : putDayNote(server, dirty: false, known: true);
  }

  void settleRejectedJournal(Journal sent, Journal? server) {
    if (!_stillAsSent('journals', 'id = ?', [sent.id], sent.updatedAt)) return;
    server == null
        ? _db.execute('DELETE FROM journals WHERE id = ?', [sent.id])
        : putJournal(server, dirty: false, known: true);
  }

  void settleRejectedJournalPrompt(JournalPrompt sent, JournalPrompt? server) {
    if (!_stillAsSent('journal_prompts', 'id = ?', [sent.id], sent.updatedAt)) {
      return;
    }
    server == null
        ? _db.execute('DELETE FROM journal_prompts WHERE id = ?', [sent.id])
        : putJournalPrompt(server, dirty: false, known: true);
  }

  void settleRejectedJournalEntry(JournalEntry sent, JournalEntry? server) {
    if (!_stillAsSent('journal_entries', 'id = ?', [sent.id], sent.updatedAt)) {
      return;
    }
    server == null
        ? _db.execute('DELETE FROM journal_entries WHERE id = ?', [sent.id])
        : putJournalEntry(server, dirty: false, known: true);
  }

  static const _synced = [
    'categories',
    'groups',
    'habits',
    'entries',
    'day_notes',
    'journals',
    'journal_prompts',
    'journal_entries',
  ];

  /// After the server was restored to its latest moment: send everything
  /// this phone holds again, so changes the restore lost come back.
  void resendEverything() {
    for (final table in _synced) {
      // The restored database may lack some of them: they go up as new.
      _db.execute('UPDATE $table SET dirty = 1, known = 0');
    }
  }

  /// After the server was restored to an earlier time on purpose: forget
  /// what the server had confirmed (the restore undid some of it) and keep
  /// only the changes never sent. Everything else downloads again.
  void dropConfirmed() {
    for (final table in _synced) {
      _db.execute('DELETE FROM $table WHERE dirty = 0');
      _db.execute('UPDATE $table SET known = 0');
    }
  }

  /// The server removed deletion markers this phone hadn't seen yet, so it
  /// may hold things deleted elsewhere. Every row the server had confirmed
  /// becomes "unconfirmed" (known 2) and stays visible; the download from
  /// the start marks each one that comes back. [finishFresh] then removes
  /// the rest. Changes waiting to upload are kept: those the server had go
  /// up as known, so one deleted meanwhile is refused, not brought back.
  void startFresh() {
    for (final table in _synced) {
      _db.executeBookkeeping('UPDATE $table SET known = 2 WHERE dirty = 0');
    }
  }

  /// After the last page of a fresh start: removes what the server no longer
  /// has. Returns how many rows went.
  int finishFresh() {
    var removed = 0;
    for (final table in _synced) {
      _db.execute('DELETE FROM $table WHERE known = 2 AND dirty = 0');
      removed += _db.updatedRows;
    }
    return removed;
  }

  // ---------------------------------------------------------------- guest

  /// Every habit's log, oldest day first (the backup file; deletions left out).
  List<Entry> allEntries() => _db
      .select('SELECT * FROM entries WHERE deleted = 0 ORDER BY day, habit_id')
      .map(_entry)
      .toList();

  /// Every day note, oldest first (the backup file; deletions left out).
  List<DayNote> allDayNotes() => _db
      .select('SELECT * FROM day_notes WHERE deleted = 0 ORDER BY day')
      .map(_dayNote)
      .toList();

  /// Before a guest's data moves into a brand-new account (DECISIONS.md T8),
  /// inside the caller's transaction: deletion markers go (a new account has
  /// nothing to delete), every row waits to upload as new, the phone forgets
  /// any sync position, and the main journal is stamped [now] so its name and
  /// colour on this phone win over the copy the server made at sign-up.
  void prepareGuestMove(int now) {
    for (final table in _synced) {
      _db.execute('DELETE FROM $table WHERE deleted = 1');
      _db.execute('UPDATE $table SET dirty = 1, known = 0');
    }
    _db.execute(
      'UPDATE journals SET updated_at = MAX(updated_at + 1, ?) '
      'WHERE is_main = 1',
      [now],
    );
    for (final key in const ['cursor', 'database_id', 'fresh_start']) {
      setMeta(key, null);
    }
  }

  /// After the first download into an account that a guest's data moved
  /// into, inside the caller's transaction: when the account's main journal
  /// (one the server sent) isn't the phone's own (the id was already taken),
  /// the phone's entries move into the account's main journal, waiting to
  /// upload, and the phone's own main journal goes. Returns how many entries
  /// moved.
  int adoptAccountMainJournal(int now) {
    final account = _db.select(
      'SELECT id FROM journals WHERE is_main = 1 AND deleted = 0 AND known = 1 '
      'ORDER BY id LIMIT 1',
    );
    if (account.isEmpty) return 0;
    final accountId = account.first['id'] as String;
    final own = [
      for (final row in _db.select(
        'SELECT id FROM journals WHERE is_main = 1 AND deleted = 0 '
        'AND known = 0 AND id <> ?',
        [accountId],
      ))
        row['id'] as String,
    ];
    if (own.isEmpty) return 0;
    final marks = List.filled(own.length, '?').join(', ');
    _db.execute(
      'UPDATE journal_entries SET journal_id = ?, dirty = 1, '
      'updated_at = MAX(updated_at + 1, ?) '
      'WHERE deleted = 0 AND (journal_id IS NULL OR journal_id IN ($marks))',
      [accountId, now, ...own],
    );
    final moved = _db.updatedRows;
    _db.execute('DELETE FROM journals WHERE id IN ($marks)', own);
    return moved;
  }

  /// Replaces every record on this phone with [categories] and the rest
  /// (a restored backup file), in one transaction: either all of it is
  /// stored or nothing changes. The rows wait to upload as new, should the
  /// phone later move its data into an account. Settings (`meta`) stay.
  void replaceAllData({
    required List<HabitCategory> categories,
    required List<Habit> habits,
    required List<Entry> entries,
    required List<DayNote> dayNotes,
    required List<Journal> journals,
    required List<JournalEntry> journalEntries,
    required List<JournalPrompt> journalPrompts,
    List<HabitGroup> groups = const [],
  }) => transaction(() {
    for (final table in _synced) {
      _db.execute('DELETE FROM $table');
    }
    for (final c in categories) {
      putCategory(c, dirty: true);
    }
    for (final g in groups) {
      putGroup(g, dirty: true);
    }
    for (final h in habits) {
      putHabit(h, dirty: true);
    }
    for (final e in entries) {
      putEntry(e, dirty: true);
    }
    for (final n in dayNotes) {
      putDayNote(n, dirty: true);
    }
    for (final j in journals) {
      putJournal(j, dirty: true);
    }
    for (final j in journalEntries) {
      putJournalEntry(j, dirty: true);
    }
    for (final p in journalPrompts) {
      putJournalPrompt(p, dirty: true);
    }
    for (final key in const ['cursor', 'database_id', 'fresh_start']) {
      setMeta(key, null);
    }
  });

  /// Whether a row that arrived from the server should replace the local one:
  /// yes unless the phone holds a newer change that is still waiting to upload.
  bool _acceptsRemote(
    String table,
    String where,
    List<Object?> key,
    int remoteUpdatedAt,
  ) {
    final rows = _db.select(
      'SELECT updated_at, dirty FROM $table WHERE $where',
      key,
    );
    if (rows.isEmpty) return true;
    return rows.first['dirty'] == 0 ||
        remoteUpdatedAt >= (rows.first['updated_at'] as int);
  }

  void applyRemoteCategory(HabitCategory c) {
    if (_acceptsRemote('categories', 'id = ?', [c.id], c.updatedAt)) {
      putCategory(c, dirty: false, known: true);
    }
  }

  void applyRemoteGroup(HabitGroup g) {
    if (_acceptsRemote('groups', 'id = ?', [g.id], g.updatedAt)) {
      putGroup(g, dirty: false, known: true);
    }
  }

  /// After the first download into an account that a guest's data moved
  /// into, inside the caller's transaction: each of the phone's own groups
  /// (never on the server) whose name an account group already has, capitals
  /// ignored, becomes that group (G27). Its habits move there, waiting to
  /// upload, and the phone's copy goes. Returns how many groups were joined.
  int joinSameNamedGroups(int now) {
    String fold(String name) => name.trim().toLowerCase();
    final account = <String, String>{};
    for (final row in _db.select(
      'SELECT id, name FROM groups WHERE deleted = 0 AND known = 1 '
      'ORDER BY position, name, id',
    )) {
      account.putIfAbsent(fold(row['name'] as String), () => row['id'] as String);
    }
    var joined = 0;
    for (final row in _db.select(
      'SELECT id, name FROM groups WHERE deleted = 0 AND known = 0',
    )) {
      final target = account[fold(row['name'] as String)];
      if (target == null) continue;
      final own = row['id'] as String;
      _db.execute(
        'UPDATE habits SET group_id = ?, dirty = 1, '
        'updated_at = MAX(updated_at + 1, ?) WHERE group_id = ?',
        [target, now, own],
      );
      _db.execute('DELETE FROM groups WHERE id = ?', [own]);
      joined++;
    }
    return joined;
  }

  void applyRemoteHabit(Habit h) {
    if (_acceptsRemote('habits', 'id = ?', [h.id], h.updatedAt)) {
      putHabit(h, dirty: false, known: true);
    }
  }

  void applyRemoteEntry(Entry e) {
    if (_acceptsRemote('entries', 'habit_id = ? AND day = ?', [
      e.habitId,
      e.day,
    ], e.updatedAt)) {
      putEntry(e, dirty: false, known: true);
    }
  }

  void applyRemoteDayNote(DayNote n) {
    if (_acceptsRemote('day_notes', 'day = ?', [n.day], n.updatedAt)) {
      putDayNote(n, dirty: false, known: true);
    }
  }

  /// The longest day note the server keeps (`Note`, in characters).
  static const maxDayNoteLength = 5000;

  /// The first download after a guest's data moved into an account (by the
  /// guest's choice, also one that already had data, 15 December 2026): a
  /// day with a note in both places keeps both, the account's text first,
  /// then a blank line, then the phone's, cut at [maxDayNoteLength]. The
  /// joined note waits to upload. Anything else is [applyRemoteDayNote].
  void joinRemoteDayNote(DayNote n, int now) {
    final local = dayNote(n.day);
    final rows = _db.select(
      'SELECT dirty, known FROM day_notes WHERE day = ?',
      [n.day],
    );
    final account = n.note.trim();
    final phone = local?.note.trim() ?? '';
    final isGuestNote =
        rows.isNotEmpty && rows.first['dirty'] == 1 && rows.first['known'] == 0;
    if (!isGuestNote ||
        local!.deleted ||
        n.deleted ||
        account.isEmpty ||
        phone.isEmpty ||
        account.contains(phone)) {
      applyRemoteDayNote(n);
      return;
    }
    final joined = String.fromCharCodes(
      '$account\n\n$phone'.runes.take(maxDayNoteLength),
    );
    putDayNote(
      DayNote(day: n.day, note: joined, updatedAt: max(n.updatedAt + 1, now)),
      dirty: true,
      known: true,
    );
  }

  void applyRemoteJournal(Journal j) {
    if (_acceptsRemote('journals', 'id = ?', [j.id], j.updatedAt)) {
      putJournal(j, dirty: false, known: true);
    }
  }

  void applyRemoteJournalPrompt(JournalPrompt p) {
    if (_acceptsRemote('journal_prompts', 'id = ?', [p.id], p.updatedAt)) {
      putJournalPrompt(p, dirty: false, known: true);
    }
  }

  void applyRemoteJournalEntry(JournalEntry j) {
    if (_acceptsRemote('journal_entries', 'id = ?', [j.id], j.updatedAt)) {
      putJournalEntry(j, dirty: false, known: true);
    }
  }
}

/// The database with a counter of write statements, so readers can tell
/// cheaply whether anything changed since they last looked.
class _CountingDb {
  _CountingDb(this._raw);

  final Database _raw;
  int writes = 0;
  int bookkeeping = 0;

  void execute(String sql, [List<Object?> parameters = const []]) {
    writes++;
    _raw.execute(sql, parameters);
  }

  /// An upsert ([LocalDb._put]) that counts only when it changed a row: one
  /// the same as the stored row is skipped by SQLite.
  void executeUpsert(String sql, [List<Object?> parameters = const []]) {
    _raw.execute(sql, parameters);
    if (_raw.updatedRows > 0) {
      writes++;
    } else {
      bookkeeping++;
    }
  }

  /// A write that changes nothing the app shows (see [LocalDb.writeCount]).
  void executeBookkeeping(String sql, [List<Object?> parameters = const []]) {
    bookkeeping++;
    _raw.execute(sql, parameters);
  }

  ResultSet select(String sql, [List<Object?> parameters = const []]) =>
      _raw.select(sql, parameters);

  int get updatedRows => _raw.updatedRows;

  int get userVersion => _raw.userVersion;
  set userVersion(int value) {
    writes++;
    _raw.userVersion = value;
  }

  void close() => _raw.close();
}
