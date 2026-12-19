// Smooth calendars, aligned tab titles, calmer Create button and a quicker
// tab pill (owner, 16 Dec 2026).
import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/habit_detail_screen.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/today_habit_grid.dart' show TodayHabitStreak;
import 'package:habits/ui/today_screen.dart' show TodayScreen, hpCreateFabTurn;
import 'package:habits/ui/today_week_header.dart';
import 'package:habits/ui/hp_theme.dart';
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
  Size size = const Size(360, 800),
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

void _addHabit(AppController app, String name, {String start = '2026-10-01'}) {
  app.repository.addHabit(
    name: name,
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: start,
  );
}

/// Pins the clock to [at] for this test.
void _pinClock(DateTime at) {
  final previous = clock;
  clock = () => at;
  addTearDown(() => clock = previous);
}

/// The big title of the tab on screen (Today: its month name).
Rect _titleRect(WidgetTester tester) {
  final rects = [
    for (final e in find.byType(HpPageTitle).evaluate())
      tester.getRect(find.byWidget(e.widget)),
  ];
  expect(rects, isNotEmpty);
  rects.sort((a, b) => a.top.compareTo(b.top));
  return rects.first;
}

/// The app's own fonts, so titles are as wide and tall as on a phone (the
/// test font draws every letter as a square).
Future<void> _loadFonts() async {
  Future<ByteData> bytes(String path) async =>
      ByteData.sublistView(File(path).readAsBytesSync());
  final outfit = FontLoader(HpFonts.display);
  for (final weight in ['Light', 'Regular', 'Medium', 'SemiBold']) {
    outfit.addFont(bytes('assets/fonts/Outfit-$weight.ttf'));
  }
  await outfit.load();
  final urbanist = FontLoader(HpFonts.body);
  for (final weight in ['Regular', 'Medium', 'SemiBold', 'Bold']) {
    urbanist.addFont(bytes('assets/fonts/Urbanist-$weight.ttf'));
  }
  await urbanist.load();
}

Finder _key(String k) => find.byKey(ValueKey(k));

/// Drags [from] by [by] in slow steps and leaves the finger down.
Future<TestGesture> _holdDrag(
  WidgetTester tester,
  Finder from,
  Offset by, {
  int steps = 8,
}) async {
  final g = await tester.startGesture(tester.getCenter(from));
  for (var i = 0; i < steps; i++) {
    await g.moveBy(by / steps.toDouble());
    await tester.pump(const Duration(milliseconds: 16));
  }
  return g;
}

int _weekOffset(WidgetTester tester) =>
    tester.widget<TodayWeekHeader>(find.byType(TodayWeekHeader)).weekOffset;

