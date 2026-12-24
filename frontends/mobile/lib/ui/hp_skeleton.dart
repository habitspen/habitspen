import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/repository.dart' show groupDigits;
import 'hp_theme.dart';
import 'today_week_header.dart' show hpRunAmbientLoops;

/// Compact accent-tinted progress spinner used across loading banners,
/// WelcomeBack, and Settings sync status.
class HpSpinner extends StatelessWidget {
  const HpSpinner({
    super.key,
    this.size = 18,
    this.strokeWidth = 2.2,
    this.color,
    this.semanticLabel,
  });

  final double size;
  final double strokeWidth;
  final Color? color;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return SizedBox.square(
      dimension: size,
      child: CircularProgressIndicator(
        strokeWidth: strokeWidth,
        strokeCap: StrokeCap.round,
        color: color ?? tokens.acc,
        semanticsLabel: semanticLabel,
      ),
    );
  }
}

/// Shared pulsing opacity driver for skeleton placeholders.
///
/// Animates gently on real devices (unless Reduce motion is enabled) and stays
/// calm in widget tests so `pumpAndSettle` never hangs. Uses only a single
/// opacity layer — zero shaders or extra blur — so weak phones stay smooth.
class HpSkeletonPulse extends StatefulWidget {
  const HpSkeletonPulse({super.key, required this.child});

  final Widget child;

  @override
  State<HpSkeletonPulse> createState() => _HpSkeletonPulseState();
}

class _HpSkeletonPulseState extends State<HpSkeletonPulse>
    with SingleTickerProviderStateMixin {
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1150),
    value: 0.5,
  );

  void _syncAnimation() {
    if (hpRunAmbientLoops(context)) {
      if (!_ctrl.isAnimating) _ctrl.repeat(reverse: true);
    } else if (_ctrl.isAnimating) {
      _ctrl.stop();
      _ctrl.value = 0.5;
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _syncAnimation();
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
        final t = Curves.easeInOut.transform(_ctrl.value);
        return Opacity(opacity: 0.48 + 0.52 * t, child: child);
      },
      child: widget.child,
    );
  }
}

Color _skeletonTone(HpTokens tokens, {bool strong = false}) {
  if (tokens.isDark) {
    return Color.lerp(tokens.raise, tokens.line2, strong ? 0.8 : 0.45)!;
  }
  return Color.lerp(tokens.tint, tokens.line, strong ? 0.78 : 0.48)!;
}

/// Rounded placeholder bar or tile inside a skeleton layout.
class HpSkeletonBox extends StatelessWidget {
  const HpSkeletonBox({
    super.key,
    this.width,
    required this.height,
    this.radius = 8,
    this.strong = false,
  });

  final double? width;
  final double height;
  final double radius;
  final bool strong;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Container(
      width: width,
      height: height,
      decoration: BoxDecoration(
        color: _skeletonTone(tokens, strong: strong),
        borderRadius: BorderRadius.circular(radius),
      ),
    );
  }
}

/// Frosted/card container used as the base surface for skeleton cards.
class _SkeletonCard extends StatelessWidget {
  const _SkeletonCard({
    required this.child,
    this.radius = 22,
    this.padding = const EdgeInsets.all(16),
    this.minHeight,
  });

  final Widget child;
  final double radius;
  final EdgeInsets padding;
  final double? minHeight;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final br = BorderRadius.circular(radius);
    return HpFrost(
      borderRadius: br,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        constraints: minHeight == null
            ? null
            : BoxConstraints(minHeight: minHeight!),
        padding: padding,
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: br,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: child,
      ),
    );
  }
}

/// Compact downloading indicator banner shown while an initial account sync is
/// pulling down data (especially noticeable for heavy accounts across multiple
/// sync pages). Listens directly to `app.sync` so progress updates stay local
/// to this widget without rebuilding the surrounding tab.
class HpSyncingBanner extends StatelessWidget {
  const HpSyncingBanner({
    super.key,
    this.title = 'Downloading your data…',
    this.margin = EdgeInsets.zero,
  });

  final String title;
  final EdgeInsets margin;

