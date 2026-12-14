import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';

/// The repository keeps habits, routines and every logged value in memory and
/// patches its figures after a tick instead of recomputing everything. These
/// tests check the patched figures always equal a fresh computation from the
/// database, whatever happens in between (edits here, writes by sync).
void main() {
  const today = '2026-06-30';
  const start = '2026-03-01';

  Object statsOf(Map<String, HabitStats> m) => {
    for (final e in m.entries)
      e.key: (
        e.value.currentStreak,
        e.value.bestStreak,
        e.value.rate7,
        e.value.rate30,
        e.value.rate90,
        e.value.average7,
        e.value.average30,
        e.value.average90,
        e.value.totalDone,
      ),
  };

  Object scoresOf(List<ScorePoint> points) => [
    for (final p in points)
      (p.day, p.score, p.due, p.done, p.complete, p.isPerfect),
  ];

  Object dayOf(DayView v) => (
    v.day,
    v.score,
    v.done,
    v.logged,
    v.note,
    [for (final i in v.items) (i.habit.id, i.entry?.value)],
  );

  /// Everything the Today, Tiles and Stats screens read.
  Object figures(Repository r) {
    final weekStart = addDays(today, -6);
    return (
      [for (final h in r.habits) h.id],
      [for (final c in r.categories) c.id],
      statsOf(r.habitStats(today)),
      statsOf(r.habitStats(addDays(today, -10))),
      scoresOf(r.scores(weekStart, today)),
      scoresOf(r.scores(addDays(today, -40), addDays(today, -20))),
      r.perfectRunBefore(today),
      r.perfectRunBefore(addDays(today, 1)),
      r.earliestDataDay(today),
      dayOf(r.dayView(today)),
      dayOf(r.dayView(addDays(today, -3))),
    );
  }

  test('patched figures always equal a fresh computation', () {
    final rng = Random(7);
    final db = LocalDb.inMemory();
    final repo = Repository(db);
    final kinds = HabitKind.values;
    final habits = <Habit>[
      for (var i = 0; i < 6; i++)
        repo.addHabit(
          name: 'H$i',
          kind: kinds[i % kinds.length],
          weight: 1 + i % 3,
          weekdays: i.isEven ? 127 : 0x2A,
          startDate: addDays(start, i * 5),
        ),
    ];
    for (final h in habits) {
      for (var d = start; d.compareTo(today) <= 0; d = addDays(d, 1)) {
        if (rng.nextDouble() < 0.6) repo.logEntry(h, d, rng.nextInt(101));
      }
    }

    for (var step = 0; step < 400; step++) {
      // Warm every cache so the next edit takes the patching path.
      final before = figures(repo);
      expect(
        '$before',
        '${figures(Repository(db))}',
        reason: 'step $step (warm)',
      );

      final h = habits[rng.nextInt(habits.length)];
      final day = addDays(today, -rng.nextInt(130) + 5);
      final roll = rng.nextInt(20);
      if (roll < 10) {
        repo.logEntry(h, day, rng.nextInt(101));
      } else if (roll < 15) {
        repo.clearEntry(h, day);
      } else if (roll == 15) {
        repo.setDayNote(day, 'note $step');
      } else if (roll == 16) {
        // A write that doesn't go through the repository (as sync does).
        db.putEntry(
          Entry(habitId: h.id, day: day, value: 100, updatedAt: step + 1),
          dirty: false,
        );
      } else if (roll == 17) {
        final stored = db.habit(h.id)!;
        repo.saveHabit(stored.copyWith(weight: 1 + rng.nextInt(3)));
      } else if (roll == 18) {
        repo.notifyRemoteChange();
      } else {
        try {
          repo.addJournalEntry(day: day, body: 'entry $step');
        } on QuotaReached {
          // The free plan's entries a day: nothing changed.
        }
      }

      expect(
        '${figures(repo)}',
        '${figures(Repository(db))}',
        reason: 'step $step',
      );
    }
  });

  test('a tick keeps the habit and routine lists (no reminder replan)', () {
    final repo = Repository(LocalDb.inMemory());
    final h = repo.addHabit(
      name: 'Read',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: start,
    );
    final habits = repo.habits;
    final categories = repo.categories;
    repo.habitStats(today);
    repo.logEntry(h, today, 100);
    expect(identical(repo.habits, habits), isTrue);
    expect(identical(repo.categories, categories), isTrue);
    repo.saveHabit(repo.habits.single.copyWith(name: 'Read more'));
    expect(identical(repo.habits, habits), isFalse);
  });
}
