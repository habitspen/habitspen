/// The guest's backup file (DECISIONS.md T7): everything on this phone as one
/// JSON file, in the same shape as the server's JSON export
/// (`GET /api/export`) plus `{"format": "habits-pen-backup", "version": 2}`.
/// Groups (4.1.0) are one more list, `groups`, and a habit's `group_id`: the
/// version stays 2, so older apps still restore a newer file (without its
/// groups), and files without them restore with every habit ungrouped.
///
/// Reading one back checks the format and version, the sizes, and every row
/// with the same rules the server applies to an upload, then the account
/// limits. A file that fails any of them changes nothing.
library;

import 'dart:convert';
import 'dart:isolate';
import 'dart:typed_data';

import '../core/dates.dart';
import '../core/models.dart';
import '../ui/hp_icons.dart' show hpHabitIconNames;
import 'local_db.dart';

// The same limits as an account (repository.dart, backend/app/config.py).
const maxBackupActiveHabits = 512;
const maxBackupRoutines = 128;
const maxBackupGroups = 128;
const maxBackupJournals = 32;
const maxBackupJournalEntriesPerDay = 128;

const backupFormat = 'habits-pen-backup';

/// The newest file version this app reads (and the one it writes).
const backupVersion = 2;

/// The largest file the app reads (Android refuses to hand over more).
const maxBackupBytes = 50 * 1024 * 1024;

/// A corrupt, foreign or newer-version file.
const backupUnreadableMessage =
    "This file isn't a Habits Pen backup this app can read.";

/// No app on the phone can pick a file (Android's document picker is missing).
const backupNoPickerMessage = 'No app on this phone can pick files.';

/// The picked file couldn't be read (a cloud drive failed, a permission).
const backupReadFailedMessage =
    "Couldn't read that file. Try again, or save it to the phone first.";

/// Storing a checked backup failed (e.g. the phone's storage is full). The
/// replace runs in one transaction, so nothing changed.
const backupRestoreFailedMessage =
    "Couldn't restore the backup. Nothing on this phone changed.";

/// The file is a fine backup, but holds more than an account can keep.
String backupOverLimitMessage() {
  String count(int n, String one, String many) => '$n ${n == 1 ? one : many}';
  return 'This backup holds more than the maximum allowed ('
      '${count(maxBackupActiveHabits, 'active habit', 'active habits')}, '
      '${count(maxBackupRoutines, 'routine', 'routines')}, '
      '${count(maxBackupGroups, 'group', 'groups')}, '
      '${count(maxBackupJournals, 'journal', 'journals')}, '
      '${count(maxBackupJournalEntriesPerDay, 'journal entry', 'journal entries')} a day'
      "), so it can't be restored here.";
}

/// Shown next to the backup buttons: the file isn't encrypted.
const backupWarning = 'Anyone with this file can read your habits and journal.';

/// Why a backup file can't be restored. [message] is what the screen says.
class BackupRefused implements Exception {
  const BackupRefused(this.message, {this.overLimit = false});

  /// A corrupt, foreign or newer-version file.
  const BackupRefused.unreadable()
    : message = backupUnreadableMessage,
      overLimit = false;

  final String message;

  /// True when the file is readable but over the account limits.
  final bool overLimit;

  @override
  String toString() => message;
}

/// "habits-pen-backup-2026-12-08.json", with today's date on this phone.
String backupFileName() => 'habits-pen-backup-${todayString()}.json';

/// Everything a backup file holds, checked and ready to store.
class BackupContents {
  const BackupContents({
    required this.categories,
    required this.habits,
    required this.entries,
    required this.dayNotes,
    required this.journals,
    required this.journalEntries,
    required this.journalPrompts,
    this.groups = const [],
  });

  final List<HabitCategory> categories;

  /// Restored with the file; imports from other apps bring none (G27).
  final List<HabitGroup> groups;
  final List<Habit> habits;
  final List<Entry> entries;
  final List<DayNote> dayNotes;
  final List<Journal> journals;
  final List<JournalEntry> journalEntries;
  final List<JournalPrompt> journalPrompts;
}

// ---------------------------------------------------------------- writing

