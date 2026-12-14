/// The rules behind scores, streaks and completion rates.
///
/// This mirrors the server's `app/services/scoring.py` so the phone can
/// compute everything offline. Keep the two in step.
///
/// - A habit counts on a day if it was scheduled that day, or if something
///   was logged for it anyway.
/// - Success: check-off and avoid habits need a value of 100. Percentage
///   habits succeed with any progress above 0.
/// - Daily score: importance-weighted average of the values of the habits
///   that count that day. Nothing logged counts as 0.
/// - Streak: consecutive scheduled days with a success. Days the habit was
///   not scheduled never break a streak. Today does not break it until it
///   is over.
library;

import 'dates.dart';
import 'models.dart';

/// Streak calculations never look further back than this many days.
const maxHistoryDays = 3660;

/// When a habit is scheduled, taking schedule changes over time into account.
class Plan {
  Plan(Habit habit)
    : kind = habit.kind,
      weight = habit.weight,
      start = habit.startDate,
      archivedOn = habit.archivedOn,
      segments = habit.schedule.isEmpty
          ? [Segment(habit.startDate, 127)]
          : ([...habit.schedule]..sort((a, b) => a.start.compareTo(b.start)));

  final HabitKind kind;
  final int weight;
  final String start;
  final String? archivedOn;
  final List<Segment> segments;

  bool scheduled(String day) {
    if (day.compareTo(start) < 0) return false;
    final archived = archivedOn;
    if (archived != null && day.compareTo(archived) >= 0) return false;
    var mask = segments.first.weekdays;
    for (final segment in segments) {
      if (segment.start.compareTo(day) > 0) break;
      mask = segment.weekdays;
    }
    return (mask >> weekdayIndex(day)) & 1 == 1;
  }
}

/// [numerator] / [denominator] rounded to one decimal, halves rounding up.
///
/// Done in whole numbers so the server, the web app and this app (three
/// languages with different rounding habits) always show the same figure.
double oneDecimal(int numerator, int denominator) =>
    ((20 * numerator + denominator) ~/ (2 * denominator)) / 10;

bool isSuccess(HabitKind kind, int? value) {
  if (value == null) return false;
  return kind == HabitKind.percent ? value > 0 : value >= 100;
}

/// [items] is (weight, value or null) for every habit that counts that day.
/// Returns null when nothing counts.
double? dayScore(Iterable<(int, int?)> items) {
  var totalWeight = 0;
  var earned = 0;
  for (final (weight, value) in items) {
    totalWeight += weight;
    earned += weight * (value ?? 0);
  }
  if (totalWeight == 0) return null;
  return oneDecimal(earned, totalWeight);
}

/// Exact 100% perfection check matching backend `DayTotals.is_perfect`:
/// true only when at least one habit counts and every counted habit achieved
/// 100 (never when 99.95%+ rounds display score to 100.0 at high weight).
bool isPerfectDay(Iterable<(int, int?)> items) {
  var count = 0;
  for (final (_, value) in items) {
    count++;
    if ((value ?? 0) < 100) return false;
  }
  return count > 0;
}

/// Current and best streak as of [today]. [values] maps day to logged value.
({int current, int best}) streaks(
  Plan plan,
  Map<String, int> values,
  String today,
) {
  var first = plan.start;
  for (final day in values.keys) {
    if (day.compareTo(first) < 0) first = day;
  }
  final earliest = addDays(today, -maxHistoryDays);
  if (first.compareTo(earliest) < 0) first = earliest;

  var run = 0;
  var best = 0;
  for (var day = first; day.compareTo(today) <= 0; day = addDays(day, 1)) {
    final value = values[day];
    if (isSuccess(plan.kind, value)) {
      run++;
    } else if (plan.scheduled(day) && !(day == today && value == null)) {
      run = 0;
    }
    if (run > best) best = run;
  }
  return (current: run, best: best);
}

/// Success rate (%) and average value over the last [window] days, or nulls
/// when the habit was not due in that period.
({double? rate, double? average}) windowStats(
  Plan plan,
  Map<String, int> values,
  String today,
  int window,
) {
  var due = 0;
  var done = 0;
  var total = 0;
  for (var offset = 0; offset < window; offset++) {
    final day = addDays(today, -offset);
    final value = values[day];
    // Not due, or today and still pending.
    if (value == null && (day == today || !plan.scheduled(day))) continue;
    due++;
    if (isSuccess(plan.kind, value)) done++;
    total += value ?? 0;
  }
  if (due == 0) return (rate: null, average: null);
  return (rate: oneDecimal(100 * done, due), average: oneDecimal(total, due));
}

/// A new schedule where [weekdays] applies from [effectiveFrom] onwards.
List<Segment> changeWeekdays(
  List<Segment> schedule,
  int weekdays,
  String effectiveFrom,
) {
  final kept = [
    for (final segment in schedule)
      if (segment.start.compareTo(effectiveFrom) < 0) segment,
  ];
  if (kept.isNotEmpty && kept.last.weekdays == weekdays) return kept;
  return [...kept, Segment(effectiveFrom, weekdays)];
}
