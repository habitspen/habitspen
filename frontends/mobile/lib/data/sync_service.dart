import 'dart:async';

import 'package:flutter/foundation.dart';

import '../core/dates.dart';
import '../core/models.dart';
import 'api_client.dart';
import 'local_db.dart';
import 'repository.dart';

/// What a running sync round is doing right now, for UI loading states.
enum SyncPhase { idle, downloading, uploading }

/// Keeps the phone's database and the server in step.
///
/// One round: upload everything changed here (in parts of at most 500 rows),
/// then apply everything changed on the server since the last round (in
/// pages, until the server says there is no more). Each reply is applied in
/// one local transaction together with the new cursor, so a reply that never
/// arrives just means the same rows are sent again next time, which is
/// harmless. If the server cannot be reached the round is tried again later;
/// nothing is lost in the meantime.
///
/// The server checks every row against its rules. A row it refuses is never
/// sent again: the phone takes the server's version instead, or removes the
/// row when the server has none (so the phone and the server always agree).
///
/// When the server's rate limits answer "too many requests" (429), the phone
/// waits as long as the reply's Retry-After says before it tries again, rather
/// than asking again with every edit; progress so far is kept.
///
/// Each reply names the server's database. When that changes, the database
/// was restored from a backup, and the phone starts over: it either sends
/// everything it holds ("resend", after the server was lost) or keeps only
/// the changes it never sent ("discard", after going back in time on
/// purpose), then downloads everything again.
///
/// The server removes deletion markers after 90 days. A phone that hasn't
/// synced for longer may hold things deleted elsewhere since, so the server
/// tells it to start fresh (`restart: "purged"`): it keeps every change of
/// its own, marks what it had from the server as unconfirmed, downloads
/// everything, and then removes what didn't come back (the things deleted
/// meanwhile). Its own changes to records the server had go up as `known`;
/// the server refuses one whose record is gone ("It was deleted on another
/// device"), so a deletion always wins over an edit from before the purge.
class SyncService extends ChangeNotifier {
  SyncService({
    required this.repository,
    required this.api,
    required this.onUnauthorized,
  });

  final Repository repository;
  final ApiClient api;

  /// Called when the server no longer accepts this device's session.
  /// The refusal says why: [ApiException.accountDeleted] when the account
  /// itself is gone.
  final void Function(ApiException error) onUnauthorized;

  static const _uploadDelay = Duration(milliseconds: 800);
  static const _interval = Duration(seconds: 60);

  /// Rows per upload; the server accepts at most 500.
  static const maxUploadRows = 500;

  /// Requests in one round, to stop a server that misbehaves from keeping
  /// the phone busy forever. A round that stops here goes on next time.
  static const _maxRequests = 400;

  bool _syncing = false;
  bool _initialSync = false;
  SyncPhase _phase = SyncPhase.idle;
  int _downloadedRows = 0;
  final ValueNotifier<bool> _initialSyncNotifier = ValueNotifier<bool>(false);
  bool _again = false;
  bool _started = false;
  int _generation = 0;
  Timer? _debounce;
  Timer? _periodic;

  /// After a 429: no round before this moment, and [_resume] starts one then.
  DateTime? _waitUntil;
  Timer? _resume;

  /// How long to wait after a 429 that doesn't say.
  static const _defaultWait = Duration(seconds: 30);

  /// Set in `meta` while this phone has not yet completed its first full
  /// download for the signed-in account. Cleared as soon as a round finishes.
  static const initialSyncKey = 'initial_sync';

  bool get syncing => _syncing;

  /// True while the phone is downloading an account's data for the first time
  /// (after logging into a new device or switching accounts). False once the
  /// first full round finishes, so background polls never flash skeletons.
  bool get isInitialSync => _syncing && _initialSync;

  /// Fires only when [isInitialSync] flips between true and false, so screens
  /// can swap skeletons for real content without rebuilding on normal polls.
  ValueListenable<bool> get initialSyncListenable => _initialSyncNotifier;

  /// Whether the active round is downloading remote data or uploading local
  /// changes.
  SyncPhase get phase => _phase;

  /// Number of remote rows applied so far in the current sync round.
  int get downloadedRows => _downloadedRows;

