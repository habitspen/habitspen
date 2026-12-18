/// Pure view-model helpers for Today (week bars, routines carousel cards,
/// habit tiles, progress legend, perfect-day streak, dense 2-column packing).
/// Mirrors `frontends/browser/src/lib/today-view.ts` and `streak.ts`.
library;

import 'dart:math' as math;

import 'package:flutter/foundation.dart' show listEquals;

import '../core/dates.dart';
import '../core/models.dart';
import '../core/scoring.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

const minWeekOffset = -53;
const maxWeekOffset = 4;
const earliestAllowedDay = '2000-01-01';
const latestAllowedMonth = (year: 2200, month: 12);

/// Latest reachable week offset on Today: covers at least [maxWeekOffset] and
/// extends smoothly ahead of any far-future [selectedDay] picked in the month
/// calendar (clamped below year 2200).
int maxWeekOffsetFor(String today, {String? selectedDay}) {
  var latest = maxWeekOffset;
  if (selectedDay != null && selectedDay.length >= 10) {
    final w = weekOffsetFor(today, selectedDay) + 4;
    if (w > latest) latest = w;
  }
  const maxSafeWeeks = 10000;
  return latest > maxSafeWeeks ? maxSafeWeeks : latest;
}

const hpDayInitials = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const hpDayNames = [
  'Monday',
  'Tuesday',
  'Wednesday',
  'Thursday',
  'Friday',
  'Saturday',
  'Sunday',
];
const hpMonthNames = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];

/// Monday..Sunday YYYY-MM-DD strings for [today]'s week shifted by [weekOffset].
List<String> weekDates(String today, int weekOffset) {
  final todayWd = weekdayIndex(today);
  final thisMonday = addDays(today, -todayWd);
  final monday = addDays(thisMonday, weekOffset * 7);
  return [for (var i = 0; i < 7; i++) addDays(monday, i)];
}

/// Exact week offset (relative to [today]'s Monday) for [day] (unclamped, DST-safe).
int weekOffsetFor(String today, String day) {
  final thisMonday = parseDay(addDays(today, -weekdayIndex(today)));
  final targetMonday = parseDay(addDays(day, -weekdayIndex(day)));
  final diffDays =
      DateTime.utc(targetMonday.year, targetMonday.month, targetMonday.day)
          .difference(
            DateTime.utc(thisMonday.year, thisMonday.month, thisMonday.day),
          )
          .inDays;
  return diffDays ~/ 7;
}

/// Earliest reachable week offset on Today: covers at least [minWeekOffset],
/// the earliest habit start date, and any opened historical [selectedDay],
/// floored at [earliestAllowedDay].
int minWeekOffsetFor(
  String today,
  List<Habit> allHabits, {
  String? selectedDay,
}) {
  var earliest = addDays(today, minWeekOffset * 7);
  for (final h in allHabits) {
    if (h.startDate.isNotEmpty &&
        h.startDate.compareTo(earliestAllowedDay) >= 0 &&
        h.startDate.compareTo(earliest) < 0) {
      earliest = h.startDate;
    }
  }
  if (selectedDay != null &&
      selectedDay.compareTo(earliestAllowedDay) >= 0 &&
      selectedDay.compareTo(earliest) < 0) {
    earliest = selectedDay;
  }
  if (earliest.compareTo(earliestAllowedDay) < 0) {
    earliest = earliestAllowedDay;
  }
  return math.min(minWeekOffset, weekOffsetFor(today, earliest));
}

/// Read-only preview [DayView] for a future day computed purely from schedules.
DayView buildFutureDayView(String day, List<Habit> allHabits) {
  final items = [
    for (final h in allHabits)
      if (Plan(h).scheduled(day)) DayItem(h, null),
  ];
  return DayView(
    day: day,
    items: items,
    score: null,
    done: 0,
    logged: 0,
    note: '',
  );
}

String weekLabel(int weekOffset) {
  if (weekOffset == 0) return 'This week';
  if (weekOffset == -1) return 'Last week';
  if (weekOffset == 1) return 'Next week';
  if (weekOffset < 0) return '${-weekOffset} weeks ago';
  return 'In $weekOffset weeks';
}

