// Test helpers for guest mode: an in-memory server that keeps accounts and
// synced rows the way the real one does (global ids, an id owned by another
// account is refused, an entry needs its habit, a journal entry needs its
// journal, newest edit wins), and a reminder platform that records alarms.
import 'dart:convert';

import 'package:habits/core/models.dart';
import 'package:habits/data/reminders.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:timezone/timezone.dart' as tz;

const syncDatabaseId = '22222222-2222-4222-8222-222222222222';

class ServerAccount {
  ServerAccount(this.id, this.email, this.password, this.name);

  final int id;
  final String email;
  final String password;
  final String name;
  bool confirmed = false;
  late String mainJournalId;
}

/// One refusal the server sent, for assertions.
typedef Refusal = ({String table, String reason});

class SyncServer {
  bool online = true;

  /// Makes the next sync request that uploads rows succeed on the server
  /// but never answer, like a reply lost on a bad connection.
  bool loseNextUploadReply = false;

  /// Journal ids the server already holds for someone else: a sign-up
  /// asking for one of them gets a new main journal id instead.
  final takenJournalIds = <String>{};

  final accounts = <String, ServerAccount>{};
  final requests = <String>[];
  final signUps = <Map<String, dynamic>>[];
  final refusals = <Refusal>[];

  /// Accounts whose session was ended by `POST /api/auth/logout`.
  final loggedOut = <String>[];

  /// How often each row was written by an upload, by "table:key".
  final writes = <String, int>{};

  final _rows = <String, Map<String, Map<String, dynamic>>>{
    for (final t in _tables) t: {},
  };
  final _owner = <String, int>{}; // "table:key" -> account id
  final _log = <({int seq, int owner, String table, String key})>[];
  var _seq = 0;
  var _nextAccount = 1;
  var _nextJournal = 1;

  static const _tables = [
    'categories',
    'groups',
    'habits',
    'journals',
    'journal_prompts',
    'entries',
    'day_notes',
    'journal_entries',
  ];

  /// Creates a confirmed account directly (one that exists already).
  ServerAccount addAccount(String email, {String password = 'right'}) {
    final account = ServerAccount(_nextAccount++, email, password, '');
    account.confirmed = true;
    accounts[email.toLowerCase()] = account;
    _createMainJournal(account, null);
    return account;
  }

  /// Puts [row] straight into [email]'s account, as if another device had
  /// synced it: an account that already holds data.
  void addRow(String email, String table, Map<String, dynamic> row) {
    final account = accounts[email.toLowerCase()]!;
    _store(account.id, table, _key(table, account.id, row), row);
  }

  /// The emailed link was opened.
  void confirm(String email) => accounts[email.toLowerCase()]!.confirmed = true;

  /// The account's rows of [table] (not deleted), by key.
  Map<String, Map<String, dynamic>> rowsOf(String email, String table) {
    final account = accounts[email.toLowerCase()]!;
    return {
      for (final e in _rows[table]!.entries)
        if (_owner['$table:${e.key}'] == account.id &&
            e.value['deleted'] != true)
          e.key: e.value,
    };
  }

  void _createMainJournal(ServerAccount account, String? wanted) {
    final free =
        wanted != null &&
        !takenJournalIds.contains(wanted) &&
        !_owner.containsKey('journals:$wanted');
    final id = free
        ? wanted
        : '33333333-3333-4333-8333-${(_nextJournal++).toString().padLeft(12, '0')}';
    account.mainJournalId = id;
    _store(account.id, 'journals', id, {
      ...Journal(
        id: id,
        name: 'Journal',
        color: 'orange',
        isMain: true,
        updatedAt: DateTime.now().millisecondsSinceEpoch - 60000,
      ).toJson(),
    });
  }

  void _store(int owner, String table, String key, Map<String, dynamic> row) {
    _rows[table]![key] = row;
    _owner['$table:$key'] = owner;
    _log.add((seq: ++_seq, owner: owner, table: table, key: key));
  }

  static String _key(String table, int owner, Map<String, dynamic> row) =>
      switch (table) {
        'entries' => '${row['habit_id']}|${row['day']}',
        'day_notes' => '$owner|${row['day']}',
        _ => row['id'] as String,
      };

  bool _alive(int owner, String table, String? id) {
    if (id == null) return true;
    final row = _rows[table]![id];
    return row != null &&
        _owner['$table:$id'] == owner &&
        row['deleted'] != true;
  }

