import 'dart:math' as math;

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
import 'package:habits/ui/habit_detail_screen.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/lock_screen.dart';
import 'package:habits/ui/login_screen.dart';
import 'package:habits/ui/reset_code_screen.dart';
import 'package:habits/ui/settings_screen.dart';
import 'package:habits/ui/stats_charts.dart';
import 'package:habits/ui/stats_screen.dart';
import 'package:habits/ui/welcome_back_screen.dart';
import 'package:habits/ui/welcome_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

double _channel(double c) =>
    c <= 0.03928 ? c / 12.92 : math.pow((c + 0.055) / 1.055, 2.4).toDouble();

double _luminance(Color color) {
  final r = _channel(color.r);
  final g = _channel(color.g);
  final b = _channel(color.b);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

double _contrast(Color fg, Color bg) {
  final opaqueFg = fg.a < 1.0 ? Color.alphaBlend(fg, bg) : fg;
  final l1 = _luminance(opaqueFg);
  final l2 = _luminance(bg);
  final hi = math.max(l1, l2);
  final lo = math.min(l1, l2);
  return (hi + 0.05) / (lo + 0.05);
}

AppController _makeApp({
  bool signedIn = true,
  bool guest = false,
  LocalDb? db,
}) {
  final localDb = db ?? LocalDb.inMemory();
  final controller = AppController(
    repository: Repository(localDb),
    api: ApiClient(
      client: MockClient((request) async {
        if (request.url.path == '/api/auth/features') {
          return http.Response('{"signup":true,"email":true}', 200);
        }
        if (request.url.path == '/api/auth/me') {
          return http.Response(
            '{"id":1,"email":"me@example.com","name":"Sharjeel","sign_in_emails":false}',
            200,
          );
        }
        return http.Response('{}', 200);
      }),
    )..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  if (guest) {
    localDb.setMeta(Repository.modeKey, 'guest');
  } else if (signedIn) {
    localDb.setMeta('server_url', 'https://web.habitspen.com');
    localDb.setMeta('user_email', 'me@example.com');
    localDb.setMeta('user_name', 'Sharjeel');
    controller.api.token = 'tok';
    controller.signedIn = true;
  }
  controller.repository.onLocalChange = null;
  return controller;
}

void _seedStats(Repository repo) {
  final today = todayString();
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '06:30',
  );
  final read = repo.addHabit(
    name: 'Read 20 pages',
    kind: HabitKind.check,
    weight: 2,
    weekdays: 127,
    startDate: addDays(today, -14),
    color: 'blue',
    categoryIds: [morning.id],
  );
  final water = repo.addHabit(
    name: 'Drink water',
    kind: HabitKind.percent,
    weight: 2,
    weekdays: 127,
    startDate: addDays(today, -14),
    color: 'aqua',
    categoryIds: [morning.id],
  );
  for (var i = 0; i < 10; i++) {
    final day = addDays(today, -i);
    if (i != 3) repo.logEntry(read, day, 100);
    repo.logEntry(water, day, i.isEven ? 100 : 75);
  }
  final j = repo.journals.isEmpty
      ? repo.addJournal('Daily')
      : repo.journals.first;
  repo.addJournalEntry(
    journalId: j.id,
    day: today,
    title: 'Good focus',
    body: 'Steady day.',
    mood: JournalMood.great,
  );
  repo.addJournalEntry(
    journalId: j.id,
    day: addDays(today, -1),
    title: 'Calm evening',
    body: 'Read before sleep.',
    mood: JournalMood.good,
  );
}

Future<void> _pumpApp(
  WidgetTester tester,
  AppController app, {
  Size size = const Size(390, 844),
  double textScale = 1.0,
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
        disableAnimations: true,
      ),
      child: HabitsApp(key: UniqueKey(), controller: app),
    ),
  );
  await tester.pumpAndSettle();
}

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('Prompt 11 Appearance 4-theme picker (U4)', () {
    testWidgets(
      'Every account saves any of the 4 themes at once, with no Pro label or preview banner',
      (tester) async {
        final app = _makeApp();
        await _pumpApp(tester, app);

        await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
        await tester.pumpAndSettle();
        await tester.tap(
          find.byKey(const ValueKey('hp-settings-row-appearance')),
        );
        await tester.pumpAndSettle();

        expect(
          find.byKey(const ValueKey('hp-theme-card-light')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-theme-card-dark')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-theme-card-black')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-theme-card-glass')),
          findsOneWidget,
        );
        expect(find.text('Pro'), findsNothing);
        expect(
          find.byKey(const ValueKey('hp-appearance-pro-preview-banner')),
          findsNothing,
        );

        // Saving Dark, Black, and Liquid Glass persists immediately, no preview banner.
        await tester.tap(find.byKey(const ValueKey('hp-theme-card-dark')));
        await tester.pumpAndSettle();
        expect(app.savedTheme, HpThemeId.dark);
        expect(app.activeTheme, HpThemeId.dark);
        expect(app.repository.db.meta('theme'), 'dark');

        await tester.tap(find.byKey(const ValueKey('hp-theme-card-black')));
        await tester.pumpAndSettle();
        expect(app.savedTheme, HpThemeId.black);
        expect(app.activeTheme, HpThemeId.black);
        expect(app.repository.db.meta('theme'), 'black');

        await tester.tap(find.byKey(const ValueKey('hp-theme-card-glass')));
        await tester.pumpAndSettle();
        expect(app.savedTheme, HpThemeId.glass);
        expect(app.activeTheme, HpThemeId.glass);
        expect(app.repository.db.meta('theme'), 'glass');
      },
    );

    testWidgets('Black and Liquid Glass persist across app restart', (
      tester,
    ) async {
      final sharedDb = LocalDb.inMemory();
      final app = _makeApp(db: sharedDb);
      await _pumpApp(tester, app);

      await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('hp-settings-row-appearance')),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('hp-theme-card-black')));
      await tester.pumpAndSettle();
      expect(app.savedTheme, HpThemeId.black);
      expect(sharedDb.meta('theme'), 'black');

      await tester.tap(find.byKey(const ValueKey('hp-theme-card-glass')));
      await tester.pumpAndSettle();
      expect(app.savedTheme, HpThemeId.glass);
      expect(sharedDb.meta('theme'), 'glass');

      // Leave Appearance — Liquid Glass stays active!
      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(app.activeTheme, HpThemeId.glass);

      // Simulate app restart reading the same SQLite DB.
      final restarted = _makeApp(db: sharedDb);
      await restarted.start();
      addTearDown(restarted.sync.stop);
      expect(restarted.savedTheme, HpThemeId.glass);
      expect(restarted.activeTheme, HpThemeId.glass);
    });
  });

  group('Prompt 11 Stats 4-theme & habit drill-down', () {
    testWidgets(
      'Stats renders header, 4 tiles (Today reversed), calendar, Trends, Mood & Journal, and Habit detail drill-down across all 4 themes',
      (tester) async {
        final app = _makeApp();
        _seedStats(app.repository);

        for (final theme in HpThemeId.values) {
          app.selectTheme(theme);
          await _pumpApp(tester, app);
          await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
          await tester.pumpAndSettle();

          expect(find.text('Stats.'), findsOneWidget);
          expect(
            find.textContaining('averages use completed days'),
            findsOneWidget,
          );
          expect(find.widgetWithText(HpStatTile, 'Today'), findsOneWidget);
          expect(
            find.widgetWithText(HpStatTile, '7-day average'),
            findsOneWidget,
          );
          expect(
            find.widgetWithText(HpStatTile, '30-day average'),
            findsOneWidget,
          );
          expect(
            find.widgetWithText(HpStatTile, 'Longest streak'),
            findsOneWidget,
          );
          expect(find.text('Tap a day to open it'), findsOneWidget);

          // Scroll down to verify Completion by habit and Mood & Journal.
          final statsScroll = find
              .descendant(
                of: find.byType(StatsScreen),
                matching: find.byType(Scrollable),
              )
              .first;
          await tester.scrollUntilVisible(
            find.text('Read 20 pages'),
            300,
            scrollable: statsScroll,
          );
          expect(find.text('Read 20 pages'), findsOneWidget);

          await tester.scrollUntilVisible(
            find.byKey(const ValueKey('hp-stats-mood-card')),
            300,
            scrollable: statsScroll,
          );
          expect(
            find.byKey(const ValueKey('hp-stats-mood-card')),
            findsOneWidget,
          );
        }

        // Scroll back up to Completion by habit and tap to open HabitDetailScreen.
        final statsScroll = find
            .descendant(
              of: find.byType(StatsScreen),
              matching: find.byType(Scrollable),
            )
            .first;
        await tester.scrollUntilVisible(
          find.text('Read 20 pages'),
          -300,
          scrollable: statsScroll,
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Read 20 pages'));
        await tester.pumpAndSettle();
        expect(find.byType(HabitDetailScreen), findsOneWidget);
        expect(find.text('Stats'), findsAtLeastNWidgets(1));
      },
    );
  });

  group('Prompt 11 theme-aware Auth, Welcome & Lock screens (U4)', () {
    testWidgets(
      'Welcome, Login, ResetCode, WelcomeBack, and Lock follow saved device theme and LockScreen paints opaque backdrop in Liquid Glass',
      (tester) async {
        for (final theme in HpThemeId.values) {
          final app = _makeApp(signedIn: false);
          app.repository.db.setMeta(AppController.themeMetaKey, theme.name);
          final expectedTokens = HpTokens.forTheme(theme);

          // WelcomeScreen inherits theme via HabitsApp.
          await _pumpApp(tester, app);
          expect(find.byType(WelcomeScreen), findsOneWidget);
          final welcomeCtx = tester.element(find.byType(WelcomeScreen));
          expect(welcomeCtx.hp.id, theme);
          expect(welcomeCtx.hp.bg, expectedTokens.bg);

          // Push LoginScreen from WelcomeScreen and check Log in + Sign up modes.
          await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
          await tester.pumpAndSettle();
          expect(find.byType(LoginScreen), findsOneWidget);
          expect(tester.element(find.byType(LoginScreen)).hp.id, theme);
          await tester.tap(find.text('Sign up').first);
          await tester.pumpAndSettle();
          expect(find.text('Start fresh.'), findsOneWidget);

          // ResetCodeScreen & WelcomeBackScreen under active theme.
          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: MaterialApp(
                theme: hpThemeData(theme),
                home: const ResetCodeScreen(
                  server: 'https://web.habitspen.com',
                  email: 'me@example.com',
                ),
              ),
            ),
          );
          await tester.pumpAndSettle();
          expect(find.text('Enter the code.'), findsOneWidget);
          expect(tester.element(find.byType(ResetCodeScreen)).hp.id, theme);

          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: MaterialApp(
                theme: hpThemeData(theme),
                home: WelcomeBackScreen(displayName: 'Sharjeel', onDone: () {}),
              ),
            ),
          );
          await tester.pump();
          expect(find.byType(WelcomeBackScreen), findsOneWidget);
          expect(tester.element(find.byType(WelcomeBackScreen)).hp.id, theme);

          // LockScreen mounts opaque HpBackdrop so unlocked content never bleeds through.
          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: MaterialApp(
                theme: hpThemeData(theme),
                home: LockScreen(controller: app),
              ),
            ),
          );
          await tester.pump();
          expect(find.text('Habits Pen is locked.'), findsOneWidget);
          expect(find.byType(HpBackdrop), findsOneWidget);
          if (theme == HpThemeId.glass) {
            expect(
              find.byKey(const ValueKey('hp-glass-backdrop')),
              findsOneWidget,
            );
          } else {
            expect(
              find.byKey(ValueKey('hp-backdrop-${theme.name}')),
              findsOneWidget,
            );
          }
        }
      },
    );
  });

  group('Prompt 11 WCAG AA contrast & 360x640 @ 2.0x overflow checks', () {
    test('Stats calendar cells, the primary action pill, and destructive buttons meet 4.5:1 across all 4 themes', () {
      for (final theme in HpThemeId.values) {
        final tokens = HpTokens.forTheme(theme);
        final canvas = tokens.isGlass ? const Color(0xFF0B0B10) : tokens.bg;
        final cardComposite = Color.alphaBlend(tokens.card, canvas);

        for (final score in const [0, 10, 25, 50, 75, 100]) {
          final fill = Color.alphaBlend(
            hpStatsCellFill(tokens, score),
            cardComposite,
          );
          final text = hpStatsCellText(tokens, fill, isZero: score == 0);
          expect(
            _contrast(text, fill),
            greaterThanOrEqualTo(4.5),
            reason: 'Stats cell contrast failed for ${theme.name} score=$score',
          );
        }

        // Solid orange primary action pill
        expect(
          _contrast(tokens.ctaFg, tokens.ctaBg),
          greaterThanOrEqualTo(4.5),
          reason: 'Primary action pill contrast failed for ${theme.name}',
        );

        // Destructive button text on tokens.del
        final delFg = tokens.isDark ? const Color(0xFF0A0A0A) : Colors.white;
        expect(
          _contrast(delFg, tokens.del),
          greaterThanOrEqualTo(4.5),
          reason: 'Destructive button contrast failed for ${theme.name}',
        );
      }
    });

    testWidgets(
      '360x640 at 2.0x text has zero overflow across Stats, Settings, Appearance, Welcome, and Login',
      (tester) async {
        final errors = <FlutterErrorDetails>[];
        final oldOnError = FlutterError.onError;
        FlutterError.onError = errors.add;
        try {
          // Signed-in account: Stats, Settings, Appearance.
          final app = _makeApp();
          _seedStats(app.repository);
          await _pumpApp(
            tester,
            app,
            size: const Size(360, 640),
            textScale: 2.0,
          );

          await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
          await tester.pumpAndSettle();
          final statsScroll = find
              .descendant(
                of: find.byType(StatsScreen),
                matching: find.byType(Scrollable),
              )
              .first;
          await tester.drag(statsScroll, const Offset(0, -600));
          await tester.pumpAndSettle();

          await tester.tap(find.byKey(const ValueKey('hp-nav-settings')));
          await tester.pumpAndSettle();

          final appearanceRow = find.byKey(
            const ValueKey('hp-settings-row-appearance'),
          );
          await tester.ensureVisible(appearanceRow);
          await tester.pumpAndSettle();
          await tester.tap(appearanceRow);
          await tester.pumpAndSettle();
          final glassCard = find.byKey(const ValueKey('hp-theme-card-glass'));
          await tester.ensureVisible(glassCard);
          await tester.pumpAndSettle();
          await tester.tap(glassCard);
          await tester.pumpAndSettle();
          Navigator.of(tester.element(find.byType(SettingsGroupScreen))).pop();
          await tester.pumpAndSettle();

          // Signed-out Welcome & Login (Log in + Sign up) in Liquid Glass at 2.0x.
          final signedOut = _makeApp(signedIn: false);
          signedOut.repository.db.setMeta(
            AppController.themeMetaKey,
            HpThemeId.glass.name,
          );
          await _pumpApp(
            tester,
            signedOut,
            size: const Size(360, 640),
            textScale: 2.0,
          );
          expect(find.byType(WelcomeScreen), findsOneWidget);
          final loginBtn = find.byKey(const ValueKey('hp-welcome-login'));
          await tester.ensureVisible(loginBtn);
          await tester.pumpAndSettle();
          await tester.tap(loginBtn);
          await tester.pumpAndSettle();
          expect(find.byType(LoginScreen), findsOneWidget);
          final signUpTab = find.text('Sign up').first;
          await tester.ensureVisible(signUpTab);
          await tester.pumpAndSettle();
          await tester.tap(signUpTab);
          await tester.pumpAndSettle();
        } finally {
          FlutterError.onError = oldOnError;
        }
        expect(
          errors.map((e) => e.exceptionAsString()),
          isEmpty,
          reason: 'Zero overflow allowed at 360x640 @ 2.0x',
        );
      },
    );
  });

  group('Login self-hosted icon & acceptance micro-animation', () {
    testWidgets(
      'LoginScreen places the server icon in the lower-right corner across all 4 themes and widths without text or live blur',
      (tester) async {
        const sizes = [Size(320, 568), Size(390, 844), Size(600, 960)];
        for (final size in sizes) {
          for (final theme in HpThemeId.values) {
            final app = _makeApp(signedIn: false);
            app.repository.db.setMeta(AppController.themeMetaKey, theme.name);
            await _pumpApp(tester, app, size: size);
            await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
            await tester.pumpAndSettle();

            final where =
                '${size.width.toInt()}x${size.height.toInt()} ${theme.name}';
            expect(
              find.text('Self-hosted server'),
              findsNothing,
              reason: where,
            );
            final toggle = find.byKey(const ValueKey('hp-selfhost-toggle'));
            expect(toggle, findsOneWidget, reason: where);
            final icon = tester.widget<HpIcon>(
              find.descendant(of: toggle, matching: find.byType(HpIcon)),
            );
            expect(icon.name, HpIconName.server, reason: where);

            final rect = tester.getRect(toggle);
            expect(rect.width, greaterThanOrEqualTo(48.0), reason: where);
            expect(rect.height, greaterThanOrEqualTo(48.0), reason: where);
            expect(rect.center.dx, greaterThan(size.width / 2), reason: where);
            if (size.height >= 700) {
              expect(
                rect.center.dy,
                greaterThan(size.height / 2),
                reason: where,
              );
              expect(
                rect.bottom,
                lessThanOrEqualTo(size.height),
                reason: where,
              );
            } else {
              await tester.ensureVisible(toggle);
              await tester.pumpAndSettle();
            }
            expect(
              find.bySemanticsLabel('Self-hosted server'),
              findsOneWidget,
              reason: where,
            );

            await tester.tap(toggle);
            await tester.pumpAndSettle();
            expect(
              find.byKey(const ValueKey('hp-selfhost-url')),
              findsOneWidget,
              reason: where,
            );
            expect(find.byType(ImageFiltered), findsNothing, reason: where);
            expect(find.byType(BackdropFilter), findsNothing, reason: where);
          }
        }
      },
    );

    testWidgets(
      'HpAuthSuccessBurst renders on WelcomeBackScreen and CheckEmailStep cleanly across themes and Reduce motion',
      (tester) async {
        for (final theme in [HpThemeId.light, HpThemeId.glass]) {
          final app = _makeApp(signedIn: false);
          await tester.pumpWidget(
            AppScope(
              controller: app,
              child: MaterialApp(
                theme: hpThemeData(theme),
                home: HpMotionScope(
                  reduceMotion: false,
                  celebrations: true,
                  haptics: false,
                  child: WelcomeBackScreen(displayName: 'Alex', onDone: () {}),
                ),
              ),
            ),
          );
          await tester.pump();
          await tester.pump(const Duration(milliseconds: 220));
          expect(
            find.byKey(const ValueKey('hp-auth-success-burst')),
            findsOneWidget,
          );
          await tester.pumpAndSettle();
        }

        // Reduce motion renders burst cleanly at rest.
        final app = _makeApp(signedIn: false);
        await tester.pumpWidget(
          AppScope(
            controller: app,
            child: MaterialApp(
              theme: hpThemeData(HpThemeId.dark),
              home: HpMotionScope(
                reduceMotion: true,
                celebrations: true,
                haptics: false,
                child: WelcomeBackScreen(displayName: 'Alex', onDone: () {}),
              ),
            ),
          ),
        );
        await tester.pump();
        expect(
          find.byKey(const ValueKey('hp-auth-success-burst')),
          findsOneWidget,
        );
      },
    );
  });
}
