import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/smoothness_watch.dart';

/// Lighter effects (owner, 17 Dec 2026): when it turns on by itself, and
/// what it takes away.
void main() {
  group('SmoothnessWatch', () {
    // 90 Hz: a frame has 11.1 ms.
    const fast = (4000, 6000);
    const late = (4000, 16000);

    ({SmoothnessWatch watch, List<int> fired, void Function(Duration) wait})
    make({bool Function()? stillWatching}) {
      var now = DateTime(2026, 12, 17, 9);
      final fired = <int>[];
      final watch = SmoothnessWatch(
        onStruggling: () => fired.add(1),
        stillWatching: stillWatching ?? () => true,
        refreshRate: () => 90,
        now: () => now,
      );
      watch.addFrames(const []); // starts the clock
      return (watch: watch, fired: fired, wait: (d) => now = now.add(d));
    }

    List<(int, int)> window(int lateFrames) => [
      for (var i = 0; i < SmoothnessWatch.windowFrames; i++)
        i < lateFrames ? late : fast,
    ];

    test('a smooth phone never turns it on', () {
      final w = make()..wait(const Duration(seconds: 5));
      for (var i = 0; i < 20; i++) {
        // 10% late: a few slow frames are normal (first opens).
        expect(w.watch.addFrames(window(9)), isFalse);
      }
      expect(w.fired, isEmpty);
    });

    test('one slow moment is not enough; two windows of three are', () {
      final w = make()..wait(const Duration(seconds: 5));
      expect(w.watch.addFrames(window(60)), isFalse);
      expect(w.watch.addFrames(window(0)), isFalse);
      expect(w.watch.addFrames(window(0)), isFalse);
      expect(w.watch.addFrames(window(60)), isFalse); // the first fell out
      expect(w.fired, isEmpty);
      expect(w.watch.addFrames(window(30)), isTrue); // 33% late
      expect(w.fired, [1]);
      // Once only.
      expect(w.watch.addFrames(window(90)), isFalse);
      expect(w.watch.addFrames(window(90)), isFalse);
      expect(w.fired, [1]);
    });

    test('a typical frame drawn too slowly counts, even with few late '
        'builds', () {
      final w = make()..wait(const Duration(seconds: 5));
      // Every frame's drawing is just over budget: Liquid Glass on a weak GPU.
      final slowDraw = [
        for (var i = 0; i < SmoothnessWatch.windowFrames; i++)
          i.isEven ? (3000, 11500) : (3000, 12000),
      ];
      w.watch.addFrames(slowDraw);
      expect(w.watch.addFrames(slowDraw), isTrue);
    });

    test('ignores the first seconds after the start', () {
      final w = make()..wait(const Duration(seconds: 1));
      for (var i = 0; i < 5; i++) {
        expect(w.watch.addFrames(window(90)), isFalse);
      }
      expect(w.fired, isEmpty);
    });

    test('stops once the person has chosen', () {
      var watching = true;
      final w = make(stillWatching: () => watching)
        ..wait(const Duration(seconds: 5));
      w.watch.addFrames(window(90));
      watching = false;
      expect(w.watch.addFrames(window(90)), isFalse);
      watching = true;
      expect(w.watch.addFrames(window(90)), isFalse);
      expect(w.fired, isEmpty);
    });
  });

  group('what it takes away', () {
    test('no frost on the bar or sheets; Glass sheets almost solid', () {
      for (final id in HpThemeId.values) {
        final full = HpTokens.forTheme(id);
        final lighter = full.lighterEffects();
        expect(lighter.barBlurSigma, 0, reason: id.name);
        expect(lighter.sheetBlurSigma, 0, reason: id.name);
        expect(lighter.surfaceBlurSigma, 0, reason: id.name);
        expect(lighter.ink, full.ink, reason: id.name);
        expect(lighter.acc, full.acc, reason: id.name);
      }
      final glass = HpTokens.forTheme(HpThemeId.glass).lighterEffects();
      expect(glass.sheetBg.a, greaterThan(0.9));
      final themeData = hpThemeData(HpThemeId.glass, lighter: true);
      expect(themeData.extension<HpTokens>()!.barBlurSigma, 0);
      expect(
        hpThemeData(HpThemeId.glass).extension<HpTokens>()!.barBlurSigma,
        greaterThan(0),
      );
    });

    Widget frame(
      HpThemeId id, {
      required bool lighter,
      required Widget child,
    }) => MaterialApp(
      theme: hpThemeData(id, lighter: lighter),
      home: HpMotionScope(
        reduceMotion: false,
        celebrations: true,
        haptics: true,
        lighterEffects: lighter,
        child: Scaffold(body: child),
      ),
    );

    testWidgets('frosted surfaces and the strip above the bar stop blurring', (
      tester,
    ) async {
      Widget surfaces() => Stack(
        children: [
          const Align(
            alignment: Alignment.bottomCenter,
            child: HpBottomBarBlurStrip(),
          ),
          HpFrost(
            borderRadius: BorderRadius.circular(12),
            sigma: 18,
            child: const SizedBox(width: 80, height: 40),
          ),
        ],
      );
      final blur = find.byType(BackdropFilter);

      await tester.pumpWidget(
        frame(HpThemeId.light, lighter: false, child: surfaces()),
      );
      expect(blur, findsNWidgets(2));
      await tester.pumpWidget(
        frame(HpThemeId.light, lighter: true, child: surfaces()),
      );
      expect(blur, findsNothing);

      await tester.pumpWidget(
        frame(HpThemeId.glass, lighter: false, child: surfaces()),
      );
      expect(blur, findsNWidgets(2));
      await tester.pumpWidget(
        frame(HpThemeId.glass, lighter: true, child: surfaces()),
      );
      expect(blur, findsNothing);
    });
  });
}
