import 'dart:io' show Platform;

import 'package:flutter/material.dart';

import '../core/dates.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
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

/// Today header (`Dec.` with animated month slide, optional `Today` pill,
/// raised `44 dp` Calendar toggle, `56 dp` animated
/// `HpScoreRingCelebration`), 7-column swipeable week strip with gold crowns
/// on exact 100% days, collapsible animated month calendar, and `U2` future
/// preview notice.
class TodayWeekHeader extends StatefulWidget {
  const TodayWeekHeader({
    super.key,
    required this.today,
    required this.selectedDay,
    required this.weekOffset,
    this.minOffset = minWeekOffset,
    required this.bars,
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
  final List<WeekBarData> bars;
  final int selectedIndex;
  final ({int year, int month}) earliestMonth;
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
  final ValueChanged<int> onChangeWeek;
  final VoidCallback onJumpToday;

  @override
  State<TodayWeekHeader> createState() => _TodayWeekHeaderState();
}

class _TodayWeekHeaderState extends State<TodayWeekHeader>
    with TickerProviderStateMixin {
  bool _calendarOpen = false;
  late ({int year, int month}) _viewMonth;
  int _monthSlideDir = 1; // +1 forward, -1 backward
  int _titleSlideDir = 1; // +1 newer month, -1 older month

  double _dragStartX = 0;
  bool _swipedThisGesture = false;

  late final AnimationController _calReveal = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 360),
    value: 0.0,
  );

  @override
  void initState() {
    super.initState();
    final d = parseDay(widget.selectedDay);
    _viewMonth = (year: d.year, month: d.month);
  }

