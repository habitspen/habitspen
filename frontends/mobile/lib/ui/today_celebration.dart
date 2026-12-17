import 'dart:math' as math;

import 'package:flutter/material.dart';

import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'today_week_header.dart';

/// Wraps the Today header's `56 dp` [HpScoreRing] with the `U5` 100%
/// celebration: 3 expanding shockwave rings, 5 rising embers, and a corner
/// two-tone flame ignite on crossing into exact 100% today.
///
/// Respects Settings › Celebrations OFF, Reduce Motion, and
/// `hpRunAmbientLoops` (calm and still when disabled or resting). With
/// Lighter effects ([hpLighterEffects], 17 Dec 2026) the burst plays in half
/// the time ([hpLighterBurst]) and the flame rests lit without flickering.
class HpScoreRingCelebration extends StatefulWidget {
  const HpScoreRingCelebration({
    super.key,
    required this.score,
    required this.empty,
    required this.perfect,
    required this.isToday,
    required this.celebrations,
    required this.live,
    required this.celebrationsEnabled,
    required this.streak,
    this.semanticLabel,
  });

  final double score;
  final bool empty;
  final bool perfect;
  final bool isToday;
  final int celebrations;
  final bool live;
  final bool celebrationsEnabled;
  final int streak;
  final String? semanticLabel;

  @override
  State<HpScoreRingCelebration> createState() => _HpScoreRingCelebrationState();
}

/// How many 1.6 s flickers the perfect-day flame plays before it rests, still
/// lit: about 10 s (the owner, 15 Dec 2026). A flicker that never ended kept
/// the phone drawing the whole screen 90 times a second while Today was open.
/// It plays again when Today is shown again, when the app comes back to the
/// front, and when the day newly reaches 100%.
const hpFlameFlickerCycles = 6;

/// The 100% burst's length with Lighter effects: the same art, twice as fast.
const hpLighterBurst = Duration(milliseconds: 1300);

