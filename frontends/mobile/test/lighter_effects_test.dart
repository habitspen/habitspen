import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_theme.dart';

/// Steady 60 fps & lightweight effects everywhere: zero live BackdropFilter
/// blurs across all 4 themes and solid Liquid Glass sheets/bar.
void main() {
  group('zero live blur across all 4 themes', () {
    test(
      'all themes have zero blur sigmas and Glass uses solid sheet fill',
      () {
        for (final id in HpThemeId.values) {
          final tokens = HpTokens.forTheme(id);
          expect(tokens.barBlurSigma, 0, reason: id.name);
          expect(tokens.sheetBlurSigma, 0, reason: id.name);
          expect(tokens.surfaceBlurSigma, 0, reason: id.name);
          expect(tokens.liftedBlurSigma, 0, reason: id.name);
        }
        final glass = HpTokens.forTheme(HpThemeId.glass);
        expect(glass.sheetBg.a, 1.0);
      },
    );

    Widget frame(HpThemeId id, {required Widget child}) => MaterialApp(
      theme: hpThemeData(id),
      home: HpMotionScope(
        reduceMotion: false,
        celebrations: true,
        haptics: true,
        child: Scaffold(body: child),
      ),
    );

    testWidgets('frosted surfaces, confirm overlay, and strip never blur', (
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
          HpConfirmOverlay(
            title: 'Confirm',
            body: 'Body',
            ctaLabel: 'Yes',
            keepLabel: 'No',
            onConfirm: () {},
            onCancel: () {},
          ),
        ],
      );
      final blur = find.byType(BackdropFilter);

      for (final theme in HpThemeId.values) {
        await tester.pumpWidget(frame(theme, child: surfaces()));
        expect(blur, findsNothing, reason: theme.name);
      }
    });
  });
}