/// "Nov 15" (or "Nov 15, 2025" when [includeYear] is true).
String shortMonthDay(String day, {bool includeYear = false}) {
  final d = parseDay(day);
  final base = '${hpMonthNames[d.month - 1].substring(0, 3)} ${d.day}';
  return includeYear ? '$base, ${d.year}' : base;
}

/// "Sunday, November 15" (adds ", YYYY" whenever outside [today]'s calendar year).
String longWeekdayMonthDay(String day, {String? today}) {
  final d = parseDay(day);
  final base =
      '${hpDayNames[weekdayIndex(day)]}, ${hpMonthNames[d.month - 1]} ${d.day}';
  if (today != null && d.year != parseDay(today).year) {
    return '$base, ${d.year}';
  }
  return base;
}

/// "Nov 9 – Nov 15", or includes 4-digit year whenever outside [today]'s year.
String weekRangeText(String firstDay, String lastDay, {String? today}) {
  final firstYear = parseDay(firstDay).year;
  final lastYear = parseDay(lastDay).year;
  final curYear = today != null ? parseDay(today).year : firstYear;
  if (firstYear != lastYear) {
    return '${shortMonthDay(firstDay, includeYear: true)} – ${shortMonthDay(lastDay, includeYear: true)}';
  }
  if (firstYear != curYear) {
    return '${shortMonthDay(firstDay)} – ${shortMonthDay(lastDay, includeYear: true)}';
  }
  return '${shortMonthDay(firstDay)} – ${shortMonthDay(lastDay)}';
}

/// "Sunday"
String weekdayName(String day) => hpDayNames[weekdayIndex(day)];

/// Short 3-letter month name for [day] (e.g. `"Dec"`).
String shortMonthName(String day) => monthShort[parseDay(day).month - 1];

/// Full month and year label (e.g. `"December 2026"`).
String monthYearLabel(int year, int month) =>
    '${hpMonthNames[month - 1]} $year';

/// Compares two `(year, month)` pairs (`< 0`, `0`, `> 0`).
int compareYearMonth(({int year, int month}) a, ({int year, int month}) b) =>
    a.year != b.year ? a.year.compareTo(b.year) : a.month.compareTo(b.month);

/// Shifts `(year, month)` by [deltaMonths].
({int year, int month}) shiftYearMonth(int year, int month, int deltaMonths) {
  final total = year * 12 + (month - 1) + deltaMonths;
  return (year: total ~/ 12, month: (total % 12) + 1);
}

/// Earliest reachable month in Today's collapsible month calendar: at least 11
/// months back from [today] (12 months inclusive), or earlier to cover the
/// earliest habit start date, [earliestDataDay], and [selectedDay] (floored at
/// `2000-01`).
({int year, int month}) earliestCalendarMonthFor(
  String today,
  List<Habit> allHabits, {
  String? selectedDay,
  String? earliestDataDay,
}) {
  final t = parseDay(today);
  var earliest = shiftYearMonth(t.year, t.month, -11);

  String key((int year, int month) ym) =>
      '${ym.$1.toString().padLeft(4, '0')}-${ym.$2.toString().padLeft(2, '0')}';
  var earliestKey = key((earliest.year, earliest.month));

  void consider(String? day) {
    if (day == null || day.length < 10) return;
    if (day.compareTo(earliestAllowedDay) < 0) return;
    // Days are yyyy-MM-dd: a month that isn't earlier needs no parsing
    // (this runs for every habit on every Today rebuild).
    if (day.substring(0, 7).compareTo(earliestKey) >= 0) return;
    final d = parseDay(day);
    final ym = (year: d.year, month: d.month);
    if (compareYearMonth(ym, earliest) < 0) {
      earliest = ym;
      earliestKey = key((ym.year, ym.month));
    }
  }

  for (final h in allHabits) {
    consider(h.startDate);
  }
  consider(earliestDataDay);
  consider(selectedDay);

  const floor = (year: 2000, month: 1);
  if (compareYearMonth(earliest, floor) < 0) return floor;
  return earliest;
}

/// Monday-first calendar grid cells for `(year, month)`, padded with `null`
/// blanks at the start and end to form complete 7-column rows.
List<String?> monthCalendarCells(int year, int month) {
  final first = DateTime(year, month, 1);
  final leading = first.weekday - 1; // Monday = 0 .. Sunday = 6
  final daysInMonth = DateTime(year, month + 1, 0).day;
  final cells = <String?>[
    for (var i = 0; i < leading; i++) null,
    for (var d = 1; d <= daysInMonth; d++) dayString(DateTime(year, month, d)),
  ];
  final rem = cells.length % 7;
  if (rem != 0) {
    for (var i = 0; i < 7 - rem; i++) {
      cells.add(null);
    }
  }
  return cells;
}

