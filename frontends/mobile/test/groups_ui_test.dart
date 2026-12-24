// Groups on Tiles and Today (decisions G12–G27 in
// docs/trackers/decisions-ui-and-product.md): Group mode, the sheets, the
// headings that fold and are remembered per screen, Reorder with group
// headings, and Today's parts that never mix.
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
import 'package:habits/ui/hp_theme.dart';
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
      'changes': <String, Object>{},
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
  tester.view.physicalSize = const Size(480, 1600);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  addTearDown(app.sync.stop);
  await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
  await tester.pumpAndSettle();
}

Future<void> _openTiles(WidgetTester tester) async {
  await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
  await tester.pumpAndSettle();
}

const _day = '2026-12-19';

Habit _add(Repository repo, String name, {String? groupId}) => repo.addHabit(
  name: name,
  kind: HabitKind.check,
  weight: 2,
  weekdays: 127,
  startDate: '2026-12-01',
  groupId: groupId,
);

Habit _stored(Repository repo, Habit h) =>
    repo.habits.firstWhere((x) => x.id == h.id);

Finder _row(Habit h) => find.byKey(ValueKey('hp-habit-row-${h.id}'));
Finder _tile(Habit h) => find.byKey(ValueKey('hp-tile-${h.id}'));
Finder _tilesHeading(HabitGroup g) =>
    find.byKey(ValueKey('hp-group-heading-${g.id}'));
Finder _todayHeading(HabitGroup g) =>
    find.byKey(ValueKey('hp-today-group-${g.id}'));

