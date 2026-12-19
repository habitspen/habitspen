import 'dart:math';

import 'package:flutter/foundation.dart';

import '../core/dates.dart';
import '../core/groups.dart';
import '../core/models.dart';
import '../core/scoring.dart';
import 'local_db.dart';

/// The account's limits, the same as the server's (backend/app/config.py).
/// The phone checks them itself, so a habit it can't keep is never created
/// offline; the server checks them again.
const maxActiveHabits = 512;
const maxHabits = 1024;
const maxCategories = 128;
const maxGroups = 128;

/// Group rows kept, deletions included: the server's `STORED_FACTOR` (3)
/// times [maxGroups] (backend/app/services/store.py).
const maxGroupsStored = maxGroups * 3;
const maxJournals = 32;
const maxJournalsStored = 100;
const maxJournalEntriesPerDay = 128;
const maxJournalNameLength = 40;
const maxJournalEntries = 50000;
const maxJournalPrompts = 100;
const maxJournalTitleLength = 120;
const maxJournalBodyLength = 50000;
const maxJournalPromptLength = 300;
const maxPosition = 100000;

/// [n] with a comma between each group of three digits ("1,024"), the way
/// the server writes its limits.
String groupDigits(int n) {
  final digits = n.abs().toString();
  final out = StringBuffer(n < 0 ? '-' : '');
  for (var i = 0; i < digits.length; i++) {
    if (i > 0 && (digits.length - i) % 3 == 0) out.write(',');
    out.write(digits[i]);
  }
  return out.toString();
}

const _journalColors = <String>{
  'blue',
  'orange',
  'aqua',
  'yellow',
  'magenta',
  'green',
  'violet',
  'red',
  'gray',
};

/// Adding something would go over one of the account's limits.
class QuotaReached implements Exception {
  const QuotaReached(this.message);

  final String message;

  @override
  String toString() => message;
}

class DayItem {
  const DayItem(this.habit, this.entry);

  final Habit habit;
  final Entry? entry;
}

/// Everything the day screen shows.
class DayView {
  const DayView({
    required this.day,
    required this.items,
    required this.score,
    required this.done,
    required this.logged,
    required this.note,
  });

  final String day;
  final List<DayItem> items;

  /// Importance-weighted score 0-100, or null when nothing was due.
  final double? score;
  final int done;
  final int logged;
  final String note;

  int get due => items.length;

  /// Habits fully completed: checked off, at 100%, or stayed clean. Unlike
  /// [done] (which counts streak successes), a percentage habit only counts
  /// here once it reaches 100%. Shown as "x of y done".
  int get complete =>
      items.where((item) => (item.entry?.value ?? 0) >= 100).length;

  /// Avoid habits marked as slipped.
  int get slipped => items
      .where(
        (item) => item.habit.kind == HabitKind.avoid && item.entry?.value == 0,
      )
      .length;

  /// True only when at least one habit is due and every due habit achieved 100
  /// (matches backend `DayOut.is_perfect`, never 99.95% rounded).
  bool get isPerfect => due > 0 && complete == due;
}

class ScorePoint {
  const ScorePoint(
    this.day,
    this.score,
    this.due,
    this.done, [
    this.complete = 0,
    bool? isPerfect,
  ]) : _isPerfect = isPerfect;

  final String day;
  final double? score;
  final int due;

  /// Habits meeting the streak success rule (matches server `done`).
  final int done;

  /// Habits fully completed (`value >= 100`, shown as "x of y done").
  final int complete;

  final bool? _isPerfect;

  /// True only when `due > 0` and every due habit achieved 100.
  bool get isPerfect => _isPerfect ?? (due > 0 && complete == due);
}

class HabitStats {
  const HabitStats({
    required this.currentStreak,
    required this.bestStreak,
    required this.rate7,
    required this.rate30,
    required this.rate90,
    this.average7,
    this.average30,
    this.average90,
    this.totalDone = 0,
  });

  final int currentStreak;
  final int bestStreak;
  final double? rate7;
  final double? rate30;
  final double? rate90;
  final double? average7;
  final double? average30;
  final double? average90;
  final int totalDone;
}

/// The app's data, read from and written to the phone's own database.
///
/// Screens listen to this object and rebuild when it reports a change,
/// whether the change was made here or arrived from the server.
class Repository extends ChangeNotifier {
  Repository(this.db);

  final LocalDb db;

  /// Monotonically increasing revision bumped on every local or remote change.
  int _revision = 0;
  int get revision => _revision;

  final _scoresCache = <(String, String), List<ScorePoint>>{};
  final _perfectRunCache = <String, int>{};
  final _habitStatsCache = <String, Map<String, HabitStats>>{};
  final _earliestDayCache = <String, String>{};
  final _moodStatsCache = <(int, String), MoodStats>{};
  final _dayViewCache = <String, DayView>{};

  /// Per habit, its streak after every day of its history (see
  /// [streakStats]), and the days those tables count along.
  final _streakTables = <String, _StreakTable>{};
  _DayList? _streakDays;

  /// In-memory copies of the habit and routine lists and of every logged
  /// value (habit id -> day -> value), so taps and rebuilds don't re-read
  /// SQLite. Valid while [LocalDb.writeCount] equals [_seenWrites]: any
  /// write made elsewhere (sync, a restore, tests) drops them on next read.
  List<Habit>? _habitsCache;
  List<HabitCategory>? _categoriesCache;
  List<HabitGroup>? _groupsCache;
  Map<String, Map<String, int>>? _valuesCache;
  int _seenWrites = -1;

  void _invalidateCaches() {
    _revision++;
    _habitsCache = null;
    _categoriesCache = null;
    _groupsCache = null;
    _valuesCache = null;
    _scoresCache.clear();
    _perfectRunCache.clear();
    _habitStatsCache.clear();
    _earliestDayCache.clear();
    _moodStatsCache.clear();
    _dayViewCache.clear();
    _streakTables.clear();
    _streakDays = null;
    _seenWrites = db.writeCount;
  }

  /// Android is short of memory (`didHaveMemoryPressure`): drops the
  /// figures worked out from the data (scores, stats, day views, streak
  /// tables), which are rebuilt the next time a screen asks. The data itself
  /// (habits, routines, logged values) stays, and nothing on screen changes.
  void trimMemory() {
    _scoresCache.clear();
    _perfectRunCache.clear();
    _habitStatsCache.clear();
    _earliestDayCache.clear();
    _moodStatsCache.clear();
    _dayViewCache.clear();
    _streakTables.clear();
    _streakDays = null;
  }

  /// Drops every in-memory copy if anything wrote to the database since.
  void _checkFresh() {
    if (db.writeCount != _seenWrites) _invalidateCaches();
  }

