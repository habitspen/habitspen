import 'dart:convert';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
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
import 'package:habits/ui/hp_form_parts.dart';
import 'package:habits/ui/today_week_header.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

http.Client _mockClient() => MockClient(
  (_) async => http.Response(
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

AppController _makeController({bool guest = false}) {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: _mockClient())
      ..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  final db = controller.repository.db;
  if (guest) {
    controller.startGuest();
  } else {
    db.setMeta('server_url', 'https://web.habitspen.com');
    db.setMeta('user_email', 'me@example.com');
    db.setMeta('user_name', 'Sharjeel');
    controller.api.token = 'tok';
    controller.signedIn = true;
  }
  controller.repository.onLocalChange = null;
  controller.selectTheme(HpThemeId.light);
  return controller;
}

Future<void> _pumpShell(
  WidgetTester tester,
  AppController app, {
  Size size = const Size(360, 760),
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  addTearDown(app.sync.stop);
  await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
  await tester.pumpAndSettle();
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('Week browsing without preselection', () {
    testWidgets(
      'swiping weeks leaves nothing selected, updates month label, shows Today pill, and returns cleanly',
      (tester) async {
        final realClock = clock;
        // Wednesday 2 Dec 2026: swiping back 1 week lands on Mon 23 Nov – Sun 29 Nov.
        clock = () => DateTime(2026, 12, 2, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeController();
        final habit = app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        app.repository.logEntry(habit, '2026-12-02', 100);

        await _pumpShell(tester, app);
        expect(find.text('Dec.'), findsOneWidget);
        expect(find.byKey(const ValueKey('hp-today-jump-pill')), findsNothing);

        // Swipe right to browse previous week (Nov 23–29).
        await tester.drag(
          find.byKey(const ValueKey('hp-week-strip')),
          const Offset(200, 0),
        );
        await tester.pumpAndSettle();

        final header = tester.widget<TodayWeekHeader>(
          find.byType(TodayWeekHeader),
        );
        expect(header.weekOffset, -1);
        expect(header.selectedIndex, -1);
        // Selected day and its 100% score remain unchanged until a day is tapped.
        expect(header.selectedDay, '2026-12-02');
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '100',
        );
        // No focus pill is shown in the browsed week.
        expect(find.byKey(const ValueKey('hp-week-focus-pill')), findsNothing);
        // Header month updated to Nov., and Today jump pill appeared.
        expect(find.text('Nov.'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-today-jump-pill')),
          findsOneWidget,
        );

        // Tapping the Today bottom tab glides back to this week even though
        // selectedDay was already today.
        await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
        await tester.pumpAndSettle();
        final afterReturn = tester.widget<TodayWeekHeader>(
          find.byType(TodayWeekHeader),
        );
        expect(afterReturn.weekOffset, 0);
        expect(afterReturn.selectedIndex, weekdayIndex('2026-12-02'));
        expect(find.text('Dec.'), findsOneWidget);
        expect(find.byKey(const ValueKey('hp-today-jump-pill')), findsNothing);
      },
    );
  });

  group('Per-section day-switch animation gating', () {
    testWidgets(
      'skips animation when nothing changed, and animates only the changed section',
      (tester) async {
        final realClock = clock;
        // Thursday 10 Dec 2026.
        clock = () => DateTime(2026, 12, 10, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeController();
        final habit = app.repository.addHabit(
          name: 'Walk',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        // Mon 7 Dec is completed; Wed 9 Dec and Thu 10 Dec are both unlogged
        // with streak 0 (so their Habits, Routines, and Footer are identical).
        app.repository.logEntry(habit, '2026-12-07', 100);

        await _pumpShell(tester, app);

        // Tap Wed 9 Dec from Thu 10 Dec (identical habits, streak 0, score, and footer).
        await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-09')));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 60));

        // Every HpRevealIn on Today must remain settled at 1.0 (zero reveal animation).
        final revealsSame = tester
            .widgetList<HpRevealIn>(find.byType(HpRevealIn))
            .toList();
        expect(revealsSame, isNotEmpty);
        for (final r in revealsSame) {
          expect(r.animation.value, 1.0);
        }
        await tester.pumpAndSettle();

        // Now tap Mon 7 Dec where Walk is completed (Habits changed, Footer unchanged).
        await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-07')));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 60));

        final revealsChanged = tester
            .widgetList<HpRevealIn>(find.byType(HpRevealIn))
            .toList();
        // Habits reveal (index 0 when no routines) is mid-animation (< 1.0),
        // while Footer reveal (index 1) stayed at 1.0!
        expect(revealsChanged.length, 2);
        expect(revealsChanged[0].animation.value, lessThan(1.0));
        expect(revealsChanged[1].animation.value, 1.0);
        await tester.pumpAndSettle();
      },
    );
  });

  group('Galaxy A01 (360 dp) single-line buttons', () {
    testWidgets('Today pill stays on the top header row at 360 dp', (
      tester,
    ) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 10, 12, 0);
      addTearDown(() => clock = realClock);

      final app = _makeController();
      await _pumpShell(tester, app, size: const Size(360, 760));

      await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-08')));
      await tester.pumpAndSettle();

      final pillRect = tester.getRect(
        find.byKey(const ValueKey('hp-today-jump-pill')),
      );
      final calRect = tester.getRect(
        find.byKey(const ValueKey('hp-today-cal-toggle')),
      );
      expect((pillRect.center.dy - calRect.center.dy).abs(), lessThan(8.0));
      expect(pillRect.right, lessThanOrEqualTo(calRect.left + 1.0));
    });

    testWidgets(
      'Guest Settings Create account button stays on a single line at 360 dp',
      (tester) async {
        final app = _makeController(guest: true);
        await _pumpShell(tester, app, size: const Size(360, 760));

        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();

        final loginBtn = find.byKey(const ValueKey('hp-guest-log-in'));
        final createBtn = find.byKey(const ValueKey('hp-guest-create-account'));
        expect(loginBtn, findsOneWidget);
        expect(createBtn, findsOneWidget);

        final loginRect = tester.getRect(loginBtn);
        final createRect = tester.getRect(createBtn);
        // Same horizontal row and same single-line height (48 dp).
        expect((loginRect.center.dy - createRect.center.dy).abs(), lessThan(2));
        expect(createRect.height, moreOrLessEquals(loginRect.height, epsilon: 1));
        expect(createRect.height, lessThanOrEqualTo(52));
      },
    );
  });

  group('Visual polish: calendar sizing, light grey selection, and circular FABs', () {
    testWidgets(
      'week pill is 34 dp, month circle is 36 dp, Light date selection is #E4E4E9, and FABs are circles',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 10, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeController();
        await _pumpShell(tester, app, size: const Size(360, 760));

        // Week focus pill: 34 dp wide, soft light grey #E4E4E9 in Light mode.
        final focusPillFinder = find.byKey(const ValueKey('hp-week-focus-pill'));
        expect(tester.getRect(focusPillFinder).width, moreOrLessEquals(34, epsilon: 0.5));
        final focusBox = tester.widget<DecoratedBox>(focusPillFinder);
        expect(
          (focusBox.decoration as BoxDecoration).color,
          const Color(0xFFE4E4E9),
        );
        // Selected date text uses dark ink #0A0A0A on light grey.
        final selectedDayText = tester
            .widgetList<Text>(
              find.descendant(
                of: find.byKey(const ValueKey('hp-week-day-2026-12-10')),
                matching: find.text('10'),
              ),
            )
            .single;
        expect(selectedDayText.style?.color, const Color(0xFF0A0A0A));

        // Today + Create FAB is a complete circle.
        final todayFabContainers = tester
            .widgetList<Container>(
              find.descendant(
                of: find.byKey(const ValueKey('hp-today-fab')),
                matching: find.byType(Container),
              ),
            )
            .where((c) => c.decoration is BoxDecoration)
            .toList();
        expect(
          (todayFabContainers.first.decoration as BoxDecoration).shape,
          BoxShape.circle,
        );

        // Open full-scale month calendar: selected circle is 36×36 and #E4E4E9.
        await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
        await tester.pumpAndSettle();
        final calDayAnim = tester.widget<AnimatedContainer>(
          find.descendant(
            of: find.byKey(const ValueKey('hp-cal-day-2026-12-10')),
            matching: find.byType(AnimatedContainer),
          ),
        );
        expect(calDayAnim.constraints?.maxWidth, 36);
        expect(calDayAnim.constraints?.maxHeight, 36);
        expect(
          (calDayAnim.decoration as BoxDecoration).color,
          const Color(0xFFE4E4E9),
        );
        final calDayText = tester.widget<Text>(
          find.descendant(
            of: find.byKey(const ValueKey('hp-cal-day-2026-12-10')),
            matching: find.text('10'),
          ),
        );
        expect(calDayText.style?.color, const Color(0xFF0A0A0A));

        // Dark mode keeps its dark-theme selection highlight (#2E2E33 + light ink).
        app.selectTheme(HpThemeId.dark);
        await tester.pumpAndSettle();
        final darkCalAnim = tester.widget<AnimatedContainer>(
          find.descendant(
            of: find.byKey(const ValueKey('hp-cal-day-2026-12-10')),
            matching: find.byType(AnimatedContainer),
          ),
        );
        expect(
          (darkCalAnim.decoration as BoxDecoration).color,
          const Color(0xFF2E2E33),
        );

        // Switch to Journal tab: Pen FAB is a complete circle and empty CTA is centered.
        await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
        await tester.pumpAndSettle();
        final journalFabContainers = tester
            .widgetList<Container>(
              find.descendant(
                of: find.byKey(const ValueKey('hp-journal-new')),
                matching: find.byType(Container),
              ),
            )
            .where((c) => c.decoration is BoxDecoration)
            .toList();
        expect(
          (journalFabContainers.first.decoration as BoxDecoration).shape,
          BoxShape.circle,
        );
        final emptyJournalCta = find.byKey(const ValueKey('hp-journal-empty-cta'));
        expect(emptyJournalCta, findsOneWidget);
        expect(tester.getCenter(emptyJournalCta).dx, closeTo(180.0, 2.0));
      },
    );
  });

  group('Today empty states & Edit layout stability (4.0.21+40)', () {
    testWidgets(
      'empty Today shows centered Create habit + Write about today without Archive',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 19, 11, 0);
        addTearDown(() => clock = realClock);

        final app = _makeController();
        await _pumpShell(tester, app, size: const Size(360, 760));

        expect(find.byKey(const ValueKey('hp-today-archive-btn')), findsNothing);
        final createBtn = find.byKey(const ValueKey('hp-today-create-habit'));
        final writeBtn = find.byKey(const ValueKey('hp-today-journal-add'));
        expect(createBtn, findsOneWidget);
        expect(writeBtn, findsOneWidget);
        // Combined group is horizontally centered on the 360 dp screen.
        final cRect = tester.getRect(createBtn);
        final wRect = tester.getRect(writeBtn);
        final groupCenter = (cRect.left + wRect.right) / 2;
        if ((cRect.center.dy - wRect.center.dy).abs() < 4) {
          expect(groupCenter, closeTo(180.0, 4.0));
        } else {
          expect(cRect.center.dx, closeTo(180.0, 4.0));
          expect(wRect.center.dx, closeTo(180.0, 4.0));
        }
      },
    );

    testWidgets(
      'Edit layout keeps compact tile columns stable on 360 dp, prevents own-slot ping-pong, hides resize badges during drag, and swaps FAB to Done pill',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 19, 11, 0);
        addTearDown(() => clock = realClock);

        final app = _makeController();
        final repo = app.repository;
        final morningRun = repo.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        final meditate = repo.addHabit(
          name: 'Meditate',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        final drinkWater = repo.addHabit(
          name: 'Drink water',
          kind: HabitKind.percent,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        final noSugar = repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
        );

        await _pumpShell(tester, app, size: const Size(360, 760));

        final beforeDrink = tester.getRect(
          find.byKey(ValueKey('hp-tile-${drinkWater.id}')),
        );
        final beforeSugar = tester.getRect(
          find.byKey(ValueKey('hp-tile-${noSugar.id}')),
        );
        expect(beforeDrink.left, lessThan(beforeSugar.left));

        // Tap Edit layout: top Edit button hides, + FAB turns into floating Done pill,
        // and Drink water / No sugar stay in the exact same left/right columns!
        await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
        await tester.pumpAndSettle();

        expect(find.byKey(const ValueKey('hp-edit-layout-btn')), findsNothing);
        expect(find.byKey(const ValueKey('hp-today-fab')), findsNothing);
        expect(find.byKey(const ValueKey('hp-edit-layout-done')), findsOneWidget);

        final editDrink = tester.getRect(
          find.byKey(ValueKey('hp-tile-${drinkWater.id}')),
        );
        final editSugar = tester.getRect(
          find.byKey(ValueKey('hp-tile-${noSugar.id}')),
        );
        expect(editDrink.left, closeTo(beforeDrink.left, 1.0));
        expect(editSugar.left, closeTo(beforeSugar.left, 1.0));

        // Hold Morning run and nudge slightly inside its own slot: zero swaps,
        // and resize badges fade out while dragging.
        final runCenter = tester.getCenter(
          find.byKey(ValueKey('hp-tile-${morningRun.id}')),
        );
        final medCenter = tester.getCenter(
          find.byKey(ValueKey('hp-tile-${meditate.id}')),
        );
        final drag = await tester.startGesture(runCenter);
        await tester.pump(const Duration(milliseconds: 220));
        await drag.moveBy(const Offset(8, 4));
        await tester.pump(const Duration(milliseconds: 200));

        final badgeOpacities = tester
            .widgetList<AnimatedOpacity>(
              find.ancestor(
                of: find.byKey(ValueKey('hp-resize-${meditate.id}')),
                matching: find.byType(AnimatedOpacity),
              ),
            )
            .toList();
        expect(badgeOpacities.first.opacity, 0.0);

        // Drag onto Meditate -> swaps cleanly once, then stays put.
        await drag.moveTo(medCenter);
        await tester.pump(const Duration(milliseconds: 220));
        await drag.up();
        await tester.pumpAndSettle();

        final ordered = repo.habits.where((h) => !h.archived).toList()
          ..sort((a, b) => a.position.compareTo(b.position));
        expect(ordered.map((h) => h.id).toList(), [
          meditate.id,
          morningRun.id,
          drinkWater.id,
          noSugar.id,
        ]);

        // Tapping floating Done pill exits Edit layout and restores + FAB & Edit layout button.
        await tester.tap(find.byKey(const ValueKey('hp-edit-layout-done')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('hp-edit-layout-done')), findsNothing);
        expect(find.byKey(const ValueKey('hp-today-fab')), findsOneWidget);
        expect(find.byKey(const ValueKey('hp-edit-layout-btn')), findsOneWidget);
      },
    );
  });
}
