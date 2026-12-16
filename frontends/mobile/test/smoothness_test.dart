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

  testWidgets('the strip has one blur, and its edge stays behind the bar', (
    tester,
  ) async {
    for (final theme in HpThemeId.values) {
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
      await tester.pumpAndSettle(); // the theme cross-fade from the last one
      final blurs = find.descendant(
        of: find.byType(HpBottomBarBlurStrip),
        matching: find.byType(BackdropFilter),
      );
      if (theme == HpThemeId.black) {
        expect(blurs, findsNothing, reason: theme.name);
        continue;
      }
      // One: on a Galaxy A15 each band after the first cost 8-16 ms a frame.
      expect(blurs, findsOneWidget, reason: theme.name);
      final screen = tester.getRect(find.byType(Scaffold));
      final blur = tester.getRect(blurs);
      expect(blur.bottom, screen.bottom, reason: theme.name);
      // The bar starts 12 dp up; the blur's top edge must stay under it.
      expect(blur.height, lessThan(12 + hpBottomBarHeight), reason: theme.name);
      expect(blur.height, hpStripBlurHeight, reason: theme.name);
    }
  });

  testWidgets('Liquid Glass draws its glows from one picture, not each frame', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: hpThemeData(HpThemeId.glass),
        home: const HpBackdropFill(),
      ),
    );
    final canvas = find.byKey(const ValueKey('hp-glass-backdrop'));
    // The gradients went into the picture; a frame only draws the picture.
    expect(canvas, paints..drawImageRect());
    expect(canvas, isNot(paints..circle()));
  });

  test('a late frame is measured against the screen\'s own refresh rate', () {
    expect(frameBudgetMicros(60), 16666);
    expect(frameBudgetMicros(90), 11111);
    expect(frameBudgetMicros(120), 8333);
    // Unknown or nonsense rates count as 60 Hz.
    expect(frameBudgetMicros(0), 16666);
    expect(frameBudgetMicros(double.nan), 16666);
  });

  test('the theme is built once per (theme, accent) pair', () {
    expect(
      identical(hpThemeData(HpThemeId.dark), hpThemeData(HpThemeId.dark)),
      isTrue,
    );
    expect(
      identical(
        hpThemeData(HpThemeId.dark, accent: HpAccentId.blue),
        hpThemeData(HpThemeId.dark, accent: HpAccentId.blue),
      ),
      isTrue,
    );
    expect(
      identical(
        hpThemeData(HpThemeId.dark, accent: HpAccentId.blue),
        hpThemeData(HpThemeId.dark, accent: HpAccentId.green),
      ),
      isFalse,
    );
  });

  testWidgets(
    'Liquid Glass page transitions keep a transparent fallback so glows never flash black',
    (tester) async {
      final navigator = GlobalKey<NavigatorState>();
      await tester.pumpWidget(
        MaterialApp(
          navigatorKey: navigator,
          theme: hpThemeData(HpThemeId.glass),
          home: const Text('Home'),
        ),
      );
      navigator.currentState!.push(
        MaterialPageRoute<void>(builder: (_) => const Text('Appearance')),
      );
      await tester.pumpAndSettle();

      navigator.currentState!.pop();
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      final opaqueDarkBoxes = tester
          .widgetList<ColoredBox>(find.byType(ColoredBox))
          .where((b) => b.color == HpTokens.glass.bg);
      expect(
        opaqueDarkBoxes,
        isEmpty,
        reason: 'Glass transitions must not paint opaque #0B0B10 over glows',
      );
      await tester.pumpAndSettle();
    },
  );

  group('page transitions', () {
    /// Whether each page on the stack shows as a picture now, bottom first.
    List<bool> pictures(WidgetTester tester) => [
      for (final w in tester.widgetList<SnapshotWidget>(
        find.byType(SnapshotWidget, skipOffstage: false),
      ))
        w.controller.allowSnapshotting,
    ];

    testWidgets('the page being covered, uncovered or closed is a picture '
        'while it moves; the opening page and pages at rest are live', (
      tester,
    ) async {
      final navigator = GlobalKey<NavigatorState>();
      await tester.pumpWidget(
        MaterialApp(
          navigatorKey: navigator,
          theme: hpThemeData(HpThemeId.light),
          home: const Text('Home'),
        ),
      );
      expect(pictures(tester), [false]);

      navigator.currentState!.push(
        MaterialPageRoute<void>(builder: (_) => const Text('Page')),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(pictures(tester), [true, false], reason: 'opening');
      await tester.pumpAndSettle();
      expect(pictures(tester), [false, false], reason: 'at rest');

      navigator.currentState!.pop();
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(pictures(tester), [true, true], reason: 'closing');
      await tester.pumpAndSettle();
      expect(pictures(tester), [false]);
      expect(find.text('Home'), findsOneWidget);
    });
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
