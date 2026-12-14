// The guest's backup file (DECISIONS.md T7): saved in the server export's
// shape plus {"format": "habits-pen-backup", "version": 1}, read back with
// the server's row rules and the free plan's limits from the shared fixture.
import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/backup_files.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

import 'support/guest_server.dart';

class _NoAuthenticator implements Authenticator {
  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) async => AuthOutcome.success;
}

/// The backup ceilings, the numbers the sentence uses.
Map<String, int> freeFixture() => const {
  'active_habits': maxBackupActiveHabits,
  'routines': maxBackupRoutines,
  'journals': maxBackupJournals,
  'journal_entries_per_day': maxBackupJournalEntriesPerDay,
};

String overLimitSentence() => backupOverLimitMessage();

final requests = <String>[];

AppController makeGuest(FakeReminderPlatform platform) {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(
      client: MockClient((request) async {
        requests.add('${request.method} ${request.url.path}');
        return http.Response('{}', 500);
      }),
    )..baseUrl = 'https://habits.test',
    reminders: Reminders(
      platform: platform,
      now: () => DateTime.utc(2026, 12, 8, 6),
    ),
    authenticator: _NoAuthenticator(),
  );
  controller.startGuest();
  addTearDown(controller.sync.stop);
  return controller;
}

/// Everything a guest can make: routines with times, habits of each kind
/// (one archived), logs, a note, prompts and linked journal entries.
void seed(Repository repo) {
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '06:30',
    weekdays: 31,
  );
  repo.addCategory('Evening', color: 'violet');
  final read = repo.addHabit(
    name: 'Read',
    kind: HabitKind.check,
    weight: 3,
    weekdays: 127,
    startDate: '2026-11-01',
    reminderTime: '21:15',
    icon: 'book',
    categoryId: morning.id,
    description: 'Ten pages',
  );
  final mood = repo.addHabit(
    name: 'Focus',
    kind: HabitKind.percent,
    weight: 1,
    weekdays: 62,
    startDate: '2026-11-03',
  );
  final sugar = repo.addHabit(
    name: 'No sugar',
    kind: HabitKind.avoid,
    weight: 2,
    weekdays: 127,
    startDate: '2026-11-01',
  );
  final old = repo.addHabit(
    name: 'Old habit',
    kind: HabitKind.check,
    weight: 1,
    weekdays: 127,
    startDate: '2026-10-01',
  );
  repo.archiveHabit(old, '2026-12-01');
  repo.logEntry(read, '2026-12-06', 100, note: 'Good chapter');
  repo.logEntry(mood, '2026-12-07', 65);
  repo.logEntry(sugar, '2026-12-07', 0);
  repo.setDayNote('2026-12-07', 'Long day.');
  repo.addJournalPrompt('What went well today?');
  repo.addJournalEntry(
    day: '2026-12-07',
    body: 'Felt **great** after the run.',
    mood: JournalMood.great,
    tags: const ['run', 'morning'],
    habitId: read.id,
    promptText: 'What went well today?',
  );
  repo.addJournalEntry(
    day: '2026-12-07',
    body: 'Evening thoughts',
    categoryId: morning.id,
  );
}

/// The backup minus the moment it was made.
Map<String, dynamic> contentOf(LocalDb db) =>
    buildBackup(db)..remove('exported_at');