/// The backup file's contents: this phone's records (deletions left out),
/// in the order and shape of the server's JSON export. A guest has no
/// profile, devices, emails, activity or AI connections: those
/// parts are there, empty.
Map<String, dynamic> buildBackup(LocalDb db) {
  final categories = db.categories();
  final liveCategories = {for (final c in categories) c.id};
  final groups = db.groups();
  final liveGroups = {for (final g in groups) g.id};
  final habits = [
    for (final h in db.habits())
      h.copyWith(
        categoryIds: [
          for (final id in h.effectiveCategoryIds)
            if (liveCategories.contains(id)) id,
        ],
        clearGroup: !liveGroups.contains(h.groupId),
      ),
  ];
  final liveHabits = {for (final h in habits) h.id};
  final journals = db.journals();
  final mainId = db.mainJournal()?.id;
  final liveJournals = {for (final j in journals) j.id};
  final journalEntries = <JournalEntry>[];
  for (final e in db.journalEntries()) {
    // An entry without a journal belongs to the main one.
    final journalId = liveJournals.contains(e.journalId) ? e.journalId : mainId;
    journalEntries.add(
      e.copyWith(
        clearHabit: e.habitId != null && !liveHabits.contains(e.habitId),
        clearCategory:
            e.categoryId != null && !liveCategories.contains(e.categoryId),
        journalId: journalId,
        clearJournal: journalId == null,
      ),
    );
  }
  return {
    'format': backupFormat,
    'version': backupVersion,
    'exported_at': _isoSeconds(clock().toUtc()),
    'user': const {
      'email': null,
      'display_name': '',
      'created_at': null,
      'email_confirmed': false,
      'new_sign_in_emails': false,
    },
    'categories': [for (final c in categories) c.toJson()],
    'groups': [for (final g in groups) g.toJson()],
    'habits': [for (final h in habits) h.toJson()],
    'entries': [
      for (final e in db.allEntries())
        if (liveHabits.contains(e.habitId)) e.toJson(),
    ],
    'day_notes': [for (final n in db.allDayNotes()) n.toJson()],
    'journals': [for (final j in journals) j.toJson()],
    'journal_entries': [for (final e in journalEntries) e.toJson()],
    'journal_prompts': [for (final p in db.journalPrompts()) p.toJson()],
    'devices': const <Object>[],
    'emailed_links': const <Object>[],
    'activity': const <Object>[],
    'mcp_connections': const <Object>[],
  };
}

/// The backup file as text: indented JSON, like the server's export.
String encodeBackup(Map<String, dynamic> backup) =>
    const JsonEncoder.withIndent('  ').convert(backup);

String _isoSeconds(DateTime utc) {
  String two(int n) => n.toString().padLeft(2, '0');
  return '${utc.year.toString().padLeft(4, '0')}-${two(utc.month)}-'
      '${two(utc.day)}T${two(utc.hour)}:${two(utc.minute)}:'
      '${two(utc.second)}+00:00';
}

// ---------------------------------------------------------------- reading

// The server's own limits on what an account holds (backend/app/config.py).
// Routines and habits: the most the server keeps, deletion markers included
// (3 times the account limit, backend/app/services/store.py STORED_FACTOR),
// so a file just over a limit gets the clearer "more than the maximum
// allowed" sentence below rather than "can't read".
const _maxCategories = 384;
const _maxGroups = 384;
const _maxHabits = 3072;
const _maxEntries = 365000;
const _maxJournalEntries = 50000;
const _maxJournalPrompts = 100;
const _maxJournals = 100;

