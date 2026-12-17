import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/data/phone_class.dart';
import 'package:habits/data/system_channel.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_theme.dart';

/// Lighter effects (owner, 17 Dec 2026): on by default on phones weaker
/// than a Galaxy A15, and what it takes away.
void main() {
  group('weaker than a Galaxy A15', () {
    const a15 = PhoneFacts(
      lowRam: false,
      totalMemory: 3757092 * 1024, // what the A15 reports
      powerSave: false,
    );

    test('the A15 itself and faster phones keep the full effects', () {
      expect(judgePhone(a15, a15SpeedMicros), PhoneVerdict.notWeaker);
      // A busy moment on the A15 is still not "weaker".
      expect(
        judgePhone(a15, (a15SpeedMicros * 1.3).round()),
        PhoneVerdict.notWeaker,
      );
      expect(judgePhone(a15, a15SpeedMicros ~/ 2), PhoneVerdict.notWeaker);
    });

    test('a slower processor, little memory or Android Go is weaker', () {
      expect(judgePhone(a15, a15SpeedMicros * 2), PhoneVerdict.weaker);
      const threeGb = PhoneFacts(
        lowRam: false,
        totalMemory: 2800 * 1024 * 1024,
        powerSave: false,
      );
      expect(judgePhone(threeGb, null), PhoneVerdict.weaker);
      const go = PhoneFacts(lowRam: true, totalMemory: 0, powerSave: false);
      expect(judgePhone(go, null), PhoneVerdict.weaker);
    });

    test('waits while Power saving slows the phone down, or with no '
        'answer', () {
      const saving = PhoneFacts(
        lowRam: false,
        totalMemory: 3757092 * 1024,
        powerSave: true,
      );
      expect(judgePhone(saving, a15SpeedMicros * 3), PhoneVerdict.unknown);
      expect(judgePhone(null, a15SpeedMicros * 3), PhoneVerdict.unknown);
      expect(judgePhone(a15, null), PhoneVerdict.unknown);
    });

    test('the speed test runs and returns a time', () {
      final micros = speedTestMicros(rounds: 2);
      expect(micros, greaterThan(0));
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