Uint8List bytesOf(Map<String, dynamic> backup) =>
    utf8.encode(encodeBackup(backup));

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  late DateTime Function() realClock;
  setUp(() {
    FlutterSecureStorage.setMockInitialValues({});
    requests.clear();
    realClock = clock;
    clock = () => DateTime(2026, 12, 8, 9, 30);
  });
  tearDown(() {
    clock = realClock;
    BackupFiles.testHandler = null;
  });

  test('the file is named for today and shaped like the server export', () {
    final repo = Repository(LocalDb.inMemory());
    repo.ensureMainJournal();
    seed(repo);
    expect(backupFileName(), 'habits-pen-backup-2026-12-08.json');

    final backup = buildBackup(repo.db);
    expect(backup.keys.toList(), [
      'format',
      'version',
      // The server export's keys, in its order (backend/app/routers/stats.py).
      'exported_at',
      'user',
      'categories',
      'habits',
      'entries',
      'day_notes',
      'journals',
      'journal_entries',
      'journal_prompts',
      'devices',
      'emailed_links',
      'activity',
      'mcp_connections',
    ]);
    expect(backup['format'], 'habits-pen-backup');
    expect(backup['version'], 2);
    expect(backup['exported_at'], endsWith('+00:00'));
    expect(backup['habits'], hasLength(4));
    expect(backup['journal_entries'], hasLength(2));
    // It reads back as it is.
    final again = readBackup(bytesOf(backup));
    expect(again.habits, hasLength(4));
    expect(again.journals.single.isMain, isTrue);
  });

  test('save, wipe, restore: everything comes back the same and reminders are '
      'scheduled again', () async {
    final platform = FakeReminderPlatform();
    final app = makeGuest(platform);
    await app.reminders.init();
    seed(app.repository);
    await app.refreshReminders();
    final original = contentOf(app.repository.db);
    final alarms = platform.pendingById.length;
    expect(alarms, greaterThan(0));

    Uint8List? saved;
    String? savedName;
    BackupFiles.testHandler = (method, arguments) async {
      final args = arguments as Map;
      if (method == 'save') {
        savedName = args['name'] as String;
        saved = args['bytes'] as Uint8List;
        return true;
      }
      return saved;
    };
    expect(await app.saveBackup(), BackupSaveOutcome.saved);
    expect(savedName, 'habits-pen-backup-2026-12-08.json');

    await app.deleteGuestData();
    expect(app.mode, AppMode.signedOut);
    expect(platform.pendingById, isEmpty);
    app.startGuest();
    expect(app.repository.habits, isEmpty);

    final contents = await app.pickBackup();
    expect(contents, isNotNull);
    await app.restoreBackup(contents!);
    expect(contentOf(app.repository.db), original);
    expect(platform.pendingById.length, alarms);
    expect(app.repository.db.journals().where((j) => j.isMain), hasLength(1));
    // A guest never talks to the server, not even to restore.
    expect(requests, isEmpty);
  });

  group('a file this app cannot read changes nothing', () {
    late Map<String, dynamic> good;
    setUp(() {
      final repo = Repository(LocalDb.inMemory());
      repo.ensureMainJournal();
      seed(repo);
      good = jsonDecode(
        encodeBackup(buildBackup(repo.db)),
      ) as Map<String, dynamic>;
    });

    void refused(List<int> bytes) => expect(
      () => readBackup(bytes),
      throwsA(
        isA<BackupRefused>()
            .having((e) => e.message, 'message', backupUnreadableMessage)
            .having((e) => e.overLimit, 'overLimit', false),
      ),
    );

    Map<String, dynamic> changed(void Function(Map<String, dynamic>) edit) {
      final copy = jsonDecode(jsonEncode(good)) as Map<String, dynamic>;
      edit(copy);
      return copy;
    }

    test('the exact words', () {
      expect(
        backupUnreadableMessage,
        "This file isn't a Habits Pen backup this app can read.",
      );
    });

    test('corrupt', () {
      refused(utf8.encode('not json at all'));
      final text = encodeBackup(good);
      refused(utf8.encode(text.substring(0, text.length ~/ 2)));
      refused([0xff, 0xfe, 0x00, 0x41]);
      refused(utf8.encode('[]'));
    });

    test('foreign: a server export, another format, no format', () {
      refused(bytesOf(changed((b) => b.remove('format'))));
      refused(
        bytesOf(
          changed(
            (b) => b
              ..remove('format')
              ..remove('version'),
          ),
        ),
      );
      refused(bytesOf(changed((b) => b['format'] = 'other-app-backup')));
    });

    test('a newer version, or none', () {
      refused(bytesOf(changed((b) => b['version'] = backupVersion + 1)));
      refused(bytesOf(changed((b) => b['version'] = '1')));
      refused(bytesOf(changed((b) => b['version'] = 0)));
    });

    test('oversized', () {
      refused(Uint8List(maxBackupBytes + 1));
      refused(
        bytesOf(
          changed(
            (b) => b['journal_prompts'] = List.filled(
              101,
              (b['journal_prompts'] as List).first,
            ),
          ),
        ),
      );
    });

    test('a row the server would refuse', () {
      Map<String, dynamic> first(Map<String, dynamic> b, String table) =>
          (b[table] as List).first as Map<String, dynamic>;
      for (final edit in <void Function(Map<String, dynamic>)>[
        (b) => first(b, 'habits')['id'] = 'not-a-uuid',
        (b) => first(b, 'habits')['name'] = 'x' * 101,
        (b) => first(b, 'habits')['kind'] = 'count',
        (b) => first(b, 'habits')['weight'] = 4,
        (b) => first(b, 'categories')['color'] = 'chartreuse',
        (b) => first(b, 'entries')['habit_id'] = newId(),
        (b) => first(b, 'entries')['day'] = '2031-01-01',
        (b) => first(b, 'entries')['day'] = '2026-02-30',
        (b) => first(b, 'journal_entries')['journal_id'] = newId(),
        (b) => first(b, 'journal_entries')['body'] = '',
        (b) => first(b, 'journals')['is_main'] = false,
        (b) => (b['habits'] as List).add(first(b, 'habits')),
        (b) => first(b, 'habits')['deleted'] = 'no',
        (b) => b['habits'] = 'none',
      ]) {
        refused(bytesOf(changed(edit)));
      }
      // A check habit takes 0 or 100 only.
      refused(
        bytesOf(
          changed((b) {
            final read = (b['habits'] as List)
                .cast<Map<String, dynamic>>()
                .firstWhere((h) => h['name'] == 'Read');
            final entry = (b['entries'] as List)
                .cast<Map<String, dynamic>>()
                .firstWhere((e) => e['habit_id'] == read['id']);
            entry['value'] = 50;
          }),
        ),
      );
    });

    test('through the app: the words, and the phone is unchanged', () async {
      final app = makeGuest(FakeReminderPlatform());
      seed(app.repository);
      final before = contentOf(app.repository.db);
      BackupFiles.testHandler = (method, _) async =>
          utf8.encode('{"format": "habits-pen-backup", "version": 9}');
      await expectLater(
        app.pickBackup(),
        throwsA(
          isA<BackupRefused>().having(
            (e) => e.message,
            'message',
            backupUnreadableMessage,
          ),
        ),
      );
      // A file too large for the picker to hand over reads the same.
      BackupFiles.testHandler = (method, _) async =>
          throw PlatformException(code: 'too_large');
      await expectLater(
        app.pickBackup(),
        throwsA(
          isA<BackupRefused>().having(
            (e) => e.message,
            'message',
            backupUnreadableMessage,
          ),
        ),
      );
      expect(contentOf(app.repository.db), before);
    });

    test("the picker's own problems aren't blamed on the file", () async {
      Future<Object?> fails(String code) async =>
          throw PlatformException(code: code);
      Future<String?> wordsFor(String code) async {
        BackupFiles.testHandler = (method, _) => fails(code);
        try {
          await BackupFiles.open();
          return null;
        } on BackupRefused catch (refused) {
          return refused.message;
        }
      }

      expect(await wordsFor('no_picker'), backupNoPickerMessage);
      expect(await wordsFor('read_failed'), backupReadFailedMessage);
      expect(await wordsFor('something_new'), backupReadFailedMessage);
      // A picker already open: this tap is ignored, like closing it.
      expect(await wordsFor('busy'), isNull);
    });
  });

  group('a large file is read off the screen thread', () {
    late Map<String, dynamic> good;
    setUp(() {
      final repo = Repository(LocalDb.inMemory());
      repo.ensureMainJournal();
      seed(repo);
      good = buildBackup(repo.db);
    });

    // JSON allows spaces between values: padding makes a file over the
    // limit for reading in place without changing what it holds.
    Uint8List padded(String text) =>
        utf8.encode('$text${' ' * (backgroundReadBytes + 1)}');

    test('a good file reads the same in the background', () async {
      final bytes = padded(encodeBackup(good));
      expect(bytes.length, greaterThan(backgroundReadBytes));
      final contents = await readBackupInBackground(bytes);
      expect(contents.habits, hasLength(4));
      expect(contents.journalEntries, hasLength(2));
    });

    test('a refused file throws the same words from the background', () async {
      final bytes = padded('{"format": "habits-pen-backup", "version": 9}');
      await expectLater(
        readBackupInBackground(bytes),
        throwsA(
          isA<BackupRefused>().having(
            (e) => e.message,
            'message',
            backupUnreadableMessage,
          ),
        ),
      );
    });
  });

  group('a file over the free limits is refused', () {
    late Map<String, dynamic> good;
    final free = freeFixture();
    setUp(() {
      final repo = Repository(LocalDb.inMemory());
      repo.ensureMainJournal();
      seed(repo);
      good = jsonDecode(
        encodeBackup(buildBackup(repo.db)),
      ) as Map<String, dynamic>;
    });

    /// [good] with the first row of [table] copied until there are [count]
    /// rows, each under a new id (and on the same day, for entries).
    Map<String, dynamic> withRows(
      String table,
      int count, [
      Map<String, dynamic> Function(Map<String, dynamic> row, int i)? shape,
    ]) {
      final copy = jsonDecode(jsonEncode(good)) as Map<String, dynamic>;
      final rows = (copy[table] as List).cast<Map<String, dynamic>>();
      final template = rows.first;
      for (var i = rows.length; i < count; i++) {
        final row = {...template, 'id': newId(), 'name': 'Copy $i'};
        rows.add(shape == null ? row : shape(row, i));
      }
      return copy;
    }

    void overLimit(Map<String, dynamic> backup) => expect(
      () => readBackup(bytesOf(backup)),
      throwsA(
        isA<BackupRefused>()
            .having((e) => e.message, 'message', overLimitSentence())
            .having((e) => e.overLimit, 'overLimit', true),
      ),
    );

    test('the sentence matches backupOverLimitMessage', () {
      expect(backupOverLimitMessage(), overLimitSentence());
    });

    test('active habits: at the limit fine, one more refused', () {
      final limit = free['active_habits']!;
      // The file has one archived habit among four: fill active ones up.
      expect(
        readBackup(bytesOf(withRows('habits', limit + 1))).habits
            .where((h) => !h.archived),
        hasLength(limit),
      );
      overLimit(withRows('habits', limit + 2));
      // Archived habits don't count.
      final archived = withRows(
        'habits',
        limit + 10,
        (row, i) => i > limit ? {...row, 'archived_on': '2026-12-01'} : row,
      );
      expect(readBackup(bytesOf(archived)).habits, hasLength(limit + 10));
    });

    test('routines', () {
      final limit = free['routines']!;
      expect(
        readBackup(bytesOf(withRows('categories', limit))).categories,
        hasLength(limit),
      );
      overLimit(withRows('categories', limit + 1));
    });

    test('journals', () {
      final limit = free['journals']!;
      Map<String, dynamic> extra(Map<String, dynamic> row, int i) => {
        ...row,
        'is_main': false,
      };
      expect(
        readBackup(bytesOf(withRows('journals', limit, extra))).journals,
        hasLength(limit),
      );
      overLimit(withRows('journals', limit + 1, extra));
    });

    test('journal entries on one day (other days are fine)', () {
      final limit = free['journal_entries_per_day']!;
      Map<String, dynamic> sameDay(Map<String, dynamic> row, int i) =>
          {...row, 'day': '2026-12-01'}..remove('name');
      final atLimit = withRows('journal_entries', limit + 2, sameDay);
      // Two on the 7th, the rest on the 1st: the 1st holds limit entries.
      expect(readBackup(bytesOf(atLimit)).journalEntries, hasLength(limit + 2));
      overLimit(withRows('journal_entries', limit + 3, sameDay));
      final spread = withRows(
        'journal_entries',
        limit * 3,
        (row, i) => {...row, 'day': addDays('2026-08-01', i)}..remove('name'),
      );
      expect(readBackup(bytesOf(spread)).journalEntries, hasLength(limit * 3));
    });

    test('through the app: refused before asking, phone unchanged', () async {
      final app = makeGuest(FakeReminderPlatform());
      seed(app.repository);
      final before = contentOf(app.repository.db);
      BackupFiles.testHandler = (method, _) async =>
          bytesOf(withRows('categories', free['routines']! + 1));
      await expectLater(
        app.pickBackup(),
        throwsA(
          isA<BackupRefused>().having(
            (e) => e.message,
            'message',
            overLimitSentence(),
          ),
        ),
      );
      expect(contentOf(app.repository.db), before);
    });
  });

  group('v8 fields (end_time, icon, title) & legacy v1 compatibility (U8)', () {
    test('round-trips routine end_time (including overnight), routine icon, and journal entry title', () async {
      final platform = FakeReminderPlatform();
      final app = makeGuest(platform);
      await app.reminders.init();
      final repo = app.repository;

      final morning = repo.addCategory(
        'Morning',
        color: 'orange',
        startTime: '06:30',
        endTime: '08:15',
        icon: 'sunrise',
        weekdays: 127,
      );
      final night = repo.addCategory(
        'Wind down',
        color: 'violet',
        startTime: '22:30',
        endTime: '00:30',
        icon: 'moon',
        weekdays: 127,
      );
      repo.addJournalEntry(
        day: '2026-12-07',
        title: 'First calm morning',
        body: 'Woke up before the alarm and read #reading.',
        categoryId: morning.id,
      );

      final backup = buildBackup(repo.db);
      final bytes = bytesOf(backup);
      final parsed = readBackup(bytes);

      final parsedMorning = parsed.categories.firstWhere(
        (c) => c.id == morning.id,
      );
      expect(parsedMorning.startTime, '06:30');
      expect(parsedMorning.endTime, '08:15');
      expect(parsedMorning.icon, 'sunrise');

      final parsedNight = parsed.categories.firstWhere((c) => c.id == night.id);
      expect(parsedNight.startTime, '22:30');
      expect(parsedNight.endTime, '00:30');
      expect(parsedNight.icon, 'moon');

      expect(parsed.journalEntries.single.title, 'First calm morning');

      // Full guest wipe + restore keeps all v8 fields identical.
      final original = contentOf(repo.db);
      await app.deleteGuestData();
      app.startGuest();
      await app.restoreBackup(parsed);
      expect(contentOf(app.repository.db), original);
    });

    test(
      'reads older v1 backups where end_time, icon, and title keys are absent',
      () {
        final repo = Repository(LocalDb.inMemory());
        repo.ensureMainJournal();
        seed(repo);
        final raw = jsonDecode(
          encodeBackup(buildBackup(repo.db)),
        ) as Map<String, dynamic>;
        for (final row
            in (raw['categories'] as List).cast<Map<String, dynamic>>()) {
          row
            ..remove('end_time')
            ..remove('icon');
        }
        for (final row
            in (raw['journal_entries'] as List).cast<Map<String, dynamic>>()) {
          row.remove('title');
        }

        final contents = readBackup(bytesOf(raw));
        expect(contents.categories, hasLength(2));
        for (final c in contents.categories) {
          expect(c.endTime, isNull);
          expect(c.icon, '');
        }
        expect(contents.journalEntries, hasLength(2));
        for (final e in contents.journalEntries) {
          expect(e.title, '');
        }
      },
    );

    test('validates end_time, icon, and title with exact server rules', () {
      final repo = Repository(LocalDb.inMemory());
      repo.ensureMainJournal();
      seed(repo);
      final base = jsonDecode(
        encodeBackup(buildBackup(repo.db)),
      ) as Map<String, dynamic>;

      Map<String, dynamic> edited(void Function(Map<String, dynamic>) fn) {
        final copy = jsonDecode(jsonEncode(base)) as Map<String, dynamic>;
        fn(copy);
        return copy;
      }

      Map<String, dynamic> first(Map<String, dynamic> b, String table) =>
          (b[table] as List).first as Map<String, dynamic>;

      // Orphan end_time when start_time is null is cleared cleanly.
      final orphan = readBackup(
        bytesOf(
          edited((b) {
            final cat = first(b, 'categories');
            cat['start_time'] = null;
            cat['end_time'] = '09:00';
          }),
        ),
      );
      expect(orphan.categories.first.startTime, isNull);
      expect(orphan.categories.first.endTime, isNull);

      // Invalid values are refused with the standard unreadable message.
      for (final bad in <void Function(Map<String, dynamic>)>[
        (b) => first(b, 'categories')['end_time'] = '25:00',
        (b) => first(b, 'categories')['end_time'] = '8:00',
        (b) => first(b, 'categories')['end_time'] = 830,
        (b) => first(b, 'categories')['icon'] = 'rocket',
        (b) => first(b, 'categories')['icon'] = 12,
        (b) => first(b, 'journal_entries')['title'] = 'x' * 121,
        (b) => first(b, 'journal_entries')['title'] = 'bad\u0000title',
        (b) => first(b, 'journal_entries')['title'] = 42,
      ]) {
        expect(
          () => readBackup(bytesOf(edited(bad))),
          throwsA(
            isA<BackupRefused>()
                .having((e) => e.message, 'message', backupUnreadableMessage)
                .having((e) => e.overLimit, 'overLimit', false),
          ),
        );
      }
    });
  });
}
