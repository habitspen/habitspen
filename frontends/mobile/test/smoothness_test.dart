import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/data/system_channel.dart';
import 'package:habits/ui/frame_stats.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/links.dart';
import 'package:habits/ui/today_celebration.dart';
import 'package:habits/ui/today_week_header.dart';

/// The pieces that keep the app smooth: hidden tabs wait, the frosted strip
/// above the tab bar copies the page once for all its blur bands, and the
/// small Android channel that replaced three packages.
void main() {
  group('hidden tabs', () {
    testWidgets('a hidden tab rebuilds once when shown, not on every change', (
      tester,
    ) async {
      final changes = ValueNotifier(0);
      var builds = 0;
      Widget app(bool active) => MaterialApp(
        home: HpTabActive(
          active: active,
          child: HpActiveListenableBuilder(
            listenable: changes,
            builder: (context, _) {
              builds++;
              return Text('${changes.value}');
            },
          ),
        ),
      );

      await tester.pumpWidget(app(true));
      expect(builds, 1);
      changes.value++;
      await tester.pump();
      expect(builds, 2, reason: 'a visible tab follows every change');

      await tester.pumpWidget(app(false));
      final hiddenBuilds = builds;
      for (var i = 0; i < 5; i++) {
        changes.value++;
        await tester.pump();
      }
      expect(builds, hiddenBuilds, reason: 'a hidden tab waits');

      await tester.pumpWidget(app(true));
      expect(builds, hiddenBuilds + 1);
      expect(find.text('${changes.value}'), findsOneWidget);
    });

    testWidgets(
      'showing or hiding a tab that missed nothing rebuilds nothing',
      (tester) async {
        final changes = ValueNotifier(0);
        var builds = 0;
        // The same tab content each time, as HomeShell keeps its screens.
        final content = HpActiveListenableBuilder(
          listenable: changes,
          builder: (context, _) {
            builds++;
            // Depends on the text size, like real tab content.
            return Text('${MediaQuery.textScalerOf(context)}');
          },
        );
        Widget app(bool active, {double textScale = 1}) => MediaQuery(
          data: MediaQueryData(textScaler: TextScaler.linear(textScale)),
          child: Directionality(
            textDirection: TextDirection.ltr,
            child: HpTabActive(active: active, child: content),
          ),
        );

        await tester.pumpWidget(app(true));
        expect(builds, 1);
        await tester.pumpWidget(app(false));
        await tester.pumpWidget(app(true));
        await tester.pumpWidget(app(false));
        expect(builds, 1, reason: 'nothing changed while hidden');

        // Another dependency still builds afresh, even while hidden.
        await tester.pumpWidget(app(false, textScale: 1.5));
        expect(builds, 2);
        changes.value++;
        await tester.pump();
        expect(builds, 2, reason: 'a hidden tab waits');
        await tester.pumpWidget(app(true, textScale: 1.5));
        expect(builds, 3, reason: 'one rebuild for the missed change');
      },
    );
  });

  testWidgets(
    'the perfect-day flame flickers about 10 s, then rests until Today is shown again',
    (tester) async {
      final before = hpForceAmbientLoopsForTest;
      hpForceAmbientLoopsForTest = true;
      addTearDown(() => hpForceAmbientLoopsForTest = before);
      Widget ring(bool shown) => MaterialApp(
        theme: hpThemeData(HpThemeId.light),
        home: Scaffold(
          body: Center(
            child: HpTabActive(
              active: shown,
              child: const HpScoreRingCelebration(
                score: 100,
                empty: false,
                perfect: true,
                isToday: true,
                celebrations: 0,
                live: true,
                celebrationsEnabled: true,
                streak: 3,
              ),
            ),
          ),
        ),
      );
      final binding = tester.binding;

      await tester.pumpWidget(ring(true));
      await tester.pump(const Duration(seconds: 9));
      expect(binding.hasScheduledFrame, isTrue, reason: 'still flickering');
      await tester.pump(const Duration(seconds: 1));
      await tester.pump();
      expect(binding.hasScheduledFrame, isFalse, reason: 'at rest after ~10 s');
      await tester.pump(const Duration(seconds: 30));
      expect(binding.hasScheduledFrame, isFalse, reason: 'stays at rest');

      // Another tab, then Today again: one more ~10 s turn.
      await tester.pumpWidget(ring(false));
      await tester.pump();
      expect(binding.hasScheduledFrame, isFalse, reason: 'hidden');
      await tester.pumpWidget(ring(true));
      await tester.pump(const Duration(seconds: 5));
      expect(binding.hasScheduledFrame, isTrue, reason: 'shown again');
      await tester.pump(const Duration(seconds: 5));
      await tester.pump();
      expect(binding.hasScheduledFrame, isFalse, reason: 'rests again');
    },
  );

  testWidgets('the strip\'s blur bands share one copy of the page', (
    tester,
  ) async {
    for (final theme in [HpThemeId.light, HpThemeId.dark, HpThemeId.glass]) {
      await tester.pumpWidget(
        MaterialApp(
          theme: hpThemeData(theme),
          home: const Scaffold(
            body: Align(
              alignment: Alignment.bottomCenter,
              child: HpBottomBarBlurStrip(),
            ),
          ),
        ),
      );
      final blurs = find.descendant(
        of: find.byType(HpBottomBarBlurStrip),
        matching: find.byType(BackdropFilter),
      );
      // At most 4: with a 5th the page is copied again on every frame.
      expect(blurs, findsNWidgets(4), reason: theme.name);
      // Every band reads the page through the strip's one BackdropGroup.
      final group = tester.widget<BackdropGroup>(
        find.descendant(
          of: find.byType(HpBottomBarBlurStrip),
          matching: find.byType(BackdropGroup),
        ),
      );
      for (final element in blurs.evaluate()) {
        expect(
          BackdropGroup.of(element)?.backdropKey,
          group.backdropKey,
          reason: theme.name,
        );
      }
    }
  });

  test('a late frame is measured against the screen\'s own refresh rate', () {
    expect(frameBudgetMicros(60), 16666);
    expect(frameBudgetMicros(90), 11111);
    expect(frameBudgetMicros(120), 8333);
    // Unknown or nonsense rates count as 60 Hz.
    expect(frameBudgetMicros(0), 16666);
    expect(frameBudgetMicros(double.nan), 16666);
  });

  test('the theme is built once per theme, not on every rebuild', () {
    expect(
      identical(hpThemeData(HpThemeId.dark), hpThemeData(HpThemeId.dark)),
      isTrue,
    );
  });

  group('system channel', () {
    tearDown(() => SystemChannel.testHandler = null);

    test('asks Android for the files folder, time zone and pages', () async {
      final calls = <(String, Object?)>[];
      SystemChannel.testHandler = (method, arguments) async {
        calls.add((method, arguments));
        return switch (method) {
          'filesDir' => '/data/user/0/com.habitspen.app/files',
          'timeZone' => 'Asia/Karachi',
          'openUrl' => true,
          _ => null,
        };
      };
      expect(
        await SystemChannel.filesDir(),
        '/data/user/0/com.habitspen.app/files',
      );
      expect(await SystemChannel.timeZone(), 'Asia/Karachi');
      expect(
        await openInBrowser(Uri.parse('https://web.habitspen.com/help')),
        isTrue,
      );
      expect(calls.last, ('openUrl', 'https://web.habitspen.com/help'));
    });

    testWidgets('no browser on the phone shows where the page is', (
      tester,
    ) async {
      SystemChannel.testHandler = (method, arguments) async => false;
      late BuildContext context;
      await tester.pumpWidget(
        MaterialApp(
          theme: hpThemeData(HpThemeId.light),
          home: Scaffold(
            body: Builder(
              builder: (c) {
                context = c;
                return const SizedBox();
              },
            ),
          ),
        ),
      );
      final url = Uri.parse('https://web.habitspen.com/privacy');
      await openPageInBrowser(context, url, fallbackLabel: 'The policy');
      await tester.pump();
      expect(find.textContaining("Couldn't open a browser"), findsOneWidget);
      await tester.pump(const Duration(seconds: 10));
    });
  });
}
