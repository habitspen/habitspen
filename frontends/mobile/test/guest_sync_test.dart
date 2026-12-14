// "Turn on cloud sync" (DECISIONS.md T8) against an in-memory server that
// behaves like the real one: a guest signs up to a brand-new account with
// its main journal's id, logs in once the address is confirmed, and its
// data moves into the account, every record once, with zero refusals.
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';

import 'support/guest_server.dart';

const newEmail = 'new@example.com';
const password = 'a long password';

class _NoAuthenticator implements Authenticator {
  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) async => AuthOutcome.success;
}

late SyncServer server;

AppController makeGuest() {
  server = SyncServer();
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: server.client)..baseUrl = 'https://habits.test',
    reminders: Reminders(platform: FakeReminderPlatform()),
    authenticator: _NoAuthenticator(),
  );
  controller.repository.db.setMeta('server_url', 'https://habits.test');
  controller.startGuest();
  addTearDown(controller.sync.stop);
  return controller;
}

/// A guest's usual data: routines, habits (one archived, one deleted),
/// logs, a day note, prompts and journal entries in the main journal.
void seed(AppController app) {
  final repo = app.repository;
  final today = todayString();
  final morning = repo.addCategory('Morning', color: 'orange');
  final read = repo.addHabit(
    name: 'Read',
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: '2026-11-01',
    categoryId: morning.id,
  );
  final water = repo.addHabit(
    name: 'Water',
    kind: HabitKind.percent,
    weight: 1,
    weekdays: 127,
    startDate: '2026-11-01',
    reminderTime: '08:30',
  );
  final old = repo.addHabit(
    name: 'Old',
    kind: HabitKind.check,
    weight: 1,
    weekdays: 127,
    startDate: '2026-11-01',
  );
  repo.archiveHabit(old, today);
  final gone = repo.addHabit(
    name: 'Gone',
    kind: HabitKind.check,
    weight: 1,
    weekdays: 127,
    startDate: '2026-11-01',
  );
  repo.deleteHabit(gone);
  for (final day in ['2026-12-01', '2026-12-02', today]) {
    repo.logEntry(read, day, 100);
    repo.logEntry(water, day, 50);
  }
  repo.setDayNote(today, 'A good day.');
  repo.addJournalPrompt('What went well?');
  repo.addJournalEntry(day: today, body: 'First entry', habitId: read.id);
  repo.addJournalEntry(day: today, body: 'Second entry');
  repo.addJournalEntry(day: '2026-12-01', body: 'Earlier entry');
}

/// What the phone holds, as plain values, to compare before and after.
Map<String, Object> snapshot(Repository repo) {
  final db = repo.db;
  return {
    'categories': {for (final c in db.categories()) c.id: c.name},
    'habits': {for (final h in db.habits()) h.id: '${h.name}/${h.archived}'},
    'entries': {
      for (final e in db.allEntries()) '${e.habitId}|${e.day}': e.value,
    },
    'notes': {for (final n in db.allDayNotes()) n.day: n.note},
    'prompts': {for (final p in db.journalPrompts()) p.id: p.text},
    'journal entries': {for (final j in db.journalEntries()) j.id: j.body},
  };
}

Future<void> settled(SyncService sync) async {
  for (var i = 0; i < 400 && sync.syncing; i++) {
    await Future<void>.delayed(const Duration(milliseconds: 5));
  }
  expect(sync.syncing, isFalse);
}