/// Formatted routine clock range for Snap Cards (`U8`).
/// - Same AM/PM: `start: "1:00", startAmpm: "", end: "5:00", endAmpm: "PM"`
/// - Cross AM/PM: `start: "11:00", startAmpm: "AM", end: "1:00", endAmpm: "PM"`
/// - Start only (`endTime == null`): `start: "7:00", startAmpm: "AM", end: null, endAmpm: ""`
/// - Untimed (`startTime == null`): `isAny: true`
typedef RoutineTimeRange = ({
  String start,
  String? end,
  String startAmpm,
  String endAmpm,
  bool isAny,
});

RoutineTimeRange formatRoutineTimeRange(
  String? startTime,
  String? endTime, {
  bool use24Hour = false,
}) {
  final sMin = minuteOf(startTime);
  if (sMin == null) {
    return (start: 'Any', end: null, startAmpm: '', endAmpm: '', isAny: true);
  }
  final sClock = formatRoutineClock(startTime, use24Hour: use24Hour);
  final eMin = minuteOf(endTime);
  if (eMin == null) {
    return (
      start: sClock.time,
      end: null,
      startAmpm: sClock.ampm,
      endAmpm: '',
      isAny: false,
    );
  }
  final eClock = formatRoutineClock(endTime, use24Hour: use24Hour);
  if (use24Hour) {
    return (
      start: sClock.time,
      end: eClock.time,
      startAmpm: '',
      endAmpm: '',
      isAny: false,
    );
  }
  final sameMeridiem = sClock.ampm == eClock.ampm;
  return (
    start: sClock.time,
    end: eClock.time,
    startAmpm: sameMeridiem ? '' : sClock.ampm,
    endAmpm: eClock.ampm,
    isAny: false,
  );
}

/// Formats positive minutes ahead as `"Starts in 25 min"`,
/// `"Starts in 2 h 10 min"`, or `"Starts in 2 h"`.
String formatStartsIn(int minutesAhead) {
  if (minutesAhead <= 0) return 'Starts now';
  final h = minutesAhead ~/ 60;
  final m = minutesAhead % 60;
  if (h > 0 && m > 0) return 'Starts in $h h $m min';
  if (h > 0) return 'Starts in $h h';
  return 'Starts in $m min';
}

/// Derives the streak immediately before the viewed day from `scoring.dart`'s
/// `currentStreak` (computed as of that day) and the day's entry, without
/// changing `scoring.dart`.
int streakBeforeFromStats(HabitKind kind, int currentStreak, Entry? dayEntry) {
  if (dayEntry == null) return currentStreak;
  if (isSuccess(kind, dayEntry.value)) {
    return math.max(0, currentStreak - 1);
  }
  return 0;
}

/// Live Today tile streak display matching Web `streak.ts`:
/// - Check: `+1` & lit when `value >= 100`, else `streakBefore` unlit
/// - Percent: `+1` & lit when `logged && value > 0`, else `streakBefore` unlit
/// - Avoid: Clean (`value >= 100`) -> `+1` & lit; Slip (`logged && value == 0`)
///   -> `0` unlit; Unconfirmed -> `streakBefore` unlit.
({int count, bool lit}) liveHabitStreak(
  HabitKind kind,
  int streakBefore, {
  required int value,
  required bool logged,
}) {
  if (kind == HabitKind.avoid) {
    if (logged && value >= 100) return (count: streakBefore + 1, lit: true);
    if (logged && value == 0) return (count: 0, lit: false);
    return (count: streakBefore, lit: false);
  }
  if (kind == HabitKind.percent) {
    if (logged && value > 0) return (count: streakBefore + 1, lit: true);
    return (count: streakBefore, lit: false);
  }
  if (logged && value >= 100) return (count: streakBefore + 1, lit: true);
  return (count: streakBefore, lit: false);
}

