// Today's timeline against the cases the web app checks too
// (../../shared/routine-cases.json).
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/routine.dart';

const _day = '2026-03-02';

void main() {
  final file = jsonDecode(
    File('../../shared/routine-cases.json').readAsStringSync(),
  ) as Map<String, dynamic>;

  List<HabitCategory> collections(List<dynamic> list) => [
    for (final c in list.cast<Map<String, dynamic>>())
      HabitCategory(
        id: c['id'] as String,
        name: c['name'] as String,
        position: c['position'] as int,
        startTime: c['start_time'] as String?,
      ),
  ]..sort((a, b) => a.position.compareTo(b.position));

  final habits = [
    for (final h in (file['habits'] as List).cast<Map<String, dynamic>>())
      Habit(
        id: h['id'] as String,
        name: h['id'] as String,
        kind: HabitKind.parse(h['kind'] as String),
        categoryId: h['collection'] as String?,
        schedule: const [Segment(_day, 127)],
        startDate: _day,
      ),
  ];

  for (final c in (file['cases'] as List).cast<Map<String, dynamic>>()) {
    test(c['name'], () {
      final logged = (c['logged'] as Map).cast<String, int>();
      final items = [
        for (final habit in habits)
          DayItem(
            habit,
            logged[habit.id] == null
                ? null
                : Entry(habitId: habit.id, day: _day, value: logged[habit.id]!),
          ),
      ];
      final stops = routine(
        items,
        collections((c['collections'] ?? file['collections']) as List),
        minute: c['minute'] as int?,
      );
      expect([
        for (final stop in stops)
          {
            'stop': stop.category?.id,
            'mark': stop.mark.name,
            'featured': stop.featured,
            'passed': stop.passed,
            'finished': stop.finished,
            'total': stop.total,
          },
      ], c['expect']);
    });
  }

  group('the Current button follows the shared cases', () {
    final cards = [
      for (final c
          in (file['current_collections'] as List)
              .cast<Map<String, dynamic>>())
        HabitCategory(
          id: c['id'] as String,
          name: c['id'] as String,
          startTime: c['start_time'] as String?,
          endTime: c['end_time'] as String?,
        ),
    ];
    for (final c
        in (file['current_cases'] as List).cast<Map<String, dynamic>>()) {
      test(c['name'], () {
        final index = currentRoutineIndex(
          cards,
          c['minute'] as int,
          due: (c['due'] as List).cast<String>().toSet(),
        );
        expect(index == null ? null : cards[index].id, c['expect']);
      });
    }
  });

  test('collections list the timed ones by time, then the rest', () {
    // The same order as the web's routine.test.ts.
    expect(
      inDayOrder(collections(file['collections'] as List)).map((c) => c.id),
      [
        'fajr',
        'empty',
        'zohr',
        'asr',
        'maghrib',
        'isha',
        'anytime',
        'learning',
      ],
    );
  });

  test('a new collection gets a colour no other has, then the accent', () {
    HabitCategory made(String color) =>
        HabitCategory(id: color, name: color, color: color);
    const colors = ['blue', 'orange', 'aqua', 'yellow', 'magenta', 'green'];
    const all = [...colors, 'violet', 'red'];
    expect(freeColor([], all), 'blue');
    expect(freeColor([made('blue'), made('gray')], all), 'orange');
    expect(freeColor([for (final c in all) made(c)], all), 'gray');
  });

  test('times read as minutes since midnight', () {
    expect(minuteOf('05:20'), 320);
    expect(minuteOf('23:59'), 1439);
    expect(minuteOf(null), isNull);
    expect(minuteOf('5:20'), isNull);
  });

  test('formatRoutineDuration formats endTime durations and omits null', () {
    expect(formatRoutineDuration('07:00', null), isNull);
    expect(formatRoutineDuration(null, '09:00'), isNull);
    expect(formatRoutineDuration('07:00', '07:00'), isNull);
    expect(formatRoutineDuration('13:00', '17:00'), '4 h');
    expect(formatRoutineDuration('07:00', '08:30'), '1 h 30 m');
    expect(formatRoutineDuration('22:30', '23:15'), '45 m');
    // Overnight routine wraps past midnight.
    expect(formatRoutineDuration('22:30', '01:00'), '2 h 30 m');
  });
}
