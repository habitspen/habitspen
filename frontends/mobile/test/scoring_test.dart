// The same cases as the server's tests, so both sides agree on the rules.
// 2026-03-02 is a Monday.
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/core/scoring.dart';

const mon = '2026-03-02',
    tue = '2026-03-03',
    wed = '2026-03-04',
    thu = '2026-03-05';
const fri = '2026-03-06', sun = '2026-03-08', nextMon = '2026-03-09';
const monWedFri = 21; // 0b0010101

Habit habit({
  HabitKind kind = HabitKind.check,
  int weekdays = 127,
  List<Segment>? schedule,
  String? archivedOn,
}) => Habit(
  id: 'h',
  name: 'Habit',
  kind: kind,
  schedule: schedule ?? [Segment(mon, weekdays)],
  startDate: mon,
  archivedOn: archivedOn,
);

void main() {
  group('dates', () {
    test('weekday index starts on Monday', () {
      expect(weekdayIndex(mon), 0);
      expect(weekdayIndex(sun), 6);
    });

    test('adding days crosses months and years', () {
      expect(addDays('2026-02-28', 1), '2026-03-01');
      expect(addDays('2026-01-01', -1), '2025-12-31');
      expect(addDays('2024-02-28', 1), '2024-02-29');
    });

    test('weekday descriptions', () {
      expect(describeWeekdays(127), 'Every day');
      expect(describeWeekdays(monWedFri), 'Mon, Wed, Fri');
      expect(describeWeekdays(31), 'Weekdays');
    });
  });

  group('schedule', () {
    test('not due before the start date or from the archive date', () {
      final plan = Plan(habit(archivedOn: wed));
      expect(plan.scheduled('2026-03-01'), isFalse);
      expect(plan.scheduled(mon), isTrue);
      expect(plan.scheduled(tue), isTrue);
      expect(plan.scheduled(wed), isFalse);
    });

    test('specific weekdays', () {
      final plan = Plan(habit(weekdays: monWedFri));
      expect([mon, tue, wed, thu, fri].map(plan.scheduled), [
        true,
        false,
        true,
        false,
        true,
      ]);
    });

    test('changing weekdays leaves earlier days alone', () {
      final schedule = changeWeekdays([const Segment(mon, 127)], 1, nextMon);
      expect(schedule.map((s) => (s.start, s.weekdays)), [
        (mon, 127),
        (nextMon, 1),
      ]);
      final plan = Plan(habit(schedule: schedule));
      expect(plan.scheduled(tue), isTrue);
      expect(plan.scheduled(nextMon), isTrue);
      expect(plan.scheduled('2026-03-10'), isFalse);
    });

    test('changing back to the same weekdays adds nothing', () {
      expect(
        changeWeekdays([const Segment(mon, 127)], 127, nextMon),
        hasLength(1),
      );
    });
  });

  group('daily score', () {
    test('weighted by importance, unlogged counts as zero', () {
      // high check done, low percent at 70, medium avoid not confirmed
      expect(dayScore([(3, 100), (1, 70), (2, null)]), 61.7);
      expect(dayScore([(3, 100), (1, 70), (2, 100)]), 95.0);
    });

    test('rounding matches the server: halves round up', () {
      expect(oneDecimal(100 * 65, 80), 81.3); // 81.25
      expect(oneDecimal(100 * 1, 8), 12.5);
      expect(oneDecimal(100 * 2, 3), 66.7);
      expect(dayScore([(1, 100), (1, 100), (1, 100), (1, 5)]), 76.3); // 76.25
    });

    test('nothing due gives no score', () {
      expect(dayScore([]), isNull);
    });
  });

  group('success', () {
    test('percentage habits succeed with any progress', () {
      expect(isSuccess(HabitKind.percent, 5), isTrue);
      expect(isSuccess(HabitKind.percent, 0), isFalse);
    });

    test('check and avoid habits need 100', () {
      expect(isSuccess(HabitKind.check, 100), isTrue);
      expect(isSuccess(HabitKind.avoid, 0), isFalse);
      expect(isSuccess(HabitKind.avoid, null), isFalse);
    });
  });

  group('streaks', () {
    test(
      'today is pending until it is over, then a miss breaks the streak',
      () {
        final plan = Plan(habit());
        final values = {mon: 100, tue: 100, wed: 100};
        expect(streaks(plan, values, thu), (current: 3, best: 3));
        expect(streaks(plan, values, fri), (current: 0, best: 3));
        expect(streaks(plan, {...values, fri: 100}, fri), (
          current: 1,
          best: 3,
        ));
      },
    );

    test('days that are not scheduled do not break it', () {
      final plan = Plan(habit(weekdays: monWedFri));
      expect(streaks(plan, {mon: 100, wed: 100, fri: 100}, sun).current, 3);
    });

    test('a logged zero breaks a percentage streak', () {
      final plan = Plan(habit(kind: HabitKind.percent));
      expect(streaks(plan, {mon: 5, tue: 100}, tue).current, 2);
      expect(streaks(plan, {mon: 5, tue: 100, wed: 0}, wed).current, 0);
    });

    test('an avoid habit must be confirmed every day', () {
      final plan = Plan(habit(kind: HabitKind.avoid));
      expect(streaks(plan, {mon: 100, wed: 100}, wed), (current: 1, best: 1));
    });

    test('survives a schedule change', () {
      final plan = Plan(
        habit(schedule: const [Segment(mon, 127), Segment(nextMon, 1)]),
      );
      final week = {for (var i = 0; i < 7; i++) addDays(mon, i): 100};
      expect(streaks(plan, week, nextMon).current, 7);
      expect(streaks(plan, {...week, nextMon: 100}, '2026-03-15').current, 8);
    });
  });

  group('completion rate', () {
    test('counts due days, leaves out a pending today', () {
      final plan = Plan(habit(kind: HabitKind.percent));
      final stats = windowStats(plan, {mon: 100, tue: 50}, thu, 7);
      expect(stats.rate, 66.7); // Monday and Tuesday of Mon-Wed
      expect(stats.average, 50.0);
    });

    test('no due days gives no rate', () {
      final plan = Plan(habit());
      expect(windowStats(plan, {}, '2026-03-01', 7).rate, isNull);
    });
  });
}
