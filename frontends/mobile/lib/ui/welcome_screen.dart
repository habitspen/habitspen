import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/device_feedback.dart';
import 'account_screens.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'login_screen.dart';
import 'welcome_preview.dart';

/// First screen on a fresh install: a live, interactive in-memory preview of
/// the Today page above the headline and the two entry choices (using the app
/// without an account, or logging in / signing up).
class WelcomeScreen extends StatefulWidget {
  const WelcomeScreen({
    super.key,
    @visibleForTesting this.autoplayDemoForTest,
    @visibleForTesting this.onStartGuestOverride,
  });

  static const guestLabel = 'Start without an account';
  static const accountLabel = 'Log in or sign up';
  static const headline = 'One small habit\na day.';
  static const subLine =
      'Tick it off, watch your day fill up, and write a line about how it went.';

  /// Test hook forwarded to [WelcomeTodayPreview.autoplayOverride].
  @visibleForTesting
  final bool? autoplayDemoForTest;

  /// Optional test hook to intercept starting guest mode (e.g. to inspect the
  /// loading state and double-tap lock before navigation completes).
  @visibleForTesting
  final VoidCallback? onStartGuestOverride;

  @override
  State<WelcomeScreen> createState() => _WelcomeScreenState();
}

class _WelcomeScreenState extends State<WelcomeScreen> {
  bool _startingGuest = false;

  void _handleStartGuest(AppController app) {
    if (_startingGuest) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    setState(() => _startingGuest = true);
    final override = widget.onStartGuestOverride;
    if (override != null) {
      override();
      return;
    }
    app.startGuest();
  }

  void _handleOpenLogin() {
    if (_startingGuest) return;
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        settings: const RouteSettings(name: loginRouteName),
        builder: (_) => const LoginScreen(showBack: true),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final notice = app.notice;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final pageBg = tokens.isGlass
        ? Colors.transparent
        : (tokens.isDark ? tokens.bg : tokens.deskBg);

    return HpBackdrop(
      child: HpSurface(
        background: pageBg,
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: SafeArea(
            bottom: false,
            child: LayoutBuilder(
              builder: (context, constraints) {
                final bottomPad = math.max(14.0, bottomInset + 10.0);
                final availH = math.max(0.0, constraints.maxHeight - bottomPad);
                final narrow = constraints.maxWidth < 350;
                final compact = availH < 680 || narrow;
                final hPad = narrow ? 14.0 : 20.0;
                final topPad = compact ? 6.0 : 12.0;

                return Padding(
                  padding: EdgeInsets.fromLTRB(hPad, topPad, hPad, bottomPad),
                  child: Center(
                    child: ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 420),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Expanded(
                            child: LayoutBuilder(
                              builder: (context, upperConstraints) {
                                final colWidth = math.max(
                                  upperConstraints.maxWidth,
                                  320.0,
                                );
                                return Center(
                                  child: FittedBox(
                                    fit: BoxFit.scaleDown,
                                    alignment: Alignment.center,
                                    child: SizedBox(
                                      width: colWidth,
                                      child: Column(
                                        mainAxisSize: MainAxisSize.min,
                                        crossAxisAlignment:
                                            CrossAxisAlignment.stretch,
                                        children: [
                                          Center(
                                            child: FittedBox(
                                              fit: BoxFit.scaleDown,
                                              child: HpBrandLockup(
                                                markSize: compact ? 30 : 34,
                                                fontSize: compact ? 20 : 21,
                                                gap: 9,
                                              ),
                                            ),
                                          ),
                                          SizedBox(height: compact ? 8 : 14),
                                          RepaintBoundary(
                                            child: WelcomeTodayPreview(
                                              autoplayOverride:
                                                  widget.autoplayDemoForTest,
                                              compact: compact,
                                              paused: _startingGuest,
                                            ),
                                          ),
                                          SizedBox(height: compact ? 10 : 18),
                                          HpPageTitle(
                                            WelcomeScreen.headline,
                                            fontSize: compact ? 31 : 35,
                                            letterSpacing: -0.7,
                                            textAlign: TextAlign.center,
                                          ),
                                          SizedBox(height: compact ? 6 : 10),
                                          Padding(
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 8,
                                            ),
                                            child: Text(
                                              WelcomeScreen.subLine,
                                              textAlign: TextAlign.center,
                                              style: HpType.body(
                                                compact ? 15 : 16,
                                                weight: FontWeight.w400,
                                                color: tokens.mute,
                                                height: 1.38,
                                              ),
                                            ),
                                          ),
                                          HpAuthMessage(note: notice),
                                        ],
                                      ),
                                    ),
                                  ),
                                );
                              },
                            ),
                          ),
                          SizedBox(height: compact ? 10 : 14),
                          _WelcomePrimaryButton(
                            key: const ValueKey('hp-welcome-guest'),
                            label: WelcomeScreen.guestLabel,
                            loading: _startingGuest,
                            minHeight: compact ? 52 : 56,
                            onPressed: () => _handleStartGuest(app),
                          ),
                          SizedBox(height: compact ? 6 : 8),
                          _WelcomeSecondaryButton(
                            key: const ValueKey('hp-welcome-login'),
                            label: WelcomeScreen.accountLabel,
                            enabled: !_startingGuest,
                            minHeight: compact ? 48 : 52,
                            onPressed: _handleOpenLogin,
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              },
            ),
          ),
        ),
      ),
    );
  }
}