  /// Every logged value, from memory (see [_valuesCache]).
  Map<String, Map<String, int>> _values() {
    _checkFresh();
    return _valuesCache ??= db.values();
  }

  /// [byDay] limited to days up to [to] (the same as `db.values(to: to)`).
  static Map<String, int> _upTo(Map<String, int> byDay, String to) {
    if (byDay.keys.every((day) => day.compareTo(to) <= 0)) return byDay;
    return {
      for (final e in byDay.entries)
        if (e.key.compareTo(to) <= 0) e.key: e.value,
    };
  }

  /// Called after every change made on this phone, so it can be uploaded.
  VoidCallback? onLocalChange;

  /// A timestamp for a new edit that is sure to be newer than [previous].

  static int _stamp(int? previous) =>
      max(DateTime.now().millisecondsSinceEpoch, (previous ?? 0) + 1);

  void _changed() {
    _invalidateCaches();
    notifyListeners();
    onLocalChange?.call();
  }

  /// After one entry of [habit] on [day] changed to [value] (null: cleared):
  /// patches the in-memory copies instead of dropping them, so ticking a
  /// habit only recomputes what that one entry can affect. Falls back to a
  /// full refresh when the copies were already out of date before the write.
  void _entryChanged(Habit habit, String day, int? value, int writesBefore) {
    if (_seenWrites != writesBefore) return _changed();
    final cachedHabits = _habitsCache;
    final values = _valuesCache;
    Habit? current;
    if (cachedHabits != null) {
      for (final h in cachedHabits) {
        if (h.id == habit.id) current = h;
      }
    }
    if (values == null || current == null) return _changed();

    _revision++;
    _seenWrites = db.writeCount;
    if (value == null) {
      final byDay = values[habit.id];
      byDay?.remove(day);
      if (byDay != null && byDay.isEmpty) values.remove(habit.id);
    } else {
      (values[habit.id] ??= {})[day] = value;
    }

    for (final today in _habitStatsCache.keys.toList()) {
      if (day.compareTo(today) > 0) continue;
      final old = _habitStatsCache[today]!;
      final logged = _upTo(values[habit.id] ?? const <String, int>{}, today);
      _habitStatsCache[today] = Map<String, HabitStats>.unmodifiable({
        ...old,
        habit.id: _statsFor(current, logged, today),
      });
    }
    _scoresCache.removeWhere(
      (range, _) =>
          range.$1.compareTo(day) <= 0 && day.compareTo(range.$2) <= 0,
    );
    _perfectRunCache.removeWhere((today, _) => day.compareTo(today) < 0);
    _dayViewCache.remove(day);
    _streakTables.remove(habit.id);
    _earliestDayCache.removeWhere(
      (today, earliest) =>
          day.compareTo(today) <= 0 && day.compareTo(earliest) <= 0,
    );
    _moodStatsCache.clear();
    notifyListeners();
    onLocalChange?.call();
  }

  /// The write count before an edit, with the in-memory copies brought up
  /// to date first, so the edit can patch them afterwards.
  int _checkedWrites() {
    _checkFresh();
    return db.writeCount;
  }

  /// After a change that no cached figure depends on (a day note) or only
  /// journal figures do ([journal]).
  void _sideChanged(int writesBefore, {bool journal = false}) {
    if (_seenWrites != writesBefore) return _changed();
    _revision++;
    _seenWrites = db.writeCount;
    // A day's note is part of its view.
    _dayViewCache.clear();
    if (journal) _moodStatsCache.clear();
    notifyListeners();
    onLocalChange?.call();
  }

  /// Tells the screens that data arrived from the server.
  void notifyRemoteChange() {
    _invalidateCaches();
    notifyListeners();
  }

  // ---------------------------------------------------------------- reading

  List<HabitCategory> get categories {
    _checkFresh();
    return _categoriesCache ??= List.unmodifiable(db.categories());
  }

  /// The groups, in the person's order (empty ones included).
  List<HabitGroup> get groups {
    _checkFresh();
    return _groupsCache ??= List.unmodifiable(db.groups());
  }

  /// All habits, archived ones included.
  List<Habit> get habits {
    _checkFresh();
    return _habitsCache ??= List.unmodifiable(db.habits());
  }

  List<Journal> get journals => db.journals();

  Journal? get mainJournal => db.mainJournal();

  int journalEntryCount(Journal journal) =>
      db.journalEntryCount(journal.id, isMain: journal.isMain);

  List<JournalEntry> journalEntriesForJournal(Journal journal) =>
      db.journalEntriesForJournal(journal.id, isMain: journal.isMain);

  List<JournalEntry> get journalEntries => db.journalEntries();

  List<JournalEntry> journalEntriesForHabit(String habitId) =>
      db.journalEntriesForHabit(habitId);

  List<JournalEntry> journalEntriesOn(String day) => db.journalEntriesOn(day);

  List<JournalPrompt> get journalPrompts => db.journalPrompts();

  /// Where `meta` says this phone is used without an account (`'guest'`).
  static const modeKey = 'mode';

  /// Used without an account (DECISIONS.md T6): the data is this phone's
  /// own, with the same limits as an account.
  bool get isGuest => db.meta(modeKey) == 'guest';

  /// The main journal, made on this phone when there is none (a guest has no
  /// server to make it). Named "Journal" like every account's.
  Journal ensureMainJournal() {
    final existing = db.mainJournal();
    if (existing != null) return existing;
    final journal = Journal(
      id: newId(),
      name: 'Journal',
      color: 'orange',
      isMain: true,
      updatedAt: _stamp(null),
    );
    db.putJournal(journal, dirty: true);
    notifyRemoteChange();
    return journal;
  }

  /// Changes made here that have not reached the server yet.
  int get pendingChanges => db.dirtyCount();

  /// What is due and logged on [day]. Memoized per repository revision
  /// (Today asks for the picked day and the 7 days of its week on every
  /// rebuild).
  DayView dayView(String day) {
    _checkFresh();
    final cached = _dayViewCache[day];
    if (cached != null) return cached;
    final view = _readDayView(day);
    if (_dayViewCache.length >= 64) _dayViewCache.clear();
    _dayViewCache[day] = view;
    return view;
  }

  DayView _readDayView(String day) {
    final entries = db.entriesOn(day);
    final items = <DayItem>[];
    for (final habit in habits) {
      final entry = entries[habit.id];
      if (entry == null && !Plan(habit).scheduled(day)) continue;
      items.add(DayItem(habit, entry));
    }
    final note = db.dayNote(day);
    return DayView(
      day: day,
      items: items,
      score: dayScore([
        for (final item in items) (item.habit.weight, item.entry?.value),
      ]),
      done: items
          .where((item) => isSuccess(item.habit.kind, item.entry?.value))
          .length,
      logged: items.where((item) => item.entry != null).length,
      note: note == null || note.deleted ? '' : note.note,
    );
  }

