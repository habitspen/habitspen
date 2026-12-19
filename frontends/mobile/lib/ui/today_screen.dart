import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import 'collection_sheet.dart';
import 'habit_detail_screen.dart';
import 'habit_form_screen.dart';
import 'hp_controls.dart'
    show
        HpPillButton,
        HpPillVariant,
        HpRaisedButton,
        hpMoveNextTo,
        showHpBottomSheet;
import 'hp_form_parts.dart' show HpRevealIn;
import 'hp_icons.dart';
import 'hp_skeleton.dart';
import 'hp_theme.dart';
import 'journal_composer_sheet.dart';
import 'today_carousel.dart';
import 'today_habit_grid.dart';
import 'today_view.dart';
import 'today_week_header.dart';

/// Today screen rebuilt across all 4 themes (`Light`, `Dark`, `Black`,
/// `Liquid Glass`):
/// - Header (`Dec.` + animated month slide, optional `Today` pill, Calendar
///   toggle, `56 dp` animated Score Ring + `U5` 100% celebration)
/// - 7-day swipeable week strip & smooth animated month calendar (`U2` past
///   editable, future view-only preview)
/// - `PageView` Routine Snap Cards with live countdown & in-place habit ticks
/// - 2-column masonry Habit Tiles with streaks, Check/Avoid/Percent controls &
///   Edit Layout drag/resize
/// - Dashed `"Write about today"` row & floating Create FAB + translucent
///   scrim + staggered 2-row menu (`U1`: Routine & Habit)
class TodayScreen extends StatefulWidget {
  const TodayScreen({
    super.key,
    required this.day,
    this.jumpTodaySeq = 0,
    required this.onDayChanged,
    this.onEditingChanged,
  });

  /// Counts synchronous `buildWeekBars` computations for adjacent-week
  /// pre-warming tests.
  @visibleForTesting
  static int debugWeekBarsComputes = 0;

  /// The day to show, or null for today.
  final String? day;

  /// Incremented when the user taps the Today tab while already on it, so an
  /// off-week browse glides back to this week even if `day` is already today.
  final int jumpTodaySeq;
  final ValueChanged<String?> onDayChanged;
  final ValueChanged<bool>? onEditingChanged;

  @override
  State<TodayScreen> createState() => _TodayScreenState();
}

@immutable
class _RoutineVisualSnap {
  const _RoutineVisualSnap({
    required this.id,
    required this.name,
    required this.icon,
    required this.paletteKey,
    required this.time,
    required this.ampm,
    required this.duration,
    required this.days,
    required this.state,
    required this.statusKind,
    required this.status,
    required this.isFeatured,
    required this.total,
    required this.finished,
    required this.habitCount,
    required this.itemSignature,
  });

  factory _RoutineVisualSnap.from(TodayRoutineCard r) => _RoutineVisualSnap(
    id: r.id,
    name: r.name,
    icon: r.icon,
    paletteKey: r.palette.key,
    time: r.time,
    ampm: r.ampm,
    duration: r.duration,
    days: r.days,
    state: r.state,
    statusKind: r.statusKind,
    status: r.status,
    isFeatured: r.isFeatured,
    total: r.total,
    finished: r.finished,
    habitCount: r.habitCount,
    itemSignature: [
      for (final it in r.items) '${it.habit.id}:${it.entry?.value ?? -1}',
    ].join(','),
  );

  final String id;
  final String name;
  final HpIconName icon;
  final String paletteKey;
  final String time;
  final String ampm;
  final String? duration;
  final String days;
  final RoutineCardState state;
  final RoutineStatusKind statusKind;
  final String status;
  final bool isFeatured;
  final int total;
  final int finished;
  final int habitCount;
  final String itemSignature;

  bool sameAs(_RoutineVisualSnap o) =>
      id == o.id &&
      name == o.name &&
      icon == o.icon &&
      paletteKey == o.paletteKey &&
      time == o.time &&
      ampm == o.ampm &&
      duration == o.duration &&
      days == o.days &&
      state == o.state &&
      statusKind == o.statusKind &&
      status == o.status &&
      isFeatured == o.isFeatured &&
      total == o.total &&
      finished == o.finished &&
      habitCount == o.habitCount &&
      itemSignature == o.itemSignature;
}

class _DayVisualSnapshot {
  const _DayVisualSnapshot({
    required this.isFuture,
    required this.routines,
    required this.tiles,
    required this.entryCount,
    required this.archivedCount,
  });

  final bool isFuture;
  final List<_RoutineVisualSnap> routines;
  final List<TodayHabitTile> tiles;
  final int entryCount;
  final int archivedCount;

  bool routinesSameAs(_DayVisualSnapshot other) {
    if (isFuture != other.isFuture || routines.length != other.routines.length) {
      return false;
    }
    for (var i = 0; i < routines.length; i++) {
      if (!routines[i].sameAs(other.routines[i])) return false;
    }
    return true;
  }

  bool habitsSameAs(_DayVisualSnapshot other) {
    if (isFuture != other.isFuture || tiles.length != other.tiles.length) {
      return false;
    }
    for (var i = 0; i < tiles.length; i++) {
      if (!tiles[i].sameAs(other.tiles[i])) return false;
    }
    return true;
  }

  bool footerSameAs(_DayVisualSnapshot other) =>
      isFuture == other.isFuture &&
      entryCount == other.entryCount &&
      archivedCount == other.archivedCount;
}

