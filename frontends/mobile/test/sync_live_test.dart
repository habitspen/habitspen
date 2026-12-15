// Sync against a real, running backend. Skipped unless one is given:
//
//   flutter test test/sync_live_test.dart \
//     --dart-define=HABITS_TEST_API=http://127.0.0.1:8000 \
//     --dart-define=HABITS_TEST_EMAIL=test@example.com \
//     --dart-define=HABITS_TEST_PASSWORD=...
//
// Use a throwaway account: the tests create and delete data.
import 'dart:convert';
import 'dart:io';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/core/version.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';
import 'package:http/http.dart' as http;

const apiUrl = String.fromEnvironment('HABITS_TEST_API');
const email = String.fromEnvironment('HABITS_TEST_EMAIL');
const password = String.fromEnvironment('HABITS_TEST_PASSWORD');
// For simulating a restore from a backup (scripts/test_live_sync.py).
const python = String.fromEnvironment('HABITS_TEST_PYTHON');
const script = String.fromEnvironment('HABITS_TEST_SCRIPT');
const database = String.fromEnvironment('HABITS_TEST_DATABASE');

/// The password of the throwaway accounts the runner creates ("account").
const throwawayPassword = 'throwaway-test-password';

/// Runs the runner's restore simulation: "snapshot", or "restore" with
/// "resend" or "discard"; or "account" with an email, which creates a
/// throwaway account (password [throwawayPassword]); or "token" with an
/// email, which returns the secret of the newest confirmation link emailed
/// to it. Returns what the runner printed.
Future<String> simulate(String action, [String? mode]) async {
  final result = await Process.run(
    python,
    [script, '--simulate', action, ?mode],
    environment: {'HABITS_DATABASE_URL': database},
  );
  expect(result.exitCode, 0, reason: '${result.stdout}${result.stderr}');
  return '${result.stdout}'.trim();
}

/// One simulated phone: its own database, session and sync service.
class Phone {
  Phone() {
    sync = SyncService(
      repository: repo,
      api: api,
      onUnauthorized: (_) => signedOut = true,
    );
  }

  final repo = Repository(LocalDb.inMemory());
  final api = ApiClient()..baseUrl = apiUrl;
  late final SyncService sync;
  bool signedOut = false;

  Future<void> login({
    String accountEmail = email,
    String accountPassword = password,
  }) async {
    final result = await api.login(accountEmail, accountPassword, 'Test phone');
    api.token = result['token'] as String;
  }

  Map<String, String> get _headers => {
    'Authorization': 'Bearer ${api.token}',
    'X-Habits-Client': clientName,
    'Content-Type': 'application/json',
  };

  Future<dynamic> get(String path) async {
    final response = await http.get(
      Uri.parse('$apiUrl/api$path'),
      headers: _headers,
    );
    expect(response.statusCode, 200, reason: response.body);
    return jsonDecode(response.body);
  }

  /// A request as some other app would send it, e.g. an older version.
  Future<Map<String, dynamic>> post(String path, Object body) async {
    final response = await http.post(
      Uri.parse('$apiUrl/api$path'),
      headers: _headers,
      body: jsonEncode(body),
    );
    expect(response.statusCode, 200, reason: response.body);
    return jsonDecode(response.body) as Map<String, dynamic>;
  }

  /// The server's habits, by name.
  Future<Map<String, Map<String, dynamic>>> serverHabits() async => {
    for (final h in (await get('/habits') as List).cast<Map<String, dynamic>>())
      h['name'] as String: h,
  };
}