/// Formats "HH:MM" (24h) into ("6:30", "AM") or ("06:30", "") in 24h mode;
/// null -> ("Any", "").
({String time, String ampm}) formatRoutineClock(
  String? startTime, {
  bool use24Hour = false,
}) {
  if (startTime == null || startTime.length != 5 || startTime[2] != ':') {
    return (time: 'Any', ampm: '');
  }
  final h24 = int.tryParse(startTime.substring(0, 2));
  final m = startTime.substring(3, 5);
  if (h24 == null || int.tryParse(m) == null) {
    return (time: 'Any', ampm: '');
  }
  if (use24Hour) {
    return (time: '${h24.toString().padLeft(2, '0')}:$m', ampm: '');
  }
  final ampm = h24 >= 12 ? 'PM' : 'AM';
  final h12 = h24 % 12 == 0 ? 12 : h24 % 12;
  return (time: '$h12:$m', ampm: ampm);
}

/// Formats positive minutes ahead as "in 1 h 10 m", "in 25 m", or "in 2 h".
String formatCountdown(int minutesAhead) {
  if (minutesAhead <= 0) return 'now';
  final h = minutesAhead ~/ 60;
  final m = minutesAhead % 60;
  if (h > 0 && m > 0) return 'in $h h $m m';
  if (h > 0) return 'in $h h';
  return 'in $m m';
}

bool isPerfectScore(double? score) => score != null && score >= 100;

bool isPerfectDayView(DayView? view) => view != null && view.isPerfect;

int perfectStreakCount(double? todayScore, int runBefore) {
  if (todayScore == null) return runBefore;
  return isPerfectScore(todayScore) ? runBefore + 1 : 0;
}

int perfectStreakForDay(DayView? view, int runBefore) {
  if (view == null || view.due == 0) return runBefore;
  return view.isPerfect ? runBefore + 1 : 0;
}

bool crossesIntoPerfect(double? before, double? after) =>
    !isPerfectScore(before) && isPerfectScore(after);

bool crossesIntoPerfectDay(bool beforePerfect, bool afterPerfect) =>
    !beforePerfect && afterPerfect;

enum RoutineCardState { done, next, later }

enum RoutineStatusKind { done, countdown, left, later, empty }

class TodayRoutineCard {
  const TodayRoutineCard({
    required this.id,
    required this.category,
    required this.name,
    required this.icon,
    required this.time,
    required this.ampm,
    required this.timeRange,
    this.duration,
    required this.days,
    this.soundName,
    this.vibeName,
    required this.palette,
    required this.state,
    required this.statusKind,
    required this.status,
    this.isFeatured = false,
    this.rings = false,
    this.items = const [],
    required this.habits,
    this.habitLabels = const [],
    int? habitCount,
    required this.total,
    required this.finished,
  }) : habitCount = habitCount ?? habits.length;

  final String id;
  final HabitCategory category;
  final String name;
  final HpIconName icon;
  final String time;
  final String ampm;
  final RoutineTimeRange timeRange;

  /// Computed duration between `startTime` and `endTime`, or null if omitted.
  final String? duration;
  final String days;

  /// Sound and vibration display names when the routine rings; null when untimed or muted.
  final String? soundName;
  final String? vibeName;
  final HpPaletteEntry palette;
  final RoutineCardState state;
  final RoutineStatusKind statusKind;
  final String status;

  /// True for the single active/next routine (receives `2 dp` accent border).
  final bool isFeatured;

  /// True when at least one habit is due and every habit in this routine is finished.
  bool get allDone => total > 0 && finished == total;

  /// Whether the routine really rings that day (a start time, at least one
  /// ringing weekday, at least one habit due).
  final bool rings;

  /// Due habits in this routine with their current entries (for Snap Card open list).
  final List<DayItem> items;

  /// Icons of the first habits due that day (at most 5); empty when none are.
  final List<HpIconName> habits;

  /// The names that go with [habits], for semantics.
  final List<String> habitLabels;

  /// How many habits are due in it that day (all of them, not just the icons kept).
  final int habitCount;
  final int total;
  final int finished;
}

/// Habit icons a Today routine card shows before the rest collapse into "+N".
const maxRoutineCardIcons = 3;

/// The icons a card shows and the "+N" after them, counted from every habit
/// due in the routine ([TodayRoutineCard.habitCount]).
({int visible, int extra}) routineCardIcons(TodayRoutineCard r) {
  final visible = math.min(
    r.habits.length,
    math.min(maxRoutineCardIcons, r.habitCount),
  );
  return (visible: visible, extra: math.max(0, r.habitCount - visible));
}