  void _updateInitialSyncNotifier() {
    final next = _syncing && _initialSync;
    if (_initialSyncNotifier.value != next) {
      _initialSyncNotifier.value = next;
    }
  }

  /// When the last successful round finished, if any since the app started.
  DateTime? lastSyncedAt;

  /// Why the last round failed, or null if it succeeded.
  String? lastError;

  /// True when the last round failed because the server was unreachable.
  bool offline = false;

  /// True when the server said this version of the app is too old to sync.
  /// Everything keeps working on the phone; syncing resumes after an update.
  bool outdated = false;

  /// Changes the server refused in the last round, and why (the first
  /// reason), or null when there were none.
  String? rejectedNote;

  /// Dismisses [rejectedNote] once the user has seen it in Settings.
  void dismissRejectedNote() {
    if (rejectedNote == null) return;
    rejectedNote = null;
    notifyListeners();
  }

  /// Whether the periodic 60-second timer is currently active (for tests).
  @visibleForTesting
  bool get hasPeriodicTimer => _periodic != null && _periodic!.isActive;

  /// Begins syncing now and then once a minute.
  void start() {
    _generation++;
    _started = true;
    _periodic?.cancel();
    _periodic = Timer.periodic(_interval, (_) => sync());
    sync();
  }

  void stop() {
    _generation++;
    _started = false;
    _syncing = false;
    _initialSync = false;
    _phase = SyncPhase.idle;
    _downloadedRows = 0;
    _updateInitialSyncNotifier();
    _again = false;
    _debounce?.cancel();
    _periodic?.cancel();
    _resume?.cancel();
    _debounce = _periodic = _resume = null;
    _waitUntil = null;
    lastSyncedAt = null;
    lastError = null;
    offline = false;
    outdated = false;
    rejectedNote = null;
  }

  /// Syncs shortly after a local change, batching quick successive edits.
  void schedule() {
    if (outdated) return;
    _debounce?.cancel();
    _debounce = Timer(_uploadDelay, sync);
  }

  /// Runs one round. Returns true if it succeeded.
  ///
  /// Pass [manual] = true for an explicit user "Sync now" tap, which clears
  /// any previous [rejectedNote] once the round succeeds with no new refusals.
  Future<bool> sync({bool manual = false}) async {
    if (api.token == null) return false;
    final waitUntil = _waitUntil;
    if (waitUntil != null && DateTime.now().isBefore(waitUntil)) {
      lastError =
          'The server asked to wait. Syncing again in '
          '${_inWords(waitUntil.difference(DateTime.now()))}.';
      notifyListeners();
      return false;
    }
    if (_syncing) {
      _again = true; // something changed mid-round; go again afterwards
      return false;
    }
    final gen = _generation;
    final db = repository.db;
    final needsInitial =
        db.meta(initialSyncKey) != null || db.meta('database_id') == null;
    if (needsInitial && db.meta(initialSyncKey) == null) {
      db.setMeta(initialSyncKey, '1');
    }
    _initialSync = needsInitial;
    _downloadedRows = 0;
    _phase = needsInitial ? SyncPhase.downloading : SyncPhase.uploading;
    _syncing = true;
    _updateInitialSyncNotifier();
    notifyListeners();

    var ok = false;
    try {
      final completed = await _round(gen, manual: manual);
      if (!completed || gen != _generation || api.token == null) return false;
      if (db.meta(initialSyncKey) != null) {
        db.setMeta(initialSyncKey, null);
      }
      _initialSync = false;
      final wasOutdated = outdated;
      lastSyncedAt = DateTime.now();
      lastError = null;
      offline = false;
      outdated = false;
      _waitUntil = null;
      if (wasOutdated && _started && _periodic == null) {
        _periodic = Timer.periodic(_interval, (_) => sync());
      }
      ok = true;
    } on ApiException catch (error) {
      if (gen != _generation || api.token == null) return false;
      if (error.unauthorized) {
        onUnauthorized(error);
      } else if (error.rateLimited) {
        // Wait as long as the server asked, then go on where this round stopped.
        final wait = error.retryAfter ?? _defaultWait;
        _waitUntil = DateTime.now().add(wait);
        _resume?.cancel();
        _resume = Timer(wait, sync);
        lastError = error.message;
        offline = false;
      } else {
        lastError = error.message;
        offline = error.offline;
        if (error.outdated) {
          outdated = true;
          _periodic?.cancel();
          _periodic = null;
          _debounce?.cancel();
          _debounce = null;
        }
      }
    } catch (error) {
      if (gen != _generation || api.token == null) return false;
      lastError = 'Sync failed unexpectedly.';
      offline = false;
      debugPrint('Sync failed: $error');
    } finally {
      if (gen == _generation) {
        _syncing = false;
        _phase = SyncPhase.idle;
        _updateInitialSyncNotifier();
        notifyListeners();
        if (_again) {
          _again = false;
          if (ok && !outdated) schedule();
        }
      }
    }
    return ok;
  }

