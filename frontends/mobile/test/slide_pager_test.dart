// The finger-following pager behind the week strip and the month calendars
// (owner, 16 Dec 2026): pages sit side by side and never on top of each
// other, the height glides, and the parent only hears about a page once the
// slide has come to rest.
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/ui/hp_slide_pager.dart';

const _width = 300.0;

/// Page 2 is taller (like a 6-row month); the others are 60 dp.
double _heightOf(int page) => page == 2 ? 100 : 60;

class _Harness extends StatefulWidget {
  const _Harness({
    required this.start,
    required this.settled,
    this.reduceMotion = false,
    this.glide = true,
  });

  final int start;
  final List<int> settled;
  final bool reduceMotion;
  final bool glide;

  @override
  State<_Harness> createState() => _HarnessState();
}

class _HarnessState extends State<_Harness> {
  late int current = widget.start;

  void show(int page) => setState(() => current = page);

  @override
  Widget build(BuildContext context) {
    return MediaQuery(
      data: MediaQueryData(disableAnimations: widget.reduceMotion),
      child: Directionality(
        textDirection: TextDirection.ltr,
        child: Align(
          alignment: Alignment.topLeft,
          child: SizedBox(
            width: _width,
            child: HpSlidePager<int>(
              key: const ValueKey('pager'),
              current: current,
              prev: (p) => p > 0 ? p - 1 : null,
              next: (p) => p < 4 ? p + 1 : null,
              compare: (a, b) => a.compareTo(b),
              glideChanges: widget.glide,
              onSettled: (p) {
                widget.settled.add(p);
                setState(() => current = p);
              },
              pageBuilder: (context, p) => SizedBox(
                key: ValueKey('page-$p'),
                height: _heightOf(p),
                child: Text('$p'),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

Finder _page(int p) => find.byKey(ValueKey('page-$p'));
Finder get _pager => find.byKey(const ValueKey('pager'));

void main() {
  testWidgets(
    'mid-drag the page follows the finger with its neighbour right beside it, never on top',
    (tester) async {
      final settled = <int>[];
      await tester.pumpWidget(_Harness(start: 1, settled: settled));
      final g = await tester.startGesture(tester.getCenter(_pager));
      for (var i = 0; i < 6; i++) {
        await g.moveBy(const Offset(-25, 0));
        await tester.pump();
      }
      final shown = tester.getRect(_page(1));
      final incoming = tester.getRect(_page(2));
      expect(shown.left, lessThan(-60), reason: 'page 1 moved with the finger');
      expect(incoming.left, moreOrLessEquals(shown.right, epsilon: 0.01));
      // No strip where both pages are drawn at once.
      expect(shown.right - incoming.left, lessThan(0.01));
      // Only the two pages in view are built.
      expect(_page(0), findsNothing);
      expect(_page(3), findsNothing);
      // The pager's height is part-way between the two pages' heights.
      final t = -shown.left / _width;
      expect(
        tester.getSize(_pager).height,
        moreOrLessEquals(60 + (100 - 60) * t, epsilon: 0.5),
      );
      expect(settled, isEmpty, reason: 'nothing settles while dragging');
      await g.up();
      await tester.pumpAndSettle();
    },
  );

  testWidgets(
    'a short slow drag springs back; past 35% it turns the page once',
    (tester) async {
      final settled = <int>[];
      await tester.pumpWidget(_Harness(start: 1, settled: settled));

      await tester.timedDrag(
        _pager,
        const Offset(-70, 0),
        const Duration(milliseconds: 900),
      );
      await tester.pumpAndSettle();
      expect(settled, isEmpty);
      expect(tester.getRect(_page(1)).left, 0);
      expect(_page(2), findsNothing);

      await tester.timedDrag(
        _pager,
        const Offset(-150, 0),
        const Duration(milliseconds: 900),
      );
      // Released, but still sliding: the parent hasn't been told yet.
      await tester.pump(const Duration(milliseconds: 16));
      expect(settled, isEmpty);
      await tester.pumpAndSettle();
      expect(settled, [2]);
      expect(tester.getRect(_page(2)).left, 0);
      expect(tester.getSize(_pager).height, 100);
    },
  );

  testWidgets('a quick flick turns the page even when short', (tester) async {
    final settled = <int>[];
    await tester.pumpWidget(_Harness(start: 1, settled: settled));
    await tester.fling(_pager, const Offset(60, 0), 900);
    await tester.pumpAndSettle();
    expect(settled, [0]);
    expect(tester.getRect(_page(0)).left, 0);
  });

  testWidgets('past the first page it only stretches a little and comes back', (
    tester,
  ) async {
    final settled = <int>[];
    await tester.pumpWidget(_Harness(start: 0, settled: settled));
    final g = await tester.startGesture(tester.getCenter(_pager));
    for (var i = 0; i < 8; i++) {
      await g.moveBy(const Offset(30, 0));
      await tester.pump();
    }
    final left = tester.getRect(_page(0)).left;
    expect(left, greaterThan(0));
    expect(left, lessThanOrEqualTo(0.12 * _width + 0.01));
    await g.up();
    await tester.pumpAndSettle();
    expect(tester.getRect(_page(0)).left, 0);
    expect(settled, isEmpty);
  });

  testWidgets(
    'a far jump from outside slides the target straight in, one page width',
    (tester) async {
      final settled = <int>[];
      await tester.pumpWidget(_Harness(start: 0, settled: settled));
      tester.state<_HarnessState>(find.byType(_Harness)).show(4);
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 150));
      expect(_page(0), findsOneWidget);
      expect(_page(4), findsOneWidget);
      // Pages in between are skipped, not flashed past.
      expect(_page(1), findsNothing);
      expect(_page(2), findsNothing);
      expect(_page(3), findsNothing);
      final a = tester.getRect(_page(0));
      final b = tester.getRect(_page(4));
      expect(a.left, lessThan(0));
      expect(b.left, moreOrLessEquals(a.right, epsilon: 0.01));
      await tester.pumpAndSettle();
      expect(tester.getRect(_page(4)).left, 0);
      expect(_page(0), findsNothing);
      // The parent asked for it, so it isn't told again.
      expect(settled, isEmpty);
    },
  );

  testWidgets('with Reduce motion an outside change jumps at once', (
    tester,
  ) async {
    final settled = <int>[];
    await tester.pumpWidget(
      _Harness(start: 0, settled: settled, reduceMotion: true),
    );
    tester.state<_HarnessState>(find.byType(_Harness)).show(3);
    await tester.pump();
    expect(tester.getRect(_page(3)).left, 0);
    expect(_page(0), findsNothing);
    expect(tester.hasRunningAnimations, isFalse);
  });

  testWidgets('with gliding off an outside change jumps at once', (
    tester,
  ) async {
    final settled = <int>[];
    await tester.pumpWidget(_Harness(start: 2, settled: settled, glide: false));
    tester.state<_HarnessState>(find.byType(_Harness)).show(1);
    await tester.pump();
    expect(tester.getRect(_page(1)).left, 0);
    expect(_page(2), findsNothing);
    expect(tester.getSize(_pager).height, 60);
  });
}
