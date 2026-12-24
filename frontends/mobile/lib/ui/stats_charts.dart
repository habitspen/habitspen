/// Shared Habits Pen Stats visual components in the 4-theme design:
/// - [HpStatTile]: 2×2 count-up summary tile (`--rev`/`--revi` for Today, `--card` for others)
/// - [HpMonthCalendarCard]: swipeable Monday-first heat calendar with raised Prev/Next
/// - [HpRangeSegmented]: 7 / 30 / 90 sliding pill switcher
/// - [HpTrendChartCard]: custom daily + 7-day rolling avg chart with touch read-out
library;

import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'stats_view.dart';
import 'today_view.dart';

/// Computes the Stats calendar cell fill for a daily score (`0..100`) in
/// [tokens]: `0%` uses `--line`, `1..100%` uses `Color.lerp(bg, acc, 0.2 + v * 0.008)`.
Color hpStatsCellFill(HpTokens tokens, int score) {
  if (score <= 0) return tokens.line;
  final t = (0.2 + score.clamp(0, 100) * 0.008).clamp(0.2, 1.0);
  return Color.lerp(tokens.bg, tokens.acc, t)!;
}

/// Picks the higher-contrast text colour (`#0A0A0A` vs `#FFFFFF`) on [fill]
/// so every day number stays readable across all 4 themes.
Color hpStatsCellText(HpTokens tokens, Color fill, {required bool isZero}) {
  if (isZero) return tokens.ink;
  final lum = fill.computeLuminance();
  const darkInk = Color(0xFF0A0A0A);
  final contrastDark = (lum + 0.05) / (darkInk.computeLuminance() + 0.05);
  final contrastWhite = 1.05 / (lum + 0.05);
  return contrastDark >= contrastWhite ? darkInk : Colors.white;
}

/// One tile in the 2×2 summary grid on Stats.
class HpStatTile extends StatelessWidget {
  const HpStatTile({
    super.key,
    required this.label,
    required this.value,
    this.unit = '',
    required this.subtitle,
    required this.semanticLabel,
    this.dark = false,
    this.arrowUp,
    this.showFlame = false,
    this.flameLit = false,
  });

  final String label;
  final int? value;
  final String unit;
  final String subtitle;
  final String semanticLabel;

  /// Reversed surface (`--rev` / `--revi`, `U3`) for the Today tile.
  final bool dark;

  /// true = positive trend colour, false = negative trend colour, null = muted.
  final bool? arrowUp;
  final bool showFlame;
  final bool flameLit;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(22);
    final bg = dark ? tokens.rev : tokens.card;
    final fg = dark ? tokens.revi : tokens.ink;
    final labelColor = dark ? tokens.revi.withValues(alpha: 0.72) : tokens.mute;
    final unitColor = dark ? tokens.acc : tokens.acct;
    final subColor = dark
        ? tokens.revi.withValues(alpha: 0.74)
        : arrowUp == null
        ? tokens.mute
        : arrowUp!
        ? tokens.good
        : (tokens.isDark ? tokens.del : const Color(0xFFB91C1C));
    final border = dark
        ? (tokens.isGlass ? tokens.raiseBorder : Colors.transparent)
        : tokens.hairBorder;