/// Signs up, confirms the address and logs in: the move's first sync runs.
Future<void> turnOnCloudSync(AppController app) async {
  await app.guestSignUp(newEmail, password, 'New');
  server.confirm(newEmail);
  await app.login(app.serverUrl, newEmail, password);
  await settled(app.sync);
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  test('sign-up sends the main journal id; the first sync uploads every record '
      'once with zero refusals and keeps that journal', () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);
    final mainId = app.repository.db.mainJournal()!.id;

    await app.guestSignUp(newEmail, password, 'New');
    expect(server.signUps.single['main_journal_id'], mainId);
    // Until it logs in, the phone stays a guest with everything on it.
    expect(app.mode, AppMode.guest);
    expect(app.pendingGuestEmail, newEmail);
    expect(snapshot(app.repository), before);
    expect(server.requests.where((r) => r.contains('/sync')), isEmpty);

    server.confirm(newEmail);
    await app.login(app.serverUrl, newEmail, password);
    expect(app.mode, AppMode.signedIn);
    expect(app.movingGuestData, isTrue);
    expect(app.repository.db.meta(Repository.modeKey), isNull);
    await settled(app.sync);

    expect(app.sync.lastError, isNull);
    expect(server.refusals, isEmpty);
    expect(app.sync.rejectedNote, isNull);
    expect(app.repository.pendingChanges, 0);
    expect(snapshot(app.repository), before);

    // Every record reached the account, each written once.
    expect(server.writes.values.every((n) => n == 1), isTrue);
    expect(server.rowsOf(newEmail, 'habits').keys.toSet(), {
      for (final h in app.repository.db.habits()) h.id,
    });
    expect(server.rowsOf(newEmail, 'entries'), hasLength(6));
    expect(server.rowsOf(newEmail, 'day_notes'), hasLength(1));
    expect(server.rowsOf(newEmail, 'categories'), hasLength(1));
    expect(server.rowsOf(newEmail, 'journal_prompts'), hasLength(1));
    expect(server.rowsOf(newEmail, 'journal_entries'), hasLength(3));
    // The deleted habit was a guest's own deletion: nothing to send.
    expect(
      server.rowsOf(newEmail, 'habits').values.map((h) => h['name']),
      isNot(contains('Gone')),
    );
    // The account's main journal is the phone's.
    expect(server.accounts[newEmail]!.mainJournalId, mainId);
    expect(app.repository.db.journals().single.id, mainId);
    expect(
      server
          .rowsOf(newEmail, 'journal_entries')
          .values
          .every((j) => j['journal_id'] == mainId),
      isTrue,
    );

    app.dismissWelcomeBack();
    expect(app.movingGuestData, isFalse);
  });

  test('a lost reply and a retry leave no duplicates', () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);
    server.loseNextUploadReply = true;

    await turnOnCloudSync(app);
    expect(app.sync.lastError, isNotNull); // that reply never came
    expect(app.repository.pendingChanges, greaterThan(0));

    expect(await app.sync.sync(), isTrue);
    expect(server.refusals, isEmpty);
    expect(app.repository.pendingChanges, 0);
    expect(snapshot(app.repository), before);
    // The same rows went twice, under the same ids: still one of each.
    expect(server.writes.values.any((n) => n == 2), isTrue);
    expect(server.rowsOf(newEmail, 'habits'), hasLength(3));
    expect(server.rowsOf(newEmail, 'entries'), hasLength(6));
    expect(server.rowsOf(newEmail, 'journal_entries'), hasLength(3));
    expect(server.rowsOf(newEmail, 'journals'), hasLength(1));
  });

  test("when the account's main journal has another id, the entries move into "
      "it and the phone's journal is dropped", () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);
    final phoneJournal = app.repository.db.mainJournal()!.id;
    server.takenJournalIds.add(phoneJournal);

    await turnOnCloudSync(app);
    final accountJournal = server.accounts[newEmail]!.mainJournalId;
    expect(accountJournal, isNot(phoneJournal));

    expect(server.refusals, isEmpty);
    expect(app.repository.pendingChanges, 0);
    expect(snapshot(app.repository), before);
    final journals = app.repository.db.journals();
    expect(journals.single.id, accountJournal);
    expect(journals.single.isMain, isTrue);
    expect(app.repository.db.journalEntries().map((j) => j.journalId).toSet(), {
      accountJournal,
    });
    final onServer = server.rowsOf(newEmail, 'journal_entries');
    expect(onServer, hasLength(3));
    expect(onServer.values.map((j) => j['journal_id']).toSet(), {
      accountJournal,
    });
    expect(server.rowsOf(newEmail, 'journals').keys, [accountJournal]);
  });

  test('an existing account (409) is refused with the exact sentence; '
      'everything stays', () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);
    server.addAccount('taken@example.com');

    await expectLater(
      app.guestSignUp('taken@example.com', password, ''),
      throwsA(
        isA<ApiException>().having(
          (e) => e.message,
          'message',
          'An account already exists on this email. Choose another.',
        ),
      ),
    );
    expect(app.mode, AppMode.guest);
    expect(app.pendingGuestEmail, isNull);
    expect(snapshot(app.repository), before);
  });

  test('logging in from guest mode is refused before asking the server; '
      'everything stays', () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);
    server.addAccount('mine@example.com');

    await expectLater(
      app.login(app.serverUrl, 'mine@example.com', 'right'),
      throwsA(
        isA<ApiException>().having(
          (e) => e.message,
          'message',
          AppController.guestLoginBlockedMessage,
        ),
      ),
    );
    expect(server.requests, isNot(contains('POST /api/auth/login')));
    expect(app.mode, AppMode.guest);
    expect(snapshot(app.repository), before);

    // After signing up, only that new account may be logged in to.
    await app.guestSignUp(newEmail, password, '');
    await expectLater(
      app.login(app.serverUrl, 'mine@example.com', 'right'),
      throwsA(isA<ApiException>()),
    );
    // ... and not before its address is confirmed.
    await expectLater(
      app.login(app.serverUrl, newEmail, password),
      throwsA(
        isA<ApiException>().having((e) => e.code, 'code', 'email_unverified'),
      ),
    );
    expect(app.mode, AppMode.guest);
    expect(app.pendingGuestEmail, newEmail);
    expect(snapshot(app.repository), before);
  });

  test('a failed, offline or abandoned sign-up keeps all data', () async {
    final app = makeGuest();
    seed(app);
    final before = snapshot(app.repository);

    server.online = false;
    await expectLater(
      app.guestSignUp(newEmail, password, ''),
      throwsA(isA<ApiException>().having((e) => e.offline, 'offline', true)),
    );
    expect(app.mode, AppMode.guest);
    expect(app.pendingGuestEmail, isNull);
    expect(snapshot(app.repository), before);

    // A wrong password at log-in after signing up: still a guest.
    server.online = true;
    await app.guestSignUp(newEmail, password, '');
    server.confirm(newEmail);
    await expectLater(
      app.login(app.serverUrl, newEmail, 'not the password'),
      throwsA(isA<ApiException>()),
    );
    expect(app.mode, AppMode.guest);
    expect(snapshot(app.repository), before);
    expect(server.requests.where((r) => r.contains('/sync')), isEmpty);
  });

  test(
    'logging in to a different account still wipes non-guest data',
    () async {
      server = SyncServer();
      final other = server.addAccount('other@example.com');
      final app = AppController(
        repository: Repository(LocalDb.inMemory()),
        api: ApiClient(client: server.client)..baseUrl = 'https://habits.test',
        reminders: Reminders(platform: FakeReminderPlatform()),
        authenticator: _NoAuthenticator(),
      );
      addTearDown(app.sync.stop);
      // A phone whose session ended: its account's data is still here.
      final db = app.repository.db;
      db.setMeta('server_url', 'https://habits.test');
      db.setMeta('user_id', '${other.id + 100}');
      db.setMeta('user_email', 'before@example.com');
      app.repository.addHabit(
        name: 'Not yours',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-11-01',
      );
      expect(app.mode, AppMode.signedOut);
      expect(app.showWelcome, isFalse);

      await app.login(app.serverUrl, 'other@example.com', 'right');
      await settled(app.sync);
      expect(app.repository.habits, isEmpty);
      expect(server.rowsOf('other@example.com', 'habits'), isEmpty);
    },
  );
}
