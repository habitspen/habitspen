import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';

/// Times what one tick on the Today screen costs on a busy account: 64 habits
/// with two years of history. It prints the median so runs can be compared
/// (before/after numbers are in the work log), and fails only when a change
/// makes a tick an order of magnitude slower than it is now.
void main() {
  const today = '2026-06-30';
  const habitCount = 64;
  const historyDays = 730;

  test('ticking a habit stays cheap on a busy account', () {
    final rng = Random(1);
    final db = LocalDb.inMemory();
    final first = addDays(today, -historyDays);
    final habits = <Habit>[
      for (var i = 0; i < habitCount; i++)
        Habit(
          id: 'h$i',
          name: 'Habit $i',
          kind: HabitKind.values[i % HabitKind.values.length],
          schedule: [Segment(first, i.isEven ? 127 : 0x3E)],
          startDate: first,
          weight: 1 + i % 3,
          position: i,
        ),
    ];
    db.transaction(() {
      for (final h in habits) {
        db.putHabit(h, dirty: false);
        for (var d = first; d.compareTo(today) < 0; d = addDays(d, 1)) {
          if (rng.nextDouble() < 0.7) {
            db.putEntry(
              Entry(habitId: h.id, day: d, value: rng.nextBool() ? 100 : 0),
              dirty: false,
            );
          }
        }
      }
    });
    final repo = Repository(db);
    final weekStart = addDays(today, -6);

    // What the Today screen reads on every rebuild.
    void todayScreen() {
      repo.habits;
      repo.categories;
      repo.dayView(today);
      repo.habitStats(today);
      repo.scores(weekStart, today);
      repo.perfectRunBefore(today);
      repo.earliestDataDay(today);
    }

    todayScreen();
    final times = <int>[];
    for (var i = 0; i < 31; i++) {
      final h = habits[i % habitCount];
      final watch = Stopwatch()..start();
      repo.logEntry(h, today, i.isEven ? 100 : 0);
      todayScreen();
      times.add(watch.elapsedMicroseconds);
    }
    times.sort();
    final medianMs = times[times.length ~/ 2] / 1000;
    // ignore: avoid_print
    print(
      'PERF tick+Today recompute median: ${medianMs.toStringAsFixed(2)} ms '
      '($habitCount habits x $historyDays days)',
    );
    expect(medianMs, lessThan(25));
  });
}
