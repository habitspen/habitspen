import 'package:flutter/material.dart';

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
  late final AnimationController _t = AnimationController(
    vsync: this,
    duration: Duration(
      milliseconds: hpLaunchIntroHold.inMilliseconds + _moveMs,
    ),
  );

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
    final total = hpLaunchIntroHold.inMilliseconds + _moveMs;
    final elapsed = _t.value * total - hpLaunchIntroHold.inMilliseconds;
    return (elapsed / _moveMs).clamp(0.0, 1.0);
  }

  @override
  void initState() {
    super.initState();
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
    _t.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      key: const ValueKey('hp-launch-intro'),
      child: RepaintBoundary(
        child: AnimatedBuilder(
          animation: _t,
          builder: (context, _) {
            final v = _moved;
            if (widget.reduceMotion) {
              return Opacity(
                opacity: 1 - v,
                child: _IntroCard(
                  settle: 0,
                  word: 0,
                  scale: 1,
                  markChild: _cachedMark,
                  wordmarkChild: _cachedWordmark,
                ),
              );
            }
            // 0–52%: the logo settles and the wordmark arrives;
            // 52–100%: the card fades out as it grows a touch.
            final settle = Curves.easeOutCubic.transform(
              (v / 0.52).clamp(0.0, 1.0),
            );
            final word = Curves.easeOutCubic.transform(
              ((v - 0.16) / 0.38).clamp(0.0, 1.0),
            );
            final out = Curves.easeInOutCubic.transform(
              ((v - 0.52) / 0.48).clamp(0.0, 1.0),
            );
            return Opacity(
              opacity: 1 - out,
              child: _IntroCard(
                settle: settle,
                word: word,
                scale: 1 + 0.05 * out,
                markChild: _cachedMark,
                wordmarkChild: _cachedWordmark,
              ),
            );
          },
        ),
      ),
    );
  }
}

class _IntroCard extends StatelessWidget {
  const _IntroCard({
    required this.settle,
    required this.word,
    required this.scale,
    required this.markChild,
    required this.wordmarkChild,
  });

  /// 0 = the logo as Android's splash drew it, 1 = settled above the name.
  final double settle;

  /// How far the wordmark has come in (0–1).
  final double word;

  final double scale;
  final Widget markChild;
  final Widget wordmarkChild;

  static const double _settledSize = 112;
  static const double _lift = 30;
  static const double _wordSize = 30;

  @override
  Widget build(BuildContext context) {
    final markScale = 1.0 + ((_settledSize / hpSplashMarkSize) - 1.0) * settle;
    return ColoredBox(
      // Android's splash is white in every theme, so the intro is too.
      color: Colors.white,
      child: Transform.scale(
        scale: scale,
        child: Stack(
          alignment: Alignment.center,
          children: [
            Transform.translate(
              offset: Offset(0, -_lift * settle),
              child: Transform.scale(scale: markScale, child: markChild),
            ),
            if (word > 0)
              Transform.translate(
                offset: Offset(
                  0,
                  _settledSize / 2 -
                      _lift +
                      18 +
                      _wordSize / 2 +
                      10 * (1 - word),
                ),
                child: Opacity(opacity: word, child: wordmarkChild),
              ),
          ],
        ),
      ),
    );
  }
}