  /// Set in `meta` when a guest's data has just moved into an account
  /// (AppController.login, AppController.finishGuestLogin): the next round
  /// downloads first.
  static const guestMoveKey = 'guest_move';

  /// The first round after a guest's data moved into a brand-new account
  /// (DECISIONS.md T8). Before anything uploads, it downloads the account,
  /// so the phone knows the account's main journal: normally the phone's
  /// own (sent at sign-up), but when that id was taken the account has
  /// another one, and the phone's entries move into it
  /// ([LocalDb.adoptAccountMainJournal]). Uploading first would send entries
  /// for a journal the server doesn't have; it refuses those, and a refused
  /// row is removed from the phone. Then the round uploads everything as
  /// usual: each record keeps its id, so a lost reply only sends the same
  /// rows again.
  Future<bool> _downloadBeforeGuestMove(int gen) async {
    final db = repository.db;
    _phase = SyncPhase.downloading;
    var startedOver = false;
    for (var request = 0; request < _maxRequests; request++) {
      if (gen != _generation || api.token == null) return false;
      final cursor = int.tryParse(db.meta('cursor') ?? '') ?? 0;
      final response = await api.sync(
        cursor,
        DirtyRows.empty.toJson(),
        today: todayString(),
      );
      if (gen != _generation || api.token == null) return false;
      final databaseId =
          (response['database'] as Map<String, dynamic>)['id'] as String;
      if (databaseId != db.meta('database_id') ||
          response['restart'] == 'purged') {
        // The account's first reply to this phone (every row already waits
        // to upload, so there is nothing to resend or drop): download from
        // the start, once.
        if (startedOver) throw StateError('the server keeps starting over');
        startedOver = true;
        db.transaction(() {
          db.setMeta('database_id', databaseId);
          db.setMeta('cursor', null);
        });
        continue;
      }
      var pageRows = 0;
      db.transaction(() {
        pageRows = _applyChanges(db, response, joinDayNotes: true);
        db.setMeta('cursor', '${response['cursor']}');
      });
      _downloadedRows += pageRows;
      if (pageRows > 0) notifyListeners();
      if (response['more'] != true) {
        db.transaction(() {
          final now = DateTime.now().millisecondsSinceEpoch;
          db.adoptAccountMainJournal(now);
          db.joinSameNamedGroups(now);
          db.setMeta(guestMoveKey, null);
        });
        repository.notifyRemoteChange();
        return true;
      }
      repository.notifyRemoteChange();
    }
    return false;
  }

