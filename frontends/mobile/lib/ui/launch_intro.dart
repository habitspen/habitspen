import 'package:flutter/material.dart';

import 'hp_icons.dart';
import 'hp_theme.dart';

/// Size of the logo tile on Android's own splash screen: the 108 dp launcher
/// foreground drawn at 288 dp, whose notebook tile spans 68.8 of its 108 dp
/// (`res/drawable/ic_launcher_foreground.xml`). The intro's first frame draws
/// the same logo at the same place, so the hand-over doesn't jump.
const double hpSplashMarkSize = 288 * 68.8 / 108;

/// How long the intro holds Android's splash picture before anything moves.
/// Android 12 and later fade their splash out over the app's first frames;
/// when the logo already shrank under that fade, it showed twice for a few
/// frames (seen on a Galaxy A15, 17 Dec 2026).
const Duration hpLaunchIntroHold = Duration(milliseconds: 160);

/// The short animation after Android's splash screen on a cold start: the
/// logo settles, the wordmark slides in under it, then the whole card fades
/// into the app, which has been building underneath all along. About 0.8 s;
/// a 0.2 s fade with Reduce motion on; both after [hpLaunchIntroHold].
class HpLaunchIntro extends StatefulWidget {
  const HpLaunchIntro({
    super.key,
    required this.reduceMotion,
    required this.onDone,
  });

  final bool reduceMotion;
  final VoidCallback onDone;

  @override
  State<HpLaunchIntro> createState() => _HpLaunchIntroState();
}

class _HpLaunchIntroState extends State<HpLaunchIntro>
    with SingleTickerProviderStateMixin {
  late final int _moveMs = widget.reduceMotion ? 200 : 820;
  late final AnimationController _t = AnimationController(
    vsync: this,
    duration: Duration(
      milliseconds: hpLaunchIntroHold.inMilliseconds + _moveMs,
    ),
  );

  /// The animation's progress after the hold (0 until it ends).
  double get _moved {
    final total = hpLaunchIntroHold.inMilliseconds + _moveMs;
    final elapsed = _t.value * total - hpLaunchIntroHold.inMilliseconds;
    return (elapsed / _moveMs).clamp(0.0, 1.0);
  }

  @override
  void initState() {
    super.initState();
    _t.forward().whenCompleteOrCancel(() {
      if (mounted) widget.onDone();
    });
  }

  @override
  void dispose() {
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
                child: const _IntroCard(settle: 0, word: 0, scale: 1),
              );
            }
            // 0–55%: the logo settles and the wordmark arrives;
            // 55–100%: the card fades out as it grows a touch.
            final settle = Curves.easeOutCubic.transform(
              (v / 0.55).clamp(0.0, 1.0),
            );
            final word = Curves.easeOutCubic.transform(
              ((v - 0.18) / 0.4).clamp(0.0, 1.0),
            );
            final out = Curves.easeInCubic.transform(
              ((v - 0.55) / 0.45).clamp(0.0, 1.0),
            );
            return Opacity(
              opacity: 1 - out,
              child: _IntroCard(
                settle: settle,
                word: word,
                scale: 1 + 0.06 * out,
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
  });

  /// 0 = the logo as Android's splash drew it, 1 = settled above the name.
  final double settle;

  /// How far the wordmark has come in (0–1).
  final double word;

  final double scale;

  static const double _settledSize = 112;
  static const double _lift = 30;
  static const double _wordSize = 30;

  @override
  Widget build(BuildContext context) {
    final mark = hpSplashMarkSize + (_settledSize - hpSplashMarkSize) * settle;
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
              child: HpBrandMark(
                size: mark,
                tileColor: Colors.white,
                accentColor: HpColors.accent,
              ),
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
                child: Opacity(
                  opacity: word,
                  child: Text.rich(
                    TextSpan(
                      text: 'Habits',
                      // The intro sits above every page's text style: without
                      // decoration: none, Flutter's fallback style would draw a
                      // yellow double underline under the name.
                      style: TextStyle(
                        decoration: TextDecoration.none,
                        fontFamily: HpFonts.display,
                        fontSize: _wordSize,
                        fontWeight: FontWeight.w600,
                        letterSpacing: -0.5,
                        color: const Color(0xFF0A0A0A),
                      ),
                      children: [
                        TextSpan(
                          text: ' Pen',
                          style: TextStyle(
                            fontFamily: HpFonts.display,
                            fontSize: _wordSize,
                            fontWeight: FontWeight.w300,
                            color: HpColors.accent,
                          ),
                        ),
                      ],
                    ),
                    textDirection: TextDirection.ltr,
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
