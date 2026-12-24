import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import 'hp_icons.dart';
import 'hp_theme.dart';

/// Size of the logo tile on Android's own splash screen: the 108 dp launcher
/// foreground drawn at 288 dp, whose notebook tile spans 68.8 of its 108 dp
/// (`res/drawable/ic_launcher_foreground.xml`). The intro's first frame draws
/// the same logo at the same place, so the hand-over doesn't jump.
const double hpSplashMarkSize = 288 * 68.8 / 108;

/// How long the intro holds Android's splash picture before anything moves.
/// Gives Today's first frame time to finish cleanly before motion starts.
const hpLaunchIntroHold = Duration(milliseconds: 260);

/// The short animation after Android's splash screen on a cold start: the
/// logo settles, the wordmark slides in under it, then the whole card fades
/// into the app, which has been building underneath all along. About 0.78 s
/// after the 260 ms hold (~1.04 s total); a 0.2 s fade with Reduce motion on.
class HpLaunchIntro extends StatefulWidget {
  const HpLaunchIntro({
    super.key,
    required this.reduceMotion,
    required this.onDone,
    this.onRevealProgress,
  });

  final bool reduceMotion;
  final VoidCallback onDone;

  /// Called during the final fade-out (`0.0` → `1.0`) so the underlying app can
  /// perform a subtle GPU-only settle.
  final ValueChanged<double>? onRevealProgress;

  @override
  State<HpLaunchIntro> createState() => _HpLaunchIntroState();
}

class _HpLaunchIntroState extends State<HpLaunchIntro>
    with SingleTickerProviderStateMixin {
  late final int _moveMs = widget.reduceMotion ? 200 : 780;
  late final int _totalMs = hpLaunchIntroHold.inMilliseconds + _moveMs;
  late final AnimationController _t = AnimationController(
    vsync: this,
    duration: Duration(milliseconds: _totalMs),
  );

  CurvedAnimation? _settleCurve;
  CurvedAnimation? _wordCurve;
  late final CurvedAnimation _outCurve;
  late final Animation<double> _fadeOut;
  late final Animation<double> _cardScale;

  // Cached once in RepaintBoundaries so the GPU scales/translates textures
  // instead of re-rasterizing vector paths on every frame.
  final Widget _cachedMark = RepaintBoundary(
    child: HpBrandMark(
      size: hpSplashMarkSize,
      tileColor: Colors.white,
      accentColor: HpColors.accent,
    ),
  );
  final Widget _cachedWordmark = RepaintBoundary(
    child: Text.rich(
      TextSpan(
        text: 'Habits',
        // The intro sits above every page's text style: without
        // decoration: none, Flutter's fallback style would draw a
        // yellow double underline under the name.
        style: TextStyle(
          decoration: TextDecoration.none,
          fontFamily: HpFonts.display,
          fontSize: _IntroCard._wordSize,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.5,
          color: const Color(0xFF0A0A0A),
        ),
        children: [
          TextSpan(
            text: ' Pen',
            style: TextStyle(
              fontFamily: HpFonts.display,
              fontSize: _IntroCard._wordSize,
              fontWeight: FontWeight.w300,
              color: HpColors.accent,
            ),
          ),
        ],
      ),
      textDirection: TextDirection.ltr,
    ),
  );

  double _lastReveal = 0.0;

  /// The animation's progress after the hold (0 until it ends).
  double get _moved {
    final elapsed = _t.value * _totalMs - hpLaunchIntroHold.inMilliseconds;
    return (elapsed / _moveMs).clamp(0.0, 1.0);
  }

  @override
  void initState() {
    super.initState();
    final holdFrac = hpLaunchIntroHold.inMilliseconds / _totalMs;
    if (widget.reduceMotion) {
      _outCurve = CurvedAnimation(
        parent: _t,
        curve: Interval(holdFrac, 1.0, curve: Curves.linear),
      );
      _fadeOut = Tween<double>(begin: 1.0, end: 0.0).animate(_outCurve);
      _cardScale = const AlwaysStoppedAnimation<double>(1.0);
    } else {
      // 0–52% after hold: logo settles and wordmark arrives;
      // 52–100% after hold: single cached RepaintBoundary fades out & scales.
      final settleEndFrac =
          (hpLaunchIntroHold.inMilliseconds + 0.52 * _moveMs) / _totalMs;
      final wordStartFrac =
          (hpLaunchIntroHold.inMilliseconds + 0.16 * _moveMs) / _totalMs;
      final wordEndFrac =
          (hpLaunchIntroHold.inMilliseconds + 0.54 * _moveMs) / _totalMs;
      _settleCurve = CurvedAnimation(
        parent: _t,
        curve: Interval(holdFrac, settleEndFrac, curve: Curves.easeOutCubic),
      );
      _wordCurve = CurvedAnimation(
        parent: _t,
        curve: Interval(wordStartFrac, wordEndFrac, curve: Curves.easeOutCubic),
      );
      _outCurve = CurvedAnimation(
        parent: _t,
        curve: Interval(settleEndFrac, 1.0, curve: Curves.easeInOutCubic),
      );
      _fadeOut = Tween<double>(begin: 1.0, end: 0.0).animate(_outCurve);
      _cardScale = Tween<double>(begin: 1.0, end: 1.05).animate(_outCurve);
    }
    _t.addListener(_notifyReveal);
    _t.forward().whenCompleteOrCancel(() {
      if (mounted) {
        widget.onRevealProgress?.call(1.0);
        widget.onDone();
      }
    });
  }

  void _notifyReveal() {
    final cb = widget.onRevealProgress;
    if (cb == null || widget.reduceMotion) return;
    final out = Curves.easeOutCubic.transform(
      ((_moved - 0.52) / 0.48).clamp(0.0, 1.0),
    );
    if (out != _lastReveal) {
      _lastReveal = out;
      cb(out);
    }
  }

  @override
  void dispose() {
    _t.removeListener(_notifyReveal);
    _settleCurve?.dispose();
    _wordCurve?.dispose();
    _outCurve.dispose();
    _t.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      key: const ValueKey('hp-launch-intro'),
      child: FadeTransition(
        opacity: _fadeOut,
        child: ScaleTransition(
          scale: _cardScale,
          child: RepaintBoundary(
            child: widget.reduceMotion
                ? ColoredBox(
                    // Android's splash is white in every theme, so the intro is too.
                    color: Colors.white,
                    child: Center(child: _cachedMark),
                  )
                : _IntroCard(
                    settle: _settleCurve!,
                    word: _wordCurve!,
                    markChild: _cachedMark,
                    wordmarkChild: _cachedWordmark,
                  ),
          ),
        ),
      ),
    );
  }
}

