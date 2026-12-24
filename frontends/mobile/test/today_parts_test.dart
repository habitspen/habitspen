// Today's habit grid parts (owner, 19 Dec 2026, decisions G2 and G3 in
// docs/trackers/decisions-ui-and-product.md): no Incomplete heading, a
// Completed heading without a count that folds and is remembered on this
// phone, and an Edit layout that never mixes not-done and done tiles.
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
import 'package:habits/ui/today_habit_grid.dart';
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

AppController _makeController() {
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

Future<void> _pumpShell(WidgetTester tester, AppController app) async {
  // Tall enough that every tile is on screen, so drags need no scrolling;
  // wide enough that the test font (far wider than Outfit) keeps the Edit
  // layout button beside "Habits", as on a 360 dp phone.
  tester.view.physicalSize = const Size(480, 1600);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  addTearDown(app.sync.stop);
  await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
  await tester.pumpAndSettle();
}

const _day = '2026-12-19';

Finder _tile(Habit h) => find.byKey(ValueKey('hp-tile-${h.id}'));
final _heading = find.byKey(const ValueKey('hp-habits-section-completed'));

/// Five compact check habits, created A, D, B, E, C so the habit order mixes
/// the two parts; D and E are done today.
({Habit a, Habit b, Habit c, Habit d, Habit e}) _seed(Repository repo) {
  Habit add(String name) => repo.addHabit(
    name: name,
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: '2026-12-01',
  );
  final a = add('Alpha');
  final d = add('Delta');
  final b = add('Bravo');
  final e = add('Echo');
  final c = add('Charlie');
  repo.logEntry(d, _day, 100);
  repo.logEntry(e, _day, 100);
  return (a: a, b: b, c: c, d: d, e: e);
}

/// The habit order's names, of the not-done or the done (seeded) habits.
List<String> _order(Repository repo, {required bool done}) {
  const doneNames = {'Delta', 'Echo'};
  final active = repo.habits.where((h) => !h.archived).toList()
    ..sort((x, y) => x.position.compareTo(y.position));
  return [
    for (final h in active)
      if (doneNames.contains(h.name) == done) h.name,
  ];
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  late DateTime Function() realClock;
  setUp(() {
    realClock = clock;
    clock = () => DateTime(2026, 12, 19, 11, 0);
  });
  tearDown(() => clock = realClock);

  testWidgets('Today shows no Incomplete heading and a count-free Completed '
      'heading below the not-done tiles', (tester) async {
    final app = _makeController();
    final h = _seed(app.repository);
    await _pumpShell(tester, app);

    expect(find.text('Incomplete'), findsNothing);
    expect(_heading, findsOneWidget);
    expect(
      find.descendant(of: _heading, matching: find.text('Completed')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: _heading, matching: find.text('2')),
      findsNothing,
    );
    final headingTop = tester.getRect(_heading).top;
    for (final t in [h.a, h.b, h.c]) {
      expect(tester.getRect(_tile(t)).bottom, lessThan(headingTop));
    }
    for (final t in [h.d, h.e]) {
      expect(tester.getRect(_tile(t)).top, greaterThan(headingTop));
    }

    // A little more room above "Write about today": 36 dp under the grid.
    final grid = tester.getRect(
      find.byKey(const ValueKey('hp-today-habit-grid')),
    );
    final pill = tester.getRect(
      find.byKey(const ValueKey('hp-today-journal-add')),
    );
    expect(pill.top - grid.bottom, greaterThanOrEqualTo(35.5));
  });

  testWidgets('the Completed heading folds and opens its tiles and the choice '
      'is kept on this phone', (tester) async {
    final app = _makeController();
    final h = _seed(app.repository);
    await _pumpShell(tester, app);
    expect(app.todayCompletedFolded, isFalse);
    expect(_tile(h.d), findsOneWidget);

    await tester.tap(_heading);
    await tester.pumpAndSettle();
    expect(_tile(h.d), findsNothing);
    expect(_tile(h.e), findsNothing);
    expect(_heading, findsOneWidget);
    expect(app.todayCompletedFolded, isTrue);
    expect(app.repository.db.meta(AppController.todayCompletedFoldedKey), 'on');

    await tester.tap(_heading);
    await tester.pumpAndSettle();
    expect(_tile(h.d), findsOneWidget);
    expect(app.todayCompletedFolded, isFalse);
  });

  testWidgets('a folded Completed section stays folded the next time Today '
      'opens', (tester) async {
    final app = _makeController();
    final h = _seed(app.repository);
    app.setTodayCompletedFolded(true);
    await _pumpShell(tester, app);

    expect(_heading, findsOneWidget);
    expect(_tile(h.d), findsNothing);
    expect(_tile(h.a), findsOneWidget);
  });

  testWidgets('Edit layout keeps the two parts apart, with nothing moving on '
      'entering it', (tester) async {
    final app = _makeController();
    final h = _seed(app.repository);
    await _pumpShell(tester, app);

    final all = [h.a, h.b, h.c, h.d, h.e];
    final before = {for (final t in all) t.id: tester.getRect(_tile(t))};
    final headingBefore = tester.getRect(_heading);

    await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
    await tester.pumpAndSettle();

    expect(_heading, findsOneWidget);
    expect(tester.getRect(_heading).top, closeTo(headingBefore.top, 1.0));
    for (final t in all) {
      final r = tester.getRect(_tile(t));
      expect(r.left, closeTo(before[t.id]!.left, 1.0), reason: t.name);
      expect(r.top, closeTo(before[t.id]!.top, 1.0), reason: t.name);
    }
  });

  testWidgets('a dragged tile stays inside its own part', (tester) async {
    final app = _makeController();
    final repo = app.repository;
    final h = _seed(repo);
    await _pumpShell(tester, app);
    await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
    await tester.pumpAndSettle();

    // Alpha (first not-done tile) dragged far below the done tiles.
    final headingTop = tester.getRect(_heading).top;
    final belowDone =
        tester.getRect(_tile(h.e)).bottomLeft + const Offset(40, 80);
    final drag = await tester.startGesture(tester.getCenter(_tile(h.a)));
    await tester.pump(tileHoldToDrag + const Duration(milliseconds: 40));
    for (var i = 1; i <= 4; i++) {
      final from = tester.getCenter(_tile(h.a));
      await drag.moveTo(Offset.lerp(from, belowDone, i / 4)!);
      await tester.pump(const Duration(milliseconds: 200));
    }
    // The lifted tile never hovers over the Completed part.
    final lifted = find.byWidgetPredicate(
      (w) => w is TodayHabitTileCard && w.lifted,
    );
    expect(lifted, findsOneWidget);
    expect(tester.getRect(lifted).center.dy, lessThan(headingTop));
    await drag.up();
    await tester.pumpAndSettle();

    expect(_order(repo, done: false), ['Bravo', 'Charlie', 'Alpha']);
    expect(_order(repo, done: true), ['Delta', 'Echo']);
    expect(
      tester.getRect(_tile(h.a)).bottom,
      lessThan(tester.getRect(_heading).top),
    );

    // Echo (a done tile) dragged far up: it moves only among the done tiles.
    final aboveAll = tester.getRect(_tile(h.d)).center - const Offset(0, 400);
    final drag2 = await tester.startGesture(tester.getCenter(_tile(h.e)));
    await tester.pump(tileHoldToDrag + const Duration(milliseconds: 40));
    final echoStart = tester.getCenter(_tile(h.e));
    for (var i = 1; i <= 4; i++) {
      await drag2.moveTo(
        Offset.lerp(
          echoStart,
          Offset(tester.getCenter(_tile(h.d)).dx, aboveAll.dy),
          i / 4,
        )!,
      );
      await tester.pump(const Duration(milliseconds: 200));
    }
    expect(
      tester.getRect(lifted).center.dy,
      greaterThan(tester.getRect(_heading).bottom),
    );
    await drag2.up();
    await tester.pumpAndSettle();

    expect(_order(repo, done: false), ['Bravo', 'Charlie', 'Alpha']);
    expect(_order(repo, done: true), ['Echo', 'Delta']);
    for (final t in [h.d, h.e]) {
      expect(
        tester.getRect(_tile(t)).top,
        greaterThan(tester.getRect(_heading).bottom - 1),
      );
    }
  });

  testWidgets('the accessible move actions stay inside the tile\'s own part', (
    tester,
  ) async {
    final handle = tester.ensureSemantics();
    final app = _makeController();
    final repo = app.repository;
    _seed(repo);
    await _pumpShell(tester, app);
    await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
    await tester.pumpAndSettle();

    Map<String, VoidCallback> actionsOf(String name) {
      final s = tester.widget<Semantics>(
        find.byWidgetPredicate(
          (w) =>
              w is Semantics &&
              w.properties.label == '$name, hold and drag to reorder',
        ),
      );
      return {
        for (final e in s.properties.customSemanticsActions!.entries)
          e.key.label!: e.value,
      };
    }

    // Delta is the first done tile: nothing earlier in its part.
    expect(actionsOf('Delta').keys, ['Move Delta later']);
    // Charlie is the last not-done tile: nothing later in its part.
    expect(actionsOf('Charlie').keys, ['Move Charlie earlier']);

    // Moving Bravo later puts it after Charlie, never among the done tiles.
    actionsOf('Bravo')['Move Bravo later']!();
    await tester.pumpAndSettle();
    expect(_order(repo, done: false), ['Alpha', 'Charlie', 'Bravo']);
    expect(_order(repo, done: true), ['Delta', 'Echo']);
    handle.dispose();
  });
}
