import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../core/dates.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'hp_icons.dart';
import 'hp_skeleton.dart';
import 'hp_theme.dart';
import 'today_view.dart';

/// Vertical timeline at the bottom of the Tiles tab showing today's routines
/// in time order with live-ticking habit chips synced to [Repository].
class TodayTimeline extends StatelessWidget {
  const TodayTimeline({super.key, this.onOpenDay, this.loading = false});

  final ValueChanged<String>? onOpenDay;
  final bool loading;

  @override
  Widget build(BuildContext context) {
    final app = AppScope.stableOf(context);
    final repo = app.repository;
    final tokens = context.hp;
    final today = todayString();
    final dayView = repo.dayView(today);
    final now = clock();
    final nowMins = now.hour * 60 + now.minute;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);

    final stops = [
      for (final card in buildTodayRoutines(
        dayView.items,
        repo.categories,
        repo.habits,
        nowMins,
        use24Hour: use24,
        isDark: tokens.isDark,
      ))
        if (card.items.isNotEmpty) card,
    ];

    return Column(
      key: const ValueKey('hp-today-timeline'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'Today’s timeline',
          style: HpType.display(
            22,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.3,
            height: 1.2,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          'Every routine in time order, with its habits to tick.',
          style: HpType.body(
            14,
            weight: FontWeight.w500,
            color: tokens.mute,
            height: 1.4,
          ),
        ),
        const SizedBox(height: 16),
        if (stops.isEmpty && loading)
          const TimelineSyncSkeleton()
        else if (stops.isEmpty)
          HpFrost(
            borderRadius: BorderRadius.circular(20),
            sigma: tokens.surfaceBlurSigma,
            topHighlight: tokens.hairTopHighlight,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 18),
              decoration: BoxDecoration(
                color: tokens.card,
                borderRadius: BorderRadius.circular(20),
                border: Border.all(color: tokens.hairBorder),
              ),
              child: Text(
                'No routines scheduled for today.',
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                ),
              ),
            ),
          )
        else
          for (var i = 0; i < stops.length; i++)
            _TimelineStopRow(
              card: stops[i],
              isFirst: i == 0,
              isLast: i == stops.length - 1,
              onToggleHabit: (item) =>
                  _toggleHabit(context, app, repo, today, item),
            ),
      ],
    );
  }

  void _toggleHabit(
    BuildContext context,
    AppController app,
    Repository repo,
    String today,
    DayItem item,
  ) {
    final habit = item.habit;
    final done = isFinished(habit.kind, item.entry);
    DeviceFeedback.tick(enabled: app.hapticsEnabled);
    if (!done) {
      repo.logEntry(habit, today, 100);
      return;
    }
    final removed = repo.clearEntry(habit, today);
    if (removed != null && removed.note.trim().isNotEmpty && context.mounted) {
      showHpToast(
        context,
        'Cleared ${habit.name}',
        actionLabel: 'Undo',
        duration: const Duration(milliseconds: 6500),
        onAction: () =>
            repo.logEntry(habit, today, removed.value, note: removed.note),
      );
    }
  }
}

class _TimelineStopRow extends StatelessWidget {
  const _TimelineStopRow({
    required this.card,
    required this.isFirst,
    required this.isLast,
    required this.onToggleHabit,
  });

  final TodayRoutineCard card;
  final bool isFirst;
  final bool isLast;
  final ValueChanged<DayItem> onToggleHabit;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;