/// The card the "Current" button slides to on today: the routine whose time
/// it is (`currentRoutineIndex`, shared with the web), else the featured
/// card, else the first. Null when there are no cards.
int? todayCurrentRoutine(List<TodayRoutineCard> routines, int minute) {
  if (routines.isEmpty) return null;
  final byTime = currentRoutineIndex(
    [for (final r in routines) r.category],
    minute,
    due: {
      for (final r in routines)
        if (r.total > 0) r.id,
    },
  );
  if (byTime != null) return byTime;
  final featured = routines.indexWhere((r) => r.isFeatured);
  return featured >= 0 ? featured : 0;
}

/// Builds Today's Routine Snap Cards using the shared `routine()` rules.
List<TodayRoutineCard> buildTodayRoutines(
  List<DayItem> items,
  List<HabitCategory> categories,
  List<Habit> allHabits,
  int? minute, {
  bool isFuture = false,
  bool use24Hour = false,
  bool isDark = false,
}) {
  final stops = routine(items, categories, minute: minute);
  final stopByCat = {
    for (final s in stops)
      if (s.category != null) s.category!.id: s,
  };
  final ordered = inDayOrder(categories);
  final habitsByCat = <String, List<Habit>>{};
  for (final h in allHabits) {
    if (h.archived) continue;
    for (final cid in h.effectiveCategoryIds) {
      (habitsByCat[cid] ??= []).add(h);
    }
  }

  return [
    for (final category in ordered)
      () {
        final stop = stopByCat[category.id];
        final catHabits = habitsByCat[category.id] ?? const <Habit>[];
        final displayHabits = stop != null
            ? [for (final it in stop.items) it.habit]
            : catHabits;
        final hasTime = category.startTime != null;
        final rMask = normalizeRoutineWeekdays(category.weekdays);
        final rings = hasTime && rMask > 0;
        var unionMask = 0;
        for (final h in displayHabits) {
          unionMask |= h.currentWeekdays;
        }
        final days = hasTime
            ? hpDaysText(rMask)
            : unionMask > 0
            ? describeWeekdays(unionMask)
            : 'No habits yet';
        final soundName = rings
            ? hpRoutineSoundEntry(category.sound).name
            : null;
        final vibeName = rings
            ? hpRoutineVibeEntry(category.vibration).name
            : null;
        final clock = formatRoutineClock(
          category.startTime,
          use24Hour: use24Hour,
        );
        final range = formatRoutineTimeRange(
          category.startTime,
          category.endTime,
          use24Hour: use24Hour,
        );
        final duration = formatRoutineDuration(
          category.startTime,
          category.endTime,
        );
        final palette = hpRoutineColor(category.color, isDark);

        var state = RoutineCardState.later;
        var statusKind = RoutineStatusKind.empty;
        var status = 'No habits';
        var isFeatured = false;

        if (stop != null && stop.total > 0) {
          if (isFuture) {
            state = RoutineCardState.later;
            statusKind = RoutineStatusKind.later;
            status = 'Later';
          } else if (stop.finished == stop.total) {
            state = RoutineCardState.done;
            statusKind = RoutineStatusKind.done;
            status = 'Done';
          } else if (stop.featured) {
            state = RoutineCardState.next;
            isFeatured = true;
            final startMin = minuteOf(category.startTime);
            if (stop.mark == StopMark.now) {
              statusKind = RoutineStatusKind.left;
              status = '${stop.left} left';
            } else if (minute != null &&
                startMin != null &&
                startMin > minute) {
              statusKind = RoutineStatusKind.countdown;
              status = formatStartsIn(startMin - minute);
            } else {
              statusKind = RoutineStatusKind.left;
              status = '${stop.left} left';
            }
          } else if (stop.passed) {
            state = RoutineCardState.later;
            statusKind = RoutineStatusKind.left;
            status = '${stop.left} left';
          } else {
            state = RoutineCardState.later;
            statusKind = RoutineStatusKind.later;
            status = 'Later';
          }
        }

        // Only habits due that day appear in the open Snap Card list.
        final dueItems = stop?.items ?? const <DayItem>[];
        final dueHabits = stop != null ? displayHabits : const <Habit>[];
        return TodayRoutineCard(
          id: category.id,
          category: category,
          name: category.name,
          icon: hpRoutineIcon(category),
          time: clock.time,
          ampm: clock.ampm,
          timeRange: range,
          duration: duration,
          days: days,
          soundName: soundName,
          vibeName: vibeName,
          palette: palette,
          state: state,
          statusKind: statusKind,
          status: status,
          isFeatured: isFeatured,
          rings: rings && dueHabits.isNotEmpty,
          items: dueItems,
          habits: [for (final h in dueHabits.take(5)) hpHabitIcon(h)],
          habitLabels: [for (final h in dueHabits.take(5)) h.name],
          habitCount: dueHabits.length,
          total: stop?.total ?? 0,
          finished: stop?.finished ?? 0,
        );
      }(),
  ];
}

