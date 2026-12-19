/// A guest logging in to an account it didn't create on this phone (the
/// owner's choice, 15 December 2026): the phone asks whether its data goes
/// into that account or makes way for the account's. Before adding, it
/// checks that everything fits the server's limits, so nothing the server
/// would refuse (and the phone would then drop) is ever sent.
library;

import 'dart:math';

import '../core/dates.dart';
import '../core/models.dart';
import 'api_client.dart';
import 'local_db.dart';

/// What a guest's phone holds, for the "Bring this phone's data?" sheet.
class GuestPhoneData {
  const GuestPhoneData({
    required this.habits,
    required this.activeHabits,
    required this.routines,
    this.groupNames = const [],
    required this.journals,
    required this.journalEntries,
    required this.journalPrompts,
    required this.entriesPerDay,
    required this.dayNotes,
    required this.logs,
  });

  factory GuestPhoneData.of(LocalDb db) {
    final habits = db.habits();
    final entries = db.journalEntries();
    final perDay = <String, int>{};
    for (final e in entries) {
      perDay[e.day] = (perDay[e.day] ?? 0) + 1;
    }
    return GuestPhoneData(
      habits: habits.length,
      activeHabits: habits.where((h) => !h.archived).length,
      routines: db.categories().length,
      groupNames: [for (final g in db.groups()) g.name],
      // The phone's main journal joins the account's own main journal.
      journals: db.journals().where((j) => !j.isMain).length,
      journalEntries: entries.length,
      journalPrompts: db.journalPrompts().length,
      entriesPerDay: perDay,
      dayNotes: db.allDayNotes().where((n) => n.note.trim().isNotEmpty).length,
      logs: db.allEntries().length,
    );
  }

  final int habits;
  final int activeHabits;
  final int routines;

  /// The phone's groups. One whose name the account already has joins that
  /// group instead of adding one ([LocalDb.joinSameNamedGroups], G27).
  final List<String> groupNames;

  int get groups => groupNames.length;

  /// Journals besides the main one.
  final int journals;
  final int journalEntries;
  final int journalPrompts;
  final Map<String, int> entriesPerDay;
  final int dayNotes;

  /// Ticks and values on habits.
  final int logs;

  /// Nothing worth asking about: no habits, routines or writing (an empty
  /// main journal doesn't count).
  bool get isEmpty =>
      habits == 0 &&
      routines == 0 &&
      groups == 0 &&
      journals == 0 &&
      journalEntries == 0 &&
      journalPrompts == 0 &&
      dayNotes == 0;

  /// "12 habits, 3 routines and 40 journal entries", for the sheet.
  String get summary {
    String count(int n, String one, String many) => '$n ${n == 1 ? one : many}';
    final parts = [
      if (habits > 0) count(habits, 'habit', 'habits'),
      if (routines > 0) count(routines, 'routine', 'routines'),
      if (groups > 0) count(groups, 'group', 'groups'),
      if (journalEntries > 0)
        count(journalEntries, 'journal entry', 'journal entries'),
      if (journals > 0) count(journals, 'other journal', 'other journals'),
      if (journalPrompts > 0)
        count(journalPrompts, 'reflection prompt', 'reflection prompts'),
      if (dayNotes > 0) count(dayNotes, 'day note', 'day notes'),
    ];
    if (parts.isEmpty) return 'nothing yet';
    if (parts.length == 1) return parts.first;
    return '${parts.sublist(0, parts.length - 1).join(', ')} and '
        '${parts.last}';
  }
}

/// A guest has logged in to an account it didn't create on this phone. The
/// session exists, but the phone stays the guest's, untouched, until the
/// person chooses ([AppController.finishGuestLogin]) or cancels
/// ([AppController.cancelGuestLogin]).
class GuestLoginChoice {
  GuestLoginChoice({
    required this.serverUrl,
    required this.login,
    required this.phone,
  });

  final String serverUrl;

  /// The server's answer to the log-in: `{user, session_id, token}`.
  final Map<String, dynamic> login;

  /// What the phone holds.
  final GuestPhoneData phone;

  String get token => login['token'] as String;

  String get email =>
      (login['user'] as Map<String, dynamic>)['email'] as String;
}

/// Adding the phone's data would take the account past one of the server's
/// limits. Nothing was moved; [message] says what doesn't fit.
class GuestDataDoesNotFit implements Exception {
  const GuestDataDoesNotFit(this.message);

  final String message;

  @override
  String toString() => message;
}

