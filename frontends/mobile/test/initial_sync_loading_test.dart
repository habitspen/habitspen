import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/hp_skeleton.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/welcome_back_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

const _dbId = '99999999-9999-4999-8999-999999999999';

Map<String, dynamic> _syncReply({
  required int cursor,
  required bool more,
  List<Map<String, dynamic>> categories = const [],
  List<Map<String, dynamic>> habits = const [],
  List<Map<String, dynamic>> entries = const [],
  List<Map<String, dynamic>> journals = const [],
  List<Map<String, dynamic>> journalEntries = const [],
}) => {
  'cursor': cursor,
  'more': more,
  'database': {'id': _dbId, 'after_restore': 'resend'},
  'changes': {
    'categories': categories,
    'habits': habits,
    'entries': entries,
    'day_notes': const [],
    'journals': journals,
    'journal_prompts': const [],
    'journal_entries': journalEntries,
  },
  'rejected': const [],
};

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));
  late DateTime Function() realClock;
  setUp(() {
    realClock = clock;
    clock = () => DateTime(2026, 12, 8, 12, 30);
  });
  tearDown(() => clock = realClock);

  testWidgets(
    'heavy account initial download shows spinners on WelcomeBack and '
    'skeletons/banners across Today, Tiles, Journal, Stats, and Settings, '
    'then clears cleanly once finished',
    (tester) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);

      // Gate each sync request so we can assert every stage of a paged
      // heavy-user download deterministically.
      final dbIdGate = Completer<void>();
      final page1Gate = Completer<void>();
      final page2Gate = Completer<void>();
      var syncCalls = 0;

      final client = MockClient((request) async {
        if (request.url.path.endsWith('/api/auth/login')) {
          return http.Response(
            jsonEncode({
              'token': 'tok-heavy',
              'user': {
                'id': 42,
                'email': 'heavy@example.com',
                'display_name': 'Alex',
              },
            }),
            200,
            headers: {'content-type': 'application/json'},
          );
        }
        if (request.url.path.endsWith('/api/sync')) {
          syncCalls++;
          if (syncCalls == 1) {
            // First round-trip discovers database_id on a fresh phone.
            await dbIdGate.future;
            return http.Response(
              jsonEncode(_syncReply(cursor: 0, more: true)),
              200,
              headers: {'content-type': 'application/json'},
            );
          }
          if (syncCalls == 2) {
            // Page 1: routines + habits arrive, more pages still waiting.
            await page1Gate.future;
            return http.Response(
              jsonEncode(
                _syncReply(
                  cursor: 1000,
                  more: true,
                  categories: [
                    {
                      'id': 'cat-1',
                      'name': 'Morning',
                      'color': 'orange',
                      'icon': 'sun',
                      'start_time': '07:00',
                      'end_time': '08:30',
                      'weekdays': 127,
                      'position': 0,
                      'updated_at': 100,
                      'deleted': false,
                    },
                  ],
                  habits: [
                    {
                      'id': 'hab-1',
                      'category_id': 'cat-1',
                      'category_ids': ['cat-1'],
                      'name': 'Meditate',
                      'description': '',
                      'kind': 'check',
                      'weight': 2,
                      'schedule': [
                        {'start': '2026-01-01', 'weekdays': 127},
                      ],
                      'color': 'orange',
                      'icon': 'brain',
                      'position': 0,
                      'start_date': '2026-01-01',
                      'updated_at': 100,
                      'deleted': false,
                    },
                  ],
                ),
              ),
              200,
              headers: {'content-type': 'application/json'},
            );
          }
          if (syncCalls == 3) {
            // Page 2: entries & journal arrive, download completes.
            await page2Gate.future;
            return http.Response(
              jsonEncode(
                _syncReply(
                  cursor: 2000,
                  more: false,
                  entries: [
                    {
                      'habit_id': 'hab-1',
                      'day': '2026-12-08',
                      'value': 100,
                      'note': '',
                      'updated_at': 200,
                      'deleted': false,
                    },
                  ],
                  journals: [
                    {
                      'id': 'j-main',
                      'name': 'Journal',
                      'color': 'orange',
                      'is_main': true,
                      'position': 0,
                      'updated_at': 200,
                      'deleted': false,
                    },
                  ],
                  journalEntries: [
                    {
                      'id': 'je-1',
                      'journal_id': 'j-main',
                      'day': '2026-12-08',
                      'entry_at': DateTime(
                        2026,
                        12,
                        8,
                        9,
                        0,
                      ).millisecondsSinceEpoch,
                      'title': 'Heavy sync test',
                      'body': 'All pages arrived.',
                      'mood': 'good',
                      'tags': const [],
                      'prompt_text': '',
                      'source_label': '',
                      'updated_at': 200,
                      'deleted': false,
                    },
                  ],
                ),
              ),
              200,
              headers: {'content-type': 'application/json'},
            );
          }
          // Subsequent background sync returns nothing new.
          return http.Response(
            jsonEncode(_syncReply(cursor: 2000, more: false)),
            200,
            headers: {'content-type': 'application/json'},
          );
        }
        return http.Response('{}', 200);
      });

      final app = AppController(
        repository: Repository(LocalDb.inMemory()),
        api: ApiClient(client: client)..baseUrl = 'https://web.habitspen.com',
        reminders: Reminders(),
      );
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(key: UniqueKey(), controller: app));
      await tester.pump();

      // Trigger fresh login onto this device.
      await app.login('https://web.habitspen.com', 'heavy@example.com', 'pass');
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));

      // Stage 0: WelcomeBack shows a spinner while the first sync is running.
      expect(find.byType(WelcomeBackScreen), findsOneWidget);
      expect(app.sync.isInitialSync, isTrue);
      expect(app.sync.phase, SyncPhase.downloading);
      expect(
        find.byKey(const ValueKey('hp-welcome-sync-spinner')),
        findsOneWidget,
      );

      // Skip WelcomeBack into HomeShell before page 1 arrives.
      await tester.tap(find.byType(WelcomeBackScreen));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(find.byType(WelcomeBackScreen), findsNothing);

      // Stage 1: Today shows downloading banner + TodaySyncSkeleton (no fake empty state).
      expect(
        find.byKey(const ValueKey('hp-sync-downloading-banner')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('hp-today-sync-skeleton')),
        findsOneWidget,
      );
      expect(find.text('No habits yet'), findsNothing);

      // Tiles tab shows skeletons instead of "No habits yet" / empty timeline.
      await tester.tap(find.text('Tiles'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(
        find.byKey(const ValueKey('hp-tiles-habits-skeleton')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('hp-timeline-sync-skeleton')),
        findsOneWidget,
      );
      expect(find.text('No habits yet'), findsNothing);

      // Journal tab shows skeleton instead of "Your journal is empty".
      await tester.tap(find.text('Journal'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(
        find.byKey(const ValueKey('hp-journal-sync-skeleton')),
        findsOneWidget,
      );
      expect(find.text('Your journal is empty'), findsNothing);

      // Stats tab shows skeleton instead of "Nothing to show yet".
      await tester.tap(find.text('Stats'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(
        find.byKey(const ValueKey('hp-stats-sync-skeleton')),
        findsOneWidget,
      );
      expect(find.text('Nothing to show yet'), findsNothing);

      // Settings shows "Downloading…" and its Data & sync card shows HpSpinner.
      await tester.tap(find.text('Settings'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(find.text('Downloading…'), findsOneWidget);
      await tester.tap(find.text('Data & sync'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 350));
      expect(find.text('Downloading your data…'), findsOneWidget);
      expect(find.text('Uploading your changes'), findsNothing);
      expect(find.byType(HpSpinner), findsWidgets);
      await tester.pageBack();
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 350));

      // Stage 2: Page 1 (habits & routines) arrives; page 2 (entries & journal) still in flight.
      await tester.tap(find.text('Today'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      dbIdGate.complete();
      await tester.pump();
      page1Gate.complete();
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      // Today now renders the arriving habit AND keeps the downloading banner with count.
      expect(find.text('Meditate'), findsWidgets);
      expect(
        find.byKey(const ValueKey('hp-today-sync-skeleton')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('hp-sync-downloading-banner')),
        findsOneWidget,
      );
      expect(find.text('2 items loaded so far'), findsOneWidget);

      // Journal STILL shows its skeleton while journal entries await page 2.
      await tester.tap(find.text('Journal'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(
        find.byKey(const ValueKey('hp-journal-sync-skeleton')),
        findsOneWidget,
      );

      // Stage 3: Final page arrives -> initial sync finishes cleanly.
      page2Gate.complete();
      await tester.pumpAndSettle();

      expect(app.sync.isInitialSync, isFalse);
      expect(app.sync.syncing, isFalse);
      expect(
        find.byKey(const ValueKey('hp-journal-sync-skeleton')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('hp-sync-downloading-banner')),
        findsNothing,
      );
      expect(find.text('Heavy sync test'), findsOneWidget);

      // Subsequent background poll must NOT trigger initialSync or skeletons.
      final ok = await app.sync.sync();
      expect(ok, isTrue);
      expect(app.sync.isInitialSync, isFalse);
      await tester.pumpAndSettle();
      app.sync.stop();
    },
  );

  testWidgets(
    'HpAnimatedCountText smoothly interpolates intermediate counts and snaps when Reduce motion is on',
    (tester) async {
      final count = ValueNotifier<int>(0);
      final reduce = ValueNotifier<bool>(false);
      addTearDown(count.dispose);
      addTearDown(reduce.dispose);

      await tester.pumpWidget(
        ValueListenableBuilder<bool>(
          valueListenable: reduce,
          builder: (context, reduceMotion, _) => MaterialApp(
            theme: hpThemeData(HpThemeId.light),
            home: HpMotionScope(
              reduceMotion: reduceMotion,
              celebrations: true,
              haptics: false,
              child: Scaffold(
                body: ValueListenableBuilder<int>(
                  valueListenable: count,
                  builder: (context, value, _) => HpAnimatedCountText(
                    count: value,
                    format: (n) => '$n items loaded so far',
                    zeroText: 'Downloading…',
                  ),
                ),
              ),
            ),
          ),
        ),
      );
      expect(find.text('Downloading…'), findsOneWidget);

      count.value = 1000;
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 150));
      final midText = tester.widget<Text>(find.byType(Text).first).data!;
      final midVal = int.parse(midText.split(' ').first);
      expect(midVal, greaterThan(1));
      expect(midVal, lessThan(1000));

      await tester.pumpAndSettle();
      expect(find.text('1000 items loaded so far'), findsOneWidget);

      // Reduce motion snaps immediately.
      reduce.value = true;
      count.value = 0;
      await tester.pump();
      count.value = 500;
      await tester.pump();
      expect(find.text('500 items loaded so far'), findsOneWidget);
    },
  );

  testWidgets(
    'HpAnimatedCountText stays strictly monotonic with tabular numerals across rapid multi-page sync bursts',
    (tester) async {
      final count = ValueNotifier<int>(0);
      addTearDown(count.dispose);

      await tester.pumpWidget(
        MaterialApp(
          theme: hpThemeData(HpThemeId.light),
          home: HpMotionScope(
            reduceMotion: false,
            celebrations: true,
            haptics: false,
            child: Scaffold(
              body: ValueListenableBuilder<int>(
                valueListenable: count,
                builder: (context, value, _) => HpAnimatedCountText(
                  count: value,
                  format: (n) => '$n items loaded so far',
                  zeroText: 'Downloading…',
                ),
              ),
            ),
          ),
        ),
      );

      final observed = <int>[];
      var last = 0;
      for (final target in const [250, 500, 1000, 1750, 2500]) {
        count.value = target;
        await tester.pump();
        for (var frame = 0; frame < 6; frame++) {
          await tester.pump(const Duration(milliseconds: 16));
          final textWidget = tester.widget<Text>(find.byType(Text).first);
          expect(
            textWidget.style?.fontFeatures,
            contains(const FontFeature.tabularFigures()),
          );
          final val = int.parse(textWidget.data!.split(' ').first);
          expect(
            val,
            greaterThanOrEqualTo(last),
            reason: 'Count must never step backwards across rapid page bursts',
          );
          expect(val, lessThanOrEqualTo(target));
          observed.add(val);
          last = val;
        }
      }
      // Verify smooth intermediate progression before settling at 2500.
      expect(observed.toSet().length, greaterThan(10));
      await tester.pumpAndSettle();
      expect(find.text('2500 items loaded so far'), findsOneWidget);
    },
  );
}
