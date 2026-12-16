import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/core/scoring.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';

/// [Repository.streakStats] reads streaks from per-habit tables so picking a
/// day on Today is cheap. It must give exactly what scoring.dart `streaks`
/// gives for every habit on every day, whatever the habit's kind, schedule
/// changes, archiving or gaps.
void main() {
  test('streak tables match scoring.dart streaks on every day', () {
    final saved = clock;
    addTearDown(() => clock = saved);
    clock = () => DateTime(2026, 6, 30, 12);
    final today = todayString();
    final first = addDays(today, -200);
    final rng = Random(11);
    final db = LocalDb.inMemory();
    final habits = <Habit>[
      for (var i = 0; i < 18; i++)
        Habit(
          id: 'h$i',
          name: 'Habit $i',
          kind: HabitKind.values[i % 3],
          // Some start late, some change their days, some rest at weekends.
          startDate: addDays(first, i * 7),
          schedule: [
            Segment(addDays(first, i * 7), i.isEven ? 127 : 0x1F),
            if (i % 4 == 1) Segment(addDays(first, 90), 0x55),
          ],
          archivedOn: i % 6 == 5 ? addDays(today, -40) : null,
          weight: 1 + i % 3,
          position: i,
        ),
    ];
    db.transaction(() {
      for (final h in habits) {
        db.putHabit(h, dirty: false);
        for (var d = addDays(first, -10); d.compareTo(today) <= 0;) {
          final roll = rng.nextDouble();
          if (roll < 0.6) {
            db.putEntry(
              Entry(
                habitId: h.id,
                day: d,
                value: const [0, 40, 100, 100, 100][rng.nextInt(5)],
              ),
              dirty: false,
            );
          }
          d = addDays(d, 1);
        }
      }
    });
    final repo = Repository(db);

    void check() {
      final values = db.values();
      for (
        var day = addDays(first, -12);
        day.compareTo(today) <= 0;
        day = addDays(day, 1)
      ) {
        final fast = repo.streakStats(day);
        for (final h in repo.habits) {
          final byDay = {
            for (final e in (values[h.id] ?? const <String, int>{}).entries)
              if (e.key.compareTo(day) <= 0) e.key: e.value,
          };
          final slow = streaks(Plan(h), byDay, day);
          expect(
            (fast[h.id]!.currentStreak, fast[h.id]!.bestStreak),
            (slow.current, slow.best),
            reason: '${h.name} (${h.kind.name}) on $day',
          );
        }
      }
    }

    check();
    // A tick rebuilds only that habit's table; the rest stay right.
    repo.logEntry(habits[2], addDays(today, -30), 0);
    repo.logEntry(habits[3], addDays(today, -1), 100);
    check();
  });
}
