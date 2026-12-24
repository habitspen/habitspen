// The week row's highlight fades between days in place (owner, 18 Dec 2026):
// the old day's pill fades out where it is while the new day's fades in with
// a slight grow; nothing slides across the row. Reduce motion swaps at once.
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/today_view.dart';
import 'package:habits/ui/today_week_header.dart';

List<WeekBarData> _bars() => [
  for (var i = 0; i < 7; i++)
    WeekBarData(
      day: '2026-12-${14 + i}',
      initial: 'MTWTFSS'[i],
      dateNum: 14 + i,
      isFuture: false,
      isToday: i == 4,
      exactScore: null,
      displayScore: 0,
      perfect: false,
      due: 0,
      complete: 0,
      semanticLabel: 'Day $i',
    ),
];

Widget _host(ValueNotifier<int> selected, {bool reduceMotion = false}) {
  return MaterialApp(
    theme: hpThemeData(HpThemeId.light),
    builder: (context, inner) => MediaQuery(
      data: MediaQuery.of(context).copyWith(disableAnimations: reduceMotion),
      child: inner!,
    ),
    home: Scaffold(
      body: Center(
        child: SizedBox(
          width: 360,
          child: ValueListenableBuilder<int>(
            valueListenable: selected,
            builder: (context, i, _) => TodayWeekStripRow(
              bars: _bars(),
              selectedIndex: i,
              animateCrown: false,
              onSelectDay: (d) => selected.value = d,
            ),
          ),
        ),
      ),
    ),
  );
}

/// Opacity of every pill drawn in the row (each sits under a Transform).
List<double> _pillOpacities(WidgetTester tester) => [
  for (final e
      in find
          .descendant(
            of: find.byType(TodayWeekStripRow),
            matching: find.byType(Opacity),
          )
          .evaluate())
    if (find
        .descendant(
          of: find.byWidget(e.widget),
          matching: find.byType(DecoratedBox),
        )
        .evaluate()
        .isNotEmpty)
      (e.widget as Opacity).opacity,
];

void main() {
  testWidgets('a new day fades in where it is; nothing slides', (tester) async {
    final selected = ValueNotifier(2);
    await tester.pumpWidget(_host(selected));
    expect(_pillOpacities(tester), [1.0]);

    await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-18')));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 60));

    // Mid-fade: the old and new pills are both partly showing.
    final mid = _pillOpacities(tester);
    expect(mid, hasLength(2));
    expect(mid.every((o) => o > 0 && o < 1), isTrue, reason: '$mid');

    // The new day's pill is already centred on its own day (no travel).
    final pill = tester.getCenter(
      find.byKey(const ValueKey('hp-week-focus-pill')),
    );
    final day = tester.getCenter(
      find.byKey(const ValueKey('hp-week-day-2026-12-18')),
    );
    expect((pill.dx - day.dx).abs(), lessThan(0.5));

    await tester.pumpAndSettle();
    expect(_pillOpacities(tester), [1.0]);
    expect(
      (tester.getCenter(find.byKey(const ValueKey('hp-week-focus-pill'))).dx -
              day.dx)
          .abs(),
      lessThan(0.5),
    );
  });

  testWidgets('reduce motion swaps the highlight at once', (tester) async {
    final selected = ValueNotifier(2);
    await tester.pumpWidget(_host(selected, reduceMotion: true));
    await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-19')));
    await tester.pump();
    expect(_pillOpacities(tester), [1.0]);
    expect(tester.hasRunningAnimations, isFalse);
  });

  testWidgets('selectedIndex -1 highlights nothing until a day is tapped, and pill is 34 dp wide', (
    tester,
  ) async {
    final selected = ValueNotifier(-1);
    await tester.pumpWidget(_host(selected));
    expect(_pillOpacities(tester), isEmpty);
    expect(find.byKey(const ValueKey('hp-week-focus-pill')), findsNothing);

    await tester.tap(find.byKey(const ValueKey('hp-week-day-2026-12-17')));
    await tester.pumpAndSettle();
    expect(_pillOpacities(tester), [1.0]);
    final pillRect = tester.getRect(
      find.byKey(const ValueKey('hp-week-focus-pill')),
    );
    expect(pillRect.width, moreOrLessEquals(34.0, epsilon: 0.5));
  });
}
