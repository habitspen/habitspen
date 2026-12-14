/// Pure calendar & arithmetic helpers for Stats and a habit's detail page.
/// Mirrors `frontends/browser/src/lib/stats-view.ts` using string dates and
/// integer (year, month) pairs so DST transitions never shift a day.
library;

import '../core/dates.dart';
import '../core/models.dart';
import '../core/scoring.dart';
import '../data/repository.dart';
import 'hp_theme.dart';

const statsMonthShort = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
];
const statsMonthLong = [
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
const statsWeekdayShort = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const statsRanges = [7, 30, 90];

({int year, int month, int date}) splitDay(String day) => (
  year: int.parse(day.substring(0, 4)),
  month: int.parse(day.substring(5, 7)),
  date: int.parse(day.substring(8, 10)),
);

String makeDay(int year, int month, int date) =>
    '${year.toString().padLeft(4, '0')}-'
    '${month.toString().padLeft(2, '0')}-'
    '${date.toString().padLeft(2, '0')}';

int daysInMonth(int year, int month) => DateTime(year, month + 1, 0).day;

({int year, int month}) shiftMonth(int year, int month, int delta) {
  final total = year * 12 + (month - 1) + delta;
  final y = total >= 0 ? total ~/ 12 : -((-total + 11) ~/ 12);
  final m = ((total % 12) + 12) % 12 + 1;
  return (year: y, month: m);
}

int monthsBetween(int fromYear, int fromMonth, int toYear, int toMonth) =>
    (toYear - fromYear) * 12 + (toMonth - fromMonth);

/// "25 November 2026"
String throughDate(String day) {
  final p = splitDay(day);
  return '${p.date} ${statsMonthLong[p.month - 1]} ${p.year}';
}

/// "5 Nov"
String shortDateLabel(String day) {
  final p = splitDay(day);
  return '${p.date} ${statsMonthShort[p.month - 1]}';
}

/// "Today, 25 Nov", "Yesterday, 24 Nov", "Thu, 5 Nov", or "Thu, 5 Nov 2025".
/// Always includes the month, plus the year whenever outside [today]'s year.
String longDateLabel(String day, String today) {
  final p = splitDay(day);
  final todayYear = splitDay(today).year;
  final yearSuffix = p.year != todayYear ? ' ${p.year}' : '';
  if (day == today) {
    return 'Today, ${p.date} ${statsMonthShort[p.month - 1]}';
  }
  if (day == addDays(today, -1)) {
    return 'Yesterday, ${p.date} ${statsMonthShort[p.month - 1]}$yearSuffix';
  }
  final wd = statsWeekdayShort[weekdayIndex(day)];
  return '$wd, ${p.date} ${statsMonthShort[p.month - 1]}$yearSuffix';
}

/// Always includes the month even for Today / Yesterday (project rule).
String dateWithMonthLabel(String day, String today) =>
    longDateLabel(day, today);

/// "November 2026"
String monthTitle(int year, int month) => '${statsMonthLong[month - 1]} $year';

/// Exact integer half-up rounded average of non-null scores, or null when empty.
int? avgRounded(Iterable<double?> values) {
  const scale = 1000;
  var sumScaled = 0;
  var count = 0;
  for (final v in values) {
    if (v != null) {
      sumScaled += (v * scale).round();
      count++;
    }
  }
  if (count == 0) return null;
  final denom = count * scale;
  if (sumScaled >= 0) {
    return (2 * sumScaled + denom) ~/ (2 * denom);
  }
  return -((2 * -sumScaled + denom) ~/ (2 * denom));
}

class StatsSummary {
  const StatsSummary({
    required this.todayScore,
    required this.todayDue,
    required this.todayComplete,
    required this.avg7,
    required this.prior7,
    required this.delta7,
    required this.avg30,
    required this.longestStreak,
  });

  final int? todayScore;
  final int todayDue;
  final int todayComplete;
  final int? avg7;
  final int? prior7;
  final int? delta7;
  final int? avg30;
  final ({int streak, String habitId, String habitName})? longestStreak;
}

/// Summary figures for the four Stats tiles (averages count full days only,
/// excluding today, identical to `frontends/browser/src/lib/stats-view.ts`).
StatsSummary computeStatsSummary(
  List<ScorePoint> points,
  List<Habit> habits,
  Map<String, HabitStats> statsById,
  String today,
) {
  final byDay = {for (final p in points) p.day: p};
  final todayPoint = byDay[today];

  List<double?> collect(int startAgo, int count) => [
    for (var i = 0; i < count; i++)
      byDay[addDays(today, -(startAgo + i))]?.score,
  ];

  final avg7 = avgRounded(collect(1, 7));
  final prior7 = avgRounded(collect(8, 7));
  final delta7 = avg7 != null && prior7 != null ? avg7 - prior7 : null;
  final avg30 = avgRounded(collect(1, 30));

  ({int streak, String habitId, String habitName})? longest;
  for (final h in habits) {
    if (h.archived) continue;
    final streak = statsById[h.id]?.currentStreak ?? 0;
    if (streak > (longest?.streak ?? 0)) {
      longest = (streak: streak, habitId: h.id, habitName: h.name);
    }
  }

  return StatsSummary(
    todayScore: todayPoint?.score?.round(),
    todayDue: todayPoint?.due ?? 0,
    todayComplete: todayPoint?.complete ?? 0,
    avg7: avg7,
    prior7: prior7,
    delta7: delta7,
    avg30: avg30,
    longestStreak: longest,
  );
}

String earliestStatsDay(
  List<Habit> habits,
  List<ScorePoint> points,
  String today,
) {
  var earliest = today;
  for (final h in habits) {
    if (h.startDate.isNotEmpty && h.startDate.compareTo(earliest) < 0) {
      earliest = h.startDate;
    }
  }
  for (final p in points) {
    if (p.due > 0 && p.day.compareTo(earliest) < 0) earliest = p.day;
  }
  return earliest;
}

enum StatsDayKind { before, future, nothingDue, scored }

class StatsMonthCell {
  const StatsMonthCell({
    required this.day,
    required this.dayOfMonth,
    required this.kind,
    required this.isToday,
    required this.score,
    required this.shade,
    required this.due,
    required this.complete,
  });

  final String day;
  final int dayOfMonth;
  final StatsDayKind kind;
  final bool isToday;
  final int? score;
  final int shade; // -1 for outlined/blank, 0..4 for orange shades
  final int due;
  final int complete;
}

class StatsMonthGrid {
  const StatsMonthGrid({
    required this.year,
    required this.month,
    required this.name,
    required this.lead,
    required this.cells,
    required this.average,
    required this.perfectDays,
  });

  final int year;
  final int month;
  final String name;
  final int lead;
  final List<StatsMonthCell> cells;
  final int? average;
  final int perfectDays;
}

StatsMonthGrid buildStatsMonthGrid(
  int year,
  int month,
  String today,
  String earliestDay,
  Map<String, ScorePoint> scoresByDay,
) {
  final total = daysInMonth(year, month);
  final lead = weekdayIndex(makeDay(year, month, 1));
  final fullScores = <double?>[];
  var perfectDays = 0;
  final cells = <StatsMonthCell>[];

  for (var d = 1; d <= total; d++) {
    final day = makeDay(year, month, d);
    final isToday = day == today;
    if (day.compareTo(today) > 0) {
      cells.add(
        StatsMonthCell(
          day: day,
          dayOfMonth: d,
          kind: StatsDayKind.future,
          isToday: false,
          score: null,
          shade: -1,
          due: 0,
          complete: 0,
        ),
      );
      continue;
    }
    if (day.compareTo(earliestDay) < 0) {
      cells.add(
        StatsMonthCell(
          day: day,
          dayOfMonth: d,
          kind: StatsDayKind.before,
          isToday: false,
          score: null,
          shade: -1,
          due: 0,
          complete: 0,
        ),
      );
      continue;
    }
    final point = scoresByDay[day];
    if (point == null || point.score == null) {
      cells.add(
        StatsMonthCell(
          day: day,
          dayOfMonth: d,
          kind: StatsDayKind.nothingDue,
          isToday: isToday,
          score: null,
          shade: -1,
          due: 0,
          complete: 0,
        ),
      );
      continue;
    }
    final rounded = point.score!.round();
    if (!isToday) {
      fullScores.add(point.score);
      if (point.isPerfect) perfectDays++;
    }
    cells.add(
      StatsMonthCell(
        day: day,
        dayOfMonth: d,
        kind: StatsDayKind.scored,
        isToday: isToday,
        score: rounded,
        shade: HpColors.shadeLevel(rounded),
        due: point.due,
        complete: point.complete,
      ),
    );
  }

  return StatsMonthGrid(
    year: year,
    month: month,
    name: monthTitle(year, month),
    lead: lead,
    cells: cells,
    average: avgRounded(fullScores),
    perfectDays: perfectDays,
  );
}

class TrendRow {
  const TrendRow({required this.day, required this.score, required this.avg7});

  final String day;
  final int? score;
  final int? avg7;
}

/// Last [range] full days (today excluded) with daily score & 7-day rolling avg.
List<TrendRow> buildTrendSeries(
  Map<String, ScorePoint> byDay,
  String today,
  int range,
) {
  final rows = <TrendRow>[];
  for (var offset = range; offset >= 1; offset--) {
    final day = addDays(today, -offset);
    final point = byDay[day];
    final score = point?.score?.round();
    final trailing = [
      for (var k = 6; k >= 0; k--) byDay[addDays(day, -k)]?.score,
    ];
    rows.add(TrendRow(day: day, score: score, avg7: avgRounded(trailing)));
  }
  return rows;
}

// ---------------------------------------------------------------- habit page

enum HabitDayStatus {
  before,
  future,
  done,
  clean,
  partial,
  notDone,
  slipped,
  missed,
  pending,
  notDue,
}

class HabitMonthCell {
  const HabitMonthCell({
    required this.day,
    required this.dayOfMonth,
    required this.status,
    required this.isToday,
    required this.value,
    required this.shade,
    required this.due,
    required this.note,
  });

  final String day;
  final int dayOfMonth;
  final HabitDayStatus status;
  final bool isToday;
  final int? value;
  final int shade;
  final bool due;
  final String note;
}

class HabitMonthGrid {
  const HabitMonthGrid({
    required this.year,
    required this.month,
    required this.name,
    required this.lead,
    required this.cells,
    required this.dueDays,
    required this.doneDays,
  });

  final int year;
  final int month;
  final String name;
  final int lead;
  final List<HabitMonthCell> cells;
  final int dueDays;
  final int doneDays;
}

String earliestHabitDay(Habit habit, Map<String, Entry> entries, String today) {
  var earliest = habit.startDate.isEmpty ? today : habit.startDate;
  for (final day in entries.keys) {
    if (day.compareTo(earliest) < 0) earliest = day;
  }
  return earliest.compareTo(today) > 0 ? today : earliest;
}

HabitMonthGrid buildHabitMonthGrid(
  Habit habit,
  Map<String, Entry> entriesByDay,
  int year,
  int month,
  String today,
  String earliestDay,
) {
  final plan = Plan(habit);
  final total = daysInMonth(year, month);
  final lead = weekdayIndex(makeDay(year, month, 1));
  final cells = <HabitMonthCell>[];
  var dueDays = 0;
  var doneDays = 0;

  for (var d = 1; d <= total; d++) {
    final day = makeDay(year, month, d);
    final isToday = day == today;
    if (day.compareTo(today) > 0) {
      cells.add(
        HabitMonthCell(
          day: day,
          dayOfMonth: d,
          status: HabitDayStatus.future,
          isToday: false,
          value: null,
          shade: -1,
          due: false,
          note: '',
        ),
      );
      continue;
    }
    if (day.compareTo(earliestDay) < 0) {
      cells.add(
        HabitMonthCell(
          day: day,
          dayOfMonth: d,
          status: HabitDayStatus.before,
          isToday: false,
          value: null,
          shade: -1,
          due: false,
          note: '',
        ),
      );
      continue;
    }

    final entry = entriesByDay[day];
    final due = plan.scheduled(day);
    final note = entry?.note ?? '';

    if (entry != null) {
      final v = entry.value;
      final status = v >= 100
          ? (habit.kind == HabitKind.avoid
                ? HabitDayStatus.clean
                : HabitDayStatus.done)
          : v > 0
          ? HabitDayStatus.partial
          : (habit.kind == HabitKind.avoid
                ? HabitDayStatus.slipped
                : HabitDayStatus.notDone);
      dueDays++;
      if (isSuccess(habit.kind, v)) doneDays++;
      cells.add(
        HabitMonthCell(
          day: day,
          dayOfMonth: d,
          status: status,
          isToday: isToday,
          value: v,
          shade: HpColors.shadeLevel(v),
          due: true,
          note: note,
        ),
      );
    } else if (due) {
      if (isToday) {
        cells.add(
          HabitMonthCell(
            day: day,
            dayOfMonth: d,
            status: HabitDayStatus.pending,
            isToday: true,
            value: null,
            shade: -1,
            due: true,
            note: '',
          ),
        );
      } else {
        dueDays++;
        cells.add(
          HabitMonthCell(
            day: day,
            dayOfMonth: d,
            status: HabitDayStatus.missed,
            isToday: false,
            value: null,
            shade: 0,
            due: true,
            note: '',
          ),
        );
      }
    } else {
      cells.add(
        HabitMonthCell(
          day: day,
          dayOfMonth: d,
          status: HabitDayStatus.notDue,
          isToday: isToday,
          value: null,
          shade: -1,
          due: false,
          note: '',
        ),
      );
    }
  }

  return HabitMonthGrid(
    year: year,
    month: month,
    name: monthTitle(year, month),
    lead: lead,
    cells: cells,
    dueDays: dueDays,
    doneDays: doneDays,
  );
}

String habitDayStatusText(HabitMonthCell cell) => switch (cell.status) {
  HabitDayStatus.done => 'Done',
  HabitDayStatus.clean => 'Stayed clean',
  HabitDayStatus.partial => '${cell.value ?? 0}% done',
  HabitDayStatus.slipped => 'Slipped',
  HabitDayStatus.notDone => 'Not done',
  HabitDayStatus.missed => 'Missed',
  HabitDayStatus.pending => 'Due today',
  HabitDayStatus.notDue => 'Not due',
  HabitDayStatus.before => 'Before you started',
  HabitDayStatus.future => 'Still to come',
};