  /// The daily score for every day from [start] to [end], inclusive.
  /// Memoized per repository revision so widget rebuilds/taps don't rescan SQLite.
  List<ScorePoint> scores(String start, String end) {
    final values = _values();
    final cached = _scoresCache[(start, end)];
    if (cached != null) return cached;
    final habits = this.habits;
    final plans = {for (final habit in habits) habit.id: Plan(habit)};
    final points = <ScorePoint>[];
    for (var day = start; day.compareTo(end) <= 0; day = addDays(day, 1)) {
      final counted = <(int, int?)>[];
      var done = 0;
      var complete = 0;
      for (final habit in habits) {
        final value = values[habit.id]?[day];
        if (value == null && !plans[habit.id]!.scheduled(day)) continue;
        counted.add((habit.weight, value));
        if (isSuccess(habit.kind, value)) done++;
        if (value != null && value >= 100) complete++;
      }
      points.add(
        ScorePoint(
          day,
          dayScore(counted),
          counted.length,
          done,
          complete,
          counted.isNotEmpty && complete == counted.length,
        ),
      );
    }
    final frozen = List<ScorePoint>.unmodifiable(points);
    if (_scoresCache.length >= 16) _scoresCache.clear();
    _scoresCache[(start, end)] = frozen;
    return frozen;
  }

  /// Earliest day with habit history (earliest start date or logged entry),
  /// clamped to `<= today`. Memoized per repository revision.
  String earliestDataDay(String today) {
    final values = _values();
    final cached = _earliestDayCache[today];
    if (cached != null) return cached;
    var earliest = today;
    for (final h in habits) {
      if (h.startDate.isNotEmpty && h.startDate.compareTo(earliest) < 0) {
        earliest = h.startDate;
      }
    }
    for (final byDay in values.values) {
      for (final day in byDay.keys) {
        if (day.compareTo(earliest) < 0) earliest = day;
      }
    }
    if (earliest.compareTo(today) > 0) earliest = today;
    if (_earliestDayCache.length >= 4) _earliestDayCache.clear();
    _earliestDayCache[today] = earliest;
    return earliest;
  }

  /// Maximum history scanned for perfect-day streaks (~10 years), matching Web.
  static const maxHistoryDays = 3660;

  /// Consecutive perfect (exact 100%) days before [today], skipping days with
  /// nothing due (the owner's choice, 26 November 2026). Memoized per revision.
  int perfectRunBefore(String today) {
    final values = _values();
    final cached = _perfectRunCache[today];
    if (cached != null) return cached;
    final habits = this.habits;
    if (habits.isEmpty) {
      _perfectRunCache[today] = 0;
      return 0;
    }
    final plans = {for (final habit in habits) habit.id: Plan(habit)};
    var earliest = today;
    for (final h in habits) {
      if (h.startDate.compareTo(earliest) < 0) earliest = h.startDate;
    }
    for (final byDay in values.values) {
      for (final day in byDay.keys) {
        if (day.compareTo(earliest) < 0) earliest = day;
      }
    }
    final historyFloor = addDays(today, -maxHistoryDays);
    if (earliest.compareTo(historyFloor) < 0) earliest = historyFloor;
    final yesterday = addDays(today, -1);
    if (earliest.compareTo(yesterday) > 0) {
      _perfectRunCache[today] = 0;
      return 0;
    }
    var streak = 0;
    for (
      var day = yesterday;
      day.compareTo(earliest) >= 0;
      day = addDays(day, -1)
    ) {
      final counted = <(int, int?)>[];
      for (final habit in habits) {
        final value = values[habit.id]?[day];
        if (value == null && !plans[habit.id]!.scheduled(day)) continue;
        counted.add((habit.weight, value));
      }
      if (counted.isEmpty) continue;
      if (!isPerfectDay(counted)) break;
      streak++;
    }
    if (_perfectRunCache.length >= 4) _perfectRunCache.clear();
    _perfectRunCache[today] = streak;
    return streak;
  }

  /// Everything logged for one habit, by day.
  Map<String, Entry> entriesFor(String habitId) => {
    for (final entry in db.entriesFor(habitId)) entry.day: entry,
  };

  /// Streaks, completion rates, and percentage averages for every habit, by id.
  /// Memoized per repository revision.
  Map<String, HabitStats> habitStats(String today) {
    final values = _values();
    final cached = _habitStatsCache[today];
    if (cached != null) return cached;
    final result = <String, HabitStats>{};
    for (final habit in habits) {
      final logged = _upTo(values[habit.id] ?? const <String, int>{}, today);
      result[habit.id] = _statsFor(habit, logged, today);
    }
    final frozen = Map<String, HabitStats>.unmodifiable(result);
    if (_habitStatsCache.length >= 4) _habitStatsCache.clear();
    _habitStatsCache[today] = frozen;
    return frozen;
  }

  /// Every habit's current and best streak as of [day], for a day other
  /// than today on the Today screen: only [HabitStats.currentStreak] and
  /// [HabitStats.bestStreak] are filled in (rates are null, totals 0).
  ///
  /// The same numbers as [habitStats] (scoring.dart `streaks`), read from a
  /// table of each habit's streak after every day of its history, so picking
  /// another day costs a lookup per habit instead of a walk through all of
  /// its history (65 ms a day change on a Galaxy A15 with 50 habits and 540
  /// days). The tables are built once per revision; a tick rebuilds only the
  /// ticked habit's.
  Map<String, HabitStats> streakStats(String day) {
    final values = _values();
    final result = <String, HabitStats>{};
    for (final habit in habits) {
      final streak =
          _streakTable(habit, values)?.on(day) ??
          streaks(
            Plan(habit),
            _upTo(values[habit.id] ?? const <String, int>{}, day),
            day,
          );
      result[habit.id] = HabitStats(
        currentStreak: streak.current,
        bestStreak: streak.best,
        rate7: null,
        rate30: null,
        rate90: null,
      );
    }
    return result;
  }

  /// Builds the streak table of the habit with [habitId] if it isn't built
  /// yet (for warming them up a habit at a time while the phone is idle).
  void warmStreakTable(String habitId) {
    final values = _values();
    for (final habit in habits) {
      if (habit.id == habitId) _streakTable(habit, values);
    }
  }

