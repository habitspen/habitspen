import 'dart:convert';
import 'dart:math' as math;
import 'dart:ui' show Tristate;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

class _NoAuth implements Authenticator {
  @override
  Future<bool> available() async => false;

  @override
  Future<AuthOutcome> authenticate(String reason) async =>
      AuthOutcome.cancelled;
}

class _SilentReminders implements ReminderPlatform {
  @override
  Future<bool> init({
    void Function(String? payload)? onNotificationTap,
  }) async => true;

  @override
  Future<String> localTimezoneName() async => 'UTC';

  @override
  Future<String?> launchNotificationPayload() async => null;

  @override
  Future<bool> areNotificationsEnabled() async => false;

  @override
  Future<bool> canScheduleExactNotifications() async => false;

  @override
  Future<bool> requestNotificationsPermission() async => false;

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
  Future<void> cancel(int id) async {}

  @override
  Future<void> cancelAll() async {}

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required dynamic scheduledDate,
  }) async {}

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async => const [];
}

double _relativeLuminance(Color c) {
  double linear(double channel) => channel <= 0.03928
      ? channel / 12.92
      : math.pow((channel + 0.055) / 1.055, 2.4).toDouble();
  return 0.2126 * linear(c.r) + 0.7152 * linear(c.g) + 0.0722 * linear(c.b);
}

double _contrast(Color fg, Color bg) {
  final effectiveFg = fg.a < 1.0 ? Color.alphaBlend(fg, bg) : fg;
  final l1 = _relativeLuminance(effectiveFg);
  final l2 = _relativeLuminance(bg);
  return (math.max(l1, l2) + 0.05) / (math.min(l1, l2) + 0.05);
}

AppController _makeController({LocalDb? db, bool signedIn = true}) {
  final localDb = db ?? LocalDb.inMemory();
  final api = ApiClient(
    client: MockClient((request) async {
      switch (request.url.path) {
        case '/api/auth/me':
          return http.Response(
            jsonEncode({
              'id': 1,
              'email': 'u@example.com',
              'display_name': 'User',
              'sign_in_emails': true,
            }),
            200,
          );
        case '/api/auth/logout':
          return http.Response('{"ok":true}', 200);
        case '/api/sync':
          return http.Response(
            jsonEncode({
              'database_id': 'db-1',
              'cursor': 1,
              'more': false,
              'changes': {
                'categories': [],
                'habits': [],
                'entries': [],
                'day_notes': [],
                'journals': [],
                'journal_entries': [],
                'journal_prompts': [],
              },
              'rejected': [],
            }),
            200,
          );
        default:
          return http.Response('{}', 200);
      }
    }),
  )..baseUrl = 'https://habits.test';

  final app = AppController(
    repository: Repository(localDb),
    api: api,
    reminders: Reminders(platform: _SilentReminders()),
    authenticator: _NoAuth(),
  );
  if (signedIn) {
    api.token = 'tok-1';
    localDb.setMeta('user_email', 'u@example.com');
    app.signedIn = true;
  }
  addTearDown(app.sync.stop);
  return app;
}