  @override
  Widget build(BuildContext context) {
    final app = AppScope.maybeOf(context);
    if (app == null) return const SizedBox.shrink();
    final sync = app.sync;

    return ListenableBuilder(
      listenable: sync,
      builder: (context, _) {
        if (!sync.isInitialSync) return const SizedBox.shrink();
        final tokens = context.hp;
        final rows = sync.downloadedRows;
        final targetText = rows > 0
            ? '${groupDigits(rows)} items loaded so far'
            : 'Bringing your habits, routines and journal onto this phone.';
        final br = BorderRadius.circular(18);
        return Padding(
          padding: margin,
          child: Semantics(
            liveRegion: true,
            label: '$title $targetText',
            child: HpFrost(
              key: const ValueKey('hp-sync-downloading-banner'),
              borderRadius: br,
              sigma: tokens.surfaceBlurSigma,
              topHighlight: tokens.hairTopHighlight,
              child: Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 14,
                  vertical: 12,
                ),
                decoration: BoxDecoration(
                  color: tokens.card,
                  borderRadius: br,
                  border: Border.all(
                    color: tokens.acc.withValues(
                      alpha: tokens.isDark ? 0.36 : 0.28,
                    ),
                  ),
                ),
                child: Row(
                  children: [
                    Container(
                      width: 34,
                      height: 34,
                      decoration: BoxDecoration(
                        color: tokens.acc.withValues(
                          alpha: tokens.isDark ? 0.16 : 0.11,
                        ),
                        shape: BoxShape.circle,
                      ),
                      alignment: Alignment.center,
                      child: HpSpinner(
                        size: 18,
                        strokeWidth: 2.2,
                        color: tokens.acc,
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            title,
                            style: HpType.body(
                              15,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                              height: 1.2,
                            ),
                          ),
                          const SizedBox(height: 2),
                          HpAnimatedCountText(
                            count: rows,
                            format: (n) =>
                                '${groupDigits(n)} items loaded so far',
                            zeroText: 'Bringing your habits, routines and journal onto this phone.',
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                              tabular: true,
                              height: 1.3,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}

/// Today tab loading skeleton shown during initial download before the first
/// page of routines and habits arrives.
class TodaySyncSkeleton extends StatelessWidget {
  const TodaySyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return ExcludeSemantics(
      key: const ValueKey('hp-today-sync-skeleton'),
      child: HpSkeletonPulse(
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 18),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Routine snap card skeleton
              _SkeletonCard(
                radius: 24,
                minHeight: 164,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        const HpSkeletonBox(
                          width: 44,
                          height: 44,
                          radius: 13,
                          strong: true,
                        ),
                        const SizedBox(width: 12),
                        const Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              HpSkeletonBox(
                                width: 130,
                                height: 18,
                                strong: true,
                              ),
                              SizedBox(height: 6),
                              HpSkeletonBox(width: 84, height: 13),
                            ],
                          ),
                        ),
                        const SizedBox(width: 8),
                        const HpSkeletonBox(width: 66, height: 26, radius: 999),
                      ],
                    ),
                    const SizedBox(height: 20),
                    const HpSkeletonBox(width: 170, height: 22, strong: true),
                    const SizedBox(height: 20),
                    const Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        HpSkeletonBox(width: 92, height: 14),
                        HpSkeletonBox(width: 78, height: 14),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  HpSkeletonBox(
                    width: 18,
                    height: 7,
                    radius: 999,
                    strong: true,
                  ),
                  const SizedBox(width: 6),
                  const HpSkeletonBox(width: 7, height: 7, radius: 999),
                  const SizedBox(width: 6),
                  const HpSkeletonBox(width: 7, height: 7, radius: 999),
                ],
              ),
              const SizedBox(height: HpSpace.xl),

              // Habits section header
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(
                    'Habits',
                    style: HpType.display(
                      22,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      height: 1.2,
                    ),
                  ),
                  const HpSkeletonBox(width: 96, height: 34, radius: 999),
                ],
              ),
              const SizedBox(height: 14),

              // Wide tile skeleton
              _habitTileSkeleton(wide: true),
              const SizedBox(height: 12),

              // 2-column compact tile skeletons
              Row(
                children: [
                  Expanded(child: _habitTileSkeleton(wide: false)),
                  const SizedBox(width: 12),
                  Expanded(child: _habitTileSkeleton(wide: false)),
                ],
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(child: _habitTileSkeleton(wide: false)),
                  const SizedBox(width: 12),
                  Expanded(child: _habitTileSkeleton(wide: false)),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }

  static Widget _habitTileSkeleton({required bool wide}) {
    return _SkeletonCard(
      radius: 22,
      minHeight: wide ? 114 : 138,
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              const HpSkeletonBox(
                width: 36,
                height: 36,
                radius: 11,
                strong: true,
              ),
              const HpSkeletonBox(width: 32, height: 32, radius: 999),
            ],
          ),
          const SizedBox(height: 14),
          HpSkeletonBox(width: wide ? 168 : 94, height: 16, strong: true),
          const SizedBox(height: 8),
          HpSkeletonBox(width: wide ? 112 : 66, height: 12),
        ],
      ),
    );
  }
}