void main() {
  setUpAll(_loadFonts);
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('tab titles', () {
    testWidgets(
      'Tiles, Journal, Stats and Settings titles sit exactly where Today\'s month name does, in every theme and at 1.0x and 1.3x text',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        for (final scale in [1.0, 1.3]) {
          for (final theme in HpThemeId.values) {
            final app = _makeApp(theme: theme);
            _addHabit(app, 'Read');
            await _pumpPhone(tester, app, textScale: scale);
            final today = _titleRect(tester);
            for (final tab in ['tiles', 'journal', 'stats', 'settings']) {
              await tester.tap(find.byKey(ValueKey('hp-nav-$tab')));
              await tester.pumpAndSettle();
              final title = _titleRect(tester);
              final where = '$tab in ${theme.name} at ${scale}x';
              // On the same line as Today's month name…
              expect(
                title.center.dy,
                moreOrLessEquals(today.center.dy, epsilon: 0.5),
                reason: where,
              );
              // …and, at normal text size, with the same top. (Larger text
              // may shrink a long title to fit beside its buttons.)
              if (scale == 1.0) {
                expect(
                  title.top,
                  moreOrLessEquals(today.top, epsilon: 0.5),
                  reason: where,
                );
              }
            }
          }
        }
      },
    );
  });

  group('Today calendars', () {
    testWidgets('tapping a day keeps the month calendar open', (tester) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      final app = _makeApp();
      _addHabit(app, 'Read');
      await _pumpPhone(tester, app);
      await tester.tap(_key('hp-today-cal-toggle'));
      await tester.pumpAndSettle();
      expect(_key('hp-month-calendar'), findsOneWidget);
      await tester.tap(_key('hp-cal-day-2026-12-05'));
      await tester.pumpAndSettle();
      expect(_key('hp-month-calendar'), findsOneWidget);
      expect(_key('month-2026-12'), findsOneWidget);
    });

    testWidgets(
      'the week strip follows the finger, the incoming week already shows its day, and Today glides back',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Mid-drag: this week and last week side by side, and last week
        // leaves every day unselected until the user taps one.
        final g = await _holdDrag(
          tester,
          _key('hp-week-strip'),
          const Offset(180, 0),
        );
        final now = tester.getRect(_key('hp-week-0'));
        final last = tester.getRect(_key('hp-week--1'));
        expect(last.right, moreOrLessEquals(now.left, epsilon: 0.01));
        expect(now.left, greaterThan(40));
        expect(
          tester.widget<HpPress>(_key('hp-week-day-2026-12-09')).selected,
          isFalse,
        );
        await g.up();
        await tester.pumpAndSettle();
        expect(_weekOffset(tester), -1);
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedIndex,
          -1,
        );

        // Two more weeks back, then the Today pill slides the strip home.
        for (var i = 0; i < 2; i++) {
          await tester.timedDrag(
            _key('hp-week-strip'),
            const Offset(200, 0),
            const Duration(milliseconds: 600),
          );
          await tester.pumpAndSettle();
        }
        expect(_weekOffset(tester), -3);
        await tester.tap(_key('hp-today-jump-pill'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 150));
        // One smooth slide: the old week leaving, this week arriving.
        expect(_key('hp-week--3'), findsOneWidget);
        expect(_key('hp-week-0'), findsOneWidget);
        expect(_key('hp-week--2'), findsNothing);
        await tester.pumpAndSettle();
        expect(_weekOffset(tester), 0);
        expect(_key('hp-week--3'), findsNothing);
        final home = tester.getRect(_key('hp-week-0'));
        final strip = tester.getRect(_key('hp-week-strip'));
        expect(home.left, moreOrLessEquals(strip.left, epsilon: 0.01));
      },
    );

    testWidgets(
      'the open calendar swipes months side by side and Today brings it back to this month, still open',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);
        await tester.tap(_key('hp-today-cal-toggle'));
        await tester.pumpAndSettle();

        final g = await _holdDrag(
          tester,
          _key('cal-grid-2026-12'),
          const Offset(150, 0),
        );
        final dec = tester.getRect(_key('cal-grid-2026-12'));
        final nov = tester.getRect(_key('cal-grid-2026-11'));
        expect(nov.right, lessThanOrEqualTo(dec.left + 0.01));
        await g.up();
        await tester.pumpAndSettle();
        expect(_key('cal-grid-2026-11'), findsOneWidget);
        expect(_key('cal-grid-2026-12'), findsNothing);
        expect(find.text('November 2026'), findsOneWidget);

        await tester.tap(_key('hp-cal-day-2026-11-04'));
        await tester.pumpAndSettle();
        expect(_key('hp-month-calendar'), findsOneWidget);
        await tester.tap(_key('hp-today-jump-pill'));
        await tester.pumpAndSettle();
        expect(_key('hp-month-calendar'), findsOneWidget);
        expect(_key('cal-grid-2026-12'), findsOneWidget);
        expect(find.text('December 2026'), findsOneWidget);
      },
    );
  });

  group('Stats and habit calendars', () {
    testWidgets('the Stats calendar slides to the month beside it', (
      tester,
    ) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      final app = _makeApp();
      _addHabit(app, 'Read');
      await _pumpPhone(tester, app);
      await tester.tap(_key('hp-nav-stats'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(_key('hp-stats-day-2026-12-10'));
      await tester.pumpAndSettle();
      final g = await _holdDrag(
        tester,
        _key('hp-stats-day-2026-12-10'),
        const Offset(170, 0),
      );
      final dec = tester.getRect(_key('hp-stats-day-2026-12-10'));
      final nov = tester.getRect(_key('hp-stats-day-2026-11-10'));
      expect(dec.left - nov.left, greaterThan(200), reason: 'a page apart');
      await g.up();
      await tester.pumpAndSettle();
      expect(_key('hp-stats-day-2026-12-10'), findsNothing);
      expect(find.text('November 2026'), findsOneWidget);
    });

    testWidgets('the habit page calendar slides to the month beside it', (
      tester,
    ) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      final app = _makeApp();
      _addHabit(app, 'Read');
      final id = app.repository.habits.first.id;
      tester.view.physicalSize = const Size(360, 800);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(
        AppScope(
          controller: app,
          child: MaterialApp(
            theme: hpThemeData(HpThemeId.light),
            home: HabitDetailScreen(habitId: id, fromLabel: 'Tiles'),
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.ensureVisible(_key('hp-habit-day-2026-12-10'));
      await tester.pumpAndSettle();
      final g = await _holdDrag(
        tester,
        _key('hp-habit-day-2026-12-10'),
        const Offset(170, 0),
      );
      final dec = tester.getRect(_key('hp-habit-day-2026-12-10'));
      final nov = tester.getRect(_key('hp-habit-day-2026-11-10'));
      expect(dec.left - nov.left, greaterThan(200), reason: 'a page apart');
      await g.up();
      await tester.pumpAndSettle();
      expect(_key('hp-habit-day-2026-12-10'), findsNothing);
      expect(find.text('November 2026'), findsOneWidget);
    });
    testWidgets(
      'week strip swipe hits memoized pre-warmed week bars on Drag Frame 1',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);
        // Let the 48 ms + 64 ms idle pre-warm timers warm adjacent weeks.
        await tester.pump(const Duration(milliseconds: 200));

        final before = TodayScreen.debugWeekBarsComputes;
        final g = await _holdDrag(
          tester,
          _key('hp-week-strip'),
          const Offset(180, 0),
        );
        expect(
          TodayScreen.debugWeekBarsComputes,
          before,
          reason: 'Drag Frame 1 must reuse pre-warmed week bars',
        );
        await g.up();
        await tester.pumpAndSettle();
        expect(_weekOffset(tester), -1);
      },
    );

    testWidgets(
      'habit detail month swipe hits memoized pre-warmed month grid on Drag Frame 1',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        final id = app.repository.habits.first.id;
        tester.view.physicalSize = const Size(360, 800);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);
        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(
              theme: hpThemeData(HpThemeId.light),
              home: HabitDetailScreen(habitId: id, fromLabel: 'Tiles'),
            ),
          ),
        );
        await tester.pumpAndSettle();
        await tester.ensureVisible(_key('hp-habit-day-2026-12-10'));
        await tester.pumpAndSettle();
        // Let the 48 ms idle pre-warm timer warm previous/next month grids.
        await tester.pump(const Duration(milliseconds: 120));

        final before = HabitDetailScreen.debugMonthGridComputes;
        final g = await _holdDrag(
          tester,
          _key('hp-habit-day-2026-12-10'),
          const Offset(170, 0),
        );
        expect(
          HabitDetailScreen.debugMonthGridComputes,
          before,
          reason: 'Drag Frame 1 must reuse pre-warmed habit month grid',
        );
        await g.up();
        await tester.pumpAndSettle();
        expect(find.text('November 2026'), findsOneWidget);
      },
    );
  });

  testWidgets('the Create button turns at most 45 degrees, with no overshoot', (
    tester,
  ) async {
    _pinClock(DateTime(2026, 12, 16, 12));
    final app = _makeApp();
    await _pumpPhone(tester, app);
    double maxAngle() {
      var most = 0.0;
      for (final e in find.byType(Transform).evaluate()) {
        final m = (e.widget as Transform).transform;
        most = math.max(most, math.atan2(m.entry(1, 0), m.entry(0, 0)).abs());
      }
      return most;
    }

    expect(hpCreateFabTurn, moreOrLessEquals(math.pi / 4));
    await tester.tap(_key('hp-today-fab'));
    var most = 0.0;
    for (var i = 0; i < 30; i++) {
      await tester.pump(const Duration(milliseconds: 16));
      most = math.max(most, maxAngle());
    }
    expect(_key('hp-create-menu'), findsOneWidget);
    // Lightweight translucent scrim with zero BackdropFilter and zero
    // synchronous RawImage screen snapshots on Frame 1.
    expect(
      find.descendant(
        of: _key('hp-create-scrim'),
        matching: find.byType(BackdropFilter),
      ),
      findsNothing,
    );
    expect(
      find.descendant(
        of: _key('hp-create-scrim'),
        matching: find.byType(RawImage),
      ),
      findsNothing,
    );
    expect(most, lessThanOrEqualTo(math.pi / 4 + 1e-6));
    expect(most, greaterThan(math.pi / 4 - 0.01), reason: 'it reaches ×');
    await tester.tap(_key('hp-create-scrim'), warnIfMissed: false);
    await tester.pumpAndSettle();
  });

  testWidgets(
    'Create menu opens and closes cleanly across all 4 themes with zero blur or snapshot',
    (tester) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      for (final theme in HpThemeId.values) {
        final app = _makeApp(theme: theme);
        await _pumpPhone(tester, app);
        await tester.tap(_key('hp-today-fab'));
        await tester.pumpAndSettle();
        expect(_key('hp-create-menu'), findsOneWidget, reason: theme.name);
        expect(find.byType(BackdropFilter), findsNothing, reason: theme.name);
        expect(find.byType(ImageFiltered), findsNothing, reason: theme.name);
        expect(
          find.descendant(
            of: _key('hp-create-scrim'),
            matching: find.byType(RawImage),
          ),
          findsNothing,
          reason: theme.name,
        );
        await tester.tap(_key('hp-create-scrim'), warnIfMissed: false);
        await tester.pumpAndSettle();
        expect(_key('hp-create-menu'), findsNothing, reason: theme.name);
      }
    },
  );

  group('Settings sticky header, Motion toggle exception & 4 accents', () {
    testWidgets('Settings sub-page header stays pinned while scrolling', (
      tester,
    ) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      final app = _makeApp();
      await _pumpPhone(tester, app, size: const Size(360, 640));

      await tester.tap(_key('hp-nav-settings'));
      await tester.pumpAndSettle();
      await tester.tap(_key('hp-settings-row-appearance'));
      await tester.pumpAndSettle();

      final headerBefore = tester.getRect(_key('hp-settings-pinned-header'));
      await tester.drag(find.byType(ListView), const Offset(0, -240));
      await tester.pumpAndSettle();
      final headerAfter = tester.getRect(_key('hp-settings-pinned-header'));

      expect(headerAfter.top, moreOrLessEquals(headerBefore.top, epsilon: 0.5));
      expect(
        headerAfter.bottom,
        moreOrLessEquals(headerBefore.bottom, epsilon: 0.5),
      );
    });

    testWidgets(
      'Motion toggle glides smoothly both ways even when Reduce motion is on',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        await _pumpPhone(tester, app);

        await tester.tap(_key('hp-nav-settings'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-settings-row-appearance'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(_key('hp-motion-segmented'));
        await tester.pumpAndSettle();

        final reduceBtn = find.descendant(
          of: _key('hp-motion-segmented'),
          matching: find.text('Reduce'),
        );
        final matchBtn = find.descendant(
          of: _key('hp-motion-segmented'),
          matching: find.text('Match device'),
        );

        await tester.tap(reduceBtn);
        await tester.pump();
        expect(app.reduceMotion, isTrue);
        final knobOnReduce = tester.widget<AnimatedSlide>(
          _key('hp-motion-knob'),
        );
        expect(knobOnReduce.duration, greaterThan(Duration.zero));
        await tester.pump(const Duration(milliseconds: 120));
        await tester.pumpAndSettle();

        await tester.tap(matchBtn);
        await tester.pump();
        expect(app.reduceMotion, isFalse);
        final knobOnMatch = tester.widget<AnimatedSlide>(
          _key('hp-motion-knob'),
        );
        expect(knobOnMatch.duration, greaterThan(Duration.zero));
        await tester.pumpAndSettle();
      },
    );

    testWidgets('all 4 accent colours switch cleanly and fit 360x640 @ 2.0x', (
      tester,
    ) async {
      _pinClock(DateTime(2026, 12, 16, 12));
      final app = _makeApp();
      await _pumpPhone(tester, app, size: const Size(360, 640), textScale: 2.0);

      await tester.tap(_key('hp-nav-settings'));
      await tester.pumpAndSettle();
      await tester.tap(_key('hp-settings-row-appearance'));
      await tester.pumpAndSettle();

      for (final accent in HpAccentId.values) {
        final option = _key('hp-accent-option-${accent.name}');
        await tester.ensureVisible(option);
        await tester.pumpAndSettle();
        await tester.tap(option);
        await tester.pumpAndSettle();
        expect(app.activeAccent, accent);
      }
      expect(tester.takeException(), isNull);
    });
  });

  group('Habits/Routines slide & main tab swiping', () {
    testWidgets(
      'Habits/Routines pill is 52 dp tall and panes slide side by side',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        await tester.tap(_key('hp-nav-tiles'));
        await tester.pumpAndSettle();

        final knobRect = tester.getRect(_key('hp-seg-knob'));
        expect(knobRect.height, greaterThanOrEqualTo(52));

        // Drag left on Habits pane: Routines slides in beside Habits.
        final g = await _holdDrag(
          tester,
          _key('hp-tiles-pane-habits'),
          const Offset(-160, 0),
        );
        final habitsRect = tester.getRect(_key('hp-tiles-pane-habits'));
        final routinesRect = tester.getRect(_key('hp-tiles-pane-routines'));
        expect(
          routinesRect.left,
          greaterThanOrEqualTo(habitsRect.right - 1.0),
          reason: 'Habits and Routines sit side by side without overlapping',
        );
        await g.up();
        await tester.pumpAndSettle();
        expect(_key('hp-tiles-pane-routines'), findsOneWidget);
      },
    );

    testWidgets(
      'swiping switches main tabs and nested Tiles edges yield to Today / Journal',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Swipe left on Today's header area -> moves to Tiles.
        await tester.fling(find.text('Dec.'), const Offset(-260, 0), 900);
        await tester.pumpAndSettle();
        expect(find.text('Tiles.'), findsOneWidget);
        expect(_key('hp-tiles-pane-habits'), findsOneWidget);

        // On Tiles › Habits, swiping right yields past left edge -> back to Today.
        await tester.fling(
          _key('hp-tiles-pane-habits'),
          const Offset(260, 0),
          900,
        );
        await tester.pumpAndSettle();
        expect(find.text('Dec.'), findsOneWidget);

        // Back to Tiles -> swipe left on Habits -> Routines -> swipe left again -> Journal.
        await tester.fling(find.text('Dec.'), const Offset(-260, 0), 900);
        await tester.pumpAndSettle();
        await tester.fling(
          _key('hp-tiles-pane-habits'),
          const Offset(-260, 0),
          900,
        );
        await tester.pumpAndSettle();
        expect(_key('hp-tiles-pane-routines'), findsOneWidget);

        await tester.fling(
          _key('hp-tiles-pane-routines'),
          const Offset(-260, 0),
          900,
        );
        await tester.pumpAndSettle();
        expect(find.text('Journal.'), findsOneWidget);
      },
    );

    testWidgets(
      'swiping triggers all 5 bottom bar icon micro-animations immediately on release with no settle delay',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final prevLoops = hpForceAmbientLoopsForTest;
        hpForceAmbientLoopsForTest = true;
        addTearDown(() => hpForceAmbientLoopsForTest = prevLoops);

        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        HpIcon navIcon(String tabKey) => tester.widget<HpIcon>(
          find.descendant(
            of: _key('hp-nav-$tabKey'),
            matching: find.byType(HpIcon),
          ),
        );

        Future<void> swipeAndVerify(
          Finder dragTarget,
          Offset offset,
          String destKey, {
          required void Function(HpIconMotionState state) checkMotion,
          Duration probeDelay = const Duration(milliseconds: 200),
        }) async {
          await tester.fling(dragTarget, offset, 900, warnIfMissed: false);
          // Very next frame after finger lift: destination icon must already be
          // active and running its micro-animation (never waiting ~500 ms for
          // the spring's sub-pixel tail).
          await tester.pump(const Duration(milliseconds: 16));
          final immediate = navIcon(destKey);
          expect(
            immediate.active,
            isTrue,
            reason: '$destKey active on release',
          );
          expect(
            immediate.motionState,
            isNotNull,
            reason:
                '$destKey micro-animation starts immediately on swipe release',
          );

          await tester.pump(probeDelay);
          final mid = navIcon(destKey);
          expect(mid.motionState, isNotNull, reason: '$destKey mid-animation');
          checkMotion(mid.motionState!);

          await tester.pumpAndSettle();
          final settled = navIcon(destKey);
          expect(settled.active, isTrue, reason: '$destKey stays active');
          expect(
            settled.motionState,
            isNull,
            reason: '$destKey finishes cleanly without re-triggering',
          );
        }

        // Today -> Tiles
        await swipeAndVerify(
          find.text('Dec.'),
          const Offset(-260, 0),
          'tiles',
          checkMotion: (m) => expect(m.dpScales, isNotNull),
        );

        // Inside Tiles: switch Habits -> Routines so next left swipe yields to Journal.
        await tester.fling(
          _key('hp-tiles-pane-habits'),
          const Offset(-260, 0),
          900,
        );
        await tester.pumpAndSettle();

        // Tiles -> Journal
        await swipeAndVerify(
          _key('hp-tiles-pane-routines'),
          const Offset(-260, 0),
          'journal',
          checkMotion: (m) => expect(m.ribbonClip, greaterThan(0.0)),
          probeDelay: const Duration(milliseconds: 240),
        );

        // Journal -> Stats
        await swipeAndVerify(
          find.text('Journal.'),
          const Offset(-260, 0),
          'stats',
          checkMotion: (m) => expect(m.barScales, isNotNull),
        );

        // Stats -> Settings
        await swipeAndVerify(
          find.text('Stats.'),
          const Offset(-260, 0),
          'settings',
          checkMotion: (m) =>
              expect(m.knob1Dx.abs() + m.knob2Dx.abs(), greaterThan(0)),
          probeDelay: const Duration(milliseconds: 120),
        );

        // Jump to Tiles (Habits) then swipe right -> Today
        await tester.tap(_key('hp-nav-tiles'));
        await tester.pumpAndSettle();
        await tester.fling(
          _key('hp-tiles-pane-routines'),
          const Offset(260, 0),
          900,
          warnIfMissed: false,
        );
        await tester.pumpAndSettle();
        await swipeAndVerify(
          _key('hp-tiles-pane-habits'),
          const Offset(260, 0),
          'today',
          checkMotion: (m) => expect(m.koDraw, greaterThan(0.0)),
          probeDelay: const Duration(milliseconds: 200),
        );

        // Cancelled small drag back to Today must not trigger Tiles or Today animation.
        final g = await _holdDrag(
          tester,
          find.text('Dec.'),
          const Offset(-60, 0),
        );
        await g.up();
        await tester.pump(const Duration(milliseconds: 16));
        expect(navIcon('today').active, isTrue);
        expect(navIcon('today').motionState, isNull);
        expect(navIcon('tiles').active, isFalse);
        expect(navIcon('tiles').motionState, isNull);
        await tester.pumpAndSettle();
      },
    );

    testWidgets(
      'rapid chained swipes mid-settle advance cleanly and animate each icon immediately',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final prevLoops = hpForceAmbientLoopsForTest;
        hpForceAmbientLoopsForTest = true;
        addTearDown(() => hpForceAmbientLoopsForTest = prevLoops);

        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        HpIcon navIcon(String tabKey) => tester.widget<HpIcon>(
          find.descendant(
            of: _key('hp-nav-$tabKey'),
            matching: find.byType(HpIcon),
          ),
        );

        // Start on Journal so we can chain Journal -> Stats -> Settings.
        await tester.tap(_key('hp-nav-journal'));
        await tester.pumpAndSettle();

        // First swipe: Journal -> Stats, wait only 120 ms (mid-spring!).
        await tester.fling(find.text('Journal.'), const Offset(-260, 0), 900);
        await tester.pump(const Duration(milliseconds: 120));
        expect(navIcon('stats').active, isTrue);
        expect(navIcon('stats').motionState, isNotNull);

        // Second swipe right away before Stats' spring finishes: Stats -> Settings.
        await tester.fling(find.text('Stats.'), const Offset(-260, 0), 900);
        await tester.pump(const Duration(milliseconds: 16));
        expect(navIcon('settings').active, isTrue);
        expect(navIcon('settings').motionState, isNotNull);
        expect(navIcon('stats').active, isFalse);

        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);
        expect(navIcon('settings').active, isTrue);
        expect(navIcon('settings').motionState, isNull);
      },
    );

    testWidgets(
      'single continuous drag crosses multiple main tabs (Today -> Tiles -> Journal -> Stats)',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Drag from Today's title across 3 full page widths (360 * 3 = 1080)
        // in one unbroken gesture.
        final g = await tester.startGesture(
          tester.getCenter(find.text('Dec.')),
        );
        for (var i = 0; i < 27; i++) {
          await g.moveBy(const Offset(-40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await g.up();
        await tester.pumpAndSettle();
        expect(find.text('Stats.'), findsOneWidget);
      },
    );

    testWidgets(
      'two-finger relay drag crosses multiple tabs seamlessly without stopping at Tiles',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Finger 1 drags Today -> past Tiles (~420 px).
        final g1 = await tester.startGesture(const Offset(320, 90));
        for (var i = 0; i < 12; i++) {
          await g1.moveBy(const Offset(-35, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        // Finger 2 touches down while Finger 1 is still down, then Finger 1 lifts.
        final g2 = await tester.startGesture(const Offset(330, 120));
        await tester.pump(const Duration(milliseconds: 16));
        await g1.up();
        await tester.pump(const Duration(milliseconds: 16));

        // Finger 2 continues dragging across Journal -> Stats (~720 px).
        for (var i = 0; i < 20; i++) {
          await g2.moveBy(const Offset(-36, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await g2.up();
        await tester.pumpAndSettle();
        expect(find.text('Stats.'), findsOneWidget);
      },
    );

    testWidgets(
      'single-finger continuous drag crosses all 5 tabs (Today -> Settings) and all the way back to Today',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Today (0) -> Tiles (1) -> Journal (2) -> Stats (3) -> Settings (4)
        // in one unbroken drag across the screen body (4 * 360 = 1440 px).
        final forward = await tester.startGesture(const Offset(330, 320));
        for (var i = 0; i < 36; i++) {
          await forward.moveBy(const Offset(-40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await forward.up();
        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);

        // Settings (4) -> Stats (3) -> Journal (2) -> Tiles (1) -> Today (0)
        // in one unbroken drag back.
        final back = await tester.startGesture(const Offset(30, 320));
        for (var i = 0; i < 36; i++) {
          await back.moveBy(const Offset(40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await back.up();
        await tester.pumpAndSettle();
        expect(find.text('Dec.'), findsOneWidget);
      },
    );

    testWidgets(
      'two-finger relay landing directly on Tiles Habits pane continues cleanly to Settings and back to Today',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        // Finger 1 drags Today -> Tiles (360 px) so Tiles' Habits pane sits under the center.
        final g1 = await tester.startGesture(const Offset(320, 100));
        for (var i = 0; i < 10; i++) {
          await g1.moveBy(const Offset(-36, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        // Finger 2 touches down right inside Tiles' Habits pane (y=360) before Finger 1 lifts!
        final g2 = await tester.startGesture(const Offset(310, 360));
        await tester.pump(const Duration(milliseconds: 16));
        await g1.up();
        await tester.pump(const Duration(milliseconds: 16));

        // Finger 2 continues cleanly across Journal -> Stats -> Settings (3 * 360 = 1080 px).
        for (var i = 0; i < 27; i++) {
          await g2.moveBy(const Offset(-40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await g2.up();
        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);

        // Reverse two-finger relay: Settings -> Stats -> Journal -> Tiles -> Today.
        final r1 = await tester.startGesture(const Offset(40, 120));
        for (var i = 0; i < 18; i++) {
          await r1.moveBy(const Offset(40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        final r2 = await tester.startGesture(const Offset(50, 360));
        await tester.pump(const Duration(milliseconds: 16));
        await r1.up();
        await tester.pump(const Duration(milliseconds: 16));
        for (var i = 0; i < 18; i++) {
          await r2.moveBy(const Offset(40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await r2.up();
        await tester.pumpAndSettle();
        expect(find.text('Dec.'), findsOneWidget);
      },
    );

    testWidgets(
      'quick chained left swipes inside Tiles never get stuck mid-spring and advance to Journal -> Settings',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        _addHabit(app, 'Read');
        await _pumpPhone(tester, app);

        await tester.tap(_key('hp-nav-tiles'));
        await tester.pumpAndSettle();
        expect(_key('hp-tiles-pane-habits'), findsOneWidget);

        // Swipe 1: Habits -> Routines; wait only 80 ms (mid-spring while _shown is still Habits!).
        await tester.fling(
          _key('hp-tiles-pane-habits'),
          const Offset(-240, 0),
          900,
        );
        await tester.pump(const Duration(milliseconds: 80));

        // Swipe 2 right away inside the pager: must yield past Routines' edge
        // directly to Journal -> Stats -> Settings in one continuous drag!
        final g = await tester.startGesture(const Offset(320, 360));
        for (var i = 0; i < 27; i++) {
          await g.moveBy(const Offset(-40, 0));
          await tester.pump(const Duration(milliseconds: 16));
        }
        await g.up();
        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);
      },
    );

    testWidgets(
      'swiping left on Today routine carousel at its last card yields cleanly to Tiles',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '08:00',
        );
        repo.addHabit(
          name: 'Stretch',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [morning.id],
        );
        await _pumpPhone(tester, app);

        // Single routine card on Today: swiping left directly on the routine card
        // must yield cleanly to HomeShell and land on Tiles.
        await tester.fling(
          _key('hp-routine-carousel'),
          const Offset(-260, 0),
          900,
        );
        await tester.pumpAndSettle();
        expect(find.text('Tiles.'), findsOneWidget);
      },
    );

    testWidgets(
      'Settings sub-page back button renders as a high-contrast surface pill',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        await _pumpPhone(tester, app);

        await tester.tap(_key('hp-nav-settings'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-settings-row-appearance'));
        await tester.pumpAndSettle();

        final back = _key('hp-settings-back');
        expect(back, findsOneWidget);
        expect(tester.widget(back), isA<HpSurfaceButton>());

        await tester.tap(back);
        await tester.pumpAndSettle();
        expect(find.text('Settings.'), findsOneWidget);
      },
    );
  });

  group('Today polish & smoothness (4.0.14+33)', () {
    testWidgets(
      'long-pressing a habit tile on Today opens Edit layout and resize badge is opaque',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp(theme: HpThemeId.glass);
        final habit = app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        await _pumpPhone(tester, app);

        expect(_key('hp-edit-layout-hint'), findsNothing);
        await tester.longPress(_key('hp-tile-body-${habit.id}'));
        await tester.pumpAndSettle();

        expect(_key('hp-edit-layout-hint'), findsNothing);
        expect(find.text('Done'), findsOneWidget);
        final resizeFinder = _key('hp-resize-${habit.id}');
        expect(resizeFinder, findsOneWidget);
        final container = tester
            .widgetList<Container>(
              find.descendant(
                of: resizeFinder,
                matching: find.byType(Container),
              ),
            )
            .first;
        final box = container.decoration! as BoxDecoration;
        expect(box.color!.a, greaterThanOrEqualTo(0.90));
      },
    );

    testWidgets(
      'Today divides habits into Incomplete and Completed sections and merges while editing',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final a = repo.addHabit(
          name: 'Morning stretch',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        final b = repo.addHabit(
          name: 'Hydrate',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        await _pumpPhone(tester, app);

        expect(_key('hp-habits-section-incomplete'), findsOneWidget);
        expect(_key('hp-habits-section-completed'), findsNothing);

        // Tick check habit -> moves to Completed section.
        await tester.tap(_key('hp-check-${a.id}'));
        await tester.pumpAndSettle();
        expect(_key('hp-habits-section-incomplete'), findsOneWidget);
        expect(_key('hp-habits-section-completed'), findsOneWidget);

        // Partial percent (50%) stays Incomplete; 100% moves to Completed.
        repo.logEntry(b, '2026-12-16', 50);
        await tester.pumpAndSettle();
        expect(_key('hp-habits-section-incomplete'), findsOneWidget);
        expect(_key('hp-habits-section-completed'), findsOneWidget);

        repo.logEntry(b, '2026-12-16', 100);
        await tester.pumpAndSettle();
        expect(_key('hp-habits-section-incomplete'), findsNothing);
        expect(_key('hp-habits-section-completed'), findsOneWidget);

        // Entering Edit layout merges into one grid.
        await tester.tap(_key('hp-edit-layout-btn'));
        await tester.pumpAndSettle();
        expect(_key('hp-habits-section-incomplete'), findsNothing);
        expect(_key('hp-habits-section-completed'), findsNothing);
      },
    );

    testWidgets(
      'routine carousel defaults to current routine and keeps selection after scrolling down and back up',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final morning = repo.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          endTime: '08:00',
        );
        final midday = repo.addCategory(
          'Midday',
          color: 'aqua',
          startTime: '11:30',
          endTime: '14:00',
        );
        final evening = repo.addCategory(
          'Evening',
          color: 'blue',
          startTime: '19:00',
        );
        repo.addHabit(
          name: 'Fajr',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [morning.id],
        );
        repo.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [midday.id],
        );
        repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [evening.id],
        );
        for (var i = 0; i < 24; i++) {
          _addHabit(app, 'Habit $i');
        }
        await _pumpPhone(tester, app);

        // Starts on Midday (current at 12:00).
        final semantics = tester.ensureSemantics();
        expect(find.bySemanticsLabel('Routine 2 of 3, Midday'), findsOneWidget);

        // Switch to Evening, scroll far down past the carousel, and scroll back up.
        await tester.tap(_key('hp-routine-dot-2'));
        await tester.pumpAndSettle();
        expect(
          find.bySemanticsLabel('Routine 3 of 3, Evening'),
          findsOneWidget,
        );

        final list = find.byType(ListView).first;
        await tester.fling(list, const Offset(0, -1800), 2000);
        await tester.pumpAndSettle();
        await tester.fling(list, const Offset(0, 1800), 2000);
        await tester.pumpAndSettle();

        expect(
          find.bySemanticsLabel('Routine 3 of 3, Evening'),
          findsOneWidget,
        );
        semantics.dispose();
      },
    );

    testWidgets(
      'completed routine card has a distinct shaded fill across all 4 themes',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        for (final theme in HpThemeId.values) {
          final app = _makeApp(theme: theme);
          final repo = app.repository;
          final morning = repo.addCategory(
            'Morning',
            color: 'orange',
            startTime: '06:30',
          );
          final midday = repo.addCategory(
            'Midday',
            color: 'orange',
            startTime: '12:00',
          );
          final h1 = repo.addHabit(
            name: 'Done habit',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [morning.id],
          );
          repo.addHabit(
            name: 'Open habit',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [midday.id],
          );
          repo.logEntry(h1, '2026-12-16', 100);
          await _pumpPhone(tester, app);

          final doneCard = tester.widget<AnimatedContainer>(
            _key('hp-routine-card-${morning.id}'),
          );
          final openCard = tester.widget<AnimatedContainer>(
            _key('hp-routine-card-${midday.id}'),
          );
          final doneColor = (doneCard.decoration! as BoxDecoration).color;
          final openColor = (openCard.decoration! as BoxDecoration).color;
          expect(doneColor, isNot(openColor), reason: 'theme ${theme.name}');
        }
      },
    );

    testWidgets(
      'HabitDetailScreen and Habit/Routine edit sheets open and close smoothly in all 4 themes',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        for (final theme in HpThemeId.values) {
          final app = _makeApp(theme: theme);
          final repo = app.repository;
          final r = repo.addCategory('Morning', color: 'orange');
          final h = repo.addHabit(
            name: 'Meditate',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [r.id],
          );
          await _pumpPhone(tester, app);

          // Open and close HabitDetailScreen from Today tile icon.
          await tester.tap(_key('hp-tile-icon-${h.id}'));
          await tester.pumpAndSettle();
          expect(find.byType(HabitDetailScreen), findsOneWidget);
          await tester.tap(find.text('Today').first);
          await tester.pumpAndSettle();
          expect(find.byType(HabitDetailScreen), findsNothing);

          // Open and close Habit & Routine edit sheets from Tiles.
          await tester.tap(_key('hp-nav-tiles'));
          await tester.pumpAndSettle();
          await tester.tap(_key('hp-habit-row-${h.id}'));
          await tester.pumpAndSettle();
          expect(_key('hp-bottom-sheet'), findsOneWidget);
          await tester.tap(find.text('Cancel'));
          await tester.pumpAndSettle();
          expect(_key('hp-bottom-sheet'), findsNothing);

          await tester.tap(find.text('Routines'));
          await tester.pumpAndSettle();
          await tester.tap(_key('hp-routine-row-${r.id}'));
          await tester.pumpAndSettle();
          expect(_key('hp-bottom-sheet'), findsOneWidget);
          await tester.tap(find.text('Cancel'));
          await tester.pumpAndSettle();
          expect(_key('hp-bottom-sheet'), findsNothing);
        }
      },
    );
  });

  group(
    'Step 3: Smooth Detail/Editors, Live Flame, Opaque Badge & Routines',
    () {
      testWidgets(
        'dragging a Percent tile live-lights and increments streak flame at > 0% and dims back at 0%',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          final app = _makeApp();
          final repo = app.repository;
          final h = repo.addHabit(
            name: 'Pages',
            kind: HabitKind.percent,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            tileSize: 'wide',
          );
          for (var d = 11; d <= 15; d++) {
            repo.logEntry(h, '2026-12-$d', 40);
          }
          await _pumpPhone(tester, app);

          TodayHabitStreak streakWidget() =>
              tester.widget<TodayHabitStreak>(_key('hp-streak-${h.id}'));

          expect(streakWidget().count, 5);
          expect(streakWidget().lit, isFalse);

          final fillFinder = find.descendant(
            of: _key('hp-percent-bar-${h.id}'),
            matching: _key('hp-percent-fill'),
          );
          final rect = tester.getRect(fillFinder);

          // Drag from left to ~30% without releasing: flame lights & increments live.
          final gesture = await tester.startGesture(
            Offset(rect.left + rect.width * 0.05, rect.center.dy),
          );
          await gesture.moveTo(
            Offset(rect.left + rect.width * 0.30, rect.center.dy),
          );
          await tester.pump(const Duration(milliseconds: 32));
          expect(streakWidget().lit, isTrue);
          expect(streakWidget().count, 6);

          // Drag back to 0% without releasing: flame dims & returns to 5 live.
          await gesture.moveTo(Offset(rect.left, rect.center.dy));
          await tester.pump(const Duration(milliseconds: 32));
          expect(streakWidget().lit, isFalse);
          expect(streakWidget().count, 5);

          // Drag back up to ~35% and release: stays lit at 6, stays Incomplete (< 100%).
          await gesture.moveTo(
            Offset(rect.left + rect.width * 0.35, rect.center.dy),
          );
          await tester.pump(const Duration(milliseconds: 32));
          await gesture.up();
          await tester.pumpAndSettle();
          expect(streakWidget().lit, isTrue);
          expect(streakWidget().count, 6);
          expect(repo.db.entry(h.id, '2026-12-16')?.value, 35);
          expect(_key('hp-habits-section-incomplete'), findsOneWidget);
          expect(_key('hp-habits-section-completed'), findsNothing);
        },
      );

      testWidgets(
        'long-pressing Check, Avoid, and Percent tiles enters Edit layout with >= 96% opaque resize badge across all 4 themes',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          for (final theme in HpThemeId.values) {
            final app = _makeApp(theme: theme);
            final repo = app.repository;
            final checkH = repo.addHabit(
              name: 'Check tile',
              kind: HabitKind.check,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
            );
            final avoidH = repo.addHabit(
              name: 'Avoid tile',
              kind: HabitKind.avoid,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
            );
            final pctH = repo.addHabit(
              name: 'Percent tile',
              kind: HabitKind.percent,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
            );
            await _pumpPhone(tester, app);

            // Hold Avoid or Percent tile directly -> enters Edit layout.
            final target = theme == HpThemeId.light
                ? checkH
                : theme == HpThemeId.dark
                ? avoidH
                : pctH;
            await tester.longPress(_key('hp-tile-body-${target.id}'));
            await tester.pumpAndSettle();
            expect(_key('hp-edit-layout-hint'), findsNothing);
            expect(find.text('Done'), findsOneWidget);

            final resizeFinder = _key('hp-resize-${target.id}');
            expect(resizeFinder, findsOneWidget);
            final container = tester
                .widgetList<Container>(
                  find.descendant(
                    of: resizeFinder,
                    matching: find.byType(Container),
                  ),
                )
                .first;
            final box = container.decoration! as BoxDecoration;
            if (theme == HpThemeId.glass) {
              expect(
                box.color!.a,
                greaterThanOrEqualTo(0.96),
                reason: 'Glass resize badge must be >= 96% opaque',
              );
            } else {
              expect(
                box.color!.a,
                equals(1.0),
                reason: '${theme.name} resize badge must be 100% opaque',
              );
            }
          }
        },
      );

      testWidgets(
        'HabitDetailScreen uses zero IntrinsicHeight, defers below-fold sections during slide-in, and keeps them intact on pop',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          final app = _makeApp();
          final h = app.repository.addHabit(
            name: 'Morning run',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
          );
          app.repository.logEntry(h, '2026-12-16', 100);
          await _pumpPhone(tester, app);

          // Open HabitDetailScreen from Today tile icon and inspect mid-slide.
          await tester.tap(_key('hp-tile-icon-${h.id}'));
          await tester.pump();
          await tester.pump(const Duration(milliseconds: 60));

          expect(find.byType(HabitDetailScreen), findsOneWidget);
          expect(
            find.descendant(
              of: find.byType(HabitDetailScreen),
              matching: find.byType(IntrinsicHeight),
            ),
            findsNothing,
            reason: '2x2 stat rows must not use two-pass IntrinsicHeight',
          );
          expect(_key('hp-habit-detail-deferred'), findsOneWidget);
          expect(_key('hp-habit-day-2026-12-16'), findsNothing);

          // After slide-in completes, below-the-fold sections mount cleanly.
          await tester.pumpAndSettle();
          expect(_key('hp-habit-detail-deferred'), findsNothing);
          expect(_key('hp-habit-day-2026-12-16'), findsOneWidget);
          expect(
            find.descendant(
              of: find.byType(HabitDetailScreen),
              matching: find.byType(IntrinsicHeight),
            ),
            findsNothing,
          );

          // Reverse slide (pop) does not revert to placeholders or trigger layout jumps.
          await tester.tap(find.text('Today').first);
          await tester.pump();
          await tester.pump(const Duration(milliseconds: 80));
          expect(_key('hp-habit-detail-deferred'), findsNothing);
          await tester.pumpAndSettle();
          expect(find.byType(HabitDetailScreen), findsNothing);

          // Under Reduce motion, below-the-fold sections render immediately.
          app.setReduceMotion(true);
          await tester.pumpAndSettle();
          await tester.tap(_key('hp-tile-icon-${h.id}'));
          await tester.pump();
          await tester.pump(const Duration(milliseconds: 16));
          expect(_key('hp-habit-detail-deferred'), findsNothing);
          expect(_key('hp-habit-day-2026-12-16'), findsOneWidget);
          await tester.pumpAndSettle();
        },
      );

      testWidgets(
        'Habit & Routine editor sheets use lightweight shadows, defer lower pickers during slide-in, and preserve dirty discard guard',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          for (final theme in [
            HpThemeId.light,
            HpThemeId.dark,
            HpThemeId.glass,
          ]) {
            final app = _makeApp(theme: theme);
            final repo = app.repository;
            final r = repo.addCategory('Morning', color: 'orange');
            final h = repo.addHabit(
              name: 'Meditate',
              kind: HabitKind.check,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
              categoryIds: [r.id],
            );
            await _pumpPhone(tester, app);

            await tester.tap(_key('hp-nav-tiles'));
            await tester.pumpAndSettle();

            // Open Habit editor and inspect Frame 1 / mid-slide state.
            await tester.tap(_key('hp-habit-row-${h.id}'));
            await tester.pump();
            await tester.pump(const Duration(milliseconds: 50));

            expect(_key('hp-habit-name'), findsOneWidget);
            expect(_key('hp-habit-editor-deferred'), findsOneWidget);
            expect(_key('hp-icon-picker'), findsNothing);

            // Verify sheet shadow is lightweight (<= 10 dp blur on Light, none on Dark/Glass).
            final sheetFrost = tester.widget<HpFrost>(
              find
                  .ancestor(
                    of: _key('hp-bottom-sheet'),
                    matching: find.byType(HpFrost),
                  )
                  .first,
            );
            if (theme == HpThemeId.light) {
              expect(sheetFrost.shadows, hasLength(1));
              expect(
                sheetFrost.shadows.first.blurRadius,
                lessThanOrEqualTo(10),
              );
            } else {
              expect(sheetFrost.shadows, isEmpty);
            }

            // After slide settles, full form mounts and dirty guard works.
            await tester.pumpAndSettle();
            expect(_key('hp-habit-editor-deferred'), findsNothing);
            expect(_key('hp-icon-picker'), findsOneWidget);

            await tester.enterText(_key('hp-habit-name'), 'Meditate daily');
            await tester.pumpAndSettle();
            await tester.tap(find.text('Cancel'));
            await tester.pumpAndSettle();
            expect(_key('hp-discard-confirm'), findsOneWidget);
            await tester.tap(find.text('Discard'));
            await tester.pumpAndSettle();
            expect(_key('hp-bottom-sheet'), findsNothing);

            // Open Routine editor and verify deferred mount + clean close.
            await tester.tap(find.text('Routines'));
            await tester.pumpAndSettle();
            await tester.tap(_key('hp-routine-row-${r.id}'));
            await tester.pump();
            await tester.pump(const Duration(milliseconds: 50));
            expect(_key('hp-routine-name'), findsOneWidget);
            expect(_key('hp-routine-editor-deferred'), findsOneWidget);
            expect(_key('hp-routine-icon-picker'), findsNothing);

            await tester.pumpAndSettle();
            expect(_key('hp-routine-editor-deferred'), findsNothing);
            await tester.tap(find.text('Cancel'));
            await tester.pumpAndSettle();
            expect(_key('hp-bottom-sheet'), findsNothing);
          }
        },
      );

      testWidgets(
        'routine carousel centres on current after delayed habit arrival and retains selection across deep scroll and ticks',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          final app = _makeApp();
          final repo = app.repository;
          final morning = repo.addCategory(
            'Morning',
            color: 'orange',
            startTime: '06:30',
            endTime: '08:00',
          );
          final midday = repo.addCategory(
            'Midday',
            color: 'aqua',
            startTime: '11:30',
            endTime: '14:00',
          );
          final evening = repo.addCategory(
            'Evening',
            color: 'blue',
            startTime: '19:00',
          );
          // Simulate categories arriving before due habits during initial sync.
          await _pumpPhone(tester, app);

          repo.addHabit(
            name: 'Fajr',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [morning.id],
          );
          repo.addHabit(
            name: 'Walk',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [midday.id],
          );
          repo.addHabit(
            name: 'Read',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [evening.id],
          );
          final bottomHabit = repo.addHabit(
            name: 'Stretch',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
          );
          for (var i = 0; i < 36; i++) {
            _addHabit(app, 'Deep habit $i');
          }
          await tester.pumpAndSettle();

          final semantics = tester.ensureSemantics();
          // Automatically centred on Midday (current at 12:00) once due habits landed.
          expect(
            find.bySemanticsLabel('Routine 2 of 3, Midday'),
            findsOneWidget,
          );

          // Select Evening, scroll to the very bottom, tick a habit, and scroll back up.
          await tester.tap(_key('hp-routine-dot-2'));
          await tester.pumpAndSettle();
          expect(
            find.bySemanticsLabel('Routine 3 of 3, Evening'),
            findsOneWidget,
          );

          final list = find.byType(ListView).first;
          for (var i = 0; i < 4; i++) {
            await tester.fling(list, const Offset(0, -1400), 2200);
            await tester.pumpAndSettle();
          }
          // Trigger a repo tick while carousel is far off-screen.
          repo.logEntry(bottomHabit, '2026-12-16', 100);
          await tester.pumpAndSettle();

          for (var i = 0; i < 4; i++) {
            await tester.fling(list, const Offset(0, 1400), 2200);
            await tester.pumpAndSettle();
          }
          expect(
            find.bySemanticsLabel('Routine 3 of 3, Evening'),
            findsOneWidget,
          );
          semantics.dispose();
        },
      );

      testWidgets(
        'completed routines show tasteful shading on Tiles Routines rows and Today timeline Done pills across all 4 themes',
        (tester) async {
          _pinClock(DateTime(2026, 12, 16, 12));
          for (final theme in HpThemeId.values) {
            final app = _makeApp(theme: theme);
            final repo = app.repository;
            final morning = repo.addCategory(
              'Morning',
              color: 'orange',
              startTime: '06:30',
            );
            final midday = repo.addCategory(
              'Midday',
              color: 'orange',
              startTime: '12:00',
            );
            final h1 = repo.addHabit(
              name: 'Done habit',
              kind: HabitKind.check,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
              categoryIds: [morning.id],
            );
            repo.addHabit(
              name: 'Open habit',
              kind: HabitKind.check,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
              categoryIds: [midday.id],
            );
            repo.logEntry(h1, '2026-12-16', 100);
            await _pumpPhone(tester, app);

            await tester.tap(_key('hp-nav-tiles'));
            await tester.pumpAndSettle();
            await tester.tap(find.text('Routines'));
            await tester.pumpAndSettle();

            final doneRow = tester.widget<Container>(
              _key('hp-routine-row-card-${morning.id}'),
            );
            final openRow = tester.widget<Container>(
              _key('hp-routine-row-card-${midday.id}'),
            );
            expect(
              (doneRow.decoration! as BoxDecoration).color,
              isNot((openRow.decoration! as BoxDecoration).color),
              reason:
                  'Tiles Routine row should shade when done (${theme.name})',
            );
            expect(_key('hp-routine-row-done-${morning.id}'), findsOneWidget);
            expect(_key('hp-routine-row-done-${midday.id}'), findsNothing);

            // Today's timeline Done pill also carries a distinct shaded tint.
            await tester.ensureVisible(
              _key('hp-timeline-status-${morning.id}'),
            );
            await tester.pumpAndSettle();
            final donePill = tester.widget<Container>(
              _key('hp-timeline-status-${morning.id}'),
            );
            final openPill = tester.widget<Container>(
              _key('hp-timeline-status-${midday.id}'),
            );
            expect(
              (donePill.decoration! as BoxDecoration).color,
              isNot((openPill.decoration! as BoxDecoration).color),
              reason: 'Timeline Done pill should be shaded (${theme.name})',
            );
          }
        },
      );
    },
  );

  group('Bottom bar hit-testing, smooth editor reveals & Today split transitions (4.0.16+35)', () {
    testWidgets(
      'tapping bottom bar labels and bottom edges switches tabs cleanly and never bleeds through to tiles underneath',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final habits = [
          for (var i = 0; i < 12; i++)
            repo.addHabit(
              name: 'Habit ${i + 1}',
              kind: HabitKind.check,
              weight: 2,
              weekdays: 127,
              startDate: '2026-12-01',
              tileSize: 'wide',
            ),
        ];
        await _pumpPhone(tester, app, size: const Size(360, 800));

        // Scroll slightly so habit tiles sit directly behind the floating bottom bar.
        await tester.drag(find.byType(ListView).first, const Offset(0, -180));
        await tester.pumpAndSettle();

        // Tap the exact label text of each tab -> switches cleanly without opening any tile.
        for (final (label, expectedTitle) in const [
          ('Tiles', 'Tiles.'),
          ('Journal', 'Journal.'),
          ('Stats', 'Stats.'),
          ('Settings', 'Settings.'),
          ('Today', 'Dec.'),
        ]) {
          final labelFinder = find.descendant(
            of: _key('hp-nav-${label.toLowerCase()}'),
            matching: find.text(label),
          );
          expect(labelFinder, findsOneWidget);
          await tester.tap(labelFinder);
          await tester.pumpAndSettle();
          expect(find.text(expectedTitle), findsOneWidget);
          expect(find.byType(HabitDetailScreen), findsNothing);
        }

        // Tap along the bottom edge and 6 dp below the visible bar surface under "Tiles"
        // -> still switches to Tiles and never hits any Today tile behind the bar.
        final barRect = tester.getRect(_key('hp-bottom-bar-surface'));
        final tilesRect = tester.getRect(_key('hp-nav-tiles'));
        await tester.tapAt(Offset(tilesRect.center.dx, barRect.bottom - 2));
        await tester.pumpAndSettle();
        expect(find.text('Tiles.'), findsOneWidget);
        expect(find.byType(HabitDetailScreen), findsNothing);

        // Return to Today, then tap in the 12 dp skirt directly below the "Stats" label.
        await tester.tap(_key('hp-nav-today'));
        await tester.pumpAndSettle();
        final statsRect = tester.getRect(_key('hp-nav-stats'));
        await tester.tapAt(Offset(statsRect.center.dx, barRect.bottom + 6));
        await tester.pumpAndSettle();
        expect(find.text('Stats.'), findsOneWidget);
        expect(find.byType(HabitDetailScreen), findsNothing);

        // Return to Today, tap the outer left/right 12 dp margins beside the bar ->
        // absorbed by hit shield, zero habit ticks and zero detail navigation.
        await tester.tap(_key('hp-nav-today'));
        await tester.pumpAndSettle();
        await tester.tapAt(Offset(4, barRect.center.dy));
        await tester.pumpAndSettle();
        await tester.tapAt(Offset(356, barRect.center.dy));
        await tester.pumpAndSettle();
        expect(find.byType(HabitDetailScreen), findsNothing);
        for (final h in habits) {
          expect(repo.db.entry(h.id, '2026-12-16'), isNull);
        }
      },
    );

    testWidgets(
      'Habit/Routine editors and HabitDetailScreen use transparent placeholders and lightweight hide-to-reveal',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final r = repo.addCategory('Morning', color: 'orange');
        final h = repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [r.id],
        );
        await _pumpPhone(tester, app);

        // 1) HabitDetailScreen: deferred placeholder is transparent (no bordered Container),
        // and reveals smoothly without error.
        await tester.tap(_key('hp-tile-icon-${h.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 50));
        expect(_key('hp-habit-detail-deferred'), findsOneWidget);
        expect(
          find.descendant(
            of: _key('hp-habit-detail-deferred'),
            matching: find.byType(Container),
          ),
          findsNothing,
        );
        await tester.pumpAndSettle();
        expect(_key('hp-habit-detail-deferred'), findsNothing);
        expect(_key('hp-habit-day-2026-12-16'), findsOneWidget);
        await tester.tap(find.text('Today').first);
        await tester.pumpAndSettle();

        // 2) Edit Habit & Edit Routine sheets: transparent placeholder on Frame 1,
        // smooth reveal by settle.
        await tester.tap(_key('hp-nav-tiles'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-habit-row-${h.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 50));
        expect(_key('hp-habit-editor-deferred'), findsOneWidget);
        expect(
          find.descendant(
            of: _key('hp-habit-editor-deferred'),
            matching: find.byType(Container),
          ),
          findsNothing,
        );
        await tester.pump(const Duration(milliseconds: 180));
        // Deferred body mounts early as sheet decelerates and starts reveal.
        expect(_key('hp-icon-picker'), findsOneWidget);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();

        await tester.tap(find.text('Routines'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-routine-row-${r.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 50));
        expect(_key('hp-routine-editor-deferred'), findsOneWidget);
        expect(
          find.descendant(
            of: _key('hp-routine-editor-deferred'),
            matching: find.byType(Container),
          ),
          findsNothing,
        );
        await tester.pumpAndSettle();
        expect(_key('hp-routine-editor-deferred'), findsNothing);
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
      },
    );

    testWidgets(
      'Today Incomplete <-> Completed animates smoothly both ways and strictly restores original habit order on untap',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final h1 = repo.addHabit(
          name: 'First habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        final h2 = repo.addHabit(
          name: 'Second habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        final h3 = repo.addHabit(
          name: 'Third habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        await _pumpPhone(tester, app);

        double topOf(Habit h) => tester.getTopLeft(_key('hp-tile-${h.id}')).dy;

        expect(topOf(h1), lessThan(topOf(h2)));
        expect(topOf(h2), lessThan(topOf(h3)));

        // Complete top habit (h1): holds briefly in Incomplete for celebration beat
        // (~350 ms), then glides smoothly down to Completed while h2 & h3 glide up.
        await tester.tap(_key('hp-check-${h1.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 80));
        expect(_key('hp-habits-section-incomplete'), findsOneWidget);
        expect(_key('hp-habits-section-completed'), findsNothing);
        expect(tester.takeException(), isNull);
        await tester.pump(const Duration(milliseconds: 340));
        expect(_key('hp-habits-section-completed'), findsOneWidget);
        expect(tester.takeException(), isNull);
        await tester.pumpAndSettle();

        expect(topOf(h2), lessThan(topOf(h3)));
        expect(topOf(h3), lessThan(topOf(h1)));

        // Untap h1 from Completed -> must return to index 0 (above h2 and h3), never at the bottom.
        await tester.tap(_key('hp-check-${h1.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 80));
        expect(tester.takeException(), isNull);
        await tester.pumpAndSettle();

        expect(_key('hp-habits-section-completed'), findsNothing);
        expect(
          topOf(h1),
          lessThan(topOf(h2)),
          reason:
              'Untapping habit #1 must restore it to the very top (index 0)',
        );
        expect(topOf(h2), lessThan(topOf(h3)));

        // Rapid consecutive taps (complete h2, then h1 mid-animation) settle cleanly in canonical order.
        await tester.tap(_key('hp-check-${h2.id}'));
        await tester.pump(const Duration(milliseconds: 60));
        await tester.tap(_key('hp-check-${h1.id}'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        // In Completed, h1 (index 0) sits above h2 (index 1).
        expect(topOf(h3), lessThan(topOf(h1)));
        expect(topOf(h1), lessThan(topOf(h2)));

        // Untap h2 -> returns between h1 (still completed) and h3 (index 2), so above h3!
        await tester.tap(_key('hp-check-${h2.id}'));
        await tester.pumpAndSettle();
        expect(topOf(h2), lessThan(topOf(h3)));
        expect(topOf(h3), lessThan(topOf(h1)));
      },
    );
  });

  group('Today 4.0.17+36 polish: icon-only edit, full-width hairline, archive pill, drag reorder', () {
    testWidgets(
      'Today habit tile body tap does nothing while icon tap opens HabitDetail, and routine icon opens Edit Routine',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final r = repo.addCategory('Morning', color: 'orange');
        final h = repo.addHabit(
          name: 'Hydrate',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [r.id],
          tileSize: 'wide',
        );
        await _pumpPhone(tester, app);

        // Tapping habit tile body (away from icon & check) does NOT open HabitDetail.
        final bodyRect = tester.getRect(_key('hp-tile-body-${h.id}'));
        await tester.tapAt(Offset(bodyRect.center.dx, bodyRect.center.dy));
        await tester.pumpAndSettle();
        expect(find.byType(HabitDetailScreen), findsNothing);

        // Tapping habit tile icon opens HabitDetail.
        await tester.tap(_key('hp-tile-icon-${h.id}'));
        await tester.pumpAndSettle();
        expect(find.byType(HabitDetailScreen), findsOneWidget);
        await tester.tap(find.text('Today').first);
        await tester.pumpAndSettle();
        expect(find.byType(HabitDetailScreen), findsNothing);

        // Tapping routine card icon opens Edit Routine sheet.
        await tester.tap(_key('hp-routine-icon-btn-${r.id}'));
        await tester.pumpAndSettle();
        expect(_key('hp-bottom-sheet'), findsOneWidget);
        expect(find.text('Edit routine'), findsOneWidget);
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
      },
    );

    testWidgets(
      'Incomplete/Completed divider extends to 18 dp right padding and Archive pill restores archived habit',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final h1 = repo.addHabit(
          name: 'Active habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        final h2 = repo.addHabit(
          name: 'Completed habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        final archived = repo.addHabit(
          name: 'Old habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        repo.logEntry(h2, '2026-12-16', 100);
        repo.archiveHabit(archived, '2026-12-16');
        await _pumpPhone(tester, app);

        // Divider spans full width up to 18 dp right padding (390 - 18 = 372).
        final incRect = tester.getRect(
          find.descendant(
            of: _key('hp-habits-section-incomplete'),
            matching: find.byType(Row),
          ),
        );
        final compRect = tester.getRect(
          find.descendant(
            of: _key('hp-habits-section-completed'),
            matching: find.byType(Row),
          ),
        );
        // Divider spans full width up to 18 dp right padding.
        final screenWidth =
            tester.view.physicalSize.width / tester.view.devicePixelRatio;
        expect(incRect.left, closeTo(18.0, 1.0));
        expect(incRect.right, closeTo(screenWidth - 18.0, 1.0));
        expect(compRect.right, closeTo(screenWidth - 18.0, 1.0));

        // Open Archive sheet from Today footer pill and restore 'Old habit'.
        final archiveBtn = _key('hp-today-archive-btn');
        await tester.scrollUntilVisible(archiveBtn, 200);
        await tester.tap(archiveBtn);
        await tester.pumpAndSettle();
        expect(find.text('Archived habits'), findsOneWidget);
        expect(find.text('Old habit'), findsOneWidget);

        await tester.tap(
          find.descendant(
            of: _key('hp-today-archived-${archived.id}'),
            matching: find.text('Restore'),
          ),
        );
        await tester.pumpAndSettle();
        expect(
          repo.habits.firstWhere((x) => x.id == archived.id).archived,
          isFalse,
        );
        expect(h1.archived, isFalse);
      },
    );

    testWidgets(
      'Edit layout hold-and-drag reorders tiles cleanly inside HomeShell without switching tabs',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final repo = app.repository;
        final h1 = repo.addHabit(
          name: 'First',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        final h2 = repo.addHabit(
          name: 'Second',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'wide',
        );
        await _pumpPhone(tester, app);

        // Enter Edit layout via long-press on h1.
        await tester.longPress(_key('hp-tile-body-${h1.id}'));
        await tester.pumpAndSettle();
        expect(find.text('Done'), findsOneWidget);
        expect(_key('hp-edit-layout-hint'), findsNothing);

        final p1 = tester.getCenter(_key('hp-tile-${h1.id}'));
        final p2 = tester.getCenter(_key('hp-tile-${h2.id}'));

        // Hold 220 ms (past 180 ms tileHoldToDrag) and drag h1 down onto h2.
        final drag = await tester.startGesture(p1);
        await tester.pump(const Duration(milliseconds: 220));
        await drag.moveTo(Offset(p1.dx + 40, p2.dy));
        await tester.pump(const Duration(milliseconds: 120));
        await drag.up();
        await tester.pumpAndSettle();

        // Still on Today tab (no accidental tab swipe) and h1 moved below h2.
        expect(_key('hp-today-habit-grid'), findsOneWidget);
        final ordered = repo.habits.where((h) => !h.archived).toList()
          ..sort((a, b) => a.position.compareTo(b.position));
        expect(ordered.map((h) => h.id).toList(), [h2.id, h1.id]);
      },
    );

    testWidgets(
      'Habit editor keeps HpIconPicker mounted across reveal without resetting or clipping the group chip row',
      (tester) async {
        _pinClock(DateTime(2026, 12, 16, 12));
        final app = _makeApp();
        final h = app.repository.addHabit(
          name: 'Morning sun',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          icon: 'sun',
          color: 'yellow',
        );
        await _pumpPhone(tester, app);

        // Open Edit habit from Tiles tab.
        await tester.tap(_key('hp-nav-tiles'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-habit-row-${h.id}'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 50));
        // Wait until deferred body mounts mid-reveal (~230 ms total).
        await tester.pump(const Duration(milliseconds: 180));
        expect(_key('hp-icon-picker'), findsOneWidget);
        final stateDuringReveal = tester.state(_key('hp-icon-picker'));
        final groupsScroll = tester.widget<SingleChildScrollView>(
          _key('hp-icon-groups'),
        );
        expect(groupsScroll.clipBehavior, Clip.hardEdge);

        // Finish reveal: HpIconPicker must remain the exact same State instance
        // (never unmounted/re-initialized when HpRevealIn settles) and its chip
        // row scroll offset must stay on the active group rather than snapping
        // back to 0.
        final offsetDuring = groupsScroll.controller!.offset;
        expect(offsetDuring, greaterThan(0));
        await tester.pumpAndSettle();
        final stateAfterSettle = tester.state(_key('hp-icon-picker'));
        expect(identical(stateDuringReveal, stateAfterSettle), isTrue);
        expect(groupsScroll.controller!.offset, closeTo(offsetDuring, 1.0));

        // Switching group chips keeps HpIconPicker stable and updates icons.
        await tester.ensureVisible(_key('hp-icon-group-0'));
        await tester.pumpAndSettle();
        await tester.tap(_key('hp-icon-group-0'));
        await tester.pumpAndSettle();
        expect(
          identical(stateDuringReveal, tester.state(_key('hp-icon-picker'))),
          isTrue,
        );
        expect(_key('hp-icon-heart'), findsOneWidget);
        expect(tester.takeException(), isNull);
      },
    );
  });
}
