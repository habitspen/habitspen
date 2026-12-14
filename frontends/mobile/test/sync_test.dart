// The sync round against a scripted server: uploads in parts, downloads in
// pages, refused rows, restored servers, "update required", and starting
// fresh after the server purged old deletion markers.
import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/core/version.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:sqlite3/sqlite3.dart';

const mon = '2026-03-02';
const dbId = '11111111-1111-4111-8111-111111111111';

Map<String, dynamic> reply({
  int cursor = 0,
  bool more = false,
  String database = dbId,
  String afterRestore = 'resend',
  Map<String, List<Map<String, dynamic>>> changes = const {},
  List<Map<String, dynamic>> rejected = const [],
  String? restart,
}) => {
  'cursor': cursor,
  'more': more,
  'database': {'id': database, 'after_restore': afterRestore},
  'changes': {
    'categories': changes['categories'] ?? [],
    'habits': changes['habits'] ?? [],
    'entries': changes['entries'] ?? [],
    'day_notes': changes['day_notes'] ?? [],
    'journals': changes['journals'] ?? [],
    'journal_prompts': changes['journal_prompts'] ?? [],
    'journal_entries': changes['journal_entries'] ?? [],
  },
  'rejected': rejected,
  'restart': restart,
};

/// A phone whose server answers with [answer], given each request's body.
class Phone {
  Phone(this.answer) {
    api = ApiClient(
      client: MockClient((request) async {
        headers.add(request.headers);
        final body = jsonDecode(request.body) as Map<String, dynamic>;
        requests.add(body);
        final (status, json) = answer(body, requests.length);
        return http.Response(
          jsonEncode(json),
          status,
          headers: {
            'content-type': 'application/json',
            // The server's rate limits say how long to wait.
            if (status == 429) 'retry-after': '1',
          },
        );
      }),
    )..token = 'token';
    sync = SyncService(repository: repo, api: api, onUnauthorized: (_) {});
  }

  final (int, Object) Function(Map<String, dynamic> body, int n) answer;
  final repo = Repository(LocalDb.inMemory());
  late final ApiClient api;
  late final SyncService sync;
  final requests = <Map<String, dynamic>>[];
  final headers = <Map<String, String>>[];

  int uploaded(Map<String, dynamic> body) => [
    for (final t in ['categories', 'habits', 'entries', 'day_notes'])
      (body['changes'][t] as List).length,
  ].reduce((a, b) => a + b);
}

Habit addHabit(Repository repo, [String name = 'Read']) => repo.addHabit(
  name: name,
  kind: HabitKind.check,
  weight: 2,
  weekdays: 127,
  startDate: mon,
);

String day(int i) => DateTime.utc(
  2024,
  1,
  1,
).add(Duration(days: i)).toIso8601String().substring(0, 10);