    return Semantics(
      label: semanticLabel,
      excludeSemantics: true,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: dark
            ? (tokens.isGlass ? tokens.raiseTopHighlight : null)
            : tokens.hairTopHighlight,
        child: Container(
          constraints: const BoxConstraints(minHeight: 118),
          padding: const EdgeInsets.fromLTRB(16, 15, 16, 14),
          decoration: BoxDecoration(
            color: bg,
            borderRadius: radius,
            border: border == Colors.transparent
                ? null
                : Border.all(color: border, width: 1),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Text(
                label,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: labelColor,
                  height: 1.2,
                ),
              ),
              const SizedBox(height: 8),
              FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerLeft,
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.baseline,
                  textBaseline: TextBaseline.alphabetic,
                  children: [
                    if (value == null)
                      Text(
                        '–',
                        style: HpType.display(
                          34,
                          weight: FontWeight.w600,
                          color: fg,
                          letterSpacing: -1.0,
                          height: 1.05,
                        ),
                      )
                    else
                      HpCountUp(
                        value!,
                        style: HpType.display(
                          34,
                          weight: FontWeight.w600,
                          color: fg,
                          letterSpacing: -1.0,
                          height: 1.05,
                        ),
                      ),
                    if (unit.isNotEmpty) ...[
                      const SizedBox(width: 2),
                      Text(
                        unit,
                        style: HpType.display(
                          16,
                          weight: FontWeight.w600,
                          color: unitColor,
                          height: 1.05,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  if (showFlame) ...[
                    HpFilledFlame(
                      size: 13,
                      color: flameLit ? tokens.acc : tokens.mute,
                    ),
                    const SizedBox(width: 5),
                  ],
                  Expanded(
                    child: Text(
                      subtitle,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: subColor,
                        height: 1.25,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Filled mini flame icon (matching Stats completion rows).
class HpFilledFlame extends StatelessWidget {
  const HpFilledFlame({super.key, this.size = 13, this.color});

  final double size;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size.square(size),
      painter: _FilledFlamePainter(color ?? context.hp.acc),
    );
  }
}

class _FilledFlamePainter extends CustomPainter {
  const _FilledFlamePainter(this.color);

  final Color color;

  static final _path = parseSvgPath(
    'M12 23c-4.4 0-8-3-8-7.5 0-4 2.5-6.3 4-8.3.3 2.3 1.3 3.3 2.7 3.6'
    '-.7-3.3-.3-6.6 1.3-9.8 2.3 4.3 8 7.3 8 14.5 0 4.5-3.6 7.5-8 7.5z',
  );

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 24.0, size.height / 24.0);
    canvas.drawPath(_path, Paint()..color = color);
    canvas.restore();
  }

  @override
  bool shouldRepaint(_FilledFlamePainter old) => old.color != color;
}

/// One cell descriptor for [HpMonthCalendarCard].
class HpCalendarCellData {
  const HpCalendarCellData({
    required this.day,
    required this.dayOfMonth,
    required this.interactive,
    required this.isToday,
    required this.shade,
    required this.outlined,
    required this.semanticLabel,
    this.score,
    this.isFuture = false,
  });

  final String day;
  final int dayOfMonth;
  final bool interactive;
  final bool isToday;

  /// -1 when unshaded, 0..5 for heat shade levels.
  final int shade;
  final bool outlined;
  final String semanticLabel;

  /// Exact daily score (`0..100`) for continuous orange heat fill, or null.
  final int? score;
  final bool isFuture;
}

/// One month of an [HpMonthCalendarCard].
class HpCalendarMonth {
  const HpCalendarMonth({
    required this.name,
    required this.subtitle,
    required this.lead,
    required this.cells,
  });

  /// "December 2026"
  final String name;
  final String subtitle;

  /// Blank slots before the 1st (Monday-first).
  final int lead;
  final List<HpCalendarCellData> cells;
}

/// Swipeable Monday-first month calendar in the 4-theme Habits Pen design.
/// The days follow the finger and the next month slides in beside them; the
/// name and sub-line move with them ([HpSlidePager], owner, 16 Dec 2026).
class HpMonthCalendarCard extends StatefulWidget {
  const HpMonthCalendarCard({
    super.key,
    required this.month,
    required this.first,
    required this.last,
    required this.monthData,
    required this.onMonthChanged,
    required this.pickedDay,
    required this.onPick,
    required this.pickedFooter,
  });

  /// The month shown, and the first and last months it can reach.
  final HpYearMonth month;
  final HpYearMonth first;
  final HpYearMonth last;

  /// Any reachable month's name, sub-line and days (a neighbouring month is
  /// drawn while it slides in).
  final HpCalendarMonth Function(HpYearMonth month) monthData;

  /// An arrow was tapped, or a swipe came to rest on another month.
  final ValueChanged<HpYearMonth> onMonthChanged;
  final String? pickedDay;
  final ValueChanged<String> onPick;
  final Widget? pickedFooter;

  @override
  State<HpMonthCalendarCard> createState() => _HpMonthCalendarCardState();
}

class _HpMonthCalendarCardState extends State<HpMonthCalendarCard> {
  final _slide = HpSlideController<HpYearMonth>();

  /// Months worked out for this build (the label and the days share them).
  final Map<HpYearMonth, HpCalendarMonth> _months = {};

  @override
  void didUpdateWidget(covariant HpMonthCalendarCard old) {
    super.didUpdateWidget(old);
    _months.clear();
  }

  @override
  void dispose() {
    _slide.dispose();
    super.dispose();
  }

  HpCalendarMonth _data(HpYearMonth m) =>
      _months.putIfAbsent(m, () => widget.monthData(m));

  HpYearMonth? _prev(HpYearMonth m) {
    final p = shiftYearMonth(m.year, m.month, -1);
    return compareYearMonth(p, widget.first) < 0 ? null : p;
  }

  HpYearMonth? _next(HpYearMonth m) {
    final n = shiftYearMonth(m.year, m.month, 1);
    return compareYearMonth(n, widget.last) > 0 ? null : n;
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    final prev = _prev(widget.month);
    final next = _next(widget.month);

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 16),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // Header: <  December 2026 / Tap a day to open it  >
            Row(
              children: [
                HpCircleButton(
                  icon: HpIconName.cl,
                  size: 40,
                  iconSize: 20,
                  raised: true,
                  nudge: HpCircleNudge.left,
                  enabled: prev != null,
                  semanticLabel: 'Previous month',
                  onTap: prev == null
                      ? null
                      : () => widget.onMonthChanged(prev),
                ),
                const SizedBox(width: 6),
                Expanded(
                  child: HpSlideLabel<HpYearMonth>(
                    controller: _slide,
                    fallback: widget.month,
                    builder: (context, m) {
                      final data = _data(m);
                      return Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            data.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            textAlign: TextAlign.center,
                            style: HpType.display(
                              18,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                              letterSpacing: -0.2,
                            ),
                          ),
                          const SizedBox(height: 2),
                          Text(
                            data.subtitle,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            textAlign: TextAlign.center,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                        ],
                      );
                    },
                  ),
                ),
                const SizedBox(width: 6),
                HpCircleButton(
                  icon: HpIconName.cr,
                  size: 40,
                  iconSize: 20,
                  raised: true,
                  nudge: HpCircleNudge.right,
                  enabled: next != null,
                  semanticLabel: 'Next month',
                  onTap: next == null
                      ? null
                      : () => widget.onMonthChanged(next),
                ),
              ],
            ),

            const SizedBox(height: 14),

            // Weekday headings (Monday-first)
            Row(
              children: [
                for (final initial in hpDayInitials)
                  Expanded(
                    child: Center(
                      child: Text(
                        initial,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.mute,
                        ),
                      ),
                    ),
                  ),
              ],
            ),

            const SizedBox(height: 8),

            // The days, sliding with the finger.
            HpSlidePager<HpYearMonth>(
              controller: _slide,
              current: widget.month,
              prev: _prev,
              next: _next,
              compare: compareYearMonth,
              onSettled: widget.onMonthChanged,
              pageGap: hpMonthPageGap,
              pageBuilder: (context, m) => _buildGrid(context, _data(m)),
            ),

            if (widget.pickedFooter != null) ...[
              const SizedBox(height: 14),
              Divider(height: 1, color: tokens.line),
              const SizedBox(height: 12),
              widget.pickedFooter!,
            ],
          ],
        ),
      ),
    );
  }

  // Each day also takes taps in half the 6 dp gap around it, so a tap
  // between two days opens the nearer one (owner, 15 Dec). A row is as tall
  // as its tallest day (the today / picked ring adds 8 dp), so a day's own
  // slop reaches the row's edges; the row's slop keeps taps inside its half
  // of each gap.
  Widget _buildGrid(BuildContext context, HpCalendarMonth data) {
    // Always 6 rows so every month has identical height and swipes stay on
    // RenderSlidePager's paint-only fast path.
    const rowCount = 6;
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (var r = 0; r < rowCount; r++) ...[
          if (r > 0) const SizedBox(height: 6),
          HpHitSlop(
            slop: const EdgeInsets.symmetric(vertical: 3),
            child: Row(
              children: [
                for (var c = 0; c < 7; c++) ...[
                  if (c > 0) const SizedBox(width: 6),
                  Expanded(
                    child: HpHitSlop(
                      slop: const EdgeInsets.symmetric(
                        horizontal: 3,
                        vertical: 12,
                      ),
                      child: _buildSlot(context, data, r * 7 + c - data.lead),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ],
    );
  }

  // Fixed 48 dp cell height in every state (empty, disabled, regular, today,
  // picked) so every 6-row month has identical height and RenderSlidePager
  // always stays on its paint-only fast path with zero mid-swipe relayouts.
  static const double _slotHeight = 48.0;

  Widget _buildSlot(BuildContext context, HpCalendarMonth data, int cellIndex) {
    final tokens = context.hp;
    if (cellIndex < 0 || cellIndex >= data.cells.length) {
      return const SizedBox(height: _slotHeight);
    }
    final cell = data.cells[cellIndex];
    if (!cell.interactive) {
      return Semantics(
        label: cell.semanticLabel,
        enabled: false,
        excludeSemantics: true,
        child: SizedBox(
          height: _slotHeight,
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 2),
            child: Container(
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(10),
                border: cell.isFuture
                    ? Border.all(color: tokens.line, width: 1.5)
                    : null,
              ),
              alignment: Alignment.center,
              child: Text(
                '${cell.dayOfMonth}',
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: cell.isFuture
                      ? tokens.mute
                      : tokens.mute.withValues(alpha: 0.65),
                  tabular: true,
                ),
              ),
            ),
          ),
        ),
      );
    }

    final selected = widget.pickedDay == cell.day;
    final hasScore = cell.score != null;
    final Color bg;
    final Color fg;
    if (hasScore) {
      bg = hpStatsCellFill(tokens, cell.score!);
      fg = hpStatsCellText(tokens, bg, isZero: cell.score! <= 0);
    } else if (cell.shade >= 0) {
      bg = tokens.calShade(cell.shade);
      fg = tokens.calShadeText(cell.shade);
    } else {
      bg = tokens.isGlass ? Colors.transparent : tokens.bg;
      fg = tokens.ink;
    }

    final innerBox = Container(
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(cell.isToday || selected ? 8 : 10),
        border: cell.outlined && !cell.isToday && !selected
            ? Border.all(color: tokens.line2, width: 1.5)
            : null,
      ),
      alignment: Alignment.center,
      child: FittedBox(
        fit: BoxFit.scaleDown,
        child: Text(
          '${cell.dayOfMonth}',
          style: HpType.body(
            14,
            weight: FontWeight.w700,
            color: fg,
            tabular: true,
          ),
        ),
      ),
    );

    final Widget cellBox = cell.isToday || selected
        ? Container(
            height: _slotHeight,
            padding: const EdgeInsets.all(2),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(12),
              border: Border.all(
                color: selected ? tokens.acc : tokens.ink,
                width: 2.0,
              ),
            ),
            child: innerBox,
          )
        : SizedBox(
            height: _slotHeight,
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 2),
              child: innerBox,
            ),
          );

    // Lightweight Semantics + GestureDetector avoids creating 62 per-cell
    // AnimationControllers on Drag Frame 1 of swiping the Stats calendar.
    return Semantics(
      container: true,
      button: true,
      selected: selected,
      label: cell.semanticLabel,
      excludeSemantics: true,
      child: GestureDetector(
        key: ValueKey('hp-stats-day-${cell.day}'),
        behavior: HitTestBehavior.opaque,
        onTap: () => widget.onPick(cell.day),
        child: cellBox,
      ),
    );
  }
}