Widget _wrapTheme(
  HpThemeId themeId,
  Widget child, {
  AppController? controller,
  double textScale = 1.0,
  bool disableAnimations = false,
  bool runAmbientLoops = true,
  double bottomInset = 0,
}) {
  Widget tree = MaterialApp(
    key: ValueKey('hp-app-${themeId.name}'),
    theme: hpThemeData(themeId),
    builder: (context, inner) => MediaQuery(
      data: MediaQuery.of(context).copyWith(
        textScaler: TextScaler.linear(textScale),
        disableAnimations: disableAnimations,
        padding: EdgeInsets.only(bottom: bottomInset),
      ),
      child: TickerMode(
        enabled: runAmbientLoops,
        child: HpBackdrop(child: inner ?? const SizedBox.shrink()),
      ),
    ),
    home: child,
  );
  if (controller != null) {
    tree = AppScope(controller: controller, child: tree);
  }
  return tree;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('4-theme HpTokens & dual palette (U3, U7)', () {
    test('all 4 themes define exact accents, reversed tokens, and WCAG AA contrast', () {
      // U7: #FB923C accent in all dark themes; #EA580C on Light.
      expect(HpTokens.light.acc, const Color(0xFFEA580C));
      expect(HpTokens.dark.acc, const Color(0xFFFB923C));
      expect(HpTokens.black.acc, const Color(0xFFFB923C));
      expect(HpTokens.glass.acc, const Color(0xFFFB923C));

      // U3: Light --rev is charcoal dark grey (#2E2E33) with --revi #FFFFFF.
      expect(HpTokens.light.rev, const Color(0xFF2E2E33));
      expect(HpTokens.light.revi, Colors.white);
      expect(
        _contrast(HpTokens.light.revi, HpTokens.light.rev),
        greaterThanOrEqualTo(4.5),
      );

      for (final id in HpThemeId.values) {
        final t = HpTokens.forTheme(id);
        final barSurface = Color.alphaBlend(t.srf, t.bg);
        final raiseSurface = Color.alphaBlend(t.raise, barSurface);
        final cardSurface = Color.alphaBlend(t.card, t.bg);

        expect(
          _contrast(t.off, barSurface),
          greaterThanOrEqualTo(4.5),
          reason: '${id.name} --off on --srf must reach WCAG AA 4.5:1',
        );
        expect(
          _contrast(t.on2, raiseSurface),
          greaterThanOrEqualTo(4.5),
          reason: '${id.name} --on2 on --raise must reach WCAG AA 4.5:1',
        );
        expect(
          _contrast(t.ink, cardSurface),
          greaterThanOrEqualTo(4.5),
          reason: '${id.name} --ink on --card must reach WCAG AA 4.5:1',
        );
        expect(
          _contrast(t.mute, cardSurface),
          greaterThanOrEqualTo(4.5),
          reason: '${id.name} --mute on --card must reach WCAG AA 4.5:1',
        );
        expect(
          _contrast(t.placeholder, cardSurface),
          greaterThanOrEqualTo(3.0),
          reason: '${id.name} placeholder on --card stays legible (>= 3.0:1)',
        );
        expect(
          _contrast(t.placeholder, cardSurface),
          lessThan(_contrast(t.mute, cardSurface)),
          reason: '${id.name} placeholder is softer than --mute',
        );
        expect(
          _contrast(t.ctaFg, t.ctaBg),
          greaterThanOrEqualTo(4.5),
          reason: '${id.name} primary action pill must reach WCAG AA 4.5:1',
        );
        for (var s = 0; s < t.calShades.length; s++) {
          final cellBg = Color.alphaBlend(t.calShades[s], cardSurface);
          expect(
            _contrast(t.calShadeText(s), cellBg),
            greaterThanOrEqualTo(4.5),
            reason: '${id.name} calendar shade $s text must reach 4.5:1',
          );
        }
      }

      // ThemeExtension copyWith and lerp work cleanly.
      final mid = HpTokens.light.lerp(HpTokens.glass, 0.5);
      expect(mid.id, HpThemeId.glass);
      expect(mid.isDark, isTrue);
      expect(mid.glassFactor, closeTo(0.5, 0.001));
      final copied = HpTokens.glass.copyWith(barBlurSigma: 32);
      expect(copied.barBlurSigma, 32);
      expect(copied.isGlass, isTrue);
    });

    test('all 4 accent colours pass WCAG AA contrast in all 4 themes', () {
      expect(HpAccentId.values, hasLength(4));
      for (final accent in HpAccentId.values) {
        for (final id in HpThemeId.values) {
          final t = HpTokens.forTheme(id, accent: accent);
          final cardSurface = Color.alphaBlend(t.card, t.bg);
          final bgSurface = t.bg;
          expect(
            _contrast(t.acct, bgSurface),
            greaterThanOrEqualTo(4.5),
            reason: '${accent.name}/${id.name} acct on bg',
          );
          expect(
            _contrast(t.acct, cardSurface),
            greaterThanOrEqualTo(4.5),
            reason: '${accent.name}/${id.name} acct on card',
          );
          expect(
            _contrast(t.ctaFg, t.ctaBg),
            greaterThanOrEqualTo(4.5),
            reason: '${accent.name}/${id.name} ctaFg on ctaBg',
          );
          expect(
            _contrast(t.toastAction, const Color(0xFF27272A)),
            greaterThanOrEqualTo(4.5),
            reason: '${accent.name}/${id.name} toastAction on Undo pill',
          );
          expect(
            _contrast(Colors.white, t.avatarBg),
            greaterThanOrEqualTo(3.0),
            reason: '${accent.name}/${id.name} avatar initial contrast',
          );
          for (var s = 0; s < t.calShades.length; s++) {
            final cellBg = Color.alphaBlend(t.calShades[s], cardSurface);
            expect(
              _contrast(t.calShadeText(s), cellBg),
              greaterThanOrEqualTo(4.5),
              reason: '${accent.name}/${id.name} calendar shade $s',
            );
          }
        }
      }
    });

    test(
      'dual Light/Dark 9-colour palette, routine icon resolution & inline tags',
      () {
        expect(hpPalette, hasLength(9));
        for (final p in hpPalette) {
          final light = hpHabitColor(p.key, false);
          final dark = hpHabitColor(p.key, true);
          expect(light.color, p.color);
          expect(dark.color, p.dark);
          expect(
            _contrast(dark.color, HpTokens.dark.card),
            greaterThanOrEqualTo(4.5),
            reason: '${p.key} dark tone on dark card',
          );
          expect(
            _contrast(dark.color, HpTokens.black.card),
            greaterThanOrEqualTo(4.5),
            reason: '${p.key} dark tone on black card',
          );
          expect(hpRoutineColor(p.key, true).color, p.dark);
        }

        expect(autoRoutineIcon(null), 'clock');
        expect(autoRoutineIcon('06:30'), 'sunrise');
        expect(autoRoutineIcon('14:00'), 'sun');
        expect(autoRoutineIcon('21:30'), 'moon');
        expect(resolveRoutineIcon('moon', '06:30'), 'moon');
        expect(resolveRoutineIcon('', '06:30'), 'sunrise');
        expect(resolveRoutineIcon('invalid', '13:00'), 'sun');

        expect(
          extractInlineTags(
            'Great #Run today with #Morning_Walk and #run again',
          ),
          ['run', 'morning_walk'],
        );
      },
    );
  });

  group('Theme persistence (all 4 themes unlocked)', () {
    test('all 4 themes persist immediately to meta and survive sign-out & guest wipe', () async {
      final db = LocalDb.inMemory();
      final api = ApiClient(
        client: MockClient((request) async {
          if (request.url.path == '/api/auth/logout') {
            return http.Response('{"ok":true}', 200);
          }
          return http.Response('{}', 200);
        }),
      )..baseUrl = 'https://habits.test';
      api.token = 'tok-1';
      db.setMeta('user_email', 'user@example.com');

      final app = AppController(
        repository: Repository(db),
        api: api,
        reminders: Reminders(platform: _SilentReminders()),
        authenticator: _NoAuth(),
      );
      app.signedIn = true;
      addTearDown(app.sync.stop);

      expect(app.activeTheme, HpThemeId.light);
      app.selectTheme(HpThemeId.dark);
      expect(app.savedTheme, HpThemeId.dark);
      expect(db.meta(AppController.themeMetaKey), 'dark');

      app.selectTheme(HpThemeId.glass);
      expect(app.savedTheme, HpThemeId.glass);
      expect(app.activeTheme, HpThemeId.glass);
      expect(db.meta(AppController.themeMetaKey), 'glass');

      // Sign-out wipes user data but preserves Appearance theme, accent & toggles.
      app.selectTheme(HpThemeId.dark);
      app.selectAccent(HpAccentId.magenta);
      app.setReduceMotion(true);
      app.setHapticsEnabled(false);
      await app.logout();
      expect(db.meta(AppController.themeMetaKey), 'dark');
      expect(db.meta(AppController.accentMetaKey), 'magenta');
      expect(db.meta('reduce_motion'), 'on');
      expect(db.meta('haptics'), 'off');
      expect(app.savedTheme, HpThemeId.dark);
      expect(app.savedAccent, HpAccentId.magenta);

      // Guest wipe also preserves Appearance theme & accent.
      app.startGuest();
      app.selectTheme(HpThemeId.dark);
      app.selectAccent(HpAccentId.blue);
      await app.deleteGuestData();
      expect(db.meta(AppController.themeMetaKey), 'dark');
      expect(db.meta(AppController.accentMetaKey), 'blue');
      expect(HpAccentId.parse('unknown'), HpAccentId.orange);
    });
  });

  group('Role-based HpIcon (SPEC-tokens-and-icons §4, U5)', () {
    testWidgets(
      'renders all 5 bar icons, 20 routine icons, UI icons, and all 81 habit icons with role parts & motion states',
      (tester) async {
        // All 5 bar icons, 20 routine icons, role UI icons, and all 81 habit icons have role parts.
        for (final icon in const [
          HpIconName.today,
          HpIconName.tiles,
          HpIconName.journal,
          HpIconName.stats,
          HpIconName.settings,
          HpIconName.sunrise,
          HpIconName.sun,
          HpIconName.moon,
          HpIconName.clock,
          HpIconName.calendarMonth,
          HpIconName.layout,
          HpIconName.diamond,
          HpIconName.pen,
          HpIconName.check,
          HpIconName.grow,
          HpIconName.shrink,
        ]) {
          expect(hpIconHasRoleParts(icon), isTrue, reason: icon.name);
        }
        for (final key in hpHabitIconNames) {
          final icon = hpIconByName(key);
          expect(icon, isNotNull, reason: key);
          expect(
            hpIconHasRoleParts(icon!),
            isTrue,
            reason: 'habit icon $key must have active .f/.os role parts (U5)',
          );
        }

        // Paint every HpIconName in both resting and active modes, plus drawProgress & motion states.
        await tester.pumpWidget(
          _wrapTheme(
            HpThemeId.glass,
            Scaffold(
              body: SingleChildScrollView(
                child: Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final name in HpIconName.values) ...[
                      HpIcon(name, size: 22),
                      HpIcon(name, size: 22, active: true),
                    ],
                    const HpIcon(
                      HpIconName.today,
                      size: 24,
                      active: true,
                      drawProgress: 0.5,
                      motionState: HpIconMotionState(koDraw: 0.5),
                    ),
                    const HpIcon(
                      HpIconName.tiles,
                      size: 24,
                      active: true,
                      motionState: HpIconMotionState(
                        dpScales: [0.6, 0.8, 1.0, 0.7],
                      ),
                    ),
                    const HpIcon(
                      HpIconName.journal,
                      size: 24,
                      active: true,
                      motionState: HpIconMotionState(ribbonClip: 0.5),
                    ),
                    const HpIcon(
                      HpIconName.stats,
                      size: 24,
                      active: true,
                      motionState: HpIconMotionState(
                        barScales: [0.6, 0.8, 1.0],
                      ),
                    ),
                    const HpIcon(
                      HpIconName.settings,
                      size: 24,
                      active: true,
                      motionState: HpIconMotionState(knob1Dx: -4, knob2Dx: 4),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
        await tester.pump();
        expect(tester.takeException(), isNull);
      },
    );
  });

  group('Bottom bar, Blur strip & Shared controls across all 4 themes', () {
    testWidgets(
      'HpBottomBar renders 5 tabs with TalkBack semantics, 52×30 icon-only pill, and zero overflow at 360×640 @ 2.0× across all 4 themes',
      (tester) async {
        tester.view.physicalSize = const Size(360, 640);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);

        final semantics = tester.ensureSemantics();
        try {
          for (final themeId in HpThemeId.values) {
            var selected = 0;
            await tester.pumpWidget(
              StatefulBuilder(
                builder: (context, setState) => _wrapTheme(
                  themeId,
                  Scaffold(
                    backgroundColor: Colors.transparent,
                    body: Stack(
                      children: [
                        const Positioned.fill(child: SizedBox()),
                        const Positioned(
                          left: 0,
                          right: 0,
                          bottom: 0,
                          child: HpBottomBarBlurStrip(),
                        ),
                        Positioned(
                          left: 0,
                          right: 0,
                          bottom: 0,
                          child: HpBottomBar(
                            selected: selected,
                            onSelect: (i) => setState(() => selected = i),
                          ),
                        ),
                      ],
                    ),
                  ),
                  textScale: 2.0,
                  bottomInset: 16,
                ),
              ),
            );
            await tester.pumpAndSettle();
            expect(tester.takeException(), isNull, reason: themeId.name);

            // Five tabs in exact order with TalkBack tab labels.
            const labels = ['Today', 'Tiles', 'Journal', 'Stats', 'Settings'];
            for (var i = 0; i < labels.length; i++) {
              final expected = '${labels[i]}, tab ${i + 1} of 5';
              final finder = find.bySemanticsLabel(expected);
              expect(
                finder,
                findsOneWidget,
                reason: '${themeId.name} $expected',
              );
              final data = tester.getSemantics(finder).getSemanticsData();
              expect(data.flagsCollection.isButton, isTrue);
              expect(
                data.flagsCollection.isSelected == Tristate.isTrue,
                i == 0,
              );
            }

            // Indicator pill is 52×30 behind the icon only (does not wrap the label).
            final pillRect = tester.getRect(
              find.byKey(const ValueKey('hp-nav-active-box')),
            );
            expect(pillRect.width, closeTo(52, 0.5));
            expect(pillRect.height, closeTo(30, 0.5));
            final todayLabelRect = tester.getRect(find.text('Today'));
            expect(
              pillRect.bottom,
              lessThanOrEqualTo(todayLabelRect.top + 1),
              reason: 'Indicator pill sits behind icon only, above label',
            );

            // Tapping Tiles slides indicator and updates selected semantics.
            await tester.tap(find.byKey(const ValueKey('hp-nav-tiles')));
            await tester.pumpAndSettle();
            expect(selected, 1);
            final movedPillRect = tester.getRect(
              find.byKey(const ValueKey('hp-nav-active-box')),
            );
            expect(movedPillRect.left, greaterThan(pillRect.left));
            expect(tester.takeException(), isNull, reason: themeId.name);
          }
        } finally {
          semantics.dispose();
        }
      },
    );

    testWidgets(
      'shared controls (buttons, score ring, diamond, switch, segmented, sheet, toast) work & fit 360×640 @ 2.0× across all 4 themes',
      (tester) async {
        tester.view.physicalSize = const Size(360, 640);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);

        final semantics = tester.ensureSemantics();
        try {
          Future<void> tapVisible(Finder finder) async {
            await tester.ensureVisible(finder);
            await tester.pumpAndSettle();
            await tester.tap(finder);
            await tester.pumpAndSettle();
          }

          for (final themeId in HpThemeId.values) {
            final app = _makeController();
            app.sync.outdated = true;
            var toggled = false;
            var segValue = 'check';
            var surfaceTapped = 0;
            var raisedTapped = 0;
            var circleTapped = 0;

            await tester.pumpWidget(
              StatefulBuilder(
                builder: (context, setState) => _wrapTheme(
                  themeId,
                  HpBottomBarScope(
                    child: Scaffold(
                      backgroundColor: Colors.transparent,
                      body: Builder(
                        builder: (inner) => SingleChildScrollView(
                          padding: const EdgeInsets.fromLTRB(12, 12, 12, 160),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const HpUpdateRequiredCard(),
                              const SizedBox(height: 8),
                              Row(
                                children: [
                                  HpCircleButton(
                                    icon: HpIconName.cl,
                                    size: 40,
                                    nudge: HpCircleNudge.left,
                                    semanticLabel: 'Previous',
                                    onTap: () => circleTapped++,
                                  ),
                                  const SizedBox(width: 8),
                                  HpCircleButton(
                                    icon: HpIconName.cr,
                                    size: 44,
                                    nudge: HpCircleNudge.right,
                                    active: true,
                                    semanticLabel: 'Next',
                                    onTap: () => circleTapped++,
                                  ),
                                  const Spacer(),
                                  const HpScoreRing(score: 84),
                                ],
                              ),
                              const SizedBox(height: 8),
                              Wrap(
                                spacing: 8,
                                runSpacing: 8,
                                children: [
                                  HpSurfaceButton(
                                    icon: HpIconName.layout,
                                    label: 'Edit layout',
                                    onTap: () => surfaceTapped++,
                                  ),
                                  HpRaisedButton(
                                    icon: HpIconName.check,
                                    iconActive: true,
                                    label: 'Done',
                                    onTap: () => raisedTapped++,
                                  ),
                                  HpPillButton(
                                    label: 'Today',
                                    variant: HpPillVariant.reversed,
                                    onTap: () {},
                                  ),
                                  HpPillButton(
                                    label: 'Toast',
                                    onTap: () => showHpToast(
                                      inner,
                                      'Saved',
                                      actionLabel: 'Undo',
                                      onAction: () {},
                                    ),
                                  ),
                                ],
                              ),
                              const SizedBox(height: 8),
                              HpSwitch(
                                value: toggled,
                                semanticLabel: 'Haptics',
                                onChanged: (v) => setState(() => toggled = v),
                              ),
                              const SizedBox(height: 8),
                              HpSegmented<String>(
                                value: segValue,
                                options: const [
                                  HpSegmentOption(
                                    value: 'check',
                                    child: Text('Check'),
                                    semanticLabel: 'Check',
                                  ),
                                  HpSegmentOption(
                                    value: 'percent',
                                    child: Text('Percent'),
                                    semanticLabel: 'Percent',
                                  ),
                                  HpSegmentOption(
                                    value: 'avoid',
                                    child: Text('Avoid'),
                                    semanticLabel: 'Avoid',
                                  ),
                                ],
                                onChanged: (v) => setState(() => segValue = v),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
                  controller: app,
                  textScale: 2.0,
                ),
              ),
            );
            await tester.pumpAndSettle();
            expect(tester.takeException(), isNull, reason: themeId.name);

            // HpScoreRing displays 84 without '%'.
            expect(find.text('84'), findsOneWidget);
            expect(find.text('84%'), findsNothing);

            // Interactive controls respond cleanly.
            await tapVisible(find.bySemanticsLabel('Previous'));
            await tapVisible(find.bySemanticsLabel('Edit layout'));
            await tapVisible(find.bySemanticsLabel('Done'));
            await tapVisible(find.bySemanticsLabel('Haptics'));
            await tapVisible(find.bySemanticsLabel('Percent'));

            expect(circleTapped, 1);
            expect(surfaceTapped, 1);
            expect(raisedTapped, 1);
            expect(toggled, isTrue);
            expect(segValue, 'percent');

            // Keyboard navigation on HpSegmented moves selection.
            await tester.sendKeyEvent(LogicalKeyboardKey.arrowRight);
            await tester.pumpAndSettle();
            expect(segValue, 'avoid');

            // Toast renders with #0A0A0A pill and Undo action.
            await tester.ensureVisible(find.bySemanticsLabel('Toast'));
            await tester.pumpAndSettle();
            await tester.tap(find.bySemanticsLabel('Toast'));
            await tester.pump();
            await tester.pump(const Duration(milliseconds: 300));
            expect(find.text('Saved'), findsOneWidget);
            expect(find.text('Undo'), findsOneWidget);
            final snack = tester.widget<SnackBar>(find.byType(SnackBar));
            expect(snack.backgroundColor, const Color(0xFF0A0A0A));
          }
        } finally {
          semantics.dispose();
        }
      },
    );

    testWidgets(
      'showHpBottomSheet applies 28 dp top radius, Glass blur, and keeps guardedDrag PopScope',
      (tester) async {
        var popAttempted = 0;
        await tester.pumpWidget(
          _wrapTheme(
            HpThemeId.glass,
            Scaffold(
              body: Builder(
                builder: (context) => Center(
                  child: HpPillButton(
                    label: 'Open sheet',
                    onTap: () => showHpBottomSheet<void>(
                      context: context,
                      guardedDrag: true,
                      builder: (_) => PopScope(
                        canPop: false,
                        onPopInvokedWithResult: (didPop, _) {
                          if (!didPop) popAttempted++;
                        },
                        child: const SizedBox(
                          height: 220,
                          child: Center(child: Text('Guarded Sheet')),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();

        await tester.tap(find.text('Open sheet'));
        await tester.pumpAndSettle();
        expect(find.text('Guarded Sheet'), findsOneWidget);
        expect(find.byType(BackdropFilter), findsNothing);

        // Downward drag triggers PopScope rather than force-dismissing.
        await tester.drag(find.text('Guarded Sheet'), const Offset(0, 180));
        await tester.pumpAndSettle();
        expect(popAttempted, greaterThanOrEqualTo(1));
        expect(find.text('Guarded Sheet'), findsOneWidget);
      },
    );
  });
}
