// Habit groups (decisions G5–G27 in docs/trackers/decisions-ui-and-product.md):
// the name rules, the parts the habit list is split into, the phone's
// storage and its upgrade, syncing, backup files, the CSV export and a
// guest's groups joining an account's.
import 'dart:convert';
import 'dart:io';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/groups.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/csv_export.dart';
import 'package:habits/data/guest_merge.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:sqlite3/sqlite3.dart';

import 'support/guest_server.dart';

const _start = '2026-12-01';

class _NoAuthenticator implements Authenticator {
  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) async => AuthOutcome.success;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  late Repository repo;
  setUp(() => repo = Repository(LocalDb.inMemory()));

  Habit add(String name, {String? groupId}) => repo.addHabit(
    name: name,
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: _start,
    groupId: groupId,
  );

  Habit stored(Habit h) => repo.habits.firstWhere((x) => x.id == h.id);

  group('names', () {
    const health = HabitGroup(id: 'g1', name: 'Health');

    test('a name is needed, up to 40 characters, never "Completed", and '
        'never one the person already has, capitals ignored', () {
      expect(groupNameIssue('  ', const []), 'Type a name for the group.');
      expect(groupNameIssue('a' * 40, const []), isNull);
      expect(
        groupNameIssue('a' * 41, const []),
        'A group name can be up to 40 characters.',
      );
      // Emoji count once each, as the server counts them.
      expect(groupNameIssue('🏃' * 40, const []), isNull);
      for (final reserved in ['Completed', 'completed', ' COMPLETED ']) {
        expect(
          groupNameIssue(reserved, const []),
          '"Completed" is used for done habits on Today. '
          'Choose another name.',
        );
      }
      expect(
        groupNameIssue('health', const [health]),
        'You already have a group called Health.',
      );
      // Renaming a group to its own name in other capitals is fine.
      expect(
        groupNameIssue('HEALTH', const [health], renaming: health),
        isNull,
      );
      // A deleted group's name is free again.
      expect(groupNameIssue('Health', [health.deletion(5)]), isNull);
    });
  });

  group('parts', () {
    test('ungrouped habits first, then each group in order; Tiles keeps an '
        'empty group, Today leaves it out; a habit in a group that is gone '
        'is ungrouped', () {
      const a = HabitGroup(id: 'ga', name: 'A');
      const b = HabitGroup(id: 'gb', name: 'B');
      const empty = HabitGroup(id: 'ge', name: 'Empty');
      Habit h(String id, String? group) => Habit(
        id: id,
        name: id,
        kind: HabitKind.check,
        schedule: const [Segment(_start, 127)],
        startDate: _start,
        groupId: group,
      );
      final habits = [
        h('1', 'gb'),
        h('2', null),
        h('3', 'ga'),
        h('4', 'gone'),
        h('5', 'gb'),
      ];
      final tiles = habitParts(habits, const [a, empty, b]);
      expect(tiles.map((p) => p.key), ['ungrouped', 'ga', 'ge', 'gb']);
      expect(tiles[0].habits.map((x) => x.id), ['2', '4']);
      expect(tiles[1].habits.map((x) => x.id), ['3']);
      expect(tiles[2].habits, isEmpty);
      expect(tiles[3].habits.map((x) => x.id), ['1', '5']);

      final today = habitParts(habits, const [
        a,
        empty,
        b,
      ], keepEmptyGroups: false);
      expect(today.map((p) => p.key), ['ungrouped', 'ga', 'gb']);
      // No ungrouped habits: no ungrouped part.
      expect(habitParts([h('1', 'ga')], const [a]).map((p) => p.key), ['ga']);
    });
  });

  group('the repository', () {
    test('a new group goes to the end of the list with its habits, and '
        'everything waits to upload', () {
      final read = add('Read');
      final run = add('Run');
      final first = repo.addGroup('Mind', habitIds: [read.id]);
      final second = repo.addGroup(' Health ', habitIds: [run.id]);
      expect(repo.groups.map((g) => g.name), ['Mind', 'Health']);
      expect(second.position, greaterThan(first.position));
      expect(stored(read).groupId, first.id);
      expect(stored(run).groupId, second.id);
      final dirty = repo.db.dirtyRows();
      expect(dirty.groups.map((g) => g.name).toSet(), {'Mind', 'Health'});
      expect(dirty.toJson()['groups'], hasLength(2));
      expect(() => repo.addGroup('mind'), throwsA(isA<ArgumentError>()));
      expect(() => repo.addGroup('Completed'), throwsA(isA<ArgumentError>()));
    });

    test('at 128 groups a new one is refused with the sentence for people', () {
      for (var i = 0; i < maxGroups; i++) {
        repo.addGroup('Group $i');
      }
      expect(
        () => repo.addGroup('One more'),
        throwsA(
          isA<QuotaReached>().having(
            (e) => e.message,
            'message',
            'You can have up to 128 groups. Delete a group to add a new one.',
          ),
        ),
      );
    });

    test('renaming keeps the habits; deleting ungroups them, archived ones '
        'too, and keeps no name', () {
      final read = add('Read');
      final old = add('Old');
      final health = repo.addGroup('Health', habitIds: [read.id, old.id]);
      repo.archiveHabit(stored(old), '2026-12-10');
      repo.renameGroup(health, 'Body');
      expect(repo.groups.single.name, 'Body');
      expect(stored(read).groupId, health.id);
      expect(() => repo.renameGroup(health, ''), throwsA(isA<ArgumentError>()));

      repo.deleteGroup(repo.groups.single);
      expect(repo.groups, isEmpty);
      expect(stored(read).groupId, isNull);
      expect(stored(old).groupId, isNull);
      expect(stored(old).archived, isTrue);
      final marker = repo.db.dirtyRows().groups.single;
      expect(marker.deleted, isTrue);
      expect(marker.toJson()['name'], '');
    });

    test('moving habits touches only those not already there; arranging '
        'sets the order and each habit\'s group', () {
      final a = add('A');
      final b = add('B');
      final c = add('C');
      final g = repo.addGroup('G', habitIds: [a.id]);
      final before = stored(a).updatedAt;
      repo.moveHabitsToGroup([a.id, b.id], g.id);
      expect(stored(a).updatedAt, before);
      expect(stored(b).groupId, g.id);
      repo.moveHabitsToGroup([a.id], null);
      expect(stored(a).groupId, isNull);

      repo.arrangeHabits(
        [stored(c), stored(b), stored(a)],
        {c.id: null, b.id: g.id, a.id: g.id},
      );
      expect(repo.habits.map((h) => h.name), ['C', 'B', 'A']);
      expect(stored(a).groupId, g.id);
      expect(stored(c).groupId, isNull);

      final h2 = repo.addGroup('H', habitIds: [c.id]);
      repo.reorderGroups([h2, g]);
      expect(repo.groups.map((x) => x.name), ['H', 'G']);
    });

    test('a new habit can start in a group', () {
      final g = repo.addGroup('G', habitIds: [add('First').id]);
      expect(add('Second', groupId: g.id).groupId, g.id);
    });
  });

  test('a phone on the previous version keeps everything when it upgrades, '
      'and downloads again to learn the groups', () {
    final dir = Directory.systemTemp.createTempSync('hp_groups_v9_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final path = '${dir.path}/habits.db';
    // A v9 file, turned back into a v8 one.
    final fresh = LocalDb.open(path);
    final r = Repository(fresh);
    final read = r.addHabit(
      name: 'Read',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: _start,
    );
    fresh.setMeta('cursor', '42');
    fresh.setMeta('theme', 'dark');
    fresh.close();
    final raw = sqlite3.open(path);
    raw.execute('DROP TABLE groups');
    raw.execute('ALTER TABLE habits DROP COLUMN group_id');
    raw.userVersion = 8;
    raw.close();

    final db = LocalDb.open(path);
    addTearDown(db.close);
    expect(db.groups(), isEmpty);
    expect(db.habit(read.id)!.groupId, isNull);
    expect(db.habit(read.id)!.name, 'Read');
    expect(db.dirtyRows().habits.map((h) => h.id), [read.id]);
    expect(db.meta('cursor'), isNull);
    expect(db.meta('theme'), 'dark');
  });

  test('groups from the server are stored; one deleted elsewhere leaves its '
      'habits ungrouped', () {
    final db = repo.db;
    const g = HabitGroup(id: 'g-remote', name: 'Remote', updatedAt: 100);
    db.applyRemoteGroup(g);
    repo.notifyRemoteChange();
    expect(repo.groups.single.name, 'Remote');
    final h = add('Read', groupId: g.id);
    db.applyRemoteGroup(g.deletion(200));
    repo.notifyRemoteChange();
    expect(repo.groups, isEmpty);
    // The habit still names it, but reads as without a group everywhere.
    final parts = habitParts([stored(h)], repo.groups);
    expect(parts.single.group, isNull);
  });

  group('backup files', () {
    test('groups and each habit\'s group come back; a habit naming a group '
        'missing from the file comes back without one', () {
      final read = add('Read');
      final run = add('Run');
      final health = repo.addGroup('Health', habitIds: [read.id, run.id]);
      final file = buildBackup(repo.db);
      expect((file['groups'] as List).single['name'], 'Health');
      final restored = readBackup(utf8.encode(jsonEncode(file)));
      expect(restored.groups.single.id, health.id);
      expect(restored.habits.map((h) => h.groupId).toSet(), {health.id});

      // An edited file: the group is gone, the habits stay, ungrouped.
      final edited = Map<String, dynamic>.of(file)..['groups'] = <Object>[];
      final again = readBackup(utf8.encode(jsonEncode(edited)));
      expect(again.groups, isEmpty);
      expect(again.habits, hasLength(2));
      expect(again.habits.every((h) => h.groupId == null), isTrue);

      // A file from before groups: no "groups" list at all.
      final older = Map<String, dynamic>.of(file)..remove('groups');
      expect(readBackup(utf8.encode(jsonEncode(older))).groups, isEmpty);
    });

    test('habits and routines with the newer icons restore (they used to '
        'be refused)', () {
      final tooth = repo.addHabit(
        name: 'Floss',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: _start,
        icon: 'tooth',
      );
      repo.addCategory('Lunch', icon: 'utensils');
      final restored = readBackup(
        utf8.encode(jsonEncode(buildBackup(repo.db))),
      );
      expect(restored.habits.single.id, tooth.id);
      expect(restored.habits.single.icon, 'tooth');
      expect(restored.categories.single.icon, 'utensils');
    });
  });

  test('the entries CSV names each habit\'s group in its last column', () {
    final read = add('Read');
    add('Run');
    repo.addGroup('Health', habitIds: [read.id]);
    repo.logEntry(read, '2026-12-08', 100);
    repo.logEntry(repo.habits.last, '2026-12-08', 100);
    final csv = utf8.decode(buildHabitsCsvBytes(repo.db));
    final lines = csv.replaceFirst('\uFEFF', '').trim().split('\r\n');
    expect(lines.first, 'date,habit,routine,kind,value,note,group');
    expect(lines, contains('2026-12-08,Read,,check,100,,Health'));
    expect(lines, contains('2026-12-08,Run,,check,100,,'));
  });

  group('a guest moving into an account that has groups', () {
    const mine = 'mine@example.com';
    late SyncServer server;

    AppController makeGuest() {
      server = SyncServer();
      final app = AppController(
        repository: Repository(LocalDb.inMemory()),
        api: ApiClient(client: server.client)..baseUrl = 'https://habits.test',
        reminders: Reminders(platform: FakeReminderPlatform()),
        authenticator: _NoAuthenticator(),
      );
      app.repository.db.setMeta('server_url', 'https://habits.test');
      app.startGuest();
      addTearDown(app.sync.stop);
      return app;
    }

    Future<void> settled(AppController app) async {
      for (var i = 0; i < 400 && app.sync.syncing; i++) {
        await Future<void>.delayed(const Duration(milliseconds: 5));
      }
      expect(app.sync.syncing, isFalse);
    }

    test('a group with a name the account has (capitals ignored) joins '
        'it; the others are added; the fit check counts only those', () async {
      final app = makeGuest();
      final r = app.repository;
      Habit addTo(String name) => r.addHabit(
        name: name,
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: _start,
      );
      final run = addTo('Run');
      final read = addTo('Read');
      r.addGroup('health', habitIds: [run.id]);
      r.addGroup('Mind', habitIds: [read.id]);

      server.addAccount(mine);
      const accountGroup = '66666666-6666-4666-8666-000000000001';
      server.addRow(mine, 'groups', {
        ...const HabitGroup(
          id: accountGroup,
          name: 'Health',
          updatedAt: 1000,
        ).toJson(),
      });

      final choice = await app.login(app.serverUrl, mine, 'right');
      expect(choice!.phone.summary, contains('2 groups'));
      // The fit check runs first: the account has 1 group, and only
      // "Mind" is new, so it fits.
      await app.finishGuestLogin(choice, addPhoneData: true);
      await settled(app);

      expect(app.sync.lastError, isNull);
      expect(server.refusals, isEmpty);
      expect(r.pendingChanges, 0);
      final groups = server.rowsOf(mine, 'groups');
      expect(groups.values.map((g) => g['name']).toSet(), {'Health', 'Mind'});
      final habits = server.rowsOf(mine, 'habits');
      expect(habits[run.id]!['group_id'], accountGroup);
      expect(groups[habits[read.id]!['group_id']]!['name'], 'Mind');
      expect(r.groups.map((g) => g.name), ['Health', 'Mind']);
      expect(r.habits.firstWhere((h) => h.id == run.id).groupId, accountGroup);
    });

    test('too many groups: nothing moves, and the message says so', () async {
      final app = makeGuest();
      final r = app.repository;
      final h = r.addHabit(
        name: 'Run',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: _start,
      );
      r.addGroup('Phone group', habitIds: [h.id]);
      server.addAccount(mine);
      for (var i = 0; i < 128; i++) {
        server.addRow(mine, 'groups', {
          ...HabitGroup(
            id: '66666666-6666-4666-8666-${(i + 1).toString().padLeft(12, '0')}',
            name: 'Account $i',
            updatedAt: 1000,
          ).toJson(),
        });
      }
      final choice = await app.login(app.serverUrl, mine, 'right');
      await expectLater(
        app.finishGuestLogin(choice!, addPhoneData: true),
        throwsA(
          isA<GuestDataDoesNotFit>().having(
            (e) => e.message,
            'message',
            'Your account has room for 0 more groups; this phone has 1. '
                'Nothing was moved.',
          ),
        ),
      );
      expect(app.mode, AppMode.guest);
      expect(app.repository.groups.single.name, 'Phone group');
    });
  });
}
