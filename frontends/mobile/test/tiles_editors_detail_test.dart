import 'package:flutter/material.dart'; // ignore: deprecated_member_use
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
import 'package:habits/ui/collection_sheet.dart';
import 'package:habits/ui/habit_detail_screen.dart';
import 'package:habits/ui/habit_form_screen.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

class _FakeReminderPlatform implements ReminderPlatform {
  int scheduleCalls = 0;
  int pendingChecks = 0;

  @override
  Future<bool> init({void Function(String? payload)? onNotificationTap}) async {
    tzdata.initializeTimeZones();
    tz.setLocalLocation(tz.UTC);
    return true;
  }

  @override
  Future<String> localTimezoneName() async => 'UTC';

  @override
  Future<String?> launchNotificationPayload() async => null;

  @override
  Future<bool> areNotificationsEnabled() async => true;

  @override
  Future<bool> canScheduleExactNotifications() async => true;

  @override
  Future<bool> requestNotificationsPermission() async => true;

  @override
  Future<void> openAppNotificationSettings() async {}

  @override
  Future<void> requestExactAlarmsPermission() async {}

  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {}

  @override
  Future<List<String>> existingChannelIds() async => const [];

  @override
  Future<void> deleteChannel(String channelId) async {}

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async {
    pendingChecks++;
    return const [];
  }

  @override
  Future<void> cancel(int id) async {}

  @override
  Future<void> cancelAll() async {}

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) async {
    scheduleCalls++;
  }
}

AppController _makeApp({
  bool guest = false,
  ReminderPlatform? reminderPlatform,
}) {
  final reminders = Reminders(platform: reminderPlatform);
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: MockClient((_) async => http.Response('{}', 200)))
      ..baseUrl = 'https://web.habitspen.com',
    reminders: reminders,
  );
  final db = controller.repository.db;
  if (guest) {
    db.setMeta(Repository.modeKey, 'guest');
  } else {
    db.setMeta('server_url', 'https://web.habitspen.com');
    db.setMeta('user_email', 'me@example.com');
    db.setMeta('user_name', 'Sharjeel');
    controller.api.token = 'tok';
    controller.signedIn = true;
  }
  controller.repository.onLocalChange = null;
  return controller;
}

