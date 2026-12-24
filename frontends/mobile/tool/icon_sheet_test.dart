// Draws every habit and routine icon from ../../shared/habit-icons.json, at
// rest and lit (as on a done tile), into build/screenshots/icon-sheet.png for
// checking new drawings by eye:
//
//   flutter test tool/icon_sheet_test.dart
import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';

void main() {
  testWidgets('icon sheet', (tester) async {
    final urbanist = FontLoader(HpFonts.body);
    for (final w in ['Regular', 'Medium', 'SemiBold', 'Bold']) {
      urbanist.addFont(
        Future.value(
          ByteData.sublistView(
            File('assets/fonts/Urbanist-$w.ttf').readAsBytesSync(),
          ),
        ),
      );
    }
    await urbanist.load();

    final spec = jsonDecode(
      File('../../shared/habit-icons.json').readAsStringSync(),
    ) as Map<String, dynamic>;
    final groups = [
      // The bottom bar sets the style every other icon follows.
      (
        'Bottom bar & archive (the style reference)',
        [
          ('today', 'Today'),
          ('tiles', 'Tiles'),
          ('journal', 'Journal'),
          ('stats', 'Stats'),
          ('settings', 'Settings'),
          ('archive', 'Archive'),
        ],
      ),
      for (final g in spec['habit_groups'] as List)
        (
          g['name'] as String,
          [
            for (final i in g['icons'] as List)
              (i['name'] as String, i['label'] as String),
          ],
        ),
      (
        'Routines',
        [
          for (final i in spec['routine_icons'] as List)
            (i['name'] as String, i['label'] as String),
        ],
      ),
    ];

    const orange = Color(0xFFEA580C);
    Widget cell(String name, String label) {
      final icon = hpIconByName(name);
      return SizedBox(
        width: 92,
        child: Column(
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Container(
                  width: 40,
                  height: 40,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    border: Border.all(color: const Color(0x22000000)),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: icon == null
                      ? const Text('?')
                      : HpIcon(icon, size: 24, color: const Color(0xFF0A0A0A)),
                ),
                const SizedBox(width: 4),
                Container(
                  width: 40,
                  height: 40,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: orange,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: icon == null
                      ? const Text('?')
                      : HpIcon(
                          icon,
                          size: 24,
                          color: Colors.white,
                          active: true,
                          fillColor: Colors.white.withValues(alpha: 0.22),
                          accentColor: Colors.white,
                        ),
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              '$label\n$name',
              textAlign: TextAlign.center,
              style: const TextStyle(
                fontFamily: HpFonts.body,
                fontSize: 11,
                color: Color(0xFF333333),
              ),
            ),
          ],
        ),
      );
    }

    final key = GlobalKey();
    tester.view.physicalSize = const Size(1000 * 2, 2400 * 2);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      MaterialApp(
        debugShowCheckedModeBanner: false,
        home: RepaintBoundary(
          key: key,
          child: ColoredBox(
            color: Colors.white,
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  for (final (group, icons) in groups) ...[
                    Text(
                      group,
                      style: const TextStyle(
                        fontFamily: HpFonts.body,
                        fontSize: 15,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      children: [for (final (n, l) in icons) cell(n, l)],
                    ),
                    const SizedBox(height: 10),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pump();
    await tester.runAsync(() async {
      final boundary =
          key.currentContext!.findRenderObject()! as RenderRepaintBoundary;
      final image = await boundary.toImage(pixelRatio: 2);
      final data = await image.toByteData(format: ui.ImageByteFormat.png);
      File('build/screenshots/icon-sheet.png')
        ..createSync(recursive: true)
        ..writeAsBytesSync(data!.buffer.asUint8List());
    });
  });
}
