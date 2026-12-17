import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

/// Weak phones (17 Dec 2026): a sync round with nothing new, or one that
/// only brings back the phone's own upload, must not make the screens
/// rebuild every figure from the whole history; and the database file is
/// opened in the cheap-to-write WAL mode.
const _dbId = '44444444-4444-4444-8444-444444444444';
const _tables = [
  'categories',
  'habits',
  'entries',
  'day_notes',
  'journals',
  'journal_prompts',
  'journal_entries',
];

/// A server like the real one: it keeps every uploaded row and sends it
/// back in the same reply (its revision is past the phone's cursor), plus
/// whatever [extra] holds for the next reply.
class _EchoServer {
  var cursor = 0;
  final extra = <String, List<Map<String, dynamic>>>{};
  var rounds = 0;

  http.Client get client => MockClient((request) async {
    rounds++;
    final body = jsonDecode(request.body) as Map<String, dynamic>;
    final sent = body['changes'] as Map<String, dynamic>;
    cursor++;
    final reply = {
      'database': {'id': _dbId},
      'cursor': cursor,
      'more': false,
      'rejected': const [],
      'changes': {
        for (final t in _tables) t: [...?sent[t] as List?, ...?extra[t]],
      },
    };
    extra.clear();
    return http.Response(
      jsonEncode(reply),
      200,
      headers: {'content-type': 'application/json'},
    );
  });
}

void main() {
  const day = '2026-12-10';
  late LocalDb db;
  late Repository repo;
  late _EchoServer server;
  late SyncService sync;
  late Habit habit;
  var notified = 0;

  setUp(() {
    db = LocalDb.inMemory()..setMeta('database_id', _dbId);
    repo = Repository(db);
    habit = repo.addHabit(
      name: 'Read',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: addDays(day, -30),
    );
    for (var d = addDays(day, -30); d.compareTo(day) < 0; d = addDays(d, 1)) {
      repo.logEntry(habit, d, 100);
    }
    server = _EchoServer();
    final api = ApiClient(client: server.client)..token = 'token';
    sync = SyncService(repository: repo, api: api, onUnauthorized: (_) {});
    notified = 0;
    repo.addListener(() => notified++);
  });

  tearDown(() => sync.dispose());

  test('a round that only brings back the phone\'s own upload, or nothing, '
      'keeps every figure', () async {
    expect(await sync.sync(), isTrue); // uploads the habit and its log
    expect(repo.pendingChanges, 0);

    // What Today reads: worked out once, then kept.
    repo.habitStats(day);
    repo.dayView(day);
    final revision = repo.revision;
    final stats = repo.habitStats(day);
    notified = 0;

    // A tick, then its round: the reply holds the same entry back.
    repo.logEntry(habit, day, 100);
    expect(notified, 1);
    final afterTick = repo.revision;
    final statsAfterTick = repo.habitStats(day);
    expect(await sync.sync(), isTrue);
    expect(repo.pendingChanges, 0);
    expect(notified, 1, reason: 'the echoed entry is no change');
    expect(repo.revision, afterTick);
    expect(identical(repo.habitStats(day), statsAfterTick), isTrue);

    // The one-a-minute round with nothing new.
    expect(await sync.sync(), isTrue);
    expect(notified, 1);
    expect(repo.revision, afterTick);
    expect(afterTick, revision + 1);
    expect(identical(stats, statsAfterTick), isFalse);
  });

  test('a change made on another device still reaches the screens', () async {
    expect(await sync.sync(), isTrue);
    repo.habitStats(day);
    notified = 0;
    final revision = repo.revision;

    server.extra['entries'] = [
      Entry(
        habitId: habit.id,
        day: day,
        value: 100,
        updatedAt: 1 << 50,
      ).toJson(),
    ];
    expect(await sync.sync(), isTrue);
    expect(notified, 1);
    expect(repo.revision, greaterThan(revision));
    expect(repo.dayView(day).items.single.entry?.value, 100);
    expect(repo.habitStats(day)[habit.id]!.currentStreak, 31);
  });

  test('sync bookkeeping is not counted as a change on screen', () {
    final before = db.writeCount;
    final all = db.allWrites;
    db.setMeta('cursor', '12');
    db.transaction(() => db.setMeta('cursor', '13'));
    db.markUploaded(db.dirtyRows());
    db.startFresh();
    expect(db.writeCount, before);
    expect(db.allWrites, greaterThan(all));

    // The same row again: nothing changes. A different one counts.
    final stored = db.dirtyRows();
    expect(stored.entries, isEmpty);
    final entry = Entry(habitId: habit.id, day: day, value: 40, updatedAt: 9);
    db.applyRemoteEntry(entry);
    expect(db.writeCount, before + 1);
    db.applyRemoteEntry(entry);
    expect(db.writeCount, before + 1);
    db.applyRemoteEntry(
      Entry(habitId: habit.id, day: day, value: 60, updatedAt: 10),
    );
    expect(db.writeCount, before + 2);
    expect(db.values()[habit.id]![day], 60);
  });

  test('the database file uses write-ahead logging', () {
    final dir = Directory.systemTemp.createTempSync('hp_wal_test_');
    final file = LocalDb.open('${dir.path}/habits.db');
    addTearDown(() {
      file.close();
      dir.deleteSync(recursive: true);
    });
    final repo = Repository(file);
    final h = repo.addHabit(
      name: 'Walk',
      kind: HabitKind.check,
      weight: 1,
      weekdays: 127,
      startDate: day,
    );
    repo.logEntry(h, day, 100);
    expect(File('${dir.path}/habits.db-wal').existsSync(), isTrue);
    expect(file.values()[h.id]![day], 100);
  });

  test('big replies decode on another isolate, the same as here', () async {
    final rows = [
      for (var i = 0; i < 3000; i++)
        {'habit_id': 'h$i', 'day': day, 'value': i % 101, 'note': 'n'},
    ];
    final bytes = Uint8List.fromList(utf8.encode(jsonEncode({'rows': rows})));
    expect(bytes.length, greaterThan(largeReplyBytes));
    expect(await decodeJsonBody(bytes), {'rows': rows});
    final broken = Uint8List.fromList([...bytes]..removeLast());
    await expectLater(decodeJsonBody(broken), throwsFormatException);
  });

  test('a memory warning keeps every figure the same', () {
    final stats = repo.habitStats(day);
    final view = repo.dayView(addDays(day, -1));
    final scores = repo.scores(addDays(day, -14), day);
    repo.trimMemory();
    expect(
      repo.habitStats(day)[habit.id]!.currentStreak,
      stats[habit.id]!.currentStreak,
    );
    expect(repo.dayView(addDays(day, -1)).score, view.score);
    expect(repo.dayView(addDays(day, -1)).done, view.done);
    expect(
      [for (final p in repo.scores(addDays(day, -14), day)) p.score],
      [for (final p in scores) p.score],
    );
  });
}