Future<void> _pumpShell(
  WidgetTester tester,
  AppController app, {
  Size size = const Size(390, 844),
  double textScale = 1.0,
  bool disableAnimations = false,
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  addTearDown(app.sync.stop);

  await tester.pumpWidget(
    MediaQuery(
      data: MediaQueryData(
        size: size,
        textScaler: TextScaler.linear(textScale),
        disableAnimations: disableAnimations,
      ),
      child: HabitsApp(key: UniqueKey(), controller: app),
    ),
  );
  await tester.pumpAndSettle();
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('Tiles tab, Today timeline & limits', () {
    testWidgets(
      'Tiles has strictly 2 segments (Habits | Routines, no Tasks) and its header',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 8, 12, 0);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        app.repository.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 3,
          weekdays: 127,
          startDate: '2026-12-01',
        );
        await _pumpShell(tester, app);
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();

        expect(find.text('Tiles.'), findsOneWidget);
        expect(find.text('1 active habit'), findsOneWidget);
        expect(find.text('Habits'), findsOneWidget);
        expect(find.text('Routines'), findsOneWidget);
        expect(find.text('Tasks'), findsNothing);
      },
    );

    testWidgets(
      'Today timeline appears under both segments, toggles real Repository entries, and offers 6.5 s Undo on noted clears',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 8, 12, 0);
        addTearDown(() => clock = realClock);
        final today = todayString();

        final app = _makeApp();
        final morning = app.repository.addCategory(
          'Morning',
          color: 'orange',
          startTime: '07:00',
          endTime: '09:00',
          icon: 'sunrise',
          weekdays: 0x1F,
        );
        final run = app.repository.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 3,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [morning.id],
        );
        final read = app.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [morning.id],
        );
        app.repository.logEntry(read, today, 100, note: 'Chapter 4');

        final semantics = tester.ensureSemantics();
        await _pumpShell(tester, app, disableAnimations: true);
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();

        expect(find.text('Today’s timeline'), findsOneWidget);
        final runChip = find.byKey(
          ValueKey('hp-timeline-chip-${morning.id}-${run.id}'),
        );
        await tester.ensureVisible(runChip);
        await tester.pumpAndSettle();
        await tester.tap(runChip);
        await tester.pumpAndSettle();
        expect(
          app.repository
              .dayView(today)
              .items
              .firstWhere((i) => i.habit.id == run.id)
              .entry
              ?.value,
          100,
        );

        // Switch to Routines segment: timeline stays visible below and shows routine range
        await tester.drag(find.byType(ListView).first, const Offset(0, 500));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Routines'));
        await tester.pumpAndSettle();
        expect(find.text('Today’s timeline'), findsOneWidget);
        expect(
          find.text('7:00–9:00 AM · 2 habits · rings Mon–Fri'),
          findsOneWidget,
        );

        // Clearing a noted habit on Today's timeline shows Undo toast and restores note
        final readChip = find.byKey(
          ValueKey('hp-timeline-chip-${morning.id}-${read.id}'),
        );
        await tester.ensureVisible(readChip);
        await tester.pumpAndSettle();
        await tester.tap(readChip);
        await tester.pumpAndSettle();
        expect(find.text('Cleared Read'), findsOneWidget);
        expect(find.text('Undo'), findsOneWidget);
        await tester.tap(find.text('Undo'));
        await tester.pumpAndSettle();
        expect(app.repository.entriesFor(read.id)[today]?.note, 'Chapter 4');
        semantics.dispose();
      },
    );

    testWidgets(
      'Today timeline countdown status pill does not overflow on long "Starts in X h Y min" text',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 12, 3, 33);
        addTearDown(() => clock = realClock);
        final today = todayString();

        final app = _makeApp();
        final morning = app.repository.addCategory(
          'Morning',
          color: 'orange',
          startTime: '06:30',
          weekdays: 127,
        );
        app.repository.addHabit(
          name: 'Run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          categoryIds: [morning.id],
        );

        await _pumpShell(tester, app, size: const Size(390, 844));
        await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
        await tester.pumpAndSettle();

        expect(find.text('Today’s timeline'), findsOneWidget);
        expect(find.text('Starts in 2 h 57 min'), findsOneWidget);
        expect(tester.takeException(), isNull);
      },
    );
  });

  group('CollectionSheet & HabitFormScreen', () {
    testWidgets(
      'CollectionSheet saves endTime & icon, clears endTime when Start time toggled off, preserves archived memberships, and calls Reminders.update()',
      (tester) async {
        final fakeReminders = _FakeReminderPlatform();
        final calls = <(String, Object?)>[];
        DeviceFeedback.testHandler = (method, arg) async {
          calls.add((method, arg));
          return null;
        };
        addTearDown(() => DeviceFeedback.testHandler = null);

        final app = _makeApp(reminderPlatform: fakeReminders);
        await app.reminders.init();
        final cat = app.repository.addCategory(
          'Morning',
          color: 'orange',
          startTime: '07:00',
          weekdays: 127,
        );
        final activeHabit = app.repository.addHabit(
          name: 'Hydrate',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [cat.id],
        );
        final archivedHabit = app.repository.addHabit(
          name: 'Archived stretch',
          kind: HabitKind.check,
          weight: 1,
          weekdays: 127,
          startDate: '2026-12-01',
          categoryIds: [cat.id],
        );
        app.repository.archiveHabit(archivedHabit, '2026-12-05');

        tester.view.physicalSize = const Size(390, 844);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);
        addTearDown(app.sync.stop);

        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(
              theme: hpThemeData(HpThemeId.dark),
              home: Scaffold(
                body: Builder(
                  builder: (ctx) => Center(
                    child: ElevatedButton(
                      onPressed: () => editCollection(
                        ctx,
                        category: app.repository.db.category(cat.id),
                      ),
                      child: const Text('Open'),
                    ),
                  ),
                ),
              ),
            ),
          ),
        );
        await tester.tap(find.text('Open'));
        await tester.pumpAndSettle();
        final sheetScroll = find
            .descendant(
              of: find.byKey(const ValueKey('hp-bottom-sheet')),
              matching: find.byType(Scrollable),
            )
            .first;

        // Pick Moon icon (up front), then End time (under More options).
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('hp-routine-icon-moon')),
          200,
          scrollable: sheetScroll,
        );
        await tester.tap(find.byKey(const ValueKey('hp-routine-icon-moon')));
        await tester.pumpAndSettle();

        expect(
          find.byKey(const ValueKey('hp-routine-end-switch')),
          findsNothing,
        );
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('hp-more-options')),
          200,
          scrollable: sheetScroll,
        );
        await tester.tap(find.byKey(const ValueKey('hp-more-options')));
        await tester.pumpAndSettle();
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('hp-routine-end-switch')),
          200,
          scrollable: sheetScroll,
        );
        await tester.tap(find.byKey(const ValueKey('hp-routine-end-switch')));
        await tester.pumpAndSettle();
        expect(
          find.byKey(const ValueKey('hp-routine-end-time')),
          findsOneWidget,
        );

        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();

        final saved = app.repository.db.category(cat.id)!;
        expect(saved.startTime, '07:00');
        expect(saved.endTime, '08:00');
        expect(saved.icon, 'moon');
        expect(
          app.repository.db.habit(activeHabit.id)!.effectiveCategoryIds,
          contains(cat.id),
        );
        expect(
          app.repository.db.habit(archivedHabit.id)!.effectiveCategoryIds,
          contains(cat.id),
        );

        // Reopen and turn Start time OFF -> endTime cleared to null & Reminders.update() runs
        final checksBefore = fakeReminders.pendingChecks;
        await tester.tap(find.text('Open'));
        await tester.pumpAndSettle();
        await tester.tap(find.bySemanticsLabel('Start time'));
        await tester.pumpAndSettle();
        // With no start time, More options (end time, ringing) is gone.
        expect(find.byKey(const ValueKey('hp-more-options')), findsNothing);
        expect(
          find.byKey(const ValueKey('hp-routine-end-switch')),
          findsNothing,
        );
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();

        final cleared = app.repository.db.category(cat.id)!;
        expect(cleared.startTime, isNull);
        expect(cleared.endTime, isNull);
        expect(cleared.icon, 'moon');
        expect(fakeReminders.scheduleCalls, greaterThan(0));
        expect(fakeReminders.pendingChecks, greaterThan(checksBefore));
      },
    );

    testWidgets(
      'HabitFormScreen gives new habits a Full tile, keeps an existing size, and guards unsaved discard',
      (tester) async {
        final app = _makeApp();
        tester.view.physicalSize = const Size(390, 844);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);
        addTearDown(app.sync.stop);

        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(
              theme: hpThemeData(HpThemeId.light),
              home: Scaffold(
                body: Builder(
                  builder: (ctx) => Center(
                    child: ElevatedButton(
                      onPressed: () => editHabitSheet(ctx),
                      child: const Text('Open'),
                    ),
                  ),
                ),
              ),
            ),
          ),
        );

        // 1. Discard guard on unsaved changes
        await tester.tap(find.text('Open'));
        await tester.pumpAndSettle();
        await tester.enterText(
          find.byKey(const ValueKey('hp-habit-name')),
          'Unsaved habit',
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
        expect(find.text('Discard unsaved changes?'), findsOneWidget);
        await tester.tap(find.text('Keep editing'));
        await tester.pumpAndSettle();
        expect(find.text('Discard unsaved changes?'), findsNothing);

        // 2. No tile-size field: a new habit gets a Full ('wide') tile.
        expect(find.text('Tile on Today'), findsNothing);
        await tester.tap(find.text('Add'));
        await tester.pumpAndSettle();
        expect(app.repository.habits.single.tileSize, 'wide');

        // 3. Editing a habit keeps the size it has (set with Edit layout).
        final compact = app.repository.addHabit(
          name: 'Small one',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-12-01',
          tileSize: 'compact',
        );
        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(
              theme: hpThemeData(HpThemeId.light),
              home: Scaffold(
                body: Builder(
                  builder: (ctx) => Center(
                    child: ElevatedButton(
                      onPressed: () => editHabitSheet(ctx, habit: compact),
                      child: const Text('Edit'),
                    ),
                  ),
                ),
              ),
            ),
          ),
        );
        await tester.tap(find.text('Edit'));
        await tester.pumpAndSettle();
        await tester.enterText(
          find.byKey(const ValueKey('hp-habit-name')),
          'Small one, renamed',
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Save'));
        await tester.pumpAndSettle();
        final saved = app.repository.db.habit(compact.id)!;
        expect(saved.name, 'Small one, renamed');
        expect(saved.tileSize, 'compact');
      },
    );
  });

  group('4-theme & 360x640 @ 2.0x overflow checks', () {
    testWidgets(
      'Tiles, Habit/Routine editors, and HabitDetailScreen have zero overflow at 360x640 @ 2.0x across themes',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 12, 8, 12, 0);
        addTearDown(() => clock = realClock);

        final errors = <FlutterErrorDetails>[];
        final oldOnError = FlutterError.onError;
        FlutterError.onError = (d) => errors.add(d);

        try {
          for (final theme in HpThemeId.values) {
            final app = _makeApp();
            app.selectTheme(theme);
            final morning = app.repository.addCategory(
              'Morning kickstart',
              color: 'orange',
              startTime: '07:00',
              endTime: '09:00',
              icon: 'sunrise',
            );
            final run = app.repository.addHabit(
              name: 'Morning run',
              kind: HabitKind.check,
              weight: 3,
              weekdays: 127,
              startDate: '2026-12-01',
              categoryIds: [morning.id],
            );
            app.repository.logEntry(
              run,
              '2026-12-07',
              100,
              note: 'Strong pace',
            );

            await _pumpShell(
              tester,
              app,
              size: const Size(360, 640),
              textScale: 2.0,
            );
            await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
            await tester.pumpAndSettle();

            // Switch to Routines
            await tester.tap(find.text('Routines'));
            await tester.pumpAndSettle();

            // Open Routine editor with End time ON
            await tester.tap(find.text('Morning kickstart').first);
            await tester.pumpAndSettle();
            final sheetScroll = find
                .descendant(
                  of: find.byKey(const ValueKey('hp-bottom-sheet')),
                  matching: find.byType(Scrollable),
                )
                .first;
            await tester.scrollUntilVisible(
              find.byKey(const ValueKey('hp-more-options')),
              200,
              scrollable: sheetScroll,
            );
            await tester.ensureVisible(
              find.byKey(const ValueKey('hp-more-options')),
            );
            await tester.pumpAndSettle();
            await tester.tap(find.byKey(const ValueKey('hp-more-options')));
            await tester.pumpAndSettle();
            await tester.scrollUntilVisible(
              find.byKey(const ValueKey('hp-routine-end-switch')),
              200,
              scrollable: sheetScroll,
            );
            await tester.ensureVisible(
              find.byKey(const ValueKey('hp-routine-end-switch')),
            );
            await tester.pumpAndSettle();
            await tester.tap(
              find.byKey(const ValueKey('hp-routine-end-switch')),
            );
            await tester.pumpAndSettle();
            await tester.tap(find.text('Cancel'));
            await tester.pumpAndSettle();
            await tester.ensureVisible(find.text('Discard'));
            await tester.pumpAndSettle();
            await tester.tap(find.text('Discard'));
            await tester.pumpAndSettle();

            // The habit editor with More options open.
            await tester.pumpWidget(
              MediaQuery(
                data: const MediaQueryData(
                  size: Size(360, 640),
                  textScaler: TextScaler.linear(2.0),
                ),
                child: AppScope(
                  controller: app,
                  child: MaterialApp(
                    key: UniqueKey(),
                    theme: hpThemeData(theme),
                    home: Scaffold(
                      body: Builder(
                        builder: (ctx) => Center(
                          child: ElevatedButton(
                            onPressed: () => editHabitSheet(ctx, habit: run),
                            child: const Text('Edit run'),
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            );
            await tester.tap(find.text('Edit run'));
            await tester.pumpAndSettle();
            final habitScroll = find
                .descendant(
                  of: find.byKey(const ValueKey('hp-bottom-sheet')),
                  matching: find.byType(Scrollable),
                )
                .first;
            await tester.scrollUntilVisible(
              find.byKey(const ValueKey('hp-more-options')),
              200,
              scrollable: habitScroll,
            );
            await tester.ensureVisible(
              find.byKey(const ValueKey('hp-more-options')),
            );
            await tester.pumpAndSettle();
            await tester.tap(find.byKey(const ValueKey('hp-more-options')));
            await tester.pumpAndSettle();
            await tester.scrollUntilVisible(
              find.text('Delete habit'),
              200,
              scrollable: habitScroll,
            );
            await tester.pumpAndSettle();

            // Open Habit Detail directly in this theme
            await tester.pumpWidget(
              MediaQuery(
                data: const MediaQueryData(
                  size: Size(360, 640),
                  textScaler: TextScaler.linear(2.0),
                ),
                child: AppScope(
                  controller: app,
                  child: MaterialApp(
                    key: UniqueKey(),
                    theme: hpThemeData(theme),
                    builder: (ctx, child) =>
                        HpBackdrop(child: child ?? const SizedBox.shrink()),
                    home: HabitDetailScreen(
                      habitId: run.id,
                      fromLabel: 'Tiles',
                    ),
                  ),
                ),
              ),
            );
            await tester.pumpAndSettle();
          }
        } finally {
          FlutterError.onError = oldOnError;
        }

        expect(
          errors,
          isEmpty,
          reason: errors.map((e) => e.toString()).join('\n'),
        );
      },
    );
  });
}
