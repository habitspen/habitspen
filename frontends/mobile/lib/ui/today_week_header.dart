import 'dart:io' show Platform;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../core/dates.dart';
import '../data/device_feedback.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'today_celebration.dart';
import 'today_view.dart';

/// Whether continuous ambient loops run (real devices: yes; widget tests: off
/// unless forced so `pumpAndSettle()` finishes cleanly after finite motion).
@visibleForTesting
bool hpForceAmbientLoopsForTest = false;

bool hpRunAmbientLoops(BuildContext context) {
  if (hpNoMotion(context)) return false;
  if (hpForceAmbientLoopsForTest) return true;
  return !Platform.environment.containsKey('FLUTTER_TEST');
}

/// Today header (`Dec.` with a rolling month change, optional `Today` pill,
/// raised `44 dp` Calendar toggle, `56 dp` animated `HpScoreRingCelebration`),
/// the 7-day week strip that follows the finger like a carousel (gold crowns
/// on exact 100% days), the month calendar it unfolds into (months slide with
/// the finger; tapping a day keeps it open), and the `U2` future notice.
class TodayWeekHeader extends StatefulWidget {
  const TodayWeekHeader({
    super.key,
    required this.today,
    required this.selectedDay,
    required this.weekOffset,
    this.minOffset = minWeekOffset,
    this.maxOffset = maxWeekOffset,
    required this.bars,
    required this.barsForWeek,
    required this.selectedIndex,
    required this.earliestMonth,
    required this.score,
    required this.scoreEmpty,
    required this.perfect,
    required this.isToday,
    required this.isFuture,
    required this.celebrations,
    required this.celebrateLive,
    required this.celebrationsEnabled,
    required this.streak,
    required this.onSelectDay,
    required this.onPickDate,
    required this.onChangeWeek,
    required this.onJumpToday,
  });

  final String today;
  final String selectedDay;
  final int weekOffset;
  final int minOffset;
  final int maxOffset;

  /// The shown week's bars (with the selected day's live score).
  final List<WeekBarData> bars;

  /// Bars for another week, drawn while it slides in.
  final List<WeekBarData> Function(int weekOffset) barsForWeek;
  final int selectedIndex;
  final HpYearMonth earliestMonth;
  final double score;
  final bool scoreEmpty;
  final bool perfect;
  final bool isToday;
  final bool isFuture;
  final int celebrations;
  final bool celebrateLive;
  final bool celebrationsEnabled;
  final int streak;
  final ValueChanged<int> onSelectDay;
  final ValueChanged<String> onPickDate;

  /// A swipe came to rest on another week.
  final ValueChanged<int> onChangeWeek;
  final VoidCallback onJumpToday;

  @override
  State<TodayWeekHeader> createState() => _TodayWeekHeaderState();
}

