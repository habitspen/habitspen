/// A busy guest's phone for the walk-through: 24 habits of every kind in 6
/// routines, a year of ticks, ~250 journal entries with moods, tags and
/// markdown, and a few day notes. `--dart-define=HP_SAMPLE=heavy` fills it
/// like the `heavy` test account instead (40 active + 10 archived habits in
/// 12 routines, 540 days, ~420 entries). Written straight into [LocalDb] in one
/// transaction (a second or two on a phone), the way
/// `test/perf_budget_test.dart` builds its account.
library;

import 'dart:math';

import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/local_db.dart';

const _size = String.fromEnvironment('HP_SAMPLE', defaultValue: 'year');
const _heavy = _size == 'heavy';

const sampleHabitCount = _heavy ? 40 : 24;
const sampleArchivedCount = _heavy ? 10 : 0;
const sampleRoutineCount = _heavy ? 12 : 6;
const sampleHistoryDays = _heavy ? 540 : 365;
const sampleJournalEntries = _heavy ? 420 : 250;

/// Names of check habits that are still open today, so the walk-through can
/// tick them (the last one makes today a perfect day).
const sampleOpenToday = ['Stretch', 'Floss'];

void fillSampleGuest(LocalDb db, {int seed = 7}) {
  final rng = Random(seed);
  final today = todayString();
  final first = addDays(today, -sampleHistoryDays);
  final now = DateTime.now().millisecondsSinceEpoch;

  const routineSpecs = [
    ('Morning', 'orange', '06:30', '08:00', 'sunrise'),
    ('Work start', 'blue', '09:00', '10:00', 'sun'),
    ('Midday reset', 'aqua', '13:00', '14:00', 'sun'),
    ('Workout', 'green', '17:30', '18:30', 'sun'),
    ('Evening', 'violet', '20:00', '21:00', 'moon'),
    ('Wind down', 'magenta', '22:00', '23:00', 'moon'),
    ('Lunch', 'yellow', '12:00', '12:45', 'sun'),
    ('Study', 'blue', '15:00', '16:00', 'book'),
    ('Commute', 'gray', '08:15', '08:45', 'sun'),
    ('Weekend', 'green', null, null, 'sun'),
    ('Family time', 'red', '19:00', '19:45', 'moon'),
    ('Before bed', 'violet', '23:00', '23:30', 'moon'),
  ];
  final routines = [
    for (var i = 0; i < sampleRoutineCount; i++)
      HabitCategory(
        id: newId(),
        name: routineSpecs[i].$1,
        color: routineSpecs[i].$2,
        startTime: routineSpecs[i].$3,
        endTime: routineSpecs[i].$4,
        icon: routineSpecs[i].$5,
        position: i,
        updatedAt: now,
      ),
  ];

  const habitSpecs = [
    ('Morning run', HabitKind.check, 'orange', 'run', 'wide'),
    ('Drink water', HabitKind.percent, 'aqua', 'water', 'compact'),
    ('Meditate', HabitKind.check, 'violet', 'calm', 'compact'),
    ('Read 20 pages', HabitKind.percent, 'blue', 'book', 'compact'),
    ('No sugar', HabitKind.avoid, 'green', 'shield', 'compact'),
    ('No phone after 11', HabitKind.avoid, 'magenta', 'phone', 'wide'),
    ('Journal', HabitKind.check, 'yellow', 'pen', 'compact'),
    ('Stretch', HabitKind.check, 'green', 'calm', 'compact'),
    ('Vitamins', HabitKind.check, 'orange', 'water', 'compact'),
    ('Deep work 2h', HabitKind.percent, 'blue', 'book', 'wide'),
    ('Inbox zero', HabitKind.check, 'gray', 'pen', 'compact'),
    ('Walk 8k steps', HabitKind.percent, 'green', 'run', 'compact'),
    ('No snacking', HabitKind.avoid, 'red', 'shield', 'compact'),
    ('Gym', HabitKind.check, 'red', 'run', 'wide'),
    ('Cook dinner', HabitKind.check, 'yellow', 'sun', 'compact'),
    ('Language lesson', HabitKind.check, 'violet', 'book', 'compact'),
    ('Practise guitar', HabitKind.percent, 'magenta', 'calm', 'compact'),
    ('Tidy 10 minutes', HabitKind.check, 'aqua', 'sun', 'compact'),
    ('Plan tomorrow', HabitKind.check, 'blue', 'pen', 'compact'),
    ('No screens in bed', HabitKind.avoid, 'violet', 'moon', 'compact'),
    ('Floss', HabitKind.check, 'aqua', 'calm', 'compact'),
    ('Call family', HabitKind.check, 'orange', 'phone', 'compact'),
    ('Gratitude', HabitKind.check, 'yellow', 'pen', 'compact'),
    ('Sleep by 11', HabitKind.check, 'violet', 'moon', 'wide'),
  ];
  // The heavy size reuses the list with a number after the name.
  (String, HabitKind, String, String, String) spec(int i) {
    final base = habitSpecs[i % habitSpecs.length];
    if (i < habitSpecs.length) return base;
    return (
      '${base.$1} ${i ~/ habitSpecs.length + 1}',
      base.$2,
      base.$3,
      base.$4,
      base.$5,
    );
  }

  final total = sampleHabitCount + sampleArchivedCount;
  final habits = [
    for (var i = 0; i < total; i++)
      Habit(
        id: newId(),
        name: spec(i).$1,
        kind: spec(i).$2,
        color: spec(i).$3,
        icon: spec(i).$4,
        tileSize: spec(i).$5,
        archivedOn: i >= sampleHabitCount ? addDays(today, -30) : null,
        weight: 1 + i % 3,
        // A few habits rest at the weekend.
        schedule: [Segment(first, i % 7 == 3 ? 0x1F : everyDay)],
        startDate: first,
        categoryIds: [routines[i % routines.length].id],
        description: i.isEven ? '' : 'A small step every day.',
        position: i,
        updatedAt: now,
      ),
  ];

  const moods = JournalMood.values;
  const bodies = [
    '**Good run** by the river. Legs felt fresh.\n- 5 km easy\n- Stretched after #fitness',
    'Slow start, but the *morning routine* carried me. #morning',
    'Long day at work. Deep work block went well; inbox can wait. #work',
    'Cooked something new tonight. Felt calm and tidy. #home',
    'Slept badly. Kept it simple and did the essentials only. #sleep',
    'Called mum. Short walk in the evening, then reading. #family #reading',
    '1. Plan tomorrow\n2. Lay out gym clothes\n3. Phone away by 11 #evening',
    'Guitar practice is getting easier. Chords switch faster now. #music',
  ];
  const titles = ['', 'River run', 'Reset', '', 'Small wins', '', 'Notes'];

  final mainJournal = Journal(
    id: newId(),
    name: 'Journal',
    color: 'orange',
    isMain: true,
    updatedAt: now,
  );

  db.transaction(() {
    for (final r in routines) {
      db.putCategory(r, dirty: true);
    }
    for (final h in habits) {
      db.putHabit(h, dirty: true);
    }
    for (var ago = sampleHistoryDays; ago >= 1; ago--) {
      final d = addDays(today, -ago);
      final steadiness = 0.55 + 0.4 * (1 - ago / sampleHistoryDays);
      for (final h in habits) {
        if (h.archivedOn != null && d.compareTo(h.archivedOn!) > 0) continue;
        if (rng.nextDouble() > steadiness) {
          if (h.kind == HabitKind.avoid && rng.nextBool()) {
            db.putEntry(Entry(habitId: h.id, day: d, value: 0), dirty: true);
          }
          continue;
        }
        final value = h.kind == HabitKind.percent
            ? const [40, 60, 80, 100, 100][rng.nextInt(5)]
            : 100;
        db.putEntry(Entry(habitId: h.id, day: d, value: value), dirty: true);
      }
    }
    // Today: everything done but two check habits, so ticking both in the
    // walk-through reaches a perfect day.
    for (final h in habits) {
      if (h.archived || sampleOpenToday.contains(h.name)) continue;
      db.putEntry(Entry(habitId: h.id, day: today, value: 100), dirty: true);
    }

    db.putJournal(mainJournal, dirty: true);
    var entries = 0;
    for (
      var ago = 0;
      ago < sampleHistoryDays && entries < sampleJournalEntries;
      ago++
    ) {
      if (ago > 0 && rng.nextDouble() < 0.32) continue;
      final day = addDays(today, -ago);
      final count = rng.nextDouble() < 0.15 ? 2 : 1;
      for (var k = 0; k < count; k++) {
        final at = parseDay(
          day,
        ).add(Duration(hours: 7 + rng.nextInt(14), minutes: rng.nextInt(60)));
        final mood = rng.nextDouble() < 0.85
            ? moods[rng.nextInt(moods.length)]
            : null;
        db.putJournalEntry(
          JournalEntry(
            id: newId(),
            day: day,
            entryAt: at.millisecondsSinceEpoch,
            title: titles[rng.nextInt(titles.length)],
            body: bodies[rng.nextInt(bodies.length)],
            journalId: mainJournal.id,
            mood: mood,
            habitId: rng.nextDouble() < 0.3
                ? habits[rng.nextInt(habits.length)].id
                : null,
            updatedAt: now,
          ),
          dirty: true,
        );
        entries++;
      }
    }
    for (final ago in const [1, 4, 9, 30]) {
      db.putDayNote(
        DayNote(
          day: addDays(today, -ago),
          note: 'Busy day, kept the streak going.',
          updatedAt: now,
        ),
        dirty: true,
      );
    }
  });
}
