// Draws the Habits Pen app icon as PNG files: the launcher icons for Android 7
// (newer Android uses the adaptive icon in res/mipmap-anydpi-v26) and a 512 px
// icon for the Play Store. Run after changing the icon's design:
//
//   flutter test tool/icons_test.dart
//
// Keep the drawing in step with res/drawable/ic_launcher_foreground.xml and
// lib/ui/hp_icons.dart (HpBrandMark).
import 'dart:io';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_test/flutter_test.dart';

const _background = Color(0xFFF4F4F5);
const _ink = Color(0xFF0A0A0A);
const _spine = Color(0xFF262626);
const _ring = Color(0xFF404040);
const _accent = Color(0xFFEA580C);

/// The Habits Pen logo on a [size] square (exact geometry of HpBrandMark /
/// frontends/browser/src/components/brand/logo.tsx on a 160×160 grid).
ui.Picture _draw(double size, {required bool rounded}) {
  final recorder = ui.PictureRecorder();
  final canvas = Canvas(recorder);
  final square = Offset.zero & Size.square(size);
  final bgPaint = Paint()..color = _background;
  if (rounded) {
    canvas.drawRRect(
      RRect.fromRectAndRadius(square, Radius.circular(size * 0.225)),
      bgPaint,
    );
  } else {
    canvas.drawRect(square, bgPaint);
  }

  final s = size / 160.0;
  canvas.save();
  canvas.scale(s, s);
  canvas.translate(76, 80);
  canvas.scale(0.92, 0.92);
  canvas.rotate(-6 * math.pi / 180);
  canvas.translate(-85.5, -83);

  // Shadow sheet
  canvas.drawRRect(
    RRect.fromRectAndRadius(
      const Rect.fromLTWH(44, 32, 100, 110),
      const Radius.circular(16),
    ),
    Paint()..color = const Color(0x38000000),
  );
  // Back white page
  canvas.drawRRect(
    RRect.fromRectAndRadius(
      const Rect.fromLTWH(48, 30, 94, 108),
      const Radius.circular(14),
    ),
    Paint()..color = const Color(0x99FFFFFF),
  );
  // Front white page
  canvas.drawRRect(
    RRect.fromRectAndRadius(
      const Rect.fromLTWH(44, 27, 94, 109),
      const Radius.circular(15),
    ),
    Paint()..color = Colors.white,
  );
  // Page edge line
  canvas.drawLine(
    const Offset(131, 40),
    const Offset(131, 124),
    Paint()
      ..color = const Color(0x1F000000)
      ..strokeWidth = 1.5,
  );
  // Black notebook cover
  canvas.drawRRect(
    RRect.fromRectAndRadius(
      const Rect.fromLTWH(38, 24, 90, 112),
      const Radius.circular(16),
    ),
    Paint()..color = _ink,
  );
  // Dark grey spine
  canvas.drawRRect(
    RRect.fromRectAndCorners(
      const Rect.fromLTWH(38, 24, 22, 112),
      topLeft: const Radius.circular(16),
      bottomLeft: const Radius.circular(16),
    ),
    Paint()..color = _spine,
  );
  // Orange bookmark ribbon
  final ribbon = Path()
    ..moveTo(102, 24)
    ..lineTo(114, 24)
    ..lineTo(114, 46)
    ..lineTo(108, 41)
    ..lineTo(102, 46)
    ..close();
  canvas.drawPath(ribbon, Paint()..color = _accent);

  // Four spiral binding rings
  final holePaint = Paint()..color = _ink;
  final ringPaint = Paint()..color = _ring;
  for (final cy in const [44.0, 68.0, 92.0, 116.0]) {
    canvas.drawCircle(Offset(45, cy), 4.5, holePaint);
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        Rect.fromLTWH(27, cy - 4.5, 18, 9),
        const Radius.circular(4.5),
      ),
      ringPaint,
    );
  }

  // Crisp white tick mark
  final check = Path()
    ..moveTo(71.8, 82.9)
    ..lineTo(85.8, 97.0)
    ..lineTo(112.2, 67.0);
  canvas.drawPath(
    check,
    Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeWidth = 12
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round,
  );
  canvas.restore();

  return recorder.endRecording();
}

Future<void> _save(ui.Picture picture, int size, String path) async {
  final image = await picture.toImage(size, size);
  final data = await image.toByteData(format: ui.ImageByteFormat.png);
  File(path)
    ..createSync(recursive: true)
    ..writeAsBytesSync(data!.buffer.asUint8List());
}

void main() {
  testWidgets('app icons', (tester) async {
    await tester.runAsync(() async {
      const densities = {
        'mdpi': 48,
        'hdpi': 72,
        'xhdpi': 96,
        'xxhdpi': 144,
        'xxxhdpi': 192,
      };
      for (final MapEntry(key: density, value: size) in densities.entries) {
        await _save(
          _draw(size.toDouble(), rounded: true),
          size,
          'android/app/src/main/res/mipmap-$density/ic_launcher.png',
        );
      }
      // Google Play rounds the corners itself.
      await _save(_draw(512, rounded: false), 512, 'build/play-store-icon.png');
    });
  });
}