/// The server's limits (backend/app/config.py, the defaults a self-hosted
/// server can change), the same as the phone's own (repository.dart).
const _serverHabits = 1024;
const _serverActiveHabits = 512;
const _serverRoutines = 128;
const _serverGroups = 128;
const _serverJournals = 32;
const _serverJournalEntries = 50000;
const _serverJournalEntriesPerDay = 128;
const _serverJournalPrompts = 100;

/// Journals: the account's main journal counts toward its limit, and takes
/// in the phone's main journal; an account without one gets the phone's.
Future<String?> _journalsOver(
  ApiClient api,
  GuestPhoneData phone,
  String? Function(int account, int adding, int limit, String what) over,
) async {
  final journals = await api.accountJournals();
  final hasMain = journals.any((j) => j['is_main'] == true);
  return over(
    journals.length,
    phone.journals + (hasMain ? 0 : 1),
    _serverJournals,
    'journals',
  );
}

/// Groups: one with the name of an account group (capitals ignored) joins it,
/// so only the others add to the account's count.
Future<String?> _groupsOver(
  ApiClient api,
  GuestPhoneData phone,
  String? Function(int account, int adding, int limit, String what) over,
) async {
  if (phone.groups == 0) return null;
  final account = await api.accountGroups();
  final names = {
    for (final g in account) (g['name'] as String).trim().toLowerCase(),
  };
  final adding = {
    for (final name in phone.groupNames)
      if (!names.contains(name.trim().toLowerCase())) name.trim().toLowerCase(),
  }.length;
  return over(account.length, adding, _serverGroups, 'groups');
}

/// How many entries one page of `GET /api/journal` holds at most.
const _journalPage = 200;

/// Why the phone's data can't go into the account [api] is signed in to, in
/// words for people, or null when it all fits. Reads the account's lists
/// only; changes nothing. Not checked: habit-day logs (365,000 per account)
/// and the allowances for deleted rows, which an account almost never nears;
/// the server would still refuse what goes past them.
Future<String?> guestDataDoesNotFit(ApiClient api, GuestPhoneData phone) async {
  String? over(int account, int adding, int limit, String what) {
    if (adding == 0 || account + adding <= limit) return null;
    final room = max(0, limit - account);
    return 'Your account has room for $room more $what; this phone has '
        '$adding. Nothing was moved.';
  }

  final habits = await api.accountHabits();
  final active = habits.where((h) => h['archived_on'] == null).length;
  final problem =
      over(habits.length, phone.habits, _serverHabits, 'habits') ??
      over(active, phone.activeHabits, _serverActiveHabits, 'active habits') ??
      over(
        (await api.accountRoutines()).length,
        phone.routines,
        _serverRoutines,
        'routines',
      ) ??
      await _groupsOver(api, phone, over) ??
      await _journalsOver(api, phone, over) ??
      over(
        (await api.accountJournalPrompts()).length,
        phone.journalPrompts,
        _serverJournalPrompts,
        'reflection prompts',
      );
  if (problem != null || phone.journalEntries == 0) return problem;

  // Journal entries: in all, and on each day the phone wrote something.
  final days = phone.entriesPerDay.keys.toList()..sort();
  final first = await api.accountJournalEntries(
    start: days.first,
    end: days.last,
    limit: _journalPage,
  );
  final total = (await api.accountJournalEntries(limit: 1)).total;
  final all = over(
    total,
    phone.journalEntries,
    _serverJournalEntries,
    'journal entries',
  );
  if (all != null) return all;
  final perDay = <String, int>{};
  void count(List<JournalEntry> items) {
    for (final e in items) {
      perDay[e.day] = (perDay[e.day] ?? 0) + 1;
    }
  }

  count(first.items);
  var offset = first.items.length;
  var more = first.hasMore;
  while (more) {
    final page = await api.accountJournalEntries(
      start: days.first,
      end: days.last,
      offset: offset,
      limit: _journalPage,
    );
    count(page.items);
    offset += page.items.length;
    more = page.hasMore && page.items.isNotEmpty;
  }
  for (final day in days) {
    final account = perDay[day] ?? 0;
    final adding = phone.entriesPerDay[day]!;
    if (account + adding > _serverJournalEntriesPerDay) {
      return 'On ${dayMonthYear(parseDay(day))} your account has $account '
          'journal entries and this '
          'phone has $adding: a day holds $_serverJournalEntriesPerDay at '
          'most. Nothing was moved.';
    }
  }
  return null;
}
