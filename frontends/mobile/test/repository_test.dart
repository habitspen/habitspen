import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/stats_view.dart';

const mon = '2026-03-02', tue = '2026-03-03';

void main() {
  late Repository repo;
  var localChanges = 0;

  setUp(() {
    repo = Repository(LocalDb.inMemory())..onLocalChange = () => localChanges++;
    localChanges = 0;
  });

  Habit add(
    String name,
    HabitKind kind, {
    int weight = 2,
    int weekdays = 127,
  }) => repo.addHabit(
    name: name,
    kind: kind,
    weight: weight,
    weekdays: weekdays,
    startDate: mon,
  );

  test('day view scores by importance and counts what is logged', () {
    final read = add('Read', HabitKind.check, weight: 3);
    final study = add('Study', HabitKind.percent, weight: 1);
    add('No sugar', HabitKind.avoid);

    expect(repo.dayView(mon).score, 0.0);
    repo.logEntry(read, mon, 100);
    repo.logEntry(study, mon, 70, note: 'two chapters');

    final day = repo.dayView(mon);
    expect((day.score, day.due, day.done, day.logged), (61.7, 3, 2, 2));
    expect(day.items[1].entry!.note, 'two chapters');
  });

  test('every change is queued for upload and announced', () {
    final read = add('Read', HabitKind.check);
    repo.logEntry(read, mon, 100);
    repo.setDayNote(mon, 'Good day');
    expect(repo.pendingChanges, 3);
    expect(localChanges, 3);
  });

  test('editing the value keeps the note, clearing removes the entry', () {
    final study = add('Study', HabitKind.percent);
    repo.logEntry(study, mon, 40, note: 'tired');
    repo.logEntry(study, mon, 80);
    expect(repo.dayView(mon).items.single.entry!.note, 'tired');

    repo.clearEntry(study, mon);
    expect(repo.dayView(mon).items.single.entry, isNull);
    repo.logEntry(study, mon, 10);
    expect(repo.dayView(mon).items.single.entry!.note, '');
  });

  test('check and avoid values are stored as 0 or 100', () {
    final read = add('Read', HabitKind.check);
    repo.logEntry(read, mon, 60);
    expect(repo.dayView(mon).items.single.entry!.value, 0);
  });

  test('each edit gets a newer timestamp than the one before', () {
    final read = add('Read', HabitKind.check);
    repo.saveHabit(read.copyWith(name: 'Read more'));
    repo.saveHabit(repo.habits.single.copyWith(name: 'Read even more'));
    expect(repo.habits.single.updatedAt, greaterThan(read.updatedAt + 1));
  });

  test('archiving keeps history, deleting removes it', () {
    final read = add('Read', HabitKind.check);
    repo.logEntry(read, mon, 100);
    repo.archiveHabit(read, tue);
    expect(repo.dayView(mon).score, 100.0);
    expect(repo.dayView(tue).due, 0);

    repo.restoreHabit(repo.habits.single);
    expect(repo.dayView(tue).due, 1);

    repo.deleteHabit(repo.habits.single);
    expect(repo.habits, isEmpty);
    expect(repo.dayView(mon).score, isNull);
  });

  test('groupDigits writes limits the way the server does', () {
    expect(groupDigits(0), '0');
    expect(groupDigits(512), '512');
    expect(groupDigits(1024), '1,024');
    expect(groupDigits(50000), '50,000');
    expect(groupDigits(2000000), '2,000,000');
  });

  test(
    'the account limits: 1,024 habits (archived ones too), 128 routines',
    () {
      for (var i = 0; i < maxHabits; i++) {
        final habit = add('Habit $i', HabitKind.check);
        if (i < 600) repo.archiveHabit(habit, tue);
      }
      expect(
        () => add('One more', HabitKind.check),
        throwsA(
          isA<QuotaReached>().having(
            (e) => e.message,
            'message',
            'You can have up to 1,024 habits, archived ones included. '
                'Delete a habit to add a new one.',
          ),
        ),
      );
      repo.deleteHabit(repo.habits.first);
      expect(add('One more', HabitKind.check).name, 'One more');

      for (var i = 0; i < maxCategories; i++) {
        repo.addCategory('Category $i');
      }
      expect(
        () => repo.addCategory('One more'),
        throwsA(
          isA<QuotaReached>().having(
            (e) => e.message,
            'message',
            'You can have up to 128 routines. '
                'Delete a routine to add a new one.',
          ),
        ),
      );
    },
  );

  test('a collection keeps its colour, start time, days, sound and vibration, and syncs them', () {
    final fajr = repo.addCategory(
      'Fajr',
      color: 'aqua',
      startTime: '05:20',
      weekdays: 31,
      sound: 'sunrise',
      vibration: 'heartbeat',
    );
    final anytime = repo.addCategory('Anytime');
    expect(
      (
        anytime.color,
        anytime.startTime,
        anytime.weekdays,
        anytime.sound,
        anytime.vibration,
      ),
      ('gray', null, 127, 'chime', 'pulse'),
    );
    expect(
      (
        repo.categories.first.startTime,
        repo.categories.first.weekdays,
        repo.categories.first.sound,
        repo.categories.first.vibration,
      ),
      ('05:20', 31, 'sunrise', 'heartbeat'),
    );

    final run = add('Run', HabitKind.check);
    final water = add('Water', HabitKind.check);
    repo.updateCategory(
      fajr,
      name: ' Fajr prayers ',
      color: 'green',
      startTime: '05:35',
      weekdays: 63,
      sound: 'marimba',
      vibration: 'rapid',
      habitIds: [run.id],
    );
    final saved = repo.db.category(fajr.id)!;
    expect(
      (
        saved.name,
        saved.color,
        saved.startTime,
        saved.weekdays,
        saved.sound,
        saved.vibration,
      ),
      ('Fajr prayers', 'green', '05:35', 63, 'marimba', 'rapid'),
    );
    expect(repo.db.habit(run.id)!.categoryIds, [fajr.id]);
    expect(repo.db.habit(water.id)!.categoryIds, isEmpty);

    final upload = repo.db.dirtyRows().toJson()['categories'] as List;
    expect(
      upload.map((row) => (row as Map)['start_time']),
      containsAll(['05:35', null]),
    );
    expect(
      upload.map((row) => (row as Map)['sound']),
      containsAll(['marimba', 'chime']),
    );

    // Cleared, and sent as an explicit null (the server's "no time").
    repo.updateCategory(
      saved,
      name: saved.name,
      color: 'green',
      startTime: null,
      weekdays: 0,
      sound: 'silent',
      vibration: 'long_wave',
    );
    final cleared = repo.db.category(fajr.id)!;
    expect(
      (cleared.startTime, cleared.weekdays, cleared.sound, cleared.vibration),
      (null, 0, 'silent', 'long_wave'),
    );
    expect(cleared.toJson(), containsPair('start_time', null));
    expect(cleared.toJson(), containsPair('weekdays', 0));
    expect(cleared.toJson(), containsPair('sound', 'silent'));
    expect(cleared.toJson(), containsPair('vibration', 'long_wave'));

    // A server before migration 0013 omits the reminder fields: defaults cleanly.
    final old = HabitCategory.fromJson({
      'id': 'c1',
      'name': 'Isha',
      'updated_at': 1,
    });
    expect(
      (old.startTime, old.weekdays, old.sound, old.vibration),
      (null, 127, 'chime', 'pulse'),
    );
  });

  test('deleting a category keeps its habits', () {
    final category = repo.addCategory('Morning');
    final read = repo.addHabit(
      name: 'Read',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: mon,
      categoryId: category.id,
    );
    repo.deleteCategory(category);
    expect(repo.categories, isEmpty);
    expect(repo.habits.single.id, read.id);
    expect(repo.habits.single.categoryId, isNull);
  });

  test('reordering stores the new order', () {
    final a = add('a', HabitKind.check);
    final b = add('b', HabitKind.check);
    final c = add('c', HabitKind.check);
    repo.reorderHabits([c, a, b]);
    expect(repo.habits.map((h) => h.name), ['c', 'a', 'b']);
  });

  test('scores and streaks over a range', () {
    final read = add('Read', HabitKind.check);
    final study = add('Study', HabitKind.percent);
    repo.logEntry(read, mon, 100);
    repo.logEntry(study, mon, 60);
    final points = repo.scores(mon, tue);
    expect(points.map((p) => p.score), [80.0, 0.0]);
    expect(points.first.done, 2); // streak success includes partial %
    expect(points.first.complete, 1); // complete requires >= 100
    final stats = repo.habitStats(tue);
    expect(stats[read.id]!.currentStreak, 1);
    expect(stats[read.id]!.totalDone, 1);
    expect(stats[study.id]!.totalDone, 1);
  });

  test(
    'setTileSize, multi-routine deleteCategory, and withPrimaryCategory',
    () {
      final r1 = repo.addCategory('Morning');
      final r2 = repo.addCategory('Evening');
      final r3 = repo.addCategory('Night');
      final habit = repo.addHabit(
        name: 'Water',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: mon,
        icon: 'water',
        tileSize: 'compact',
        categoryIds: [r1.id, r2.id],
      );
      repo.setTileSize(habit, 'wide');
      expect(repo.db.habit(habit.id)!.tileSize, 'wide');

      // Old single-routine picker preserves extra routines and icon.
      final unchanged = repo.db.habit(habit.id)!.withPrimaryCategory(r1.id);
      expect(unchanged.categoryIds, [r1.id, r2.id]);
      expect(unchanged.icon, 'water');
      final moved = unchanged.withPrimaryCategory(r3.id);
      expect(moved.categoryId, r3.id);
      expect(moved.categoryIds, [r3.id, r2.id]);
      final cleared = moved.withPrimaryCategory(null);
      expect(cleared.categoryId, r2.id);
      expect(cleared.categoryIds, [r2.id]);

      // Deleting a routine removes only that routine from multi-routine habits.
      repo.saveHabit(
        repo.db.habit(habit.id)!.copyWith(categoryIds: [r1.id, r2.id]),
      );
      repo.deleteCategory(r1);
      final afterDelete = repo.db.habit(habit.id)!;
      expect(afterDelete.categoryId, r2.id);
      expect(afterDelete.categoryIds, [r2.id]);
    },
  );

  test(
    'perfectRunBefore counts exact 100% days and skips nothing-due days',
    () {
      // Mon (2026-03-02) = weekday 0, Tue = 1, Wed = 2, Thu = 3.
      // Due Mon, Tue, Thu (skip Wed: bit 2 off -> 127 ^ 4 = 123).
      final read = add('Read', HabitKind.check, weekdays: 123);
      repo.logEntry(read, '2026-03-02', 100);
      repo.logEntry(read, '2026-03-03', 100);
      // 2026-03-04 has nothing due -> skipped!
      repo.logEntry(read, '2026-03-05', 100);
      expect(repo.perfectRunBefore('2026-03-06'), 3);
      // Breaking 2026-03-03 leaves only 2026-03-05.
      repo.clearEntry(read, '2026-03-03');
      expect(repo.perfectRunBefore('2026-03-06'), 1);
    },
  );

  test('new ids are well-formed UUIDs', () {
    final pattern = RegExp(
      r'^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$',
    );
    for (var i = 0; i < 50; i++) {
      expect(pattern.hasMatch(newId()), isTrue);
    }
  });

  test('addHabit and addCategory clamp position to <= 100000', () {
    final seedCat = HabitCategory(
      id: newId(),
      name: 'Legacy routine',
      position: 100000,
      updatedAt: 1,
    );
    repo.db.putCategory(seedCat, dirty: false);
    final addedCat = repo.addCategory('Next routine');
    expect(addedCat.position, lessThanOrEqualTo(100000));

    final seedHabit = Habit(
      id: newId(),
      name: 'Legacy habit',
      kind: HabitKind.check,
      schedule: [Segment(mon, 127)],
      startDate: mon,
      position: 100000,
      updatedAt: 1,
    );
    repo.db.putHabit(seedHabit, dirty: false);
    final addedHabit = add('Next habit', HabitKind.check);
    expect(addedHabit.position, lessThanOrEqualTo(100000));
  });

  test('hpClampEditorName preserves surrogate pairs and counts Unicode code points', () {
    bool hasUnpairedSurrogate(String s) {
      final units = s.codeUnits;
      for (var i = 0; i < units.length; i++) {
        final u = units[i];
        if (u >= 0xD800 && u <= 0xDBFF) {
          if (i + 1 >= units.length ||
              units[i + 1] < 0xDC00 ||
              units[i + 1] > 0xDFFF) {
            return true;
          }
          i++;
        } else if (u >= 0xDC00 && u <= 0xDFFF) {
          return true;
        }
      }
      return false;
    }

    // 59 ASCII + 1 supplementary-plane emoji = 60 code points (61 UTF-16 units).
    final exact60 = '${'a' * 59}🏃';
    final clampedExact = hpClampEditorName(exact60, '', 60, 100);
    expect(clampedExact, exact60);
    expect(hasUnpairedSurrogate(clampedExact), isFalse);
    expect(utf8.decode(utf8.encode(clampedExact)), clampedExact);

    // 61 code points: truncating at 60 keeps the emoji whole.
    final over60 = '${'a' * 59}🏃b';
    final clampedOver = hpClampEditorName(over60, '', 60, 100);
    expect(clampedOver, exact60);
    expect(hasUnpairedSurrogate(clampedOver), isFalse);
    expect(utf8.decode(utf8.encode(clampedOver)), clampedOver);

    // Emoji straddling softMax boundary (index 59 -> 60): drops emoji cleanly without lone surrogate.
    final straddle = '${'a' * 59}🏃';
    final clamped59 = hpClampEditorName(straddle, '', 59, 100);
    expect(clamped59, 'a' * 59);
    expect(hasUnpairedSurrogate(clamped59), isFalse);
    expect(utf8.decode(utf8.encode(clamped59)), clamped59);
  });

  test('reorderHabits numbers every habit 0, 1, 2, persists it and queues it for sync (Prompt 08)', () {
    final db = LocalDb.inMemory();
    final repo = Repository(db);
    Habit make(String name) => repo.addHabit(
      name: name,
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: '2026-11-01',
    );
    final a = make('Alpha');
    final b = make('Bravo');
    final c = make('Charlie');
    repo.reorderHabits([c, a, b].map((h) => repo.db.habit(h.id)!).toList());

    final reloaded = Repository(db);
    expect(
      [for (final h in reloaded.habits) (h.id, h.position)],
      [(c.id, 0), (a.id, 1), (b.id, 2)],
    );
    // Moved habits carry a newer edit time: sync sends their new position.
    expect(db.habit(c.id)!.updatedAt, greaterThan(c.updatedAt));
    expect(db.habit(a.id)!.updatedAt, greaterThan(a.updatedAt));
  });

  test('clearEntry hands back the cleared value and note, for Undo (Prompt 08, D3)', () {
    final repo = Repository(LocalDb.inMemory());
    final read = repo.addHabit(
      name: 'Read',
      kind: HabitKind.percent,
      weight: 2,
      weekdays: 127,
      startDate: '2026-11-01',
    );
    repo.logEntry(read, '2026-11-18', 60, note: 'Chapter 3');
    final cleared = repo.clearEntry(read, '2026-11-18')!;
    expect((cleared.value, cleared.note), (60, 'Chapter 3'));
    expect(repo.dayView('2026-11-18').logged, 0);
    expect(repo.clearEntry(read, '2026-11-18'), isNull);

    repo.logEntry(read, '2026-11-18', cleared.value, note: cleared.note);
    final back = repo.entriesFor(read.id)['2026-11-18']!;
    expect((back.value, back.note), (60, 'Chapter 3'));
  });

  test('Prompt 09: percent average30 is 10 (not 100), 0% vs 10% shades differ, avgRounded has no float drift, and caches invalidate on revision change', () {
    final repo = Repository(LocalDb.inMemory());
    const today = '2026-11-20';
    final read = repo.addHabit(
      name: 'Read pages',
      kind: HabitKind.percent,
      weight: 2,
      weekdays: 127,
      startDate: '2026-11-10',
    );
    for (var i = 0; i < 10; i++) {
      repo.logEntry(read, addDays('2026-11-10', i), 10);
    }
    final stats = repo.habitStats(today)[read.id]!;
    expect(stats.average30, 10.0);
    expect(stats.average7, 10.0);
    expect(stats.average90, 10.0);
    expect(stats.rate30, 100.0);
    expect(stats.totalDone, 10);

    // 0% missed vs 10% logged resolve to different calendar shades
    expect(HpColors.shadeLevel(0), 0);
    expect(HpColors.shadeLevel(10), 1);
    expect(HpColors.shadeOf(0), isNot(HpColors.shadeOf(10)));

    // Exact integer half-up rounding in avgRounded
    expect(avgRounded([10.1, 10.2, 11.2]), 11);

    // earliestDataDay clamps to actual earliest habit start
    expect(repo.earliestDataDay(today), '2026-11-10');

    // Memoized scores / perfectRunBefore cache identity & invalidation on revision change
    final revBefore = repo.revision;
    final scores1 = repo.scores('2026-11-10', today);
    final scores2 = repo.scores('2026-11-10', today);
    expect(identical(scores1, scores2), isTrue);
    expect(repo.perfectRunBefore(today), 0);

    repo.logEntry(read, '2026-11-19', 100);
    expect(repo.revision, greaterThan(revBefore));
    final scores3 = repo.scores('2026-11-10', today);
    expect(identical(scores1, scores3), isFalse);
    expect(repo.perfectRunBefore(today), 1);
  });

  test('Prompt 11: perfectRunBefore caps history at maxHistoryDays (3660)', () {
    expect(Repository.maxHistoryDays, 3660);
    final repo = Repository(LocalDb.inMemory());
    const today = '2026-11-26';
    final habit = repo.addHabit(
      name: 'Walk',
      kind: HabitKind.check,
      weight: 1,
      weekdays: 127,
      startDate: '2010-01-01',
    );
    final floor = addDays(today, -Repository.maxHistoryDays);
    for (
      var d = addDays(floor, -5);
      d.compareTo(addDays(today, -1)) <= 0;
      d = addDays(d, 1)
    ) {
      repo.db.putEntry(
        Entry(habitId: habit.id, day: d, value: 100),
        dirty: false,
      );
    }
    expect(repo.perfectRunBefore(today), Repository.maxHistoryDays);
  });

  group('local ceilings & journals', () {
    test('every ceiling enforces exact limit and +1 with QuotaReached', () {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);
      final today = todayString();

      final r = Repository(LocalDb.inMemory());

      // Active habits: 256 succeed, 257th fails
      for (var i = 0; i < maxActiveHabits; i++) {
        r.addHabit(
          name: 'H$i',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
      }
      expect(
        () => r.addHabit(
          name: 'Over',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        ),
        throwsA(isA<QuotaReached>()),
      );

      // Routines: 64 succeed, 65th fails
      for (var i = 0; i < maxCategories; i++) {
        r.addCategory('R$i');
      }
      expect(
        () => r.addCategory('Over'),
        throwsA(isA<QuotaReached>()),
      );

      // Journals: seed main journal, add up to the limit in all, one more fails
      r.db.putJournal(
        const Journal(
          id: 'j-main',
          name: 'Journal',
          isMain: true,
          updatedAt: 1,
        ),
        dirty: false,
        known: true,
      );
      for (var i = 1; i < maxJournals; i++) {
        r.addJournal('J$i');
      }
      expect(
        () => r.addJournal('Over'),
        throwsA(isA<QuotaReached>()),
      );

      // Journal entries per day: 32 succeed, 33rd fails
      for (var i = 0; i < maxJournalEntriesPerDay; i++) {
        r.addJournalEntry(day: today, body: 'Entry $i');
      }
      expect(
        () => r.addJournalEntry(day: today, body: 'Over'),
        throwsA(isA<QuotaReached>()),
      );
    });

    test('restoreHabit at ceiling is refused; moving entry to full day is refused; same-day journal move allowed', () {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);
      final today = todayString();
      final yesterday = addDays(today, -1);

      final r = Repository(LocalDb.inMemory());

      // Seed maxActiveHabits active + 1 archived habit -> restoreHabit must fail
      for (var i = 0; i < maxActiveHabits; i++) {
        r.addHabit(
          name: 'H$i',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
      }
      r.db.putHabit(
        Habit(
          id: 'arch-1',
          name: 'Archived',
          kind: HabitKind.check,
          schedule: [Segment(today, 127)],
          startDate: today,
          archivedOn: today,
          updatedAt: 1,
        ),
        dirty: false,
      );
      expect(
        () => r.restoreHabit(r.db.habit('arch-1')!),
        throwsA(isA<QuotaReached>()),
      );

      // Fill today's journal entries, 1 on yesterday, and 2 journals
      r.db.putJournal(
        const Journal(id: 'j1', name: 'Journal', isMain: true, updatedAt: 1),
        dirty: false,
      );
      r.db.putJournal(
        const Journal(id: 'j2', name: 'Work', isMain: false, updatedAt: 1),
        dirty: false,
      );
      for (var i = 0; i < maxJournalEntriesPerDay; i++) {
        r.addJournalEntry(day: today, body: 'Today $i', journalId: 'j1');
      }
      final yesterdayEntry = r.addJournalEntry(
        day: yesterday,
        body: 'Yesterday',
        journalId: 'j1',
      );
      // Moving yesterday's entry into full today is refused
      expect(
        () => r.updateJournalEntry(yesterdayEntry, day: today),
        throwsA(isA<QuotaReached>()),
      );
      // Moving an entry on full today to another journal on the SAME day succeeds!
      final todayEntry = r.journalEntriesOn(today).first;
      final moved = r.updateJournalEntry(todayEntry, journalId: 'j2');
      expect(moved.journalId, 'j2');
    });

    test('main journal cannot be deleted; deleting secondary journal blanks its entries', () {
      final r = Repository(LocalDb.inMemory());
      r.db.putJournal(
        const Journal(
          id: 'j-main',
          name: 'Journal',
          isMain: true,
          updatedAt: 1,
        ),
        dirty: false,
      );
      final work = r.addJournal('Work', color: 'blue');
      final e1 = r.addJournalEntry(
        day: '2026-12-08',
        body: 'Secret work note',
        journalId: work.id,
      );

      expect(() => r.deleteJournal(r.mainJournal!), throwsArgumentError);
      r.deleteJournal(work);
      expect(r.journals.map((j) => j.id), ['j-main']);
      final deletedEntry = r.db.journalEntry(e1.id)!;
      expect(deletedEntry.deleted, isTrue);
      expect(deletedEntry.body, '');
    });
  });
}
