// The scoring rules' shared example cases (shared/scoring-cases.json at the
// repository root), generated from the server's rules by
// backend/tests/scoring_cases.py. The server and the web app check their
// copies of the rules against the same file, so the three can't drift apart.
// A case that fails here is a disagreement with the server: a question for
// the owner, not something to settle by changing one copy.
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/core/scoring.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';

// flutter test runs in the package's folder (frontends/mobile).
final Map<String, dynamic> cases = jsonDecode(
  File('../../shared/scoring-cases.json').readAsStringSync(),
) as Map<String, dynamic>;

List<Map<String, dynamic>> part(String name) =>
    (cases[name] as List).cast<Map<String, dynamic>>();

List<Segment> segments(List<dynamic> json) => [
  for (final s in json.cast<Map<String, dynamic>>()) Segment.fromJson(s),
];

Habit habit(Map<String, dynamic> json, {String id = 'h'}) => Habit(
  id: json['id'] as String? ?? id,
  name: json['id'] as String? ?? id,
  kind: HabitKind.parse(json['kind'] as String),
  weight: json['weight'] as int,
  schedule: segments(json['schedule'] as List),
  startDate: json['start_date'] as String,
  archivedOn: json['archived_on'] as String?,
);

/// Every logged day of a case: its runs, then its single values over them.
Map<String, int> logged(Map<String, dynamic> json) {
  final out = <String, int>{};
  for (final run in (json['value_runs'] as List? ?? const [])) {
    final [first as String, last as String, value as int] = run as List;
    for (var day = first; day.compareTo(last) <= 0; day = addDays(day, 1)) {
      out[day] = value;
    }
  }
  out.addAll((json['values'] as Map).cast<String, int>());
  return out;
}

double? number(Object? value) => (value as num?)?.toDouble();

void main() {
  test('one decimal, halves rounding up', () {
    for (final c in part('one_decimal')) {
      expect(
        oneDecimal(c['numerator'] as int, c['denominator'] as int),
        number(c['expected']),
        reason: c['note'] as String,
      );
    }
  });

  test('success, per kind', () {
    for (final c in part('is_success')) {
      expect(
        isSuccess(HabitKind.parse(c['kind'] as String), c['value'] as int?),
        c['expected'],
        reason: '${c['kind']} ${c['value']}',
      );
    }
  });

  for (final c in part('scheduled')) {
    test('scheduled: ${c['name']}', () {
      final plan = Plan(habit(c['habit'] as Map<String, dynamic>));
      final expected = (c['expected'] as Map).cast<String, bool>();
      expect({
        for (final day in expected.keys) day: plan.scheduled(day),
      }, expected);
    });
  }

  for (final c in part('change_weekdays')) {
    test('change weekdays: ${c['name']}', () {
      final changed = changeWeekdays(
        segments(c['schedule'] as List),
        c['weekdays'] as int,
        c['effective_from'] as String,
      );
      expect([for (final s in changed) s.toJson()], c['expected']);
    });
  }

  for (final c in part('day_score')) {
    test('day score: ${c['name']}', () {
      final items = [
        for (final item in c['items'] as List)
          ((item as List)[0] as int, item[1] as int?),
      ];
      expect(dayScore(items), number(c['expected']));
    });
  }

  // The day screen's own code: the habits and entries go into a phone
  // database, and Repository.dayView decides which habits count.
  for (final c in part('days')) {
    test('day: ${c['name']}', () {
      final db = LocalDb.inMemory();
      final habits = (c['habits'] as List).cast<Map<String, dynamic>>();
      for (final json in habits) {
        db.putHabit(habit(json), dirty: false);
      }
      final day = c['day'] as String;
      (c['values'] as Map).cast<String, int>().forEach((id, value) {
        db.putEntry(Entry(habitId: id, day: day, value: value), dirty: false);
      });
      final view = Repository(db).dayView(day);
      final expected = c['expected'] as Map<String, dynamic>;
      expect(
        (view.items.map((item) => item.habit.id).toSet()),
        (expected['counted'] as List).cast<String>().toSet(),
      );
      expect(
        (view.score, view.due, view.done, view.complete, view.logged),
        (
          number(expected['score']),
          expected['due'],
          expected['done'],
          expected['complete'],
          expected['logged'],
        ),
      );
    });
  }

  for (final c in part('streaks')) {
    test('streaks: ${c['name']}', () {
      final result = streaks(
        Plan(habit(c['habit'] as Map<String, dynamic>)),
        logged(c),
        c['today'] as String,
      );
      final expected = c['expected'] as Map<String, dynamic>;
      expect(
        (result.current, result.best),
        (expected['current'], expected['best']),
      );
    });
  }

  for (final c in part('window_stats')) {
    test('rate and average: ${c['name']}', () {
      final result = windowStats(
        Plan(habit(c['habit'] as Map<String, dynamic>)),
        logged(c),
        c['today'] as String,
        c['window'] as int,
      );
      final expected = c['expected'] as Map<String, dynamic>;
      expect(
        (result.rate, result.average),
        (number(expected['rate']), number(expected['average'])),
      );
    });
  }
}
