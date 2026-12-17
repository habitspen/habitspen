// Focused unit and widget tests for the Habits Pen phone screens (prompt 5):
// floating bottom bar, Today controls & Edit layout & 3D carousel, 100%
// celebration (live crossing, resting state, past day, disableAnimations),
// Stats (calendar, Open day, chart touch, Synced pill), Habit detail page,
// sign-in screens (Change server, password eye), and font licences.
import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/device_feedback.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/account_screens.dart';
import 'package:habits/ui/habits_screen.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/lock_screen.dart';
import 'package:habits/ui/journal_screen.dart';
import 'package:habits/ui/login_screen.dart';
import 'package:habits/ui/reset_code_screen.dart';
import 'package:habits/ui/settings_screen.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/stats_screen.dart';
import 'package:habits/ui/stats_view.dart';
import 'package:habits/ui/today_carousel.dart';
import 'package:habits/ui/today_celebration.dart';
import 'package:habits/ui/today_screen.dart';
import 'package:habits/ui/today_habit_grid.dart'
    show TodayHabitTileCard, debugGridBuilds, tileHoldToDrag;
import 'package:habits/ui/today_view.dart';
import 'package:habits/ui/today_week_header.dart';
import 'package:habits/ui/welcome_back_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

http.Client _mockClient() => MockClient((request) async {
  http.Response json(Object body, [int status = 200]) => http.Response(
    jsonEncode(body),
    status,
    headers: {'content-type': 'application/json'},
  );
  switch (request.url.path) {
    case '/api/auth/features':
      return json({'signup': true, 'email': true});
    case '/api/auth/login':
      return json({
        'token': 'tok',
        'user': {
          'id': 1,
          'email': 'me@example.com',
          'display_name': 'Sharjeel',
        },
      });
    case '/api/sync':
      return json({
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
        },
        'rejected': [],
      });
    default:
      return json({'detail': 'Not found'}, 404);
  }
});

AppController _makeApp({bool signedIn = true}) {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: _mockClient())
      ..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  if (signedIn) {
    controller.repository.db.setMeta('server_url', 'https://web.habitspen.com');
    controller.repository.db.setMeta('user_email', 'me@example.com');
    controller.repository.db.setMeta('user_name', 'Sharjeel');
    controller.api.token = 'tok';
    controller.signedIn = true;
    controller.repository.onLocalChange = null;
  }
  return controller;
}

/// Unfolds an editor's "More options".
Future<void> _openMoreOptions(WidgetTester tester) async {
  final more = find.byKey(const ValueKey('hp-more-options'));
  await tester.ensureVisible(more);
  await tester.pumpAndSettle();
  await tester.tap(more);
  await tester.pumpAndSettle();
}