  _StreakTable? _streakTable(Habit habit, Map<String, Map<String, int>> v) {
    final cached = _streakTables[habit.id];
    if (cached != null) return cached;
    final byDay = v[habit.id] ?? const <String, int>{};
    final plan = Plan(habit);
    var first = plan.start;
    for (final day in byDay.keys) {
      if (day.compareTo(first) < 0) first = day;
    }
    final end = todayString();
    if (first.isEmpty || first.compareTo(end) > 0) return null;
    final days = _streakDays = _DayList.covering(_streakDays, first, end);
    final table = _StreakTable.build(plan, byDay, days, first);
    _streakTables[habit.id] = table;
    return table;
  }

  /// One habit's figures from its values logged up to [today].
  static HabitStats _statsFor(
    Habit habit,
    Map<String, int> logged,
    String today,
  ) {
    final plan = Plan(habit);
    final streak = streaks(plan, logged, today);
    final w7 = windowStats(plan, logged, today, 7);
    final w30 = windowStats(plan, logged, today, 30);
    final w90 = windowStats(plan, logged, today, 90);
    return HabitStats(
      currentStreak: streak.current,
      bestStreak: streak.best,
      rate7: w7.rate,
      rate30: w30.rate,
      rate90: w90.rate,
      average7: w7.average,
      average30: w30.average,
      average90: w90.average,
      totalDone: logged.values.where((v) => isSuccess(habit.kind, v)).length,
    );
  }

  // ---------------------------------------------------------------- categories

  /// Throws [QuotaReached] when the account has [maxCategories] already.
  /// Without a [color], a new routine uses 'gray' (the editor picks 'yellow').
  /// When [habitIds] is supplied, attaches those habits in the same transaction.
  HabitCategory addCategory(
    String name, {
    String color = 'gray',
    String? startTime,
    String? endTime,
    String icon = defaultRoutineIcon,
    int weekdays = defaultRoutineWeekdays,
    String sound = defaultRoutineSound,
    String vibration = defaultRoutineVibration,
    List<String>? habitIds,
  }) {
    final existing = db.categories();
    if (existing.length >= maxCategories) {
      throw const QuotaReached(
        'You can have up to $maxCategories routines. '
        'Delete a routine to add a new one.',
      );
    }
    final category = HabitCategory(
      id: newId(),
      name: name.trim(),
      color: color,
      startTime: startTime,
      endTime: startTime == null ? null : endTime,
      icon: normalizeRoutineIcon(icon),
      weekdays: normalizeRoutineWeekdays(weekdays),
      sound: normalizeRoutineSound(sound),
      vibration: normalizeRoutineVibration(vibration),
      position: existing.isEmpty
          ? 0
          : min(existing.map((c) => c.position).reduce(max) + 1, maxPosition),
      updatedAt: _stamp(null),
    );
    db.transaction(() {
      db.putCategory(category, dirty: true);
      if (habitIds != null) {
        _setCategoryHabits(category.id, habitIds);
      }
    });
    _changed();
    return category;
  }

  /// Saves a routine's name, colour, start/end time (null: none), icon,
  /// reminder settings, and optionally its exact habit memberships in one
  /// transaction.
  void updateCategory(
    HabitCategory category, {
    required String name,
    required String color,
    required String? startTime,
    String? endTime,
    bool clearEndTime = false,
    String? icon,
    int? weekdays,
    String? sound,
    String? vibration,
    List<String>? habitIds,
  }) {
    db.transaction(() {
      db.putCategory(
        category.copyWith(
          name: name.trim(),
          color: color,
          startTime: startTime,
          clearStartTime: startTime == null,
          endTime: endTime,
          clearEndTime: clearEndTime || startTime == null,
          icon: icon,
          weekdays: weekdays,
          sound: sound,
          vibration: vibration,
          updatedAt: _stamp(category.updatedAt),
        ),
        dirty: true,
      );
      if (habitIds != null) {
        _setCategoryHabits(category.id, habitIds);
      }
    });
    _changed();
  }

  /// Updates only habits whose membership in [categoryId] actually changed,
  /// preserving their other routines and archived habits.
  void _setCategoryHabits(String categoryId, List<String> habitIds) {
    final wanted = habitIds.toSet();
    for (final habit in db.habits()) {
      final current = habit.effectiveCategoryIds;
      final has = current.contains(categoryId);
      final want = wanted.contains(habit.id);
      if (has == want) continue;
      final next = want
          ? [...current, categoryId]
          : [
              for (final id in current)
                if (id != categoryId) id,
            ];
      db.putHabit(
        habit.copyWith(categoryIds: next, updatedAt: _stamp(habit.updatedAt)),
        dirty: true,
      );
    }
  }

  /// Deletes the category. Its habits keep their other routines and leave this one.
  /// Like every deletion, it keeps no text (`deletion` in core/models.dart).
  void deleteCategory(HabitCategory category) {
    db.transaction(() {
      db.putCategory(
        category.deletion(_stamp(category.updatedAt)),
        dirty: true,
      );
      for (final habit in db.habits().where(
        (h) => h.effectiveCategoryIds.contains(category.id),
      )) {
        final remaining = [
          for (final id in habit.effectiveCategoryIds)
            if (id != category.id) id,
        ];
        db.putHabit(
          habit.copyWith(
            categoryIds: remaining,
            updatedAt: _stamp(habit.updatedAt),
          ),
          dirty: true,
        );
      }
      for (final entry in db.journalEntriesForCategory(category.id)) {
        db.putJournalEntry(
          entry.copyWith(
            clearCategory: true,
            updatedAt: _stamp(entry.updatedAt),
          ),
          dirty: true,
        );
      }
    });
    _changed();
  }

  // ---------------------------------------------------------------- groups

  /// Why [name] can't be a group's name, in words for people, or null (G16).
  /// [renaming] is the group being renamed: its own name (in other capitals)
  /// is fine.
  String? groupNameProblem(String name, {HabitGroup? renaming}) =>
      groupNameIssue(name, groups, renaming: renaming);

  /// A new group at the end of the list, with [habitIds] moved into it.
  /// Throws [QuotaReached] at [maxGroups], and [ArgumentError] when
  /// [groupNameProblem] has something to say.
  HabitGroup addGroup(String name, {Iterable<String> habitIds = const []}) {
    final problem = groupNameProblem(name);
    if (problem != null) throw ArgumentError(problem);
    final existing = db.groups();
    if (existing.length >= maxGroups) {
      throw const QuotaReached(
        'You can have up to $maxGroups groups. '
        'Delete a group to add a new one.',
      );
    }
    if (db.totalGroupRows() >= maxGroupsStored) {
      throw const QuotaReached(
        'This phone holds $maxGroupsStored groups, deleted ones included, '
        'which is the most it can store.',
      );
    }
    final group = HabitGroup(
      id: newId(),
      name: name.trim(),
      position: existing.isEmpty
          ? 0
          : min(existing.map((g) => g.position).reduce(max) + 1, maxPosition),
      updatedAt: _stamp(null),
    );
    db.transaction(() {
      db.putGroup(group, dirty: true);
      _moveHabits(habitIds, group.id);
    });
    _changed();
    return group;
  }