class _HpScoreRingCelebrationState extends State<HpScoreRingCelebration>
    with TickerProviderStateMixin {
  static const _burstDuration = Duration(milliseconds: 2600);

  late final AnimationController _burst = AnimationController(
    vsync: this,
    duration: _burstDuration,
    value: 1.0,
  );
  late final AnimationController _flicker = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1600),
  );

  /// The flame has had its turn and rests until something replays it.
  bool _flickerDone = false;

  /// Whether this ring's tab is on screen ([HpTabActive]).
  bool _shown = true;

  late final AppLifecycleListener _lifecycle;

  bool get _isPerfectToday => widget.perfect && widget.isToday;
  bool get _isLive =>
      _isPerfectToday &&
      widget.celebrationsEnabled &&
      widget.celebrations > 0 &&
      widget.live;

  @override
  void initState() {
    super.initState();
    if (_isLive) {
      _burst.forward(from: 0);
    }
    _lifecycle = AppLifecycleListener(
      onResume: () {
        if (mounted) _syncFlicker(replay: true);
      },
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (hpNoMotion(context)) {
      _burst.value = 1.0;
    }
    _burst.duration = hpLighterEffects(context)
        ? hpLighterBurst
        : _burstDuration;
    final shown = HpTabActive.of(context);
    final cameBack = shown && !_shown;
    _shown = shown;
    _syncFlicker(replay: cameBack);
  }

  @override
  void didUpdateWidget(covariant HpScoreRingCelebration old) {
    super.didUpdateWidget(old);
    if (_isLive &&
        (widget.celebrations != old.celebrations ||
            !old.live ||
            !old.perfect)) {
      if (hpNoMotion(context)) {
        _burst.value = 1.0;
      } else {
        _burst.forward(from: 0);
      }
    } else if (!_isPerfectToday) {
      _burst.stop();
      _burst.value = 1.0;
    }
    final wasPerfectToday = old.perfect && old.isToday;
    _syncFlicker(
      replay:
          (_isPerfectToday && !wasPerfectToday) ||
          widget.celebrations != old.celebrations ||
          (widget.celebrationsEnabled && !old.celebrationsEnabled),
    );
  }

  /// Plays the flame's flicker for [hpFlameFlickerCycles] rounds when it is
  /// wanted and hasn't had its turn ([replay] gives it a new one), and stops
  /// it when it isn't wanted. At rest the phase is 0: the still, lit flame.
  void _syncFlicker({bool replay = false}) {
    if (replay) _flickerDone = false;
    final wanted =
        _isPerfectToday &&
        widget.celebrationsEnabled &&
        _shown &&
        !hpLighterEffects(context) &&
        hpRunAmbientLoops(context);
    if (!wanted) {
      if (_flicker.isAnimating) _flicker.stop();
      _flicker.value = 0;
      return;
    }
    if (_flickerDone || _flicker.isAnimating) return;
    _flicker.value = 0;
    _flicker.repeat(count: hpFlameFlickerCycles).then((_) {
      if (!mounted) return;
      _flickerDone = true;
      _flicker.value = 0;
    });
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    _burst.dispose();
    _flicker.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final ambientOn =
        _isPerfectToday &&
        widget.celebrationsEnabled &&
        !hpLighterEffects(context) &&
        hpRunAmbientLoops(context);

    final baseLabel =
        widget.semanticLabel ??
        (widget.empty
            ? 'No habits due'
            : 'Daily score ${widget.score.round()} percent');
    final fullLabel = _isPerfectToday && widget.streak > 0
        ? '$baseLabel, perfect day, ${widget.streak}-day streak'
        : _isPerfectToday
        ? '$baseLabel, perfect day'
        : baseLabel;

    return SizedBox.square(
      dimension: 56,
      child: Stack(
        clipBehavior: Clip.none,
        alignment: Alignment.center,
        children: [
          HpScoreRing(
            score: widget.empty ? 0 : widget.score,
            size: 56,
            strokeWidth: 5,
            labelOverride: widget.empty ? '–' : null,
            muted: widget.empty,
            semanticLabel: fullLabel,
          ),
          if (_isPerfectToday)
            Positioned.fill(
              // Its own layer: the looping flicker repaints 56 dp, not the
              // whole Today page around it.
              child: RepaintBoundary(
                child: IgnorePointer(
                  child: AnimatedBuilder(
                    animation: Listenable.merge([_burst, _flicker]),
                    builder: (context, _) {
                      final sec = _isLive && !noMotion && _burst.value < 0.999
                          ? _burst.value *
                                (_burstDuration.inMilliseconds / 1000)
                          : null;
                      return CustomPaint(
                        key: ValueKey(
                          'hp-celebration-art-${widget.celebrations}',
                        ),
                        painter: _RingCelebrationPainter(
                          liveSeconds: sec,
                          flickerPhase: ambientOn ? _flicker.value : 0.0,
                          flickerOn: ambientOn,
                          accent: tokens.acc,
                          badgeBg: tokens.bg,
                          gold: tokens.gold,
                        ),
                      );
                    },
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _RingCelebrationPainter extends CustomPainter {
  const _RingCelebrationPainter({
    required this.liveSeconds,
    required this.flickerPhase,
    required this.flickerOn,
    required this.accent,
    required this.badgeBg,
    required this.gold,
  });

  final double? liveSeconds;
  final double flickerPhase;
  final bool flickerOn;
  final Color accent;
  final Color badgeBg;
  final Color gold;

  static final _outerFlame = parseSvgPath(
    'M12 22c-4.4 0-7.8-2.9-7.8-7.2 0-3.8 2.2-6 3.8-7.9.3 2.2 1.3 3.2 2.5 3.5'
    '-.6-3.1-.3-6.3 1.3-9.6 2.2 4.1 7.6 7 7.6 13.8 0 4.4-3.1 7.4-7.4 7.4z',
  );
  static final _innerFlame = parseSvgPath(
    'M12 22c-2.2 0-3.9-1.5-3.9-3.7 0-1.9 1.2-3.1 2.2-4.1 0 1.2.6 1.9 1.6 2.2'
    '-.3-1.6 0-3.1.9-4.7 1.3 2.2 3 3.8 3 6.6 0 2.2-1.6 3.7-3.8 3.7z',
  );

  static const _embers = [
    (dx0: -10.0, dx: -10.0, r: 2.6, delay: 0.12),
    (dx0: 8.0, dx: 9.0, r: 2.2, delay: 0.24),
    (dx0: 0.0, dx: -3.0, r: 2.0, delay: 0.36),
    (dx0: -4.0, dx: 12.0, r: 2.2, delay: 0.48),
    (dx0: 10.0, dx: -12.0, r: 1.9, delay: 0.60),
  ];

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final sec = liveSeconds;

    if (sec != null) {
      // 3 expanding shockwave rings around the 56 dp ring
      const ringCurve = Cubic(0.2, 0.6, 0.4, 1.0);
      for (var i = 0; i < 3; i++) {
        final start = i * 0.18;
        const dur = 0.90;
        if (sec >= start && sec <= start + dur) {
          final t = ringCurve.transform(((sec - start) / dur).clamp(0.0, 1.0));
          final r = 27.0 + 18.0 * t;
          final alpha = 0.65 * (1.0 - t);
          canvas.drawCircle(
            center,
            r,
            Paint()
              ..color = accent.withValues(alpha: alpha)
              ..style = PaintingStyle.stroke
              ..strokeWidth = 2.4 - 1.2 * t,
          );
        }
      }

      // 5 rising embers
      for (final e in _embers) {
        const dur = 1.45;
        if (sec >= e.delay && sec <= e.delay + dur) {
          final t = Curves.easeOut.transform(
            ((sec - e.delay) / dur).clamp(0.0, 1.0),
          );
          final alpha = t < 0.2 ? t / 0.2 : 1.0 - (t - 0.2) / 0.8;
          final x = center.dx + e.dx0 + e.dx * t;
          final y = center.dy - 6.0 - 28.0 * t;
          final r = e.r * (1.0 - 0.55 * t);
          canvas.drawCircle(
            Offset(x, y),
            r,
            Paint()..color = gold.withValues(alpha: alpha.clamp(0.0, 1.0)),
          );
        }
      }
    }

    // Corner flame badge at bottom-right of the 56 dp ring
    double flameScale = 1.0;
    double flameAlpha = 1.0;
    if (sec != null && sec < 0.60) {
      final p = (sec / 0.60).clamp(0.0, 1.0);
      flameScale = 0.25 + 0.75 * HpCurves.springTick.transform(p);
      flameAlpha = (p / 0.35).clamp(0.0, 1.0);
    }
    final flicker = flickerOn
        ? 0.5 - 0.5 * math.cos(flickerPhase * math.pi * 2)
        : 0.0;
    final flickY = 1.0 + 0.06 * flicker;

    final badgeCenter = Offset(size.width - 5, size.height - 5);
    canvas.save();
    canvas.translate(badgeCenter.dx, badgeCenter.dy);
    canvas.scale(flameScale, flameScale * flickY);

    // Soft halo behind flame so it reads crisply over the ring stroke in all 4 themes
    canvas.drawCircle(
      Offset.zero,
      9.5,
      Paint()..color = badgeBg.withValues(alpha: 0.92 * flameAlpha),
    );
    canvas.translate(-7.5, -8.5);
    canvas.scale(15.0 / 24.0);
    canvas.drawPath(
      _outerFlame,
      Paint()..color = accent.withValues(alpha: flameAlpha),
    );
    canvas.drawPath(
      _innerFlame,
      Paint()
        ..color = Color.lerp(
          accent,
          Colors.white,
          0.52,
        )!.withValues(alpha: flameAlpha),
    );
    canvas.restore();
  }

  @override
  bool shouldRepaint(_RingCelebrationPainter old) =>
      old.liveSeconds != liveSeconds ||
      old.flickerPhase != flickerPhase ||
      old.flickerOn != flickerOn ||
      old.accent != accent ||
      old.badgeBg != badgeBg ||
      old.gold != gold;
}