class _IntroCard extends StatelessWidget {
  const _IntroCard({
    required this.settle,
    required this.word,
    required this.markChild,
    required this.wordmarkChild,
  });

  /// 0 = the logo as Android's splash drew it, 1 = settled above the name.
  final Animation<double> settle;

  /// How far the wordmark has come in (0–1).
  final Animation<double> word;

  final Widget markChild;
  final Widget wordmarkChild;

  static const double _settledSize = 112;
  static const double _lift = 30;
  static const double _wordSize = 30;

  @override
  Widget build(BuildContext context) {
    return ColoredBox(
      // Android's splash is white in every theme, so the intro is too.
      color: Colors.white,
      child: Stack(
        alignment: Alignment.center,
        children: [
          AnimatedBuilder(
            animation: settle,
            child: markChild,
            builder: (context, child) {
              final s = settle.value;
              final markScale =
                  1.0 + ((_settledSize / hpSplashMarkSize) - 1.0) * s;
              return Transform.translate(
                offset: Offset(0, -_lift * s),
                child: Transform.scale(scale: markScale, child: child),
              );
            },
          ),
          FadeTransition(
            opacity: word,
            child: AnimatedBuilder(
              animation: word,
              child: wordmarkChild,
              builder: (context, child) => Transform.translate(
                offset: Offset(
                  0,
                  _settledSize / 2 -
                      _lift +
                      18 +
                      _wordSize / 2 +
                      10 * (1 - word.value),
                ),
                child: child,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
