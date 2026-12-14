/// Today's collections as a timeline (the owner's choice, 24 November 2026).
/// The web app has the same rules in frontends/browser/src/lib/routine.ts;
/// test/routine_test.dart and its routine.test.ts check the same cases.
library;

import '../core/models.dart';
import 'repository.dart';

/// Whether a habit needs nothing more on a day: a check-off or percentage
/// habit at 100%, or an avoid habit logged either way. Finished habits move
/// to the Done section, and count as done on the timeline. (Scores and
/// streaks follow their own rules, in core/scoring.dart.)
bool isFinished(HabitKind kind, Entry? entry) {
  if (entry == null) return false;
  return kind == HabitKind.avoid || entry.value >= 100;
}

/// Minutes since midnight of an "HH:MM" time, or null.
int? minuteOf(String? time) {
  if (time == null || time.length != 5 || time[2] != ':') return null;
  final hours = int.tryParse(time.substring(0, 2));
  final minutes = int.tryParse(time.substring(3));
  if (hours == null ||
      minutes == null ||
      hours < 0 ||
      hours > 23 ||
      minutes < 0 ||
      minutes > 59) {
    return null;
  }
  return hours * 60 + minutes;
}

/// Duration between [startTime] and [endTime] formatted as `"4 h"`,
/// `"1 h 30 m"`, or `"45 m"`, or null when either time is unset or equal.
/// Supports overnight windows (e.g. `22:00`–`01:00` -> `"3 h"`).
String? formatRoutineDuration(String? startTime, String? endTime) {
  final start = minuteOf(startTime);
  final end = minuteOf(endTime);
  if (start == null || end == null) return null;
  var diff = end - start;
  if (diff == 0) return null;
  if (diff < 0) diff += 1440;
  final h = diff ~/ 60;
  final m = diff % 60;
  if (h > 0 && m > 0) return '$h h $m m';
  if (h > 0) return '$h h';
  return '$m m';
}

enum StopMark {
  none,

  /// The collection under way: the latest one whose time has come.
  now,

  /// The next one still to do.
  next,
}

/// One collection on the day's timeline, with the habits due in it.
class RoutineStop {
  RoutineStop(this.category, this.items);

  /// Null for the habits that have no collection ("Other").
  final HabitCategory? category;
  final List<DayItem> items;

  StopMark mark = StopMark.none;

  /// Its time has gone by: a later collection has started, or the day shown
  /// is over. One with habits left then says how many.
  bool passed = false;

  /// The stop that stands out: "Now", or "Next" when nothing is under way.
  bool featured = false;

  int? get minute => minuteOf(category?.startTime);
  int get total => items.length;
  int get finished =>
      items.where((item) => isFinished(item.habit.kind, item.entry)).length;
  int get left => total - finished;
  bool get complete => left == 0;
}

/// The collections with habits due, in timeline order: those with a start
/// time by their time, then those without in their own order, then the
/// habits without a collection. [minute] is the time now (minutes since
/// midnight) when the day shown is today, or null for a past day.
List<RoutineStop> routine(
  List<DayItem> items,
  List<HabitCategory> categories, {
  int? minute,
}) {
  final stops = {for (final c in categories) c.id: RoutineStop(c, [])};
  final other = RoutineStop(null, []);
  for (final item in items) {
    // A habit may belong to several routines; unknown/deleted routine ids are
    // ignored, and a habit in no live routine goes into "Other".
    final targets = [
      for (final id in item.habit.effectiveCategoryIds) ?stops[id],
    ];
    if (targets.isEmpty) {
      other.items.add(item);
    } else {
      for (final target in targets) {
        target.items.add(item);
      }
    }
  }
  final timed = [
    for (final stop in stops.values)
      if (stop.items.isNotEmpty && stop.minute != null) stop,
  ];
  // A stable sort keeps the collections' own order for equal times.
  _stableSort(timed, (a, b) => a.minute!.compareTo(b.minute!));
  final list = [
    ...timed,
    for (final stop in stops.values)
      if (stop.items.isNotEmpty && stop.minute == null) stop,
    if (other.items.isNotEmpty) other,
  ];

  if (minute == null) {
    for (final stop in list) {
      stop.passed = true;
    }
    return list;
  }
  if (timed.isEmpty) {
    // No times at all: the first collection with habits left is next.
    for (final stop in list) {
      if (!stop.complete) {
        stop
          ..mark = StopMark.next
          ..featured = true;
        break;
      }
    }
    return list;
  }
  final current = timed.lastIndexWhere((stop) => stop.minute! <= minute);
  for (var i = 0; i < current; i++) {
    timed[i].passed = true;
  }
  if (current >= 0 && !timed[current].complete) {
    timed[current]
      ..mark = StopMark.now
      ..featured = true;
  }
  for (final stop in timed.skip(current + 1)) {
    if (!stop.complete) {
      stop.mark = StopMark.next;
      stop.featured = current < 0 || timed[current].complete;
      break;
    }
  }
  return list;
}