void main() {
  test('every request says which app and version it is', () async {
    final phone = Phone((_, _) => (200, reply()));
    phone.repo.db.setMeta('database_id', dbId);
    expect(await phone.sync.sync(), isTrue);
    expect(phone.headers.single['X-Habits-Client'], 'android/$appVersion');
  });

  test(
    'a big upload goes up in parts of at most 500 rows, habits first',
    () async {
      late final Phone phone;
      phone = Phone((body, n) => (200, reply(cursor: n)));
      phone.repo.db.setMeta('database_id', dbId);
      final habit = addHabit(phone.repo);
      for (var i = 0; i < 1199; i++) {
        phone.repo.logEntry(habit, day(i), 100);
      }
      expect(phone.repo.pendingChanges, 1200);

      expect(await phone.sync.sync(), isTrue);
      expect(phone.requests.map(phone.uploaded), [500, 500, 200]);
      expect(
        (phone.requests.first['changes']['habits'] as List).single['id'],
        habit.id,
      );
      // Each part carries the cursor the previous reply gave.
      expect(phone.requests.map((r) => r['cursor']), [0, 1, 2]);
      expect(phone.repo.pendingChanges, 0);
    },
  );

  test(
    'a reply that never arrives loses nothing: the same rows go again',
    () async {
      var fail = true;
      final phone = Phone((body, n) {
        if (fail) return (502, {'detail': 'Bad gateway'});
        return (200, reply(cursor: 9));
      });
      phone.repo.db.setMeta('database_id', dbId);
      phone.repo.logEntry(addHabit(phone.repo), mon, 100);

      expect(await phone.sync.sync(), isFalse);
      expect(phone.repo.pendingChanges, 2);
      fail = false;
      expect(await phone.sync.sync(), isTrue);
      expect(phone.requests[1], phone.requests[0]);
      expect(phone.repo.pendingChanges, 0);
    },
  );

  test('a big download comes in pages until the server has no more', () async {
    final phone = Phone((body, n) {
      final page = [
        for (var i = 0; i < 3; i++)
          {
            'id': '00000000-0000-4000-8000-00000000${n}00$i',
            'name': 'Habit $n.$i',
            'kind': 'check',
            'schedule': [
              {'start': mon, 'weekdays': 127},
            ],
            'start_date': mon,
            'updated_at': 1,
          },
      ];
      return (
        200,
        reply(cursor: n * 3, more: n < 3, changes: {'habits': page}),
      );
    });
    phone.repo.db.setMeta('database_id', dbId);
    expect(await phone.sync.sync(), isTrue);
    expect(phone.requests.map((r) => r['cursor']), [0, 3, 6]);
    expect(phone.repo.habits, hasLength(9));
    expect(phone.repo.db.meta('cursor'), '9');
  });

  test('a refused row is never sent again: the server version replaces it, '
      'or it goes when the server has none', () async {
    late final Phone phone;
    phone = Phone((body, n) {
      if (n > 1) return (200, reply(cursor: 5));
      final habits = body['changes']['habits'] as List;
      final entries = body['changes']['entries'] as List;
      final known = habits.indexWhere((h) => h['name'] == 'Renamed');
      final future = entries.indexWhere((e) => e['day'] == '2030-01-01');
      return (
        200,
        reply(
          cursor: 4,
          rejected: [
            {
              'table': 'habits',
              'index': known,
              'reason': 'invalid',
              'message': 'name: too long',
              'server': {...habits[known], 'name': 'Read', 'updated_at': 5},
            },
            {
              'table': 'entries',
              'index': future,
              'reason': 'future_day',
              'message': 'That day is in the future',
              'server': null,
            },
          ],
        ),
      );
    });
    phone.repo.db.setMeta('database_id', dbId);
    final habit = addHabit(phone.repo);
    phone.repo.saveHabit(habit.copyWith(name: 'Renamed'));
    phone.repo.logEntry(habit, '2030-01-01', 100);
    phone.repo.logEntry(habit, mon, 100);

    expect(await phone.sync.sync(), isTrue);
    expect(phone.repo.db.habit(habit.id)!.name, 'Read');
    expect(phone.repo.db.entry(habit.id, '2030-01-01'), isNull);
    expect(phone.repo.db.entry(habit.id, mon), isNotNull);
    expect(phone.repo.pendingChanges, 0);
    expect(
      phone.sync.rejectedNote,
      "2 changes couldn't be saved on the server: name: too long.",
    );

    // An automatic clean sync keeps rejectedNote visible until dismissed or manual sync.
    await phone.sync.sync();
    expect(phone.uploaded(phone.requests.last), 0);
    expect(
      phone.sync.rejectedNote,
      "2 changes couldn't be saved on the server: name: too long.",
    );
    phone.sync.dismissRejectedNote();
    expect(phone.sync.rejectedNote, isNull);
  });

  test(
    'a refused row changed again meanwhile keeps the newer change',
    () async {
      late final Phone phone;
      late Habit habit;
      phone = Phone((body, n) {
        // While the reply travels, the habit is edited again on the phone.
        phone.repo.saveHabit(
          phone.repo.db.habit(habit.id)!.copyWith(name: 'Newer'),
        );
        return (
          200,
          reply(
            rejected: [
              {
                'table': 'habits',
                'index': 0,
                'reason': 'invalid',
                'message': 'x',
                'server': null,
              },
            ],
          ),
        );
      });
      phone.repo.db.setMeta('database_id', dbId);
      habit = addHabit(phone.repo);
      await phone.sync.sync();
      expect(phone.repo.db.habit(habit.id)!.name, 'Newer');
      expect(phone.repo.pendingChanges, 1);
    },
  );

  group('a server restored from a backup', () {
    Phone restored(String afterRestore) {
      final phone = Phone((body, n) {
        return (
          200,
          reply(
            database: '22222222-2222-4222-8222-222222222222',
            afterRestore: afterRestore,
            cursor: 3,
          ),
        );
      });
      final repo = phone.repo;
      repo.db.setMeta('database_id', dbId);
      repo.db.setMeta('cursor', '40');
      final synced = addHabit(repo, 'Synced');
      repo.db.markUploaded(repo.db.dirtyRows());
      repo.logEntry(synced, mon, 100); // never sent
      return phone;
    }

    test('to its latest moment: the phone sends everything it holds', () async {
      final phone = restored('resend');
      expect(await phone.sync.sync(), isTrue);
      // The first request found the new database; then everything went up
      // again from the start.
      expect(phone.requests.map((r) => r['cursor']), [40, 0]);
      expect(phone.uploaded(phone.requests[1]), 2);
      expect(phone.repo.habits.map((h) => h.name), ['Synced']);
      expect(phone.repo.db.meta('database_id'), startsWith('2222'));
    });

    test(
      'to an earlier time: the phone keeps only what it never sent',
      () async {
        final phone = restored('discard');
        expect(await phone.sync.sync(), isTrue);
        expect(phone.requests.map((r) => r['cursor']), [40, 0]);
        final second = phone.requests[1]['changes'] as Map<String, dynamic>;
        expect((second['entries'] as List), hasLength(1));
        expect((second['habits'] as List), isEmpty);
        // The confirmed habit is gone until the server sends its own version.
        expect(phone.repo.habits, isEmpty);
      },
    );
  });

  test('"too many requests": the phone waits as long as the server says, '
      'then goes on by itself', () async {
    var limited = true;
    final phone = Phone(
      (body, n) => limited
          ? (429, {'detail': 'Too many requests. Try again in 1 second.'})
          : (200, reply(cursor: 5)),
    );
    phone.repo.db.setMeta('database_id', dbId);
    phone.repo.logEntry(addHabit(phone.repo), mon, 100);

    expect(await phone.sync.sync(), isFalse);
    expect(phone.sync.lastError, 'Too many requests. Try again in 1 second.');
    expect(phone.sync.offline, isFalse);
    // Edits meanwhile send nothing until the wait is over.
    phone.repo.logEntry(addHabit(phone.repo, 'Walk'), mon, 100);
    expect(await phone.sync.sync(), isFalse);
    expect(phone.requests, hasLength(1));
    expect(
      phone.sync.lastError,
      'The server asked to wait. Syncing again in 1 second.',
    );

    limited = false;
    await Future<void>.delayed(const Duration(milliseconds: 1300));
    expect(phone.requests, hasLength(2));
    expect(phone.uploaded(phone.requests[1]), 4);
    expect(phone.repo.pendingChanges, 0);
    expect(phone.sync.lastError, isNull);
    phone.sync.dispose();
  });

  test('"update required" pauses syncing; the app keeps working', () async {
    var outdated = true;
    final phone = Phone((body, n) {
      if (outdated) {
        return (
          426,
          {
            'detail': 'Update required. Install the latest version of Habits Pen to keep syncing.',
            'code': 'app_outdated',
          },
        );
      }
      return (200, reply());
    });
    phone.repo.db.setMeta('database_id', dbId);
    final habit = addHabit(phone.repo);
    phone.repo.logEntry(habit, mon, 100);

    expect(await phone.sync.sync(), isFalse);
    expect(phone.sync.outdated, isTrue);
    expect(phone.sync.offline, isFalse);
    expect(phone.repo.pendingChanges, 2); // kept for after the update
    expect(phone.repo.dayView(mon).score, 100.0);

    outdated = false; // the app was updated
    expect(await phone.sync.sync(), isTrue);
    expect(phone.sync.outdated, isFalse);
    expect(phone.repo.pendingChanges, 0);
  });

  group('deleted means deleted', () {
    List<Map<String, dynamic>> sent(Map<String, dynamic> body, String t) =>
        (body['changes'][t] as List).cast<Map<String, dynamic>>();

    test('a deletion keeps no text, and a habit takes its log along', () {
      final repo = Repository(LocalDb.inMemory());
      final habit = repo.addHabit(
        name: 'Secret',
        kind: HabitKind.percent,
        weight: 3,
        weekdays: 5,
        startDate: mon,
        description: 'secret description',
        reminderTime: '07:30',
        color: 'green',
      );
      repo.logEntry(habit, mon, 40, note: 'secret note');
      repo.setDayNote(mon, 'secret day');
      repo.deleteHabit(repo.db.habit(habit.id)!);
      repo.setDayNote(mon, '');

      final stored = repo.db.habit(habit.id)!;
      expect(stored.deleted, isTrue);
      expect(stored.name, '');
      expect(stored.description, '');
      expect(stored.reminderTime, isNull);
      expect(stored.kind, HabitKind.percent);
      final entry = repo.db.entry(habit.id, mon)!;
      expect((entry.deleted, entry.note, entry.value), (true, '', 0));
      expect(repo.db.dayNote(mon)!.note, '');
      final json = jsonEncode(repo.db.dirtyRows().toJson());
      expect(json.contains('secret'), isFalse, reason: json);
    });

    test('rows the server has had go up as "known", new ones do not', () async {
      final phone = Phone((body, n) => (200, reply(cursor: n)));
      phone.repo.db.setMeta('database_id', dbId);
      final old = addHabit(phone.repo, 'Old');
      expect(await phone.sync.sync(), isTrue);
      phone.repo.saveHabit(
        phone.repo.db.habit(old.id)!.copyWith(name: 'Edited'),
      );
      final made = addHabit(phone.repo, 'New');
      expect(await phone.sync.sync(), isTrue);
      final habits = sent(phone.requests.last, 'habits');
      expect(
        {for (final h in habits) h['id']: h['known']},
        {old.id: true, made.id: null},
      );
    });

    test('a phone behind the purge starts fresh: its own changes stay, '
        'what was deleted elsewhere goes', () async {
      final kept = Habit.fromJson({
        'id': 'a0000000-0000-4000-8000-000000000001',
        'name': 'Kept',
        'kind': 'check',
        'schedule': [
          {'start': mon, 'weekdays': 127},
        ],
        'start_date': mon,
        'updated_at': 1000,
      });
      final gone = Habit.fromJson({
        ...kept.toJson(),
        'id': 'a0000000-0000-4000-8000-000000000002',
        'name': 'Deleted elsewhere',
      });
      final edited = Habit.fromJson({
        ...kept.toJson(),
        'id': 'a0000000-0000-4000-8000-000000000003',
        'name': 'Edited here',
      });
      late final Phone phone;
      phone = Phone((body, n) {
        if (n == 1) return (200, reply(restart: 'purged'));
        expect(body['cursor'], 0);
        final habits = sent(body, 'habits');
        final index = habits.indexWhere((h) => h['id'] == edited.id);
        return (
          200,
          reply(
            cursor: 50,
            changes: {
              'habits': [
                kept.toJson(),
                habits.firstWhere((h) => h['known'] == null),
              ],
            },
            rejected: [
              {
                'table': 'habits',
                'index': index,
                'reason': 'purged',
                'message': 'It was deleted on another device',
                'server': null,
              },
            ],
          ),
        );
      });
      final db = phone.repo.db
        ..setMeta('database_id', dbId)
        ..setMeta('cursor', '40');
      for (final h in [kept, gone, edited]) {
        db.applyRemoteHabit(h);
      }
      phone.repo.saveHabit(
        db.habit(edited.id)!.copyWith(name: 'Edited offline'),
      );
      final made = addHabit(phone.repo, 'Made offline');

      expect(await phone.sync.sync(), isTrue);
      expect(phone.requests, hasLength(2));
      expect(phone.uploaded(phone.requests.first), 2); // sent, but not saved
      final second = sent(phone.requests[1], 'habits');
      expect(
        {for (final h in second) h['id']: h['known']},
        {edited.id: true, made.id: null},
      );
      expect([for (final h in db.habits()) h.name]..sort(), [
        'Kept',
        'Made offline',
      ]);
      expect(db.habit(gone.id), isNull);
      expect(db.habit(edited.id), isNull);
      expect(db.meta('cursor'), '50');
      expect(db.meta('fresh_start'), isNull);
      expect(
        phone.sync.rejectedNote,
        "1 change couldn't be saved on the server: It was deleted on another device.",
      );
    });

    test(
      'an interrupted fresh start keeps everything on screen until it ends',
      () async {
        final gone = Habit.fromJson({
          'id': 'a0000000-0000-4000-8000-000000000002',
          'name': 'Deleted elsewhere',
          'kind': 'check',
          'schedule': [
            {'start': mon, 'weekdays': 127},
          ],
          'start_date': mon,
          'updated_at': 1000,
        });
        var offline = false;
        late final Phone phone;
        phone = Phone((body, n) {
          if (offline) {
            return (503, {'detail': 'The server is busy. Try again soon.'});
          }
          if (n == 1) return (200, reply(restart: 'purged'));
          if (n == 2) {
            offline = true;
            return (200, reply(cursor: 7, more: true));
          }
          return (200, reply(cursor: 9));
        });
        final db = phone.repo.db
          ..setMeta('database_id', dbId)
          ..setMeta('cursor', '40');
        db.applyRemoteHabit(gone);

        expect(await phone.sync.sync(), isFalse);
        expect(db.habit(gone.id)!.deleted, isFalse); // still shown meanwhile
        expect(db.meta('fresh_start'), '1');
        expect(db.meta('cursor'), '7');

        offline = false;
        expect(await phone.sync.sync(), isTrue);
        expect(phone.requests.last['cursor'], 7);
        expect(db.habit(gone.id), isNull);
        expect(db.meta('fresh_start'), isNull);
      },
    );

    test(
      'deleting something already purged is not reported as a problem',
      () async {
        final phone = Phone((body, n) {
          final habits = sent(body, 'habits');
          return (
            200,
            reply(
              cursor: 3,
              rejected: [
                for (var i = 0; i < habits.length; i++)
                  {
                    'table': 'habits',
                    'index': i,
                    'reason': 'purged',
                    'message': 'It was deleted on another device',
                    'server': null,
                  },
              ],
            ),
          );
        });
        final db = phone.repo.db..setMeta('database_id', dbId);
        db.applyRemoteHabit(
          Habit.fromJson({
            'id': 'a0000000-0000-4000-8000-000000000004',
            'name': 'Old',
            'kind': 'check',
            'schedule': [
              {'start': mon, 'weekdays': 127},
            ],
            'start_date': mon,
            'updated_at': 1000,
          }),
        );
        phone.repo.deleteHabit(
          db.habit('a0000000-0000-4000-8000-000000000004')!,
        );
        expect(await phone.sync.sync(), isTrue);
        expect(sent(phone.requests.single, 'habits').single['known'], isTrue);
        expect(phone.sync.rejectedNote, isNull);
        expect(db.habit('a0000000-0000-4000-8000-000000000004'), isNull);
      },
    );

    test('a phone database from 1.2 gets the "known" flag, and its deletions '
        'lose their text', () {
      final dir = Directory.systemTemp.createTempSync('habits-v1-');
      final path = '${dir.path}/habits.db';
      final raw = sqlite3.open(path);
      raw.execute(LocalDb.version1Schema);
      raw.execute(
        "INSERT INTO habits VALUES ('h1', NULL, 'Secret', 'desc', 'check', 3, "
        "'[{\"start\":\"$mon\",\"weekdays\":5}]', '07:30', 'green', 2, '$mon', "
        "NULL, 1000, 1, 0), ('h2', 'c1', 'Synced', '', 'check', 2, "
        "'[{\"start\":\"$mon\",\"weekdays\":127}]', NULL, 'blue', 0, '$mon', "
        "NULL, 1000, 0, 0), ('h3', NULL, 'Waiting', '', 'check', 2, "
        "'[{\"start\":\"$mon\",\"weekdays\":127}]', NULL, 'blue', 0, '$mon', "
        "NULL, 1000, 0, 1)",
      );
      raw.execute(
        "INSERT INTO entries VALUES ('h1', '$mon', 100, 'secret note', 1000, 0, 0)",
      );
      raw.execute(
        "INSERT INTO categories VALUES ('c1', 'Fajr', 'gray', 0, 1000, 0, 0)",
      );
      raw.userVersion = 1;
      raw.close();

      final db = LocalDb.open(path);
      // Version 3 (1.6.0): collections have a start time, none at first.
      // Version 5 (2.0.0): collections have weekdays, sound and vibration.
      final c1 = db.category('c1')!;
      expect(
        (c1.startTime, c1.weekdays, c1.sound, c1.vibration),
        (null, 127, 'chime', 'pulse'),
      );
      db.putCategory(
        c1.copyWith(
          startTime: '05:20',
          weekdays: 31,
          sound: 'sunrise',
          vibration: 'heartbeat',
        ),
        dirty: true,
      );
      final c1After = db.category('c1')!;
      expect(
        (c1After.startTime, c1After.weekdays, c1After.sound, c1After.vibration),
        ('05:20', 31, 'sunrise', 'heartbeat'),
      );
      final habit = db.habit('h1')!;
      expect(
        (habit.name, habit.description, habit.reminderTime),
        ('', '', null),
      );
      expect(habit.schedule.single.weekdays, 127);
      // Version 4 (1.9.0): icon, tile_size, and backfilled category_ids.
      expect((habit.icon, habit.tileSize), ('', 'compact'));
      expect(habit.categoryIds, isEmpty);
      final h2 = db.habit('h2')!;
      expect((h2.icon, h2.tileSize, h2.categoryId), ('', 'compact', 'c1'));
      expect(h2.categoryIds, ['c1']);
      final entry = db.entry('h1', mon)!;
      expect((entry.deleted, entry.note), (true, ''));
      db.putHabit(h2.copyWith(name: 'Touched'), dirty: true);
      // h3 was never confirmed: new. c1 had synced, as h2 had.
      expect(db.dirtyRows().known, {'c:c1', 'h:h2'});
      db.close();
      dir.deleteSync(recursive: true);
    });

    test('tile_size, icon and category_ids upload, download, default and blank cleanly', () async {
      final phone = Phone((body, n) {
        return (
          200,
          reply(
            cursor: n,
            changes: {
              'habits': [
                // Server row with all new fields.
                {
                  'id': 'b0000000-0000-4000-8000-000000000001',
                  'category_id': 'r1',
                  'category_ids': ['r1', 'r2'],
                  'name': 'From web',
                  'kind': 'check',
                  'icon': 'water',
                  'tile_size': 'wide',
                  'schedule': [
                    {'start': mon, 'weekdays': 127},
                  ],
                  'start_date': mon,
                  'updated_at': 10,
                },
                // Older server row omitting new fields: defaults cleanly.
                {
                  'id': 'b0000000-0000-4000-8000-000000000002',
                  'category_id': 'r1',
                  'name': 'Legacy server',
                  'kind': 'check',
                  'schedule': [
                    {'start': mon, 'weekdays': 127},
                  ],
                  'start_date': mon,
                  'updated_at': 10,
                },
              ],
            },
          ),
        );
      });
      phone.repo.db.setMeta('database_id', dbId);
      final local = phone.repo.addHabit(
        name: 'Local wide',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: mon,
        icon: 'run',
        tileSize: 'wide',
        categoryIds: const ['r1', 'r2'],
      );
      expect(await phone.sync.sync(), isTrue);

      final uploadedHabit = sent(phone.requests.single, 'habits').single;
      expect(uploadedHabit['icon'], 'run');
      expect(uploadedHabit['tile_size'], 'wide');
      expect(uploadedHabit['category_id'], 'r1');
      expect(uploadedHabit['category_ids'], ['r1', 'r2']);

      final fromWeb = phone.repo.db.habit(
        'b0000000-0000-4000-8000-000000000001',
      )!;
      expect(
        (fromWeb.icon, fromWeb.tileSize, fromWeb.categoryId),
        ('water', 'wide', 'r1'),
      );
      expect(fromWeb.categoryIds, ['r1', 'r2']);
      final legacy = phone.repo.db.habit(
        'b0000000-0000-4000-8000-000000000002',
      )!;
      expect(
        (legacy.icon, legacy.tileSize, legacy.categoryId),
        ('', 'compact', 'r1'),
      );
      expect(legacy.categoryIds, ['r1']);

      // Deleting blanks new fields too.
      phone.repo.deleteHabit(phone.repo.db.habit(local.id)!);
      final deleted = phone.repo.db.habit(local.id)!;
      expect(
        (deleted.deleted, deleted.icon, deleted.tileSize),
        (true, '', 'compact'),
      );
      expect(deleted.categoryIds, isEmpty);
    });
  });

  test('uploads split by size as well as by rows', () {
    final repo = Repository(LocalDb.inMemory());
    final habit = addHabit(repo);
    for (var i = 0; i < 300; i++) {
      repo.logEntry(habit, day(i), 100, note: 'x' * 4000);
    }
    final parts = repo.db.dirtyRows().split();
    expect(parts.length, greaterThan(1));
    for (final part in parts) {
      expect(
        utf8.encode(jsonEncode(part.toJson())).length,
        lessThan(600 * 1024),
      );
    }
    expect(parts.map((p) => p.count).reduce((a, b) => a + b), 301);
  });

  test('in-flight sync response after stop() + wipe() never contaminates DB', () async {
    final gate = Completer<http.Response>();
    final repo = Repository(LocalDb.inMemory());
    final api = ApiClient(client: MockClient((request) => gate.future))
      ..token = 'account-a-token';
    final sync = SyncService(
      repository: repo,
      api: api,
      onUnauthorized: (_) {},
    );
    repo.db.setMeta('database_id', dbId);

    // Start sync round for Account A; it pauses awaiting the server.
    final inFlight = sync.sync();
    expect(sync.syncing, isTrue);

    // Sign out / wipe DB while the request is still in flight.
    sync.stop();
    api.token = null;
    repo.db.wipe();

    // Server reply for Account A arrives late with habits, entries, and cursor.
    gate.complete(
      http.Response(
        jsonEncode(
          reply(
            cursor: 42,
            changes: {
              'habits': [
                {
                  'id': 'a0000000-0000-4000-8000-000000000099',
                  'name': 'Account A Secret',
                  'kind': 'check',
                  'schedule': [
                    {'start': mon, 'weekdays': 127},
                  ],
                  'start_date': mon,
                  'updated_at': 1000,
                },
              ],
              'entries': [
                {
                  'habit_id': 'a0000000-0000-4000-8000-000000000099',
                  'day': mon,
                  'value': 100,
                  'note': 'secret',
                  'updated_at': 1000,
                },
              ],
            },
          ),
        ),
        200,
        headers: {'content-type': 'application/json'},
      ),
    );

    expect(await inFlight, isFalse);
    expect(repo.habits, isEmpty);
    expect(repo.db.entriesOn(mon), isEmpty);
    expect(repo.db.meta('cursor'), isNull);
    sync.dispose();
  });

  test('rejectedNote persists across clean automatic syncs until dismissed or manual sync', () async {
    var round = 0;
    final phone = Phone((body, n) {
      round++;
      if (round == 1) {
        return (
          200,
          reply(
            cursor: 1,
            rejected: [
              {
                'table': 'habits',
                'index': 0,
                'reason': 'invalid',
                'message': 'name: too long',
                'server': null,
              },
            ],
          ),
        );
      }
      return (200, reply(cursor: round));
    });
    phone.repo.db.setMeta('database_id', dbId);
    addHabit(phone.repo);

    expect(await phone.sync.sync(), isTrue);
    expect(phone.sync.rejectedNote, isNotNull);

    // Next automatic clean sync preserves rejectedNote.
    expect(await phone.sync.sync(), isTrue);
    expect(phone.sync.rejectedNote, isNotNull);

    // Manual "Sync now" clears it when the clean round succeeds.
    expect(await phone.sync.sync(manual: true), isTrue);
    expect(phone.sync.rejectedNote, isNull);
    phone.sync.dispose();
  });

  test(
    '426 outdated stops periodic timer and survives subsequent offline errors',
    () async {
      var mode = '426';
      final repo = Repository(LocalDb.inMemory());
      final api = ApiClient(
        client: MockClient((request) async {
          if (mode == 'offline') {
            throw const SocketException('Network unreachable');
          }
          if (mode == '426') {
            return http.Response(
              jsonEncode({
                'detail': 'Update required.',
                'code': 'app_outdated',
              }),
              426,
              headers: {'content-type': 'application/json'},
            );
          }
          return http.Response(
            jsonEncode(reply(cursor: 2)),
            200,
            headers: {'content-type': 'application/json'},
          );
        }),
      )..token = 'token';
      final sync = SyncService(
        repository: repo,
        api: api,
        onUnauthorized: (_) {},
      );
      repo.db.setMeta('database_id', dbId);

      sync.start();
      // Wait for the initial sync() kicked off by start().
      await Future<void>.delayed(Duration.zero);
      await Future<void>.delayed(Duration.zero);

      expect(sync.outdated, isTrue);
      expect(sync.hasPeriodicTimer, isFalse);

      // Offline error while outdated must NOT clear outdated.
      mode = 'offline';
      expect(await sync.sync(manual: true), isFalse);
      expect(sync.outdated, isTrue);
      expect(sync.offline, isTrue);
      expect(sync.hasPeriodicTimer, isFalse);

      // A successful 200 clears outdated and resumes periodic syncing.
      mode = '200';
      expect(await sync.sync(manual: true), isTrue);
      expect(sync.outdated, isFalse);
      expect(sync.hasPeriodicTimer, isTrue);
      sync.stop();
      sync.dispose();
    },
  );

  test('journals upload before journal_entries, today is sent, plan is stored, and plan_limit refusal shows reason', () async {
    final realClock = clock;
    clock = () => DateTime(2026, 12, 8, 12);
    addTearDown(() => clock = realClock);

    late final Phone phone;
    var reqNum = 0;
    phone = Phone((body, n) {
      reqNum = n;
      expect(body['today'], '2026-12-08');
      if (n == 1) {
        final journals = body['changes']['journals'] as List;
        final entries = body['changes']['journal_entries'] as List;
        expect(journals, hasLength(1));
        expect(entries, hasLength(1));
        return (
          200,
          {
            ...reply(
              cursor: 10,
              changes: {
                'journals': [
                  {
                    'id': 'j-main',
                    'name': 'Journal',
                    'color': 'orange',
                    'is_main': true,
                    'position': 0,
                    'updated_at': 500,
                    'deleted': false,
                  },
                ],
              },
              rejected: [
                {
                  'table': 'journals',
                  'index': 0,
                  'reason': 'plan_limit',
                  'message': 'The free plan includes 1 journal. Upgrade to Pro for up to 8.',
                  'server': null,
                },
              ],
            ),
          },
        );
      }
      return (200, reply(cursor: 10));
    });

    phone.repo.db.setMeta('database_id', dbId);
    // Seed a dirty journal and dirty journal entry
    phone.repo.db.putJournal(
      const Journal(
        id: 'j-extra',
        name: 'Work',
        color: 'blue',
        isMain: false,
        updatedAt: 100,
      ),
      dirty: true,
    );
    phone.repo.db.putJournalEntry(
      const JournalEntry(
        id: 'je-1',
        day: '2026-12-08',
        entryAt: 1000,
        body: 'Hello',
        journalId: 'j-extra',
        updatedAt: 100,
      ),
      dirty: true,
    );

    expect(await phone.sync.sync(), isTrue);
    expect(reqNum, 1);
    expect(phone.repo.db.journal('j-extra'), isNull);
    expect(phone.repo.mainJournal?.id, 'j-main');
    expect(
      phone.sync.rejectedNote,
      "1 change couldn't be saved on the server: "
      'The free plan includes 1 journal. Upgrade to Pro for up to 8.',
    );
  });
}