  /// Renames [group]. Throws [ArgumentError] when [groupNameProblem] has
  /// something to say.
  void renameGroup(HabitGroup group, String name) {
    final problem = groupNameProblem(name, renaming: group);
    if (problem != null) throw ArgumentError(problem);
    final stored = db.group(group.id) ?? group;
    if (stored.name == name.trim()) return;
    db.putGroup(
      stored.copyWith(name: name.trim(), updatedAt: _stamp(stored.updatedAt)),
      dirty: true,
    );
    _changed();
  }

  /// Deletes [group]; its habits (archived ones too) stay, without a group
  /// (G13). Like every deletion, it keeps no text.
  void deleteGroup(HabitGroup group) {
    final stored = db.group(group.id) ?? group;
    db.transaction(() {
      db.putGroup(stored.deletion(_stamp(stored.updatedAt)), dirty: true);
      for (final habit in db.habits().where((h) => h.groupId == group.id)) {
        db.putHabit(
          habit.copyWith(clearGroup: true, updatedAt: _stamp(habit.updatedAt)),
          dirty: true,
        );
      }
    });
    _changed();
  }

  /// Stores the groups' order given by [ordered].
  void reorderGroups(List<HabitGroup> ordered) {
    db.transaction(() {
      for (var position = 0; position < ordered.length; position++) {
        final group = db.group(ordered[position].id) ?? ordered[position];
        if (group.position == position) continue;
        db.putGroup(
          group.copyWith(position: position, updatedAt: _stamp(group.updatedAt)),
          dirty: true,
        );
      }
    });
    _changed();
  }

  /// Puts the habits with [habitIds] in the group [groupId], or in none.
  /// A habit already there isn't touched.
  void moveHabitsToGroup(Iterable<String> habitIds, String? groupId) {
    db.transaction(() => _moveHabits(habitIds, groupId));
    _changed();
  }

  void _moveHabits(Iterable<String> habitIds, String? groupId) {
    final live = {for (final g in db.groups()) g.id};
    for (final id in habitIds.toSet()) {
      final habit = db.habit(id);
      if (habit == null || habit.deleted) continue;
      final current = live.contains(habit.groupId) ? habit.groupId : null;
      if (current == groupId) continue;
      db.putHabit(
        groupId == null
            ? habit.copyWith(clearGroup: true, updatedAt: _stamp(habit.updatedAt))
            : habit.copyWith(groupId: groupId, updatedAt: _stamp(habit.updatedAt)),
        dirty: true,
      );
    }
  }

  /// Reorder on Tiles (G23): the habits' new order, and each one's group,
  /// which changes when a habit was dragged past a group heading.
  void arrangeHabits(List<Habit> ordered, Map<String, String?> groupOf) {
    db.transaction(() {
      for (var position = 0; position < ordered.length; position++) {
        final habit = db.habit(ordered[position].id) ?? ordered[position];
        final wantsGroup = groupOf.containsKey(habit.id);
        final group = wantsGroup ? groupOf[habit.id] : habit.groupId;
        if (habit.position == position && group == habit.groupId) continue;
        db.putHabit(
          (group == null
                  ? habit.copyWith(clearGroup: true)
                  : habit.copyWith(groupId: group))
              .copyWith(position: position, updatedAt: _stamp(habit.updatedAt)),
          dirty: true,
        );
      }
    });
    _changed();
  }

  // ---------------------------------------------------------------- habits

  Habit addHabit({
    required String name,
    required HabitKind kind,
    required int weight,
    required int weekdays,
    required String startDate,
    String description = '',
    String? reminderTime,
    String color = 'blue',
    String icon = '',
    String tileSize = 'compact',
    String? categoryId,
    List<String>? categoryIds,
    String? groupId,
  }) {
    final existing = db.habits(); // archived ones included, like the server
    if (existing.where((h) => !h.archived).length >= maxActiveHabits) {
      throw const QuotaReached(
        'You can have up to $maxActiveHabits active habits. '
        'Archive or delete one to add a new one.',
      );
    }
    if (existing.length >= maxHabits) {
      throw QuotaReached(
        'You can have up to ${groupDigits(maxHabits)} habits, archived ones included. '
        'Delete a habit to add a new one.',
      );
    }
    final resolvedIds = normalizeCategoryIds(categoryIds, categoryId);
    final habit = Habit(
      id: newId(),
      name: name.trim(),
      description: description.trim(),
      kind: kind,
      weight: weight,
      schedule: [Segment(startDate, weekdays)],
      reminderTime: reminderTime,
      color: color,
      icon: icon,
      tileSize: normalizeTileSize(tileSize),
      categoryId: resolvedIds.isEmpty ? null : resolvedIds.first,
      categoryIds: resolvedIds,
      groupId: groupId,
      position: existing.isEmpty
          ? 0
          : min(existing.map((h) => h.position).reduce(max) + 1, maxPosition),
      startDate: startDate,
      updatedAt: _stamp(null),
    );
    db.putHabit(habit, dirty: true);
    _changed();
    return habit;
  }

  /// Updates a habit's Today tile width ('compact' or 'wide') and queues sync.
  void setTileSize(Habit habit, String tileSize) {
    final next = normalizeTileSize(tileSize);
    if (habit.tileSize == next) return;
    saveHabit(habit.copyWith(tileSize: next));
  }

  /// Saves an edited habit. Build [edited] with `copyWith` from the stored one.
  void saveHabit(Habit edited) {
    final stored = db.habit(edited.id);
    if (stored != null &&
        stored.archived &&
        !edited.archived &&
        db.habits().where((h) => !h.archived).length >= maxActiveHabits) {
      throw const QuotaReached(
        'You can have up to $maxActiveHabits active habits. '
        'Archive or delete one to restore this one.',
      );
    }
    db.putHabit(
      edited.copyWith(updatedAt: _stamp(stored?.updatedAt)),
      dirty: true,
    );
    _changed();
  }

  /// Stops the habit being due from [today] on. Its history is kept.
  void archiveHabit(Habit habit, String today) =>
      saveHabit(habit.copyWith(archivedOn: today));

  void restoreHabit(Habit habit) {
    if (habit.archived &&
        db.habits().where((h) => !h.archived).length >= maxActiveHabits) {
      throw const QuotaReached(
        'You can have up to $maxActiveHabits active habits. '
        'Archive or delete one to restore this one.',
      );
    }
    saveHabit(habit.copyWith(clearArchived: true));
  }