  String? _problem(int owner, String table, Map<String, dynamic> row) {
    switch (table) {
      case 'entries':
        if (!_alive(owner, 'habits', row['habit_id'] as String)) {
          return 'unknown_habit';
        }
      case 'journal_entries':
        if (!_alive(owner, 'journals', row['journal_id'] as String?)) {
          return 'journal_deleted';
        }
        if (!_alive(owner, 'habits', row['habit_id'] as String?) ||
            !_alive(owner, 'categories', row['category_id'] as String?)) {
          return 'unknown_link';
        }
    }
    return null;
  }

  Map<String, dynamic> _sync(ServerAccount account, Map<String, dynamic> body) {
    final changes = body['changes'] as Map<String, dynamic>;
    final rejected = <Map<String, dynamic>>[];
    for (final table in _tables) {
      final rows = (changes[table] as List? ?? const [])
          .cast<Map<String, dynamic>>();
      for (var index = 0; index < rows.length; index++) {
        final row = Map<String, dynamic>.of(rows[index])..remove('known');
        final key = _key(table, account.id, row);
        final owner = _owner['$table:$key'];
        final existing = _rows[table]![key];
        String? reason;
        Map<String, dynamic>? server;
        if (owner != null && owner != account.id) {
          reason = 'not_yours';
        } else if (row['deleted'] != true &&
            (reason = _problem(account.id, table, row)) != null) {
          // reason set
        } else if (existing != null &&
            (existing['updated_at'] as int) > (row['updated_at'] as int)) {
          reason = 'stale';
          server = existing;
        }
        if (reason != null) {
          refusals.add((table: table, reason: reason));
          rejected.add({
            'table': table,
            'index': index,
            'reason': reason,
            'message': 'Refused: $reason',
            'server': server,
          });
          continue;
        }
        // Like the server: a habit in a group that isn't the account's
        // (or is gone) is ungrouped, and deleting a group ungroups its
        // habits.
        if (table == 'habits' &&
            !_alive(account.id, 'groups', row['group_id'] as String?)) {
          row['group_id'] = null;
        }
        writes['$table:$key'] = (writes['$table:$key'] ?? 0) + 1;
        _store(account.id, table, key, row);
        if (table == 'groups' && row['deleted'] == true) {
          for (final e in rowsOf(account.email, 'habits').entries.toList()) {
            if (e.value['group_id'] != key) continue;
            _store(account.id, 'habits', e.key, {
              ...e.value,
              'group_id': null,
              'updated_at': (e.value['updated_at'] as int) + 1,
            });
          }
        }
      }
    }
    final cursor = body['cursor'] as int;
    final latest = <String, ({String table, String key})>{};
    for (final item in _log) {
      if (item.seq > cursor && item.owner == account.id) {
        latest['${item.table}:${item.key}'] = (
          table: item.table,
          key: item.key,
        );
      }
    }
    return {
      'cursor': _seq,
      'more': false,
      'database': {'id': syncDatabaseId, 'after_restore': 'resend'},
      'changes': {
        for (final t in _tables)
          t: [
            for (final l in latest.values)
              if (l.table == t) _rows[t]![l.key],
          ],
      },
      'rejected': rejected,
      'restart': null,
    };
  }