void main() {
  final skip = apiUrl.isEmpty
      ? 'no backend given (see the top of this file)'
      : null;
  final today = todayString();
  final yesterday = addDays(today, -1);

  test('a wrong password is reported as such', () async {
    final api = ApiClient()..baseUrl = apiUrl;
    await expectLater(
      api.login(email, 'definitely wrong', 'Test phone'),
      throwsA(isA<ApiException>().having((e) => e.status, 'status', 401)),
    );
  }, skip: skip);

  test(
    'an unreachable server is reported as offline, and nothing is lost',
    () async {
      final phone = Phone()..api.baseUrl = 'http://127.0.0.1:9';
      phone.api.token = 'anything';
      final habit = phone.repo.addHabit(
        name: 'Offline',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      phone.repo.logEntry(habit, today, 100);

      expect(await phone.sync.sync(), isFalse);
      expect(phone.sync.offline, isTrue);
      expect(phone.repo.pendingChanges, 2);
      expect(phone.repo.dayView(today).score, 100.0); // still fully usable
    },
    skip: skip,
  );

  test('the phone of a deleted account is signed out and emptied', () async {
    // The whole app is used here. Its sign-in token goes to a stand-in for
    // Android's encrypted storage. (Not TestWidgetsFlutterBinding, which
    // would answer every real request with a 400.)
    FlutterSecureStorage.setMockInitialValues({});
    const gone = 'deleted.phone@example.com';
    await simulate('account', gone);

    // The app as on the phone, signed in, with data synced to the server.
    final app = AppController(
      repository: Repository(LocalDb.inMemory()),
      api: ApiClient(),
      reminders: Reminders(),
    );
    addTearDown(app.sync.stop);
    await app.login(apiUrl, gone, throwawayPassword);
    app.repository.addCategory('Synced before');
    // Signing in starts a round of its own; this one runs once it's done.
    var synced = false;
    for (var i = 0; i < 200 && !synced; i++) {
      synced = await app.sync.sync();
      if (!synced) {
        await Future<void>.delayed(const Duration(milliseconds: 100));
      }
    }
    expect(synced, isTrue);
    expect(app.repository.pendingChanges, 0);

    // Another device (the web app, say) deletes the account.
    final web = ApiClient()..baseUrl = apiUrl;
    web.token =
        (await web.login(gone, throwawayPassword, 'Web'))['token'] as String;
    await web.deleteAccount(throwawayPassword);

    // Meanwhile the phone made one more change; then it syncs.
    app.repository.addCategory('Made after');
    expect(await app.sync.sync(), isFalse);
    // Signing out runs after the refused round; a busy CI machine once took
    // longer than a fixed 100 ms, so wait for it (at most 10 s).
    for (var i = 0; i < 100 && app.signedIn; i++) {
      await Future<void>.delayed(const Duration(milliseconds: 100));
    }

    expect(app.signedIn, isFalse);
    expect(app.notice, AppController.accountDeletedNotice);
    expect(app.api.token, isNull);
    expect(app.repository.categories, isEmpty);
    expect(app.repository.pendingChanges, 0);
    expect(app.repository.db.meta('user_email'), isNull);
    expect(app.repository.db.meta('server_url'), apiUrl); // kept for next time
    // And the account is gone from the server.
    await expectLater(
      app.login(apiUrl, gone, throwawayPassword),
      throwsA(isA<ApiException>().having((e) => e.status, 'status', 401)),
    );
  }, skip: skip);

  test(
    'two phones stay in step through the server',
    () async {
      final a = Phone(), b = Phone();
      await a.login();
      await b.login();
      await b.sync.sync(); // b is up to date before a changes anything

      // Created on phone A while "offline", then synced.
      final category = a.repo.addCategory(
        'Sync test ${DateTime.now().millisecondsSinceEpoch}',
        color: 'violet',
        startTime: '18:40',
        weekdays: 31,
        sound: 'sunrise',
        vibration: 'heartbeat',
      );
      final habit = a.repo.addHabit(
        name: 'Synced habit',
        kind: HabitKind.percent,
        weight: 3,
        weekdays: 127,
        startDate: yesterday,
        categoryId: category.id,
        reminderTime: '07:30',
      );
      a.repo.logEntry(habit, yesterday, 80, note: 'from phone A');
      a.repo.setDayNote(yesterday, 'Synced note');
      expect(a.repo.pendingChanges, 4);
      expect(await a.sync.sync(), isTrue);
      expect(a.repo.pendingChanges, 0);

      // Phone B receives all of it.
      expect(await b.sync.sync(), isTrue);
      final onB = b.repo.habits.firstWhere((h) => h.id == habit.id);
      expect(
        (onB.name, onB.weight, onB.reminderTime, onB.categoryId),
        ('Synced habit', 3, '07:30', category.id),
      );
      // A collection's colour, start time, days, sound and vibration come across too.
      final collectionOnB = b.repo.db.category(category.id)!;
      expect(
        (
          collectionOnB.color,
          collectionOnB.startTime,
          collectionOnB.weekdays,
          collectionOnB.sound,
          collectionOnB.vibration,
        ),
        ('violet', '18:40', 31, 'sunrise', 'heartbeat'),
      );
      final entryOnB = b.repo.db.entry(habit.id, yesterday)!;
      expect((entryOnB.value, entryOnB.note), (80, 'from phone A'));
      expect(b.repo.dayView(yesterday).note, 'Synced note');

      // Both edit the same habit; the later edit wins on both phones.
      a.repo.saveHabit(
        a.repo.db.habit(habit.id)!.copyWith(name: 'Edited on A'),
      );
      await Future<void>.delayed(const Duration(milliseconds: 20));
      b.repo.saveHabit(
        b.repo.db.habit(habit.id)!.copyWith(name: 'Edited on B, later'),
      );
      await a.sync.sync();
      await b.sync.sync();
      await a.sync.sync();
      expect(a.repo.db.habit(habit.id)!.name, 'Edited on B, later');
      expect(b.repo.db.habit(habit.id)!.name, 'Edited on B, later');

      // Four months of varied history, logged offline on phone A in one go:
      // a weekday-only habit, a percentage habit and an avoid habit, with
      // misses, slips, partial days, an archived stretch and a schedule change.
      final history = <Habit>[
        a.repo.addHabit(
          name: 'History gym',
          kind: HabitKind.check,
          weight: 3,
          weekdays: 21, // Mon, Wed, Fri
          startDate: addDays(today, -119),
        ),
        a.repo.addHabit(
          name: 'History study',
          kind: HabitKind.percent,
          weight: 1,
          weekdays: 127,
          startDate: addDays(today, -100),
        ),
        a.repo.addHabit(
          name: 'History no sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -80),
        ),
      ];
      // The gym habit switched to every day 30 days ago.
      final gym = a.repo.db.habit(history[0].id)!;
      a.repo.saveHabit(
        gym.copyWith(
          schedule: [gym.schedule.first, Segment(addDays(today, -30), 127)],
        ),
      );
      for (var daysAgo = 119; daysAgo >= 1; daysAgo--) {
        final day = addDays(today, -daysAgo);
        if (daysAgo % 7 != 3) a.repo.logEntry(history[0], day, 100);
        if (daysAgo <= 100 && daysAgo % 5 != 0) {
          a.repo.logEntry(history[1], day, (daysAgo * 35) % 105 ~/ 5 * 5);
        }
        if (daysAgo <= 80 && daysAgo % 11 != 0) {
          a.repo.logEntry(history[2], day, daysAgo % 9 == 0 ? 0 : 100);
        }
      }
      expect(a.repo.pendingChanges, greaterThan(250));
      expect(await a.sync.sync(), isTrue);
      expect(a.repo.pendingChanges, 0);

      // The phone and the server compute the same numbers from the same data.
      final serverDay = await a.get('/days/$yesterday') as Map<String, dynamic>;
      final localDay = a.repo.dayView(yesterday);
      expect(localDay.score, serverDay['score']);
      expect(localDay.due, serverDay['due']);
      expect(localDay.done, serverDay['done']);
      expect(localDay.logged, serverDay['logged']);

      final start = addDays(today, -120);
      final serverScores =
          await a.get('/stats/scores?start=$start&end=$today') as List;
      final localScores = a.repo.scores(start, today);
      expect(localScores.length, serverScores.length);
      for (var i = 0; i < localScores.length; i++) {
        final server = serverScores[i] as Map<String, dynamic>;
        expect(
          (
            localScores[i].day,
            localScores[i].score,
            localScores[i].due,
            localScores[i].done,
          ),
          (server['day'], server['score'], server['due'], server['done']),
        );
      }

      final serverStats = await a.get('/stats/habits?today=$today') as List;
      final localStats = a.repo.habitStats(today);
      expect(localStats.length, serverStats.length);
      for (final row in serverStats.cast<Map<String, dynamic>>()) {
        final local = localStats[row['habit_id']]!;
        expect(
          (
            local.currentStreak,
            local.bestStreak,
            local.rate7,
            local.rate30,
            local.rate90,
          ),
          (
            row['current_streak'],
            row['best_streak'],
            row['rate_7'],
            row['rate_30'],
            row['rate_90'],
          ),
          reason: 'habit ${row['habit_id']}',
        );
      }

      // Deletions travel too, and clean up after this test.
      b.repo.clearEntry(b.repo.db.habit(habit.id)!, yesterday);
      b.repo.setDayNote(yesterday, '');
      b.repo.deleteHabit(b.repo.db.habit(habit.id)!);
      b.repo.deleteCategory(b.repo.db.category(category.id)!);
      await b.sync.sync(); // also brings the history habits to phone B
      for (final old in history) {
        b.repo.deleteHabit(b.repo.db.habit(old.id)!);
      }
      await b.sync.sync();
      await a.sync.sync();
      expect(a.repo.habits.where((h) => h.name.startsWith('History')), isEmpty);
      expect(a.repo.habits.where((h) => h.id == habit.id), isEmpty);
      expect(a.repo.categories.where((c) => c.id == category.id), isEmpty);
      expect(a.repo.dayView(yesterday).note, '');

      // Signing a device out on the server ends its session on the phone.
      final sessions = await a.api.sessions();
      expect(sessions.where((s) => s.current), hasLength(1));
      await a.api.revokeOtherSessions();
      expect(await b.sync.sync(), isFalse);
      expect(b.signedOut, isTrue);
      await a.api.logout();
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test('an older app that leaves fields out wipes nothing', () async {
    final a = Phone();
    await a.login();
    final habit = a.repo.addHabit(
      name: 'Fields ${DateTime.now().millisecondsSinceEpoch}',
      description: 'kept',
      kind: HabitKind.check,
      weight: 3,
      weekdays: 127,
      startDate: yesterday,
      reminderTime: '06:45',
      color: 'sky',
    );
    expect(await a.sync.sync(), isTrue);

    // An app that doesn't know about these settings renames the habit.
    final reply = await a.post('/sync', {
      'cursor': 0,
      'changes': {
        'habits': [
          {
            'id': habit.id,
            'name': '${habit.name} renamed',
            'updated_at': DateTime.now().millisecondsSinceEpoch + 1,
          },
        ],
      },
    });
    expect(reply['rejected'], isEmpty);
    final b = Phone();
    await b.login();
    expect(await b.sync.sync(), isTrue);
    final onB = b.repo.db.habit(habit.id)!;
    expect(
      (onB.name, onB.description, onB.weight, onB.reminderTime, onB.color),
      ('${habit.name} renamed', 'kept', 3, '06:45', 'sky'),
    );
    b.repo.deleteHabit(onB);
    expect(await b.sync.sync(), isTrue);
  }, skip: skip);

  test('the current phone app keeps a habits extra routines and icon on sync', () async {
    final a = Phone();
    await a.login();

    Future<Map<String, dynamic>> create(String path, Object body) async {
      final response = await http.post(
        Uri.parse('$apiUrl/api$path'),
        headers: {
          'Authorization': 'Bearer ${a.api.token}',
          'X-Habits-Client': clientName,
          'Content-Type': 'application/json',
        },
        body: jsonEncode(body),
      );
      expect(response.statusCode, 201, reason: response.body);
      return jsonDecode(response.body) as Map<String, dynamic>;
    }

    final r1 = await create('/categories', {
      'name': 'Live morning',
      'color': 'orange',
      'start_time': '06:30',
      'weekdays': 31,
      'sound': 'sunrise',
      'vibration': 'heartbeat',
    });
    final r2 = await create('/categories', {
      'name': 'Live midday',
      'color': 'aqua',
      'start_time': '13:00',
    });
    final r3 = await create('/categories', {
      'name': 'Live evening',
      'color': 'violet',
      'start_time': '21:00',
    });
    final water = await create('/habits', {
      'name': 'Live multi-routine water',
      'kind': 'check',
      'icon': 'water',
      'category_ids': [r1['id'], r2['id']],
      'start_date': yesterday,
    });

    // Phone pulls it down and sees icon, tileSize, categoryId, and categoryIds.
    expect(await a.sync.sync(), isTrue);
    final local = a.repo.db.habit(water['id'] as String)!;
    expect(local.categoryId, r1['id']);
    expect(local.categoryIds, [r1['id'], r2['id']]);
    expect(local.icon, 'water');
    expect(local.tileSize, 'compact');

    // Phone toggles tileSize to wide and edits name: everything syncs up.
    a.repo.setTileSize(local, 'wide');
    a.repo.saveHabit(
      a.repo.db
          .habit(water['id'] as String)!
          .copyWith(name: 'Live multi-routine water 2L'),
    );
    expect(await a.sync.sync(), isTrue);
    var onServer = (await a.serverHabits())['Live multi-routine water 2L']!;
    expect(onServer['icon'], 'water');
    expect(onServer['tile_size'], 'wide');
    expect(onServer['category_id'], r1['id']);
    expect(onServer['category_ids'], [r1['id'], r2['id']]);

    // A second phone pulls down the wide tile, icon, and routine list.
    final b = Phone();
    await b.login();
    expect(await b.sync.sync(), isTrue);
    final onB = b.repo.db.habit(water['id'] as String)!;
    expect(
      (onB.icon, onB.tileSize, onB.categoryId),
      ('water', 'wide', r1['id']),
    );
    expect(onB.categoryIds, [r1['id'], r2['id']]);

    // Phone moves the habit to r3 via old single-routine editor: r1 -> r3, r2 stays.
    final updated = a.repo.db.habit(water['id'] as String)!;
    a.repo.saveHabit(updated.withPrimaryCategory(r3['id'] as String));
    expect(await a.sync.sync(), isTrue);
    onServer = (await a.serverHabits())['Live multi-routine water 2L']!;
    expect(onServer['category_id'], r3['id']);
    expect(onServer['category_ids'], [r3['id'], r2['id']]);

    // An older phone (never sending icon, tile_size or category_ids, or routine
    // weekdays/sound/vibration) renames both: the server keeps all new fields.
    final olderReply = await a.post('/sync', {
      'cursor': 0,
      'changes': {
        'categories': [
          {
            'id': r1['id'],
            'name': 'Live morning older phone',
            'color': 'orange',
            'start_time': '06:30',
            'updated_at': DateTime.now().millisecondsSinceEpoch + 5000,
          },
        ],
        'habits': [
          {
            'id': water['id'],
            'category_id': r3['id'],
            'name': 'Live water older phone',
            'updated_at': DateTime.now().millisecondsSinceEpoch + 5000,
          },
        ],
      },
    });
    expect(olderReply['rejected'], isEmpty);
    onServer = (await a.serverHabits())['Live water older phone']!;
    expect(onServer['icon'], 'water');
    expect(onServer['tile_size'], 'wide');
    expect(onServer['category_ids'], [r3['id'], r2['id']]);
    final cats = (await a.get('/categories') as List)
        .cast<Map<String, dynamic>>();
    final r1Server = cats.firstWhere((c) => c['id'] == r1['id']);
    expect(
      (
        r1Server['name'],
        r1Server['weekdays'],
        r1Server['sound'],
        r1Server['vibration'],
      ),
      ('Live morning older phone', 31, 'sunrise', 'heartbeat'),
    );

    // Clean up.
    expect(await a.sync.sync(), isTrue);
    a.repo.deleteHabit(a.repo.db.habit(water['id'] as String)!);
    for (final id in [r1['id'], r2['id'], r3['id']]) {
      a.repo.deleteCategory(a.repo.db.category(id as String)!);
    }
    expect(await a.sync.sync(), isTrue);
  }, skip: skip);

  test('a row the server refuses is dropped, and the rest syncs', () async {
    final a = Phone();
    await a.login();
    final habit = a.repo.addHabit(
      name: 'Refused ${DateTime.now().millisecondsSinceEpoch}',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: yesterday,
    );
    a.repo.logEntry(habit, yesterday, 100);
    // A wrong clock on the phone: a day years ahead.
    a.repo.logEntry(habit, '2030-01-01', 100);
    expect(a.repo.pendingChanges, 3);

    expect(await a.sync.sync(), isTrue);
    expect(a.repo.pendingChanges, 0);
    expect(a.repo.db.entry(habit.id, '2030-01-01'), isNull);
    expect(a.repo.db.entry(habit.id, yesterday), isNotNull);
    expect(a.sync.rejectedNote, contains('That day is in the future'));
    final logged = await a.get('/habits/${habit.id}/entries') as List;
    expect(logged.map((e) => e['day']), [yesterday]);

    // Never sent again. An automatic round keeps the note on screen until it
    // is dismissed (bug-fix prompt 04); a clean "Sync now" clears it, which
    // it wouldn't if the refused row had gone up and been refused again.
    expect(await a.sync.sync(), isTrue);
    expect(a.sync.rejectedNote, contains('That day is in the future'));
    expect(await a.sync.sync(manual: true), isTrue);
    expect(a.sync.rejectedNote, isNull);
    a.repo.deleteHabit(a.repo.db.habit(habit.id)!);
    expect(await a.sync.sync(), isTrue);
  }, skip: skip);

  test(
    'a big first sync comes down in pages and goes up in parts',
    () async {
      // Dedicated account so the 2,703 deletion markers left behind at the end
      // of this test aren't re-downloaded and re-uploaded by later restore tests.
      const bigMail = 'big.sync@example.com';
      await simulate('account', bigMail);
      final a = Phone();
      await a.login(accountEmail: bigMail, accountPassword: throwawayPassword);
      final habits = [
        for (final kind in HabitKind.values)
          a.repo.addHabit(
            name: 'Big ${kind.name}',
            kind: kind,
            weight: 2,
            weekdays: 127,
            startDate: addDays(today, -1000),
          ),
      ];
      for (var back = 1; back <= 900; back++) {
        for (final habit in habits) {
          a.repo.logEntry(
            habit,
            addDays(today, -back),
            habit.kind == HabitKind.percent ? back % 101 : 100,
          );
        }
      }
      expect(a.repo.pendingChanges, 2703);
      expect(await a.sync.sync(), isTrue);
      expect(a.repo.pendingChanges, 0);

      // A new phone gets everything, page by page, in one round.
      final b = Phone();
      await b.login(accountEmail: bigMail, accountPassword: throwawayPassword);
      expect(await b.sync.sync(), isTrue);
      for (final habit in habits) {
        expect(b.repo.entriesFor(habit.id), hasLength(900));
      }
      final stats = b.repo.habitStats(today)[habits[1].id]!;
      expect(stats.rate30, a.repo.habitStats(today)[habits[1].id]!.rate30);
      final server = await b.get('/stats/habits?today=$today') as List;
      expect(
        server.firstWhere((s) => s['habit_id'] == habits[1].id)['rate_30'],
        stats.rate30,
      );

      for (final habit in habits) {
        b.repo.deleteHabit(b.repo.db.habit(habit.id)!);
      }
      expect(await b.sync.sync(), isTrue);
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 3)),
  );

  test(
    'a server restored to an earlier time: phones keep only unsent changes',
    () async {
      final a = Phone();
      await a.login();
      final kept = a.repo.addHabit(
        name: 'Before the backup',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: yesterday,
      );
      expect(await a.sync.sync(), isTrue);
      await simulate('snapshot');

      final undone = a.repo.addHabit(
        name: 'Undone by the restore',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: yesterday,
      );
      expect(await a.sync.sync(), isTrue); // the server had it...
      await simulate('restore', 'discard'); // ...then went back in time
      a.repo.logEntry(kept, yesterday, 100); // made offline, never sent

      expect(await a.sync.sync(), isTrue);
      expect(a.repo.db.habit(undone.id), isNull);
      expect(a.repo.db.habit(kept.id), isNotNull);
      expect(a.repo.pendingChanges, 0);
      final server = await a.serverHabits();
      expect(server.keys, contains('Before the backup'));
      expect(server.keys, isNot(contains('Undone by the restore')));
      final logged = await a.get('/habits/${kept.id}/entries') as List;
      expect(logged, hasLength(1)); // the unsent change survived
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test(
    'a server restored after it was lost: phones send back what it lacks',
    () async {
      final a = Phone();
      await a.login();
      expect(await a.sync.sync(), isTrue);
      await simulate('snapshot');
      final lost = a.repo.addHabit(
        name: 'Lost with the server',
        kind: HabitKind.percent,
        weight: 3,
        weekdays: 127,
        startDate: yesterday,
      );
      a.repo.logEntry(lost, yesterday, 70, note: 'last minute');
      expect(await a.sync.sync(), isTrue);
      await simulate('restore', 'resend');
      expect((await a.serverHabits()).keys, isNot(contains(lost.name)));

      expect(await a.sync.sync(), isTrue);
      final server = await a.serverHabits();
      expect(server[lost.name]!['weight'], 3);
      final logged = await a.get('/habits/${lost.id}/entries') as List;
      expect(logged.single['value'], 70);
      expect(logged.single['note'], 'last minute');
      // A second phone sees the same.
      final b = Phone();
      await b.login();
      expect(await b.sync.sync(), isTrue);
      expect(b.repo.db.entry(lost.id, yesterday)!.note, 'last minute');
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test(
    'journal entries & prompts sync two-way, habit delete unlinks, and AI source_label survives edit',
    () async {
      const mail = 'journal.live@example.com';
      await simulate('account', mail);
      Future<void> signIn(Phone phone, String device) async {
        phone.api.token =
            (await phone.api.login(mail, throwawayPassword, device))['token']
                as String;
      }

      final a = Phone();
      final b = Phone();
      await signIn(a, 'Phone A');
      await signIn(b, 'Phone B');
      expect(await b.sync.sync(), isTrue);

      final habit = a.repo.addHabit(
        name: 'Journaled run',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: yesterday,
      );
      final prompt = a.repo.addJournalPrompt('What made today count?');
      final entry = a.repo.addJournalEntry(
        day: yesterday,
        body: '**Great** run this morning',
        mood: JournalMood.great,
        tags: ['#Running', 'morning'],
        habitId: habit.id,
        promptText: prompt.text,
      );

      expect(await a.sync.sync(), isTrue);
      expect(a.repo.pendingChanges, 0);

      // Phone B receives prompt and entry.
      expect(await b.sync.sync(), isTrue);
      expect(b.repo.journalPrompts.map((p) => p.text), [prompt.text]);
      final onB = b.repo.journalEntries.firstWhere((e) => e.id == entry.id);
      expect(onB.body, '**Great** run this morning');
      expect(onB.mood, JournalMood.great);
      expect(onB.tags, ['running', 'morning']);
      expect(onB.habitId, habit.id);

      // Deleting habit on B keeps journal entry intact with habitId cleared.
      b.repo.deleteHabit(b.repo.db.habit(habit.id)!);
      expect(await b.sync.sync(), isTrue);
      expect(await a.sync.sync(), isTrue);
      final unlinkedOnA = a.repo.db.journalEntry(entry.id)!;
      expect(unlinkedOnA.deleted, isFalse);
      expect(unlinkedOnA.habitId, isNull);

      // Server-side AI-attributed entry pulls onto Phone A, and editing it preserves source_label.
      await simulate('ai_journal', mail);
      expect(await a.sync.sync(), isTrue);
      final aiEntry = a.repo.journalEntries.firstWhere(
        (e) => e.sourceLabel == 'Claude',
      );
      expect(aiEntry.body, 'AI-assisted evening check-in');

      a.repo.updateJournalEntry(aiEntry, body: 'Edited AI check-in');
      expect(await a.sync.sync(), isTrue);
      expect(await b.sync.sync(), isTrue);
      final aiOnB = b.repo.db.journalEntry(aiEntry.id)!;
      expect(aiOnB.body, 'Edited AI check-in');
      expect(aiOnB.sourceLabel, 'Claude');
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test(
    'SQLite v8 routine endTime, icon, and journal title sync and clear cleanly',
    () async {
      const mail = 'v8.fields@example.com';
      await simulate('account', mail);
      final a = Phone(), b = Phone();
      await a.login(accountEmail: mail, accountPassword: throwawayPassword);
      await b.login(accountEmail: mail, accountPassword: throwawayPassword);
      await b.sync.sync();

      final cat = a.repo.addCategory(
        'V8 Routine',
        color: 'orange',
        startTime: '06:30',
        endTime: '08:00',
        icon: 'sunrise',
      );
      final entry = a.repo.addJournalEntry(
        day: today,
        title: 'Morning check-in',
        body: 'Felt focused #clarity #morning',
        tags: extractInlineTags('Felt focused #clarity #morning'),
      );
      expect(await a.sync.sync(), isTrue);
      expect(await b.sync.sync(), isTrue);

      final catOnB = b.repo.db.category(cat.id)!;
      expect(
        (catOnB.startTime, catOnB.endTime, catOnB.icon),
        ('06:30', '08:00', 'sunrise'),
      );
      final entryOnB = b.repo.db.journalEntry(entry.id)!;
      expect(entryOnB.title, 'Morning check-in');
      expect(entryOnB.tags, ['clarity', 'morning']);

      final export = await a.get('/export') as Map<String, dynamic>;
      final exportedCat = (export['categories'] as List)
          .cast<Map<String, dynamic>>()
          .firstWhere((c) => c['id'] == cat.id);
      expect(exportedCat['end_time'], '08:00');
      expect(exportedCat['icon'], 'sunrise');
      final exportedEntry = (export['journal_entries'] as List)
          .cast<Map<String, dynamic>>()
          .firstWhere((e) => e['id'] == entry.id);
      expect(exportedEntry['title'], 'Morning check-in');

      // Clearing endTime, icon, and title propagates cleanly to Phone B.
      a.repo.updateCategory(
        a.repo.db.category(cat.id)!,
        name: 'V8 Routine',
        color: 'orange',
        startTime: '06:30',
        clearEndTime: true,
        icon: '',
      );
      a.repo.updateJournalEntry(a.repo.db.journalEntry(entry.id)!, title: '');
      expect(await a.sync.sync(), isTrue);
      expect(await b.sync.sync(), isTrue);

      final clearedCatOnB = b.repo.db.category(cat.id)!;
      expect(
        (clearedCatOnB.startTime, clearedCatOnB.endTime, clearedCatOnB.icon),
        ('06:30', null, ''),
      );
      final clearedEntryOnB = b.repo.db.journalEntry(entry.id)!;
      expect(clearedEntryOnB.title, '');
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test(
    'guest data moved into a newly signed-up account with zero refusals '
    'and its main journal kept',
    () async {
      // The whole app, as in "the phone of a deleted account" above.
      FlutterSecureStorage.setMockInitialValues({});
      const mail = 'guest.moved@example.com';
      const guestPassword = 'guest-moves-to-cloud';
      final app = AppController(
        repository: Repository(LocalDb.inMemory()),
        api: ApiClient(),
        reminders: Reminders(),
      );
      addTearDown(app.sync.stop);
      app.repository.db.setMeta('server_url', apiUrl);

      // "Start without an account", and a guest's usual data, made offline.
      app.startGuest();
      expect(app.mode, AppMode.guest);
      final repo = app.repository;
      final morning = repo.addCategory('Morning', color: 'orange');
      final read = repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: addDays(today, -10),
        categoryId: morning.id,
      );
      final water = repo.addHabit(
        name: 'Water',
        kind: HabitKind.percent,
        weight: 1,
        weekdays: 127,
        startDate: addDays(today, -10),
        reminderTime: '08:30',
      );
      final old = repo.addHabit(
        name: 'Old',
        kind: HabitKind.check,
        weight: 1,
        weekdays: 127,
        startDate: addDays(today, -10),
      );
      repo.archiveHabit(old, today);
      final gone = repo.addHabit(
        name: 'Gone',
        kind: HabitKind.check,
        weight: 1,
        weekdays: 127,
        startDate: addDays(today, -10),
      );
      repo.deleteHabit(gone);
      for (final day in [addDays(today, -2), yesterday, today]) {
        repo.logEntry(read, day, 100);
        repo.logEntry(water, day, 50);
      }
      repo.setDayNote(today, 'A good day.');
      repo.addJournalPrompt('What went well?');
      repo.addJournalEntry(day: today, body: 'First entry', habitId: read.id);
      repo.addJournalEntry(day: yesterday, body: 'Earlier entry');
      final mainId = repo.db.mainJournal()!.id;
      final before = buildBackup(repo.db);

      // "Turn on cloud sync": sign up with the phone's main journal; the
      // phone stays a guest, with everything on it, until it logs in.
      await app.guestSignUp(mail, guestPassword, 'Guest');
      expect(app.mode, AppMode.guest);
      expect(app.pendingGuestEmail, mail);
      expect(app.api.token, isNull);

      // The address is confirmed through the emailed link...
      final secret = await simulate('token', mail);
      final confirmed = await http.post(
        Uri.parse('$apiUrl/api/auth/verify'),
        headers: {
          'X-Habits-Client': clientName,
          'Content-Type': 'application/json',
        },
        body: jsonEncode({'token': secret}),
      );
      expect(confirmed.statusCode, 200, reason: confirmed.body);

      // ...and logging in moves the phone's data into the account.
      await app.login(apiUrl, mail, guestPassword);
      expect(app.mode, AppMode.signedIn);
      expect(app.movingGuestData, isTrue);
      var synced = false;
      for (var i = 0; i < 200 && !synced; i++) {
        synced = !app.sync.syncing && await app.sync.sync();
        if (!synced) {
          await Future<void>.delayed(const Duration(milliseconds: 100));
        }
      }
      expect(synced, isTrue);
      expect(app.sync.rejectedNote, isNull); // zero refusals
      expect(repo.pendingChanges, 0);
      expect(repo.db.meta('guest_move'), isNull);

      // Nothing was lost or changed on the phone, and its main journal kept
      // its id...
      final after = buildBackup(repo.db);
      const tables = [
        'categories',
        'habits',
        'entries',
        'day_notes',
        'journals',
        'journal_entries',
        'journal_prompts',
      ];
      // (The move stamps the main journal newer, on purpose, so the phone's
      // name and colour beat the empty one the sign-up made.)
      Object? unstamped(String table, Map<String, dynamic> backup) =>
          table != 'journals'
          ? backup[table]
          : [
              for (final row
                  in (backup[table] as List).cast<Map<String, dynamic>>())
                {...row}..remove('updated_at'),
            ];
      for (final table in tables) {
        expect(
          unstamped(table, after),
          unstamped(table, before),
          reason: table,
        );
      }
      expect(repo.db.mainJournal()!.id, mainId);

      // ...and the server holds exactly the same, every record once.
      final server = Phone()..api.token = app.api.token;
      final export = await server.get('/export') as Map<String, dynamic>;
      String key(String table, Map<String, dynamic> row) => switch (table) {
        'entries' => '${row['habit_id']}|${row['day']}|${row['value']}',
        'day_notes' => '${row['day']}|${row['note']}',
        _ => '${row['id']}',
      };
      for (final table in tables) {
        final phoneRows = [
          for (final row in (after[table] as List).cast<Map<String, dynamic>>())
            key(table, row),
        ];
        final serverRows = [
          for (final row
              in (export[table] as List).cast<Map<String, dynamic>>())
            key(table, row),
        ];
        expect(serverRows, unorderedEquals(phoneRows), reason: table);
      }
      final journals = (export['journals'] as List)
          .cast<Map<String, dynamic>>();
      expect(journals.single['id'], mainId);
      expect(journals.single['is_main'], isTrue);
      expect(
        (export['journal_entries'] as List).map((e) => e['journal_id']),
        everyElement(mainId),
      );
      expect(
        (export['habits'] as List).map((h) => h['name']),
        unorderedEquals(['Read', 'Water', 'Old']),
      );
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  test(
    "a guest's data added to an account it already had: both kept, "
    'same-day notes joined, and Cancel ends the session',
    () async {
      FlutterSecureStorage.setMockInitialValues({});
      const mail = 'guest.joins@example.com';
      await simulate('account', mail);

      // The account already has data, made elsewhere (the web app, say).
      final web = Phone();
      await web.login(accountEmail: mail, accountPassword: throwawayPassword);
      expect(await web.sync.sync(), isTrue);
      web.repo.ensureMainJournal();
      final webHabit = web.repo.addHabit(
        name: 'Web habit',
        kind: HabitKind.check,
        weight: 1,
        weekdays: 127,
        startDate: addDays(today, -5),
      );
      web.repo.logEntry(webHabit, yesterday, 100);
      web.repo.setDayNote(today, 'From the web.');
      web.repo.addJournalEntry(day: yesterday, body: 'Web entry');
      expect(await web.sync.sync(), isTrue);
      final accountMain = web.repo.db.mainJournal()!.id;

      // A guest phone with data of its own.
      final app = AppController(
        repository: Repository(LocalDb.inMemory()),
        api: ApiClient(),
        reminders: Reminders(),
      );
      addTearDown(app.sync.stop);
      app.repository.db.setMeta('server_url', apiUrl);
      app.startGuest();
      final repo = app.repository;
      final read = repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: addDays(today, -5),
      );
      repo.logEntry(read, today, 100);
      repo.setDayNote(today, 'A good day.');
      repo.addJournalPrompt('What went well?');
      repo.addJournalEntry(day: today, body: 'Phone entry');

      // Logging in asks first. Cancel: the phone stays a guest, untouched,
      // and the session that log-in made is ended on the server.
      var choice = await app.login(apiUrl, mail, throwawayPassword);
      expect(choice, isNotNull);
      expect(app.mode, AppMode.guest);
      expect(choice!.phone.summary, contains('1 habit'));
      final cancelled = choice.token;
      await app.cancelGuestLogin(choice);
      expect(app.mode, AppMode.guest);
      expect(app.api.token, isNull);
      expect(repo.habits.map((h) => h.name), ['Read']);
      final ended = await http.get(
        Uri.parse('$apiUrl/api/habits'),
        headers: {
          'Authorization': 'Bearer $cancelled',
          'X-Habits-Client': clientName,
        },
      );
      expect(ended.statusCode, 401, reason: ended.body);

      // Then "Add them to my account": the fit check reads the account's
      // real lists, then the phone's data moves in.
      choice = await app.login(apiUrl, mail, throwawayPassword);
      await app.finishGuestLogin(choice!, addPhoneData: true);
      expect(app.mode, AppMode.signedIn);
      var synced = false;
      for (var i = 0; i < 200 && !synced; i++) {
        synced = !app.sync.syncing && await app.sync.sync();
        if (!synced) {
          await Future<void>.delayed(const Duration(milliseconds: 100));
        }
      }
      expect(synced, isTrue);
      expect(app.sync.rejectedNote, isNull); // zero refusals
      expect(repo.pendingChanges, 0);
      expect(repo.db.meta('guest_move'), isNull);

      // The server holds both sides, once each, in the account's journal.
      final export = await web.get('/export') as Map<String, dynamic>;
      List<Map<String, dynamic>> rows(String table) =>
          (export[table] as List).cast<Map<String, dynamic>>();
      expect(
        rows('habits').map((h) => h['name']),
        unorderedEquals(['Web habit', 'Read']),
      );
      expect(rows('day_notes').map((n) => '${n['day']}|${n['note']}'), [
        '$today|From the web.\n\nA good day.',
      ]);
      expect(rows('journals').single['id'], accountMain);
      expect(
        rows('journal_entries').map((e) => e['body']),
        unorderedEquals(['Web entry', 'Phone entry']),
      );
      expect(
        rows('journal_entries').map((e) => e['journal_id']),
        everyElement(accountMain),
      );
      expect(
        rows('journal_prompts').map((p) => p['text']),
        contains('What went well?'),
      );
      // ...and so does the phone.
      expect(
        repo.habits.where((h) => !h.deleted).map((h) => h.name),
        unorderedEquals(['Web habit', 'Read']),
      );
      expect(repo.db.mainJournal()!.id, accountMain);
      expect(repo.db.dayNote(today)!.note, 'From the web.\n\nA good day.');
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );

  // Last on purpose: the housekeeping run below acts on the whole server as
  // if 91 days had passed (old deletion markers and ended sessions go).
  test(
    'a phone offline for longer than deletions are kept starts fresh, '
    'keeps its own changes and brings nothing deleted back',
    () async {
      const mail = 'old.phone@example.com';
      await simulate('account', mail);
      Future<void> signIn(Phone phone, String device) async {
        phone.signedOut = false;
        phone.api.token =
            (await phone.api.login(mail, throwawayPassword, device))['token']
                as String;
      }

      Habit add(Phone phone, String name) => phone.repo.addHabit(
        name: name,
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: yesterday,
      );

      // The phone syncs four things, then goes offline for a long time.
      final old = Phone();
      await signIn(old, 'Old phone');
      final kept = add(old, 'Kept');
      final deleted = add(old, 'Qzv deleted elsewhere');
      final edited = add(old, 'Qzv edited here, deleted elsewhere');
      old.repo.logEntry(deleted, yesterday, 100, note: 'Qzv note');
      old.repo.setDayNote(yesterday, 'Qzv day note');
      expect(await old.sync.sync(), isTrue);

      // Another device deletes two of the habits and the day note. Their
      // text is gone from the server at once.
      final other = Phone();
      await signIn(other, 'Other phone');
      expect(await other.sync.sync(), isTrue);
      other.repo.deleteHabit(other.repo.db.habit(deleted.id)!);
      other.repo.deleteHabit(other.repo.db.habit(edited.id)!);
      other.repo.setDayNote(yesterday, '');
      expect(await other.sync.sync(), isTrue);
      await simulate('scan', 'Qzv');

      // Offline, the old phone is still used: one edit to a habit deleted
      // elsewhere, one new habit, one day logged.
      old.repo.saveHabit(
        old.repo.db.habit(edited.id)!.copyWith(name: 'Qzv edited offline'),
      );
      final made = add(old, 'Made offline');
      old.repo.logEntry(kept, yesterday, 100, note: 'logged offline');

      // 91 days later the server has removed the deletion markers, and the
      // phone's session has ended, so it signs in again first.
      await simulate('housekeeping', '91');
      expect(await old.sync.sync(), isFalse);
      expect(old.signedOut, isTrue);
      await signIn(old, 'Old phone');

      // An app before 1.3.0 in this state is told to update, and saves nothing.
      final outdated = await http.post(
        Uri.parse('$apiUrl/api/sync'),
        headers: {
          'Authorization': 'Bearer ${old.api.token}',
          'X-Habits-Client': 'android/1.2.0+4',
          'Content-Type': 'application/json',
        },
        body: jsonEncode({
          'cursor': int.parse(old.repo.db.meta('cursor')!),
          'changes': old.repo.db.dirtyRows().toJson(),
        }),
      );
      expect(outdated.statusCode, 426, reason: outdated.body);
      expect((await old.serverHabits()).keys, unorderedEquals(['Kept']));

      // This version starts fresh.
      expect(await old.sync.sync(), isTrue);
      expect(
        old.repo.habits.map((h) => h.name),
        unorderedEquals(['Kept', 'Made offline']),
      );
      expect(old.repo.db.entry(kept.id, yesterday)!.note, 'logged offline');
      expect(old.repo.db.habit(deleted.id), isNull);
      expect(old.repo.db.habit(edited.id), isNull);
      expect(old.repo.db.entry(deleted.id, yesterday), isNull);
      expect(old.repo.db.dayNote(yesterday), isNull);
      expect(old.repo.pendingChanges, 0);
      expect(
        old.sync.rejectedNote,
        "1 change couldn't be saved on the server: "
        'It was deleted on another device.',
      );
      expect(old.repo.db.meta('fresh_start'), isNull);

      // The server agrees: the edit didn't bring its habit back, and no
      // deleted text is left anywhere.
      expect(
        (await old.serverHabits()).keys,
        unorderedEquals(['Kept', 'Made offline']),
      );
      final logged = await old.get('/habits/${kept.id}/entries') as List;
      expect(logged.single['note'], 'logged offline');
      expect(made.id, isNotEmpty);
      await simulate('scan', 'Qzv');
      expect(
        jsonEncode(old.repo.db.dirtyRows().toJson()),
        isNot(contains('Qzv')),
      );

      // A second sync is an ordinary one.
      expect(await old.sync.sync(), isTrue);
      expect(old.repo.habits, hasLength(2));
    },
    skip: skip,
    timeout: const Timeout(Duration(minutes: 2)),
  );
}