  /// Removes the habit and its whole log, keeping no text.
  /// Linked journal entries stay intact with `habitId` cleared (J1).
  void deleteHabit(Habit habit) {
    final stored = db.habit(habit.id);
    db.transaction(() {
      db.putHabit(habit.deletion(_stamp(stored?.updatedAt)), dirty: true);
      db.deleteLog(habit.id);
      for (final entry in db.journalEntriesForHabit(habit.id)) {
        db.putJournalEntry(
          entry.copyWith(clearHabit: true, updatedAt: _stamp(entry.updatedAt)),
          dirty: true,
        );
      }
    });
    _changed();
  }

  /// Stores the display order given by [ordered].
  void reorderHabits(List<Habit> ordered) {
    db.transaction(() {
      for (var position = 0; position < ordered.length; position++) {
        final habit = ordered[position];
        if (habit.position == position) continue;
        db.putHabit(
          habit.copyWith(
            position: position,
            updatedAt: _stamp(habit.updatedAt),
          ),
          dirty: true,
        );
      }
    });
    _changed();
  }

  // ---------------------------------------------------------------- logging

  /// Logs [value] (0-100) for a habit on a day. A null [note] keeps the
  /// note that is already there.
  void logEntry(Habit habit, String day, int value, {String? note}) {
    final writesBefore = _checkedWrites();
    final stored = db.entry(habit.id, day);
    final keptNote = stored == null || stored.deleted ? '' : stored.note;
    var normalized = value.clamp(0, 100);
    if (habit.kind != HabitKind.percent) {
      normalized = normalized >= 100 ? 100 : 0;
    }
    db.putEntry(
      Entry(
        habitId: habit.id,
        day: day,
        value: normalized,
        note: note ?? keptNote,
        updatedAt: _stamp(stored?.updatedAt),
      ),
      dirty: true,
    );
    _entryChanged(habit, day, normalized, writesBefore);
  }

  /// Back to "not logged" for that habit and day. Returns the entry that was
  /// there (its value and note, for Undo), or null when there was none.
  Entry? clearEntry(Habit habit, String day) {
    final writesBefore = _checkedWrites();
    final stored = db.entry(habit.id, day);
    if (stored == null || stored.deleted) return null;
    db.putEntry(stored.deletion(_stamp(stored.updatedAt)), dirty: true);
    _entryChanged(habit, day, null, writesBefore);
    return stored;
  }

  void setDayNote(String day, String note) {
    final writesBefore = _checkedWrites();
    final stored = db.dayNote(day);
    final text = note.trim();
    if (text.isEmpty && (stored == null || stored.deleted)) return;
    db.putDayNote(
      // An empty note is stored as a deletion.
      DayNote(
        day: day,
        note: text,
        updatedAt: _stamp(stored?.updatedAt),
        deleted: text.isEmpty,
      ),
      dirty: true,
    );
    _sideChanged(writesBefore);
  }

  // ---------------------------------------------------------------- journal

  static String _clampCodePoints(String text, int maxPoints) {
    if (text.runes.length <= maxPoints) return text;
    return String.fromCharCodes(text.runes.take(maxPoints));
  }

  static void _validateLink(String? habitId, String? categoryId) {
    final hasHabit = habitId != null && habitId.isNotEmpty;
    final hasCategory = categoryId != null && categoryId.isNotEmpty;
    if (hasHabit && hasCategory) {
      throw ArgumentError(
        'A journal entry can link to either a habit or a routine, not both.',
      );
    }
  }

  static String _normalizeJournalColor(String color) {
    final lower = color.trim().toLowerCase();
    return _journalColors.contains(lower) ? lower : 'orange';
  }

