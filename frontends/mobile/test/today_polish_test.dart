// Today polish (the owner, 12 December 2026): the routine card's arrow,
// folding rows and habit icons, the Current button, the slower Tiles /
// Journal / Stats icon motion, the tick / counter / flame, the smooth %
// bar and the lighter tab-bar blur.
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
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
import 'package:habits/ui/home_shell.dart' show navIconMotionDuration;
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/today_carousel.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

http.Client _mockClient() => MockClient(
  (request) async => http.Response(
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
  ),
);

AppController _makeApp() {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: _mockClient())
      ..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  final db = controller.repository.db;
  db.setMeta('server_url', 'https://web.habitspen.com');
  db.setMeta('user_email', 'me@example.com');
  controller.api.token = 'tok';
  controller.signedIn = true;
  controller.repository.onLocalChange = null;
  controller.selectTheme(HpThemeId.light);
  return controller;
}

Future<void> _pump(WidgetTester tester, AppController app) async {
  tester.view.physicalSize = const Size(390, 844);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  addTearDown(app.sync.stop);
  await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
  await tester.pumpAndSettle();
}

/// Morning 06:30–08:00 (Read, book icon), Midday 13:00–17:00 (Water,
/// automatic icon), Evening 18:00 (Stretch). At 12:30 Morning is "Now" on
/// the timeline (not done) and centred, but its time is over: Current is
/// Midday, the next to start.
({HabitCategory morning, HabitCategory midday, Habit read, Habit water})
_routines(Repository repo) {
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '06:30',
    endTime: '08:00',
  );
  final midday = repo.addCategory(
    'Midday',
    color: 'aqua',
    startTime: '13:00',
    endTime: '17:00',
  );
  final evening = repo.addCategory(
    'Evening',
    color: 'blue',
    startTime: '18:00',
  );
  Habit add(String name, HabitCategory c, {String icon = ''}) => repo.addHabit(
    name: name,
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: '2026-12-01',
    icon: icon,
    categoryIds: [c.id],
  );
  final read = add('Read', morning, icon: 'book');
  final water = add('Water', midday);
  add('Stretch', evening);
  return (morning: morning, midday: midday, read: read, water: water);
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));
  late DateTime Function() realClock;
  setUp(() {
    realClock = clock;
    clock = () => DateTime(2026, 12, 8, 12, 30); // Tue 8 Dec, 12:30
  });
  tearDown(() => clock = realClock);

  group('routine card arrow, folding rows and habit icons', () {
    testWidgets('the arrow turns over, the words swap and the rows fold both '
        'ways, each row with its habit icon', (tester) async {
      final app = _makeApp();
      final r = _routines(app.repository);
      await _pump(tester, app);
      await tester.tap(find.byKey(const ValueKey('hp-routine-dot-0')));
      await tester.pumpAndSettle();

      final card = find.byKey(ValueKey('hp-routine-card-${r.morning.id}'));
      AnimatedRotation arrow() => tester.widget<AnimatedRotation>(
        find.byKey(ValueKey('hp-routine-arrow-${r.morning.id}')),
      );
      expect(
        find.descendant(of: card, matching: find.text('Tap to open')),
        findsOneWidget,
      );
      expect(arrow().turns, 0.0);

      await tester.tap(
        find.byKey(ValueKey('hp-routine-header-${r.morning.id}')),
      );
      await tester.pumpAndSettle();
      expect(arrow().turns, 0.5);
      expect(
        find.descendant(of: card, matching: find.text('Close')),
        findsOneWidget,
      );
      // The count stays visible while open.
      expect(
        find.descendant(of: card, matching: find.text('0 of 1 habit')),
        findsOneWidget,
      );
      final icon = tester.widget<HpIcon>(
        find.descendant(
          of: find.byKey(
            ValueKey('hp-routine-row-icon-${r.morning.id}-${r.read.id}'),
          ),
          matching: find.byType(HpIcon),
        ),
      );
      expect(icon.name, HpIconName.book); // the habit's own icon

      // Closing folds the rows away instead of dropping them at once.
      await tester.tap(
        find.byKey(ValueKey('hp-routine-header-${r.morning.id}')),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(
        find.byKey(ValueKey('hp-routine-open-${r.morning.id}')),
        findsOneWidget,
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(ValueKey('hp-routine-open-${r.morning.id}')),
        findsNothing,
      );
      expect(arrow().turns, 0.0);
      expect(
        find.descendant(of: card, matching: find.text('Tap to open')),
        findsOneWidget,
      );
    });

    testWidgets('a habit with no icon of its own shows the automatic one', (
      tester,
    ) async {
      final app = _makeApp();
      final r = _routines(app.repository);
      await _pump(tester, app);
      await tester.tap(find.byKey(ValueKey('hp-routine-dot-1')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(ValueKey('hp-routine-header-${r.midday.id}')),
      );
      await tester.pumpAndSettle();
      final icon = tester.widget<HpIcon>(
        find.descendant(
          of: find.byKey(
            ValueKey('hp-routine-row-icon-${r.midday.id}-${r.water.id}'),
          ),
          matching: find.byType(HpIcon),
        ),
      );
      expect(icon.name, hpHabitIcon(r.water));
    });
  });

  group('Current button', () {
    testWidgets('slides to the routine whose time it is, then goes quiet', (
      tester,
    ) async {
      final semantics = tester.ensureSemantics();
      final app = _makeApp();
      _routines(app.repository);
      await _pump(tester, app);

      expect(find.bySemanticsLabel('Routine 2 of 3, Midday'), findsOneWidget);
      expect(find.bySemanticsLabel('Current routine, shown'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('hp-routine-dot-0')));
      await tester.pumpAndSettle();
      expect(find.bySemanticsLabel('Routine 1 of 3, Morning'), findsOneWidget);
      expect(find.bySemanticsLabel('Show the current routine'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('hp-routine-current')));
      // Still sliding a moment later, settled within the slide's time.
      await tester.pump(const Duration(milliseconds: 150));
      expect(find.bySemanticsLabel('Routine 1 of 3, Morning'), findsOneWidget);
      await tester.pumpAndSettle();
      expect(find.bySemanticsLabel('Routine 2 of 3, Midday'), findsOneWidget);
      expect(find.bySemanticsLabel('Current routine, shown'), findsOneWidget);
      semantics.dispose();
    });

    testWidgets('only on today', (tester) async {
      final app = _makeApp();
      _routines(app.repository);
      await _pump(tester, app);
      expect(find.byKey(const ValueKey('hp-routine-current')), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-07')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-routine-current')), findsNothing);
      await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-09')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-routine-current')), findsNothing);
    });

    test('the slide takes longer for far cards, within 380–650 ms', () {
      expect(currentSlideDuration(1).inMilliseconds, 380);
      expect(currentSlideDuration(3).inMilliseconds, 560);
      expect(currentSlideDuration(12).inMilliseconds, 650);
    });

    testWidgets(
      'many routines never overlap the Current button, even at large text',
      (tester) async {
        final app = _makeApp();
        final repo = app.repository;
        for (var i = 0; i < 16; i++) {
          final hour = (6 + i).toString().padLeft(2, '0');
          final c = repo.addCategory(
            'Routine ${i + 1}',
            color: 'orange',
            startTime: '$hour:00',
          );
          repo.addHabit(
            name: 'Habit ${i + 1}',
            kind: HabitKind.check,
            weight: 2,
            weekdays: 127,
            startDate: '2026-12-01',
            categoryIds: [c.id],
          );
        }
        await _pump(tester, app);

        final dotsRect = tester.getRect(
          find.byKey(const ValueKey('hp-routine-dots-scroll')),
        );
        final currentRect = tester.getRect(
          find.byKey(const ValueKey('hp-routine-current')),
        );
        expect(
          dotsRect.right,
          lessThanOrEqualTo(currentRect.left - 8),
          reason: 'routine dots must stay clear of the Current button',
        );
        expect(dotsRect.left, greaterThanOrEqualTo(14));

        // Even on a narrow 360 dp screen at 1.6x text scale, zero overlap.
        tester.view.physicalSize = const Size(360, 800);
        tester.platformDispatcher.textScaleFactorTestValue = 1.6;
        addTearDown(
          () => tester.platformDispatcher.clearTextScaleFactorTestValue(),
        );
        await tester.pumpAndSettle();

        final narrowDotsRect = tester.getRect(
          find.byKey(const ValueKey('hp-routine-dots-scroll')),
        );
        final narrowCurrentRect = tester.getRect(
          find.byKey(const ValueKey('hp-routine-current')),
        );
        expect(
          narrowDotsRect.right,
          lessThanOrEqualTo(narrowCurrentRect.left - 8),
        );
      },
    );
  });

  group('tab bar', () {
    test('Tiles, Journal and Stats play their icon motion longer than '
        'Today and Settings', () {
      for (final icon in [HpIconName.today, HpIconName.settings]) {
        expect(navIconMotionDuration(icon).inMilliseconds, 620);
      }
      for (final icon in [
        HpIconName.tiles,
        HpIconName.journal,
        HpIconName.stats,
      ]) {
        expect(navIconMotionDuration(icon).inMilliseconds, 880);
      }
    });

    test('all themes use zero live bar blur for steady 60 fps', () {
      expect(HpTokens.light.barBlurSigma, 0);
      expect(HpTokens.dark.barBlurSigma, 0);
      expect(HpTokens.black.barBlurSigma, 0);
      expect(HpTokens.glass.barBlurSigma, 0);
    });
  });

  group('tick, counter and flame', () {
    Widget host(Widget child) => MaterialApp(
      theme: hpThemeData(HpThemeId.light),
      home: Scaffold(body: Center(child: child)),
    );

    testWidgets('un-ticking shrinks the fill away instead of snapping off', (
      tester,
    ) async {
      Widget circle(bool checked) =>
          host(HpTickCircle(checked: checked, color: Colors.orange));
      await tester.pumpWidget(circle(true));
      expect(find.byType(HpIcon), findsOneWidget);
      await tester.pumpWidget(circle(false));
      await tester.pump(const Duration(milliseconds: 40));
      expect(find.byType(HpIcon), findsOneWidget); // still fading out
      await tester.pumpAndSettle();
      expect(find.byType(HpIcon), findsNothing);
      // Ticking settles within its 520 ms.
      await tester.pumpWidget(circle(true));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 150));
      expect(
        tester.widget<HpIcon>(find.byType(HpIcon)).drawProgress,
        lessThan(1),
      );
      await tester.pump(HpTickCircle.onDuration);
      expect(tester.widget<HpIcon>(find.byType(HpIcon)).drawProgress, 1.0);
    });

    testWidgets('the count rolls only the digits that change, after a beat', (
      tester,
    ) async {
      final style = HpType.body(16);
      Widget number(int v) => host(
        HpRollingNumber(
          value: v,
          style: style,
          delay: const Duration(milliseconds: 120),
        ),
      );
      await tester.pumpWidget(number(12));
      expect(find.text('12'), findsOneWidget);
      await tester.pumpWidget(number(13));
      await tester.pump(const Duration(milliseconds: 250));
      expect(find.text('1'), findsOneWidget); // the tens stay put
      expect(find.text('2'), findsOneWidget); // leaving
      expect(find.text('3'), findsOneWidget); // arriving
      await tester.pumpAndSettle();
      expect(find.text('13'), findsOneWidget);

      // 9 -> 10: both places roll.
      await tester.pumpWidget(number(9));
      await tester.pumpAndSettle();
      await tester.pumpWidget(number(10));
      await tester.pump(const Duration(milliseconds: 250));
      expect(find.text('1'), findsOneWidget);
      expect(find.text('0'), findsOneWidget);
      expect(find.text('9'), findsOneWidget);
      await tester.pumpAndSettle();
      expect(find.text('10'), findsOneWidget);
    });

    testWidgets('a tick rolls the streak and lights the flame without a grey '
        'snap', (tester) async {
      final app = _makeApp();
      final repo = app.repository;
      final h = repo.addHabit(
        name: 'Walk',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-12-01',
      );
      for (var d = 1; d <= 7; d++) {
        repo.logEntry(h, '2026-12-0$d', 100);
      }
      await _pump(tester, app);
      final streak = find.byKey(ValueKey('hp-streak-${h.id}'));
      expect(
        find.descendant(of: streak, matching: find.text('7')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(ValueKey('hp-check-${h.id}')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 140));
      // The flame is warming: still partly grey, no longer at rest-grey.
      expect(
        find.descendant(of: streak, matching: find.byType(ColorFiltered)),
        findsOneWidget,
      );
      await tester.pump(const Duration(milliseconds: 160));
      expect(
        find.descendant(of: streak, matching: find.text('8')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: streak, matching: find.text('7')),
        findsOneWidget,
      );
      await tester.pumpAndSettle();
      expect(
        find.descendant(of: streak, matching: find.text('8')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: streak, matching: find.byType(ColorFiltered)),
        findsNothing,
      );
    });

    testWidgets(
      '0 <-> 1 streak roll keeps flame and digit aligned with zero layout shift',
      (tester) async {
        // Load real Urbanist-Bold where '0' (1209) is nearly twice '1' (660).
        final loader = FontLoader(HpFonts.body)
          ..addFont(
            Future.value(
              ByteData.sublistView(
                File('assets/fonts/Urbanist-Bold.ttf').readAsBytesSync(),
              ),
            ),
          );
        // The new font asks for a redraw, which arrives in real time: let it, and
        // draw it, before the screen under test is there (Flutter 3.50).
        await tester.runAsync(loader.load);
        await tester.pump();

        final app = _makeApp();
        final repo = app.repository;
        final h = repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-08',
          tileSize: 'compact',
        );
        await _pump(tester, app);

        final streak = find.byKey(ValueKey('hp-streak-${h.id}'));
        final initialStreakRect = tester.getRect(streak);
        final initialZeroLeft = tester
            .getTopLeft(find.descendant(of: streak, matching: find.text('0')))
            .dx;

        // Tick 0 -> 1: check mid-animation and settled rects stay identical.
        await tester.tap(find.byKey(ValueKey('hp-check-${h.id}')));
        await tester.pump();
        for (final ms in [80, 150, 260, 420]) {
          await tester.pump(Duration(milliseconds: ms));
          final rect = tester.getRect(streak);
          expect(rect.left, closeTo(initialStreakRect.left, 0.01));
          expect(rect.width, closeTo(initialStreakRect.width, 0.01));
          final one = find.descendant(of: streak, matching: find.text('1'));
          if (one.evaluate().isNotEmpty) {
            expect(tester.getTopLeft(one).dx, closeTo(initialZeroLeft, 0.01));
          }
        }
        await tester.pumpAndSettle();
        expect(
          tester.getRect(streak).left,
          closeTo(initialStreakRect.left, 0.01),
        );
        expect(
          tester.getRect(streak).width,
          closeTo(initialStreakRect.width, 0.01),
        );
        expect(
          tester
              .getTopLeft(find.descendant(of: streak, matching: find.text('1')))
              .dx,
          closeTo(initialZeroLeft, 0.01),
        );

        // Untick 1 -> 0: still zero layout shift.
        await tester.tap(find.byKey(ValueKey('hp-check-${h.id}')));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 220));
        expect(
          tester.getRect(streak).left,
          closeTo(initialStreakRect.left, 0.01),
        );
        expect(
          tester.getRect(streak).width,
          closeTo(initialStreakRect.width, 0.01),
        );
        await tester.pumpAndSettle();
        expect(
          tester
              .getTopLeft(find.descendant(of: streak, matching: find.text('0')))
              .dx,
          closeTo(initialZeroLeft, 0.01),
        );
      },
    );
  });

  group('% bar', () {
    testWidgets('the fill follows the finger between steps; the saved value '
        'snaps to 5', (tester) async {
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
      await _pump(tester, app);
      final bar = find.byKey(ValueKey('hp-percent-bar-${h.id}'));
      final fillFinder = find.descendant(
        of: bar,
        matching: find.byKey(const ValueKey('hp-percent-fill')),
      );
      double fill() =>
          ((tester.widget<CustomPaint>(fillFinder).painter as dynamic).fill
                  as ValueNotifier<double>)
              .value;
      final rect = tester.getRect(fillFinder);

      final gesture = await tester.startGesture(
        Offset(rect.left + rect.width * 0.10, rect.center.dy),
      );
      for (var i = 1; i <= 8; i++) {
        await gesture.moveTo(
          Offset(rect.left + rect.width * (0.10 + 0.0465 * i), rect.center.dy),
        );
        await tester.pump(const Duration(milliseconds: 16));
      }
      await tester.pump(const Duration(milliseconds: 150));
      // 47.2%: between the 45 and 50 steps, not snapped.
      expect(fill(), closeTo(0.472, 0.01));
      await gesture.up();
      await tester.pumpAndSettle();
      expect(repo.db.entry(h.id, '2026-12-08')?.value, 45);
      expect(fill(), closeTo(0.45, 0.001));
    });
  });
}