class TodayHabitTile {
  const TodayHabitTile({
    required this.id,
    required this.habit,
    required this.name,
    required this.icon,
    required this.palette,
    required this.filled,
    required this.kind,
    required this.weight,
    required this.value,
    required this.logged,
    required this.complete,
    required this.wide,
    required this.meta,
    required this.wideMeta,
    this.streak = 0,
    this.streakLit = false,
    this.streakBefore = 0,
    this.week,
  });

  final String id;
  final Habit habit;
  final String name;
  final HpIconName icon;
  final HpPaletteEntry palette;
  final bool filled;
  final HabitKind kind;
  final int weight;
  final int value;
  final bool logged;
  final bool complete;
  final bool wide;
  final String meta;
  final String wideMeta;
  final int streak;
  final bool streakLit;
  final int streakBefore;
  final List<bool>? week;

  /// Whether [other] shows exactly the same tile, so Today can keep this
  /// tile's built card (a tick then rebuilds one tile, not all of them).
  /// A habit counts as the same while its id and last edit are.
  bool sameAs(TodayHabitTile other) =>
      id == other.id &&
      (identical(habit, other.habit) ||
          (habit.id == other.habit.id &&
              habit.updatedAt == other.habit.updatedAt)) &&
      name == other.name &&
      icon == other.icon &&
      palette.key == other.palette.key &&
      filled == other.filled &&
      kind == other.kind &&
      weight == other.weight &&
      value == other.value &&
      logged == other.logged &&
      complete == other.complete &&
      wide == other.wide &&
      meta == other.meta &&
      wideMeta == other.wideMeta &&
      streak == other.streak &&
      streakLit == other.streakLit &&
      streakBefore == other.streakBefore &&
      listEquals(week, other.week);
}

const _lowercaseSchedules = {'Every day', 'Weekdays', 'Weekends'};

/// Lowercases generic phrases after " · " while keeping weekday names capitalized.
String _inlineSchedule(String scheduleText) =>
    _lowercaseSchedules.contains(scheduleText)
    ? scheduleText.toLowerCase()
    : scheduleText;