  Journal addJournal(String name, {String color = 'orange'}) {
    final writesBefore = _checkedWrites();
    final trimmed = name.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError('Journal name cannot be empty.');
    }
    if (trimmed.runes.length > maxJournalNameLength) {
      throw ArgumentError(
        'Journal name cannot exceed $maxJournalNameLength characters.',
      );
    }
    final existing = db.journals();
    if (existing.length >= maxJournals) {
      throw const QuotaReached(
        'You can have up to $maxJournals journals. '
        'Delete a journal to add a new one.',
      );
    }
    if (db.totalJournalRows() >= maxJournalsStored) {
      throw const QuotaReached(
        'You can have up to $maxJournalsStored journals. '
        'Delete a journal to add a new one.',
      );
    }
    final journal = Journal(
      id: newId(),
      name: trimmed,
      color: _normalizeJournalColor(color),
      isMain: false,
      position: existing.isEmpty
          ? 0
          : min(existing.map((j) => j.position).reduce(max) + 1, maxPosition),
      updatedAt: _stamp(null),
    );
    db.putJournal(journal, dirty: true);
    _sideChanged(writesBefore, journal: true);
    return journal;
  }

  void updateJournal(
    Journal journal, {
    required String name,
    required String color,
  }) {
    final writesBefore = _checkedWrites();
    final trimmed = name.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError('Journal name cannot be empty.');
    }
    if (trimmed.runes.length > maxJournalNameLength) {
      throw ArgumentError(
        'Journal name cannot exceed $maxJournalNameLength characters.',
      );
    }
    final stored = db.journal(journal.id);
    db.putJournal(
      journal.copyWith(
        name: trimmed,
        color: _normalizeJournalColor(color),
        updatedAt: _stamp(stored?.updatedAt ?? journal.updatedAt),
      ),
      dirty: true,
    );
    _sideChanged(writesBefore, journal: true);
  }

  void deleteJournal(Journal journal) {
    final writesBefore = _checkedWrites();
    if (journal.isMain) {
      throw ArgumentError("The main journal can't be deleted.");
    }
    final stored = db.journal(journal.id);
    db.transaction(() {
      db.putJournal(
        journal.deletion(_stamp(stored?.updatedAt ?? journal.updatedAt)),
        dirty: true,
      );
      db.deleteJournalEntries(journal.id);
    });
    _sideChanged(writesBefore, journal: true);
  }

  JournalEntry addJournalEntry({
    required String day,
    required String body,
    String title = '',
    String? journalId,
    int? entryAt,
    JournalMood? mood,
    Iterable<String> tags = const [],
    String? habitId,
    String? categoryId,
    String promptText = '',
  }) {
    final writesBefore = _checkedWrites();
    final trimmedTitle = title.trim();
    if (trimmedTitle.runes.length > maxJournalTitleLength) {
      throw ArgumentError(
        'Journal entry title cannot exceed $maxJournalTitleLength characters.',
      );
    }
    final trimmed = body.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError('Journal entry body cannot be empty.');
    }
    if (trimmed.runes.length > maxJournalBodyLength) {
      throw ArgumentError(
        'Journal entry body cannot exceed ${groupDigits(maxJournalBodyLength)} characters.',
      );
    }
    final resolvedHabitId = habitId != null && habitId.isNotEmpty
        ? habitId
        : null;
    final resolvedCategoryId = categoryId != null && categoryId.isNotEmpty
        ? categoryId
        : null;
    _validateLink(resolvedHabitId, resolvedCategoryId);

    if (db.journalEntriesOn(day).length >= maxJournalEntriesPerDay) {
      throw const QuotaReached(
        'You can have up to $maxJournalEntriesPerDay journal entries per day.',
      );
    }

    final existing = db.journalEntries();
    if (existing.length >= maxJournalEntries) {
      throw QuotaReached(
        'You can have up to ${groupDigits(maxJournalEntries)} journal entries. '
        'Delete an entry to add a new one.',
      );
    }

    final resolvedJournalId = (journalId != null && journalId.isNotEmpty)
        ? journalId
        : db.mainJournal()?.id;

    final entry = JournalEntry(
      id: newId(),
      day: day,
      entryAt: entryAt ?? clock().millisecondsSinceEpoch,
      title: trimmedTitle,
      body: trimmed,
      journalId: resolvedJournalId,
      mood: mood,
      tags: normalizeJournalTags(tags),
      habitId: resolvedHabitId,
      categoryId: resolvedCategoryId,
      promptText: _clampCodePoints(promptText.trim(), maxJournalPromptLength),
      sourceLabel: '',
      updatedAt: _stamp(null),
    );
    db.putJournalEntry(entry, dirty: true);
    _sideChanged(writesBefore, journal: true);
    return entry;
  }

  JournalEntry updateJournalEntry(
    JournalEntry entry, {
    String? day,
    String? title,
    String? body,
    String? journalId,
    JournalMood? mood,
    bool clearMood = false,
    Iterable<String>? tags,
    String? habitId,
    bool clearHabit = false,
    String? categoryId,
    bool clearCategory = false,
    String? promptText,
  }) {
    final writesBefore = _checkedWrites();
    final stored = db.journalEntry(entry.id);
    final nextTitle = (title ?? entry.title).trim();
    if (nextTitle.runes.length > maxJournalTitleLength) {
      throw ArgumentError(
        'Journal entry title cannot exceed $maxJournalTitleLength characters.',
      );
    }
    final nextBody = (body ?? entry.body).trim();
    if (nextBody.isEmpty) {
      throw ArgumentError('Journal entry body cannot be empty.');
    }
    if (nextBody.runes.length > maxJournalBodyLength) {
      throw ArgumentError(
        'Journal entry body cannot exceed ${groupDigits(maxJournalBodyLength)} characters.',
      );
    }
    if (day != null &&
        day != entry.day &&
        db.journalEntriesOn(day).length >= maxJournalEntriesPerDay) {
      throw const QuotaReached(
        'You can have up to $maxJournalEntriesPerDay journal entries per day.',
      );
    }
    final nextHabitId = clearHabit
        ? null
        : (habitId != null
              ? (habitId.isEmpty ? null : habitId)
              : entry.habitId);
    final nextCategoryId = clearCategory
        ? null
        : (categoryId != null
              ? (categoryId.isEmpty ? null : categoryId)
              : entry.categoryId);
    _validateLink(nextHabitId, nextCategoryId);

    final nextJournalId = (journalId != null && journalId.isNotEmpty)
        ? journalId
        : entry.journalId;

    // J4: Always preserve AI provenance (`sourceLabel`) when editing an entry.
    final preservedSource = stored?.sourceLabel ?? entry.sourceLabel;
    final updated = JournalEntry(
      id: entry.id,
      day: day ?? entry.day,
      entryAt: entry.entryAt,
      title: nextTitle,
      body: nextBody,
      journalId: nextJournalId,
      mood: clearMood ? null : (mood ?? entry.mood),
      tags: tags != null ? normalizeJournalTags(tags) : entry.tags,
      habitId: nextHabitId,
      categoryId: nextCategoryId,
      promptText: promptText != null
          ? _clampCodePoints(promptText.trim(), maxJournalPromptLength)
          : entry.promptText,
      sourceLabel: preservedSource,
      updatedAt: _stamp(stored?.updatedAt ?? entry.updatedAt),
    );
    db.putJournalEntry(updated, dirty: true);
    _sideChanged(writesBefore, journal: true);
    return updated;
  }

  void deleteJournalEntry(JournalEntry entry) {
    final writesBefore = _checkedWrites();
    final stored = db.journalEntry(entry.id);
    db.putJournalEntry(
      entry.deletion(_stamp(stored?.updatedAt ?? entry.updatedAt)),
      dirty: true,
    );
    _sideChanged(writesBefore, journal: true);
  }

  JournalPrompt addJournalPrompt(String text) {
    final writesBefore = _checkedWrites();
    final trimmed = text.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError('Prompt text cannot be empty.');
    }
    if (trimmed.runes.length > maxJournalPromptLength) {
      throw ArgumentError(
        'Prompt text cannot exceed $maxJournalPromptLength characters.',
      );
    }
    final existing = db.journalPrompts();
    if (existing.length >= maxJournalPrompts) {
      throw const QuotaReached(
        'You can have up to $maxJournalPrompts custom prompts. '
        'Delete a prompt to add a new one.',
      );
    }
    final prompt = JournalPrompt(
      id: newId(),
      text: trimmed,
      position: existing.isEmpty
          ? 0
          : min(existing.map((p) => p.position).reduce(max) + 1, maxPosition),
      updatedAt: _stamp(null),
    );
    db.putJournalPrompt(prompt, dirty: true);
    _sideChanged(writesBefore, journal: true);
    return prompt;
  }

  JournalPrompt updateJournalPrompt(JournalPrompt prompt, String text) {
    final writesBefore = _checkedWrites();
    final trimmed = text.trim();
    if (trimmed.isEmpty) {
      throw ArgumentError('Prompt text cannot be empty.');
    }
    if (trimmed.runes.length > maxJournalPromptLength) {
      throw ArgumentError(
        'Prompt text cannot exceed $maxJournalPromptLength characters.',
      );
    }
    final stored = db.journalPrompt(prompt.id);
    final updated = prompt.copyWith(
      text: trimmed,
      updatedAt: _stamp(stored?.updatedAt ?? prompt.updatedAt),
    );
    db.putJournalPrompt(updated, dirty: true);
    _sideChanged(writesBefore, journal: true);
    return updated;
  }

  void deleteJournalPrompt(JournalPrompt prompt) {
    final writesBefore = _checkedWrites();
    final stored = db.journalPrompt(prompt.id);
    db.putJournalPrompt(
      prompt.deletion(_stamp(stored?.updatedAt ?? prompt.updatedAt)),
      dirty: true,
    );
    _sideChanged(writesBefore, journal: true);
  }

  /// Mood distribution and completed-day habit score averages for the last
  /// [days] days (J5: matches backend `GET /api/stats/mood`). Memoized per
  /// repository revision.
  MoodStats moodStats(int days, {String? today}) {
    final effectiveToday = today ?? todayString();
    final cached = _moodStatsCache[(days, effectiveToday)];
    if (cached != null) return cached;

    final start = addDays(effectiveToday, -days);
    final yesterday = addDays(effectiveToday, -1);
    final counts = <JournalMood, int>{for (final m in JournalMood.values) m: 0};
    var totalEntries = 0;
    final latestCompletedByDay = <String, JournalEntry>{};

    for (final entry in db.journalEntries()) {
      if (entry.day.compareTo(start) < 0 ||
          entry.day.compareTo(effectiveToday) > 0) {
        continue;
      }
      totalEntries++;
      final mood = entry.mood;
      if (mood == null) continue;
      counts[mood] = (counts[mood] ?? 0) + 1;

      if (entry.day.compareTo(effectiveToday) < 0) {
        final prev = latestCompletedByDay[entry.day];
        if (prev == null ||
            entry.entryAt > prev.entryAt ||
            (entry.entryAt == prev.entryAt &&
                entry.id.compareTo(prev.id) > 0)) {
          latestCompletedByDay[entry.day] = entry;
        }
      }
    }

    final scoreByDay = <String, double?>{
      if (start.compareTo(yesterday) <= 0)
        for (final p in scores(start, yesterday)) p.day: p.score,
    };

    final sumByMood = <JournalMood, double>{
      for (final m in JournalMood.values) m: 0.0,
    };
    final daysByMood = <JournalMood, int>{
      for (final m in JournalMood.values) m: 0,
    };

    for (final entry in latestCompletedByDay.entries) {
      final score = scoreByDay[entry.key];
      final mood = entry.value.mood;
      if (score == null || mood == null) continue;
      daysByMood[mood] = (daysByMood[mood] ?? 0) + 1;
      sumByMood[mood] = (sumByMood[mood] ?? 0.0) + score;
    }

    final buckets = [
      for (final m in JournalMood.values)
        MoodBucket(
          mood: m,
          entryCount: counts[m] ?? 0,
          daysCount: daysByMood[m] ?? 0,
          averageScore: (daysByMood[m] ?? 0) == 0
              ? null
              : double.parse(
                  (sumByMood[m]! / daysByMood[m]!).toStringAsFixed(1),
                ),
        ),
    ];

    final stats = MoodStats(
      days: days,
      totalEntries: totalEntries,
      moodCounts: Map<JournalMood, int>.unmodifiable(counts),
      byMood: List<MoodBucket>.unmodifiable(buckets),
    );
    if (_moodStatsCache.length >= 8) _moodStatsCache.clear();
    _moodStatsCache[(days, effectiveToday)] = stats;
    return stats;
  }
}