/// The button a TalkBack label names (a Reorder arrow).
Finder _press(String label) =>
    find.byWidgetPredicate((w) => w is HpPress && w.semanticLabel == label);

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  late DateTime Function() realClock;
  setUp(() {
    realClock = clock;
    clock = () => DateTime(2026, 12, 19, 11, 0);
  });
  tearDown(() => clock = realClock);

  group('Tiles', () {
    testWidgets('Group mode: select habits, make a group with them, rename '
        'it, delete it', (tester) async {
      final app = _makeController();
      final repo = app.repository;
      final read = _add(repo, 'Read');
      final run = _add(repo, 'Run');
      final water = _add(repo, 'Water');
      await _pumpShell(tester, app);
      await _openTiles(tester);

      expect(find.byKey(const ValueKey('hp-group-toggle')), findsOneWidget);
      expect(find.byKey(const ValueKey('hp-reorder-toggle')), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('hp-group-toggle')));
      await tester.pumpAndSettle();
      expect(find.text('Select habits to group'), findsOneWidget);
      // Reorder hides while Group mode is on.
      expect(find.byKey(const ValueKey('hp-reorder-toggle')), findsNothing);
      expect(find.byKey(const ValueKey('hp-group-move')), findsNothing);

      await tester.tap(_row(read));
      await tester.tap(_row(run));
      await tester.pumpAndSettle();
      expect(find.text('Move 2 to a group'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('hp-group-move')));
      await tester.pumpAndSettle();
      expect(find.text('Move 2 habits to'), findsOneWidget);
      expect(find.text('No group'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('hp-move-new-group')));
      await tester.pumpAndSettle();

      // "Completed" is Today's; it can't be a group's name.
      await tester.enterText(
        find.byKey(const ValueKey('hp-group-name')),
        'completed',
      );
      await tester.pump();
      await tester.tap(find.text('Create'));
      await tester.pumpAndSettle();
      expect(
        find.text(
          '"Completed" is used for done habits on Today. Choose another name.',
        ),
        findsOneWidget,
      );
      await tester.enterText(
        find.byKey(const ValueKey('hp-group-name')),
        'Health',
      );
      await tester.pump();
      await tester.tap(find.text('Create'));
      await tester.pump();
      expect(find.text('Moved 2 habits to Health'), findsOneWidget);
      await tester.pumpAndSettle();

      final health = repo.groups.single;
      expect(health.name, 'Health');
      expect(_stored(repo, read).groupId, health.id);
      expect(_stored(repo, run).groupId, health.id);
      expect(_stored(repo, water).groupId, isNull);
      // Still in Group mode, nothing selected; Water (ungrouped) on top.
      expect(find.text('Select habits to group'), findsOneWidget);
      expect(find.byKey(const ValueKey('hp-group-move')), findsNothing);
      final headingTop = tester.getRect(_tilesHeading(health)).top;
      expect(tester.getRect(_row(water)).bottom, lessThan(headingTop));
      expect(tester.getRect(_row(read)).top, greaterThan(headingTop));

      // The pencil renames.
      await tester.tap(find.byKey(ValueKey('hp-group-edit-${health.id}')));
      await tester.pumpAndSettle();
      expect(find.text('Edit group'), findsOneWidget);
      await tester.enterText(find.byKey(const ValueKey('hp-group-name')), 'Body');
      await tester.pump();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(repo.groups.single.name, 'Body');

      // ...and deletes, after asking; the habits stay, without a group.
      await tester.tap(find.byKey(ValueKey('hp-group-edit-${health.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-group-delete')));
      await tester.pumpAndSettle();
      final confirm = find.byKey(const ValueKey('hp-group-delete-confirm'));
      expect(
        find.descendant(of: confirm, matching: find.text('Delete the group Body?')),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: confirm,
          matching: find.text('Its 2 habits stay, without a group.'),
        ),
        findsOneWidget,
      );
      await tester.tap(
        find.descendant(of: confirm, matching: find.text('Delete group')),
      );
      await tester.pumpAndSettle();
      expect(repo.groups, isEmpty);
      expect(repo.habits.length, 3);
      expect(repo.habits.every((h) => h.groupId == null), isTrue);

      // Done leaves Group mode; the pencils go.
      await tester.tap(find.byKey(const ValueKey('hp-group-toggle')));
      await tester.pumpAndSettle();
      expect(find.text('Select habits to group'), findsNothing);
      expect(find.byKey(const ValueKey('hp-reorder-toggle')), findsOneWidget);
    });

    testWidgets('a heading folds its group, remembered on Tiles only; an '
        'empty group says "No habits" on Tiles and is hidden on Today', (
      tester,
    ) async {
      final app = _makeController();
      final repo = app.repository;
      final read = _add(repo, 'Read');
      final health = repo.addGroup('Health', habitIds: [read.id]);
      final empty = repo.addGroup('Later', habitIds: [_add(repo, 'Tmp').id]);
      repo.moveHabitsToGroup([repo.habits.last.id], null);
      await _pumpShell(tester, app);

      expect(_todayHeading(health), findsOneWidget);
      expect(_todayHeading(empty), findsNothing);

      await _openTiles(tester);
      expect(_tilesHeading(empty), findsOneWidget);
      expect(
        find.byKey(ValueKey('hp-group-empty-${empty.id}')),
        findsOneWidget,
      );
      expect(find.text('No habits'), findsOneWidget);

      await tester.tap(_tilesHeading(health));
      await tester.pumpAndSettle();
      expect(_row(read), findsNothing);
      expect(app.foldedGroups(onTiles: true), {health.id});
      expect(app.foldedGroups(onTiles: false), isEmpty);
      await tester.tap(_tilesHeading(health));
      await tester.pumpAndSettle();
      expect(_row(read), findsOneWidget);
      expect(app.foldedGroups(onTiles: true), isEmpty);
    });

    testWidgets('Reorder: group headings move with their arrows, and a habit '
        'moved past a heading joins that group', (tester) async {
      final app = _makeController();
      final repo = app.repository;
      final loose = _add(repo, 'Loose');
      final a1 = _add(repo, 'Apple');
      final b1 = _add(repo, 'Berry');
      final a = repo.addGroup('Ants', habitIds: [a1.id]);
      final b = repo.addGroup('Bees', habitIds: [b1.id]);
      await _pumpShell(tester, app);
      await _openTiles(tester);
      await tester.tap(find.byKey(const ValueKey('hp-reorder-toggle')));
      await tester.pumpAndSettle();
      expect(
        find.text(
          'Drag a habit or a group, or use the arrows. '
          'Today follows this order.',
        ),
        findsOneWidget,
      );

      await tester.tap(_press('Move the group Bees up'));
      await tester.pumpAndSettle();
      expect(repo.groups.map((g) => g.name), ['Bees', 'Ants']);

      // Lines now: Loose, Bees, Berry, Ants, Apple. Apple up: into Bees.
      await tester.tap(_press('Move Apple up'));
      await tester.pumpAndSettle();
      expect(_stored(repo, a1).groupId, b.id);
      // Loose down: past the Bees heading, into Bees, first.
      await tester.tap(_press('Move Loose down'));
      await tester.pumpAndSettle();
      expect(_stored(repo, loose).groupId, b.id);
      final active = repo.habits.where((h) => !h.archived).toList();
      expect(active.map((h) => h.name), ['Loose', 'Berry', 'Apple']);
      // Ants is empty now, and stays until deleted.
      expect(repo.groups.map((g) => g.id), [b.id, a.id]);
    });
  });

  group('Today', () {
    testWidgets('ungrouped tiles first, then each group under its heading; a '
        'group with nothing left loses its heading, and gets it back', (
      tester,
    ) async {
      final app = _makeController();
      final repo = app.repository;
      final loose = _add(repo, 'Loose');
      final run = _add(repo, 'Run');
      final swim = _add(repo, 'Swim');
      final health = repo.addGroup('Health', habitIds: [run.id, swim.id]);
      // A habit added later to the group still shows inside it.
      final later = _add(repo, 'Later', groupId: health.id);
      await _pumpShell(tester, app);

      final heading = _todayHeading(health);
      expect(heading, findsOneWidget);
      final top = tester.getRect(heading).top;
      expect(tester.getRect(_tile(loose)).bottom, lessThan(top));
      for (final h in [run, swim, later]) {
        expect(tester.getRect(_tile(h)).top, greaterThan(top));
      }

      for (final h in [run, swim, later]) {
        repo.logEntry(h, _day, 100);
      }
      await tester.pumpAndSettle();
      expect(heading, findsNothing);
      final completed = find.byKey(const ValueKey('hp-habits-section-completed'));
      final completedTop = tester.getRect(completed).top;
      for (final h in [run, swim, later]) {
        expect(tester.getRect(_tile(h)).top, greaterThan(completedTop));
      }
      // No group headings inside Completed.
      expect(find.text('Health'), findsNothing);

      repo.clearEntry(_stored(repo, swim), _day);
      await tester.pumpAndSettle();
      expect(heading, findsOneWidget);
      expect(
        tester.getRect(_tile(swim)).top,
        greaterThan(tester.getRect(heading).top),
      );
    });

    testWidgets('a folded group shows only its heading, remembered on Today '
        'only', (tester) async {
      final app = _makeController();
      final repo = app.repository;
      final loose = _add(repo, 'Loose');
      final run = _add(repo, 'Run');
      final health = repo.addGroup('Health', habitIds: [run.id]);
      await _pumpShell(tester, app);

      await tester.tap(_todayHeading(health));
      await tester.pumpAndSettle();
      expect(_tile(run), findsNothing);
      expect(_tile(loose), findsOneWidget);
      expect(_todayHeading(health), findsOneWidget);
      expect(app.foldedGroups(onTiles: false), {health.id});
      expect(app.foldedGroups(onTiles: true), isEmpty);

      // Still folded in Edit layout.
      await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
      await tester.pumpAndSettle();
      expect(_tile(run), findsNothing);
      expect(_todayHeading(health), findsOneWidget);
    });

    testWidgets('Edit layout: a tile moves only within its own group, by '
        'drag or by TalkBack', (tester) async {
      final handle = tester.ensureSemantics();
      final app = _makeController();
      final repo = app.repository;
      final a = _add(repo, 'Alpha');
      final b = _add(repo, 'Bravo');
      final c = _add(repo, 'Charlie');
      final d = _add(repo, 'Delta');
      final g = repo.addGroup('Group', habitIds: [c.id, d.id]);
      await _pumpShell(tester, app);
      await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
      await tester.pumpAndSettle();
      final heading = _todayHeading(g);
      expect(heading, findsOneWidget);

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

      expect(actionsOf('Bravo').keys, ['Move Bravo earlier']);
      expect(actionsOf('Charlie').keys, ['Move Charlie later']);

      // Charlie dragged far above everything stays below its heading.
      final above = tester.getRect(_tile(a)).topCenter - const Offset(0, 300);
      final drag = await tester.startGesture(tester.getCenter(_tile(c)));
      await tester.pump(tileHoldToDrag + const Duration(milliseconds: 40));
      final start = tester.getCenter(_tile(c));
      for (var i = 1; i <= 4; i++) {
        await drag.moveTo(Offset.lerp(start, above, i / 4)!);
        await tester.pump(const Duration(milliseconds: 200));
      }
      final lifted = find.byWidgetPredicate(
        (w) => w is TodayHabitTileCard && w.lifted,
      );
      expect(
        tester.getRect(lifted).center.dy,
        greaterThan(tester.getRect(heading).top),
      );
      await drag.up();
      await tester.pumpAndSettle();
      expect(_stored(repo, c).groupId, g.id);
      expect(_stored(repo, a).groupId, isNull);
      expect(
        tester.getRect(_tile(c)).top,
        greaterThan(tester.getRect(heading).top),
      );
      expect(
        tester.getRect(_tile(b)).bottom,
        lessThan(tester.getRect(heading).top),
      );
      handle.dispose();
    });

    testWidgets('a future day shows every tile in its group, with no '
        'Completed section', (tester) async {
      final app = _makeController();
      final repo = app.repository;
      final loose = _add(repo, 'Loose');
      final run = _add(repo, 'Run');
      final health = repo.addGroup('Health', habitIds: [run.id]);
      repo.logEntry(run, _day, 100);
      await _pumpShell(tester, app);
      expect(_todayHeading(health), findsNothing); // nothing left today

      await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-20')));
      await tester.pumpAndSettle();
      expect(_todayHeading(health), findsOneWidget);
      expect(
        find.byKey(const ValueKey('hp-habits-section-completed')),
        findsNothing,
      );
      final top = tester.getRect(_todayHeading(health)).top;
      expect(tester.getRect(_tile(loose)).bottom, lessThan(top));
      expect(tester.getRect(_tile(run)).top, greaterThan(top));
    });
  });

  testWidgets('the habit editor picks a group under More options and names '
      'it in the summary; a new group is made on Save', (tester) async {
    final app = _makeController();
    final repo = app.repository;
    final read = _add(repo, 'Read');
    final health = repo.addGroup('Health', habitIds: [_add(repo, 'Run').id]);
    await _pumpShell(tester, app);
    await _openTiles(tester);

    await tester.tap(_row(read));
    await tester.pumpAndSettle();
    await tester.tap(find.text('More options'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.byKey(ValueKey('hp-habit-group-${health.id}')),
    );
    await tester.tap(find.byKey(ValueKey('hp-habit-group-${health.id}')));
    await tester.pumpAndSettle();
    // Closed again, the fold's summary names the group.
    await tester.ensureVisible(find.text('Fewer options'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Fewer options'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Medium importance · Health'), findsOneWidget);
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    expect(_stored(repo, read).groupId, health.id);

    // + New group: named now, made with the habit on Save.
    await tester.tap(_row(read));
    await tester.pumpAndSettle();
    await tester.tap(find.text('More options'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.byKey(const ValueKey('hp-habit-group-new')),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('hp-habit-group-new')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const ValueKey('hp-group-name')), 'Mind');
    await tester.pump();
    await tester.tap(find.text('Create'));
    await tester.pumpAndSettle();
    expect(repo.groups.map((g) => g.name), ['Health']);
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    final mind = repo.groups.firstWhere((g) => g.name == 'Mind');
    expect(_stored(repo, read).groupId, mind.id);
  });
}