class _TodayScreenState extends State<TodayScreen>
    with TickerProviderStateMixin {
  static const _celebrationDuration = Duration(milliseconds: 2800);

  late String _selectedDay;
  late bool _followingToday;
  late String _lastToday;

  /// Week offset currently shown in the week strip when browsing another week
  /// without selecting a day yet (`null` follows `_selectedDay`'s week).
  int? _viewWeekOffset;
  bool _draggingTile = false;

  /// Per-section GPU fade-and-lift reveals when switching days: each section
  /// animates only if something visible in it actually changed.
  late final AnimationController _routinesRevealCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 240),
    value: 1.0,
  );
  late final CurvedAnimation _routinesRevealCurve = CurvedAnimation(
    parent: _routinesRevealCtrl,
    curve: Curves.easeOutCubic,
  );
  late final AnimationController _habitsRevealCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 240),
    value: 1.0,
  );
  late final CurvedAnimation _habitsRevealCurve = CurvedAnimation(
    parent: _habitsRevealCtrl,
    curve: Curves.easeOutCubic,
  );
  late final AnimationController _footerRevealCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 240),
    value: 1.0,
  );
  late final CurvedAnimation _footerRevealCurve = CurvedAnimation(
    parent: _footerRevealCtrl,
    curve: Curves.easeOutCubic,
  );

  /// Crossings into exact 100% today in this session (0 = resting state).
  int _celebrations = 0;
  bool _celebrateLive = false;
  Timer? _celebrationTimer;
  Timer? _minuteTimer;
  late final AppLifecycleListener _lifecycle;
  final ScrollController _scrollController = ScrollController();

  // Create FAB + OverlayPortal menu state.
  final OverlayPortalController _menuOverlay = OverlayPortalController();
  bool _menuOpen = false;
  late final AnimationController _menuAnim = AnimationController(
    vsync: this,
    duration: _menuOpenDuration,
    reverseDuration: const Duration(milliseconds: 200),
    value: 0.0,
  );

  @override
  void initState() {
    super.initState();
    _lastToday = todayString();
    _syncFromProp(widget.day);
    _lifecycle = AppLifecycleListener(
      onPause: () => _minuteTimer?.cancel(),
      onHide: () => _minuteTimer?.cancel(),
      onResume: () {
        _onClockTick();
        _scheduleMinuteTick();
      },
    );
    _scheduleMinuteTick();
  }

  @override
  void didUpdateWidget(covariant TodayScreen old) {
    super.didUpdateWidget(old);
    if (widget.day != old.day) {
      final today = todayString();
      final prevDay = _followingToday ? _lastToday : _selectedDay;
      _syncFromProp(widget.day);
      _viewWeekOffset = null;
      if (_selectedDay != prevDay) {
        _triggerChangedDayReveals(prevDay, _selectedDay, today);
      }
    } else if (widget.jumpTodaySeq != old.jumpTodaySeq) {
      final today = todayString();
      final prevDay = _followingToday ? _lastToday : _selectedDay;
      _selectedDay = today;
      _followingToday = true;
      _viewWeekOffset = null;
      if (prevDay != today) {
        _triggerChangedDayReveals(prevDay, today, today);
      }
    } else {
      _reconcileToday(todayString());
    }
  }

  @override
  void dispose() {
    _minuteTimer?.cancel();
    _celebrationTimer?.cancel();
    _warmTimer?.cancel();
    _weekWarmTimer?.cancel();
    _weekWarmFarTimer?.cancel();
    _dayViewWarmTimer?.cancel();
    _lifecycle.dispose();
    _scrollController.dispose();
    _menuAnim.dispose();
    _routinesRevealCurve.dispose();
    _routinesRevealCtrl.dispose();
    _habitsRevealCurve.dispose();
    _habitsRevealCtrl.dispose();
    _footerRevealCurve.dispose();
    _footerRevealCtrl.dispose();
    super.dispose();
  }

  void _triggerReveal(AnimationController ctrl) {
    if (!mounted) return;
    if (MediaQuery.disableAnimationsOf(context)) {
      ctrl.value = 1.0;
      return;
    }
    ctrl
      ..duration = hpNoMotion(context)
          ? const Duration(milliseconds: 120)
          : const Duration(milliseconds: 240)
      ..forward(from: 0.0);
  }

  _DayVisualSnapshot _snapshotForDay(
    Repository repo,
    String day,
    String today, {
    required bool isDark,
    required bool use24Hour,
  }) {
    final allHabits = repo.habits;
    final categories = repo.categories;
    final isToday = day == today;
    final isFuture = day.compareTo(today) > 0;
    final view = isFuture
        ? buildFutureDayView(day, allHabits)
        : repo.dayView(day);
    final statsByHabit = isFuture || isToday
        ? repo.habitStats(today)
        : repo.streakStats(day);
    final weekDays = weekDates(today, weekOffsetFor(today, day));
    final weekViews = [
      for (final d in weekDays) d.compareTo(today) > 0 ? null : repo.dayView(d),
    ];
    final now = clock();
    final minute = isToday ? now.hour * 60 + now.minute : null;
    final routines = buildTodayRoutines(
      view.items,
      categories,
      allHabits,
      minute,
      isFuture: isFuture,
      use24Hour: use24Hour,
      isDark: isDark,
    );
    final tiles = buildTodayHabitTiles(
      view,
      statsByHabit,
      weekViews,
      today: today,
      isDark: isDark,
      isFuture: isFuture,
    );
    return _DayVisualSnapshot(
      isFuture: isFuture,
      routines: [for (final r in routines) _RoutineVisualSnap.from(r)],
      tiles: tiles,
      entryCount: isFuture ? 0 : repo.journalEntriesOn(day).length,
      archivedCount: allHabits.where((h) => h.archived).length,
    );
  }

  void _triggerChangedDayReveals(String prevDay, String nextDay, String today) {
    if (!mounted || prevDay == nextDay) return;
    final app = AppScope.maybeOf(context);
    if (app == null) {
      _triggerReveal(_routinesRevealCtrl);
      _triggerReveal(_habitsRevealCtrl);
      _triggerReveal(_footerRevealCtrl);
      return;
    }
    final isDark = context.hp.isDark;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
    final before = _snapshotForDay(
      app.repository,
      prevDay,
      today,
      isDark: isDark,
      use24Hour: use24,
    );
    final after = _snapshotForDay(
      app.repository,
      nextDay,
      today,
      isDark: isDark,
      use24Hour: use24,
    );
    if (!before.routinesSameAs(after)) _triggerReveal(_routinesRevealCtrl);
    if (!before.habitsSameAs(after)) _triggerReveal(_habitsRevealCtrl);
    if (!before.footerSameAs(after)) _triggerReveal(_footerRevealCtrl);
  }

  int _warmedRevision = -1;
  Timer? _warmTimer;
  Timer? _weekWarmTimer;
  Timer? _weekWarmFarTimer;
  Timer? _dayViewWarmTimer;
  (String, int, int)? _warmedAdjacentWeek;
  (int, String)? _weekBarsCacheKey;
  final Map<int, List<WeekBarData>> _weekBarsCache = {};
  (int, String, int, String)? _currentWeekBarsKey;
  List<WeekBarData>? _currentWeekBars;

  void _ensureWeekBarsCacheValid(int revision, String today) {
    final key = (revision, today);
    if (_weekBarsCacheKey != key) {
      _weekBarsCacheKey = key;
      _weekBarsCache.clear();
      _currentWeekBarsKey = null;
      _currentWeekBars = null;
    }
  }

  /// Memoized week bars per `(repo.revision, today, weekOffset)` so swiping
  /// the week strip never rebuilds `Plan(h)` across all habits on Drag Frame 1.
  List<WeekBarData> _weekBarsFor(
    Repository repo,
    String today,
    int offset,
    List<Habit> allHabits,
  ) {
    _ensureWeekBarsCacheValid(repo.revision, today);
    final cached = _weekBarsCache[offset];
    if (cached != null) return cached;
    if (_weekBarsCache.length >= 16) {
      _weekBarsCache.clear();
    }
    final wd = weekDates(today, offset);
    final scoresByDay = {
      for (final s in repo.scores(wd.first, wd.last)) s.day: s,
    };
    TodayScreen.debugWeekBarsComputes++;
    final built = buildWeekBars(wd, today, scoresByDay, null, allHabits);
    _weekBarsCache[offset] = built;
    return built;
  }

  /// Pre-warms adjacent week bars (`±1`, then `±2` when idle) so Drag Frame 1
  /// of the week strip always hits memory cache. Retries up to a bounded limit
  /// while an animation is in flight so a mid-transition build never skips
  /// pre-warming permanently.
  void _warmAdjacentWeeks(
    Repository repo,
    String today,
    int weekOffset,
    int minOffset,
    int maxOffset,
    List<Habit> allHabits,
  ) {
    final key = (today, weekOffset, repo.revision);
    if (_warmedAdjacentWeek == key) return;
    _warmedAdjacentWeek = key;
    _weekWarmTimer?.cancel();
    _weekWarmFarTimer?.cancel();
    _dayViewWarmTimer?.cancel();

    void warmDayViews(List<String> queue, int start, [int attempts = 0]) {
      if (start >= queue.length) return;
      _dayViewWarmTimer = Timer(const Duration(milliseconds: 32), () {
        _dayViewWarmTimer = null;
        if (!mounted || repo.revision != key.$3) return;
        if (SchedulerBinding.instance.transientCallbackCount != 0) {
          if (attempts < 12) warmDayViews(queue, start, attempts + 1);
          return;
        }
        final end = math.min(start + 2, queue.length);
        for (var i = start; i < end; i++) {
          repo.dayView(queue[i]);
        }
        warmDayViews(queue, end);
      });
    }

    void warmFar(int attempts) {
      _weekWarmFarTimer = Timer(const Duration(milliseconds: 64), () {
        _weekWarmFarTimer = null;
        if (!mounted || repo.revision != key.$3) return;
        if (SchedulerBinding.instance.transientCallbackCount != 0) {
          if (attempts < 12) warmFar(attempts + 1);
          return;
        }
        for (final o in [weekOffset - 2, weekOffset + 2]) {
          if (o >= minOffset && o <= maxOffset) {
            _weekBarsFor(repo, today, o, allHabits);
          }
        }
        if (weekOffset - 1 >= minOffset) {
          final prevDays = [
            for (final d in weekDates(today, weekOffset - 1))
              if (d.compareTo(today) <= 0) d,
          ];
          warmDayViews(prevDays, 0);
        }
      });
    }

    void warmNear(int attempts) {
      _weekWarmTimer = Timer(
        Duration(milliseconds: attempts == 0 ? 48 : 64),
        () {
          _weekWarmTimer = null;
          if (!mounted || repo.revision != key.$3) return;
          if (SchedulerBinding.instance.transientCallbackCount != 0) {
            if (attempts < 12) warmNear(attempts + 1);
            return;
          }
          for (final o in [weekOffset - 1, weekOffset + 1]) {
            if (o >= minOffset && o <= maxOffset) {
              _weekBarsFor(repo, today, o, allHabits);
            }
          }
          warmFar(0);
        },
      );
    }

    warmNear(0);
  }

  /// Builds each habit's streak table (Repository.streakStats) a few habits
  /// at a time (about 4 ms a step) whenever nothing is animating, so the
  /// first swipe to another day doesn't pay for all of them at once.
  ///
  /// A timer, not `scheduleTask(Priority.idle)`: an idle task waiting out an
  /// animation re-queues itself with a zero-delay timer over and over, which
  /// spins the UI thread on the phone and never ends in widget tests (the
  /// fake clock can't move on, and the test grew to gigabytes).
  void _warmStreakTables(Repository repo) {
    if (_warmedRevision == repo.revision) return;
    _warmedRevision = repo.revision;
    final revision = repo.revision;
    final ids = [for (final habit in repo.habits) habit.id];
    var next = 0;
    const pause = Duration(milliseconds: 32);
    void step() {
      _warmTimer = null;
      if (!mounted || repo.revision != revision) return;
      if (SchedulerBinding.instance.transientCallbackCount == 0) {
        final watch = Stopwatch()..start();
        while (next < ids.length && watch.elapsedMilliseconds < 4) {
          repo.warmStreakTable(ids[next++]);
        }
      }
      if (next < ids.length) _warmTimer = Timer(pause, step);
    }

    _warmTimer?.cancel();
    if (ids.isNotEmpty) _warmTimer = Timer(pause, step);
  }

  void _scheduleMinuteTick() {
    _minuteTimer?.cancel();
    final now = clock();
    final remainingMs = (60 - now.second) * 1000 - now.millisecond;
    final delay = Duration(milliseconds: remainingMs > 0 ? remainingMs : 60000);
    _minuteTimer = Timer(delay, () {
      if (!mounted) return;
      _onClockTick();
      _scheduleMinuteTick();
    });
  }

  void _reconcileToday(String today) {
    if (today == _lastToday) return;
    _lastToday = today;
    if (_followingToday) {
      _selectedDay = today;
      _celebrations = 0;
      _celebrateLive = false;
      _celebrationTimer?.cancel();
    }
  }

  void _onClockTick() {
    if (!mounted) return;
    final today = todayString();
    setState(() {
      _reconcileToday(today);
    });
  }

  void _syncFromProp(String? dayProp) {
    final today = todayString();
    _lastToday = today;
    final target = dayProp ?? today;
    _selectedDay = target;
    _followingToday = dayProp == null || dayProp == today;
  }

  void _selectDate(String day, String today) {
    final prevDay = _followingToday ? today : _selectedDay;
    final changed = day != prevDay;
    if (changed) {
      _triggerChangedDayReveals(prevDay, day, today);
    }
    setState(() {
      _selectedDay = day;
      _followingToday = day == today;
      _viewWeekOffset = null;
    });
    widget.onDayChanged(day == today ? null : day);
  }

  void _selectDay(List<String> days, String today, int index) {
    _selectDate(days[index], today);
  }

  void _changeWeek(String today, int minOffset, int maxOffset, int nextOffset) {
    final currentDay = _followingToday ? today : _selectedDay;
    final selectedWeek = weekOffsetFor(today, currentDay);
    final currentWeek = _viewWeekOffset ?? selectedWeek;
    final clamped = nextOffset.clamp(minOffset, maxOffset);
    if (clamped == currentWeek) return;
    setState(() {
      _viewWeekOffset = clamped == selectedWeek ? null : clamped;
    });
  }

  void _checkCelebration(
    BuildContext context,
    bool beforePerfect,
    bool afterPerfect,
    bool isToday, {
    required bool celebrationsEnabled,
    required bool hapticsEnabled,
    required int streak,
    bool isSlip = false,
  }) {
    final noMotion = hpNoMotion(context);
    if (isToday && crossesIntoPerfectDay(beforePerfect, afterPerfect)) {
      if (celebrationsEnabled && !noMotion) {
        DeviceFeedback.celebrate(enabled: hapticsEnabled);
        _celebrationTimer?.cancel();
        _celebrationTimer = Timer(_celebrationDuration, () {
          if (!mounted) return;
          if (_celebrateLive) {
            setState(() => _celebrateLive = false);
          }
        });
        setState(() {
          _celebrations++;
          _celebrateLive = true;
        });
        showHpToast(
          context,
          streak > 0 ? '$streak-day streak · 100% today' : '100% today!',
        );
      } else {
        DeviceFeedback.tick(enabled: hapticsEnabled);
      }
      return;
    }

    if (isSlip) {
      DeviceFeedback.slip(enabled: hapticsEnabled);
    } else {
      DeviceFeedback.tick(enabled: hapticsEnabled);
    }

    if (!afterPerfect && _celebrateLive) {
      _celebrationTimer?.cancel();
      setState(() => _celebrateLive = false);
    }
  }

  /// Clearing an entry clears its note too: offer both back for 6.5 s.
  void _offerNoteUndo(
    BuildContext context,
    Habit habit,
    String day,
    Entry? cleared,
  ) {
    if (cleared == null || cleared.note.trim().isEmpty) return;
    final repo = AppScope.read(context).repository;
    showHpToast(
      context,
      'Cleared ${habit.name} and its note',
      actionLabel: 'Undo',
      duration: const Duration(milliseconds: 6500),
      onAction: () =>
          repo.logEntry(habit, day, cleared.value, note: cleared.note),
    );
  }

  void _reorderVisibleHabits(
    BuildContext context,
    List<TodayHabitTile> orderedVisible,
  ) {
    final repo = AppScope.read(context).repository;
    final all = repo.habits;
    final visibleIds = {for (final t in orderedVisible) t.id};
    final replacement = [for (final t in orderedVisible) t.habit];
    var cursor = 0;
    final merged = <Habit>[
      for (final h in all)
        if (!h.archived && visibleIds.contains(h.id))
          replacement[cursor++]
        else
          h,
    ];
    repo.reorderHabits(merged);
  }

  /// Accessible move fallback: shift a tile one slot earlier/later.
  void _moveHabit(
    BuildContext context,
    List<TodayHabitTile> tiles,
    TodayHabitTile tile,
    int delta,
  ) {
    final i = tiles.indexWhere((t) => t.id == tile.id);
    final j = i + delta;
    if (i < 0 || j < 0 || j >= tiles.length) return;
    final repo = AppScope.read(context).repository;
    final all = repo.habits;
    final active = [
      for (final h in all)
        if (!h.archived) h.id,
    ];
    final order = hpMoveNextTo(active, tile.id, tiles[j].id, after: delta > 0);
    final byId = {for (final h in all) h.id: h};
    repo.reorderHabits([
      for (final id in order) byId[id]!,
      for (final h in all)
        if (h.archived) h,
    ]);
  }

  void _toggleHabitDone(
    BuildContext context,
    Habit habit,
    Entry? currentEntry,
    String day,
    bool isToday,
  ) {
    if (day.compareTo(todayString()) > 0) return;
    final app = AppScope.read(context);
    final repo = app.repository;
    final beforePerfect = isToday && repo.dayView(day).isPerfect;
    final complete = (currentEntry?.value ?? 0) >= 100;
    Entry? cleared;
    if (complete) {
      cleared = repo.clearEntry(habit, day);
    } else {
      repo.logEntry(habit, day, 100);
    }
    _offerNoteUndo(context, habit, day, cleared);
    final afterView = isToday ? repo.dayView(day) : null;
    final afterPerfect = afterView?.isPerfect ?? false;
    final streak = afterPerfect
        ? perfectStreakForDay(afterView, repo.perfectRunBefore(day))
        : 0;
    _checkCelebration(
      context,
      beforePerfect,
      afterPerfect,
      isToday,
      celebrationsEnabled: app.celebrationsEnabled,
      hapticsEnabled: app.hapticsEnabled,
      streak: streak,
    );
  }

  void _tickHabit(
    BuildContext context,
    TodayHabitTile tile,
    String day,
    bool isToday,
  ) {
    final repo = AppScope.read(context).repository;
    final entry = repo.db.entry(tile.habit.id, day);
    final liveEntry = entry != null && !entry.deleted ? entry : null;
    _toggleHabitDone(context, tile.habit, liveEntry, day, isToday);
  }

  void _tickRoutineHabit(
    BuildContext context,
    Habit habit,
    DayView view,
    String day,
    bool isToday,
  ) {
    Entry? current;
    for (final it in view.items) {
      if (it.habit.id == habit.id) {
        current = it.entry;
        break;
      }
    }
    _toggleHabitDone(context, habit, current, day, isToday);
  }

  void _setHabitValue(
    BuildContext context,
    TodayHabitTile tile,
    int value,
    String day,
    bool isToday,
  ) {
    if (day.compareTo(todayString()) > 0) return;
    final app = AppScope.read(context);
    final repo = app.repository;
    final beforePerfect = isToday && repo.dayView(day).isPerfect;
    Entry? cleared;
    var markingSlip = false;
    if (tile.kind == HabitKind.avoid) {
      if (tile.logged &&
          ((value >= 100 && tile.value >= 100) ||
              (value == 0 && tile.value == 0))) {
        cleared = repo.clearEntry(tile.habit, day);
      } else {
        markingSlip = value == 0;
        repo.logEntry(tile.habit, day, value);
      }
    } else if (value <= 0) {
      // 0% clears the entry so today's live streak stays intact (D2).
      cleared = repo.clearEntry(tile.habit, day);
    } else {
      repo.logEntry(tile.habit, day, value);
    }
    _offerNoteUndo(context, tile.habit, day, cleared);
    final afterView = isToday ? repo.dayView(day) : null;
    final afterPerfect = afterView?.isPerfect ?? false;
    final streak = afterPerfect
        ? perfectStreakForDay(afterView, repo.perfectRunBefore(day))
        : 0;
    _checkCelebration(
      context,
      beforePerfect,
      afterPerfect,
      isToday,
      celebrationsEnabled: app.celebrationsEnabled,
      hapticsEnabled: app.hapticsEnabled,
      streak: streak,
      isSlip: markingSlip,
    );
  }

  void _openAddHabit(BuildContext context) {
    editHabitSheet(context);
  }

  Future<void> _openHabitDetailById(
    BuildContext context,
    String habitId,
  ) async {
    final picked = await Navigator.of(context).push<String>(
      MaterialPageRoute(
        builder: (_) => HabitDetailScreen(habitId: habitId, fromLabel: 'Today'),
      ),
    );
    if (picked != null && mounted) {
      widget.onDayChanged(picked == todayString() ? null : picked);
    }
  }

  Future<void> _openHabitDetail(BuildContext context, TodayHabitTile tile) =>
      _openHabitDetailById(context, tile.id);

  Future<void> _openArchivedHabitsSheet(
    BuildContext outerContext,
    Repository repo,
  ) async {
    await showHpBottomSheet<void>(
      context: outerContext,
      tall: false,
      builder: (sheetCtx) => ListenableBuilder(
        listenable: repo,
        builder: (context, _) {
          final tokens = context.hp;
          final archived = [
            for (final h in repo.habits)
              if (h.archived) h,
          ];
          return SafeArea(
            top: false,
            child: SingleChildScrollView(
              key: const ValueKey('hp-today-archive-sheet'),
              padding: const EdgeInsets.fromLTRB(18, 12, 18, 22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          'Archived habits',
                          style: HpType.display(
                            22,
                            weight: FontWeight.w600,
                            color: tokens.ink,
                          ),
                        ),
                      ),
                      HpPillButton(
                        label: 'Done',
                        variant: HpPillVariant.reversed,
                        onTap: () => Navigator.of(sheetCtx).pop(),
                      ),
                    ],
                  ),
                  const SizedBox(height: 14),
                  if (archived.isEmpty)
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 18,
                        vertical: 22,
                      ),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      child: Column(
                        children: [
                          Text(
                            'No archived habits',
                            textAlign: TextAlign.center,
                            style: HpType.body(
                              16,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                            ),
                          ),
                          const SizedBox(height: 6),
                          Text(
                            'Archived habits appear here so you can check their history or restore them anytime.',
                            textAlign: TextAlign.center,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                              height: 1.4,
                            ),
                          ),
                        ],
                      ),
                    )
                  else
                    for (var i = 0; i < archived.length; i++) ...[
                      if (i > 0) const SizedBox(height: 10),
                      _TodayArchivedHabitRow(
                        habit: archived[i],
                        onOpen: () {
                          Navigator.of(sheetCtx).pop();
                          _openHabitDetailById(outerContext, archived[i].id);
                        },
                        onRestore: () {
                          try {
                            repo.restoreHabit(archived[i]);
                            showHpToast(
                              outerContext,
                              '${archived[i].name} restored',
                            );
                          } on QuotaReached catch (e) {
                            showHpToast(outerContext, e.message, isError: true);
                          }
                        },
                      ),
                    ],
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  void _openCreateMenu() {
    if (_menuOpen) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    setState(() => _menuOpen = true);
    _menuOverlay.show();
    if (hpNoMotion(context)) {
      _menuAnim.value = 1.0;
    } else {
      _menuAnim.forward(from: 0.0);
    }
  }

  void _closeCreateMenu({bool immediate = false}) {
    if (!_menuOpen) return;
    setState(() => _menuOpen = false);
    if (immediate || hpNoMotion(context)) {
      _menuAnim.value = 0.0;
      if (_menuOverlay.isShowing) _menuOverlay.hide();
      return;
    }
    _menuAnim.reverse().then((_) {
      if (mounted && !_menuOpen && _menuOverlay.isShowing) {
        _menuOverlay.hide();
      }
    });
  }

  @override
  Widget build(BuildContext outerContext) {
    // Not AppScope.of: the screen listens to the repository (and the rare
    // initial-sync edge) itself, so regular background polls don't rebuild it.
    final app = AppScope.stableOf(outerContext);
    final repo = app.repository;
    final sync = app.sync;
    final celebrations = hpCelebrationsOn(outerContext);
    final tokens = outerContext.hp;
    final bottomPad = MediaQuery.paddingOf(outerContext).bottom;

    return PopScope(
      canPop: !_menuOpen,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop && _menuOpen) _closeCreateMenu();
      },
      child: HpSurface(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: OverlayPortal(
            controller: _menuOverlay,
            overlayChildBuilder: (overlayCtx) => _CreateMenuOverlay(
              animation: _menuAnim,
              bottomInset: bottomPad,
              onClose: _closeCreateMenu,
              // Open the editor on the next frame once the create menu overlay
              // has been removed so Frame 1 of the sheet stays lightweight.
              onNewRoutine: () {
                _closeCreateMenu(immediate: true);
                WidgetsBinding.instance.addPostFrameCallback((_) {
                  if (mounted) editCollection(outerContext);
                });
              },
              onNewHabit: () {
                _closeCreateMenu(immediate: true);
                WidgetsBinding.instance.addPostFrameCallback((_) {
                  if (mounted) editHabitSheet(outerContext);
                });
              },
            ),
            child: Stack(
              fit: StackFit.expand,
              children: [
                SafeArea(
                  bottom: false,
                  child: HpActiveListenableBuilder(
                    listenable: Listenable.merge([
                      repo,
                      sync.initialSyncListenable,
                    ]),
                    builder: (context, _) {
                      final today = todayString();
                      _reconcileToday(today);
                      final allHabits = repo.habits;
                      final categories = repo.categories;
                      final initialSync = sync.isInitialSync;
                      final showSkeleton = initialSync && allHabits.isEmpty;

                      final selectedDay = _followingToday
                          ? today
                          : _selectedDay;
                      final selectedWeekOffset = weekOffsetFor(
                        today,
                        selectedDay,
                      );
                      final weekOffset = _viewWeekOffset ?? selectedWeekOffset;
                      final minOffset = minWeekOffsetFor(
                        today,
                        allHabits,
                        selectedDay: selectedDay,
                      );
                      final maxOffset = maxWeekOffsetFor(
                        today,
                        selectedDay: selectedDay,
                      );
                      final earliestMonth = earliestCalendarMonthFor(
                        today,
                        allHabits,
                        selectedDay: selectedDay,
                        earliestDataDay: repo.earliestDataDay(today),
                      );
                      final days = weekDates(today, weekOffset);
                      final selectedWeekDays = weekOffset == selectedWeekOffset
                          ? days
                          : weekDates(today, selectedWeekOffset);
                      final selIdx = weekOffset == selectedWeekOffset
                          ? weekdayIndex(selectedDay)
                          : -1;
                      final isToday = selectedDay == today;
                      final isFuture = selectedDay.compareTo(today) > 0;

                      final view = isFuture
                          ? buildFutureDayView(selectedDay, allHabits)
                          : repo.dayView(selectedDay);
                      // Another day than today needs only its streaks,
                      // read from tables kept warm while the phone idles.
                      final statsByHabit = isFuture || isToday
                          ? repo.habitStats(today)
                          : repo.streakStats(selectedDay);
                      _warmStreakTables(repo);
                      _warmAdjacentWeeks(
                        repo,
                        today,
                        weekOffset,
                        minOffset,
                        maxOffset,
                        allHabits,
                      );

                      _ensureWeekBarsCacheValid(repo.revision, today);
                      final weekViews = [
                        for (final d in selectedWeekDays)
                          d.compareTo(today) > 0 ? null : repo.dayView(d),
                      ];

                      final currentBarsKey = (
                        repo.revision,
                        today,
                        weekOffset,
                        weekOffset == selectedWeekOffset ? selectedDay : '',
                      );
                      final List<WeekBarData> bars;
                      if (_currentWeekBarsKey == currentBarsKey &&
                          _currentWeekBars != null) {
                        bars = _currentWeekBars!;
                      } else if (weekOffset != 0 &&
                          _weekBarsCache.containsKey(weekOffset)) {
                        bars = _weekBarsCache[weekOffset]!;
                        _currentWeekBarsKey = currentBarsKey;
                        _currentWeekBars = bars;
                      } else {
                        final weekScores = repo.scores(days.first, days.last);
                        final scoresByDay = {
                          for (final s in weekScores) s.day: s,
                        };
                        TodayScreen.debugWeekBarsComputes++;
                        bars = buildWeekBars(
                          days,
                          today,
                          scoresByDay,
                          weekOffset == selectedWeekOffset && !isFuture
                              ? view
                              : null,
                          allHabits,
                        );
                        _currentWeekBarsKey = currentBarsKey;
                        _currentWeekBars = bars;
                        _weekBarsCache[weekOffset] = bars;
                      }

                      final now = clock();
                      final minute = isToday
                          ? now.hour * 60 + now.minute
                          : null;
                      final routines = buildTodayRoutines(
                        view.items,
                        categories,
                        allHabits,
                        minute,
                        isFuture: isFuture,
                        use24Hour: MediaQuery.alwaysUse24HourFormatOf(
                          outerContext,
                        ),
                        isDark: tokens.isDark,
                      );
                      final currentRoutine = minute == null
                          ? null
                          : todayCurrentRoutine(routines, minute);

                      final tiles = buildTodayHabitTiles(
                        view,
                        statsByHabit,
                        weekViews,
                        today: today,
                        isDark: tokens.isDark,
                        isFuture: isFuture,
                      );
                      final exactScore = isFuture ? null : view.score;
                      final scoreEmpty = isFuture || exactScore == null;
                      final displayScore = exactScore ?? 0.0;
                      final perfect = !isFuture && view.isPerfect;

                      final streak = isToday && perfect
                          ? perfectStreakForDay(
                              view,
                              repo.perfectRunBefore(today),
                            )
                          : 0;

                      final hasAnyActiveHabits = allHabits.any(
                        (h) => !h.archived,
                      );
                      final archivedCount = allHabits
                          .where((h) => h.archived)
                          .length;

                      return ListView(
                        controller: _scrollController,
                        physics: _draggingTile
                            ? const NeverScrollableScrollPhysics()
                            : null,
                        padding: EdgeInsets.only(
                          top: hpTabTopPadding,
                          bottom: 164 + bottomPad,
                        ),
                        children: [
                          Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 18),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                const HpUpdateRequiredCard(),
                                TodayWeekHeader(
                                  today: today,
                                  selectedDay: selectedDay,
                                  weekOffset: weekOffset,
                                  minOffset: minOffset,
                                  maxOffset: maxOffset,
                                  bars: bars,
                                  barsForWeek: (offset) => _weekBarsFor(
                                    repo,
                                    today,
                                    offset,
                                    allHabits,
                                  ),
                                  selectedIndex: selIdx,
                                  earliestMonth: earliestMonth,
                                  score: displayScore,
                                  scoreEmpty: scoreEmpty,
                                  perfect: perfect,
                                  isToday: isToday,
                                  isFuture: isFuture,
                                  celebrations: _celebrations,
                                  celebrateLive: _celebrateLive,
                                  celebrationsEnabled: celebrations,
                                  streak: streak,
                                  onSelectDay: (i) =>
                                      _selectDay(days, today, i),
                                  onPickDate: (d) => _selectDate(d, today),
                                  onChangeWeek: (next) => _changeWeek(
                                    today,
                                    minOffset,
                                    maxOffset,
                                    next,
                                  ),
                                  onJumpToday: () => _selectDate(today, today),
                                ),
                              ],
                            ),
                          ),

                          // Initial download on a fresh login: show a live
                          // progress banner and (until habits arrive) card
                          // skeletons instead of a misleading empty screen.
                          if (showSkeleton) ...[
                            const HpSyncingBanner(
                              margin: EdgeInsets.fromLTRB(
                                18,
                                HpSpace.l,
                                18,
                                HpSpace.xl,
                              ),
                            ),
                            const TodaySyncSkeleton(),
                          ] else ...[
                            if (initialSync)
                              const HpSyncingBanner(
                                title: 'Downloading your history…',
                                margin: EdgeInsets.fromLTRB(
                                  18,
                                  HpSpace.l,
                                  18,
                                  0,
                                ),
                              ),

                            // Routines, Habits & quick action pills reveal smoothly
                            // on date switches only when that section visually
                            // changed, while staying direct ListView children for
                            // keep-alive & semantics.
                            if (routines.isNotEmpty) ...[
                              const SizedBox(height: HpSpace.xl),
                              HpRevealIn(
                                animation: _routinesRevealCurve,
                                slideOffset: 10.0,
                                child: TodayRoutineCarousel(
                                  key: const ValueKey(
                                    'hp-today-routine-carousel',
                                  ),
                                  routines: routines,
                                  day: selectedDay,
                                  isFuture: isFuture,
                                  currentIndex: currentRoutine,
                                  onTickHabit: (habit) => _tickRoutineHabit(
                                    context,
                                    habit,
                                    view,
                                    selectedDay,
                                    isToday,
                                  ),
                                  onEditRoutine: (category) => editCollection(
                                    outerContext,
                                    category: category,
                                  ),
                                ),
                              ),
                            ],

                            const SizedBox(height: HpSpace.xl),

                            HpRevealIn(
                              animation: _habitsRevealCurve,
                              slideOffset: 10.0,
                              child: TodayHabitGrid(
                                key: const ValueKey('hp-today-habit-grid'),
                                habits: tiles,
                                hasAnyHabits: hasAnyActiveHabits,
                                selectedDay: selectedDay,
                                isFuture: isFuture,
                                scrollController: _scrollController,
                                onEditingChanged: widget.onEditingChanged,
                                onDraggingChanged: (dragging) {
                                  if (_draggingTile != dragging && mounted) {
                                    setState(() => _draggingTile = dragging);
                                  }
                                },
                                onTick: (tile) => _tickHabit(
                                  context,
                                  tile,
                                  selectedDay,
                                  isToday,
                                ),
                                onSetValue: (tile, value) => _setHabitValue(
                                  context,
                                  tile,
                                  value,
                                  selectedDay,
                                  isToday,
                                ),
                                onSetTileSize: (tile, size) =>
                                    repo.setTileSize(tile.habit, size),
                                onOpenHabit: (tile) =>
                                    _openHabitDetail(context, tile),
                                onAddHabit: () => _openAddHabit(context),
                                onReorder: (ordered) =>
                                    _reorderVisibleHabits(context, ordered),
                                onMove: (tile, delta) =>
                                    _moveHabit(context, tiles, tile, delta),
                              ),
                            ),

                            if (!isFuture) ...[
                              const SizedBox(height: HpSpace.xl),
                              HpRevealIn(
                                animation: _footerRevealCurve,
                                slideOffset: 10.0,
                                child: Padding(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 18,
                                  ),
                                  child: _TodayFooterPills(
                                    entryCount: repo
                                        .journalEntriesOn(selectedDay)
                                        .length,
                                    archivedCount: archivedCount,
                                    onWrite: () => openJournalComposer(
                                      context,
                                      initialDay: selectedDay,
                                    ),
                                    onArchive: () => _openArchivedHabitsSheet(
                                      outerContext,
                                      repo,
                                    ),
                                  ),
                                ),
                              ),
                            ],
                          ],
                        ],
                      );
                    },
                  ),
                ),

                // Floating 56×56 Create FAB (hidden while open FAB sits above scrim)
                if (!_menuOpen)
                  Positioned(
                    right: 14,
                    bottom: 96 + bottomPad,
                    child: _CreateFab(
                      open: false,
                      progress: 0.0,
                      onTap: _openCreateMenu,
                    ),
                  ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- Footer Pills & Archive

class _TodayFooterPills extends StatelessWidget {
  const _TodayFooterPills({
    required this.entryCount,
    required this.archivedCount,
    required this.onWrite,
    required this.onArchive,
  });

  final int entryCount;
  final int archivedCount;
  final VoidCallback onWrite;
  final VoidCallback onArchive;

  @override
  Widget build(BuildContext context) {
    final writeLabel = entryCount == 0
        ? 'Write about today'
        : 'Write about today · $entryCount';
    final archiveLabel = archivedCount == 0
        ? 'Archive'
        : 'Archive · $archivedCount';

    return Wrap(
      spacing: 10,
      runSpacing: 10,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        HpPillButton(
          key: const ValueKey('hp-today-journal-add'),
          icon: HpIconName.pen,
          label: writeLabel,
          variant: HpPillVariant.surface,
          minHeight: 40,
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
          semanticLabel: entryCount == 0
              ? 'Write about today'
              : 'Write about today, $entryCount ${entryCount == 1 ? 'entry' : 'entries'}',
          onTap: onWrite,
        ),
        HpPillButton(
          key: const ValueKey('hp-today-archive-btn'),
          icon: HpIconName.archive,
          label: archiveLabel,
          variant: HpPillVariant.surface,
          minHeight: 40,
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
          semanticLabel: archivedCount == 0
              ? 'Archived habits'
              : 'Archived habits, $archivedCount',
          onTap: onArchive,
        ),
      ],
    );
  }
}

