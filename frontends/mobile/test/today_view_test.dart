import 'dart:convert';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/today_habit_grid.dart' show tileHoldToDrag;
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/today_celebration.dart';
import 'package:habits/ui/today_view.dart';
import 'package:habits/ui/today_week_header.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

http.Client _mockClient() => MockClient((request) async {
  return http.Response(
    jsonEncode({
      'cursor': 1,
      'more': false,
      'database': {
        'id': '11111111-1111-4111-8111-111111111111',
        'after_restore': 'resend',
      },
      'changes': {
        'categories': [],
        'habits': [],
        'entries': [],
        'day_notes': [],
        'journal_prompts': [],
        'journal_entries': [],
      },
      'rejected': [],
    }),
    200,
    headers: {'content-type': 'application/json'},
  );
});

AppController _makeApp({HpThemeId theme = HpThemeId.light}) {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: _mockClient())
      ..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  final db = controller.repository.db;
  db.setMeta('server_url', 'https://web.habitspen.com');
  db.setMeta('user_email', 'me@example.com');
  db.setMeta('user_name', 'Sharjeel');
  controller.api.token = 'tok';
  controller.signedIn = true;
  controller.repository.onLocalChange = null;
  controller.selectTheme(theme);
  return controller;
}

Future<void> _pumpPhone(
  WidgetTester tester,
  AppController app, {
  Size size = const Size(390, 844),
  double textScale = 1.0,
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1.0;
  tester.platformDispatcher.textScaleFactorTestValue = textScale;
  addTearDown(tester.view.reset);
  addTearDown(tester.platformDispatcher.clearAllTestValues);
  addTearDown(app.sync.stop);
  await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
  await tester.pumpAndSettle();
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('Prompt 08 pure Today view helpers', () {
    test(
      'shortMonthName, monthYearLabel, and monthCalendarCells (Mon-first)',
      () {
        expect(shortMonthName('2026-12-08'), 'Dec');
        expect(shortMonthName('2026-01-01'), 'Jan');
        expect(monthYearLabel(2026, 12), 'December 2026');

        // December 2026 starts on Tuesday (weekday index 1 -> 1 leading null).
        final dec2026 = monthCalendarCells(2026, 12);
        expect(dec2026.length % 7, 0);
        expect(dec2026[0], isNull);
        expect(dec2026[1], '2026-12-01');
        expect(dec2026[31], '2026-12-31');
      },
    );

    test('earliestCalendarMonthFor covers at least 11 months back or earliest habit', () {
      final base = earliestCalendarMonthFor('2026-12-08', const []);
      expect(base, (year: 2026, month: 1)); // 11 months back = Jan 2026

      final oldHabit = Habit(
        id: 'h1',
        name: 'Old',
        kind: HabitKind.check,
        schedule: const [Segment('2024-03-15', 127)],
        startDate: '2024-03-15',
      );
      expect(earliestCalendarMonthFor('2026-12-08', [oldHabit]), (
        year: 2024,
        month: 3,
      ));
    });

    test('formatRoutineTimeRange and formatStartsIn match U8 and spec', () {
      expect(formatRoutineTimeRange('13:00', '17:00'), (
        start: '1:00',
        end: '5:00',
        startAmpm: '',
        endAmpm: 'PM',
        isAny: false,
      ));
      expect(formatRoutineTimeRange('11:00', '13:30'), (
        start: '11:00',
        end: '1:30',
        startAmpm: 'AM',
        endAmpm: 'PM',
        isAny: false,
      ));
      expect(formatRoutineTimeRange('07:00', null), (
        start: '7:00',
        end: null,
        startAmpm: 'AM',
        endAmpm: '',
        isAny: false,
      ));
      expect(formatRoutineTimeRange(null, null), (
        start: 'Any',
        end: null,
        startAmpm: '',
        endAmpm: '',
        isAny: true,
      ));
      expect(formatStartsIn(25), 'Starts in 25 min');
      expect(formatStartsIn(120), 'Starts in 2 h');
      expect(formatStartsIn(130), 'Starts in 2 h 10 min');
    });

    test('streakBeforeFromStats and liveHabitStreak match Check, Percent & Avoid rules', () {
      // Check: 5-day streak ending yesterday -> unlit 5, done -> lit 6
      expect(streakBeforeFromStats(HabitKind.check, 5, null), 5);
      expect(
        streakBeforeFromStats(
          HabitKind.check,
          6,
          const Entry(habitId: 'h', day: '2026-12-08', value: 100),
        ),
        5,
      );
      expect(liveHabitStreak(HabitKind.check, 5, value: 0, logged: false), (
        count: 5,
        lit: false,
      ));
      expect(liveHabitStreak(HabitKind.check, 5, value: 100, logged: true), (
        count: 6,
        lit: true,
      ));

      // Percent: any progress > 0 ignites +1; 0/unlogged stays unlit at before
      expect(
        streakBeforeFromStats(
          HabitKind.percent,
          7,
          const Entry(habitId: 'h', day: '2026-12-08', value: 60),
        ),
        6,
      );
      expect(liveHabitStreak(HabitKind.percent, 6, value: 0, logged: false), (
        count: 6,
        lit: false,
      ));
      expect(liveHabitStreak(HabitKind.percent, 6, value: 5, logged: true), (
        count: 7,
        lit: true,
      ));
      expect(liveHabitStreak(HabitKind.percent, 6, value: 60, logged: true), (
        count: 7,
        lit: true,
      ));
      expect(liveHabitStreak(HabitKind.percent, 6, value: 100, logged: true), (
        count: 7,
        lit: true,
      ));

      // Avoid: Clean +1 lit, Unconfirmed before unlit, Slip 0 unlit
      expect(liveHabitStreak(HabitKind.avoid, 5, value: 100, logged: true), (
        count: 6,
        lit: true,
      ));
      expect(liveHabitStreak(HabitKind.avoid, 5, value: 0, logged: false), (
        count: 5,
        lit: false,
      ));
      expect(liveHabitStreak(HabitKind.avoid, 5, value: 0, logged: true), (
        count: 0,
        lit: false,
      ));
    });
  });

  group('Prompt 08 Today widget flows', () {
    late DateTime Function() realClock;
    setUp(() {
      realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12, 30); // Tue Dec 8, 12:30
    });
    tearDown(() => clock = realClock);

    testWidgets(
      'month calendar opens, disables future days, picks past day editable (U2), and future shows preview banner',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final run = repo.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2025-10-01',
        );
        final semantics = tester.ensureSemantics();
        await _pumpPhone(tester, app);

        expect(find.text('Dec.'), findsOneWidget);
        expect(find.byKey(const ValueKey('hp-today-jump-pill')), findsNothing);
        // Header title settles at 0 vertical offset inside its AnimatedSwitcher.
        final titleRect = tester.getRect(find.text('Dec.'));
        final headerRect = tester.getRect(find.byType(TodayWeekHeader));
        expect((titleRect.top - headerRect.top).abs(), lessThan(12.0));

        // Open month calendar.
        await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-month-calendar')), findsOneWidget);
        expect(find.text('December 2026'), findsOneWidget);
        // Calendar grid settles at 0 horizontal offset so Sunday cells aren't clipped.
        final calRect = tester.getRect(
          find.byKey(const ValueKey('hp-month-calendar')),
        );
        final sunRect = tester.getRect(
          find.byKey(const ValueKey('hp-cal-day-2026-12-06')),
        );
        expect(sunRect.right, lessThanOrEqualTo(calRect.right + 0.5));

        // Step back one month to November 2026, then forward to December 2026.
        await tester.tap(find.byKey(const ValueKey('hp-cal-prev')));
        await tester.pumpAndSettle();
        expect(find.text('November 2026'), findsOneWidget);
        await tester.tap(find.byKey(const ValueKey('hp-cal-next')));
        await tester.pumpAndSettle();
        expect(find.text('December 2026'), findsOneWidget);

        // Future day Dec 15 in calendar is selectable as a view-only preview.
        expect(
          find.byKey(const ValueKey('hp-cal-day-2026-12-15')),
          findsOneWidget,
        );
        await tester.tap(find.byKey(const ValueKey('hp-cal-day-2026-12-15')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-future-banner')), findsOneWidget);

        // Next month arrow browses into future months indefinitely.
        await tester.tap(find.byKey(const ValueKey('hp-cal-next')));
        await tester.pumpAndSettle();
        expect(find.text('January 2027'), findsOneWidget);
        await tester.tap(find.byKey(const ValueKey('hp-cal-prev')));
        await tester.pumpAndSettle();
        expect(find.text('December 2026'), findsOneWidget);

        // Pick past day Dec 5 -> the calendar stays open (owner, 16 Dec
        // 2026), Dec 5 is shown, and the Today pill appears.
        await tester.tap(find.byKey(const ValueKey('hp-cal-day-2026-12-05')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-month-calendar')), findsOneWidget);
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-12-05',
        );
        expect(
          find.byKey(const ValueKey('hp-today-jump-pill')),
          findsOneWidget,
        );

        // Past day is editable (U2): ticking writes entry to 2026-12-05.
        await tester.tap(find.bySemanticsLabel('Morning run, not done').first);
        await tester.pumpAndSettle();
        expect(repo.db.entry(run.id, '2026-12-05')?.value, 100);
        expect(repo.db.entry(run.id, '2026-12-08'), isNull);

        // Jump back to Today (the calendar stays open on this month), close
        // it, then select future Thu Dec 10 on the week strip.
        await tester.tap(find.byKey(const ValueKey('hp-today-jump-pill')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-month-calendar')), findsOneWidget);
        expect(find.text('December 2026'), findsOneWidget);
        await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-10')));
        await tester.pumpAndSettle();
        expect(
          find.text('Future days are view-only previews.'),
          findsOneWidget,
        );
        await tester.tap(find.bySemanticsLabel('Morning run, not done').first);
        await tester.pumpAndSettle();
        expect(repo.db.entry(run.id, '2026-12-10'), isNull);
        semantics.dispose();
      },
    );

    testWidgets(
      'Snap Card opens in place, live-ticks habits, preserves carousel index across ticks, and offers 6.5 s Undo on noted clear',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          endTime: '08:00',
          icon: 'sunrise',
        );
        final midday = repo.addCategory(
          'Midday reset',
          color: 'aqua',
          startTime: '13:00',
          endTime: '17:00',
          icon: 'sun',
        );
        final run = repo.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [morning.id],
        );
        final water = repo.addHabit(
          name: 'Drink water',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [midday.id],
        );
        // Morning already done -> Midday reset is featured ("Starts in 30 min") & centred.
        repo.logEntry(run, '2026-12-08', 100, note: 'River 5k');
        await _pumpPhone(tester, app);

        final middayCard = find.byKey(ValueKey('hp-routine-card-${midday.id}'));
        expect(find.text('Midday reset'), findsOneWidget);
        expect(find.text('Starts in 30 min'), findsOneWidget);
        expect(find.text('4 h'), findsOneWidget);
        expect(
          find.descendant(of: middayCard, matching: find.text('0 of 1 habit')),
          findsOneWidget,
        );
        expect(
          find.descendant(of: middayCard, matching: find.text('Tap to open')),
          findsOneWidget,
        );

        // Open Midday reset Snap Card and tick Drink water inside it.
        await tester.tap(
          find.byKey(ValueKey('hp-routine-header-${midday.id}')),
        );
        await tester.pumpAndSettle();
        expect(
          find.byKey(ValueKey('hp-routine-open-${midday.id}')),
          findsOneWidget,
        );
        await tester.tap(
          find.byKey(ValueKey('hp-routine-row-${midday.id}-${water.id}')),
        );
        await tester.pumpAndSettle();
        expect(repo.db.entry(water.id, '2026-12-08')?.value, 100);
        // Page stayed on Midday reset (still showing Done & open body!).
        expect(
          find.byKey(ValueKey('hp-routine-open-${midday.id}')),
          findsOneWidget,
        );
        expect(
          find.descendant(of: middayCard, matching: find.text('Done')),
          findsOneWidget,
        );

        // Un-ticking noted Morning run on the main grid triggers 6.5 s Undo toast.
        // Dismiss any 100% celebration toast before tapping the lower tile.
        ScaffoldMessenger.of(
          tester.element(find.byKey(ValueKey('hp-check-${run.id}'))),
        ).hideCurrentSnackBar();
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(ValueKey('hp-check-${run.id}')));
        await tester.pumpAndSettle();
        expect(repo.db.entry(run.id, '2026-12-08')?.deleted, isTrue);
        expect(find.text('Cleared Morning run and its note'), findsOneWidget);
        await tester.tap(find.text('Undo'));
        await tester.pumpAndSettle();
        final restored = repo.db.entry(run.id, '2026-12-08')!;
        expect(restored.value, 100);
        expect(restored.note, 'River 5k');
      },
    );

    testWidgets(
      'Check, Avoid (Clean/Slip/re-tap), Percent (5% snap & 0% clear), and streaks work end to end',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final sugar = repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-05',
        );
        final read = repo.addHabit(
          name: 'Read 20 pages',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-05',
        );
        for (var d = 5; d <= 7; d++) {
          repo.logEntry(sugar, '2026-12-0$d', 100);
          repo.logEntry(read, '2026-12-0$d', 100);
        }
        final semantics = tester.ensureSemantics();
        await _pumpPhone(tester, app);

        // Half tile on 390 dp phone has content width <= 150 dp -> Avoid hides text labels.
        expect(find.text('Clean'), findsNothing);
        expect(find.text('Slip'), findsNothing);

        // Tap Clean -> value 100, streak rolls 3 -> 4
        await tester.tap(find.bySemanticsLabel('No sugar, stayed clean').first);
        await tester.pumpAndSettle();
        expect(repo.db.entry(sugar.id, '2026-12-08')?.value, 100);
        expect(
          find.descendant(
            of: find.byKey(ValueKey('hp-streak-${sugar.id}')),
            matching: find.text('4'),
          ),
          findsOneWidget,
        );

        // Tap Slip -> value 0, streak drops to 0
        await tester.tap(find.bySemanticsLabel('No sugar, slipped').first);
        await tester.pumpAndSettle();
        expect(repo.db.entry(sugar.id, '2026-12-08')?.value, 0);
        expect(
          find.descendant(
            of: find.byKey(ValueKey('hp-streak-${sugar.id}')),
            matching: find.text('0'),
          ),
          findsOneWidget,
        );

        // Re-tap Slip -> clears entry, streak restores to 3 unlit
        await tester.tap(find.bySemanticsLabel('No sugar, slipped').first);
        await tester.pumpAndSettle();
        final clearedAvoid = repo.db.entry(sugar.id, '2026-12-08');
        expect(clearedAvoid == null || clearedAvoid.deleted, isTrue);

        // Percent bar: tap near right edge -> 100%, streak lights to 4
        final bar = find.byKey(ValueKey('hp-percent-bar-${read.id}'));
        final rect = tester.getRect(bar);
        await tester.tapAt(Offset(rect.right - 2, rect.center.dy));
        await tester.pumpAndSettle();
        expect(repo.db.entry(read.id, '2026-12-08')?.value, 100);

        // Tap near left edge -> 0% clears entry keeping 3-day streak intact
        // Re-measure rect because 100% moved the tile into the Completed section.
        final updatedRect = tester.getRect(bar);
        await tester.tapAt(Offset(updatedRect.left + 1, updatedRect.center.dy));
        await tester.pumpAndSettle();
        final clearedPct = repo.db.entry(read.id, '2026-12-08');
        expect(clearedPct == null || clearedPct.deleted, isTrue);
        expect(repo.habitStats('2026-12-08')[read.id]!.currentStreak, 3);
        semantics.dispose();
      },
    );

    testWidgets(
      'Create FAB menu has ONLY Routine and Habit (U1, no Task), and Write about today opens composer',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        repo.ensureMainJournal();
        repo.addJournalEntry(day: '2026-12-08', body: 'Entry 1');
        repo.addJournalEntry(day: '2026-12-08', body: 'Entry 2');
        await _pumpPhone(tester, app);

        // Compact journal pill shows live entry count, with no Archive pill on Today.
        expect(find.text('Write about today · 2'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-today-archive-btn')),
          findsNothing,
        );

        // Tap FAB -> opens Create menu with Routine & Habit ONLY (no Task).
        await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-create-menu')), findsOneWidget);
        expect(find.text('Routine'), findsOneWidget);
        expect(find.text('Habits for a time of day'), findsOneWidget);
        expect(find.text('Habit'), findsOneWidget);
        expect(find.text('Something to do or avoid'), findsOneWidget);
        expect(find.text('Task'), findsNothing);

        // Tapping scrim closes menu cleanly.
        await tester.tapAt(const Offset(40, 80));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-create-menu')), findsNothing);
      },
    );

    testWidgets(
      'Edit layout resizes and drag-reorders habits cleanly with persistence',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final a = repo.addHabit(
          name: 'Alpha',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        final b = repo.addHabit(
          name: 'Bravo',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        await _pumpPhone(tester, app);

        await tester.tap(find.text('Edit layout'));
        await tester.pumpAndSettle();
        expect(find.text('Hold a tile and drag to move it.'), findsNothing);

        // Resize Alpha compact -> wide
        await tester.tap(find.byKey(ValueKey('hp-resize-${a.id}')));
        await tester.pumpAndSettle();
        expect(repo.db.habit(a.id)!.tileSize, 'wide');

        // Resize Alpha back to compact and drag Alpha onto Bravo to swap order
        await tester.tap(find.byKey(ValueKey('hp-resize-${a.id}')));
        await tester.pumpAndSettle();
        expect(repo.db.habit(a.id)!.tileSize, 'compact');

        final aFinder = find.byKey(ValueKey('hp-tile-${a.id}'));
        final bFinder = find.byKey(ValueKey('hp-tile-${b.id}'));
        // A quick swipe on a tile no longer moves it (hold to drag).
        await tester.drag(
          aFinder,
          tester.getCenter(bFinder) - tester.getCenter(aFinder),
        );
        await tester.pumpAndSettle();
        expect(repo.habits.map((h) => h.name).toList(), ['Alpha', 'Bravo']);

        // Hold for the hold time, then drag Alpha onto Bravo.
        final delta = tester.getCenter(bFinder) - tester.getCenter(aFinder);
        final gesture = await tester.startGesture(tester.getCenter(aFinder));
        await tester.pump(tileHoldToDrag + const Duration(milliseconds: 50));
        await gesture.moveBy(delta / 2);
        await tester.pump();
        await gesture.moveBy(delta / 2);
        await tester.pump();
        await gesture.up();
        await tester.pumpAndSettle();
        expect(repo.habits.map((h) => h.name).toList(), ['Bravo', 'Alpha']);
      },
    );

    testWidgets(
      'all 4 themes render Today cleanly and 360x640 at 2.0x text has zero overflow across every state',
      (tester) async {
        for (final theme in HpThemeId.values) {
          final app = _makeApp(theme: theme);
          final repo = app.repository;
          final morning = repo.addCategory(
            'Morning routine',
            color: 'orange',
            startTime: '07:00',
            endTime: '08:30',
            icon: 'sunrise',
          );
          repo.addCategory(
            'Midday reset',
            color: 'aqua',
            startTime: '13:00',
            endTime: '17:00',
            icon: 'sun',
          );
          repo.addHabit(
            name: 'Morning run',
            kind: HabitKind.check,
            weight: 3,
            weekdays: 127,
            startDate: '2026-12-01',
            tileSize: 'wide',
            color: 'orange',
            categoryIds: [morning.id],
          );
          repo.addHabit(
            name: 'No sugar',
            kind: HabitKind.avoid,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            color: 'green',
          );
          repo.addHabit(
            name: 'Read 20 pages',
            kind: HabitKind.percent,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            color: 'blue',
          );

          final errors = <String>[];
          final prevOnError = FlutterError.onError;
          FlutterError.onError = (details) {
            errors.add(details.toString());
          };
          try {
            await _pumpPhone(
              tester,
              app,
              size: const Size(360, 640),
              textScale: 2.0,
            );
            // Open & close month calendar at 2.0x
            await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
            await tester.pumpAndSettle();
            await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
            await tester.pumpAndSettle();
            // Open Snap Card at 2.0x
            await tester.tap(
              find.byKey(ValueKey('hp-routine-header-${morning.id}')),
            );
            await tester.pumpAndSettle();
            // Open Create menu at 2.0x
            await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
            await tester.pumpAndSettle();
            await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
            await tester.pumpAndSettle();
          } finally {
            FlutterError.onError = prevOnError;
          }
          expect(errors, isEmpty, reason: 'Theme ${theme.name}: $errors');
        }
      },
    );

    testWidgets(
      'HpScoreRingCelebration stays calm when Celebrations OFF or Reduce Motion ON',
      (tester) async {
        final app = _makeApp();
        app.setReduceMotion(true);
        final run = app.repository.addHabit(
          name: 'Run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        await _pumpPhone(tester, app);

        await tester.tap(find.byKey(ValueKey('hp-check-${run.id}')));
        await tester.pumpAndSettle();
        // Resting celebration key stays 0 (no live burst under Reduce Motion).
        expect(find.byType(HpScoreRingCelebration), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-celebration-art-0')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsNothing,
        );
        expect(find.textContaining('100% today'), findsNothing);
      },
    );
  });
}
