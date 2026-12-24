import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/login_screen.dart';
import 'package:habits/ui/welcome_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

class _NoAuth implements Authenticator {
  @override
  Future<bool> available() async => false;

  @override
  Future<AuthOutcome> authenticate(String reason) async =>
      AuthOutcome.cancelled;
}

double _channel(double c) =>
    c <= 0.03928 ? c / 12.92 : math.pow((c + 0.055) / 1.055, 2.4).toDouble();

double _luminance(Color c) =>
    0.2126 * _channel(c.r) + 0.7152 * _channel(c.g) + 0.0722 * _channel(c.b);

double _contrast(Color fg, Color bg) {
  final l1 = _luminance(fg);
  final l2 = _luminance(bg);
  return (math.max(l1, l2) + 0.05) / (math.min(l1, l2) + 0.05);
}

void main() {
  setUp(() {
    // ignore: invalid_use_of_visible_for_testing_member
    FlutterSecureStorage.setMockInitialValues({});
  });

  AppController makeController({List<String>? requests}) {
    final db = LocalDb.inMemory();
    final repo = Repository(db);
    final api = ApiClient(
      client: MockClient((req) async {
        requests?.add('${req.method} ${req.url.path}');
        if (req.url.path == '/api/auth/features') {
          return http.Response(
            '{"signup":true,"email":true}',
            200,
            headers: {'content-type': 'application/json'},
          );
        }
        return http.Response('{}', 200);
      }),
    )..baseUrl = 'https://web.habitspen.com';
    return AppController(
      repository: repo,
      api: api,
      reminders: Reminders(),
      authenticator: _NoAuth(),
    );
  }

  void pinClock() {
    final realClock = clock;
    clock = () => DateTime(2026, 12, 16, 9, 5);
    addTearDown(() => clock = realClock);
  }

  Future<void> pumpWelcome(
    WidgetTester tester,
    AppController controller, {
    HpThemeId theme = HpThemeId.light,
    Size size = const Size(411, 914),
    double textScale = 1.0,
    bool disableAnimations = false,
    bool? autoplayDemo,
    VoidCallback? onStartGuestOverride,
    bool settle = true,
  }) async {
    controller.repository.db.setMeta(AppController.themeMetaKey, theme.name);
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);
    addTearDown(controller.sync.stop);

    await tester.pumpWidget(
      AppScope(
        controller: controller,
        child: MaterialApp(
          theme: hpThemeData(theme),
          builder: (context, child) => MediaQuery(
            data: MediaQuery.of(context).copyWith(
              textScaler: TextScaler.linear(textScale),
              disableAnimations: disableAnimations,
            ),
            child: HpMotionScope(
              reduceMotion: controller.reduceMotion,
              celebrations: controller.celebrationsEnabled,
              haptics: controller.hapticsEnabled,
              child: child!,
            ),
          ),
          home: WelcomeScreen(
            autoplayDemoForTest: autoplayDemo,
            onStartGuestOverride: onStartGuestOverride,
          ),
        ),
      ),
    );
    if (settle) {
      await tester.pumpAndSettle();
    } else {
      await tester.pump();
    }
  }

  group('WelcomeScreen ("Try it first")', () {
    testWidgets('renders all copy, real Today preview widgets, and semantics', (
      tester,
    ) async {
      pinClock();
      final requests = <String>[];
      final app = makeController(requests: requests);
      await pumpWelcome(tester, app);

      expect(find.textContaining('Habits'), findsOneWidget);
      expect(find.text('Today'), findsOneWidget);
      expect(find.textContaining('Dec'), findsOneWidget);
      expect(find.text('Drink water'), findsOneWidget);
      expect(find.text('Read 10 pages'), findsOneWidget);
      expect(find.text('50'), findsOneWidget);
      expect(find.textContaining('One small habit'), findsOneWidget);
      expect(
        find.text(
          'Tick it off, watch your day fill up, and write a line about how it went.',
        ),
        findsOneWidget,
      );
      expect(find.text('Start without an account'), findsOneWidget);
      expect(find.text('Log in or sign up'), findsOneWidget);
      expect(find.text('Free, no ads, open source.'), findsNothing);
      expect(find.byType(Scrollable), findsNothing);

      // Semantics on ticks and score ring.
      expect(find.bySemanticsLabel('Tick Drink water'), findsOneWidget);
      expect(find.bySemanticsLabel('Tick Read 10 pages'), findsOneWidget);
      expect(find.bySemanticsLabel('Daily score 50'), findsOneWidget);

      // Perfect day pill and today's crown stay hidden at 50%.
      expect(
        find.byKey(const ValueKey('hp-welcome-perfect-pill')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
        findsNothing,
      );
      expect(requests, isEmpty);
    });

    testWidgets(
      'demo autoplay ticks to 100%, celebrates, and resets cleanly on loop',
      (tester) async {
        pinClock();
        final app = makeController();
        await pumpWelcome(tester, app, autoplayDemo: true, settle: false);

        // Initial 50% state.
        expect(find.text('50'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsNothing,
        );

        // Advance past 2.08 s release -> Read 10 pages ticked, score counting.
        await tester.pump(const Duration(milliseconds: 1950));
        await tester.pump(const Duration(milliseconds: 250)); // ~2.20 s
        // Advance past 2.95 s celebration + score ring completion.
        await tester.pump(const Duration(milliseconds: 950)); // ~3.15 s
        await tester.pump(const Duration(milliseconds: 600)); // ~3.75 s

        expect(find.text('100'), findsOneWidget);
        expect(find.bySemanticsLabel('Daily score 100'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
          findsOneWidget,
        );

        // Advance past 6.0 s wrap -> resets back to 50%.
        await tester.pump(const Duration(milliseconds: 2500)); // wraps past 6 s
        await tester.pump(
          const Duration(milliseconds: 1000),
        ); // let ring settle
        expect(find.text('50'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
          findsNothing,
        );
      },
    );

    testWidgets(
      'user tap immediately stops the demo, hands over control, and never writes to DB',
      (tester) async {
        pinClock();
        final requests = <String>[];
        final app = makeController(requests: requests);
        await pumpWelcome(tester, app, autoplayDemo: true, settle: false);
        final writesBefore = app.repository.db.allWrites;

        // Mid-demo, user taps "Read 10 pages".
        await tester.pump(const Duration(milliseconds: 600));
        await tester.tap(
          find.byKey(const ValueKey('hp-check-welcome-demo-read')),
        );
        await tester.pumpAndSettle();

        expect(find.text('100'), findsOneWidget);
        expect(find.bySemanticsLabel('Daily score 100'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
          findsOneWidget,
        );

        // Even after a full 6 s cycle elapses, the demo does NOT reset user state.
        await tester.pump(const Duration(seconds: 6));
        await tester.pumpAndSettle();
        expect(find.text('100'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsOneWidget,
        );

        // Unticking both habits takes the score down to 50 then 0 via real scoring.
        await tester.tap(
          find.byKey(const ValueKey('hp-check-welcome-demo-water')),
        );
        await tester.pumpAndSettle();
        expect(find.text('50'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
          findsNothing,
        );

        await tester.tap(
          find.byKey(const ValueKey('hp-check-welcome-demo-read')),
        );
        await tester.pumpAndSettle();
        final ringText = tester.widget<Text>(
          find.byKey(const ValueKey('hp-score-ring-value')),
        );
        expect(ringText.data, '0');
        expect(find.bySemanticsLabel('Daily score 0'), findsOneWidget);

        // Zero repository, SQLite, or network side effects.
        expect(app.repository.db.allWrites, writesBefore);
        expect(app.repository.habits, isEmpty);
        expect(requests, isEmpty);
      },
    );

    testWidgets(
      'reduce motion disables autoplay and updates instantly on tap',
      (tester) async {
        pinClock();
        final app = makeController();
        await pumpWelcome(
          tester,
          app,
          autoplayDemo: true,
          disableAnimations: true,
          settle: false,
        );

        // Even after advancing past 3.5 s, autoplay does NOT run.
        await tester.pump(const Duration(milliseconds: 3600));
        expect(find.text('50'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsNothing,
        );

        // Tapping updates immediately on the very next frame (no celebration wait).
        await tester.tap(
          find.byKey(const ValueKey('hp-check-welcome-demo-read')),
        );
        await tester.pump();
        expect(find.text('100'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-welcome-perfect-pill')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-week-crown-2026-12-16')),
          findsOneWidget,
        );
      },
    );

    testWidgets(
      'primary button shows loading state, blocks double taps, and routes to guest flow',
      (tester) async {
        pinClock();
        var starts = 0;
        final app = makeController();
        await pumpWelcome(tester, app, onStartGuestOverride: () => starts++);

        final guestBtn = find.byKey(const ValueKey('hp-welcome-guest'));
        final widthBefore = tester.getSize(guestBtn).width;

        await tester.tap(guestBtn);
        await tester.pump();
        expect(starts, 1);
        expect(find.text('Setting up…'), findsOneWidget);
        expect(tester.getSize(guestBtn).width, widthBefore);

        // Double tap while loading is ignored.
        await tester.tap(guestBtn);
        await tester.pump();
        expect(starts, 1);

        // End-to-end through real HabitsApp: starts guest mode & smoothly
        // transitions into HomeShell (Today).
        final liveApp = makeController();
        addTearDown(liveApp.sync.stop);
        await tester.pumpWidget(HabitsApp(controller: liveApp));
        await tester.pumpAndSettle();
        expect(find.byType(WelcomeScreen), findsOneWidget);
        await tester.tap(find.byKey(const ValueKey('hp-welcome-guest')));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 150));
        expect(liveApp.isGuest, isTrue);
        expect(find.byType(HomeShell), findsOneWidget);
        await tester.pumpAndSettle();
        expect(find.byType(WelcomeScreen), findsNothing);
        expect(find.byType(HomeShell), findsOneWidget);
      },
    );

    testWidgets('secondary button opens LoginScreen with Log in | Sign up', (
      tester,
    ) async {
      pinClock();
      final app = makeController();
      await pumpWelcome(tester, app);

      await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
      await tester.pumpAndSettle();

      expect(find.byType(LoginScreen), findsOneWidget);
      expect(find.text('Log in'), findsWidgets);
      expect(find.text('Sign up'), findsWidgets);
    });

    testWidgets(
      'fits 320x568, 360x640, and 412x915 at 1.0x and 2.0x text scale across all 4 themes with zero overflow or scrolling',
      (tester) async {
        pinClock();
        final errors = <FlutterErrorDetails>[];
        final oldOnError = FlutterError.onError;
        FlutterError.onError = errors.add;
        const sizes = [Size(320, 568), Size(360, 640), Size(412, 915)];
        try {
          for (final size in sizes) {
            for (final theme in HpThemeId.values) {
              for (final scale in const [1.0, 2.0]) {
                final app = makeController();
                await pumpWelcome(
                  tester,
                  app,
                  theme: theme,
                  size: size,
                  textScale: scale,
                );
                final where =
                    '${size.width.toInt()}x${size.height.toInt()} ${theme.name} ${scale}x';
                expect(find.byType(Scrollable), findsNothing, reason: where);
                expect(
                  find.text('Free, no ads, open source.'),
                  findsNothing,
                  reason: where,
                );
                final guest = find.byKey(const ValueKey('hp-welcome-guest'));
                expect(guest, findsOneWidget, reason: where);
                final guestRect = tester.getRect(guest);
                expect(
                  guestRect.left,
                  greaterThanOrEqualTo(0.0),
                  reason: where,
                );
                expect(
                  guestRect.right,
                  lessThanOrEqualTo(size.width),
                  reason: where,
                );
                expect(
                  guestRect.bottom,
                  lessThanOrEqualTo(size.height),
                  reason: where,
                );
                final login = find.byKey(const ValueKey('hp-welcome-login'));
                expect(login, findsOneWidget, reason: where);
                final loginRect = tester.getRect(login);
                expect(
                  loginRect.left,
                  greaterThanOrEqualTo(0.0),
                  reason: where,
                );
                expect(
                  loginRect.right,
                  lessThanOrEqualTo(size.width),
                  reason: where,
                );
                expect(
                  loginRect.bottom,
                  lessThanOrEqualTo(size.height),
                  reason: where,
                );
              }
            }
          }
        } finally {
          FlutterError.onError = oldOnError;
        }
        expect(
          errors.map((e) => e.exceptionAsString()),
          isEmpty,
          reason: 'Zero overflow allowed across 320x568, 360x640, and 412x915 at 1.0x and 2.0x in all 4 themes',
        );
      },
    );

    test('WCAG AA contrast (>= 4.5:1) holds across all 4 themes', () {
      for (final theme in HpThemeId.values) {
        final t = HpTokens.forTheme(theme);
        final canvas = t.isGlass
            ? const Color(0xFF0B0B10)
            : (t.isDark ? t.bg : t.deskBg);
        final cardBg = Color.alphaBlend(
          t.isGlass ? t.card : (t.isDark ? t.card : t.panel),
          canvas,
        );
        final primaryBg = Color.alphaBlend(t.rev, canvas);
        final secondaryBg = Color.alphaBlend(
          t.isDark ? t.card : t.raise,
          canvas,
        );
        final pillBg = Color.alphaBlend(
          t.isGlass ? t.sheetBg : t.raise,
          cardBg,
        );

        expect(
          _contrast(t.ink, canvas),
          greaterThanOrEqualTo(4.5),
          reason: '${theme.name} headline on canvas',
        );
        expect(
          _contrast(t.mute, canvas),
          greaterThanOrEqualTo(4.5),
          reason: '${theme.name} sub-line & footer on canvas',
        );
        expect(
          _contrast(t.revi, primaryBg),
          greaterThanOrEqualTo(4.5),
          reason: '${theme.name} primary button label',
        );
        expect(
          _contrast(t.ink, secondaryBg),
          greaterThanOrEqualTo(4.5),
          reason: '${theme.name} secondary button label',
        );
        expect(
          _contrast(t.ink, pillBg),
          greaterThanOrEqualTo(4.5),
          reason: '${theme.name} Perfect day pill label',
        );
      }
    });
  });
}