// The server's row rules (backend/app/schemas.py, services/store.py).
const _earliestChangeMs = 1577836800000; // 2020-01-01
const _earliestEntryAtMs = 946684800000; // 2000-01-01
const _maxSafeInteger = 9007199254740991;
const _maxAheadMs = 366 * 24 * 60 * 60 * 1000;
const _maxPosition = 100000;
final _uuid = RegExp(
  r'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$',
);
final _clockTime = RegExp(r'^([01]\d|2[0-3]):[0-5]\d$');
final _dayPattern = RegExp(r'^\d{4}-\d{2}-\d{2}$');
const _colors = {
  'blue', 'orange', 'aqua', 'yellow', 'magenta', 'green', 'violet', 'red', //
  'gray', 'sky', 'teal', 'cyan', 'purple', 'indigo', 'pink', 'rose', 'amber',
  'gold', 'emerald', 'lime', 'grey', 'slate', 'zinc', 'neutral',
};
const _journalColors = {
  'blue', 'orange', 'aqua', 'yellow', 'magenta', 'green', 'violet', 'red', //
  'gray',
};
// Every icon the server takes (migration 0023): 81 for habits, 20 for
// routines, or '' (automatic).
const _habitIcons = {'', ...hpHabitIconNames};
const _routineIcons = {'', ...routineIconIds};
const _kinds = {'check', 'percent', 'avoid'};
const _moods = {'great', 'good', 'okay', 'low', 'rough'};

/// A row that breaks one of the rules.
class _Bad implements Exception {
  const _Bad();
}

/// Reads and checks a backup file (its bytes as UTF-8 text). Throws
/// [BackupRefused] when it can't be restored: unreadable (corrupt, foreign,
/// newer version, too large, a row the server would refuse) or, after all
/// that, over the ceilings. [now] defaults to the app's [clock].
BackupContents readBackup(List<int> bytes, {DateTime? now}) {
  if (bytes.length > maxBackupBytes) throw const BackupRefused.unreadable();
  final Object? decoded;
  try {
    decoded = jsonDecode(utf8.decode(bytes));
  } on FormatException {
    throw const BackupRefused.unreadable();
  }
  if (decoded is! Map<String, dynamic>) throw const BackupRefused.unreadable();
  if (decoded['format'] != backupFormat) throw const BackupRefused.unreadable();
  final version = decoded['version'];
  if (version is! int || version < 1 || version > backupVersion) {
    throw const BackupRefused.unreadable();
  }

  final BackupContents contents;
  try {
    contents = _Reader(now ?? clock()).read(decoded);
  } on _Bad {
    throw const BackupRefused.unreadable();
  } on TypeError {
    throw const BackupRefused.unreadable();
  }

  final activeHabits = contents.habits.where((h) => !h.archived).length;
  final perDay = <String, int>{};
  for (final e in contents.journalEntries) {
    perDay[e.day] = (perDay[e.day] ?? 0) + 1;
  }
  final busiestDay = perDay.values.fold(0, (a, b) => a > b ? a : b);
  if (activeHabits > maxBackupActiveHabits ||
      contents.categories.length > maxBackupRoutines ||
      contents.groups.length > maxBackupGroups ||
      contents.journals.length > maxBackupJournals ||
      busiestDay > maxBackupJournalEntriesPerDay) {
    throw BackupRefused(backupOverLimitMessage(), overLimit: true);
  }
  return contents;
}

/// Files above this are read in a background isolate.
const backgroundReadBytes = 1024 * 1024;

/// [readBackup], off the UI isolate for files over [backgroundReadBytes]
/// (up to [maxBackupBytes]: parsing years of logs would freeze the screen,
/// and Android could say the app isn't responding). Small files are read
/// right here. Throws the same [BackupRefused].
Future<BackupContents> readBackupInBackground(Uint8List bytes) async {
  // The background isolate has its own copy of [clock]: pass the time.
  final now = clock();
  if (bytes.length <= backgroundReadBytes) {
    return readBackup(bytes, now: now);
  }
  return Isolate.run(() => readBackup(bytes, now: now));
}

class _Reader {
  _Reader(DateTime now)
    : _latestChange = now.millisecondsSinceEpoch + _maxAheadMs,
      _latestDay = addDays(dayString(now.toUtc()), 1);

  /// Change times may be at most a year ahead of the clock.
  final int _latestChange;

  /// Nothing may be logged past the server's tomorrow (UTC).
  final String _latestDay;