    return IntrinsicHeight(
      key: ValueKey('hp-timeline-stop-${card.id}'),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // 1. Time column (62 dp, right-aligned)
          SizedBox(
            width: 62,
            child: Padding(
              padding: const EdgeInsets.only(top: 1),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  Text(
                    card.time,
                    textAlign: TextAlign.right,
                    style: HpType.display(
                      16,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      height: 1.15,
                    ),
                  ),
                  if (card.ampm.isNotEmpty)
                    Text(
                      card.ampm,
                      textAlign: TextAlign.right,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w600,
                        color: tokens.mute,
                        height: 1.15,
                      ),
                    ),
                ],
              ),
            ),
          ),

          // 2. Vertical rail column (22 dp + 6 dp horizontal margin each side)
          Container(
            width: 22,
            margin: const EdgeInsets.symmetric(horizontal: 6),
            child: Stack(
              alignment: Alignment.topCenter,
              children: [
                if (!isFirst)
                  Positioned(
                    top: 0,
                    height: 11,
                    width: 2,
                    child: ColoredBox(color: tokens.line2),
                  ),
                if (!isLast)
                  Positioned(
                    top: 11,
                    bottom: 0,
                    width: 2,
                    child: ColoredBox(color: tokens.line2),
                  ),
                Positioned(
                  top: 0,
                  child: SizedBox(
                    width: 22,
                    height: 22,
                    child: Center(child: _TimelineDot(card: card)),
                  ),
                ),
              ],
            ),
          ),

          // 3. Body column
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(bottom: isLast ? 0 : 20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Wrap(
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    spacing: 8,
                    runSpacing: 6,
                    children: [
                      Text(
                        card.name,
                        style: HpType.body(
                          17,
                          weight: FontWeight.w700,
                          color: tokens.ink,
                          height: 1.2,
                        ),
                      ),
                      _TimelineStatusPill(card: card),
                    ],
                  ),
                  const SizedBox(height: 10),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final item in card.items)
                        _TimelineHabitChip(
                          key: ValueKey(
                            'hp-timeline-chip-${card.id}-${item.habit.id}',
                          ),
                          item: item,
                          onTap: () => onToggleHabit(item),
                        ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _TimelineDot extends StatelessWidget {
  const _TimelineDot({required this.card});

  final TodayRoutineCard card;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final color = card.palette.color;

    if (card.allDone) {
      return Container(
        width: 14,
        height: 14,
        decoration: BoxDecoration(color: color, shape: BoxShape.circle),
      );
    }

    if (card.isFeatured) {
      return Container(
        width: 22,
        height: 22,
        decoration: BoxDecoration(
          color: color.withValues(alpha: 0.18),
          shape: BoxShape.circle,
        ),
        alignment: Alignment.center,
        child: Container(
          width: 14,
          height: 14,
          decoration: BoxDecoration(
            color: tokens.bg,
            shape: BoxShape.circle,
            border: Border.all(color: color, width: 3),
          ),
        ),
      );
    }

    return Container(
      width: 14,
      height: 14,
      decoration: BoxDecoration(
        color: tokens.bg,
        shape: BoxShape.circle,
        border: Border.all(color: tokens.line2, width: 2),
      ),
    );
  }
}

class _TimelineStatusPill extends StatelessWidget {
  const _TimelineStatusPill({required this.card});

  final TodayRoutineCard card;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final featured = card.isFeatured && !card.allDone;
    final fg = featured
        ? card.palette.color
        : card.allDone
        ? (tokens.isDark ? card.palette.color : const Color(0xFF27272A))
        : tokens.mute;
    final bg = featured
        ? card.palette.color.withValues(alpha: 0.14)
        : card.allDone
        ? card.palette.color.withValues(alpha: tokens.isDark ? 0.20 : 0.15)
        : tokens.card;
    final borderColor = featured
        ? null
        : card.allDone
        ? card.palette.color.withValues(alpha: tokens.isDark ? 0.34 : 0.28)
        : tokens.hairBorder;

    return Container(
      key: ValueKey('hp-timeline-status-${card.id}'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(999),
        border: borderColor != null ? Border.all(color: borderColor) : null,
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (card.allDone) ...[
            HpIcon(HpIconName.check, size: 13, strokeWidth: 2.3, color: fg),
            const SizedBox(width: 5),
          ],
          Flexible(
            child: Text(
              card.status,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: HpType.body(14, weight: FontWeight.w700, color: fg),
            ),
          ),
        ],
      ),
    );
  }
}

class _TimelineHabitChip extends StatelessWidget {
  const _TimelineHabitChip({
    super.key,
    required this.item,
    required this.onTap,
  });

  final DayItem item;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final habit = item.habit;
    final done = isFinished(habit.kind, item.entry);
    final hc = hpHabitColor(habit.color, tokens.isDark);
    final fill = done
        ? hc.color.withValues(alpha: tokens.isDark ? 0.18 : 0.12)
        : tokens.card;
    final borderColor = done
        ? hc.color.withValues(alpha: 0.28)
        : tokens.hairBorder;

    return HpPress(
      minTap: 48,
      pressedScale: 0.96,
      toggled: done,
      semanticLabel: '${habit.name}, ${done ? 'done' : 'not done'}',
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 40),
        padding: const EdgeInsets.fromLTRB(5, 5, 12, 5),
        decoration: BoxDecoration(
          color: fill,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: borderColor),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 32,
              height: 32,
              decoration: BoxDecoration(
                color: hc.color.withValues(alpha: done ? 0.24 : 0.14),
                shape: BoxShape.circle,
              ),
              alignment: Alignment.center,
              child: HpIcon(
                hpHabitIcon(habit),
                size: 18,
                color: hc.color,
                active: done,
                fillColor: hc.color.withValues(alpha: 0.25),
                accentColor: hc.color,
              ),
            ),
            const SizedBox(width: 8),
            Flexible(
              child: Text(
                habit.name,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                ),
              ),
            ),
            if (done) ...[
              const SizedBox(width: 6),
              HpIcon(
                HpIconName.check,
                size: 14,
                strokeWidth: 2.4,
                color: hc.color,
              ),
            ],
          ],
        ),
      ),
    );
  }
}