class _TodayWeekHeaderState extends State<TodayWeekHeader>
    with TickerProviderStateMixin {
  bool _calendarOpen = false;
  late HpYearMonth _viewMonth;
  int _titleSlideDir = 1; // +1 newer month, -1 older month

  /// Whether the week strip glides to a week chosen elsewhere: only on the
  /// way back to today (the Today pill, or tapping the Today tab); other days
  /// opened from elsewhere (Stats, a habit page, midnight) are just shown.
  bool _weekGlide = false;

  final _monthSlide = HpSlideController<HpYearMonth>();
  final ValueNotifier<String?> _pressedCalDay = ValueNotifier<String?>(null);

  /// The strip / calendar box, and the height it grows or shrinks from.
  final _revealKey = GlobalKey();
  double? _revealFrom;

  /// Fades and lifts the opened month in (60 ms delay + 300 ms).
  late final AnimationController _calReveal = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 360),
    value: 0.0,
  );
  late final CurvedAnimation _calRevealCurve = CurvedAnimation(
    parent: _calReveal,
    curve: const Interval(60 / 360, 1.0, curve: HpCurves.easeSlide),
  );

  /// Unfolds / folds the height between the strip and the calendar.
  late final AnimationController _calResize = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 400),
    value: 1.0,
  );

  String _headerAnchorDay(TodayWeekHeader w) {
    if (w.selectedIndex >= 0 || w.bars.length < 4) return w.selectedDay;
    return w.bars[3].day;
  }

  @override
  void initState() {
    super.initState();
    final d = parseDay(_headerAnchorDay(widget));
    _viewMonth = (year: d.year, month: d.month);
  }

  @override
  void didUpdateWidget(covariant TodayWeekHeader old) {
    super.didUpdateWidget(old);
    if (widget.selectedDay != old.selectedDay) {
      _weekGlide = widget.selectedDay == widget.today;
    } else if (widget.weekOffset != old.weekOffset) {
      _weekGlide = widget.weekOffset == 0 && widget.selectedDay == widget.today;
    }
    final oldAnchor = _headerAnchorDay(old);
    final newAnchor = _headerAnchorDay(widget);
    if (newAnchor != oldAnchor) {
      final oldD = parseDay(oldAnchor);
      final newD = parseDay(newAnchor);
      if (oldD.year != newD.year || oldD.month != newD.month) {
        _titleSlideDir =
            compareYearMonth(
                  (year: newD.year, month: newD.month),
                  (year: oldD.year, month: oldD.month),
                ) >=
                0
            ? 1
            : -1;
        if (!_calendarOpen) {
          _viewMonth = (year: newD.year, month: newD.month);
        }
      }
    }
  }

  @override
  void dispose() {
    _calRevealCurve.dispose();
    _calReveal.dispose();
    _calResize.dispose();
    _monthSlide.dispose();
    _pressedCalDay.dispose();
    super.dispose();
  }

  HpYearMonth? _prevMonth(HpYearMonth m) {
    final p = shiftYearMonth(m.year, m.month, -1);
    return compareYearMonth(p, widget.earliestMonth) < 0 ? null : p;
  }

  HpYearMonth? _nextMonth(HpYearMonth m) {
    final n = shiftYearMonth(m.year, m.month, 1);
    return compareYearMonth(n, latestAllowedMonth) > 0 ? null : n;
  }

  void _toggleCalendar() {
    final box = _revealKey.currentContext?.findRenderObject() as RenderBox?;
    final opening = !_calendarOpen;
    setState(() {
      _calendarOpen = opening;
      _revealFrom = box != null && box.hasSize ? box.size.height : null;
      if (opening) {
        final d = parseDay(widget.selectedDay);
        _viewMonth = (year: d.year, month: d.month);
      }
    });
    if (hpNoMotion(context)) {
      _calReveal.value = opening ? 1.0 : 0.0;
      _calResize.value = 1.0;
      return;
    }
    _calResize.forward(from: 0.0);
    if (opening) {
      _calReveal.forward(from: 0.0);
    } else {
      _calReveal.value = 0.0;
    }
  }

  void _stepMonth(int delta) {
    final next = delta < 0 ? _prevMonth(_viewMonth) : _nextMonth(_viewMonth);
    if (next == null) return;
    setState(() => _viewMonth = next);
  }

  void _jumpToday() {
    _weekGlide = true;
    if (_calendarOpen) {
      final t = parseDay(widget.today);
      setState(() => _viewMonth = (year: t.year, month: t.month));
    }
    widget.onJumpToday();
  }

  /// The day a week shows picked while it slides in: only the week that
  /// actually contains [widget.selectedDay] highlights a day; other weeks
  /// stay unselected until the user taps a day.
  int _selectedIndexFor(int offset) {
    if (offset == widget.weekOffset) return widget.selectedIndex;
    if (offset == weekOffsetFor(widget.today, widget.selectedDay)) {
      return weekdayIndex(widget.selectedDay);
    }
    return -1;
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final headerDay = _headerAnchorDay(widget);
    final monthShortText = shortMonthName(headerDay);
    final headerDate = parseDay(headerDay);
    final showTodayPill =
        widget.selectedDay != widget.today || widget.weekOffset != 0;
    final screenW = MediaQuery.sizeOf(context).width;
    final textScale = MediaQuery.textScalerOf(context).scale(14) / 14.0;
    final wrapTodayPill = showTodayPill && (screenW < 320 || textScale > 1.35);
    final titleKey = ValueKey('month-${headerDate.year}-${headerDate.month}');

    final todayPill = HpPillButton(
      key: const ValueKey('hp-today-jump-pill'),
      label: 'Today',
      variant: HpPillVariant.reversed,
      minHeight: 36,
      padding: EdgeInsets.symmetric(
        horizontal: screenW < 380 ? 12 : 14,
        vertical: 6,
      ),
      semanticLabel: 'Back to today',
      onTap: _jumpToday,
    );

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // Top header: short month + orange "." | [Today] | Calendar | 56dp Score ring
        HpTabHeader(
          title: FittedBox(
            fit: BoxFit.scaleDown,
            alignment: Alignment.centerLeft,
            child: ClipRect(
              child: AnimatedSwitcher(
                duration: noMotion
                    ? Duration.zero
                    : const Duration(milliseconds: 340),
                layoutBuilder: (currentChild, previousChildren) => Stack(
                  alignment: Alignment.centerLeft,
                  children: [...previousChildren, ?currentChild],
                ),
                // A month change rolls: the old name rises out and is gone by
                // halfway, then the new one rises in (falls, going back), so
                // the two never show on top of each other.
                transitionBuilder: (child, animation) {
                  if (noMotion) return child;
                  final incoming = child.key == titleKey;
                  return AnimatedBuilder(
                    animation: animation,
                    child: child,
                    builder: (context, c) {
                      final v = animation.value;
                      final double opacity;
                      final double dy;
                      if (incoming) {
                        final p = HpCurves.easeSlide.transform(
                          ((v - 0.4) / 0.6).clamp(0.0, 1.0),
                        );
                        opacity = p;
                        dy = _titleSlideDir * 14.0 * (1 - p);
                      } else {
                        final p = Curves.easeIn.transform(
                          ((1 - v) / 0.5).clamp(0.0, 1.0),
                        );
                        opacity = 1 - p;
                        dy = -_titleSlideDir * 14.0 * p;
                      }
                      return Opacity(
                        opacity: opacity,
                        child: Transform.translate(
                          offset: Offset(0, dy),
                          child: c,
                        ),
                      );
                    },
                  );
                },
                child: HpPageTitle(
                  monthShortText,
                  key: titleKey,
                  fontSize: 40,
                  letterSpacing: -0.8,
                  maxLines: 1,
                ),
              ),
            ),
          ),
          trailing: [
            const SizedBox(width: 8),
            if (showTodayPill && !wrapTodayPill) ...[
              todayPill,
              const SizedBox(width: 4),
            ],
            HpCircleButton(
              key: const ValueKey('hp-today-cal-toggle'),
              icon: HpIconName.calendarMonth,
              size: 44,
              iconSize: 21,
              raised: true,
              active: _calendarOpen,
              semanticLabel: _calendarOpen
                  ? 'Close month calendar'
                  : 'Open month calendar',
              onTap: _toggleCalendar,
            ),
            const SizedBox(width: 8),
            HpScoreRingCelebration(
              score: widget.score,
              empty: widget.scoreEmpty,
              perfect: widget.perfect,
              isToday: widget.isToday,
              celebrations: widget.celebrations,
              live: widget.celebrateLive,
              celebrationsEnabled: widget.celebrationsEnabled,
              streak: widget.streak,
              semanticLabel: widget.isFuture
                  ? 'Not started yet'
                  : widget.scoreEmpty
                  ? 'No habits due'
                  : 'Daily score ${widget.score.round()} percent',
            ),
          ],
        ),

        if (wrapTodayPill) ...[
          const SizedBox(height: 6),
          Align(alignment: Alignment.centerLeft, child: todayPill),
        ],

        const SizedBox(height: 16),

        // The week strip unfolds into the month calendar (400 ms). Once open,
        // the box is exactly as tall as the calendar, so it follows a month
        // swipe's height at once.
        HpHeightReveal(
          key: _revealKey,
          progress: _calResize,
          from: noMotion ? null : _revealFrom,
          child: _calendarOpen
              ? _buildMonthCalendar(context, tokens, noMotion)
              : _buildWeekStrip(),
        ),

        // U2: Future days show a calm preview banner and lock inputs; past days stay editable.
        if (widget.isFuture) ...[
          const SizedBox(height: 12),
          Container(
            key: const ValueKey('hp-future-banner'),
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: BorderRadius.circular(14),
              border: Border.all(color: tokens.hairBorder),
            ),
            child: Text(
              'Future days are view-only previews.',
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: tokens.mute,
              ),
            ),
          ),
        ],
      ],
    );
  }

  Widget _buildWeekStrip() {
    return HpSlidePager<int>(
      key: const ValueKey('hp-week-strip'),
      current: widget.weekOffset,
      prev: (o) => o - 1 >= widget.minOffset ? o - 1 : null,
      next: (o) => o + 1 <= widget.maxOffset ? o + 1 : null,
      compare: (a, b) => a.compareTo(b),
      glideChanges: _weekGlide,
      prevActionLabel: 'Previous week',
      nextActionLabel: 'Next week',
      onSettled: widget.onChangeWeek,
      pageBuilder: (context, offset) {
        final bars = offset == widget.weekOffset
            ? widget.bars
            : widget.barsForWeek(offset);
        final selected = _selectedIndexFor(offset);
        return TodayWeekStripRow(
          key: ValueKey('hp-week-$offset'),
          bars: bars,
          selectedIndex: selected,
          animateCrown: offset == widget.weekOffset,
          onSelectDay: (i) {
            DeviceFeedback.tick(enabled: hpHapticsOn(context));
            if (offset == widget.weekOffset) {
              widget.onSelectDay(i);
            } else {
              widget.onPickDate(bars[i].day);
            }
          },
        );
      },
    );
  }

  Widget _buildMonthCalendar(
    BuildContext context,
    HpTokens tokens,
    bool noMotion,
  ) {
    final canPrev = _prevMonth(_viewMonth) != null;
    final canNext = _nextMonth(_viewMonth) != null;

    // FadeTransition + RepaintBoundary composites the unfolding calendar as
    // one GPU texture instead of allocating a full-calendar Opacity saveLayer
    // on every frame.
    return FadeTransition(
      opacity: noMotion
          ? const AlwaysStoppedAnimation<double>(1.0)
          : _calRevealCurve,
      child: AnimatedBuilder(
        animation: _calRevealCurve,
        builder: (context, child) {
          final t = noMotion ? 1.0 : _calRevealCurve.value;
          return Transform.translate(
            offset: Offset(0, 8.0 * (1.0 - t)),
            child: child,
          );
        },
        child: RepaintBoundary(
          child: Column(
            key: const ValueKey('hp-month-calendar'),
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Prev / Month Year / Next
              Row(
                children: [
                  HpCircleButton(
                    key: const ValueKey('hp-cal-prev'),
                    icon: HpIconName.cl,
                    size: 40,
                    iconSize: 18,
                    raised: true,
                    nudge: HpCircleNudge.left,
                    enabled: canPrev,
                    semanticLabel: 'Previous month',
                    onTap: canPrev ? () => _stepMonth(-1) : null,
                  ),
                  Expanded(
                    child: HpSlideLabel<HpYearMonth>(
                      controller: _monthSlide,
                      fallback: _viewMonth,
                      builder: (context, m) => Text(
                        monthYearLabel(m.year, m.month),
                        key: ValueKey('cal-${m.year}-${m.month}'),
                        textAlign: TextAlign.center,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: HpType.display(
                          18,
                          weight: FontWeight.w600,
                          color: tokens.ink,
                        ),
                      ),
                    ),
                  ),
                  HpCircleButton(
                    key: const ValueKey('hp-cal-next'),
                    icon: HpIconName.cr,
                    size: 40,
                    iconSize: 18,
                    raised: true,
                    nudge: HpCircleNudge.right,
                    enabled: canNext,
                    semanticLabel: 'Next month',
                    onTap: canNext ? () => _stepMonth(1) : null,
                  ),
                ],
              ),
              const SizedBox(height: 12),

              // Mon–Sun column headers
              Row(
                children: [
                  for (final initial in hpDayInitials)
                    Expanded(
                      child: Center(
                        child: Text(
                          initial,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: 6),

              // The days: they follow the finger, and the next month slides in
              // beside them.
              HpSlidePager<HpYearMonth>(
                key: const ValueKey('hp-month-pager'),
                controller: _monthSlide,
                current: _viewMonth,
                prev: _prevMonth,
                next: _nextMonth,
                compare: compareYearMonth,
                onSettled: (m) => setState(() => _viewMonth = m),
                pageGap: hpMonthPageGap,
                pageBuilder: (context, m) {
                  final cells = monthCalendarCells(m.year, m.month);
                  // Always 6 rows so every month has identical height and swipes
                  // stay on RenderSlidePager's paint-only fast path.
                  const displayRows = 6;
                  return Column(
                    key: ValueKey('cal-grid-${m.year}-${m.month}'),
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      for (var r = 0; r < displayRows; r++)
                        Row(
                          children: [
                            for (var c = 0; c < 7; c++)
                              Expanded(
                                child: _MonthDayCell(
                                  day: r * 7 + c < cells.length
                                      ? cells[r * 7 + c]
                                      : null,
                                  today: widget.today,
                                  selectedDay: widget.selectedDay,
                                  pressedDay: _pressedCalDay,
                                  onPick: (picked) {
                                    DeviceFeedback.tick(
                                      enabled: hpHapticsOn(context),
                                    );
                                    widget.onPickDate(picked);
                                  },
                                ),
                              ),
                          ],
                        ),
                    ],
                  );
                },
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Presentational 7-day week strip shared by [TodayWeekHeader] and the welcome
/// preview. Renders a sliding rounded vertical pill covering both the weekday
/// letter and date number (with gold crowns sitting cleanly above), across
/// past, current, and future weeks. Pass [onSelectDay] as `null` for a
/// non-interactive display strip.
class TodayWeekStripRow extends StatefulWidget {
  const TodayWeekStripRow({
    super.key,
    required this.bars,
    required this.selectedIndex,
    this.animateCrown = true,
    this.onSelectDay,
  });

  final List<WeekBarData> bars;
  final int selectedIndex;
  final bool animateCrown;
  final ValueChanged<int>? onSelectDay;

  @override
  State<TodayWeekStripRow> createState() => _TodayWeekStripRowState();
}

class _TodayWeekStripRowState extends State<TodayWeekStripRow>
    with SingleTickerProviderStateMixin {
  /// Fade swap (owner, 18 Dec 2026): the old day's highlight fades out where it
  /// is while the new day's fades in with a slight grow; nothing slides.
  late final AnimationController _fade = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 180),
    value: 1.0,
  );
  late int _from = widget.selectedIndex;
  late int _to = widget.selectedIndex;

  @override
  void didUpdateWidget(covariant TodayWeekStripRow old) {
    super.didUpdateWidget(old);
    final next = widget.selectedIndex;
    if (next == _to) return;
    // Mid-fade taps start from whichever day was showing more.
    _from = _fade.value >= 0.5 ? _to : _from;
    _to = next;
    if (hpNoMotion(context)) {
      _fade.value = 1.0;
    } else {
      _fade.forward(from: 0.0);
    }
  }

  @override
  void dispose() {
    _fade.dispose();
    super.dispose();
  }

  double _weight(int i, double t) {
    if (i == _to) return _from == _to ? 1.0 : t;
    if (i == _from) return 1.0 - t;
    return 0.0;
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final count = widget.bars.length;
    if (count == 0) return const SizedBox.shrink();

    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        // Gold crown row above the focus pill
        Row(
          children: [
            for (var i = 0; i < count; i++)
              Expanded(
                child: SizedBox(
                  height: 16,
                  child: widget.animateCrown
                      ? _AnimatedWeekCrown(
                          day: widget.bars[i].day,
                          visible: widget.bars[i].perfect,
                          color: tokens.gold,
                        )
                      : (widget.bars[i].perfect
                            ? Center(
                                child: HpCrownIcon(
                                  key: ValueKey(
                                    'hp-week-crown-${widget.bars[i].day}',
                                  ),
                                  size: 14,
                                  color: tokens.gold,
                                ),
                              )
                            : const SizedBox.shrink()),
                ),
              ),
          ],
        ),
        const SizedBox(height: 4),
        // Each day draws its own highlight; a new pick fades in place.
        AnimatedBuilder(
          animation: _fade,
          builder: (context, _) {
            final t = Curves.easeOut.transform(_fade.value);
            return Row(
              children: [
                for (var i = 0; i < count; i++)
                  Expanded(
                    child: TodayWeekDayCell(
                      bar: widget.bars[i],
                      selected: i == widget.selectedIndex,
                      activeWeight: _weight(i, t),
                      showCrown: false,
                      animateCrown: widget.animateCrown,
                      onTap: widget.onSelectDay == null
                          ? null
                          : () => widget.onSelectDay!(i),
                    ),
                  ),
              ],
            );
          },
        ),
      ],
    );
  }
}

/// One day column in [TodayWeekStripRow]: weekday initial and day number inside
/// a `42×54` rounded pill slot (with optional gold crown when rendered
/// standalone).
class TodayWeekDayCell extends StatelessWidget {
  const TodayWeekDayCell({
    super.key,
    required this.bar,
    required this.selected,
    this.activeWeight,
    this.showCrown = true,
    this.animateCrown = true,
    this.onTap,
  });

  final WeekBarData bar;
  final bool selected;
  final double? activeWeight;
  final bool showCrown;
  final bool animateCrown;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final selFill = tokens.isDark ? tokens.rev : tokens.hov;
    final selText = tokens.isDark ? tokens.revi : tokens.ink;
    final selInitial = tokens.isDark
        ? tokens.revi.withValues(alpha: 0.78)
        : tokens.ink.withValues(alpha: 0.72);
    final w = (activeWeight ?? (selected ? 1.0 : 0.0)).clamp(0.0, 1.0);
    final initialColor = Color.lerp(tokens.mute, selInitial, w)!;
    final dateRestColor = bar.isFuture ? tokens.mute : tokens.ink;
    final dateColor = Color.lerp(dateRestColor, selText, w)!;

    final fading = activeWeight != null;
    final pillLabels = Container(
      width: 34,
      height: 54,
      padding: const EdgeInsets.symmetric(horizontal: 2, vertical: 4),
      decoration: BoxDecoration(
        color: !fading && selected ? selFill : Colors.transparent,
        borderRadius: BorderRadius.circular(17),
        border: !selected && bar.isToday && w < 0.5
            ? Border.all(color: tokens.acc, width: 1.5)
            : null,
      ),
      alignment: Alignment.center,
      child: FittedBox(
        fit: BoxFit.scaleDown,
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              bar.initial,
              maxLines: 1,
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: initialColor,
                height: 1.1,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              '${bar.dateNum}',
              maxLines: 1,
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                tabular: true,
                color: dateColor,
                height: 1.0,
              ),
            ),
          ],
        ),
      ),
    );

    // The fading highlight sits behind the letters: it fades and grows a
    // touch (0.92 → 1.0) on the new day and fades out on the old one.
    final pill = fading && w > 0.0
        ? Stack(
            alignment: Alignment.center,
            children: [
              Positioned.fill(
                child: IgnorePointer(
                  child: Opacity(
                    opacity: w,
                    child: Transform.scale(
                      scale: 0.92 + 0.08 * w,
                      child: DecoratedBox(
                        key: selected
                            ? const ValueKey('hp-week-focus-pill')
                            : null,
                        decoration: BoxDecoration(
                          color: selFill,
                          borderRadius: BorderRadius.circular(17),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              pillLabels,
            ],
          )
        : pillLabels;

    // Very narrow phones (< 42 dp per day) shrink the pill to the column;
    // elsewhere it keeps its size (scaleDown never grows it).
    final pillContent = FittedBox(fit: BoxFit.scaleDown, child: pill);

    final body = Padding(
      padding: const EdgeInsets.symmetric(vertical: 2),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (showCrown) ...[
            SizedBox(
              height: 16,
              child: animateCrown
                  ? _AnimatedWeekCrown(
                      day: bar.day,
                      visible: bar.perfect,
                      color: tokens.gold,
                    )
                  : (bar.perfect
                        ? Center(
                            child: HpCrownIcon(
                              key: ValueKey('hp-week-crown-${bar.day}'),
                              size: 14,
                              color: tokens.gold,
                            ),
                          )
                        : const SizedBox.shrink()),
            ),
            const SizedBox(height: 4),
          ],
          pillContent,
        ],
      ),
    );

    if (onTap == null) {
      return KeyedSubtree(
        key: ValueKey('hp-week-day-${bar.day}'),
        child: ExcludeSemantics(child: body),
      );
    }

    return HpPress(
      key: ValueKey('hp-week-day-${bar.day}'),
      pressedScale: 0.92,
      minTap: 48,
      semanticLabel: bar.semanticLabel,
      selected: selected,
      onTap: onTap,
      child: body,
    );
  }
}

class _AnimatedWeekCrown extends StatefulWidget {
  const _AnimatedWeekCrown({
    required this.day,
    required this.visible,
    required this.color,
  });

  final String day;
  final bool visible;
  final Color color;

  @override
  State<_AnimatedWeekCrown> createState() => _AnimatedWeekCrownState();
}

class _AnimatedWeekCrownState extends State<_AnimatedWeekCrown>
    with SingleTickerProviderStateMixin {
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 440),
    reverseDuration: const Duration(milliseconds: 240),
    value: widget.visible ? 1.0 : 0.0,
  );

  @override
  void didUpdateWidget(covariant _AnimatedWeekCrown old) {
    super.didUpdateWidget(old);
    if (widget.visible == old.visible) return;
    if (hpNoMotion(context)) {
      _ctrl.value = widget.visible ? 1.0 : 0.0;
    } else if (widget.visible) {
      _ctrl.forward();
    } else {
      _ctrl.reverse();
    }
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _ctrl,
      builder: (context, child) {
        final v = _ctrl.value;
        if (v <= 0.001 && !widget.visible) return const SizedBox.shrink();
        final isForward = _ctrl.status != AnimationStatus.reverse;
        final curved = isForward
            ? HpCurves.springTick.transform(v)
            : Curves.easeInCubic.transform(v);
        final scale = (0.3 + 0.7 * curved).clamp(0.0, 1.35);
        final opacity = (v * 1.4).clamp(0.0, 1.0);
        return Center(
          child: Opacity(
            opacity: opacity,
            child: Transform.scale(scale: scale, child: child),
          ),
        );
      },
      child: HpCrownIcon(
        key: widget.visible ? ValueKey('hp-week-crown-${widget.day}') : null,
        size: 14,
        color: widget.color,
      ),
    );
  }
}

class _MonthDayCell extends StatelessWidget {
  const _MonthDayCell({
    required this.day,
    required this.today,
    required this.selectedDay,
    required this.pressedDay,
    required this.onPick,
  });

  final String? day;
  final String today;
  final String selectedDay;
  final ValueNotifier<String?> pressedDay;
  final ValueChanged<String> onPick;

  @override
  Widget build(BuildContext context) {
    if (day == null) {
      return const SizedBox(height: 48);
    }
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final d = parseDay(day!);
    final isToday = day == today;
    final isSelected = day == selectedDay;
    final isFuture = day!.compareTo(today) > 0;
    final todayYear = parseDay(today).year;
    final yearSuffix = d.year != todayYear ? ', ${d.year}' : '';
    final label =
        '${hpMonthNames[d.month - 1]} ${d.day}$yearSuffix'
        '${isToday ? ', today' : ''}'
        '${isFuture ? ', future preview' : ''}';

    final selFill = tokens.isDark ? tokens.rev : tokens.hov;
    final selText = tokens.isDark ? tokens.revi : tokens.ink;

    final circle = AnimatedContainer(
      duration: noMotion ? Duration.zero : const Duration(milliseconds: 220),
      curve: HpCurves.easeSlide,
      width: 36,
      height: 36,
      decoration: BoxDecoration(
        color: isSelected ? selFill : Colors.transparent,
        shape: BoxShape.circle,
        border: !isSelected && isToday
            ? Border.all(color: tokens.acc, width: 1.5)
            : null,
      ),
      alignment: Alignment.center,
      child: FittedBox(
        fit: BoxFit.scaleDown,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 3),
          child: Text(
            '${d.day}',
            maxLines: 1,
            style: HpType.body(
              15,
              weight: isSelected || isToday ? FontWeight.w700 : FontWeight.w600,
              tabular: true,
              color: isSelected
                  ? selText
                  : isFuture
                  ? tokens.mute
                  : tokens.ink,
              height: 1.0,
            ),
          ),
        ),
      ),
    );

    return Semantics(
      container: true,
      button: true,
      label: label,
      selected: isSelected,
      excludeSemantics: true,
      child: GestureDetector(
        key: ValueKey('hp-cal-day-$day'),
        behavior: HitTestBehavior.opaque,
        onTapDown: (_) => pressedDay.value = day,
        onTapUp: (_) {
          if (pressedDay.value == day) pressedDay.value = null;
        },
        onTapCancel: () {
          if (pressedDay.value == day) pressedDay.value = null;
        },
        onTap: () => onPick(day!),
        child: SizedBox(
          height: 48,
          child: Center(
            child: ValueListenableBuilder<String?>(
              valueListenable: pressedDay,
              builder: (context, pressed, child) => AnimatedScale(
                scale: !noMotion && pressed == day ? 0.88 : 1.0,
                duration: noMotion
                    ? Duration.zero
                    : const Duration(milliseconds: 120),
                curve: HpCurves.easeOut,
                child: child,
              ),
              child: circle,
            ),
          ),
        ),
      ),
    );
  }
}