/// Tiles tab › Habits pane loading skeleton.
class TilesHabitsSyncSkeleton extends StatelessWidget {
  const TilesHabitsSyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      key: const ValueKey('hp-tiles-habits-skeleton'),
      child: HpSkeletonPulse(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < 4; i++) ...[
              if (i > 0) const SizedBox(height: 10),
              _SkeletonCard(
                radius: 20,
                padding: const EdgeInsets.symmetric(
                  horizontal: 14,
                  vertical: 14,
                ),
                child: Row(
                  children: [
                    const HpSkeletonBox(
                      width: 40,
                      height: 40,
                      radius: 12,
                      strong: true,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          HpSkeletonBox(
                            width: i.isEven ? 140 : 112,
                            height: 16,
                            strong: true,
                          ),
                          const SizedBox(height: 7),
                          HpSkeletonBox(width: i.isEven ? 96 : 124, height: 12),
                        ],
                      ),
                    ),
                    const SizedBox(width: 10),
                    const HpSkeletonBox(width: 52, height: 24, radius: 999),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Smoothly counts up displayed item numbers as sync pages arrive, respecting
/// Reduce motion, preserving velocity across rapid multi-page bursts so counts
/// never jerk or step backwards, and enforcing tabular numerals for zero layout
/// jitter.
class HpAnimatedCountText extends StatefulWidget {
  const HpAnimatedCountText({
    super.key,
    required this.count,
    required this.format,
    this.zeroText,
    this.style,
    this.textAlign,
    this.animateInitial = false,
  });

  final int count;
  final String Function(int value) format;
  final String? zeroText;
  final TextStyle? style;
  final TextAlign? textAlign;
  final bool animateInitial;

  @override
  State<HpAnimatedCountText> createState() => _HpAnimatedCountTextState();
}

class _HpAnimatedCountTextState extends State<HpAnimatedCountText>
    with SingleTickerProviderStateMixin {
  late final AnimationController _ctrl;
  late double _from;
  late double _to;
  double _m0 = 2.0;
  int _lastDisplayed = 0;
  bool _didInitial = false;

  @override
  void initState() {
    super.initState();
    _ctrl = AnimationController(vsync: this, value: 1.0);
    _from = widget.count.toDouble();
    _to = widget.count.toDouble();
    _lastDisplayed = widget.animateInitial ? 0 : math.max(0, widget.count);
  }

  /// Monotonic cubic Hermite ease with `p(0)=0`, `p(1)=1`, `p'(0)=_m0`, `p'(1)=0`.
  /// Strictly non-decreasing for all `_m0` in `[0, 3]`, preserving velocity on
  /// rapid sync page updates with zero overshoot.
  double _progress(double u) {
    final t = u.clamp(0.0, 1.0);
    final t2 = t * t;
    final t3 = t2 * t;
    return (_m0 - 2.0) * t3 + (3.0 - 2.0 * _m0) * t2 + _m0 * t;
  }

  double _slope(double u) {
    final t = u.clamp(0.0, 1.0);
    return 3.0 * (_m0 - 2.0) * t * t + 2.0 * (3.0 - 2.0 * _m0) * t + _m0;
  }

  double get _current => _from + (_to - _from) * _progress(_ctrl.value);

  double get _currentVelocityPerSec {
    if (!_ctrl.isAnimating) return 0.0;
    final durUs = _ctrl.duration?.inMicroseconds ?? 0;
    if (durUs <= 0) return 0.0;
    return (_to - _from) * _slope(_ctrl.value) / (durUs / 1e6);
  }

  void _animateTo(double start, int target) {
    final startFloor = math.max(start, _lastDisplayed.toDouble());
    final targetD = target.toDouble();
    if (targetD <= startFloor) {
      _from = _to = targetD;
      _lastDisplayed = math.max(0, target);
      _ctrl.value = 1.0;
      return;
    }
    final v0 = _currentVelocityPerSec;
    final delta = targetD - startFloor;
    final ms = delta <= 10
        ? (70 + delta * 12).round()
        : (320 + math.min(280.0, delta * 0.42)).round();
    if (v0 > 0) {
      _m0 = (v0 * (ms / 1000.0) / delta).clamp(1.2, 2.5);
    } else {
      _m0 = 2.0;
    }
    _from = startFloor;
    _to = targetD;
    _ctrl.duration = Duration(milliseconds: ms);
    _ctrl.forward(from: 0.0);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_didInitial) return;
    _didInitial = true;
    if (widget.animateInitial && widget.count > 0 && !hpNoMotion(context)) {
      _lastDisplayed = 0;
      _animateTo(0.0, widget.count);
    } else {
      _lastDisplayed = math.max(0, widget.count);
    }
  }

  @override
  void didUpdateWidget(covariant HpAnimatedCountText old) {
    super.didUpdateWidget(old);
    if (widget.count == old.count) return;
    if (hpNoMotion(context) || widget.count <= 0 || widget.count < _to) {
      _from = _to = widget.count.toDouble();
      _lastDisplayed = math.max(0, widget.count);
      _m0 = 2.0;
      _ctrl.value = 1.0;
      return;
    }
    _animateTo(_current, widget.count);
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final targetText = widget.count <= 0
        ? (widget.zeroText ?? widget.format(0))
        : widget.format(widget.count);
    final baseStyle = widget.style;
    final hasTabular =
        baseStyle?.fontFeatures?.any((f) => f.feature == 'tnum') ?? false;
    final effectiveStyle = hasTabular
        ? baseStyle
        : (baseStyle ?? const TextStyle()).copyWith(
            fontFeatures: [
              ...?baseStyle?.fontFeatures,
              const FontFeature.tabularFigures(),
            ],
          );
    return Semantics(
      label: targetText,
      excludeSemantics: true,
      child: AnimatedBuilder(
        animation: _ctrl,
        builder: (context, _) {
          final String text;
          if (widget.count <= 0) {
            text = widget.zeroText ?? widget.format(0);
          } else {
            final raw = _current.round().clamp(1, widget.count);
            final displayed =
                raw < _lastDisplayed && _lastDisplayed <= widget.count
                ? _lastDisplayed
                : raw;
            _lastDisplayed = displayed;
            text = widget.format(displayed);
          }
          return Text(text, textAlign: widget.textAlign, style: effectiveStyle);
        },
      ),
    );
  }
}

/// Tiles tab › Routines pane loading skeleton.
class TilesRoutinesSyncSkeleton extends StatelessWidget {
  const TilesRoutinesSyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      key: const ValueKey('hp-tiles-routines-skeleton'),
      child: HpSkeletonPulse(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < 3; i++) ...[
              if (i > 0) const SizedBox(height: 10),
              _SkeletonCard(
                radius: 20,
                padding: const EdgeInsets.all(14),
                child: Row(
                  children: [
                    const HpSkeletonBox(
                      width: 42,
                      height: 42,
                      radius: 13,
                      strong: true,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          HpSkeletonBox(
                            width: i == 0 ? 128 : 104,
                            height: 16,
                            strong: true,
                          ),
                          const SizedBox(height: 7),
                          const HpSkeletonBox(width: 148, height: 12),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Tiles tab › Today's timeline loading skeleton.
class TimelineSyncSkeleton extends StatelessWidget {
  const TimelineSyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      key: const ValueKey('hp-timeline-sync-skeleton'),
      child: HpSkeletonPulse(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < 2; i++) ...[
              if (i > 0) const SizedBox(height: 16),
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const SizedBox(
                    width: 62,
                    child: Align(
                      alignment: Alignment.centerRight,
                      child: HpSkeletonBox(width: 46, height: 16, strong: true),
                    ),
                  ),
                  const SizedBox(width: 12),
                  const HpSkeletonBox(
                    width: 16,
                    height: 16,
                    radius: 999,
                    strong: true,
                  ),
                  const SizedBox(width: 12),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        HpSkeletonBox(width: 118, height: 16, strong: true),
                        SizedBox(height: 10),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          children: [
                            HpSkeletonBox(width: 96, height: 34, radius: 999),
                            HpSkeletonBox(width: 112, height: 34, radius: 999),
                          ],
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Journal tab loading skeleton (important because journal entries arrive on
/// the final pages of a heavy account sync).
class JournalSyncSkeleton extends StatelessWidget {
  const JournalSyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      key: const ValueKey('hp-journal-sync-skeleton'),
      child: HpSkeletonPulse(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < 3; i++) ...[
              if (i > 0) const SizedBox(height: HpSpace.l),
              HpSkeletonBox(
                width: i == 0 ? 124 : 156,
                height: 16,
                strong: true,
              ),
              const SizedBox(height: 10),
              _SkeletonCard(
                radius: 22,
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Row(
                      children: [
                        HpSkeletonBox(width: 48, height: 13),
                        SizedBox(width: 10),
                        HpSkeletonBox(width: 62, height: 22, radius: 999),
                      ],
                    ),
                    const SizedBox(height: 12),
                    HpSkeletonBox(
                      width: i == 1 ? 168 : 210,
                      height: 17,
                      strong: true,
                    ),
                    const SizedBox(height: 10),
                    const HpSkeletonBox(height: 13),
                    const SizedBox(height: 7),
                    HpSkeletonBox(width: i == 0 ? 220 : 180, height: 13),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Stats tab loading skeleton shown before habits and history arrive.
class StatsSyncSkeleton extends StatelessWidget {
  const StatsSyncSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      key: const ValueKey('hp-stats-sync-skeleton'),
      child: HpSkeletonPulse(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // 2×2 KPI summary cards
            Row(
              children: [
                Expanded(child: _kpiCard()),
                const SizedBox(width: 12),
                Expanded(child: _kpiCard()),
              ],
            ),
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(child: _kpiCard()),
                const SizedBox(width: 12),
                Expanded(child: _kpiCard()),
              ],
            ),
            const SizedBox(height: HpSpace.l),

            // Month heat-calendar card
            _SkeletonCard(
              radius: 24,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      HpSkeletonBox(width: 120, height: 18, strong: true),
                      Row(
                        children: [
                          HpSkeletonBox(width: 34, height: 34, radius: 999),
                          SizedBox(width: 8),
                          HpSkeletonBox(width: 34, height: 34, radius: 999),
                        ],
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),
                  for (var row = 0; row < 5; row++) ...[
                    if (row > 0) const SizedBox(height: 8),
                    Row(
                      children: [
                        for (var col = 0; col < 7; col++) ...[
                          if (col > 0) const SizedBox(width: 6),
                          const Expanded(
                            child: HpSkeletonBox(height: 30, radius: 9),
                          ),
                        ],
                      ],
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: HpSpace.l),

            // Trend chart card
            const _SkeletonCard(
              radius: 24,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  HpSkeletonBox(width: 112, height: 18, strong: true),
                  SizedBox(height: 14),
                  HpSkeletonBox(height: 148, radius: 14),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  static Widget _kpiCard() {
    return const _SkeletonCard(
      radius: 22,
      minHeight: 104,
      padding: EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          HpSkeletonBox(width: 72, height: 13),
          SizedBox(height: 16),
          HpSkeletonBox(width: 64, height: 28, strong: true),
        ],
      ),
    );
  }
}