  /// Applies a reply's `changes` (inside the caller's transaction) and returns
  /// how many rows were included in the page. With [joinDayNotes] (the
  /// download before a guest's data moves in), a day with a note on the phone
  /// and in the account keeps both ([LocalDb.joinRemoteDayNote]).
  static int _applyChanges(
    LocalDb db,
    Map<String, dynamic> response, {
    bool joinDayNotes = false,
  }) {
    final now = DateTime.now().millisecondsSinceEpoch;
    final changes = response['changes'] as Map<String, dynamic>;
    var count = 0;
    final categories = changes['categories'] as List;
    for (final row in categories) {
      db.applyRemoteCategory(
        HabitCategory.fromJson(row as Map<String, dynamic>),
      );
    }
    count += categories.length;
    // Servers before migration 0024 don't send groups.
    final groups = changes['groups'] as List? ?? const [];
    for (final row in groups) {
      db.applyRemoteGroup(HabitGroup.fromJson(row as Map<String, dynamic>));
    }
    count += groups.length;
    final habits = changes['habits'] as List;
    for (final row in habits) {
      db.applyRemoteHabit(Habit.fromJson(row as Map<String, dynamic>));
    }
    count += habits.length;
    final entries = changes['entries'] as List;
    for (final row in entries) {
      db.applyRemoteEntry(Entry.fromJson(row as Map<String, dynamic>));
    }
    count += entries.length;
    final dayNotes = changes['day_notes'] as List;
    for (final row in dayNotes) {
      final note = DayNote.fromJson(row as Map<String, dynamic>);
      if (joinDayNotes) {
        db.joinRemoteDayNote(note, now);
      } else {
        db.applyRemoteDayNote(note);
      }
    }
    count += dayNotes.length;
    final journals = changes['journals'] as List? ?? const [];
    for (final row in journals) {
      db.applyRemoteJournal(Journal.fromJson(row as Map<String, dynamic>));
    }
    count += journals.length;
    final prompts = changes['journal_prompts'] as List? ?? const [];
    for (final row in prompts) {
      db.applyRemoteJournalPrompt(
        JournalPrompt.fromJson(row as Map<String, dynamic>),
      );
    }
    count += prompts.length;
    final journalEntries = changes['journal_entries'] as List? ?? const [];
    for (final row in journalEntries) {
      db.applyRemoteJournalEntry(
        JournalEntry.fromJson(row as Map<String, dynamic>),
      );
    }
    count += journalEntries.length;
    return count;
  }

  Future<bool> _round(int gen, {required bool manual}) async {
    final db = repository.db;
    if (db.meta(guestMoveKey) != null && !await _downloadBeforeGuestMove(gen)) {
      return false;
    }
    var uploads = db.dirtyRows().split(maxRows: maxUploadRows);
    var next = 0;
    var startedOver = false;
    var freshStart = false;
    var refused = 0;
    String? reason;

    for (var request = 0; request < _maxRequests; request++) {
      if (gen != _generation || api.token == null) return false;
      final sent = next < uploads.length ? uploads[next] : DirtyRows.empty;
      final nextPhase = sent.count == 0
          ? SyncPhase.downloading
          : SyncPhase.uploading;
      if (_phase != nextPhase) {
        _phase = nextPhase;
        notifyListeners();
      }
      final cursor = int.tryParse(db.meta('cursor') ?? '') ?? 0;
      final response = await api.sync(
        cursor,
        sent.toJson(),
        today: todayString(),
      );
      if (gen != _generation || api.token == null) return false;

      final database = response['database'] as Map<String, dynamic>;
      final databaseId = database['id'] as String;
      if (databaseId != db.meta('database_id')) {
        // A database this phone hasn't synced with: restored from a backup,
        // or the first sync of this app version. Start over, once per round.
        if (startedOver) throw StateError('the server keeps changing its id');
        startedOver = true;
        db.transaction(() {
          if (database['after_restore'] == 'discard') {
            db.dropConfirmed();
          } else {
            db.resendEverything();
          }
          db.setMeta('cursor', null);
          db.setMeta('database_id', databaseId);
          db.setMeta('fresh_start', null);
        });
        repository.notifyRemoteChange();
        uploads = db.dirtyRows().split(maxRows: maxUploadRows);
        next = 0;
        continue;
      }

      if (response['restart'] == 'purged') {
        // Behind the server's purge of old deletion markers (class comment).
        // Nothing of this request was saved; start fresh, once per round.
        if (freshStart) throw StateError('the server keeps asking to restart');
        freshStart = true;
        db.transaction(() {
          db.startFresh();
          db.setMeta('cursor', null);
          db.setMeta('fresh_start', '1');
        });
        uploads = db.dirtyRows().split(maxRows: maxUploadRows);
        next = 0;
        continue;
      }

      final rejected = (response['rejected'] as List? ?? const [])
          .cast<Map<String, dynamic>>();
      var told = <Map<String, dynamic>>[];
      final writesBefore = db.writeCount;
      var pageRows = 0;
      db.transaction(() {
        db.markUploaded(sent);
        told = [
          for (final r in rejected)
            if (_settle(db, sent, r)) r,
        ];
        pageRows = _applyChanges(db, response);
        db.setMeta('cursor', '${response['cursor']}');
        if (response['more'] != true && db.meta('fresh_start') != null) {
          // Everything the server has is here now; the rest was deleted.
          db.finishFresh();
          db.setMeta('fresh_start', null);
        }
      });
      if (pageRows > 0) {
        _downloadedRows += pageRows;
        if (_initialSync || response['more'] == true) {
          notifyListeners();
        }
      }
      // Only when the reply changed something on screen: an upload's
      // confirmation and the new cursor are bookkeeping, and a round with
      // nothing new (one a minute, and 0.8 s after every tick) must not make
      // the screens rebuild every figure from the whole history.
      if (db.writeCount != writesBefore) repository.notifyRemoteChange();
      if (told.isNotEmpty) {
        refused += told.length;
        reason ??= told.first['message'] as String?;
      }
      if (rejected.isNotEmpty) {
        debugPrint(
          'Sync: the server refused ${rejected.length} row(s): '
          '${rejected.map((r) => '${r['table']} ${r['reason']}').join(', ')}',
        );
      }

      next++;
      if (next >= uploads.length && response['more'] != true) break;
    }

    if (refused > 0) {
      final suffix = reason == null
          ? '.'
          : (reason.endsWith('.') ? ': $reason' : ': $reason.');
      rejectedNote =
          "$refused ${refused == 1 ? 'change' : 'changes'} couldn't be saved "
          'on the server$suffix';
    } else if (manual) {
      rejectedNote = null;
    }
    return true;
  }