class _TodayArchivedHabitRow extends StatelessWidget {
  const _TodayArchivedHabitRow({
    required this.habit,
    required this.onOpen,
    required this.onRestore,
  });

  final Habit habit;
  final VoidCallback onOpen;
  final VoidCallback onRestore;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(20);
    return Container(
      key: ValueKey('hp-today-archived-${habit.id}'),
      padding: const EdgeInsets.fromLTRB(12, 10, 10, 10),
      decoration: BoxDecoration(
        color: tokens.card,
        borderRadius: radius,
        border: Border.all(color: tokens.line),
      ),
      child: Row(
        children: [
          Expanded(
            child: HpPress(
              pressedScale: 0.98,
              minTap: 48,
              semanticLabel: '${habit.name}, archived. Open its history',
              onTap: onOpen,
              child: Row(
                children: [
                  Container(
                    width: 40,
                    height: 40,
                    decoration: BoxDecoration(
                      color: tokens.tint,
                      borderRadius: BorderRadius.circular(13),
                    ),
                    alignment: Alignment.center,
                    child: HpIcon(
                      hpHabitIcon(habit),
                      size: 20,
                      color: tokens.off,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          habit.name,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: tokens.mute,
                          ),
                        ),
                        Text(
                          'History and streaks kept',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(width: 10),
          HpRaisedButton(
            label: 'Restore',
            minHeight: 40,
            minTap: 48,
            semanticLabel: 'Restore ${habit.name}',
            onTap: onRestore,
          ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------- Create FAB & Menu

/// How far the Create button's plus turns when the menu opens: 45°, plus
/// into a cross.
const hpCreateFabTurn = math.pi / 4;

/// The Create menu opens in 260 ms and closes in 200 ms.
const _menuOpenDuration = Duration(milliseconds: 260);

class _CreateFab extends StatelessWidget {
  const _CreateFab({
    required this.open,
    required this.progress,
    required this.onTap,
  });

  final bool open;
  final double progress;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    final noMotion = hpNoMotion(context);
    final t = (noMotion ? (open ? 1.0 : 0.0) : progress).clamp(0.0, 1.0);
    // The plus turns a quarter of the way into a cross (owner, 16 Dec 2026:
    // the 135° spring spun too much), never past it.
    final angle = t * hpCreateFabTurn;

    final Color restBg;
    final Color restBorder;
    final List<BoxShadow> restShadows;
    final double blurSigma;
    switch (tokens.id) {
      case HpThemeId.light:
        restBg = tokens.raise;
        restBorder = tokens.raiseBorder;
        restShadows = const [
          BoxShadow(
            color: Color(0x2E000000),
            blurRadius: 18,
            spreadRadius: -4,
            offset: Offset(0, 6),
          ),
        ];
        blurSigma = 0.0;
      case HpThemeId.dark:
        restBg = tokens.raise;
        restBorder = tokens.raiseBorder;
        restShadows = const [
          BoxShadow(
            color: Color(0x99000000),
            blurRadius: 18,
            spreadRadius: -4,
            offset: Offset(0, 6),
          ),
        ];
        blurSigma = 0.0;
      case HpThemeId.black:
        restBg = tokens.srf;
        restBorder = tokens.hairBorder;
        restShadows = const [];
        blurSigma = 0.0;
      case HpThemeId.glass:
        restBg = tokens.sheetBg;
        restBorder = tokens.raiseBorder;
        restShadows = const [
          BoxShadow(
            color: Color(0x80000000),
            blurRadius: 18,
            spreadRadius: -4,
            offset: Offset(0, 6),
          ),
        ];
        blurSigma = 0.0;
    }

    final openBg = tokens.acc;
    final openFg = tokens.sxk;
    final bg = Color.lerp(restBg, openBg, t.clamp(0.0, 1.0))!;
    final fg = Color.lerp(tokens.acc, openFg, t.clamp(0.0, 1.0))!;

    return HpPress(
      key: const ValueKey('hp-today-fab'),
      pressedScale: 0.92,
      minTap: 56,
      semanticLabel: open ? 'Close create menu' : 'Create',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        sigma: open ? 0.0 : blurSigma,
        topHighlight: open ? null : tokens.raiseTopHighlight,
        shadows: open
            ? [
                BoxShadow(
                  color: tokens.acc.withValues(alpha: 0.32),
                  blurRadius: 20,
                  spreadRadius: -4,
                  offset: const Offset(0, 8),
                ),
              ]
            : restShadows,
        child: Container(
          width: 56,
          height: 56,
          decoration: BoxDecoration(
            color: bg,
            shape: BoxShape.circle,
            border: open ? null : Border.all(color: restBorder, width: 1),
          ),
          alignment: Alignment.center,
          child: Transform.rotate(
            angle: angle,
            child: HpIcon(
              HpIconName.plus,
              size: 24,
              strokeWidth: 2.2,
              color: fg,
            ),
          ),
        ),
      ),
    );
  }
}

class _CreateMenuOverlay extends StatelessWidget {
  const _CreateMenuOverlay({
    required this.animation,
    required this.bottomInset,
    required this.onClose,
    required this.onNewRoutine,
    required this.onNewHabit,
  });

  final Animation<double> animation;
  final double bottomInset;
  final VoidCallback onClose;
  final VoidCallback onNewRoutine;
  final VoidCallback onNewHabit;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final screenW = MediaQuery.sizeOf(context).width;
    final menuW = math.min(268.0, screenW - 28.0);
    final menuRadius = BorderRadius.circular(26);
    final violet = hpHabitColor('violet', tokens.isDark).color;
    final orange = hpHabitColor('orange', tokens.isDark).color;

    final menuBg = switch (tokens.id) {
      HpThemeId.light => tokens.raise,
      HpThemeId.dark => tokens.card,
      HpThemeId.black => tokens.card,
      HpThemeId.glass => tokens.sheetBg,
    };

    // Cache static menu header and row subtrees in RepaintBoundaries once so
    // the 260 ms open/close animation runs purely on GPU transforms/alpha.
    final menuHeader = Padding(
      padding: const EdgeInsets.fromLTRB(12, 8, 12, 6),
      child: Text(
        'Create',
        style: HpType.body(14, weight: FontWeight.w700, color: tokens.mute),
      ),
    );
    final routineRow = RepaintBoundary(
      child: _CreateMenuRow(
        key: const ValueKey('hp-create-routine'),
        icon: HpIconName.bell,
        tint: violet,
        title: 'Routine',
        subtitle: 'Timed group of habits',
        onTap: onNewRoutine,
      ),
    );
    final habitRow = RepaintBoundary(
      child: _CreateMenuRow(
        key: const ValueKey('hp-create-habit'),
        icon: HpIconName.plus,
        tint: orange,
        title: 'Habit',
        subtitle: 'Something to do or avoid',
        onTap: onNewHabit,
      ),
    );

    return AnimatedBuilder(
      animation: animation,
      builder: (context, _) {
        final raw = noMotion ? 1.0 : animation.value;
        final closing = animation.status == AnimationStatus.reverse;
        // Eased out both ways: opening and closing each start quickly and
        // land softly, with no overshoot.
        final eased = noMotion
            ? 1.0
            : closing
            ? HpCurves.easeSlide.flipped.transform(raw)
            : HpCurves.easeSlide.transform(raw);
        final scrimT = noMotion
            ? 1.0
            : Curves.easeOut.transform((raw / 0.67).clamp(0.0, 1.0));
        final menuScale = noMotion ? 1.0 : 0.92 + 0.08 * eased;
        final menuOpacity = noMotion
            ? 1.0
            : Curves.easeOut.transform((raw / 0.6).clamp(0.0, 1.0));
        // The button was pressed in to 0.92 when tapped: it grows back from
        // there instead of jumping to full size.
        final fabScale = noMotion || closing
            ? 1.0
            : 0.92 +
                  0.08 * Curves.easeOut.transform((raw / 0.5).clamp(0.0, 1.0));

        // Bottom-up row stagger: Habit at 40 ms, Routine at 80 ms.
        final totalMs = _menuOpenDuration.inMilliseconds.toDouble();
        double rowProgress(int delayMs) {
          if (noMotion) return 1.0;
          final elapsed = raw * totalMs;
          final norm = ((elapsed - delayMs) / (totalMs - delayMs)).clamp(
            0.0,
            1.0,
          );
          return HpCurves.easeSlide.transform(norm);
        }

        final habitRowT = rowProgress(40);
        final routineRowT = rowProgress(80);
        final tint = ColoredBox(
          color: tokens.menuScrim.withValues(
            alpha: tokens.menuScrim.a * scrimT.clamp(0.0, 1.0),
          ),
        );

        return Material(
          type: MaterialType.transparency,
          child: Stack(
            fit: StackFit.expand,
            children: [
              // Lightweight translucent scrim over the live screen: zero
              // synchronous screen snapshot and zero live blur passes.
              Positioned.fill(
                child: GestureDetector(
                  key: const ValueKey('hp-create-scrim'),
                  behavior: HitTestBehavior.opaque,
                  onTap: onClose,
                  child: tint,
                ),
              ),

              // 268 dp Create menu (U1: Routine & Habit ONLY — no Task row)
              Positioned(
                right: 14,
                bottom: 164 + bottomInset,
                width: menuW,
                child: FadeTransition(
                  opacity: AlwaysStoppedAnimation<double>(
                    menuOpacity.clamp(0.0, 1.0),
                  ),
                  child: Transform.scale(
                    scale: menuScale,
                    alignment: Alignment.bottomRight,
                    child: RepaintBoundary(
                      child: HpFrost(
                        borderRadius: menuRadius,
                        sigma: tokens.sheetBlurSigma,
                        topHighlight: tokens.raiseTopHighlight,
                        shadows: [
                          BoxShadow(
                            color: Colors.black.withValues(
                              alpha: tokens.isDark ? 0.65 : 0.20,
                            ),
                            blurRadius: 24,
                            spreadRadius: -6,
                            offset: const Offset(0, 10),
                          ),
                        ],
                        child: Container(
                          key: const ValueKey('hp-create-menu'),
                          padding: const EdgeInsets.all(8),
                          decoration: BoxDecoration(
                            color: menuBg,
                            borderRadius: menuRadius,
                            border: Border.all(
                              color: tokens.isDark
                                  ? tokens.raiseBorder
                                  : tokens.hairBorder,
                              width: 1,
                            ),
                          ),
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              menuHeader,
                              FadeTransition(
                                opacity: AlwaysStoppedAnimation<double>(
                                  routineRowT.clamp(0.0, 1.0),
                                ),
                                child: Transform.translate(
                                  offset: Offset(0, 8.0 * (1.0 - routineRowT)),
                                  child: routineRow,
                                ),
                              ),
                              FadeTransition(
                                opacity: AlwaysStoppedAnimation<double>(
                                  habitRowT.clamp(0.0, 1.0),
                                ),
                                child: Transform.translate(
                                  offset: Offset(0, 8.0 * (1.0 - habitRowT)),
                                  child: habitRow,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),

              // Open orange FAB sitting sharp above the scrim
              Positioned(
                right: 14,
                bottom: 96 + bottomInset,
                child: Transform.scale(
                  scale: fabScale,
                  child: _CreateFab(
                    open: true,
                    progress: eased,
                    onTap: onClose,
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

class _CreateMenuRow extends StatelessWidget {
  const _CreateMenuRow({
    super.key,
    required this.icon,
    required this.tint,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final HpIconName icon;
  final Color tint;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.97,
      minTap: 58,
      semanticLabel: '$title, $subtitle',
      onTap: onTap,
      child: ConstrainedBox(
        constraints: const BoxConstraints(minHeight: 58),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          child: Row(
            children: [
              Container(
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  color: tint.withValues(alpha: tokens.isDark ? 0.22 : 0.14),
                  borderRadius: BorderRadius.circular(13),
                ),
                alignment: Alignment.center,
                child: HpIcon(icon, size: 20, strokeWidth: 2.0, color: tint),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        16,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                        height: 1.2,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      subtitle,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                        height: 1.25,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 6),
              HpIcon(
                HpIconName.cr,
                size: 18,
                strokeWidth: 2.0,
                color: tokens.mute,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