  BackupContents read(Map<String, dynamic> file) {
    final categoryRows = _table(file, 'categories', _maxCategories);
    final groupRows = _table(file, 'groups', _maxGroups);
    final habitRows = _table(file, 'habits', _maxHabits);
    final entryRows = _table(file, 'entries', _maxEntries);
    final dayNoteRows = _table(file, 'day_notes', _maxEntries);
    final journalRows = _table(file, 'journals', _maxJournals);
    final journalEntryRows = _table(
      file,
      'journal_entries',
      _maxJournalEntries,
    );
    final promptRows = _table(file, 'journal_prompts', _maxJournalPrompts);

    final categories = [for (final r in categoryRows) _category(r)];
    final categoryIds = _unique(categories.map((c) => c.id));
    final groups = [for (final r in groupRows) _group(r)];
    final groupIds = _unique(groups.map((g) => g.id));
    final habits = [
      for (final r in habitRows) _habit(r, categoryIds, groupIds),
    ];
    final habitKinds = {for (final h in habits) h.id: h.kind};
    _unique(habits.map((h) => h.id));
    final entries = [for (final r in entryRows) _entry(r, habitKinds)];
    _unique(entries.map((e) => '${e.habitId}:${e.day}'));
    final dayNotes = [for (final r in dayNoteRows) _dayNote(r)];
    _unique(dayNotes.map((n) => n.day));
    final journals = [for (final r in journalRows) _journal(r)];
    final journalIds = _unique(journals.map((j) => j.id));
    // Every account has exactly one main journal; a file with journals
    // must say which. Without any, the phone makes its own on restore.
    if (journals.isNotEmpty && journals.where((j) => j.isMain).length != 1) {
      throw const _Bad();
    }
    final journalEntries = [
      for (final r in journalEntryRows)
        _journalEntry(r, journalIds, habitKinds.keys.toSet(), categoryIds),
    ];
    _unique(journalEntries.map((e) => e.id));
    final prompts = [for (final r in promptRows) _prompt(r)];
    _unique(prompts.map((p) => p.id));

    return BackupContents(
      categories: categories,
      groups: groups,
      habits: habits,
      entries: entries,
      dayNotes: dayNotes,
      journals: journals,
      journalEntries: journalEntries,
      journalPrompts: prompts,
    );
  }

  /// The live rows of one table (deletion markers are skipped). A missing
  /// table is an empty one.
  List<Map<String, dynamic>> _table(
    Map<String, dynamic> file,
    String key,
    int max,
  ) {
    final raw = file[key];
    if (raw == null) return const [];
    if (raw is! List || raw.length > max) throw const _Bad();
    final rows = <Map<String, dynamic>>[];
    for (final row in raw) {
      if (row is! Map<String, dynamic>) throw const _Bad();
      if (row['deleted'] == true) continue;
      if (row['deleted'] != null && row['deleted'] is! bool) throw const _Bad();
      rows.add(row);
    }
    return rows;
  }

  static Set<String> _unique(Iterable<String> keys) {
    final seen = <String>{};
    for (final key in keys) {
      if (!seen.add(key)) throw const _Bad();
    }
    return seen;
  }

  // ---------------------------------------------------------------- fields

  static String _id(Object? value) {
    if (value is! String || !_uuid.hasMatch(value)) throw const _Bad();
    return value;
  }

  static String? _optionalId(Object? value) =>
      value == null ? null : _id(value);

  static String _text(Object? value, {int max = 1 << 30, bool trim = false}) {
    if (value is! String || value.contains('\u0000')) throw const _Bad();
    final text = trim ? value.trim() : value;
    if (text.runes.length > max) throw const _Bad();
    return text;
  }

  static String _name(Object? value, int max) {
    final name = _text(value, max: max, trim: true);
    if (name.isEmpty) throw const _Bad();
    return name;
  }

  static int _int(Object? value, int min, int max) {
    if (value is! int || value < min || value > max) throw const _Bad();
    return value;
  }

  static bool _bool(Object? value, {bool fallback = false}) {
    if (value == null) return fallback;
    if (value is! bool) throw const _Bad();
    return value;
  }

  static T _oneOf<T>(Object? value, Set<T> allowed) {
    if (value is! T || !allowed.contains(value)) throw const _Bad();
    return value;
  }

  static String _day(Object? value) {
    if (value is! String || !_dayPattern.hasMatch(value)) throw const _Bad();
    final parsed = DateTime.tryParse(value);
    if (parsed == null || dayString(parsed) != value) throw const _Bad();
    if (value.compareTo('2000-01-01') < 0 ||
        value.compareTo('2100-12-31') > 0) {
      throw const _Bad();
    }
    return value;
  }