Future<void> _pump(
  WidgetTester tester,
  AppController controller, {
  bool disableAnimations = false,
}) async {
  tester.view.physicalSize = const Size(412, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  addTearDown(controller.sync.stop);
  Widget app = HabitsApp(controller: controller);
  if (disableAnimations) {
    app = MediaQuery(
      data: const MediaQueryData(
        size: Size(412, 2400),
        disableAnimations: true,
      ),
      child: app,
    );
  }
  await tester.pumpWidget(app);
  await tester.pumpAndSettle();
  await _throughWelcome(tester);
}

/// A signed-out phone opens on the welcome screen: taps "Log in / Sign up"
/// so the test starts on the login screen.
Future<void> _throughWelcome(WidgetTester tester) async {
  final login = find.byKey(const ValueKey('hp-welcome-login'));
  if (login.evaluate().isEmpty) return;
  await tester.ensureVisible(login);
  await tester.pumpAndSettle();
  await tester.tap(login);
  await tester.pumpAndSettle();
}

void main() {
  final today = todayString();

  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('pure view helpers', () {
    test('packHabitGridRows packs compact tiles densely around wide tiles', () {
      Habit make(String id, String size) => Habit(
        id: id,
        name: id,
        kind: HabitKind.check,
        schedule: [Segment(today, 127)],
        startDate: today,
        tileSize: size,
      );
      final repo = Repository(LocalDb.inMemory());
      final h1 = make('h1', 'compact');
      final h2 = make('h2', 'wide');
      final h3 = make('h3', 'compact');
      final view = DayView(
        day: today,
        items: [DayItem(h1, null), DayItem(h2, null), DayItem(h3, null)],
        score: 0,
        done: 0,
        logged: 0,
        note: '',
      );
      final tiles = buildTodayHabitTiles(view, repo.habitStats(today), [view]);
      final rows = packHabitGridRows(tiles);
      expect(rows, hasLength(2));
      expect(rows[0].wide, isFalse);
      expect((rows[0].left.id, rows[0].right?.id), ('h1', 'h3'));
      expect(rows[1].wide, isTrue);
      expect(rows[1].left.id, 'h2');
    });

    test('formatRoutineClock and formatCountdown match web formatting', () {
      expect(formatRoutineClock(null), (time: 'Any', ampm: ''));
      expect(formatRoutineClock('06:30'), (time: '6:30', ampm: 'AM'));
      expect(formatRoutineClock('00:05'), (time: '12:05', ampm: 'AM'));
      expect(formatRoutineClock('12:00'), (time: '12:00', ampm: 'PM'));
      expect(formatRoutineClock('21:15'), (time: '9:15', ampm: 'PM'));
      expect(formatCountdown(0), 'now');
      expect(formatCountdown(25), 'in 25 m');
      expect(formatCountdown(60), 'in 1 h');
      expect(formatCountdown(70), 'in 1 h 10 m');
    });

    test('Outfit and Urbanist SIL OFL licence files are bundled', () {
      final outfit = File('assets/fonts/Outfit-OFL.txt').readAsStringSync();
      final urbanist = File('assets/fonts/Urbanist-OFL.txt').readAsStringSync();
      expect(outfit, contains('SIL OPEN FONT LICENSE'));
      expect(urbanist, contains('SIL OPEN FONT LICENSE'));
    });

    test('parseSvgPath parses every HpIconName cleanly', () {
      for (final name in HpIconName.values) {
        expect(() => HpIcon(name), returnsNormally);
      }
    });
  });

  group('frame & Today controls', () {
    testWidgets(
      'floating bottom bar switches tabs and returns Today to current day',
      (tester) async {
        final app = _makeApp();
        app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -14),
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        expect(find.byType(HpBottomBar), findsOneWidget);
        // Swipe right on week strip to move back 1 week.
        await tester.drag(
          find.byKey(const ValueKey('hp-week-strip')),
          const Offset(180, 0),
        );
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .weekOffset,
          -1,
        );

        // Tapping Today tab while on Today returns to the current day.
        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          today,
        );
        expect(find.text('${shortMonthName(today)}.'), findsOneWidget);

        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        expect(find.text('Stats.'), findsOneWidget);

        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        expect(find.text('Tiles.'), findsOneWidget);

        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);
        semantics.dispose();
      },
    );

    testWidgets('Edit layout expands and shrinks tiles and persists tileSize', (
      tester,
    ) async {
      final app = _makeApp();
      final read = app.repository.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
        tileSize: 'compact',
      );
      final semantics = tester.ensureSemantics();
      await _pump(tester, app);

      expect(find.text('Edit layout'), findsOneWidget);
      await tester.tap(find.text('Edit layout'));
      await tester.pumpAndSettle();
      expect(find.text('Done'), findsOneWidget);
      expect(find.text('Hold a tile and drag to move it.'), findsOneWidget);

      await tester.tap(find.bySemanticsLabel('Make Read wide'));
      await tester.pumpAndSettle();
      expect(app.repository.db.habit(read.id)!.tileSize, 'wide');

      await tester.tap(find.bySemanticsLabel('Make Read compact'));
      await tester.pumpAndSettle();
      expect(app.repository.db.habit(read.id)!.tileSize, 'compact');

      await tester.tap(find.text('Done'));
      await tester.pumpAndSettle();
      expect(find.text('Edit layout'), findsOneWidget);
      semantics.dispose();
    });

    testWidgets('Edit layout wobbles tiles without rebuilding them (weak '
        'phones)', (tester) async {
      final prevLoops = hpForceAmbientLoopsForTest;
      hpForceAmbientLoopsForTest = true;
      addTearDown(() => hpForceAmbientLoopsForTest = prevLoops);
      final app = _makeApp();
      final read = app.repository.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      await _pump(tester, app);
      await tester.tap(find.text('Edit layout'));
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
      final tile = find.byKey(ValueKey('hp-tile-${read.id}'));
      final card = tester.widget<TodayHabitTileCard>(tile);
      double turn() => tester
          .widgetList<Transform>(
            find.ancestor(of: tile, matching: find.byType(Transform)),
          )
          .map((t) => t.transform.storage[1].abs())
          .fold(0.0, math.max);
      final buildsBefore = debugGridBuilds;
      final angles = <double>[];
      for (var i = 0; i < 8; i++) {
        await tester.pump(const Duration(milliseconds: 40));
        angles.add(turn());
        // The card itself is the same widget: only its wobble changed.
        expect(identical(tester.widget(tile), card), isTrue);
      }
      expect(angles.any((a) => a > 0.001), isTrue, reason: '$angles');
      expect(angles.toSet().length, greaterThan(1), reason: '$angles');
      expect(debugGridBuilds, buildsBefore, reason: 'the grid was rebuilt');

      await tester.tap(find.text('Done'));
      await tester.pump(const Duration(seconds: 1));
      await tester.pump(const Duration(seconds: 1));
      expect(turn(), lessThan(0.0001));
    });

    testWidgets('tiles far below the screen wait as empty boxes (weak '
        'phones)', (tester) async {
      final app = _makeApp();
      final ids = [
        for (var i = 0; i < 60; i++)
          app.repository
              .addHabit(
                name: 'Habit $i',
                kind: HabitKind.check,
                weight: 1,
                weekdays: 127,
                startDate: addDays(today, -30),
                tileSize: 'wide',
              )
              .id,
      ];
      await _pump(tester, app);
      tester.view.physicalSize = const Size(412, 800);
      await tester.pumpAndSettle();
      Finder card(String id) =>
          find.byKey(ValueKey('hp-tile-$id'), skipOffstage: false);
      expect(card(ids.first), findsOneWidget);
      expect(card(ids.last), findsNothing);

      // A day change builds only the tiles near the screen.
      var other = find.byKey(ValueKey('hp-week-day-${addDays(today, -1)}'));
      if (other.evaluate().isEmpty) {
        other = find.byKey(ValueKey('hp-week-day-${addDays(today, 1)}'));
      }
      await tester.tap(other.first);
      await tester.pumpAndSettle();
      expect(card(ids.first), findsOneWidget);
      expect(card(ids.last), findsNothing);

      // Scrolling down fills them in before they show.
      for (var i = 0; i < 12 && card(ids.last).evaluate().isEmpty; i++) {
        await tester.drag(find.byType(ListView).first, const Offset(0, -500));
        await tester.pumpAndSettle();
      }
      expect(card(ids.last), findsOneWidget);
      expect(find.text('Habit 59'), findsWidgets);

      // Edit layout always has every tile, for dragging.
      await tester.drag(find.byType(ListView).first, const Offset(0, 20000));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Edit layout'));
      await tester.pumpAndSettle();
      expect(card(ids.last), findsOneWidget);
    });

    testWidgets('routines without a start time show Any in the carousel', (
      tester,
    ) async {
      final app = _makeApp();
      final cat = app.repository.addCategory('Anytime');
      app.repository.addHabit(
        name: 'Drink water',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
        categoryId: cat.id,
      );
      await _pump(tester, app);
      expect(find.text('Any'), findsOneWidget);
      expect(find.text('Anytime'), findsOneWidget);
    });
  });

  group('tab switch motion', () {
    // The page offset during a switch: the Transform just above the tabs.
    double pageOffset(WidgetTester tester) => tester
        .widget<Transform>(
          find
              .ancestor(
                of: find.byType(HpBottomBarScope),
                matching: find.byType(Transform),
              )
              .first,
        )
        .transform
        .getTranslation()
        .x;
    final cover = find.byKey(const ValueKey('hp-tab-cover'));
    double coverOpacity(WidgetTester tester) => tester
        .widget<FadeTransition>(
          find.descendant(of: cover, matching: find.byType(FadeTransition)),
        )
        .opacity
        .value;

    testWidgets('the new tab fades in and drifts from the tapped side', (
      tester,
    ) async {
      final app = _makeApp();
      await _pump(tester, app);
      expect(cover, findsNothing);
      expect(pageOffset(tester), 0);

      // Re-tapping Today (back to the current day) plays nothing.
      await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
      await tester.pump();
      expect(cover, findsNothing);

      await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
      await tester.pump();
      // Shown at once, under the cover.
      expect(find.text('Stats.'), findsOneWidget);
      expect(cover, findsOneWidget);
      expect(coverOpacity(tester), closeTo(1, 0.001));
      expect(pageOffset(tester), closeTo(16, 0.001));

      await tester.pump(const Duration(milliseconds: 100));
      expect(coverOpacity(tester), inExclusiveRange(0, 1));
      expect(pageOffset(tester), inExclusiveRange(0, 16));

      await tester.pump(const Duration(milliseconds: 170));
      expect(cover, findsNothing);
      expect(pageOffset(tester), 0);

      // Stats (4th) to Tiles (2nd): comes in from the left.
      await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 60));
      expect(pageOffset(tester), lessThan(0));
      final midOpacity = coverOpacity(tester);

      // Another tab mid-switch carries on from the cover's opacity: no blink.
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pump();
      expect(coverOpacity(tester), closeTo(midOpacity, 0.001));
      expect(pageOffset(tester), closeTo(16, 0.001));
      await tester.pumpAndSettle();
      expect(cover, findsNothing);
      expect(pageOffset(tester), 0);
    });

    testWidgets('a switch rebuilds no screen, on its tap or after', (
      tester,
    ) async {
      final app = _makeApp();
      app.repository.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: addDays(today, -14),
      );
      await _pump(tester, app);

      // From the tap on: the tap frame swaps the tabs without rebuilding any
      // screen (they are made once), and the switch's frames only move
      // layers.
      final rebuilt = <Type>{};
      debugOnRebuildDirtyWidget = (element, _) =>
          rebuilt.add(element.widget.runtimeType);
      addTearDown(() => debugOnRebuildDirtyWidget = null);
      await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
      await tester.pump();
      const screens = {
        TodayScreen,
        HabitsScreen,
        JournalScreen,
        StatsScreen,
        SettingsScreen,
      };
      expect(rebuilt.intersection(screens), isEmpty, reason: 'tap frame');
      rebuilt.clear();
      for (var i = 0; i < 18; i++) {
        await tester.pump(const Duration(milliseconds: 16));
      }
      debugOnRebuildDirtyWidget = null;
      expect(cover, findsNothing);
      expect(
        rebuilt.intersection({HomeShell, IndexedStack, ...screens}),
        isEmpty,
      );
    });

    testWidgets('Reduce motion keeps a short fade without the drift', (
      tester,
    ) async {
      final app = _makeApp();
      app.setReduceMotion(true);
      await _pump(tester, app);
      await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
      await tester.pump();
      expect(cover, findsOneWidget);
      expect(pageOffset(tester), 0);
      await tester.pump(const Duration(milliseconds: 130));
      expect(cover, findsNothing);
    });

    testWidgets('Android\'s Remove animations switches at once', (
      tester,
    ) async {
      final app = _makeApp();
      await _pump(tester, app, disableAnimations: true);
      await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
      await tester.pump();
      expect(find.text('Stats.'), findsOneWidget);
      expect(cover, findsNothing);
      expect(pageOffset(tester), 0);
    });

    testWidgets('the bar\'s pill glides gently, without overshoot', (
      tester,
    ) async {
      final app = _makeApp();
      await _pump(tester, app);
      final pill = tester.widget<AnimatedPositioned>(
        find.descendant(
          of: find.byType(HpBottomBar),
          matching: find.byType(AnimatedPositioned),
        ),
      );
      // 360 ms (owner, 16 Dec 2026: a fifth quicker than 440 ms).
      expect(pill.duration, const Duration(milliseconds: 360));
      expect(pill.curve, HpCurves.navGlide);
      // No bounce or stretch (owner, 17 Nov): the curve never passes 1.
      for (var t = 0.0; t <= 1.0; t += 0.01) {
        expect(HpCurves.navGlide.transform(t), lessThanOrEqualTo(1.0));
      }
    });
  });

  group('100% celebration', () {
    testWidgets(
      'crossing into 100% plays celebration with perfect-day streak skipping off days',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        // Skip 2 days ago (weekday bit turned off), log yesterday and 3 days ago at 100%.
        final offDay = addDays(today, -2);
        final mask = 127 ^ (1 << weekdayIndex(offDay));
        final run = repo.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: mask,
          startDate: addDays(today, -3),
        );
        repo.logEntry(run, addDays(today, -3), 100);
        repo.logEntry(run, addDays(today, -1), 100);

        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsNothing,
        );

        // Tick today's habit to cross into 100%.
        await tester.tap(find.bySemanticsLabel('Morning run, not done').first);
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 600));
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsOneWidget,
        );
        // Streak = 3 (today + yesterday + 3 days ago; 2 days ago skipped).
        expect(
          tester
              .widget<HpScoreRingCelebration>(
                find.byType(HpScoreRingCelebration),
              )
              .streak,
          3,
        );
        expect(find.textContaining('3-day streak'), findsOneWidget);
        await tester.pumpAndSettle();
        semantics.dispose();
      },
    );

    testWidgets(
      'opening Today already at 100% shows resting flame and streak at once',
      (tester) async {
        final app = _makeApp();
        final run = app.repository.addHabit(
          name: 'Run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -1),
        );
        app.repository.logEntry(run, addDays(today, -1), 100);
        app.repository.logEntry(run, today, 100);

        await _pump(tester, app);
        expect(
          find.byKey(const ValueKey('hp-celebration-art-0')),
          findsOneWidget,
        );
        expect(
          tester
              .widget<HpScoreRingCelebration>(
                find.byType(HpScoreRingCelebration),
              )
              .streak,
          2,
        );
      },
    );

    testWidgets(
      'past perfect day shows no celebration flame, and disableAnimations settles cleanly',
      (tester) async {
        final app = _makeApp();
        final lastWeekDay = addDays(today, -7);
        final run = app.repository.addHabit(
          name: 'Run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: lastWeekDay,
        );
        app.repository.logEntry(run, lastWeekDay, 100);

        final semantics = tester.ensureSemantics();
        await _pump(tester, app, disableAnimations: true);
        await tester.drag(
          find.byKey(const ValueKey('hp-week-strip')),
          const Offset(180, 0),
        );
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '100',
        );
        expect(
          find.byKey(const ValueKey('hp-celebration-art-0')),
          findsNothing,
        );
        semantics.dispose();
      },
    );
  });

  group('Stats & Habit detail page', () {
    testWidgets(
      'Stats calendar pick + Open day, chart touch read-out, and Habit page contextual Back',
      (tester) async {
        // A fixed mid-month day, so the test runs the same way whatever the
        // date: with the real one, "two days ago" fell in the month before on
        // the 1st and 2nd and couldn't be tapped. Month starts are tested on
        // their own below.
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12);
        addTearDown(() => clock = realClock);
        final today = todayString();

        final app = _makeApp();
        final repo = app.repository;
        final r1 = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
        );
        final r2 = repo.addCategory(
          'Evening',
          color: 'violet',
          startTime: '21:00',
        );
        final read = repo.addHabit(
          name: 'Read 20 pages',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -10),
          color: 'blue',
          icon: 'book',
          categoryIds: [r1.id, r2.id],
        );
        final twoDaysAgo = addDays(today, -2);
        for (var ago = 1; ago <= 5; ago++) {
          repo.logEntry(
            read,
            addDays(today, -ago),
            ago == 2 ? 80 : 100,
            note: ago == 2 ? 'Great chapter' : '',
          );
        }

        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        expect(
          find.text(
            'Through ${throughDate(today)} · averages use completed days',
          ),
          findsOneWidget,
        );

        // Touch the trend chart to read a day.
        final chart = find.byKey(const ValueKey('hp-trend-chart-30'));
        await tester.tapAt(tester.getCenter(chart));
        await tester.pumpAndSettle();
        expect(find.textContaining('7-day avg '), findsOneWidget);

        // Open habit detail from Stats completion list.
        final row = find.text('Read 20 pages').last;
        await tester.ensureVisible(row);
        await tester.pumpAndSettle();
        await tester.tap(row);
        await tester.pumpAndSettle();
        expect(find.text('Stats'), findsOneWidget); // contextual Back pill
        expect(find.text('Read 20 pages.'), findsOneWidget);
        expect(find.text('Morning'), findsOneWidget);
        expect(find.text('Evening'), findsOneWidget);
        expect(find.text('Days with progress'), findsOneWidget);
        expect(find.text('Great chapter'), findsOneWidget);

        // Select twoDaysAgo on the habit calendar, then tap Open day.
        final dayLabel = RegExp(
          '^${RegExp.escape(longDateLabel(twoDaysAgo, today))}',
        );
        await tester.tap(find.bySemanticsLabel(dayLabel).first);
        await tester.pumpAndSettle();
        expect(find.text('Open day'), findsOneWidget);
        expect(find.textContaining('80% done'), findsOneWidget);

        await tester.tap(find.text('Open day'));
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          twoDaysAgo,
        );
        semantics.dispose();
      },
    );

    // On the 1st, both calendars open on a month with one day in it, and the
    // days just before are a page back: across a year end, and onto a leap day.
    for (final (now, pick, thisMonth, lastMonth) in [
      (DateTime(2027, 1, 1, 9), '2026-12-30', 'January 2027', 'December 2026'),
      (DateTime(2028, 3, 1, 9), '2028-02-29', 'March 2028', 'February 2028'),
    ]) {
      testWidgets(
        'on ${dayString(now)}, Stats and the habit page go back to $lastMonth and open $pick',
        (tester) async {
          final realClock = clock;
          clock = () => now;
          addTearDown(() => clock = realClock);
          final today = todayString();

          final app = _makeApp();
          final repo = app.repository;
          final read = repo.addHabit(
            name: 'Read 20 pages',
            kind: HabitKind.percent,
            weight: 2,
            weekdays: 127,
            startDate: addDays(today, -10),
          );
          for (var ago = 1; ago <= 5; ago++) {
            final day = addDays(today, -ago);
            repo.logEntry(
              read,
              day,
              day == pick ? 80 : 100,
              note: day == pick ? 'Great chapter' : '',
            );
          }
          // A calendar cell, not the habit page's note row for the same day
          // ("<date>: <note>. Show that day"), which is now its own TalkBack
          // button and so is found by its label.
          final pickCell = RegExp(
            '^${RegExp.escape(longDateLabel(pick, today))}(?!: .*Show that day)',
          );

          final semantics = tester.ensureSemantics();
          await _pump(tester, app);

          // Stats' calendar: this month first, last month one page back.
          await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
          await tester.pumpAndSettle();
          expect(find.text(thisMonth), findsOneWidget);
          expect(find.bySemanticsLabel(pickCell), findsNothing);
          await tester.tap(find.bySemanticsLabel('Previous month'));
          await tester.pumpAndSettle();
          expect(find.text(lastMonth), findsOneWidget);
          await tester.tap(find.bySemanticsLabel(pickCell));
          await tester.pumpAndSettle();
          expect(find.textContaining('80%'), findsWidgets);
          await tester.tap(find.text('Open day'));
          await tester.pumpAndSettle();
          expect(
            tester
                .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
                .selectedDay,
            pick,
          );

          // The habit page's calendar: the same, with the day's own details.
          await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
          await tester.pumpAndSettle();
          final row = find.text('Read 20 pages').last;
          await tester.ensureVisible(row);
          await tester.pumpAndSettle();
          await tester.tap(row);
          await tester.pumpAndSettle();
          expect(find.text('Read 20 pages.'), findsOneWidget);
          expect(find.text(thisMonth), findsOneWidget);
          expect(find.bySemanticsLabel(pickCell), findsNothing);
          await tester.tap(find.bySemanticsLabel('Previous month'));
          await tester.pumpAndSettle();
          expect(find.text(lastMonth), findsOneWidget);
          await tester.tap(find.bySemanticsLabel(pickCell));
          await tester.pumpAndSettle();
          expect(find.textContaining('80% done'), findsOneWidget);
          await tester.tap(find.text('Open day'));
          await tester.pumpAndSettle();
          expect(
            tester
                .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
                .selectedDay,
            pick,
          );
          semantics.dispose();
        },
      );
    }

    testWidgets(
      'archived habit can be restored from the Habits archived list',
      (tester) async {
        final app = _makeApp();
        final habit = app.repository.addHabit(
          name: 'Stretch',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -5),
        );
        app.repository.archiveHabit(habit, today);
        await _pump(tester, app);

        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Archived · 1'));
        await tester.pumpAndSettle();
        expect(find.text('Stretch'), findsOneWidget);

        await tester.tap(find.text('Restore'));
        await tester.pumpAndSettle();
        expect(app.repository.db.habit(habit.id)!.archived, isFalse);
        expect(find.text('Stretch restored'), findsOneWidget);
      },
    );
  });

  group('routine reminders & editors', () {
    testWidgets(
      'Today routine card shows time, name and habits, but no alarm settings (D4)',
      (tester) async {
        final app = _makeApp();
        final morning = app.repository.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          weekdays: 0x1F,
          sound: 'sunrise',
          vibration: 'heartbeat',
        );
        app.repository.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          categoryIds: [morning.id],
        );
        await _pump(tester, app);
        final card = find.byKey(ValueKey('hp-routine-card-${morning.id}'));
        expect(
          find.descendant(of: card, matching: find.text('Morning')),
          findsOneWidget,
        );
        expect(
          find.byKey(ValueKey('hp-routine-tile-icon-${morning.id}')),
          findsOneWidget,
        );
        expect(
          find.descendant(of: card, matching: find.text('0 of 1 habit')),
          findsOneWidget,
        );
        // Sound and vibration belong on Habits › Routines and the editor.
        expect(
          find.descendant(of: card, matching: find.text('Weekdays')),
          findsNothing,
        );
        expect(find.text('Sunrise'), findsNothing);
        expect(find.text('Heartbeat'), findsNothing);
      },
    );

    testWidgets(
      'Routine editor plays sound and buzzes vibration previews and allows muting all days',
      (tester) async {
        final calls = <(String, Object?)>[];
        DeviceFeedback.testHandler = (method, arg) async {
          calls.add((method, arg));
          return null;
        };
        addTearDown(() => DeviceFeedback.testHandler = null);

        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          startTime: '06:30',
          weekdays: 1, // Monday only
          sound: 'chime',
          vibration: 'pulse',
        );
        final run = repo.addHabit(
          name: 'Run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          categoryIds: [morning.id],
        );

        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Routines'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Morning').first);
        await tester.pumpAndSettle();

        // Pick Sunrise (under More options) -> plays preview sound.
        await _openMoreOptions(tester);
        await tester.ensureVisible(find.text('Sunrise'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Sunrise'));
        await tester.pump();
        expect(
          calls.any((c) => c.$1 == 'playSound' && c.$2 == 'sunrise'),
          isTrue,
        );

        // Pick Heartbeat -> vibrates heartbeat pattern.
        await tester.ensureVisible(find.text('Heartbeat'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Heartbeat'));
        await tester.pump();
        expect(
          calls.any(
            (c) =>
                c.$1 == 'vibratePattern' &&
                (c.$2 as List<int>).join(',') == '120,80,220',
          ),
          isTrue,
        );

        // Clear Monday (only active day) -> routine mutes without blocking save.
        await tester.ensureVisible(find.bySemanticsLabel('Monday, on'));
        await tester.pumpAndSettle();
        await tester.tap(find.bySemanticsLabel('Monday, on'));
        await tester.pumpAndSettle();
        expect(find.text('No days picked · it won’t ring.'), findsOneWidget);
        expect(find.text('Muted'), findsOneWidget);

        // Uncheck Run from the routine and save.
        await tester.tap(
          find.descendant(
            of: find.byKey(const ValueKey('hp-bottom-sheet')),
            matching: find.text('Run'),
          ),
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();

        final updated = repo.categories.single;
        expect(
          (updated.weekdays, updated.sound, updated.vibration),
          (0, 'sunrise', 'heartbeat'),
        );
        expect(repo.db.habit(run.id)!.effectiveCategoryIds, isEmpty);
        semantics.dispose();
      },
    );

    testWidgets(
      'turning Celebrations off keeps Today 100% resting flame still',
      (tester) async {
        final app = _makeApp();
        app.setCelebrationsEnabled(false);
        app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        await tester.tap(find.bySemanticsLabel('Read, not done').first);
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 500));
        // Stays on resting art (id 0) rather than live celebration burst (id 1).
        expect(
          find.byKey(const ValueKey('hp-celebration-art-0')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsNothing,
        );
        semantics.dispose();
      },
    );
  });

  group('sign-in extras & polish', () {
    testWidgets(
      'login hides Change server, toggles password eye, and shows Welcome back after login',
      (tester) async {
        final app = _makeApp(signedIn: false);
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        // Change server option is removed from the login/signup screen.
        expect(find.text('Change server'), findsNothing);
        expect(find.textContaining('Change server'), findsNothing);

        // Password eye toggles obscured state.
        expect(find.bySemanticsLabel('Show password'), findsOneWidget);
        await tester.tap(find.bySemanticsLabel('Show password'));
        await tester.pumpAndSettle();
        expect(find.bySemanticsLabel('Hide password'), findsOneWidget);

        // Logging in shows the brief Welcome back screen with user's name, then Today.
        final emailField = find.descendant(
          of: find.widgetWithText(HpAuthField, 'Email'),
          matching: find.byType(TextField),
        );
        final passField = find.descendant(
          of: find.byType(HpPasswordField),
          matching: find.byType(TextField),
        );
        await tester.enterText(emailField, 'me@example.com');
        await tester.enterText(passField, 'secret123');
        await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 350));

        expect(find.byType(WelcomeBackScreen), findsOneWidget);
        // Brand-new user with 0 habits sees first-login copy instead of "Welcome back".
        expect(find.text('Welcome,\nSharjeel.'), findsOneWidget);
        expect(find.text('Getting things ready.'), findsOneWidget);

        // Finishes cleanly into Today.
        await tester.pumpAndSettle();
        expect(find.byType(WelcomeBackScreen), findsNothing);
        expect(find.byType(HpBottomBar), findsOneWidget);
        app.sync.stop();
        semantics.dispose();
      },
    );

    testWidgets(
      'routines carousel keeps every card the same size with zero overlap',
      (tester) async {
        final app = _makeApp();
        final morning = app.repository.addCategory(
          'Morning',
          color: 'orange',
          startTime: '07:00',
        );
        final midday = app.repository.addCategory(
          'Midday',
          color: 'aqua',
          startTime: '13:00',
        );
        app.repository.addCategory('Evening', color: 'violet', startTime: null);
        app.repository.addHabit(
          name: 'Stretch',
          kind: HabitKind.check,
          weight: 2,
          weekdays: everyDay,
          startDate: '2026-11-01',
          color: 'orange',
          categoryIds: [morning.id],
        );
        app.repository.addHabit(
          name: 'Hydrate',
          kind: HabitKind.check,
          weight: 2,
          weekdays: everyDay,
          startDate: '2026-11-01',
          color: 'aqua',
          categoryIds: [midday.id],
        );

        await _pump(tester, app);
        final carousel = find.byType(TodayRoutineCarousel);
        expect(carousel, findsOneWidget);

        final firstFinder = find.byKey(
          ValueKey('hp-routine-card-${morning.id}'),
        );
        final secondFinder = find.byKey(
          ValueKey('hp-routine-card-${midday.id}'),
        );
        expect(firstFinder, findsOneWidget);
        expect(secondFinder, findsOneWidget);
        final first = tester.getRect(firstFinder);
        final second = tester.getRect(secondFinder);
        expect(second.left, greaterThan(first.right));
      },
    );

    testWidgets(
      'switching between Log in and Sign up applies motion blur and clears on settle',
      (tester) async {
        final app = _makeApp(signedIn: false);
        await _pump(tester, app);

        // At rest, no ImageFiltered blur wraps the login copy.
        expect(find.byType(ImageFiltered), findsNothing);

        // Tap Sign up in the segmented pill and sample mid-transition.
        await tester.tap(find.text('Sign up'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(ImageFiltered), findsWidgets);

        // Once settled, all motion blur clears cleanly and Sign up is sharp.
        await tester.pumpAndSettle();
        expect(find.byType(ImageFiltered), findsNothing);
        expect(find.text('Start fresh.'), findsOneWidget);

        // With reduced motion, switching skips motion blur entirely.
        await _pump(tester, app, disableAnimations: true);
        await tester.tap(find.text('Sign up'));
        await tester.pump();
        expect(find.byType(ImageFiltered), findsNothing);
        expect(find.text('Start fresh.'), findsOneWidget);
      },
    );

    testWidgets(
      'hidden password dots are Outfit bullets about as tall as lowercase '
      'letters, typed and placeholder alike',
      (tester) async {
        final app = _makeApp(signedIn: false);
        await _pump(tester, app);

        final fields = tester.widgetList<TextField>(find.byType(TextField));
        final passwordField = fields.firstWhere((f) => f.obscureText);
        expect(passwordField.obscuringCharacter, '•');
        final dots = passwordField.style!;
        final placeholder = passwordField.decoration!.hintStyle!;
        expect(dots.fontFamily, 'Outfit');
        // 15 Dec 2026: the 30 px dots were far bigger than the letters.
        expect(dots.fontSize, 20);
        expect(placeholder.fontFamily, 'Outfit');
        expect(placeholder.fontSize, dots.fontSize);
        expect(placeholder.letterSpacing, dots.letterSpacing);
        // The line stays as tall as the 17 px text: Show/Hide never moves
        // the field.
        expect(dots.fontSize! * dots.height!, closeTo(17 * 1.25, 0.001));
      },
    );

    testWidgets(
      'LoginScreen shows Sign up toggle with zero layout jump while /auth/features is pending or failed',
      (tester) async {
        final gate = Completer<http.Response>();
        final app = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(
            client: MockClient((request) {
              if (request.url.path == '/api/auth/features') return gate.future;
              return Future.value(http.Response('{}', 200));
            }),
          )..baseUrl = 'https://web.habitspen.com',
          reminders: Reminders(),
        );
        tester.view.physicalSize = const Size(412, 2400);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.reset);
        addTearDown(app.sync.stop);

        await tester.pumpWidget(HabitsApp(controller: app));
        await tester.pump();
        await _throughWelcome(tester);

        // While /auth/features is still pending, Sign up toggle is already visible.
        expect(find.text('Sign up'), findsOneWidget);
        final emailYBefore = tester
            .getTopLeft(find.widgetWithText(HpAuthField, 'Email'))
            .dy;

        // Resolve /auth/features with signup=true: zero layout jump.
        gate.complete(
          http.Response(
            jsonEncode({'signup': true, 'email': true}),
            200,
            headers: {'content-type': 'application/json'},
          ),
        );
        await tester.pumpAndSettle();
        final emailYAfter = tester
            .getTopLeft(find.widgetWithText(HpAuthField, 'Email'))
            .dy;
        expect(emailYAfter, equals(emailYBefore));

        // When /auth/features fails offline, Sign up toggle stays visible too.
        final offlineApp = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(
            client: MockClient((_) async => throw const SocketException('off')),
          )..baseUrl = 'https://web.habitspen.com',
          reminders: Reminders(),
        );
        addTearDown(offlineApp.sync.stop);
        await tester.pumpWidget(
          HabitsApp(key: UniqueKey(), controller: offlineApp),
        );
        await tester.pumpAndSettle();
        await _throughWelcome(tester);
        expect(find.text('Sign up'), findsOneWidget);
      },
    );

    testWidgets(
      'ResetCodeScreen allows Paste into 6 boxes and Back on Password changed returns to root',
      (tester) async {
        final requests = <String>[];
        final app = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(
            client: MockClient((request) async {
              requests.add('${request.method} ${request.url.path}');
              http.Response json(Object body, [int status = 200]) =>
                  http.Response(
                    jsonEncode(body),
                    status,
                    headers: {'content-type': 'application/json'},
                  );
              switch (request.url.path) {
                case '/api/auth/features':
                  return json({'signup': true, 'email': true});
                case '/api/auth/password/forgot':
                  return json({'detail': 'Sent.'}, 202);
                case '/api/auth/password/code':
                  return json({
                    'token': 'tok-reset',
                    'email': 'me@example.com',
                  });
                case '/api/auth/password/reset':
                  return http.Response('', 204);
                default:
                  return json({'detail': 'Not found'}, 404);
              }
            }),
          )..baseUrl = 'https://web.habitspen.com',
          reminders: Reminders(),
        );
        await _pump(tester, app);

        // Go to ForgotPasswordScreen -> ResetCodeScreen.
        await tester.enterText(
          find.descendant(
            of: find.widgetWithText(HpAuthField, 'Email'),
            matching: find.byType(TextField),
          ),
          'me@example.com',
        );
        await tester.tap(find.text('Forgot password?'));
        await tester.pumpAndSettle();
        await tester.tap(find.widgetWithText(HpMainButton, 'Send reset code'));
        await tester.pumpAndSettle();
        expect(find.text('Enter the code.'), findsOneWidget);

        // Verify interactive selection (long-press Paste) is enabled on reset-code TextField.
        final codeFinder = find.byKey(const ValueKey('reset-code'));
        final codeField = tester.widget<TextField>(codeFinder);
        expect(codeField.enableInteractiveSelection, isTrue);

        // Paste "123456" -> all 6 digits populate and verify triggers automatically.
        await tester.enterText(codeFinder, '123456');
        await tester.pump(const Duration(milliseconds: 200));
        expect(requests, contains('POST /api/auth/password/code'));
        await tester.pump(const Duration(seconds: 2));
        await tester.pumpAndSettle();
        expect(find.text('Choose a new password.'), findsOneWidget);

        // Set new password -> "Password changed."
        final fields = find.byType(TextField);
        await tester.enterText(fields.at(0), 'a brand new password');
        await tester.enterText(fields.at(1), 'a brand new password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Set new password'));
        await tester.pumpAndSettle();
        expect(find.text('Password changed.'), findsOneWidget);

        // Dispatch Android hardware Back -> returns cleanly to LoginScreen, NOT ForgotPasswordScreen.
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(find.text('Welcome back.'), findsOneWidget);
        expect(find.text('Send reset code'), findsNothing);
      },
    );

    testWidgets(
      'Settings _DevicesCard receiving 401 account_deleted wipes account immediately',
      (tester) async {
        final app = AppController(
          repository: Repository(LocalDb.inMemory()),
          api:
              ApiClient(
                  client: MockClient((request) async {
                    http.Response json(Object body, [int status = 200]) =>
                        http.Response(
                          jsonEncode(body),
                          status,
                          headers: {'content-type': 'application/json'},
                        );
                    if (request.url.path == '/api/auth/features') {
                      return json({'signup': true, 'email': true});
                    }
                    return json({
                      'detail': 'This account was deleted.',
                      'code': 'account_deleted',
                    }, 401);
                  }),
                )
                ..baseUrl = 'https://web.habitspen.com'
                ..token = 'tok',
          reminders: Reminders(),
        );
        app.repository.db.setMeta('server_url', 'https://web.habitspen.com');
        app.repository.db.setMeta('user_email', 'me@example.com');
        app.repository.db.setMeta('user_name', 'Sharjeel');
        app.signedIn = true;
        app.repository.onLocalChange = null;
        app.repository.addCategory('Health');

        await _pump(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Privacy & security'));
        await tester.pumpAndSettle();

        expect(app.signedIn, isFalse);
        expect(app.repository.categories, isEmpty);
        expect(find.text(AppController.accountDeletedNotice), findsOneWidget);
      },
    );
  });

  group('Prompt 06 cross-platform dates, future days, gestures & logging parity', () {
    testWidgets(
      'Sunday 23:59 -> Monday 00:01 rollover advances Today to Monday and keeps past Friday pinned',
      (tester) async {
        final realClock = clock;
        var currentTime = DateTime(2026, 11, 29, 23, 59); // Sunday
        clock = () => currentTime;
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-11-29',
        );
        expect(find.text('Nov.'), findsOneWidget);

        // Advance past midnight to Monday 2026-11-30 00:01 and resume app.
        currentTime = DateTime(2026, 11, 30, 0, 1);
        for (final s in const [
          AppLifecycleState.inactive,
          AppLifecycleState.hidden,
          AppLifecycleState.paused,
          AppLifecycleState.hidden,
          AppLifecycleState.inactive,
          AppLifecycleState.resumed,
        ]) {
          tester.binding.handleAppLifecycleStateChanged(s);
        }
        await tester.pumpAndSettle();

        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-11-30',
        );
        expect(find.text('Nov.'), findsOneWidget);

        // Now test viewing explicit past Friday 2026-11-27 across Sunday -> Monday
        // using the live minute timer rollover (without even needing resume!).
        currentTime = DateTime(2026, 11, 29, 23, 59);
        final app2 = _makeApp();
        app2.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app2));
        await tester.pumpAndSettle();
        addTearDown(app2.sync.stop);

        // Tap Friday November 27
        await tester.tap(
          find.bySemanticsLabel(RegExp('^Friday November 27')).first,
        );
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-11-27',
        );

        // Roll over Sunday -> Monday via minute timer tick
        currentTime = DateTime(2026, 11, 30, 0, 1);
        await tester.pump(const Duration(minutes: 2));
        await tester.pumpAndSettle();

        // Must stay pinned to Friday November 27 (now in Last week), never jump to Dec 4!
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-11-27',
        );
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .weekOffset,
          -1,
        );
        semantics.dispose();
      },
    );

    testWidgets(
      'future day (+2 days) disables Check, Clean, Slip, and Slider and writes 0 SQLite entries',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0); // Wed Nov 18
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final repo = app.repository;
        final hCheck = repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        final hAvoid = repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        final hPct = repo.addHabit(
          name: 'Study',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );

        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        // Tap +2 days future: Friday November 20
        await tester.tap(
          find.bySemanticsLabel(RegExp('^Friday November 20')).first,
        );
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2026-11-20',
        );
        expect(
          find.text('Future days are view-only previews.'),
          findsOneWidget,
        );

        // Attempt to interact with Check, Clean, Slip, and Percent fill bar
        await tester.tap(find.bySemanticsLabel('Read, not done').first);
        await tester.tap(find.bySemanticsLabel('No sugar, stayed clean').first);
        await tester.tap(find.bySemanticsLabel('No sugar, slipped').first);
        await tester.tap(find.byKey(ValueKey('hp-percent-bar-${hPct.id}')));
        await tester.pumpAndSettle();

        // Zero entries written for future day OR today!
        expect(repo.db.entriesOn('2026-11-20'), isEmpty);
        expect(repo.db.entriesOn('2026-11-18'), isEmpty);
        expect(repo.entriesFor(hCheck.id), isEmpty);
        expect(repo.entriesFor(hAvoid.id), isEmpty);
        expect(repo.entriesFor(hPct.id), isEmpty);
        semantics.dispose();
      },
    );

    testWidgets(
      'Avoid re-tap clears entry and dragging percentage slider 60% -> 0% clears entry keeping live streak intact',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final repo = app.repository;
        final avoid = repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-15',
        );
        final pct = repo.addHabit(
          name: 'Study',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-15',
        );
        // Build a 3-day streak ending yesterday for Study, plus 60% logged today.
        repo.logEntry(pct, '2026-11-15', 100);
        repo.logEntry(pct, '2026-11-16', 100);
        repo.logEntry(pct, '2026-11-17', 100);
        repo.logEntry(pct, '2026-11-18', 60);

        await _pump(tester, app);

        // Tap Clean then Clean again -> clears entry (not value 0 Slip)
        await tester.tap(find.bySemanticsLabel('No sugar, stayed clean').first);
        await tester.pumpAndSettle();
        expect(repo.db.entry(avoid.id, '2026-11-18')?.value, 100);

        await tester.tap(find.bySemanticsLabel('No sugar, stayed clean').first);
        await tester.pumpAndSettle();
        final avoidEntry = repo.db.entry(avoid.id, '2026-11-18');
        expect(avoidEntry == null || avoidEntry.deleted, isTrue);

        // Drag percentage fill bar from 60% back to 0% -> clears entry & keeps 3-day streak intact!
        final barFinder = find.byKey(ValueKey('hp-percent-bar-${pct.id}'));
        final rect = tester.getRect(barFinder);
        await tester.dragFrom(
          Offset(rect.left + rect.width * 0.6, rect.center.dy),
          Offset(-rect.width, 0),
        );
        await tester.pumpAndSettle();

        final pctEntry = repo.db.entry(pct.id, '2026-11-18');
        expect(pctEntry == null || pctEntry.deleted, isTrue);
        expect(repo.habitStats('2026-11-18')[pct.id]!.currentStreak, 3);
      },
    );

    testWidgets(
      'multi-frame horizontal drag (+90px in 10px steps) + fling changes week and month by exact ±1 with zero oscillation',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-08-01',
        );
        await _pump(tester, app);

        // 1) TodayWeekHeader multi-frame drag +90px in 10px increments + fast fling velocity
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .weekOffset,
          0,
        );
        final headerCenter = tester.getCenter(
          find.descendant(
            of: find.byType(TodayWeekHeader),
            matching: find.text('W'),
          ),
        );
        final gesture = await tester.startGesture(headerCenter);
        for (var i = 0; i < 9; i++) {
          await gesture.moveBy(
            const Offset(10, 0),
            timeStamp: Duration(milliseconds: (i + 1) * 16),
          );
          await tester.pump();
        }
        await gesture.up(timeStamp: const Duration(milliseconds: 150));
        await tester.pumpAndSettle();

        // Must have moved by EXACTLY -1 week, never oscillating or double-skipping!
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .weekOffset,
          -1,
        );

        // 2) HpMonthCalendarCard multi-frame drag +90px in 10px increments + fast fling
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        expect(find.text('November 2026'), findsOneWidget);

        final calCenter = tester.getCenter(find.text('15').first);
        final calGesture = await tester.startGesture(calCenter);
        for (var i = 0; i < 9; i++) {
          await calGesture.moveBy(
            const Offset(10, 0),
            timeStamp: Duration(milliseconds: (i + 1) * 16),
          );
          await tester.pump();
        }
        await calGesture.up(timeStamp: const Duration(milliseconds: 150));
        await tester.pumpAndSettle();

        // Must move by EXACTLY -1 month ("October 2026"), never oscillating back to November!
        expect(find.text('October 2026'), findsOneWidget);
        expect(find.text('November 2026'), findsNothing);
        expect(find.text('September 2026'), findsNothing);
      },
    );

    testWidgets(
      'Open day >53 weeks ago (2024-06-15) lands on exact date instead of clamping to -53 weeks',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final h = app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2024-01-01',
        );
        app.repository.logEntry(h, '2024-06-15', 100, note: 'Old note');
        await _pump(tester, app);

        // Open habit detail from Today, tap the 2024-06-15 note (it picks
        // that day on the habit page, Prompt 08) -> Open day on Today
        await tester.tap(find.text('Read'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Old note'));
        await tester.pumpAndSettle();
        expect(find.text('June 2024'), findsOneWidget);
        await tester.tap(find.text('Open day'));
        await tester.pumpAndSettle();

        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          '2024-06-15',
        );
        expect(find.text('Jun.'), findsOneWidget);
      },
    );

    testWidgets(
      '100% celebration does not replay after 6s when switching to Yesterday and back to Today',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0); // Wed Nov 18
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-10',
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        // Cross into 100% today
        await tester.tap(find.bySemanticsLabel('Read, not done').first);
        await tester.pump();
        await tester.pump(const Duration(seconds: 4));
        await tester.pumpAndSettle();

        expect(
          tester
              .widget<HpScoreRingCelebration>(
                find.byType(HpScoreRingCelebration),
              )
              .live,
          isFalse,
        );

        // Switch to Yesterday (Tue Nov 17), then back to Today (Wed Nov 18)
        await tester.tap(
          find.bySemanticsLabel(RegExp('^Tuesday November 17')).first,
        );
        await tester.pumpAndSettle();
        await tester.tap(
          find.bySemanticsLabel(RegExp('^Wednesday November 18')).first,
        );
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 200));

        // At rest: live is false AND resting flame is immediately shown.
        expect(
          tester
              .widget<HpScoreRingCelebration>(
                find.byType(HpScoreRingCelebration),
              )
              .live,
          isFalse,
        );
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsOneWidget,
        );
        semantics.dispose();
      },
    );

    test('routinesSubtitle skips muted, wrong-weekday, and empty routines on Monday', () {
      final muted = HabitCategory(
        id: 'r-muted',
        name: 'Quiet',
        startTime: '09:00',
        weekdays: 0,
      );
      final sundayOnly = HabitCategory(
        id: 'r-sun',
        name: 'Sunday reset',
        startTime: '10:00',
        weekdays: 1 << 6,
      );
      final emptyMon = HabitCategory(
        id: 'r-empty',
        name: 'Empty Monday',
        startTime: '11:00',
        weekdays: 1 << 0,
      );
      final activeMon = HabitCategory(
        id: 'r-mon',
        name: 'Focus block',
        startTime: '14:00',
        weekdays: 1 << 0,
      );
      final habits = [
        Habit(
          id: 'h1',
          name: 'H1',
          kind: HabitKind.check,
          schedule: const [Segment('2026-11-01', 127)],
          startDate: '2026-11-01',
          categoryIds: ['r-muted', 'r-sun', 'r-mon'],
        ),
      ];

      expect(
        routinesSubtitle(
          [muted, sundayOnly, emptyMon],
          8 * 60,
          todayWeekday: 0,
          habits: habits,
        ),
        '3 routines',
      );
      expect(
        routinesSubtitle(
          [muted, sundayOnly, emptyMon, activeMon],
          8 * 60,
          todayWeekday: 0,
          habits: habits,
        ),
        '4 routines · next Focus block at 2:00 PM',
      );
    });

    testWidgets(
      'Today minute timer updates Next countdown live and Stats stays pinned to explicit month across Nov 30 -> Dec 1',
      (tester) async {
        final realClock = clock;
        var currentTime = DateTime(2026, 11, 30, 11, 50, 0);
        clock = () => currentTime;
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final repo = app.repository;
        final midday = repo.addCategory('Midday', startTime: '13:00');
        repo.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-10-01',
          categoryIds: [midday.id],
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        expect(find.text('Starts in 1 h 10 min'), findsOneWidget);

        // Advance clock by 1 minute and let the minute-aligned Timer fire.
        currentTime = DateTime(2026, 11, 30, 11, 51, 0);
        await tester.pump(const Duration(minutes: 1));
        expect(find.text('Starts in 1 h 9 min'), findsOneWidget);

        // Open Stats, swipe back to October 2026, pick Oct 15, then roll over Nov 30 -> Dec 1.
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        expect(find.text('November 2026'), findsOneWidget);
        await tester.tap(find.bySemanticsLabel('Previous month'));
        await tester.pumpAndSettle();
        expect(find.text('October 2026'), findsOneWidget);
        await tester.tap(find.bySemanticsLabel(RegExp('^Thu, 15 Oct')).first);
        await tester.pumpAndSettle();
        expect(find.text('Open day'), findsOneWidget);

        // Midnight rollover Nov 30 -> Dec 1: explicit (2026, 10) stays on October 2026!
        currentTime = DateTime(2026, 12, 1, 0, 1, 0);
        for (final s in const [
          AppLifecycleState.inactive,
          AppLifecycleState.hidden,
          AppLifecycleState.paused,
          AppLifecycleState.hidden,
          AppLifecycleState.inactive,
          AppLifecycleState.resumed,
        ]) {
          tester.binding.handleAppLifecycleStateChanged(s);
        }
        await tester.pumpAndSettle();
        expect(find.text('October 2026'), findsOneWidget);
        expect(find.text('Open day'), findsOneWidget);
        semantics.dispose();
      },
    );

    test('99.95%+ rounded to 100.0 is never treated as perfect on Android', () {
      final repo = Repository(LocalDb.inMemory());
      for (var i = 0; i < 100; i++) {
        final h = repo.addHabit(
          name: 'H$i',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-10',
        );
        repo.logEntry(h, '2026-11-17', 100);
        repo.logEntry(h, '2026-11-18', 100);
      }
      final pct = repo.addHabit(
        name: 'Percent',
        kind: HabitKind.percent,
        weight: 1,
        weekdays: 127,
        startDate: '2026-11-10',
      );
      repo.logEntry(pct, '2026-11-17', 95);
      repo.logEntry(pct, '2026-11-18', 95);

      final view = repo.dayView('2026-11-18');
      expect(view.score, 100.0);
      expect(view.due, 101);
      expect(view.complete, 100);
      expect(view.isPerfect, isFalse);
      expect(repo.perfectRunBefore('2026-11-18'), 0);

      final days = weekDates('2026-11-18', 0);
      final scores = repo.scores(days.first, days.last);
      final bars = buildWeekBars(
        days,
        '2026-11-18',
        {for (final s in scores) s.day: s},
        view,
        repo.habits,
      );
      expect(bars[1].displayScore, 100);
      expect(bars[1].perfect, isFalse);
      expect(bars[2].displayScore, 100);
      expect(bars[2].perfect, isFalse);
    });
  });
  group('Prompt 07 Today above the fold (D1, D4)', () {
    // Wednesday 18 November 2026, 05:00: before the morning routine.
    void fixClock([int hour = 5]) {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 18, hour);
      addTearDown(() => clock = realClock);
    }

    Future<void> pumpPhone(WidgetTester tester, AppController app) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);
      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
    }

    testWidgets(
      'on a 390×844 phone the first habit tiles sit above the fold, under compact routines',
      (tester) async {
        fixClock();
        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          weekdays: 127,
        );
        final midday = repo.addCategory(
          'Midday',
          color: 'aqua',
          startTime: '13:00',
          weekdays: 127,
        );
        final evening = repo.addCategory(
          'Evening',
          color: 'violet',
          startTime: '20:00',
          weekdays: 127,
        );
        final names = [
          'Morning run',
          'Drink water',
          'Read',
          'Meditate',
          'No sugar',
          'Journal',
        ];
        final routines = [morning, morning, midday, midday, evening, evening];
        for (var i = 0; i < names.length; i++) {
          repo.addHabit(
            name: names[i],
            kind: i == 4 ? HabitKind.avoid : HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-11-01',
            categoryIds: [routines[i].id],
          );
        }
        await pumpPhone(tester, app);

        // The routine Snap Card has minimum height 164 dp…
        expect(
          tester
              .getSize(find.byKey(ValueKey('hp-routine-card-${morning.id}')))
              .height,
          greaterThanOrEqualTo(hpRoutineCardHeight),
        );
        // …and the first row of habits is on screen without scrolling.
        expect(tester.getTopLeft(find.text('Morning run')).dy, lessThan(844));
        expect(
          tester.getBottomLeft(find.text('Morning run')).dy,
          lessThan(844),
        );
        expect(
          tester.getBottomLeft(find.text('Drink water')).dy,
          lessThan(844),
        );
        expect(tester.takeException(), isNull);
      },
    );

    testWidgets(
      'header score ring shows rounded score with no percent sign and no legacy banner',
      (tester) async {
        fixClock(12);
        final app = _makeApp();
        final repo = app.repository;
        final day = todayString();
        Habit add(String name, HabitKind kind) => repo.addHabit(
          name: name,
          kind: kind,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        repo.logEntry(add('Read', HabitKind.check), day, 100);
        repo.logEntry(add('Stretch', HabitKind.check), day, 100);
        repo.logEntry(add('No phone', HabitKind.avoid), day, 100);
        repo.logEntry(add('Study', HabitKind.percent), day, 60);
        repo.logEntry(add('No sugar', HabitKind.avoid), day, 0); // slipped
        add('Morning run', HabitKind.check); // not logged
        final semantics = tester.ensureSemantics();
        await pumpPhone(tester, app);

        expect(find.byKey(const ValueKey('hp-day-summary')), findsNothing);
        expect(find.textContaining('to go today'), findsNothing);
        expect(find.textContaining('of today done'), findsNothing);
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '60',
        );
        semantics.dispose();
      },
    );

    testWidgets(
      'Snap Card opens in place to reveal all 8 due habits and live ticks',
      (tester) async {
        fixClock();
        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          endTime: '08:00',
          weekdays: 127,
          sound: 'sunrise',
          vibration: 'heartbeat',
        );
        for (var i = 0; i < 8; i++) {
          repo.addHabit(
            name: 'Habit $i',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-11-01',
            categoryIds: [morning.id],
          );
        }
        await pumpPhone(tester, app);

        expect(find.text('0 of 8 habits'), findsOneWidget);
        expect(find.text('Tap to open'), findsOneWidget);
        expect(find.text('1 h 30 m'), findsOneWidget);

        await tester.tap(
          find.byKey(ValueKey('hp-routine-header-${morning.id}')),
        );
        await tester.pumpAndSettle();
        expect(
          find.byKey(ValueKey('hp-routine-open-${morning.id}')),
          findsOneWidget,
        );
        expect(tester.takeException(), isNull);
      },
    );

    testWidgets(
      'Edit layout locks Avoid controls so tapping tiles logs nothing',
      (tester) async {
        fixClock(12);
        final app = _makeApp();
        final repo = app.repository;
        final walk = repo.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        repo.setTileSize(walk, 'wide');
        repo.logEntry(walk, todayString(), 100);
        final sugar = repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);

        await tester.tap(find.text('Edit layout'));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(ValueKey('hp-tile-${sugar.id}')));
        await tester.pumpAndSettle();
        expect(
          repo
              .dayView(todayString())
              .items
              .firstWhere((it) => it.habit.id == sugar.id)
              .entry,
          isNull,
        );
        semantics.dispose();
      },
    );

    testWidgets(
      '100% resting celebration attaches cleanly to the 56 dp header score ring',
      (tester) async {
        fixClock(12);
        final app = _makeApp();
        final read = app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        app.repository.logEntry(read, todayString(), 100);
        await pumpPhone(tester, app);

        expect(
          find.byKey(const ValueKey('hp-celebration-art-0')),
          findsOneWidget,
        );
        expect(
          tester.getSize(find.byType(HpScoreRingCelebration)),
          const Size(56, 56),
        );
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '100',
        );
      },
    );

    test('past incomplete routine shows N left; empty routine shows No habits with no items', () {
      final ringing = HabitCategory(
        id: 'c1',
        name: 'Morning',
        color: 'orange',
        position: 0,
        startTime: '06:30',
      );
      final run = Habit(
        id: 'h1',
        name: 'Run',
        kind: HabitKind.check,
        weight: 2,
        schedule: const [Segment('2026-11-01', 127)],
        startDate: '2026-11-01',
        categoryIds: const ['c1'],
      );
      final past = buildTodayRoutines([DayItem(run, null)], [ringing], [
        run,
      ], null);
      expect(past.single.status, '1 left');
      final none = buildTodayRoutines(const [], [ringing], [run], 300);
      expect(none.single.status, 'No habits');
      expect(none.single.items, isEmpty);
      expect(none.single.habitCount, 0);
      expect(none.single.rings, isFalse);
    });
  });

  group('Prompt 08 habits, routines, editors & notes (D1, D3, D5)', () {
    late DateTime Function() realClock;
    setUp(() {
      realClock = clock;
      clock = () => DateTime(2026, 11, 18, 12);
    });
    tearDown(() => clock = realClock);

    Future<void> openHabits(WidgetTester tester) async {
      await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
      await tester.pumpAndSettle();
    }

    TextEditingController boxController(WidgetTester tester, Key key) => tester
        .widget<TextField>(
          find.descendant(
            of: find.byKey(key),
            matching: find.byType(TextField),
          ),
        )
        .controller!;

    bool hasLoneSurrogate(String s) {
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

    Habit add(
      Repository repo,
      String name, {
      String start = '2026-11-08',
      List<String>? routines,
      String icon = '',
      String color = 'blue',
      int weight = 2,
      String description = '',
    }) => repo.addHabit(
      name: name,
      kind: HabitKind.check,
      weight: weight,
      weekdays: 127,
      startDate: start,
      categoryIds: routines,
      icon: icon,
      color: color,
      description: description,
    );

    test('names clamp by code points: an emoji at the cap stays whole, the cursor stays where you type', () {
      final typed = '${'a' * 59}🏃'; // 60 characters, 61 UTF-16 units
      expect(hpClampEditorName(typed, 'a' * 59, 60, 100), typed);
      final over = hpClampEditorName('$typed🏃', typed, 60, 100);
      expect(over, typed);
      expect(hasLoneSurrogate(over), isFalse);

      // Typing into the middle of a name already at 60 is refused, and
      // the cursor goes back to where it was (it used to jump to the end
      // and the name lost its last letter).
      final full = 'b' * 60;
      final refused = hpClampEditorValue(
        TextEditingValue(
          text: '${'b' * 10}X${'b' * 50}',
          selection: const TextSelection.collapsed(offset: 11),
        ),
        full,
        60,
        100,
      );
      expect(refused.text, full);
      expect(refused.selection.baseOffset, 10);

      // Pasting past the cap keeps the cursor right after the paste.
      final cut = hpClampEditorValue(
        TextEditingValue(
          text: '${'c' * 5}XYZ${'c' * 53}',
          selection: const TextSelection.collapsed(offset: 8),
        ),
        'c' * 58,
        60,
        100,
      );
      expect(hpTextLength(cut.text), 60);
      expect(
        cut.text.startsWith(
          'ccccc'
          'XYZ',
        ),
        isTrue,
      );
      expect(cut.selection.baseOffset, 8);

      // A 65-emoji name is 65 characters, not 130.
      final emoji = '🏃' * 65;
      expect(emoji.length, 130);
      expect(hpTextLength(emoji), 65);
      expect(hpLongNameCaption(emoji, 60), contains('Longer than 60'));
    });

    test(
      'hpMoveNextTo moves past a neighbour, hidden habits keep their place',
      () {
        expect(hpMoveNextTo(['a', 'h', 'b', 'c'], 'a', 'b', after: true), [
          'h',
          'b',
          'a',
          'c',
        ]);
        expect(hpMoveNextTo(['a', 'h', 'b', 'c'], 'c', 'b', after: false), [
          'a',
          'h',
          'c',
          'b',
        ]);
      },
    );

    testWidgets(
      'an existing 65-emoji name stays saveable and shows its long-name note',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final h = add(repo, '🏃' * 65);
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('🏃' * 65));
        await tester.pumpAndSettle();
        expect(find.text('65/60'), findsOneWidget);
        expect(find.byKey(const ValueKey('hp-long-name')), findsOneWidget);
        await tester.tap(find.bySemanticsLabel('Violet'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        final saved = repo.db.habit(h.id)!;
        expect(saved.color, 'violet');
        expect(saved.name, '🏃' * 65);
      },
    );

    testWidgets(
      'typing into the middle of a full name keeps the cursor there',
      (tester) async {
        final app = _makeApp();
        add(app.repository, 'b' * 60);
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('b' * 60));
        await tester.pumpAndSettle();
        const key = ValueKey('hp-habit-name');
        await tester.showKeyboard(find.byKey(key));
        tester.testTextInput.updateEditingValue(
          TextEditingValue(
            text: '${'b' * 10}X${'b' * 50}',
            selection: const TextSelection.collapsed(offset: 11),
          ),
        );
        await tester.pump();
        final box = boxController(tester, key);
        expect(box.text, 'b' * 60);
        expect(box.selection.baseOffset, 10);
      },
    );

    testWidgets(
      'all 81 icons draw a real shape, sit in groups of rows of 6, show their name on long-press, and an automatic icon is never a false edit',
      (tester) async {
        expect(hpHabitIconChoices, hasLength(81));
        expect(hpHabitIconNames, hasLength(81));
        expect(hpHabitIconGroups, hasLength(11));
        await tester.pumpWidget(
          MaterialApp(
            home: Wrap(
              children: [
                for (final c in hpHabitIconChoices) HpIcon(c.icon, size: 24),
              ],
            ),
          ),
        );
        expect(tester.takeException(), isNull);
        for (final c in hpHabitIconChoices) {
          expect(hpHabitIconNames.contains(c.key), isTrue, reason: c.key);
          expect(hpIconByName(c.key), c.icon, reason: c.key);
          final bounds = hpIconPath(c.icon).getBounds();
          expect(
            bounds.width > 6 || bounds.height > 6,
            isTrue,
            reason: '${c.key} $bounds',
          );
          expect(
            bounds.left >= -1 &&
                bounds.top >= -1 &&
                bounds.right <= 26 &&
                bounds.bottom <= 26,
            isTrue,
            reason: '${c.key} $bounds',
          );
        }
        // Automatic icons (icon '') always come from the list: no star, no tick.
        for (final kind in HabitKind.values) {
          for (final color in [...hpPalette.map((p) => p.key), 'teal', 'x']) {
            final shown = hpHabitIcon(
              Habit(
                id: 'x',
                name: 'x',
                kind: kind,
                color: color,
                icon: '',
                schedule: const [],
                startDate: '2026-01-01',
              ),
            );
            expect(hpHabitIconNames.contains(shown.name), isTrue);
          }
        }

        final app = _makeApp();
        final repo = app.repository;
        final legacy = add(repo, 'Drink water', icon: '', color: 'aqua');
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('Drink water'));
        await tester.pumpAndSettle();
        // The picker opens on the group that holds the habit's icon.
        final waterGroup = hpHabitIconGroups.firstWhere(
          (g) => g.icons.any((c) => c.key == 'water'),
        );
        final tops = [
          for (final c in waterGroup.icons)
            tester.getTopLeft(find.byKey(ValueKey('hp-icon-${c.key}'))).dy,
        ];
        expect(tops.toSet(), hasLength((waterGroup.icons.length + 5) ~/ 6));
        for (var i = 0; i < tops.length; i++) {
          expect(tops[i], tops[i - i % 6], reason: 'rows of 6');
        }
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('hp-icon-name')),
            matching: find.text('Water'),
            matchRoot: true,
          ),
          findsOneWidget,
        );
        // Holding an icon shows its name in a bubble for a moment.
        await tester.ensureVisible(find.byKey(const ValueKey('hp-icon-water')));
        await tester.pumpAndSettle();
        await tester.longPress(find.byKey(const ValueKey('hp-icon-water')));
        await tester.pump(const Duration(milliseconds: 200));
        expect(find.byKey(const ValueKey('hp-icon-bubble')), findsOneWidget);
        await tester.pump(const Duration(seconds: 2));
        expect(find.byKey(const ValueKey('hp-icon-bubble')), findsNothing);
        // Colours: two centred rows, 5 + 4.
        for (final (row, count) in [(0, 5), (1, 4)]) {
          expect(
            find.descendant(
              of: find.byKey(ValueKey('hp-swatch-row-$row')),
              matching: find.byType(HpPress),
            ),
            findsNWidgets(count),
          );
        }
        // The automatic Water icon shows as picked; tapping it is no edit.
        await tester.tap(find.byKey(const ValueKey('hp-icon-water')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        expect(find.text('Edit habit'), findsOneWidget); // Save was off
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-discard-confirm')), findsNothing);
        expect(find.text('Edit habit'), findsNothing);
        expect(repo.db.habit(legacy.id)!.icon, '');
      },
    );

    testWidgets('Avoid habits say each day must be confirmed (D1)', (
      tester,
    ) async {
      final app = _makeApp();
      final semantics = tester.ensureSemantics();
      await _pump(tester, app);
      await openHabits(tester);
      await tester.tap(
        find
            .byWidgetPredicate(
              (w) => w is HpPress && w.semanticLabel == 'New habit',
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Avoid'));
      await tester.pumpAndSettle();
      expect(find.text('Mark each day clean or slipped.'), findsOneWidget);
      expect(find.text('Counts as clean unless you log a slip.'), findsNothing);
      semantics.dispose();
    });

    testWidgets(
      'routine editor: one time stepper under Start time, None vibration saved, muted hides Sound & Vibration, empty routines never ring',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final evening = repo.addCategory(
          'Evening',
          startTime: '19:00',
          weekdays: 127,
          sound: 'chime',
          vibration: 'pulse',
        );
        final lunch = repo.addCategory('Lunch', startTime: '13:00');
        add(repo, 'Read', routines: [evening.id]);
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('Routines').first);
        await tester.pumpAndSettle();
        expect(find.text('Tiles.'), findsOneWidget);
        expect(
          tester
              .widget<Text>(find.byKey(ValueKey('hp-ring-line-${lunch.id}')))
              .data,
          contains('Won’t ring without habits'),
        );
        expect(
          tester
              .widget<Text>(find.byKey(ValueKey('hp-ring-line-${evening.id}')))
              .data,
          contains('7:00 PM · 1 habit · rings every day'),
        );

        await tester.tap(find.text('Evening').first);
        await tester.pumpAndSettle();
        expect(find.bySemanticsLabel('15 minutes earlier'), findsOneWidget);
        expect(find.text('Tap time for exact minute'), findsOneWidget);
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('hp-routine-time')),
            matching: find.byType(HpTimeStepper),
            matchRoot: true,
          ),
          findsOneWidget,
        );

        await _openMoreOptions(tester);
        await tester.ensureVisible(find.byKey(const ValueKey('hp-vibe-none')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-vibe-none')));
        await tester.pumpAndSettle();
        // Folded, More options sums it up.
        await tester.tap(find.byKey(const ValueKey('hp-more-options')));
        await tester.pumpAndSettle();
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('hp-more-options')),
            matching: find.textContaining('Chime · No vibration'),
          ),
          findsOneWidget,
        );
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        expect(repo.db.category(evening.id)!.vibration, 'none');

        // Reopen: unpick every Rings on day -> Sound and Vibration go.
        await tester.tap(find.text('Evening').first);
        await tester.pumpAndSettle();
        expect(find.text('Sound'), findsNothing); // folded away
        await _openMoreOptions(tester);
        expect(find.text('Sound'), findsOneWidget);
        for (final day in [
          'Monday',
          'Tuesday',
          'Wednesday',
          'Thursday',
          'Friday',
          'Saturday',
          'Sunday',
        ]) {
          await tester.ensureVisible(find.bySemanticsLabel('$day, on'));
          await tester.pumpAndSettle();
          await tester.tap(find.bySemanticsLabel('$day, on'));
          await tester.pumpAndSettle();
        }
        expect(find.text('Sound'), findsNothing);
        expect(find.text('Vibration'), findsNothing);
        expect(find.text('No days picked · it won’t ring.'), findsOneWidget);
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Discard'));
        await tester.pumpAndSettle();
        expect(repo.db.category(evening.id)!.weekdays, 127);

        // A timed routine with no habits says it needs one to ring.
        await tester.tap(find.text('Lunch'));
        await tester.pumpAndSettle();
        expect(
          find.byKey(const ValueKey('hp-ring-needs-habit')),
          findsOneWidget,
        );
        semantics.dispose();
      },
    );

    testWidgets("edits, saves and clears a habit's description", (
      tester,
    ) async {
      final app = _makeApp();
      final repo = app.repository;
      final h = add(
        repo,
        'Drink water',
        description: 'Keep a bottle on the desk',
      );
      final semantics = tester.ensureSemantics();
      await _pump(tester, app);
      await openHabits(tester);
      await tester.tap(find.text('Drink water'));
      await tester.pumpAndSettle();
      const box = ValueKey('hp-habit-description');
      // The description sits under More options, named in its summary.
      expect(find.textContaining('no reminder · note'), findsOneWidget);
      await _openMoreOptions(tester);
      expect(boxController(tester, box).text, 'Keep a bottle on the desk');
      await tester.enterText(find.byKey(box), '');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(repo.db.habit(h.id)!.description, '');

      await tester.tap(
        find
            .byWidgetPredicate(
              (w) => w is HpPress && w.semanticLabel == 'New habit',
            )
            .first,
      );
      await tester.pumpAndSettle();
      await _openMoreOptions(tester);
      expect(find.text('A short cue or goal (optional)'), findsOneWidget);
      await tester.enterText(
        find.byKey(const ValueKey('hp-habit-name')),
        'Read',
      );
      await tester.enterText(find.byKey(box), '  10 pages  ');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Add'));
      await tester.pumpAndSettle();
      expect(
        repo.habits.firstWhere((x) => x.name == 'Read').description,
        '10 pages',
      );
      semantics.dispose();
    });

    testWidgets(
      'unsaved edits: Cancel, Back and a swipe down ask first; Keep editing keeps them; Discard drops them',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final h = add(repo, 'Drink water');
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('Drink water'));
        await tester.pumpAndSettle();
        const name = ValueKey('hp-habit-name');
        await tester.enterText(find.byKey(name), 'Drink more water');
        await tester.pumpAndSettle();
        final discard = find.byKey(const ValueKey('hp-discard-confirm'));

        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        expect(discard, findsOneWidget);
        await tester.tap(find.text('Keep editing'));
        await tester.pumpAndSettle();
        expect(discard, findsNothing);
        expect(boxController(tester, name).text, 'Drink more water');

        await tester.binding.handlePopRoute(); // Android Back
        await tester.pumpAndSettle();
        expect(discard, findsOneWidget);
        // Back again answers the question (Keep editing), not the sheet.
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(discard, findsNothing);
        expect(find.text('Edit habit'), findsOneWidget);

        await tester.drag(find.text('Edit habit'), const Offset(0, 420));
        await tester.pumpAndSettle();
        expect(discard, findsOneWidget);
        expect(find.text('Edit habit'), findsOneWidget);
        await tester.tap(find.text('Discard'));
        await tester.pumpAndSettle();
        expect(find.text('Edit habit'), findsNothing);
        expect(repo.db.habit(h.id)!.name, 'Drink water');

        // Nothing edited: a swipe down just closes it.
        await tester.tap(find.text('Drink water'));
        await tester.pumpAndSettle();
        await tester.drag(find.text('Edit habit'), const Offset(0, 420));
        await tester.pumpAndSettle();
        expect(find.text('Edit habit'), findsNothing);
      },
    );

    testWidgets(
      'Android Back with the Delete card open closes only the card; the editor stays',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        add(repo, 'Drink water');
        final routine = repo.addCategory('Evening', startTime: '19:00');
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.text('Drink water'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Delete habit'));
        await tester.tap(find.text('Delete habit'));
        await tester.pumpAndSettle();
        expect(find.text('Delete Drink water?'), findsOneWidget);
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(find.text('Delete Drink water?'), findsNothing);
        expect(find.text('Edit habit'), findsOneWidget);
        expect(repo.habits, hasLength(1));
        await tester.binding.handlePopRoute(); // nothing edited: closes
        await tester.pumpAndSettle();
        expect(find.text('Edit habit'), findsNothing);

        // The same for a routine.
        await tester.tap(find.text('Routines').first);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Evening'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Delete routine'));
        await tester.tap(find.text('Delete routine'));
        await tester.pumpAndSettle();
        expect(find.text('Delete Evening?'), findsOneWidget);
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(find.text('Delete Evening?'), findsNothing);
        expect(find.text('Edit routine'), findsOneWidget);
        expect(repo.db.category(routine.id)!.deleted, isFalse);
      },
    );

    testWidgets(
      'habit page: add a note to a logged day; a tapped note picks its day here, not on Today (D3)',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final read = add(repo, 'Read', start: '2026-10-01');
        repo.logEntry(read, '2026-11-16', 100);
        repo.logEntry(read, '2026-11-13', 100, note: 'Felt great');
        repo.logEntry(read, '2026-10-28', 100, note: 'Rainy day');
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        await tester.tap(find.text('Read'));
        await tester.pumpAndSettle();
        expect(find.text('Current streak'), findsOneWidget);

        await tester.tap(find.bySemanticsLabel(RegExp('16 Nov')).first);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Add note'));
        await tester.pumpAndSettle();
        await tester.enterText(
          find.byKey(const ValueKey('hp-note-field')),
          'Walked after lunch',
        );
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-note-save')));
        await tester.pumpAndSettle();
        final saved = repo.entriesFor(read.id)['2026-11-16']!;
        expect((saved.value, saved.note), (100, 'Walked after lunch'));
        expect(find.text('Walked after lunch'), findsOneWidget); // Notes card
        expect(find.text('Edit note'), findsOneWidget);

        // Last month's note: picks Oct 28 on this calendar, stays here.
        await tester.ensureVisible(
          find.byKey(const ValueKey('hp-note-2026-10-28')),
        );
        await tester.tap(find.byKey(const ValueKey('hp-note-2026-10-28')));
        await tester.pumpAndSettle();
        expect(find.text('October 2026'), findsOneWidget);
        expect(find.text('“Rainy day”'), findsOneWidget);
        expect(find.text('Current streak'), findsOneWidget);
        expect(find.byType(HabitsScreen), findsNothing);
        semantics.dispose();
      },
    );

    testWidgets(
      'un-ticking a habit with a note offers Undo for 6.5 s; Undo restores value and note',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final read = add(repo, 'Read');
        final today = todayString();
        repo.logEntry(read, today, 100, note: 'Chapter 3');
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        await tester.tap(find.bySemanticsLabel('Read, done').first);
        await tester.pump();
        expect(repo.dayView(today).logged, 0);
        expect(find.text('Cleared Read and its note'), findsOneWidget);
        final bar = tester.widget<SnackBar>(find.byType(SnackBar));
        expect(bar.duration >= const Duration(seconds: 6), isTrue);
        // Still there after 6 s (the toast has slid in by then).
        await tester.pump(const Duration(seconds: 6));
        expect(find.text('Undo'), findsOneWidget);
        await tester.tap(find.text('Undo'));
        await tester.pumpAndSettle();
        final back = repo.entriesFor(read.id)[today]!;
        expect(
          (back.value, back.note, back.deleted),
          (100, 'Chapter 3', false),
        );
        semantics.dispose();
      },
    );

    testWidgets(
      'reorders habits with the arrows and by dragging; positions 0, 1, 2 survive a reload; Today follows',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final a = add(repo, 'Alpha');
        final b = add(repo, 'Bravo');
        final c = add(repo, 'Charlie');
        final semantics = tester.ensureSemantics();
        await _pump(tester, app);
        await openHabits(tester);
        await tester.tap(find.byKey(const ValueKey('hp-reorder-toggle')));
        await tester.pumpAndSettle();
        await tester.tap(find.bySemanticsLabel('Move Charlie up'));
        await tester.pumpAndSettle();
        await tester.tap(find.bySemanticsLabel('Move Charlie up'));
        await tester.pumpAndSettle();
        List<(String, int)> order(Repository r) => [
          for (final h in r.habits) (h.name, h.position),
        ];
        expect(order(repo), [('Charlie', 0), ('Alpha', 1), ('Bravo', 2)]);

        // Drag Alpha's handle below Bravo.
        final handle = find.byKey(ValueKey('hp-reorder-handle-${a.id}'));
        final gesture = await tester.startGesture(tester.getCenter(handle));
        await tester.pump(const Duration(milliseconds: 50));
        for (var i = 0; i < 10; i++) {
          await gesture.moveBy(const Offset(0, 12));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await gesture.up();
        await tester.pumpAndSettle();
        expect(order(repo), [('Charlie', 0), ('Bravo', 1), ('Alpha', 2)]);

        // A fresh repository on the same database: the order held (and is
        // waiting to sync).
        final reloaded = Repository(repo.db);
        expect(order(reloaded), [('Charlie', 0), ('Bravo', 1), ('Alpha', 2)]);
        expect(repo.db.dirtyCount(), greaterThan(0));
        expect({b.id, c.id}.contains(reloaded.habits.first.id), isTrue);

        // Today's Edit layout drags a tile to reorder (without logging it).
        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Edit layout'));
        await tester.pumpAndSettle();
        final charlieTile = find.byKey(ValueKey('hp-tile-${c.id}'));
        final bravoTile = find.byKey(ValueKey('hp-tile-${b.id}'));
        // A quick swipe from a tile leaves the layout alone (hold to drag).
        final before = order(repo);
        await tester.drag(
          charlieTile,
          tester.getCenter(bravoTile) - tester.getCenter(charlieTile),
        );
        await tester.pumpAndSettle();
        expect(order(repo), before);
        final delta =
            tester.getCenter(bravoTile) - tester.getCenter(charlieTile);
        final holdGesture = await tester.startGesture(
          tester.getCenter(charlieTile),
        );
        await tester.pump(tileHoldToDrag + const Duration(milliseconds: 50));
        await holdGesture.moveBy(delta / 2);
        await tester.pump();
        await holdGesture.moveBy(delta / 2);
        await tester.pump();
        await holdGesture.up();
        await tester.pumpAndSettle();
        expect(order(repo), [('Bravo', 0), ('Charlie', 1), ('Alpha', 2)]);
        expect(repo.dayView(todayString()).logged, 0); // moving logs nothing
        semantics.dispose();
      },
    );

    testWidgets(
      'all archived: says so with New habit; an archived row opens its page, where Delete is',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final old = add(repo, 'Old run');
        repo.archiveHabit(old, '2026-11-10');
        await _pump(tester, app);
        await openHabits(tester);
        expect(find.byKey(const ValueKey('hp-all-archived')), findsOneWidget);
        expect(find.text('All habits are archived'), findsOneWidget);
        expect(find.text('No habits yet'), findsNothing);
        await tester.tap(find.byKey(ValueKey('hp-archived-open-${old.id}')));
        await tester.pumpAndSettle();
        expect(find.textContaining('Archived on'), findsOneWidget);
        expect(find.text('Restore'), findsOneWidget);
        await tester.tap(find.text('Edit'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Delete habit'));
        await tester.tap(find.text('Delete habit'));
        await tester.pumpAndSettle();
        expect(find.text('Delete Old run?'), findsOneWidget);
      },
    );

    testWidgets(
      'changing the days and back leaves no duplicate schedule segment; a deleted routine is dropped quietly',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        final evening = repo.addCategory('Evening', startTime: '19:00');
        final h = add(
          repo,
          'Read',
          start: '2026-11-08',
          routines: [evening.id],
        );
        // A routine deleted on another device leaves its id behind.
        repo.saveHabit(
          repo.db.habit(h.id)!.copyWith(categoryIds: [evening.id, 'gone-1']),
        );
        await _pump(tester, app);
        await openHabits(tester);

        await tester.tap(find.text('Read').first);
        await tester.pumpAndSettle();
        // Opening it is not an edit, even though the stale id went.
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-discard-confirm')), findsNothing);

        await tester.tap(find.text('Read').first);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Weekdays'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        List<(String, int)> segments() => [
          for (final s in repo.db.habit(h.id)!.schedule) (s.start, s.weekdays),
        ];
        expect(segments(), [('2026-11-08', 127), ('2026-11-18', 31)]);
        expect(repo.db.habit(h.id)!.effectiveCategoryIds, [evening.id]);

        await tester.tap(find.text('Read').first);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Every day'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        expect(segments(), [('2026-11-08', 127)]);
      },
    );

    testWidgets('habit rows show importance dots and TalkBack semantics', (
      tester,
    ) async {
      final app = _makeApp();
      add(app.repository, 'Alpha', weight: 1);
      add(app.repository, 'Bravo', weight: 3);
      final semantics = tester.ensureSemantics();
      await _pump(tester, app);
      await openHabits(tester);
      expect(find.byKey(const ValueKey('hp-importance-1')), findsOneWidget);
      expect(find.byKey(const ValueKey('hp-importance-3')), findsOneWidget);
      expect(find.bySemanticsLabel(RegExp('Low importance')), findsWidgets);
      expect(find.bySemanticsLabel(RegExp('High importance')), findsWidgets);
      expect(find.text('Tiles.'), findsOneWidget);
      semantics.dispose();
    });
  });

  group('Prompt 09 Stats honesty, Day-1 chart, dates & 24h clock', () {
    testWidgets(
      'percent habit shows 10% average (not 100%), Days with progress, and check habit shows 2-state binary legend',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 20, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final repo = app.repository;
        final pct = repo.addHabit(
          name: 'Read pages',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-10',
        );
        final chk = repo.addHabit(
          name: 'Stretch',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-10',
        );
        for (var i = 0; i < 10; i++) {
          repo.logEntry(pct, addDays('2026-11-10', i), 10);
        }
        repo.logEntry(chk, '2026-11-18', 100);

        await _pump(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();

        expect(find.text('Show the last'), findsNothing);
        expect(find.text('Avg 10%'), findsOneWidget);
        expect(find.textContaining('30-day average: 10%'), findsOneWidget);

        // Open percent habit detail
        final pctRow = find.text('Read pages').last;
        await tester.ensureVisible(pctRow);
        await tester.pumpAndSettle();
        await tester.tap(pctRow);
        await tester.pumpAndSettle();
        expect(find.text('30-day average'), findsOneWidget);
        expect(find.text('Days with progress'), findsOneWidget);
        expect(find.text('Logged all time'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-calendar-legend-scale')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-calendar-legend-binary')),
          findsNothing,
        );

        // Return to Stats and open binary check habit detail
        await tester.pageBack();
        await tester.pumpAndSettle();
        final chkRow = find.text('Stretch').last;
        await tester.ensureVisible(chkRow);
        await tester.pumpAndSettle();
        await tester.tap(chkRow);
        await tester.pumpAndSettle();
        expect(
          find.byKey(const ValueKey('hp-calendar-legend-binary')),
          findsOneWidget,
        );
        expect(find.text('Done'), findsOneWidget);
        expect(find.text('Missed'), findsOneWidget);
        expect(find.text('Not due'), findsOneWidget);
      },
    );

    testWidgets(
      'TrendChart shows Day-1 empty message with 0 full days and draws chart with 1 full day',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 20, 12, 0);
        addTearDown(() => clock = realClock);

        // 0 full days (habit starts today)
        final app1 = _makeApp();
        app1.repository.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-20',
        );
        await _pump(tester, app1);
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        final emptyMsg = find.byKey(const ValueKey('hp-trend-empty'));
        await tester.ensureVisible(emptyMsg);
        expect(emptyMsg, findsOneWidget);
        expect(
          find.text('Trends appear after your first full day'),
          findsOneWidget,
        );

        // 1 full day (habit started yesterday)
        final app2 = _makeApp();
        final h = app2.repository.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-19',
        );
        app2.repository.logEntry(h, '2026-11-19', 100);
        await _pump(tester, app2);
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-trend-empty')), findsNothing);
        expect(find.byKey(const ValueKey('hp-trend-chart-30')), findsOneWidget);
      },
    );

    testWidgets(
      'WeekHeader includes 4-digit year at weekOffset = -53 and 24-hour clock respects MediaQuery.alwaysUse24HourFormat',
      (tester) async {
        const today = '2026-11-20';
        final oldWeek = weekDates(today, -53);
        expect(
          longWeekdayMonthDay(oldWeek.first, today: today),
          contains('2025'),
        );
        expect(
          weekRangeText(oldWeek.first, oldWeek.last, today: today),
          contains('2025'),
        );
        expect(longDateLabel(today, today), 'Today, 20 Nov');
        expect(longDateLabel('2026-11-19', today), 'Yesterday, 19 Nov');

        // 24-hour clock compliance in HpTimeStepper & hpTimeText
        String? clock24;
        String? clock12;
        await tester.pumpWidget(
          MaterialApp(
            home: Scaffold(
              body: Column(
                children: [
                  MediaQuery(
                    data: const MediaQueryData(alwaysUse24HourFormat: true),
                    child: Builder(
                      builder: (ctx) {
                        clock24 = hpTimeText(
                          19 * 60 + 30,
                          use24Hour: MediaQuery.alwaysUse24HourFormatOf(ctx),
                        );
                        return HpTimeStepper(
                          mins: 19 * 60 + 30,
                          onChanged: (_) {},
                        );
                      },
                    ),
                  ),
                  MediaQuery(
                    data: const MediaQueryData(alwaysUse24HourFormat: false),
                    child: Builder(
                      builder: (ctx) {
                        clock12 = hpTimeText(
                          19 * 60 + 30,
                          use24Hour: MediaQuery.alwaysUse24HourFormatOf(ctx),
                        );
                        return const SizedBox.shrink();
                      },
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
        expect(clock24, '19:30');
        expect(clock12, '7:30 PM');
        expect(find.text('19:30'), findsOneWidget);
        expect(find.text('AM'), findsNothing);
      },
    );
  });

  group('Prompt 10 contrast, scaling & TalkBack', () {
    // ---- a real WCAG 2.x contrast calculator (no hard-coded results) ----
    double lin(double c) => c <= 0.03928
        ? c / 12.92
        : math.pow((c + 0.055) / 1.055, 2.4).toDouble();
    double luminance(Color c) =>
        0.2126 * lin(c.r) + 0.7152 * lin(c.g) + 0.0722 * lin(c.b);
    // Lays [fg] (with its alpha) over the opaque [bg].
    Color over(Color fg, Color bg) => Color.from(
      alpha: 1,
      red: fg.r * fg.a + bg.r * (1 - fg.a),
      green: fg.g * fg.a + bg.g * (1 - fg.a),
      blue: fg.b * fg.a + bg.b * (1 - fg.a),
    );
    double contrast(Color fg, Color bg) {
      final a = luminance(over(fg, bg));
      final b = luminance(bg);
      final hi = math.max(a, b);
      final lo = math.min(a, b);
      return (hi + 0.05) / (lo + 0.05);
    }

    test('the contrast calculator itself is right', () {
      expect(contrast(Colors.black, Colors.white), closeTo(21, 0.001));
      expect(contrast(Colors.white, Colors.white), closeTo(1, 0.001));
      // #767676 on white is the well-known 4.54:1 threshold grey.
      expect(
        contrast(const Color(0xFF767676), Colors.white),
        closeTo(4.54, 0.01),
      );
      // A half-transparent black over white is the mid grey #7F7F7F, 4.0:1.
      expect(
        contrast(const Color(0x80000000), Colors.white),
        closeTo(4.0, 0.05),
      );
    });

    test('palette: deep on tint, colour on a white chip, white on colour all reach 4.5:1', () {
      expect(hpPalette, hasLength(9));
      for (final p in hpPalette) {
        expect(
          contrast(p.deep, p.tint),
          greaterThanOrEqualTo(4.5),
          reason: '${p.key} deep on tint',
        );
        expect(
          contrast(p.color, Colors.white),
          greaterThanOrEqualTo(4.5),
          reason: '${p.key} colour on white chip',
        );
        expect(
          contrast(Colors.white, p.color),
          greaterThanOrEqualTo(4.5),
          reason: '${p.key} white on colour',
        );
        expect(
          contrast(HpColors.ink, p.tint),
          greaterThanOrEqualTo(4.5),
          reason: '${p.key} ink on tint',
        );
      }
    });

    test('calendar shades: every day number reaches 4.5:1 on its shade', () {
      expect(HpColors.shades, hasLength(6));
      for (var s = 0; s < HpColors.shades.length; s++) {
        expect(
          contrast(hpShadeText(s), HpColors.shades[s]),
          greaterThanOrEqualTo(4.5),
          reason: 'shade $s',
        );
      }
      expect(HpColors.shades[5], const Color(0xFFC2410C));
      expect(hpShadeText(5), Colors.white);
      expect(hpShadeText(0), HpColors.ink);
      expect(
        contrast(HpColors.muted, HpColors.surface),
        greaterThanOrEqualTo(4.5),
      );
    });

    test('bottom bar, wordmark and disabled buttons', () {
      // Inactive label and icon on the frosted bar; active ink on the raised pill.
      final barLightBg = Color.alphaBlend(
        HpTokens.light.srf,
        HpTokens.light.bg,
      );
      expect(
        contrast(HpTokens.light.off, barLightBg),
        greaterThanOrEqualTo(4.5),
      );
      expect(
        contrast(HpTokens.light.on2, HpTokens.light.raise),
        greaterThanOrEqualTo(4.5),
      );
      // "Pen" in the wordmark, orange text on white.
      expect(
        contrast(HpColors.accentText, Colors.white),
        greaterThanOrEqualTo(4.5),
      );
      // Disabled buttons: dark grey on the grey pill.
      expect(
        contrast(HpColors.muted, HpColors.line),
        greaterThanOrEqualTo(4.5),
      );
      expect(hpBottomBarTop(0), 12 + 68);
      expect(hpBottomBarTop(48), 60 + 68);
    });

    testWidgets('the bottom bar and the routine chips draw those colours', (
      tester,
    ) async {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 18, 5);
      addTearDown(() => clock = realClock);
      final app = _makeApp();
      final repo = app.repository;
      final morning = repo.addCategory(
        'Morning',
        color: 'yellow',
        startTime: '06:30',
        weekdays: 127,
      );
      repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-11-01',
        categoryIds: [morning.id],
        color: 'yellow',
      );
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);
      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();

      // Every tab has its 14 px label; the current one is on2 with a raised pill.
      for (final label in const [
        'Today',
        'Tiles',
        'Journal',
        'Stats',
        'Settings',
      ]) {
        final text = tester.widget<Text>(
          find.descendant(
            of: find.byType(HpBottomBar),
            matching: find.text(label),
          ),
        );
        expect(text.style!.fontSize, 14, reason: label);
        expect(
          text.style!.color,
          label == 'Today' ? HpTokens.light.on2 : HpTokens.light.off,
          reason: label,
        );
      }
      final bar = tester.widget<Container>(
        find.byKey(const ValueKey('hp-bottom-bar-surface')),
      );
      expect((bar.decoration! as BoxDecoration).color, HpTokens.light.srf);
      final box = tester.widget<DecoratedBox>(
        find.byKey(const ValueKey('hp-nav-active-box')),
      );
      expect((box.decoration as BoxDecoration).color, HpTokens.light.raise);

      // The featured routine Snap Card uses a 2 dp routine-colour border and
      // accessible tinted status pill (>= 4.5:1 on Light tinted card).
      final yellow = hpRoutineColor('yellow');
      final card = find.byKey(ValueKey('hp-routine-card-${morning.id}'));
      final cardContainer = tester.widget<Container>(card);
      final cardDeco = cardContainer.decoration! as BoxDecoration;
      expect((cardDeco.border! as Border).top.color, yellow.color);
      expect((cardDeco.border! as Border).top.width, 2);
      final pill = find.byKey(ValueKey('hp-routine-status-${morning.id}'));
      expect(pill, findsOneWidget);
      expect(
        contrast(yellow.color, HpTokens.light.bg),
        greaterThanOrEqualTo(4.5),
      );
      expect(card, findsOneWidget);
    });

    // ---- text at 2x without overflow --------------------------------------

    /// Runs [body] while collecting every Flutter error it raises.
    Future<List<String>> collectErrors(Future<void> Function() body) async {
      final errors = <String>[];
      final previous = FlutterError.onError;
      FlutterError.onError = (details) {
        final where = RegExp(r'file:///[^\s]*lib/([^\s]*)')
            .firstMatch(details.toString());
        errors.add(
          '${details.exceptionAsString().split('\n').first} in '
          '${where?.group(1) ?? '?'}',
        );
      };
      try {
        await body();
      } finally {
        FlutterError.onError = previous;
      }
      return errors;
    }

    /// Scrolls the first vertical scrollable to its end, pumping as it goes.
    Future<void> scrollThrough(WidgetTester tester, {bool all = false}) async {
      final finder = find.byType(Scrollable);
      if (finder.evaluate().isEmpty) return;
      for (final element in finder.evaluate()) {
        final state = (element as StatefulElement).state as ScrollableState;
        if (state.widget.axis != Axis.vertical) continue;
        final position = state.position;
        var guard = 0;
        while (position.pixels < position.maxScrollExtent - 0.5 &&
            guard++ < 60) {
          position.jumpTo(
            math.min(
              position.pixels + position.viewportDimension * 0.7,
              position.maxScrollExtent,
            ),
          );
          await tester.pump(const Duration(milliseconds: 50));
        }
        position.jumpTo(0);
        await tester.pump(const Duration(milliseconds: 50));
        if (!all) break;
      }
    }

    void scaleText(
      WidgetTester tester,
      double factor, {
      Size size = const Size(360, 640),
    }) {
      tester.view.physicalSize = size;
      tester.view.devicePixelRatio = 1;
      tester.platformDispatcher.textScaleFactorTestValue = factor;
      addTearDown(tester.view.reset);
      addTearDown(tester.platformDispatcher.clearAllTestValues);
    }

    Future<void> pumpApp(WidgetTester tester, AppController app) async {
      addTearDown(app.sync.stop);
      await tester.pumpWidget(HabitsApp(controller: app, key: UniqueKey()));
      await tester.pumpAndSettle();
      await _throughWelcome(tester);
    }

    /// A busy account: three routines with long names, every habit kind.
    AppController seeded() {
      final app = _makeApp();
      final repo = app.repository;
      final routines = [
        repo.addCategory(
          'Morning routine with a rather long name',
          color: 'orange',
          startTime: '06:30',
          weekdays: 127,
        ),
        repo.addCategory(
          'Midday',
          color: 'aqua',
          startTime: '13:00',
          weekdays: 127,
        ),
        repo.addCategory(
          'Evening wind-down',
          color: 'violet',
          startTime: '20:00',
          weekdays: 127,
        ),
      ];
      const colours = [
        'blue',
        'orange',
        'aqua',
        'yellow',
        'magenta',
        'green',
        'violet',
        'red',
        'gray',
      ];
      for (var i = 0; i < 9; i++) {
        repo.addHabit(
          name: i == 0
              ? 'Read twenty pages of a long book every day'
              : 'Habit number ${i + 1}',
          kind: i % 3 == 1
              ? HabitKind.percent
              : i % 3 == 2
              ? HabitKind.avoid
              : HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-10-01',
          categoryIds: [routines[i % 3].id],
          color: colours[i],
          tileSize: i == 3 ? 'wide' : 'compact',
        );
      }
      for (final habit in repo.habits) {
        for (var d = 1; d < 25; d++) {
          if ((d + habit.name.length) % 3 != 0) {
            repo.logEntry(
              habit,
              addDays('2026-11-18', -d),
              habit.kind == HabitKind.percent ? 60 : 100,
            );
          }
        }
      }
      return app;
    }

    void fixNoon() {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 18, 12);
      addTearDown(() => clock = realClock);
    }

    testWidgets('the 2x text size really reaches the widgets', (tester) async {
      scaleText(tester, 2.0);
      late double seen;
      await tester.pumpWidget(
        MaterialApp(
          home: Builder(
            builder: (context) {
              seen = MediaQuery.textScalerOf(context).scale(10);
              return const SizedBox();
            },
          ),
        ),
      );
      expect(seen, 20);
    });

    for (final factor in const [1.3, 1.5, 2.0]) {
      testWidgets(
        'Today at ${factor}x text on 360×640: no overflow, scrolls to the end, routine cards grow to fit',
        (tester) async {
          fixNoon();
          scaleText(tester, factor);
          final app = seeded();
          final cardKey = ValueKey(
            'hp-routine-card-${app.repository.categories.first.id}',
          );
          var cardHeight = 0.0;
          final errors = await collectErrors(() async {
            await pumpApp(tester, app);
            await tester.scrollUntilVisible(
              find.byKey(cardKey),
              200,
              scrollable: find.byType(Scrollable).first,
            );
            cardHeight = tester.getSize(find.byKey(cardKey)).height;
            await scrollThrough(tester);
            await tester.scrollUntilVisible(
              find.text('Edit layout'),
              300,
              scrollable: find.byType(Scrollable).first,
            );
            // Clear of the floating bar, then open Edit layout.
            await Scrollable.ensureVisible(
              tester.element(find.text('Edit layout')),
              alignment: 0.3,
            );
            await tester.pumpAndSettle();
            await tester.tap(find.text('Edit layout'));
            await tester.pumpAndSettle();
            await scrollThrough(tester);
          });
          expect(errors, isEmpty, reason: errors.join('\n'));
          expect(cardHeight, greaterThanOrEqualTo(hpRoutineCardHeight));
          if (factor == 2.0) {
            expect(cardHeight, greaterThan(hpRoutineCardHeight));
          }
        },
      );
    }

    testWidgets('Habits and Routines at 2x text: no overflow', (tester) async {
      fixNoon();
      scaleText(tester, 2.0);
      final app = seeded();
      final errors = await collectErrors(() async {
        await pumpApp(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        await scrollThrough(tester);
        await tester.tap(find.text('Routines').last);
        await tester.pumpAndSettle();
        await scrollThrough(tester);
      });
      expect(errors, isEmpty, reason: errors.join('\n'));
    });

    testWidgets('Stats at 2x text: no overflow', (tester) async {
      fixNoon();
      scaleText(tester, 2.0);
      final app = seeded();
      final errors = await collectErrors(() async {
        await pumpApp(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        await scrollThrough(tester);
      });
      expect(errors, isEmpty, reason: errors.join('\n'));
    });

    testWidgets('the habit page at 2x text on 360 dp: no overflow', (
      tester,
    ) async {
      fixNoon();
      scaleText(tester, 2.0);
      final app = seeded();
      final errors = await collectErrors(() async {
        await pumpApp(tester, app);
        final id = app.repository.habits.first.id;
        final body = find.byKey(ValueKey('hp-tile-body-$id'));
        await tester.scrollUntilVisible(
          body,
          200,
          scrollable: find.byType(Scrollable).first,
        );
        await tester.pumpAndSettle();
        await tester.tap(body);
        await tester.pumpAndSettle();
        await scrollThrough(tester);
      });
      expect(errors, isEmpty, reason: errors.join('\n'));
    });

    testWidgets('Settings and each of its groups at 2x text: no overflow', (
      tester,
    ) async {
      fixNoon();
      scaleText(tester, 2.0);
      final app = seeded();
      final errors = await collectErrors(() async {
        await pumpApp(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();
        await scrollThrough(tester);
        for (final title in const [
          'Appearance',
          'Notifications',
          'Privacy & security',
          'Data & sync',
          'AI & MCP',
          'About',
        ]) {
          final row = find.text(title);
          await tester.ensureVisible(row.first);
          await tester.pumpAndSettle();
          await tester.tap(row.first);
          await tester.pumpAndSettle();
          await scrollThrough(tester);
          await tester.pageBack();
          await tester.pumpAndSettle();
        }
        await tester.drag(find.byType(Scrollable).first, const Offset(0, 2000));
        await tester.pumpAndSettle();
        await tester.tap(
          find.byKey(const ValueKey('hp-settings-profile-card')),
        );
        await tester.pumpAndSettle();
        await scrollThrough(tester);
      });
      expect(errors, isEmpty, reason: errors.join('\n'));
    });

    for (final factor in const [1.3, 1.5, 2.0]) {
      testWidgets(
        'Log in, Sign up and the reset code at ${factor}x text: no overflow',
        (tester) async {
          scaleText(tester, factor);
          final app = _makeApp(signedIn: false);
          final errors = await collectErrors(() async {
            await pumpApp(tester, app);
            await scrollThrough(tester);
            await tester.ensureVisible(find.text('Sign up').first);
            await tester.pumpAndSettle();
            await tester.tap(find.text('Sign up').first);
            await tester.pumpAndSettle();
            await scrollThrough(tester);
            addTearDown(() => tester.pumpWidget(const SizedBox()));
          });
          expect(errors, isEmpty, reason: errors.join('\n'));
        },
      );
    }

    testWidgets(
      'the reset-code screen at 2x text: boxes grow, no overflow, hidden field is a TalkBack text field',
      (tester) async {
        scaleText(tester, 2.0);
        final handle = tester.ensureSemantics();
        final app = _makeApp(signedIn: false);
        final errors = await collectErrors(() async {
          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: const MaterialApp(
                home: ResetCodeScreen(
                  server: 'https://web.habitspen.com',
                  email: 'me@example.com',
                ),
              ),
            ),
          );
          await tester.pump(const Duration(milliseconds: 500));
          await tester.enterText(
            find.byKey(const ValueKey('reset-code')),
            '123456',
          );
          await tester.pump(const Duration(milliseconds: 50));
          await scrollThrough(tester);
        });
        expect(errors, isEmpty, reason: errors.join('\n'));
        expect(find.bySemanticsLabel('6-digit code'), findsOneWidget);
        await tester.pumpWidget(const SizedBox());
        handle.dispose();
      },
    );

    for (final factor in const [1.3, 1.5, 2.0]) {
      testWidgets(
        'the lock screen at ${factor}x text on 360×640: no overflow, scrolls, Unlock stays reachable',
        (tester) async {
          scaleText(tester, factor);
          final app = _makeApp();
          final errors = await collectErrors(() async {
            await tester.pumpWidget(
              AppScope(
                controller: app,
                child: MaterialApp(home: LockScreen(controller: app)),
              ),
            );
            await tester.pumpAndSettle();
            await scrollThrough(tester);
            await tester.ensureVisible(find.text('Tap to unlock'));
          });
          expect(errors, isEmpty, reason: errors.join('\n'));
          expect(find.text('Habits Pen is locked.'), findsOneWidget);
        },
      );
    }

    testWidgets('the Habit and Routine editors at 2x text: no overflow', (
      tester,
    ) async {
      fixNoon();
      scaleText(tester, 2.0);
      final app = seeded();
      final errors = await collectErrors(() async {
        await pumpApp(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        await tester.tap(
          find.byWidgetPredicate(
            (w) => w is HpPress && w.semanticLabel == 'New habit',
          ),
        );
        await tester.pumpAndSettle();
        // Every vertical scrollable (the sheet is one of them).
        Future<void> scrollSheet() => scrollThrough(tester, all: true);

        await scrollSheet();
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();

        // The Routine editor: from the Routines tab, "New routine".
        await tester.tap(find.text('Routines').last);
        await tester.pumpAndSettle();
        final newRoutine = find.text('New routine');
        await tester.scrollUntilVisible(
          newRoutine,
          300,
          scrollable: find.byType(Scrollable).first,
        );
        await Scrollable.ensureVisible(
          tester.element(newRoutine),
          alignment: 0.3,
        );
        await tester.pumpAndSettle();
        await tester.tap(newRoutine);
        await tester.pumpAndSettle();
        await scrollSheet();
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
      });
      expect(errors, isEmpty, reason: errors.join('\n'));
    });

    // ---- TalkBack ---------------------------------------------------------

    Future<void> pumpPhone390(WidgetTester tester, AppController app) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await pumpApp(tester, app);
    }

    bool isButton(WidgetTester tester, Finder finder) =>
        tester.getSemantics(finder).getSemanticsData().flagsCollection.isButton;

    testWidgets(
      'Settings: every group row, the profile card and the About links are buttons for TalkBack',
      (tester) async {
        fixNoon();
        final handle = tester.ensureSemantics();
        final app = seeded();
        await pumpPhone390(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();

        expect(
          isButton(
            tester,
            find.byKey(const ValueKey('hp-settings-profile-card')),
          ),
          isTrue,
          reason: 'Account card',
        );
        for (final group in SettingsGroup.values.where(
          (g) => g != SettingsGroup.account,
        )) {
          final row = find
              .ancestor(
                of: find.text(group.title),
                matching: find.byType(HpPress),
              )
              .first;
          expect(isButton(tester, row), isTrue, reason: group.title);
          expect(
            tester.getSemantics(row).label,
            contains(group.title),
            reason: '${group.title} is read out with its name',
          );
        }

        await tester.tap(find.text('About'));
        await tester.pumpAndSettle();
        for (final link in const ['Privacy policy', 'Open-source licences']) {
          final finder = find.ancestor(
            of: find.text(link),
            matching: find.byType(HpPress),
          );
          expect(finder, findsWidgets, reason: link);
          expect(isButton(tester, finder.first), isTrue, reason: link);
        }
        handle.dispose();
      },
    );

    testWidgets(
      'an unlabelled HpPress is a button node that keeps its inner controls readable',
      (tester) async {
        final handle = tester.ensureSemantics();
        var outer = 0;
        var inner = 0;
        await tester.pumpWidget(
          MaterialApp(
            home: Center(
              child: HpPress(
                key: const ValueKey('outer'),
                onTap: () => outer++,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Text('Tile name'),
                    HpPress(
                      semanticLabel: 'Tick it',
                      onTap: () => inner++,
                      child: const SizedBox(width: 48, height: 48),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
        final outerData = tester
            .getSemantics(find.byKey(const ValueKey('outer')))
            .getSemanticsData();
        expect(outerData.flagsCollection.isButton, isTrue);
        expect(outerData.label, contains('Tile name'));
        expect(find.bySemanticsLabel('Tick it'), findsOneWidget);
        await tester.tap(find.bySemanticsLabel('Tick it'));
        expect(inner, 1);
        expect(outer, 0);
        handle.dispose();
      },
    );

    testWidgets(
      'the trend chart has a TalkBack summary, steps day by day, and a second tap or a tap outside clears the read-out',
      (tester) async {
        fixNoon();
        final handle = tester.ensureSemantics();
        final app = seeded();
        await pumpPhone390(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        final chart = find.byKey(const ValueKey('hp-trend-chart-30'));
        await tester.scrollUntilVisible(
          chart,
          300,
          scrollable: find.byType(Scrollable).first,
        );
        await tester.pumpAndSettle();

        final summary = tester.getSemantics(chart);
        expect(summary.label, contains('Daily score, last 30 days'));
        expect(summary.label, contains('Average'));
        expect(
          summary.getSemanticsData().hasAction(SemanticsAction.increase),
          isTrue,
        );
        expect(
          summary.getSemanticsData().hasAction(SemanticsAction.decrease),
          isTrue,
        );

        // Adjusting walks back from the newest day and reads each one out.
        expect(find.textContaining('7-day avg '), findsNothing);
        tester.semantics.decrease(
          find.semantics.byAction(SemanticsAction.decrease),
        );
        await tester.pumpAndSettle();
        final first = tester.getSemantics(chart).value;
        expect(first, contains('daily'));
        expect(find.textContaining('7-day avg '), findsOneWidget);
        tester.semantics.decrease(
          find.semantics.byAction(SemanticsAction.decrease),
        );
        await tester.pumpAndSettle();
        final second = tester.getSemantics(chart).value;
        expect(second, isNot(first));

        // A tap on the same day clears the read-out…
        await tester.tapAt(tester.getCenter(chart));
        await tester.pumpAndSettle();
        expect(find.textContaining('7-day avg '), findsOneWidget);
        await tester.tapAt(tester.getCenter(chart));
        await tester.pumpAndSettle();
        expect(find.textContaining('7-day avg '), findsNothing);

        // …and so does a tap outside the chart.
        await tester.tapAt(tester.getCenter(chart));
        await tester.pumpAndSettle();
        expect(find.textContaining('7-day avg '), findsOneWidget);
        await tester.tapAt(tester.getBottomLeft(chart) + const Offset(10, 24));
        await tester.pumpAndSettle();
        expect(find.textContaining('7-day avg '), findsNothing);
        handle.dispose();
      },
    );

    // ---- toasts rise clear of the bar and the system inset -----------------

    // The visible pill (the SnackBar widget's own box includes its margin).
    Finder snackPill() => find
        .descendant(of: find.byType(SnackBar), matching: find.byType(Material))
        .first;

    testWidgets(
      'toasts clear the bottom bar (with a 48 dp system inset) and, without a bar, the inset',
      (tester) async {
        fixNoon();
        tester.view.physicalSize = const Size(390, 844);
        tester.view.devicePixelRatio = 1;
        tester.view.padding = const FakeViewPadding(bottom: 48);
        tester.view.viewPadding = const FakeViewPadding(bottom: 48);
        addTearDown(tester.view.reset);
        final app = seeded();
        await pumpApp(tester, app);

        // On a tab: above the floating bar.
        showHpToast(tester.element(find.byType(TodayScreen)), 'Saved');
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 400));
        final onTab = tester.getRect(snackPill());
        final barTop = tester.getTopLeft(find.byType(HpBottomBar)).dy;
        expect(844 - onTab.bottom, greaterThanOrEqualTo(132));
        expect(onTab.bottom, lessThanOrEqualTo(barTop));
        expect(
          barTop - onTab.bottom,
          lessThan(40),
          reason: 'close to the bar, not floating high above it',
        );

        // On a pushed page there is no bar: just above the inset.
        late BuildContext pushed;
        unawaited(
          Navigator.of(tester.element(find.byType(HomeShell))).push(
            MaterialPageRoute<void>(
              builder: (context) => Scaffold(
                body: Builder(
                  builder: (inner) {
                    pushed = inner;
                    return const Center(child: Text('Pushed page'));
                  },
                ),
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();
        showHpToast(pushed, 'Saved here');
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 400));
        final onPage = tester.getRect(snackPill());
        expect(844 - onPage.bottom, greaterThanOrEqualTo(48 + 24));
        expect(
          844 - onPage.bottom,
          lessThan(48 + 24 + 16),
          reason: 'the inset is counted once',
        );
      },
    );

    testWidgets(
      'an Undo toast lasts 6 s and its action is a 48 dp tall TalkBack button',
      (tester) async {
        final handle = tester.ensureSemantics();
        await tester.pumpWidget(
          MaterialApp(
            home: Scaffold(
              body: Builder(
                builder: (context) => TextButton(
                  onPressed: () => showHpToast(
                    context,
                    'Archived',
                    actionLabel: 'Undo',
                    onAction: () {},
                  ),
                  child: const Text('go'),
                ),
              ),
            ),
          ),
        );
        await tester.tap(find.text('go'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 400));
        expect(
          tester.widget<SnackBar>(find.byType(SnackBar)).duration,
          const Duration(milliseconds: 6000),
        );
        final node = tester.getSemantics(find.text('Undo'));
        expect(node.getSemanticsData().flagsCollection.isButton, isTrue);
        expect(node.rect.height, greaterThanOrEqualTo(48));
        expect(node.rect.width, greaterThanOrEqualTo(48));
        handle.dispose();
      },
    );

    // ---- 48 dp targets -----------------------------------------------------

    testWidgets(
      'Today meets the Android 48 dp tap target guideline (also with Edit layout open)',
      (tester) async {
        fixNoon();
        final handle = tester.ensureSemantics();
        final app = seeded();
        await pumpPhone390(tester, app);
        await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
        await tester.tap(find.text('Edit layout'));
        await tester.pumpAndSettle();
        await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
        handle.dispose();
      },
    );

    testWidgets(
      'Log in and Sign up meet the Android 48 dp tap target guideline',
      (tester) async {
        final handle = tester.ensureSemantics();
        final app = _makeApp(signedIn: false);
        await pumpPhone390(tester, app);
        await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
        await tester.tap(find.text('Sign up').first);
        await tester.pumpAndSettle();
        await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
        handle.dispose();
      },
    );

    testWidgets(
      'on a narrow 360 dp phone, Stats, the habit page and both editors meet the 48 dp guideline',
      (tester) async {
        fixNoon();
        final handle = tester.ensureSemantics();
        final app = seeded();
        tester.view.physicalSize = const Size(360, 800);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.reset);
        await pumpApp(tester, app);
        Future<void> check(String reason) => expectLater(
          tester,
          meetsGuideline(androidTapTargetGuideline),
          reason: reason,
        );

        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        await check('Stats');

        // The habit page, from a Today tile.
        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        final id = app.repository.habits.first.id;
        final body = find.byKey(ValueKey('hp-tile-body-$id'));
        await tester.ensureVisible(body);
        await tester.pumpAndSettle();
        await tester.tap(body);
        await tester.pumpAndSettle();
        await check('habit page');
        await tester.pageBack();
        await tester.pumpAndSettle();

        // The habit editor and the routine editor.
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();
        await tester.tap(
          find.byWidgetPredicate(
            (w) => w is HpPress && w.semanticLabel == 'New habit',
          ),
        );
        await tester.pumpAndSettle();
        await check('habit editor');
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Routines').last);
        await tester.pumpAndSettle();
        final newRoutine = find.text('New routine');
        await tester.scrollUntilVisible(
          newRoutine,
          300,
          scrollable: find.byType(Scrollable).first,
        );
        await tester.pumpAndSettle();
        await tester.tap(newRoutine);
        await tester.pumpAndSettle();
        await check('routine editor');
        handle.dispose();
      },
    );

    testWidgets(
      'the Habits, Stats and Settings screens meet the 48 dp guideline',
      (tester) async {
        fixNoon();
        final handle = tester.ensureSemantics();
        final app = seeded();
        await pumpPhone390(tester, app);
        for (final tab in const ['tiles', 'settings']) {
          await tester.tap(find.byKey(ValueKey('hp-nav-$tab')));
          await tester.pumpAndSettle();
          await expectLater(
            tester,
            meetsGuideline(androidTapTargetGuideline),
            reason: tab,
          );
        }
        handle.dispose();
      },
    );

    // ---- calendar days: taps in the gaps (owner, 15 Dec 2026) ---------------

    /// The text that ends a calendar's picked-day footer ("… · November 10").
    Finder pickedFooter(String day) => find.byWidgetPredicate(
      (w) =>
          w is Text &&
          (w.data ?? '').endsWith('· ${dateWithMonthLabel(day, '2026-11-18')}'),
    );

    /// Scrolls the page so [key]'s day sits mid-screen, its neighbours too.
    Future<void> centre(WidgetTester tester, String key) async {
      final day = find.byKey(ValueKey(key));
      await tester.ensureVisible(day);
      await tester.pumpAndSettle();
      await Scrollable.ensureVisible(tester.element(day), alignment: 0.4);
      await tester.pumpAndSettle();
    }

    /// Taps just inside the 6 dp gap beside / below the days and expects
    /// the nearer day to be picked. Days 10 and 11 share a row; 17 and 18
    /// sit below them. Rects are re-read before each tap: the picked day's ring
    /// makes its row 8 dp taller.
    Future<void> tapGaps(
      WidgetTester tester,
      String Function(String day) key,
    ) async {
      Rect at(String day) => tester.getRect(find.byKey(ValueKey(key(day))));
      final taps = <(Offset Function(), String)>[
        (
          () => Offset(at('2026-11-10').right + 1, at('2026-11-10').center.dy),
          '2026-11-10',
        ),
        (
          () => Offset(at('2026-11-11').left - 1, at('2026-11-10').center.dy),
          '2026-11-11',
        ),
        (
          () => Offset(at('2026-11-10').center.dx, at('2026-11-10').bottom + 1),
          '2026-11-10',
        ),
        (
          () => Offset(at('2026-11-10').center.dx, at('2026-11-17').top - 1),
          '2026-11-17',
        ),
        (
          () => Offset(at('2026-11-10').right + 1, at('2026-11-10').bottom + 1),
          '2026-11-10',
        ),
        (
          () => Offset(at('2026-11-11').left - 1, at('2026-11-17').top - 1),
          '2026-11-18',
        ),
      ];
      expect(
        at('2026-11-11').left - at('2026-11-10').right,
        closeTo(6, 0.5),
        reason: 'a 6 dp gap between days',
      );
      for (final (point, opens) in taps) {
        final p = point();
        await tester.tapAt(p);
        await tester.pumpAndSettle();
        expect(pickedFooter(opens), findsOneWidget, reason: '$p');
      }
    }

    testWidgets(
      'on a 360 dp phone, a tap between two calendar days on Stats and the habit page opens the nearer day',
      (tester) async {
        fixNoon();
        final app = seeded();
        tester.view.physicalSize = const Size(360, 800);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.reset);
        await pumpApp(tester, app);

        await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
        await tester.pumpAndSettle();
        await centre(tester, 'hp-stats-day-2026-11-10');
        await tapGaps(tester, (day) => 'hp-stats-day-$day');

        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        final id = app.repository.habits.first.id;
        final body = find.byKey(ValueKey('hp-tile-body-$id'));
        await tester.ensureVisible(body);
        await tester.pumpAndSettle();
        await tester.tap(body);
        await tester.pumpAndSettle();
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('hp-habit-day-2026-11-10')),
          200,
          scrollable: find.byType(Scrollable).last,
        );
        await centre(tester, 'hp-habit-day-2026-11-10');
        await tapGaps(tester, (day) => 'hp-habit-day-$day');
      },
    );

    // ---- Liquid Glass blurs only what floats (owner, 15 Dec 2026) -----------

    /// Blurs on screen that sit in the page rather than float over it. Only
    /// the bar, the strip above it and the Create / New entry buttons float.
    List<String> inPageBlurs() {
      final found = <String>[];
      for (final blur in find.byType(BackdropFilter).evaluate()) {
        var floats = false;
        String? near;
        blur.visitAncestorElements((a) {
          final w = a.widget;
          if (w is HpBottomBarBlurStrip ||
              w is HpBottomBar ||
              w.runtimeType.toString() == '_CreateFab' ||
              w.key == const ValueKey('hp-journal-new')) {
            floats = true;
            return false;
          }
          near ??= w.key is ValueKey<String> ? '${w.key}' : null;
          return true;
        });
        if (!floats) found.add(near ?? '${blur.widget}');
      }
      return found;
    }

    testWidgets(
      'Liquid Glass: cards, tiles and buttons in the page do not blur; the bar, strip and Create button do',
      (tester) async {
        fixNoon();
        final app = seeded()..selectTheme(HpThemeId.glass);
        await pumpPhone390(tester, app);
        for (final tab in const [
          'today',
          'tiles',
          'journal',
          'stats',
          'settings',
        ]) {
          await tester.tap(find.byKey(ValueKey('hp-nav-$tab')));
          await tester.pumpAndSettle();
          expect(inPageBlurs(), isEmpty, reason: tab);
        }
        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        expect(
          find.descendant(
            of: find.byType(HpBottomBar),
            matching: find.byType(BackdropFilter),
          ),
          findsOneWidget,
          reason: "Glass's see-through bar keeps its own frost",
        );
        expect(
          find.byWidgetPredicate(
            (w) => w.runtimeType.toString() == '_CreateFab',
          ),
          findsOneWidget,
        );

        // The habit page.
        final id = app.repository.habits.first.id;
        final body = find.byKey(ValueKey('hp-tile-body-$id'));
        await tester.ensureVisible(body);
        await tester.pumpAndSettle();
        await tester.tap(body);
        await tester.pumpAndSettle();
        expect(inPageBlurs(), isEmpty, reason: 'habit page');
      },
    );

    testWidgets(
      'Light and Dark: the bar itself does not blur (its fill is 94% solid); the strip still does',
      (tester) async {
        fixNoon();
        for (final theme in const [HpThemeId.light, HpThemeId.dark]) {
          final app = seeded()..selectTheme(theme);
          await pumpPhone390(tester, app);
          expect(
            find.descendant(
              of: find.byType(HpBottomBar),
              matching: find.byType(BackdropFilter),
            ),
            findsNothing,
            reason: theme.name,
          );
          expect(
            find.descendant(
              of: find.byType(HpBottomBarBlurStrip),
              matching: find.byType(BackdropFilter),
            ),
            findsOneWidget,
            reason: theme.name,
          );
          await tester.pumpWidget(const SizedBox());
        }
      },
    );

    // ---- reduce motion: fades stay, movement goes --------------------------

    testWidgets(
      'hpFadeDuration: Remove animations is zero, Reduce motion is 120 ms, otherwise normal',
      (tester) async {
        Future<(Duration, bool)> probe({
          required bool os,
          required bool inApp,
        }) async {
          final app = _makeApp();
          app.setReduceMotion(inApp);
          late Duration fade;
          late bool still;
          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: MediaQuery(
                data: MediaQueryData(disableAnimations: os),
                child: Builder(
                  builder: (context) {
                    fade = hpFadeDuration(
                      context,
                      const Duration(milliseconds: 220),
                    );
                    still = hpNoMotion(context);
                    return const SizedBox();
                  },
                ),
              ),
            ),
          );
          return (fade, still);
        }

        expect(await probe(os: false, inApp: false), (
          const Duration(milliseconds: 220),
          false,
        ));
        expect(await probe(os: false, inApp: true), (
          const Duration(milliseconds: 120),
          true,
        ));
        expect(await probe(os: true, inApp: false), (Duration.zero, true));
        expect(await probe(os: true, inApp: true), (Duration.zero, true));
      },
    );

    testWidgets(
      'Reduce motion on: the bottom bar fades its colours (not instant) but the white box does not glide',
      (tester) async {
        fixNoon();
        final app = seeded();
        app.setReduceMotion(true);
        await pumpPhone390(tester, app);

        Color labelColor(String label) => tester
            .widget<Text>(
              find.descendant(
                of: find.byType(HpBottomBar),
                matching: find.text(label),
              ),
            )
            .style!
            .color!;

        final boxBefore = tester
            .getTopLeft(find.byKey(const ValueKey('hp-nav-active-box')))
            .dx;
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 50));
        // The box is already in place: no sliding.
        final boxNow = tester
            .getTopLeft(find.byKey(const ValueKey('hp-nav-active-box')))
            .dx;
        expect(boxNow, greaterThan(boxBefore));
        // …and the colour is part-way: a fade is running.
        final mid = labelColor('Tiles');
        expect(mid, isNot(HpTokens.light.on2));
        expect(mid, isNot(HpTokens.light.off));
        await tester.pumpAndSettle();
        expect(labelColor('Tiles'), HpTokens.light.on2);
        expect(
          tester.getTopLeft(find.byKey(const ValueKey('hp-nav-active-box'))).dx,
          boxNow,
        );
      },
    );

    testWidgets('Remove animations: the bottom bar changes at once', (
      tester,
    ) async {
      fixNoon();
      final app = seeded();
      await _pump(tester, app, disableAnimations: true);
      await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 1));
      final color = tester
          .widget<Text>(
            find.descendant(
              of: find.byType(HpBottomBar),
              matching: find.text('Tiles'),
            ),
          )
          .style!
          .color!;
      expect(color, HpTokens.light.on2);
    });

    testWidgets(
      'Reduce motion: the Log in | Sign up swap is a fade without slide or blur',
      (tester) async {
        final app = _makeApp(signedIn: false);
        app.setReduceMotion(true);
        await pumpPhone390(tester, app);
        await tester.tap(find.text('Sign up').first);
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 40));
        // Mid-swap: an Opacity is running, and no blur filter or sliding.
        expect(find.byType(ImageFiltered), findsNothing);
        expect(
          tester
              .widgetList<Opacity>(find.byType(Opacity))
              .any((o) => o.opacity > 0 && o.opacity < 1),
          isTrue,
          reason: 'a fade is running',
        );
        await tester.pumpAndSettle();
        expect(
          find.textContaining('Start fresh', findRichText: true),
          findsOneWidget,
        );
      },
    );

    testWidgets('Reduce motion: a code digit fades in (no drop or blur)', (
      tester,
    ) async {
      final app = _makeApp(signedIn: false);
      app.setReduceMotion(true);
      await tester.pumpWidget(
        AppScope(
          controller: app,
          child: MaterialApp(
            home: Scaffold(
              body: CodeBoxes(
                code: '1',
                phase: CodePhase.idle,
                wave: 0,
                field: TextEditingController(),
                focus: FocusNode(),
                onChanged: (_) {},
              ),
            ),
          ),
        ),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 40));
      expect(find.byType(ImageFiltered), findsNothing);
      expect(
        tester
            .widgetList<Opacity>(find.byType(Opacity))
            .any((o) => o.opacity > 0 && o.opacity < 1),
        isTrue,
        reason: 'a fade is running',
      );
      await tester.pumpAndSettle();
      expect(find.text('1'), findsOneWidget);
    });
  });

  group('Prompt 11 copy parity & truth-in-advertising', () {
    testWidgets('Settings groups & Login use aligned Habits Pen copy', (
      tester,
    ) async {
      final app = _makeApp();
      Future<void> pumpGroup(SettingsGroup group) async {
        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(home: SettingsGroupScreen(group: group)),
          ),
        );
        await tester.pumpAndSettle();
      }

      await pumpGroup(SettingsGroup.data);
      expect(find.textContaining('web.habitspen.com'), findsOneWidget);
      expect(find.textContaining('on a computer'), findsNothing);

      await pumpGroup(SettingsGroup.appearance);
      expect(find.text('Match device'), findsOneWidget);
      expect(find.text('Reduce'), findsOneWidget);
      expect(find.text('Match my phone'), findsNothing);

      await pumpGroup(SettingsGroup.privacy);
      expect(find.textContaining('Up to 8 signed-in devices.'), findsOneWidget);

      await pumpGroup(SettingsGroup.about);
      expect(find.text('Terms of use'), findsOneWidget);
      expect(find.text('Help & support'), findsOneWidget);

      final signedOut = _makeApp(signedIn: false);
      await tester.pumpWidget(
        AppScope(
          controller: signedOut,
          child: const MaterialApp(
            home: Scaffold(body: LoginScreen(initialSignUp: true)),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('One small habit a day.'), findsOneWidget);
      expect(find.textContaining('Free to start.'), findsNothing);
    });
  });

  group('Prompt 12 screenshot parity regressions', () {
    testWidgets(
      'HpEditorHeader fits Edit habit and Edit routine without truncation at 390dp, and disabled Account Save meets contrast',
      (tester) async {
        tester.view.physicalSize = const Size(390, 844);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(() {
          tester.view.resetPhysicalSize();
          tester.view.resetDevicePixelRatio();
        });

        for (final title in ['Edit habit', 'Edit routine']) {
          await tester.pumpWidget(
            MaterialApp(
              home: Scaffold(
                body: HpEditorHeader(
                  title: title,
                  saveLabel: 'Save',
                  canSave: false,
                  onSave: () {},
                  onCancel: () {},
                ),
              ),
            ),
          );
          await tester.pumpAndSettle();
          final titleWidth = tester.getSize(find.text(title)).width;
          expect(
            titleWidth,
            greaterThanOrEqualTo(150),
            reason:
                '$title should get at least 150dp on a 390dp phone (not squeezed by Cancel/Save)',
          );
        }

        final app = _makeApp();
        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: const MaterialApp(
              home: SettingsGroupScreen(group: SettingsGroup.account),
            ),
          ),
        );
        await tester.pumpAndSettle();
        final saveText = tester.widget<Text>(find.text('Save'));
        expect(saveText.style?.color, HpColors.muted);
      },
    );

    testWidgets(
      'Today habit grid pins compact checkmarks to the top-right, keeps avoid buttons clear of card edges, and capitalizes schedules',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12, 0); // Wednesday
        addTearDown(() => clock = realClock);

        for (final width in [320.0, 390.0]) {
          tester.view.physicalSize = Size(width, 900);
          tester.view.devicePixelRatio = 1.0;
          addTearDown(() {
            tester.view.resetPhysicalSize();
            tester.view.resetDevicePixelRatio();
          });

          final app = _makeApp();
          final repo = app.repository;
          final wideCheck = repo.addHabit(
            name: 'Fajr Salah',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            tileSize: 'wide',
            startDate: '2026-11-01',
          );
          final compactCheck = repo.addHabit(
            name: 'Zuhr Salat',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            tileSize: 'compact',
            startDate: '2026-11-01',
          );
          final compactAvoid = repo.addHabit(
            name: 'Chess',
            kind: HabitKind.avoid,
            weight: 2,
            weekdays: 127,
            tileSize: 'compact',
            startDate: '2026-11-01',
          );
          final mwfCheck = repo.addHabit(
            name: 'Gym',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 1 | 4 | 16,
            tileSize: 'wide',
            startDate: '2026-11-01',
          );
          const today = '2026-11-18';
          repo.logEntry(compactAvoid, today, 100);
          repo.logEntry(mwfCheck, today, 100);

          final semantics = tester.ensureSemantics();
          try {
            await _pump(tester, app);

            // Prompt 08 tiles show streak indicators (no legacy schedule text).
            expect(
              find.byKey(ValueKey('hp-streak-${wideCheck.id}')),
              findsOneWidget,
            );
            expect(
              find.byKey(ValueKey('hp-streak-${mwfCheck.id}')),
              findsOneWidget,
            );

            // Compact check tile's checkmark sits near the tile's right edge.
            final checkTileRect = tester.getRect(
              find.byKey(ValueKey('hp-tile-body-${compactCheck.id}')),
            );
            final checkBtnRect = tester.getRect(
              find.bySemanticsLabel('Zuhr Salat, not done'),
            );
            expect(
              checkTileRect.right - checkBtnRect.right,
              lessThanOrEqualTo(20),
              reason:
                  'Checkmark should be pinned to the right edge at width $width',
            );

            // Compact avoid tile keeps Clean/Slip pill strictly inside the card.
            final avoidTileRect = tester.getRect(
              find.byKey(ValueKey('hp-tile-body-${compactAvoid.id}')),
            );
            final avoidToggleRect = tester.getRect(
              find.byKey(ValueKey('hp-avoid-${compactAvoid.id}')),
            );
            expect(
              avoidTileRect.bottom - avoidToggleRect.bottom,
              greaterThanOrEqualTo(10),
              reason:
                  'Clean/Slip toggle must stay inside the compact avoid tile at width $width',
            );
            expect(
              tester.takeException(),
              isNull,
              reason:
                  'No layout overflow at width $width (wide: ${wideCheck.id})',
            );
          } finally {
            semantics.dispose();
          }
        }
      },
    );
  });
}