/// Consecutive days, as `yyyy-MM-dd` strings, from [first] to [last]: shared
/// by every habit's [_StreakTable], so building one doesn't redo the date
/// arithmetic.
class _DayList {
  _DayList(this.first, this.days)
    : index = {for (var i = 0; i < days.length; i++) days[i]: i};

  /// A list reaching from [from] to [to], reusing [old] when it already does.
  factory _DayList.covering(_DayList? old, String from, String to) {
    if (old != null &&
        old.first.compareTo(from) <= 0 &&
        old.days.isNotEmpty &&
        old.days.last == to) {
      return old;
    }
    final start = old != null && old.first.compareTo(from) < 0
        ? old.first
        : from;
    final days = <String>[];
    for (var d = start; d.compareTo(to) <= 0; d = addDays(d, 1)) {
      days.add(d);
    }
    return _DayList(start, days);
  }

  final String first;
  final List<String> days;

  /// Where each day is in [days].
  final Map<String, int> index;
}

/// One habit's streak after each day from [first] up to the day the table
/// was built (today), counted exactly as scoring.dart `streaks` counts (a
/// success adds one, a missed due day resets), plus the best so far.
class _StreakTable {
  _StreakTable(
    this.plan,
    this.byDay,
    this.list,
    this.offset,
    this.runs,
    this.bests,
  );

  factory _StreakTable.build(
    Plan plan,
    Map<String, int> byDay,
    _DayList list,
    String first,
  ) {
    final offset = list.index[first]!;
    final count = list.days.length - offset;
    final runs = List<int>.filled(count, 0);
    final bests = List<int>.filled(count, 0);
    var run = 0;
    var best = 0;
    for (var i = 0; i < count; i++) {
      final day = list.days[offset + i];
      final value = byDay[day];
      if (isSuccess(plan.kind, value)) {
        run++;
      } else if (plan.scheduled(day)) {
        run = 0;
      }
      if (run > best) best = run;
      runs[i] = run;
      bests[i] = best;
    }
    return _StreakTable(plan, byDay, list, offset, runs, bests);
  }

  final Plan plan;
  final Map<String, int> byDay;
  final _DayList list;
  final int offset;
  final List<int> runs;
  final List<int> bests;

  String get first => list.days[offset];

  /// The streaks as of [day], as `streaks(plan, values up to day, day)`
  /// returns them, or null when [day] is outside the table or so far back
  /// that `streaks` would cut its history short (then the caller asks it).
  ({int current, int best})? on(String day) {
    if (day.compareTo(first) < 0) return (current: 0, best: 0);
    if (first.compareTo(addDays(day, -maxHistoryDays)) < 0) return null;
    final at = list.index[day];
    if (at == null) return null;
    final i = at - offset;
    if (i < 0 || i >= runs.length) return null;
    final runBefore = i > 0 ? runs[i - 1] : 0;
    final bestBefore = i > 0 ? bests[i - 1] : 0;
    // The day asked about is the walk's last day: there, an unlogged due
    // day is still pending and doesn't reset the run.
    final value = byDay[day];
    final int current;
    if (isSuccess(plan.kind, value)) {
      current = runBefore + 1;
    } else if (plan.scheduled(day) && value != null) {
      current = 0;
    } else {
      current = runBefore;
    }
    return (
      current: current,
      best: current > bestBefore ? current : bestBefore,
    );
  }
}