  String _pastDay(Object? value) {
    final day = _day(value);
    if (day.compareTo(_latestDay) > 0) throw const _Bad();
    return day;
  }

  int _changedAt(Object? value) {
    final at = _int(value, _earliestChangeMs, _maxSafeInteger);
    if (at > _latestChange) throw const _Bad();
    return at;
  }

  static String? _clock(Object? value) {
    if (value == null) return null;
    if (value is! String || !_clockTime.hasMatch(value)) throw const _Bad();
    return value;
  }

  static int _position(Object? value) =>
      value == null ? 0 : _int(value, 0, _maxPosition);

  // ---------------------------------------------------------------- rows

  HabitCategory _category(Map<String, dynamic> r) {
    final startTime = _clock(r['start_time']);
    final endTime = _clock(r['end_time']);
    return HabitCategory(
      id: _id(r['id']),
      name: _name(r['name'], 60),
      color: _oneOf<String>(r['color'] ?? 'gray', _colors),
      position: _position(r['position']),
      startTime: startTime,
      // Server clears orphan end_time when start_time is null; older v1
      // backups omit both end_time and icon.
      endTime: startTime == null ? null : endTime,
      icon: _oneOf<String>(r['icon'] ?? '', _routineIcons),
      weekdays: _int(r['weekdays'] ?? defaultRoutineWeekdays, 0, 127),
      sound: _oneOf<String>(
        r['sound'] ?? defaultRoutineSound,
        routineSoundIds.toSet(),
      ),
      vibration: _oneOf<String>(
        r['vibration'] ?? defaultRoutineVibration,
        routineVibrationIds.toSet(),
      ),
      updatedAt: _changedAt(r['updated_at']),
    );
  }

  // Up to 60 characters, as sync takes (a name typed on a phone counts an
  // emoji as one character).
  HabitGroup _group(Map<String, dynamic> r) => HabitGroup(
    id: _id(r['id']),
    name: _name(r['name'], 60),
    position: _position(r['position']),
    updatedAt: _changedAt(r['updated_at']),
  );

  Habit _habit(
    Map<String, dynamic> r,
    Set<String> categoryIds,
    Set<String> groupIds,
  ) {
    final rawIds = r['category_ids'] ?? const <Object>[];
    if (rawIds is! List || rawIds.length > 100) throw const _Bad();
    final ids = [for (final id in rawIds) _id(id)];
    final single = _optionalId(r['category_id']);
    final resolved = normalizeCategoryIds(ids, single);
    if (resolved.any((id) => !categoryIds.contains(id))) throw const _Bad();
    final rawSchedule = r['schedule'];
    if (rawSchedule is! List ||
        rawSchedule.isEmpty ||
        rawSchedule.length > 60) {
      throw const _Bad();
    }
    final schedule = <String, Segment>{};
    for (final s in rawSchedule) {
      if (s is! Map<String, dynamic>) throw const _Bad();
      final start = _day(s['start']);
      schedule[start] = Segment(start, _int(s['weekdays'], 1, 127));
    }
    final archivedOn = r['archived_on'];
    final startDate = _pastDay(r['start_date']);
    final resolvedArchivedOn = archivedOn == null ? null : _day(archivedOn);
    if (resolvedArchivedOn != null &&
        resolvedArchivedOn.compareTo(startDate) < 0) {
      throw const _Bad();
    }
    // A group the file doesn't hold leaves the habit ungrouped, as the
    // server does.
    final groupId = _optionalId(r['group_id']);
    return Habit(
      id: _id(r['id']),
      categoryId: resolved.isEmpty ? null : resolved.first,
      categoryIds: resolved,
      groupId: groupIds.contains(groupId) ? groupId : null,
      name: _name(r['name'], 100),
      description: _text(r['description'] ?? '', max: 2000),
      kind: HabitKind.parse(_oneOf<String>(r['kind'], _kinds)),
      weight: _int(r['weight'] ?? 2, 1, 3),
      // In date order, one part per start day (the last listed wins), as
      // the server stores it.
      schedule: schedule.values.toList()
        ..sort((a, b) => a.start.compareTo(b.start)),
      reminderTime: _clock(r['reminder_time']),
      color: _oneOf<String>(r['color'] ?? 'blue', _colors),
      icon: _oneOf<String>(r['icon'] ?? '', _habitIcons),
      tileSize: _oneOf<String>(r['tile_size'] ?? 'compact', const {
        'compact',
        'wide',
      }),
      position: _position(r['position']),
      startDate: startDate,
      archivedOn: resolvedArchivedOn,
      updatedAt: _changedAt(r['updated_at']),
    );
  }