List<TodayHabitTile> buildTodayHabitTiles(
  DayView view,
  Map<String, HabitStats> statsByHabit,
  List<DayView?> weekViews, {

  /// The real today: an unlogged today is not yet a day of the week's tally.
  String? today,
  bool isDark = false,
  bool isFuture = false,
}) {
  final realToday = today ?? view.day;
  return [
    for (final item in view.items)
      () {
        final habit = item.habit;
        final entry = item.entry;
        final palette = hpHabitColor(habit.color, isDark);
        final value = entry?.value ?? 0;
        final logged = entry != null;
        final complete = value >= 100;
        final stats = statsByHabit[habit.id];
        final rawStreak = stats?.currentStreak ?? 0;
        final best = stats?.bestStreak ?? 0;
        final scheduleText = describeWeekdays(habit.currentWeekdays);

        final before = isFuture
            ? rawStreak
            : streakBeforeFromStats(habit.kind, rawStreak, entry);
        final live = isFuture
            ? (count: rawStreak, lit: false)
            : liveHabitStreak(habit.kind, before, value: value, logged: logged);

        List<bool>? week;
        var cleanThisWeek = 0;
        var loggedOrPastDays = 0;
        if (habit.kind == HabitKind.check || habit.kind == HabitKind.avoid) {
          final flags = <bool>[];
          for (final wv in weekViews) {
            if (wv == null) {
              flags.add(false);
              continue;
            }
            DayItem? found;
            for (final it in wv.items) {
              if (it.habit.id == habit.id) {
                found = it;
                break;
              }
            }
            if (found == null) {
              flags.add(false);
              continue;
            }
            // Today counts once it is logged; until then it is still open.
            if (wv.day.compareTo(realToday) >= 0 && found.entry == null) {
              flags.add(false);
              continue;
            }
            loggedOrPastDays++;
            final ok = isSuccess(habit.kind, found.entry?.value);
            if (ok) cleanThisWeek++;
            flags.add(ok);
          }
          if (habit.kind == HabitKind.check) week = flags;
        }

        var meta = '';
        var wideMeta = scheduleText;
        if (habit.kind == HabitKind.check) {
          meta = live.count > 0 ? '${live.count}-day streak' : scheduleText;
          final lead = live.count > 0
              ? '${live.count}-day streak'
              : habit.description;
          wideMeta = lead.isNotEmpty
              ? '$lead · ${_inlineSchedule(scheduleText)}'
              : scheduleText;
        } else if (habit.kind == HabitKind.avoid) {
          meta = live.count > 0
              ? '${live.count} ${live.count == 1 ? 'day' : 'days'} clean'
              : '';
          if (live.count > 0 && best > 0) {
            wideMeta =
                '${live.count} ${live.count == 1 ? 'day' : 'days'} clean · best $best';
          } else if (loggedOrPastDays > 0) {
            wideMeta = '$cleanThisWeek of $loggedOrPastDays clean this week';
          } else if (view.day == realToday) {
            wideMeta = 'Ready for today';
          } else {
            wideMeta = scheduleText;
          }
        } else {
          meta = '';
          wideMeta = habit.description.isNotEmpty
              ? '${habit.description} · ${_inlineSchedule(scheduleText)}'
              : scheduleText;
        }

        return TodayHabitTile(
          id: habit.id,
          habit: habit,
          name: habit.name,
          icon: hpHabitIcon(habit),
          palette: palette,
          filled: habit.kind != HabitKind.percent && complete,
          kind: habit.kind,
          weight: habit.weight,
          value: value,
          logged: logged,
          complete: complete,
          wide: habit.tileSize == 'wide',
          meta: meta,
          wideMeta: wideMeta,
          streak: live.count,
          streakLit: live.lit,
          streakBefore: before,
          week: week,
        );
      }(),
  ];
}

class WeekBarData {
  const WeekBarData({
    required this.day,
    required this.initial,
    required this.dateNum,
    required this.isFuture,
    required this.isToday,
    required this.exactScore,
    required this.displayScore,
    required this.perfect,
    required this.due,
    required this.complete,
    required this.semanticLabel,
  });

  final String day;
  final String initial;
  final int dateNum;
  final bool isFuture;
  final bool isToday;
  final double? exactScore;
  final int displayScore;
  final bool perfect;
  final int due;
  final int complete;
  final String semanticLabel;
}

List<WeekBarData> buildWeekBars(
  List<String> days,
  String today,
  Map<String, ScorePoint> scoresByDay,
  DayView? selectedDayView,
  List<Habit> allHabits,
) {
  List<Plan>? plans;
  final todayYear = parseDay(today).year;
  return [
    for (var i = 0; i < days.length; i++)
      () {
        final day = days[i];
        final isFuture = day.compareTo(today) > 0;
        final isToday = day == today;
        final date = parseDay(day);
        final live = selectedDayView?.day == day ? selectedDayView : null;
        final point = scoresByDay[day];

        double? exactScore;
        var due = 0;
        var complete = 0;
        var perfect = false;

        if (isFuture) {
          plans ??= [for (final h in allHabits) Plan(h)];
          due = plans!.where((p) => p.scheduled(day)).length;
        } else if (live != null) {
          exactScore = live.score;
          due = live.due;
          complete = live.complete;
          perfect = live.isPerfect;
        } else if (point != null) {
          exactScore = point.score;
          due = point.due;
          complete = point.complete;
          perfect = point.isPerfect;
        }

        final displayScore = isFuture || exactScore == null
            ? 0
            : exactScore.round();

        final yearSuffix = date.year != todayYear ? ', ${date.year}' : '';
        final label =
            '${hpDayNames[i]} ${hpMonthNames[date.month - 1]} ${date.day}$yearSuffix'
            '${isFuture ? ', planned' : ', score $displayScore%'}'
            '${perfect ? ', perfect day' : ''}'
            '${isToday ? ', today' : ''}';

        return WeekBarData(
          day: day,
          initial: hpDayInitials[i],
          dateNum: date.day,
          isFuture: isFuture,
          isToday: isToday,
          exactScore: exactScore,
          displayScore: displayScore,
          perfect: perfect,
          due: due,
          complete: complete,
          semanticLabel: label,
        );
      }(),
  ];
}