/// Collections in the timeline's order: those with a start time by their
/// time, then the rest in their own order. Lists of collections use it too.
List<HabitCategory> inDayOrder(List<HabitCategory> categories) {
  final timed = [
    for (final c in categories)
      if (minuteOf(c.startTime) != null) c,
  ];
  _stableSort(
    timed,
    (a, b) => minuteOf(a.startTime)!.compareTo(minuteOf(b.startTime)!),
  );
  return [
    ...timed,
    for (final c in categories)
      if (minuteOf(c.startTime) == null) c,
  ];
}

/// The routine whose time it is at [minute] (minutes since midnight, today
/// only), as an index into [routines] (Today's cards, in day order), for the
/// "Current" button (the owner's choice, 12 December 2026). Unlike
/// [routine]'s Now/Next it ignores whether the habits are done and honours
/// an end time:
///
/// 1. Only routines with habits due count ([due], ids), unless none have any.
/// 2. Current: started (start <= now) and not yet ended (no end time, an end
///    equal to the start, or now before the end; an end before the start runs
///    past midnight, so it lasts until midnight). The latest start wins.
/// 3. Else the next routine to start (before the first, or in a gap).
/// 4. Else the one that started last (after the day's last routine).
///
/// Null when no counted routine has a start time: callers then use the
/// featured card, else the first.
int? currentRoutineIndex(
  List<HabitCategory> routines,
  int minute, {
  Set<String>? due,
}) {
  var pool = [
    for (var i = 0; i < routines.length; i++)
      if (due == null || due.contains(routines[i].id)) i,
  ];
  if (pool.isEmpty) pool = [for (var i = 0; i < routines.length; i++) i];
  final timed = [
    for (final i in pool)
      if (minuteOf(routines[i].startTime) != null) i,
  ];
  if (timed.isEmpty) return null;

  int startOf(int i) => minuteOf(routines[i].startTime)!;
  bool runsAt(int i) {
    final start = startOf(i);
    if (start > minute) return false;
    final end = minuteOf(routines[i].endTime);
    if (end == null || end == start || end < start) return true;
    return minute < end;
  }

  // The first of equal candidates wins, so ties follow the cards' order.
  int? best(Iterable<int> candidates, bool Function(int a, int b) better) {
    int? pick;
    for (final i in candidates) {
      if (pick == null || better(i, pick)) pick = i;
    }
    return pick;
  }

  return best(timed.where(runsAt), (a, b) => startOf(a) > startOf(b)) ??
      best(
        timed.where((i) => startOf(i) > minute),
        (a, b) => startOf(a) < startOf(b),
      ) ??
      best(timed, (a, b) => startOf(a) > startOf(b));
}

/// A colour for a new collection: the first habit colour no other
/// collection has, or the accent ('gray') once all are taken.
String freeColor(List<HabitCategory> categories, List<String> colors) {
  final taken = {for (final c in categories) c.color};
  return colors.firstWhere((c) => !taken.contains(c), orElse: () => 'gray');
}

void _stableSort<T>(List<T> list, int Function(T, T) compare) {
  final indexed = list.indexed.toList()
    ..sort((a, b) {
      final order = compare(a.$2, b.$2);
      return order != 0 ? order : a.$1.compareTo(b.$1);
    });
  list.setAll(0, [for (final (_, value) in indexed) value]);
}