/// 56 px pill primary CTA: black (`tokens.rev`) fill, subtle top specular edge,
/// soft drop shadow, and a 40 px orange arrow circle on the right.
///
/// Supports pressed (scale 0.97 + lighter fill + tighter shadow + arrow +3 px
/// right nudge, 110 ms in / spring back out), loading (fixed-width spinner +
/// "Setting up…", blocks double taps), disabled, and 2 px orange focus ring.
class _WelcomePrimaryButton extends StatefulWidget {
  const _WelcomePrimaryButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.loading = false,
    this.minHeight = 56,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool loading;
  final double minHeight;

  @override
  State<_WelcomePrimaryButton> createState() => _WelcomePrimaryButtonState();
}

class _WelcomePrimaryButtonState extends State<_WelcomePrimaryButton>
    with SingleTickerProviderStateMixin {
  bool _down = false;
  bool _focused = false;

  late final AnimationController _pressCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 110),
    reverseDuration: const Duration(milliseconds: 260),
    value: 0.0,
  );

  bool get _interactive => widget.onPressed != null && !widget.loading;
  bool get _disabled => widget.onPressed == null && !widget.loading;

  void _setDown(bool down) {
    if (_down == down) return;
    _down = down;
    if (hpNoMotion(context)) {
      _pressCtrl.value = down ? 1.0 : 0.0;
    } else if (down) {
      _pressCtrl.forward();
    } else {
      _pressCtrl.reverse();
    }
  }

  @override
  void didUpdateWidget(covariant _WelcomePrimaryButton old) {
    super.didUpdateWidget(old);
    if (!_interactive && _down) {
      _setDown(false);
    }
  }

  @override
  void dispose() {
    _pressCtrl.dispose();
    super.dispose();
  }

  void _trigger() {
    if (!_interactive) return;
    widget.onPressed?.call();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final textScale = MediaQuery.textScalerOf(context).scale(14) / 14.0;
    final balanceLeft = textScale <= 1.25 && !widget.loading;
    final radius = BorderRadius.circular(999);
    final baseFill = tokens.rev;
    final pressedFill = Color.lerp(
      baseFill,
      Colors.white,
      tokens.isDark ? 0.08 : 0.12,
    )!;
    final topHighlight = _disabled
        ? null
        : (tokens.isGlass
              ? tokens.raiseTopHighlight
              : Color(tokens.isDark ? 0x1AFFFFFF : 0x29FFFFFF));

    return FocusableActionDetector(
      enabled: _interactive,
      onShowFocusHighlight: (v) {
        if (_focused != v) setState(() => _focused = v);
      },
      actions: <Type, Action<Intent>>{
        ActivateIntent: CallbackAction<ActivateIntent>(
          onInvoke: (_) {
            _trigger();
            return null;
          },
        ),
      },
      child: Semantics(
        container: true,
        button: true,
        enabled: _interactive,
        label: widget.loading ? 'Setting up' : widget.label,
        excludeSemantics: true,
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTapDown: _interactive ? (_) => _setDown(true) : null,
          onTapUp: _interactive ? (_) => _setDown(false) : null,
          onTapCancel: _interactive ? () => _setDown(false) : null,
          onTap: _interactive ? _trigger : null,
          child: Opacity(
            opacity: _disabled ? 0.45 : 1.0,
            child: AnimatedBuilder(
              animation: _pressCtrl,
              builder: (context, _) {
                final v = _pressCtrl.value;
                final pressing = _pressCtrl.status != AnimationStatus.reverse;
                final eased = noMotion
                    ? v
                    : (pressing
                          ? Curves.easeOut.transform(v)
                          : (1.0 - HpCurves.springSoft.transform(1.0 - v)));
                final scale = noMotion ? 1.0 : (1.0 - 0.03 * eased);
                final fill = Color.lerp(baseFill, pressedFill, v)!;
                final arrowDx = noMotion ? 0.0 : 3.0 * eased.clamp(0.0, 1.2);
                final shadows = _shadows(tokens, v);

                return Transform.scale(
                  scale: scale,
                  child: Container(
                    padding: const EdgeInsets.all(2),
                    decoration: BoxDecoration(
                      borderRadius: radius,
                      border: Border.all(
                        color: _focused ? tokens.acc : Colors.transparent,
                        width: 2,
                      ),
                    ),
                    child: HpFrost(
                      borderRadius: radius,
                      sigma: tokens.surfaceBlurSigma,
                      topHighlight: topHighlight,
                      shadows: shadows,
                      child: Container(
                        width: double.infinity,
                        constraints: BoxConstraints(
                          minHeight: widget.minHeight,
                        ),
                        padding: EdgeInsets.fromLTRB(
                          balanceLeft ? 56 : 20,
                          8,
                          widget.loading ? 20 : 8,
                          8,
                        ),
                        decoration: BoxDecoration(
                          color: fill,
                          borderRadius: radius,
                          border: tokens.isDark && !_disabled
                              ? Border.all(color: tokens.raiseBorder, width: 1)
                              : null,
                        ),
                        child: widget.loading
                            ? Row(
                                mainAxisAlignment: MainAxisAlignment.center,
                                mainAxisSize: MainAxisSize.max,
                                children: [
                                  SizedBox(
                                    width: 16,
                                    height: 16,
                                    child: CircularProgressIndicator(
                                      strokeWidth: 2.2,
                                      color: tokens.revi,
                                    ),
                                  ),
                                  const SizedBox(width: 10),
                                  Flexible(
                                    child: Text(
                                      'Setting up…',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: HpType.display(
                                        17,
                                        weight: FontWeight.w500,
                                        color: tokens.revi,
                                        height: 1.15,
                                      ),
                                    ),
                                  ),
                                ],
                              )
                            : Row(
                                crossAxisAlignment: CrossAxisAlignment.center,
                                children: [
                                  Expanded(
                                    child: FittedBox(
                                      fit: BoxFit.scaleDown,
                                      child: Text(
                                        widget.label,
                                        maxLines: 1,
                                        textAlign: TextAlign.center,
                                        style: HpType.display(
                                          17,
                                          weight: FontWeight.w500,
                                          color: tokens.revi,
                                          height: 1.15,
                                        ),
                                      ),
                                    ),
                                  ),
                                  const SizedBox(width: 8),
                                  Container(
                                    width: 40,
                                    height: 40,
                                    decoration: BoxDecoration(
                                      color: tokens.acc,
                                      shape: BoxShape.circle,
                                    ),
                                    alignment: Alignment.center,
                                    child: Transform.translate(
                                      offset: Offset(arrowDx, 0),
                                      child: HpIcon(
                                        HpIconName.arrow,
                                        size: 19,
                                        strokeWidth: 2.4,
                                        color: tokens.sxk,
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                      ),
                    ),
                  ),
                );
              },
            ),
          ),
        ),
      ),
    );
  }

  List<BoxShadow> _shadows(HpTokens tokens, double pressT) {
    if (_disabled || tokens.id == HpThemeId.black) return const [];
    final blur = 16.0 - 9.0 * pressT;
    final y = 6.0 - 4.0 * pressT;
    final spread = -4.0 + 2.0 * pressT;
    final alpha = tokens.isDark
        ? (0.40 - 0.12 * pressT)
        : (0.18 - 0.06 * pressT);
    return [
      BoxShadow(
        color: Colors.black.withValues(alpha: alpha),
        blurRadius: blur,
        spreadRadius: spread,
        offset: Offset(0, y),
      ),
    ];
  }
}

/// 52 px pill secondary CTA: white (`tokens.raise` in Light, `tokens.card` in
/// Dark/Black/Glass) with a 1 px hairline border.
///
/// Supports pressed (surface grey + scale 0.98, 110 ms in / spring out),
/// disabled state, and 2 px orange focus ring.
class _WelcomeSecondaryButton extends StatefulWidget {
  const _WelcomeSecondaryButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.enabled = true,
    this.minHeight = 52,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool enabled;
  final double minHeight;

  @override
  State<_WelcomeSecondaryButton> createState() =>
      _WelcomeSecondaryButtonState();
}

class _WelcomeSecondaryButtonState extends State<_WelcomeSecondaryButton>
    with SingleTickerProviderStateMixin {
  bool _down = false;
  bool _focused = false;

  late final AnimationController _pressCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 110),
    reverseDuration: const Duration(milliseconds: 260),
    value: 0.0,
  );

  bool get _interactive => widget.enabled && widget.onPressed != null;

  void _setDown(bool down) {
    if (_down == down) return;
    _down = down;
    if (hpNoMotion(context)) {
      _pressCtrl.value = down ? 1.0 : 0.0;
    } else if (down) {
      _pressCtrl.forward();
    } else {
      _pressCtrl.reverse();
    }
  }

  @override
  void didUpdateWidget(covariant _WelcomeSecondaryButton old) {
    super.didUpdateWidget(old);
    if (!_interactive && _down) {
      _setDown(false);
    }
  }

  @override
  void dispose() {
    _pressCtrl.dispose();
    super.dispose();
  }

  void _trigger() {
    if (!_interactive) return;
    widget.onPressed?.call();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final radius = BorderRadius.circular(999);
    final restFill = tokens.isDark ? tokens.card : tokens.raise;
    final pressedFill = tokens.isDark ? tokens.hov : tokens.srf;
    final borderColor = tokens.isDark ? tokens.hairBorder : tokens.line;

    return FocusableActionDetector(
      enabled: _interactive,
      onShowFocusHighlight: (v) {
        if (_focused != v) setState(() => _focused = v);
      },
      actions: <Type, Action<Intent>>{
        ActivateIntent: CallbackAction<ActivateIntent>(
          onInvoke: (_) {
            _trigger();
            return null;
          },
        ),
      },
      child: Semantics(
        container: true,
        button: true,
        enabled: _interactive,
        label: widget.label,
        excludeSemantics: true,
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTapDown: _interactive ? (_) => _setDown(true) : null,
          onTapUp: _interactive ? (_) => _setDown(false) : null,
          onTapCancel: _interactive ? () => _setDown(false) : null,
          onTap: _interactive ? _trigger : null,
          child: Opacity(
            opacity: _interactive ? 1.0 : 0.45,
            child: AnimatedBuilder(
              animation: _pressCtrl,
              builder: (context, child) {
                final v = _pressCtrl.value;
                final pressing = _pressCtrl.status != AnimationStatus.reverse;
                final eased = noMotion
                    ? v
                    : (pressing
                          ? Curves.easeOut.transform(v)
                          : (1.0 - HpCurves.springSoft.transform(1.0 - v)));
                final scale = noMotion ? 1.0 : (1.0 - 0.02 * eased);
                final fill = Color.lerp(restFill, pressedFill, v)!;

                return Transform.scale(
                  scale: scale,
                  child: Container(
                    padding: const EdgeInsets.all(2),
                    decoration: BoxDecoration(
                      borderRadius: radius,
                      border: Border.all(
                        color: _focused ? tokens.acc : Colors.transparent,
                        width: 2,
                      ),
                    ),
                    child: HpFrost(
                      borderRadius: radius,
                      sigma: tokens.surfaceBlurSigma,
                      topHighlight: tokens.hairTopHighlight,
                      child: Container(
                        width: double.infinity,
                        constraints: BoxConstraints(
                          minHeight: widget.minHeight,
                        ),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 20,
                          vertical: 10,
                        ),
                        decoration: BoxDecoration(
                          color: fill,
                          borderRadius: radius,
                          border: Border.all(color: borderColor, width: 1),
                        ),
                        alignment: Alignment.center,
                        child: child,
                      ),
                    ),
                  ),
                );
              },
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Text(
                  widget.label,
                  maxLines: 1,
                  textAlign: TextAlign.center,
                  style: HpType.body(
                    16,
                    weight: FontWeight.w600,
                    color: tokens.ink,
                    height: 1.15,
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