int? weekAverage(List<WeekBarData> bars) {
  var sum = 0.0;
  var count = 0;
  for (final b in bars) {
    if (!b.isFuture && b.exactScore != null) {
      sum += b.exactScore!;
      count++;
    }
  }
  return count == 0 ? null : (sum / count).round();
}

enum SummaryWhen { past, today, future }

/// Today's single status summary (D1, D4). Mirrors `daySummary()` in
/// `frontends/browser/src/lib/today-view.ts`.
class DaySummary {
  const DaySummary({
    required this.done,
    required this.inProgress,
    required this.slipped,
    required this.left,
    required this.total,
    required this.text,
  });

  /// Habits finished at 100% (checked, clean, or a percentage at 100).
  final int done;

  /// Percentage habits started but not finished.
  final int inProgress;

  /// Avoid habits logged as a slip (value 0): finished for the day, never "to go".
  final int slipped;

  /// Everything else: "to go" today, "missed" on a past day, "planned" ahead.
  final int left;
  final int total;

  /// The one status line under the week strip.
  final String text;
}

/// One helper for every count on Today, so the banner and the semantics can
/// never disagree. A slipped Avoid habit counts as slipped (it is finished
/// for the day, as the routine card's Done says), never as to go.
DaySummary daySummary(List<TodayHabitTile> tiles, SummaryWhen when) {
  final total = tiles.length;
  if (when == SummaryWhen.future) {
    return DaySummary(
      done: 0,
      inProgress: 0,
      slipped: 0,
      left: total,
      total: total,
      text: total > 0 ? '$total planned' : '',
    );
  }
  final done = tiles.where((t) => t.complete).length;
  final inProgress = tiles
      .where((t) => !t.complete && t.kind == HabitKind.percent && t.value > 0)
      .length;
  final slipped = tiles
      .where((t) => t.kind == HabitKind.avoid && t.logged && t.value == 0)
      .length;
  final left = total - done - inProgress - slipped;
  var text = '';
  if (total > 0) {
    if (done == total) {
      text = 'All $total done';
    } else {
      text = [
        '$done done',
        if (inProgress > 0) '$inProgress in progress',
        if (slipped > 0) '$slipped slipped',
        if (left > 0) '$left ${when == SummaryWhen.past ? 'missed' : 'to go'}',
      ].join(' · ');
    }
  }
  return DaySummary(
    done: done,
    inProgress: inProgress,
    slipped: slipped,
    left: left,
    total: total,
    text: text,
  );
}

/// One visual row in the 2-column dense-packed Today habit grid.
/// Either a single [wide] tile, or 1–2 compact tiles side by side.
class HabitGridRow {
  const HabitGridRow.wide(TodayHabitTile tile)
    : wide = true,
      left = tile,
      right = null;

  const HabitGridRow.pair(this.left, this.right) : wide = false;

  final bool wide;
  final TodayHabitTile left;
  final TodayHabitTile? right;
}

/// Packs compact & wide tiles like CSS `grid-template-columns: repeat(2, 1fr);
/// grid-auto-flow: dense;` so an unpaired compact tile before a wide tile gets
/// paired with the next compact tile instead of leaving an empty hole.
List<HabitGridRow> packHabitGridRows(List<TodayHabitTile> tiles) {
  final rows = <HabitGridRow>[];
  int? openCompactRow;
  TodayHabitTile? openLeft;

  for (final tile in tiles) {
    if (tile.wide) {
      rows.add(HabitGridRow.wide(tile));
    } else if (openCompactRow != null && openLeft != null) {
      rows[openCompactRow] = HabitGridRow.pair(openLeft, tile);
      openCompactRow = null;
      openLeft = null;
    } else {
      openCompactRow = rows.length;
      openLeft = tile;
      rows.add(HabitGridRow.pair(tile, null));
    }
  }
  return rows;
}