/// Sliding pill segmented control for 7 / 30 / 90 days in the 4-theme design.
class HpRangeSegmented extends StatelessWidget {
  const HpRangeSegmented({
    super.key,
    required this.value,
    required this.onChanged,
  });

  final int value;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    return HpSegmented<int>(
      value: value,
      onChanged: onChanged,
      options: [
        for (final r in statsRanges)
          HpSegmentOption<int>(
            value: r,
            semanticLabel: '$r days',
            child: Text('$r days', maxLines: 1),
          ),
      ],
    );
  }
}

/// Adaptive daily score line colour (`≥ 4.5:1` on `--card` across all 4 themes).
Color _dailyLineColor(HpTokens tokens) =>
    tokens.isDark ? const Color(0xFF9E9EA8) : const Color(0xFF6B6B76);

/// Custom Trends chart card with daily line (gaps + lone dots), orange
/// 7-day average line + tint fill, draw-in animation, and touch/drag read-out.
class HpTrendChartCard extends StatefulWidget {
  const HpTrendChartCard({
    super.key,
    required this.series,
    required this.today,
    required this.range,
  });

  final List<TrendRow> series;
  final String today;
  final int range;

  @override
  State<HpTrendChartCard> createState() => _HpTrendChartCardState();
}

class _HpTrendChartCardState extends State<HpTrendChartCard>
    with SingleTickerProviderStateMixin {
  late final AnimationController _draw = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 650),
  );
  int? _touchedIndex;

  /// The day that was already read out when the current press began, so a
  /// tap on the same day clears the read-out (a drag never does).
  int? _indexAtPressStart;

  @override
  void initState() {
    super.initState();
    _draw.forward();
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (hpNoMotion(context)) _draw.value = 1;
  }

  @override
  void didUpdateWidget(covariant HpTrendChartCard old) {
    super.didUpdateWidget(old);
    if (widget.range != old.range) {
      _touchedIndex = null;
      if (hpNoMotion(context)) {
        _draw.value = 1;
      } else {
        _draw.forward(from: 0);
      }
    }
  }

  @override
  void dispose() {
    _draw.dispose();
    super.dispose();
  }

  void _handleTouch(double localX, double chartWidth) {
    if (widget.series.isEmpty) return;
    const leftPad = 46.0;
    const rightPad = 8.0;
    final usable = math.max(1.0, chartWidth - leftPad - rightPad);
    final frac = ((localX - leftPad) / usable).clamp(0.0, 1.0);
    final idx = (frac * (widget.series.length - 1)).round();
    if (idx != _touchedIndex) setState(() => _touchedIndex = idx);
  }

  void _clearTouch() {
    if (_touchedIndex != null) setState(() => _touchedIndex = null);
  }

  /// TalkBack's adjust gestures: step the read-out one day later (+1) or
  /// earlier (-1); the first step starts at the newest day.
  void _step(int delta) {
    final n = widget.series.length;
    if (n == 0) return;
    final from = _touchedIndex;
    final next = from == null ? n - 1 : (from + delta).clamp(0, n - 1);
    if (next != from) setState(() => _touchedIndex = next);
  }

  String _readout(TrendRow r) =>
      '${dateWithMonthLabel(r.day, widget.today)}: daily '
      '${r.score == null ? 'not logged' : '${r.score}%'}, 7-day average '
      '${r.avg7 == null ? 'none' : '${r.avg7}%'}';

  String _summary() {
    final scores = [
      for (final r in widget.series)
        if (r.score != null) r.score!,
    ];
    final average = scores.isEmpty
        ? null
        : (scores.reduce((a, b) => a + b) / scores.length).round();
    final latest = widget.series.lastWhere(
      (r) => r.score != null,
      orElse: () => widget.series.last,
    );
    return 'Daily score, last ${widget.range} days. '
        '${average == null ? 'No scores yet.' : 'Average $average%.'} '
        '${latest.score == null ? '' : 'Latest ${latest.score}% on ${dateWithMonthLabel(latest.day, widget.today)}.'} '
        'Swipe up or down to read each day.';
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final dailyColor = _dailyLineColor(tokens);
    final series = widget.series;
    final hasData = series.any((r) => r.score != null);
    final touched =
        hasData && _touchedIndex != null && _touchedIndex! < series.length
        ? series[_touchedIndex!]
        : null;
    final radius = BorderRadius.circular(24);

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 18, 16, 14),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 2),
              child: Text(
                'Daily score — last ${widget.range} days',
                style: HpType.display(
                  20,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                  letterSpacing: -0.3,
                ),
              ),
            ),
            const SizedBox(height: 12),
            if (!hasData)
              Padding(
                key: const ValueKey('hp-trend-empty'),
                padding: const EdgeInsets.symmetric(
                  horizontal: 2,
                  vertical: 20,
                ),
                child: Text(
                  'Trends appear after your first full day',
                  style: HpType.body(
                    15,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              )
            else ...[
              LayoutBuilder(
                builder: (context, constraints) {
                  final w = constraints.maxWidth;
                  return TapRegion(
                    onTapOutside: (_) => _clearTouch(),
                    child: Semantics(
                      container: true,
                      excludeSemantics: true,
                      label: _summary(),
                      value: touched == null ? null : _readout(touched),
                      liveRegion: touched != null,
                      increasedValue: _touchedIndex == null
                          ? null
                          : _readout(
                              series[math.min(
                                _touchedIndex! + 1,
                                series.length - 1,
                              )],
                            ),
                      decreasedValue: _touchedIndex == null
                          ? null
                          : _readout(series[math.max(_touchedIndex! - 1, 0)]),
                      onIncrease: () => _step(1),
                      onDecrease: () => _step(-1),
                      child: GestureDetector(
                        behavior: HitTestBehavior.opaque,
                        onTapDown: (d) {
                          _indexAtPressStart = _touchedIndex;
                          _handleTouch(d.localPosition.dx, w);
                        },
                        onTap: () {
                          if (_indexAtPressStart != null &&
                              _indexAtPressStart == _touchedIndex) {
                            _clearTouch();
                          }
                        },
                        onHorizontalDragStart: (d) =>
                            _handleTouch(d.localPosition.dx, w),
                        onHorizontalDragUpdate: (d) =>
                            _handleTouch(d.localPosition.dx, w),
                        // Its own layer: drawing the line in, or moving the
                        // touch read-out, repaints the chart only.
                        child: RepaintBoundary(
                          child: AnimatedBuilder(
                            animation: _draw,
                            builder: (context, _) => CustomPaint(
                              key: ValueKey('hp-trend-chart-${widget.range}'),
                              size: Size(w, 204),
                              painter: _TrendPainter(
                                series: series,
                                range: widget.range,
                                progress: HpCurves.easeOut.transform(
                                  _draw.value,
                                ),
                                touchedIndex: _touchedIndex,
                                tokens: tokens,
                                dailyColor: dailyColor,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  );
                },
              ),
              const SizedBox(height: 10),
              // Live legend / touch read-out
              ConstrainedBox(
                constraints: const BoxConstraints(minHeight: 40),
                child: touched != null
                    ? Wrap(
                        spacing: 14,
                        runSpacing: 6,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(
                            dateWithMonthLabel(touched.day, widget.today),
                            style: HpType.body(
                              14,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                            ),
                          ),
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 14,
                                height: 2,
                                color: dailyColor,
                              ),
                              const SizedBox(width: 6),
                              Flexible(
                                child: Text(
                                  'Daily ${touched.score == null ? '–' : '${touched.score}%'}',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: tokens.mute,
                                    tabular: true,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 14,
                                height: 3.5,
                                decoration: BoxDecoration(
                                  color: tokens.acc,
                                  borderRadius: BorderRadius.circular(2),
                                ),
                              ),
                              const SizedBox(width: 6),
                              Flexible(
                                child: Text(
                                  '7-day avg ${touched.avg7 == null ? '–' : '${touched.avg7}%'}',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: tokens.ink,
                                    tabular: true,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ],
                      )
                    : Wrap(
                        spacing: 16,
                        runSpacing: 6,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 18,
                                height: 3.5,
                                decoration: BoxDecoration(
                                  color: tokens.acc,
                                  borderRadius: BorderRadius.circular(2),
                                ),
                              ),
                              const SizedBox(width: 8),
                              Flexible(
                                child: Text(
                                  '7-day average',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: tokens.ink,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 18,
                                height: 2,
                                color: dailyColor,
                              ),
                              const SizedBox(width: 8),
                              Flexible(
                                child: Text(
                                  'Daily score',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: tokens.mute,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ],
                      ),
              ),
              if (touched == null) ...[
                const SizedBox(height: 2),
                Text(
                  'Touch the chart to read a day.',
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              ],
            ],
          ],
        ),
      ),
    );
  }
}

class _TrendPainter extends CustomPainter {
  const _TrendPainter({
    required this.series,
    required this.range,
    required this.progress,
    required this.touchedIndex,
    required this.tokens,
    required this.dailyColor,
  });

  final List<TrendRow> series;
  final int range;
  final double progress;
  final int? touchedIndex;
  final HpTokens tokens;
  final Color dailyColor;

  @override
  void paint(Canvas canvas, Size size) {
    const leftPad = 46.0;
    const rightPad = 8.0;
    const topPad = 10.0;
    const bottomY = 164.0;
    final usableW = math.max(1.0, size.width - leftPad - rightPad);
    final denom = math.max(1, series.length - 1);

    double xAt(int j) => leftPad + (j * usableW) / denom;
    double yAt(num v) =>
        bottomY - (v.clamp(0, 100) / 100.0) * (bottomY - topPad);

    final gridPaint = Paint()
      ..color = tokens.line
      ..strokeWidth = 1;

    final labelStyle = HpType.body(
      14,
      weight: FontWeight.w600,
      color: tokens.mute,
      tabular: true,
    );

    // Y gridlines & labels (100%, 75%, 50%, 25%, 0%)
    for (final v in const [0, 25, 50, 75, 100]) {
      final y = yAt(v);
      canvas.drawLine(
        Offset(leftPad, y),
        Offset(size.width - rightPad, y),
        gridPaint,
      );
      final tp = TextPainter(
        text: TextSpan(text: '$v%', style: labelStyle),
        textDirection: TextDirection.ltr,
      )..layout();
      tp.paint(canvas, Offset(0, y - tp.height / 2));
    }

    // X ticks (always show date + month)
    if (series.isNotEmpty) {
      const nx = 4;
      for (var q = 0; q < nx; q++) {
        final idx = ((q * (series.length - 1)) / math.max(1, nx - 1)).round();
        final day = series[idx].day;
        final label = shortDateLabel(day);
        final tp = TextPainter(
          text: TextSpan(text: label, style: labelStyle),
          textDirection: TextDirection.ltr,
        )..layout();
        final x = xAt(idx);
        double dx;
        if (q == 0) {
          dx = x;
        } else if (q == nx - 1) {
          dx = x - tp.width;
        } else {
          dx = x - tp.width / 2;
        }
        tp.paint(
          canvas,
          Offset(dx.clamp(leftPad - 4, size.width - tp.width), bottomY + 12),
        );
      }
    }

    if (series.isEmpty) return;

    // Clip horizontally by draw-in progress
    canvas.save();
    canvas.clipRect(
      Rect.fromLTRB(
        leftPad - 6,
        0,
        leftPad + usableW * progress + 6,
        bottomY + 6,
      ),
    );

    // Build 7-day average points
    final avgPoints = <Offset>[];
    for (var j = 0; j < series.length; j++) {
      final v = series[j].avg7;
      if (v != null) avgPoints.add(Offset(xAt(j), yAt(v)));
    }
    if (avgPoints.length > 1) {
      final avgPath = Path()..moveTo(avgPoints.first.dx, avgPoints.first.dy);
      for (var i = 1; i < avgPoints.length; i++) {
        avgPath.lineTo(avgPoints[i].dx, avgPoints[i].dy);
      }
      final areaPath = Path.from(avgPath)
        ..lineTo(avgPoints.last.dx, bottomY)
        ..lineTo(avgPoints.first.dx, bottomY)
        ..close();
      canvas.drawPath(
        areaPath,
        Paint()
          ..color = tokens.acc.withValues(
            alpha: (tokens.isDark ? 0.16 : 0.12) * progress,
          ),
      );
    }

    // Daily score segments & lone dots (always drawn, even for 1 full day)
    final dailyPaint = Paint()
      ..color = dailyColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.8
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;
    final dotPaint = Paint()..color = dailyColor;
    var seg = <Offset>[];
    void flush() {
      if (seg.length > 1) {
        final p = Path()..moveTo(seg.first.dx, seg.first.dy);
        for (var i = 1; i < seg.length; i++) {
          p.lineTo(seg[i].dx, seg[i].dy);
        }
        canvas.drawPath(p, dailyPaint);
      } else if (seg.length == 1) {
        canvas.drawCircle(seg.first, 3, dotPaint);
      }
      seg = [];
    }

    for (var j = 0; j < series.length; j++) {
      final s = series[j].score;
      if (s == null) {
        flush();
      } else {
        seg.add(Offset(xAt(j), yAt(s)));
      }
    }
    flush();

    // Thick orange 7-day rolling average (line for 2+ points, dot for 1 point)
    if (avgPoints.length > 1) {
      final avgPath = Path()..moveTo(avgPoints.first.dx, avgPoints.first.dy);
      for (var i = 1; i < avgPoints.length; i++) {
        avgPath.lineTo(avgPoints[i].dx, avgPoints[i].dy);
      }
      canvas.drawPath(
        avgPath,
        Paint()
          ..color = tokens.acc
          ..style = PaintingStyle.stroke
          ..strokeWidth = 3.2
          ..strokeCap = StrokeCap.round
          ..strokeJoin = StrokeJoin.round,
      );
    } else if (avgPoints.length == 1) {
      canvas.drawCircle(avgPoints.first, 4, Paint()..color = tokens.acc);
    }

    canvas.restore();

    // Touch crosshair & dots
    if (touchedIndex != null && touchedIndex! < series.length) {
      final row = series[touchedIndex!];
      final hx = xAt(touchedIndex!);
      final dashPaint = Paint()
        ..color = tokens.ink
        ..strokeWidth = 1.5;
      for (var y = topPad; y < bottomY; y += 7) {
        canvas.drawLine(
          Offset(hx, y),
          Offset(hx, math.min(bottomY, y + 3.5)),
          dashPaint,
        );
      }
      final dotInner = tokens.isDark ? tokens.bg : Colors.white;
      if (row.score != null) {
        final hy = yAt(row.score!);
        canvas.drawCircle(Offset(hx, hy), 5, Paint()..color = dotInner);
        canvas.drawCircle(
          Offset(hx, hy),
          5,
          Paint()
            ..color = dailyColor
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2,
        );
      }
      if (row.avg7 != null) {
        final hy = yAt(row.avg7!);
        canvas.drawCircle(Offset(hx, hy), 6, Paint()..color = dotInner);
        canvas.drawCircle(
          Offset(hx, hy),
          6,
          Paint()
            ..color = tokens.acc
            ..style = PaintingStyle.stroke
            ..strokeWidth = 3,
        );
      }
    }
  }

  @override
  bool shouldRepaint(_TrendPainter old) =>
      old.series != series ||
      old.range != range ||
      old.progress != progress ||
      old.touchedIndex != touchedIndex ||
      old.tokens.id != tokens.id ||
      old.dailyColor != dailyColor;
}