  /// Stops sending a row the server refused (see the class comment).
  /// Returns whether to tell the user: not when the row was a deletion of
  /// something already deleted and purged (the outcome they wanted).
  static bool _settle(LocalDb db, DirtyRows sent, Map<String, dynamic> r) {
    final index = r['index'] as int;
    final server = r['server'] as Map<String, dynamic>?;
    final purged = r['reason'] == 'purged';
    switch (r['table']) {
      case 'categories' when index < sent.categories.length:
        final row = sent.categories[index];
        db.settleRejectedCategory(
          row,
          server == null ? null : HabitCategory.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'groups' when index < sent.groups.length:
        final row = sent.groups[index];
        db.settleRejectedGroup(
          row,
          server == null ? null : HabitGroup.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'habits' when index < sent.habits.length:
        final row = sent.habits[index];
        db.settleRejectedHabit(
          row,
          server == null ? null : Habit.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'entries' when index < sent.entries.length:
        final row = sent.entries[index];
        db.settleRejectedEntry(
          row,
          server == null ? null : Entry.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'day_notes' when index < sent.dayNotes.length:
        final row = sent.dayNotes[index];
        db.settleRejectedDayNote(
          row,
          server == null ? null : DayNote.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'journals' when index < sent.journals.length:
        final row = sent.journals[index];
        db.settleRejectedJournal(
          row,
          server == null ? null : Journal.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'journal_prompts' when index < sent.journalPrompts.length:
        final row = sent.journalPrompts[index];
        db.settleRejectedJournalPrompt(
          row,
          server == null ? null : JournalPrompt.fromJson(server),
        );
        return !(purged && row.deleted);
      case 'journal_entries' when index < sent.journalEntries.length:
        final row = sent.journalEntries[index];
        db.settleRejectedJournalEntry(
          row,
          server == null ? null : JournalEntry.fromJson(server),
        );
        return !(purged && row.deleted);
    }
    return true;
  }

  /// "1 second", "40 seconds", "3 minutes".
  static String _inWords(Duration wait) {
    final seconds = wait.inSeconds + 1;
    if (seconds == 1) return '1 second';
    if (seconds < 60) return '$seconds seconds';
    final minutes = (seconds / 60).ceil();
    return minutes == 1 ? '1 minute' : '$minutes minutes';
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _periodic?.cancel();
    _resume?.cancel();
    _initialSyncNotifier.dispose();
    super.dispose();
  }
}