  @override
  void didUpdateWidget(covariant TodayWeekHeader old) {
    super.didUpdateWidget(old);
    if (widget.selectedDay != old.selectedDay) {
      final oldD = parseDay(old.selectedDay);
      final newD = parseDay(widget.selectedDay);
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
    _calReveal.dispose();
    super.dispose();
  }

  ({int year, int month}) get _latestMonth {
    final t = parseDay(widget.today);
    final s = parseDay(widget.selectedDay);
    final tm = (year: t.year, month: t.month);
    final sm = (year: s.year, month: s.month);
    return compareYearMonth(sm, tm) > 0 ? sm : tm;
  }

  void _toggleCalendar() {
    final opening = !_calendarOpen;
    setState(() {
      _calendarOpen = opening;
      if (opening) {
        final d = parseDay(widget.selectedDay);
        _viewMonth = (year: d.year, month: d.month);
      }
    });
    if (opening) {
      if (hpNoMotion(context)) {
        _calReveal.value = 1.0;
      } else {
        _calReveal.forward(from: 0.0);
      }
    } else {
      _calReveal.value = 0.0;
    }
  }

  void _stepMonth(int delta) {
    final next = shiftYearMonth(_viewMonth.year, _viewMonth.month, delta);
    if (compareYearMonth(next, widget.earliestMonth) < 0) return;
    if (compareYearMonth(next, _latestMonth) > 0) return;
    setState(() {
      _monthSlideDir = delta >= 0 ? 1 : -1;
      _viewMonth = next;
    });
  }

  void _pickCalendarDay(String day) {
    setState(() {
      _calendarOpen = false;
    });
    _calReveal.value = 0.0;
    widget.onPickDate(day);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final monthShortText = shortMonthName(widget.selectedDay);
    final selDate = parseDay(widget.selectedDay);
    final showTodayPill = widget.selectedDay != widget.today;
    final screenW = MediaQuery.sizeOf(context).width;
    final textScale = MediaQuery.textScalerOf(context).scale(14) / 14.0;
    final wrapTodayPill = showTodayPill && (screenW < 380 || textScale > 1.35);

    final todayPill = HpPillButton(
      key: const ValueKey('hp-today-jump-pill'),
      label: 'Today',
      variant: HpPillVariant.reversed,
      minHeight: 36,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
      semanticLabel: 'Back to today',
      onTap: () {
        if (_calendarOpen) {
          setState(() => _calendarOpen = false);
          _calReveal.value = 0.0;
        }
        widget.onJumpToday();
      },
    );

    final canPrevWeek = widget.weekOffset > widget.minOffset;
    final canNextWeek = widget.weekOffset < maxWeekOffset;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // Top header: short month + orange "." | [Today] | Calendar | Pro | 56dp Score ring
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Align(
                alignment: Alignment.centerLeft,
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.centerLeft,
                  child: ClipRect(
                    child: AnimatedSwitcher(
                      duration: noMotion
                          ? Duration.zero
                          : const Duration(milliseconds: 340),
                      switchInCurve: HpCurves.easeSlide,
                      switchOutCurve: HpCurves.easeSlide,
                      layoutBuilder: (currentChild, previousChildren) => Stack(
                        alignment: Alignment.centerLeft,
                        children: [...previousChildren, ?currentChild],
                      ),
                      transitionBuilder: (child, animation) {
                        if (noMotion) return child;
                        final isIncoming =
                            child.key ==
                            ValueKey(
                              'month-${selDate.year}-${selDate.month}',
                            );
                        final dir = isIncoming
                            ? _titleSlideDir
                            : -_titleSlideDir;
                        return AnimatedBuilder(
                          animation: animation,
                          child: child,
                          builder: (context, c) {
                            final dy = dir * 12.0 * (1.0 - animation.value);
                            return FadeTransition(
                              opacity: animation,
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
                        key: ValueKey('month-${selDate.year}-${selDate.month}'),
                        fontSize: 40,
                        letterSpacing: -0.8,
                        maxLines: 1,
                      ),
                    ),
                  ),
                ),
              ),
            ),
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

        // Smooth height-animated swap between 7-day week strip & month calendar.
        // Skip AnimatedSize when noMotion is true (Duration.zero triggers a
        // Flutter RenderAnimatedSize mutation assertion inside performLayout).
        if (noMotion)
          _calendarOpen
              ? _buildMonthCalendar(context, tokens, noMotion)
              : _buildWeekStrip(context, tokens, canPrevWeek, canNextWeek)
        else
          AnimatedSize(
            duration: const Duration(milliseconds: 400),
            curve: HpCurves.easeSlide,
            alignment: Alignment.topCenter,
            child: _calendarOpen
                ? _buildMonthCalendar(context, tokens, noMotion)
                : _buildWeekStrip(context, tokens, canPrevWeek, canNextWeek),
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

  Widget _buildWeekStrip(
    BuildContext context,
    HpTokens tokens,
    bool canPrev,
    bool canNext,
  ) {
    return GestureDetector(
      key: const ValueKey('hp-week-strip'),
      behavior: HitTestBehavior.translucent,
      onHorizontalDragStart: (d) {
        _dragStartX = d.localPosition.dx;
        _swipedThisGesture = false;
      },
      onHorizontalDragUpdate: (d) {
        if (_swipedThisGesture) return;
        final dx = d.localPosition.dx - _dragStartX;
        if (dx > 60 && canPrev) {
          _swipedThisGesture = true;
          widget.onChangeWeek(widget.weekOffset - 1);
        } else if (dx < -60 && canNext) {
          _swipedThisGesture = true;
          widget.onChangeWeek(widget.weekOffset + 1);
        }
      },
      onHorizontalDragEnd: (d) {
        final swiped = _swipedThisGesture;
        _swipedThisGesture = false;
        if (swiped) return;
        final vx = d.velocity.pixelsPerSecond.dx;
        if (vx > 260 && canPrev) {
          widget.onChangeWeek(widget.weekOffset - 1);
        } else if (vx < -260 && canNext) {
          widget.onChangeWeek(widget.weekOffset + 1);
        }
      },
      onHorizontalDragCancel: () => _swipedThisGesture = false,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          for (var i = 0; i < widget.bars.length; i++)
            Expanded(
              child: _WeekDayCell(
                bar: widget.bars[i],
                selected: i == widget.selectedIndex,
                onTap: () => widget.onSelectDay(i),
              ),
            ),
        ],
      ),
    );
  }

  Widget _buildMonthCalendar(
    BuildContext context,
    HpTokens tokens,
    bool noMotion,
  ) {
    final canPrev =
        compareYearMonth(_viewMonth, widget.earliestMonth) > 0;
    final canNext = compareYearMonth(_viewMonth, _latestMonth) < 0;
    final cells = monthCalendarCells(_viewMonth.year, _viewMonth.month);
    final rows = cells.length ~/ 7;
    final monthKey = ValueKey('cal-${_viewMonth.year}-${_viewMonth.month}');

    return AnimatedBuilder(
      animation: _calReveal,
      builder: (context, child) {
        // 60 ms delay + 300 ms fade/slide inside the 360 ms reveal controller.
        final t = noMotion
            ? 1.0
            : HpCurves.easeSlide.transform(
                ((_calReveal.value - (60 / 360)) / (300 / 360)).clamp(0.0, 1.0),
              );
        return Opacity(
          opacity: t,
          child: Transform.translate(
            offset: Offset(0, 8.0 * (1.0 - t)),
            child: child,
          ),
        );
      },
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
                child: ClipRect(
                  child: AnimatedSwitcher(
                    duration: noMotion
                        ? Duration.zero
                        : const Duration(milliseconds: 340),
                    switchInCurve: HpCurves.easeSlide,
                    switchOutCurve: HpCurves.easeSlide,
                    transitionBuilder: (child, anim) {
                      if (noMotion) return child;
                      final incoming = child.key == monthKey;
                      final dir = incoming ? _monthSlideDir : -_monthSlideDir;
                      return AnimatedBuilder(
                        animation: anim,
                        child: child,
                        builder: (context, c) {
                          final dx = dir * 16.0 * (1.0 - anim.value);
                          return FadeTransition(
                            opacity: anim,
                            child: Transform.translate(
                              offset: Offset(dx, 0),
                              child: c,
                            ),
                          );
                        },
                      );
                    },
                    child: Text(
                      monthYearLabel(_viewMonth.year, _viewMonth.month),
                      key: monthKey,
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

          // Day grid (horizontal swipe + ±28 dp slide on month change)
          GestureDetector(
            behavior: HitTestBehavior.translucent,
            onHorizontalDragStart: (d) {
              _dragStartX = d.localPosition.dx;
              _swipedThisGesture = false;
            },
            onHorizontalDragUpdate: (d) {
              if (_swipedThisGesture) return;
              final dx = d.localPosition.dx - _dragStartX;
              if (dx > 60 && canPrev) {
                _swipedThisGesture = true;
                _stepMonth(-1);
              } else if (dx < -60 && canNext) {
                _swipedThisGesture = true;
                _stepMonth(1);
              }
            },
            onHorizontalDragEnd: (d) {
              final swiped = _swipedThisGesture;
              _swipedThisGesture = false;
              if (swiped) return;
              final vx = d.velocity.pixelsPerSecond.dx;
              if (vx > 260 && canPrev) {
                _stepMonth(-1);
              } else if (vx < -260 && canNext) {
                _stepMonth(1);
              }
            },
            onHorizontalDragCancel: () => _swipedThisGesture = false,
            child: ClipRect(
              child: AnimatedSwitcher(
                duration: noMotion
                    ? Duration.zero
                    : const Duration(milliseconds: 380),
                switchInCurve: HpCurves.easeSlide,
                switchOutCurve: HpCurves.easeSlide,
                transitionBuilder: (child, anim) {
                  if (noMotion) return child;
                  final incoming = child.key == monthKey;
                  final dir = incoming ? _monthSlideDir : -_monthSlideDir;
                  return AnimatedBuilder(
                    animation: anim,
                    child: child,
                    builder: (context, c) {
                      final dx = dir * 28.0 * (1.0 - anim.value);
                      return FadeTransition(
                        opacity: anim,
                        child: Transform.translate(
                          offset: Offset(dx, 0),
                          child: c,
                        ),
                      );
                    },
                  );
                },
                child: Column(
                  key: monthKey,
                  children: [
                    for (var r = 0; r < rows; r++)
                      Row(
                        children: [
                          for (var c = 0; c < 7; c++)
                            Expanded(
                              child: _MonthDayCell(
                                day: cells[r * 7 + c],
                                today: widget.today,
                                selectedDay: widget.selectedDay,
                                onPick: _pickCalendarDay,
                              ),
                            ),
                        ],
                      ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _WeekDayCell extends StatelessWidget {
  const _WeekDayCell({
    required this.bar,
    required this.selected,
    required this.onTap,
  });

  final WeekBarData bar;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fade = hpFadeDuration(context, const Duration(milliseconds: 200));

    return HpPress(
      key: ValueKey('hp-week-day-${bar.day}'),
      pressedScale: 0.94,
      minTap: 48,
      semanticLabel: bar.semanticLabel,
      selected: selected,
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            // 14 dp gold crown on exact 100% days
            SizedBox(
              height: 16,
              child: bar.perfect
                  ? Center(
                      child: HpCrownIcon(
                        key: ValueKey('hp-week-crown-${bar.day}'),
                        size: 14,
                        color: tokens.gold,
                      ),
                    )
                  : null,
            ),
            const SizedBox(height: 4),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                bar.initial,
                maxLines: 1,
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                  height: 1.15,
                ),
              ),
            ),
            const SizedBox(height: 6),
            AnimatedContainer(
              duration: fade,
              width: 28,
              height: 28,
              decoration: BoxDecoration(
                color: selected ? tokens.rev : Colors.transparent,
                shape: BoxShape.circle,
                border: !selected && bar.isToday
                    ? Border.all(color: tokens.acc, width: 1.5)
                    : null,
              ),
              alignment: Alignment.center,
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 2),
                  child: Text(
                    '${bar.dateNum}',
                    maxLines: 1,
                    style: HpType.body(
                      14,
                      weight: FontWeight.w700,
                      tabular: true,
                      color: selected
                          ? tokens.revi
                          : bar.isFuture
                          ? tokens.mute
                          : tokens.ink,
                      height: 1.0,
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _MonthDayCell extends StatelessWidget {
  const _MonthDayCell({
    required this.day,
    required this.today,
    required this.selectedDay,
    required this.onPick,
  });

  final String? day;
  final String today;
  final String selectedDay;
  final ValueChanged<String> onPick;

  @override
  Widget build(BuildContext context) {
    if (day == null) {
      return const SizedBox(height: 48);
    }
    final tokens = context.hp;
    final d = parseDay(day!);
    final isToday = day == today;
    final isSelected = day == selectedDay;
    final isFuture = day!.compareTo(today) > 0;
    final todayYear = parseDay(today).year;
    final yearSuffix = d.year != todayYear ? ', ${d.year}' : '';
    final label =
        '${hpMonthNames[d.month - 1]} ${d.day}$yearSuffix'
        '${isToday ? ', today' : ''}'
        '${isFuture ? ', future, disabled' : ''}';

    final circle = Container(
      width: 40,
      height: 40,
      decoration: BoxDecoration(
        color: isSelected ? tokens.rev : Colors.transparent,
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
              color: isSelected ? tokens.revi : tokens.ink,
              height: 1.0,
            ),
          ),
        ),
      ),
    );

    if (isFuture) {
      return Semantics(
        label: label,
        enabled: false,
        excludeSemantics: true,
        child: SizedBox(
          height: 48,
          child: Center(child: Opacity(opacity: 0.45, child: circle)),
        ),
      );
    }

    return HpPress(
      key: ValueKey('hp-cal-day-$day'),
      pressedScale: 0.92,
      minTap: 48,
      semanticLabel: label,
      selected: isSelected,
      onTap: () => onPick(day!),
      child: SizedBox(height: 48, child: Center(child: circle)),
    );
  }
}