  Entry _entry(Map<String, dynamic> r, Map<String, HabitKind> habitKinds) {
    final habitId = _id(r['habit_id']);
    final kind = habitKinds[habitId];
    if (kind == null) throw const _Bad(); // the server: "Habit not found"
    final value = _int(r['value'], 0, 100);
    if (kind != HabitKind.percent && value != 0 && value != 100) {
      throw const _Bad(); // "This habit only accepts 0 or 100"
    }
    return Entry(
      habitId: habitId,
      day: _pastDay(r['day']),
      value: value,
      note: _text(r['note'] ?? '', max: 5000),
      updatedAt: _changedAt(r['updated_at']),
    );
  }

  DayNote _dayNote(Map<String, dynamic> r) => DayNote(
    day: _pastDay(r['day']),
    note: _text(r['note'] ?? '', max: 5000),
    updatedAt: _changedAt(r['updated_at']),
  );

  Journal _journal(Map<String, dynamic> r) => Journal(
    id: _id(r['id']),
    name: _name(r['name'], 40),
    color: _oneOf<String>(r['color'] ?? 'orange', _journalColors),
    isMain: _bool(r['is_main']),
    position: _position(r['position']),
    updatedAt: _changedAt(r['updated_at']),
  );

  JournalEntry _journalEntry(
    Map<String, dynamic> r,
    Set<String> journalIds,
    Set<String> habitIds,
    Set<String> categoryIds,
  ) {
    final journalId = _optionalId(r['journal_id']);
    if (journalId != null && !journalIds.contains(journalId)) {
      throw const _Bad(); // the server: "That journal was deleted."
    }
    final habitId = _optionalId(r['habit_id']);
    final categoryId = _optionalId(r['category_id']);
    if (habitId != null && categoryId != null) throw const _Bad();
    if (habitId != null && !habitIds.contains(habitId)) throw const _Bad();
    if (categoryId != null && !categoryIds.contains(categoryId)) {
      throw const _Bad();
    }
    final title = _text(r['title'] ?? '', max: 120, trim: true);
    final body = _text(r['body'], max: 50000);
    if (body.trim().isEmpty) throw const _Bad();
    final rawTags = r['tags'] ?? const <Object>[];
    if (rawTags is! List || rawTags.length > 50) throw const _Bad();
    final tags = <String>[];
    for (final raw in rawTags) {
      if (raw is! String) throw const _Bad();
      var tag = raw.trim().toLowerCase();
      if (tag.startsWith('#')) tag = tag.substring(1);
      if (!journalTagPattern.hasMatch(tag)) throw const _Bad();
      if (!tags.contains(tag)) tags.add(tag);
    }
    if (tags.length > maxJournalTags) throw const _Bad();
    final mood = r['mood'];
    final entryAt = _int(r['entry_at'], _earliestEntryAtMs, _maxSafeInteger);
    if (entryAt > _latestChange) throw const _Bad();
    return JournalEntry(
      id: _id(r['id']),
      journalId: journalId,
      day: _pastDay(r['day']),
      entryAt: entryAt,
      title: title,
      body: body,
      mood: mood == null
          ? null
          : JournalMood.parse(_oneOf<String>(mood, _moods)),
      tags: tags,
      habitId: habitId,
      categoryId: categoryId,
      promptText: _text(r['prompt_text'] ?? '', max: 300),
      sourceLabel: _text(r['source_label'] ?? '', max: 60),
      updatedAt: _changedAt(r['updated_at']),
    );
  }

  JournalPrompt _prompt(Map<String, dynamic> r) => JournalPrompt(
    id: _id(r['id']),
    text: _name(r['text'], 300),
    position: _position(r['position']),
    updatedAt: _changedAt(r['updated_at']),
  );
}