  http.Client get client => MockClient((request) async {
    requests.add('${request.method} ${request.url.path}');
    if (!online) throw http.ClientException('no connection');
    http.Response json(Object? body, [int status = 200]) => http.Response(
      jsonEncode(body),
      status,
      headers: {'content-type': 'application/json'},
    );
    final body = request.body.isEmpty
        ? const <String, dynamic>{}
        : jsonDecode(request.body) as Map<String, dynamic>;
    switch (request.url.path) {
      case '/api/auth/features':
        return json({'signup': true, 'email': true});
      case '/api/auth/signup':
        signUps.add(body);
        final email = (body['email'] as String).toLowerCase();
        final old = accounts[email];
        if (old != null && old.confirmed) {
          return json({
            'detail': 'An account with this email already exists.',
            'code': 'email_taken',
          }, 409);
        }
        final account = ServerAccount(
          old?.id ?? _nextAccount++,
          email,
          body['password'] as String,
          body['display_name'] as String? ?? '',
        );
        accounts[email] = account;
        _createMainJournal(account, body['main_journal_id'] as String?);
        return json({
          'detail':
              'Check your email: we sent you a link to confirm your address.',
        }, 202);
      case '/api/auth/login':
        final account = accounts[(body['email'] as String).toLowerCase()];
        if (account == null || account.password != body['password']) {
          return json({'detail': 'Incorrect email or password'}, 401);
        }
        if (!account.confirmed) {
          return json({
            'detail': 'Confirm your email address first.',
            'code': 'email_unverified',
          }, 403);
        }
        return json({
          'user': {
            'id': account.id,
            'email': account.email,
            'display_name': account.name,
          },
          'session_id': 's${account.id}',
          'token': 'token-${account.id}',
        });
      case '/api/habits' ||
          '/api/categories' ||
          '/api/groups' ||
          '/api/journals' ||
          '/api/journal/prompts':
        final account = _signedIn(request);
        if (account == null) return json({'detail': 'Not signed in'}, 401);
        final table = switch (request.url.path) {
          '/api/habits' => 'habits',
          '/api/categories' => 'categories',
          '/api/groups' => 'groups',
          '/api/journals' => 'journals',
          _ => 'journal_prompts',
        };
        return json(rowsOf(account.email, table).values.toList());
      case '/api/journal':
        final account = _signedIn(request);
        if (account == null) return json({'detail': 'Not signed in'}, 401);
        final query = request.url.queryParameters;
        final start = query['start'];
        final end = query['end'];
        final rows =
            rowsOf(account.email, 'journal_entries').values
                .where(
                  (j) =>
                      (start == null ||
                          (j['day'] as String).compareTo(start) >= 0) &&
                      (end == null || (j['day'] as String).compareTo(end) <= 0),
                )
                .toList()
              ..sort((a, b) => (b['day'] as String).compareTo(a['day']));
        final offset = int.parse(query['offset'] ?? '0');
        final limit = int.parse(query['limit'] ?? '50');
        final page = rows.skip(offset).take(limit).toList();
        return json({
          'items': page,
          'total': rows.length,
          'has_more': offset + page.length < rows.length,
          'tags': <String>[],
        });
      case '/api/sync':
        final account = _signedIn(request);
        if (account == null) return json({'detail': 'Not signed in'}, 401);
        final reply = _sync(account, body);
        final uploaded = (body['changes'] as Map<String, dynamic>).values.any(
          (rows) => (rows as List).isNotEmpty,
        );
        if (uploaded && loseNextUploadReply) {
          loseNextUploadReply = false;
          throw http.ClientException('connection reset');
        }
        return json(reply);
      case '/api/auth/logout':
        final account = _signedIn(request);
        if (account != null) loggedOut.add(account.email);
        return http.Response('', 204);
    }
    return json({'detail': 'Not found'}, 404);
  });

  /// The account whose session token [request] carries.
  ServerAccount? _signedIn(http.BaseRequest request) {
    final token = request.headers['authorization']?.split(' ').last;
    return accounts.values.where((a) => 'token-${a.id}' == token).firstOrNull;
  }
}

/// Records what the app would schedule with Android's alarms.
class FakeReminderPlatform implements ReminderPlatform {
  final pendingById = <int, PendingReminder>{};
  final existingChannels = <String>{};
  int scheduleCalls = 0;

  @override
  Future<bool> init({
    void Function(String? payload)? onNotificationTap,
  }) async => true;

  @override
  Future<String> localTimezoneName() async => 'UTC';

  @override
  Future<String?> launchNotificationPayload() async => null;

  @override
  Future<bool> areNotificationsEnabled() async => true;

  @override
  Future<bool> canScheduleExactNotifications() async => true;

  @override
  Future<bool> requestNotificationsPermission() async => true;

  @override
  Future<void> openAppNotificationSettings() async {}

  @override
  Future<void> requestExactAlarmsPermission() async {}

  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {
    existingChannels.add(channel.id);
  }

  @override
  Future<List<String>> existingChannelIds() async => existingChannels.toList();

  @override
  Future<void> deleteChannel(String channelId) async {
    existingChannels.remove(channelId);
  }

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async =>
      pendingById.values.toList();

  @override
  Future<void> cancel(int id) async {
    pendingById.remove(id);
  }

  @override
  Future<void> cancelAll() async => pendingById.clear();

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) async {
    scheduleCalls++;
    pendingById[item.id] = PendingReminder(
      id: item.id,
      title: item.title,
      body: item.body,
      payload: item.payload,
    );
  }
}
