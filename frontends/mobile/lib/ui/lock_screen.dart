import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// Covers the whole app with the lock screen while the app is locked, and
/// locks it whenever it goes to the background.
///
/// It sits above the app's navigator, so open pages and dialogs stay as
/// they were underneath and are back after unlocking.
class LockGate extends StatefulWidget {
  const LockGate({super.key, required this.controller, required this.child});

  final AppController controller;
  final Widget child;

  @override
  State<LockGate> createState() => _LockGateState();
}

class _LockGateState extends State<LockGate> {
  late final AppLifecycleListener _lifecycle;

  /// Set when the fingerprint prompt should open as soon as the app is in
  /// front: at a locked start, and after returning from the background.
  bool _promptDue = false;

  AppController get _app => widget.controller;

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(onHide: _hidden, onResume: _prompt);
    if (_app.locked) {
      _promptDue = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (WidgetsBinding.instance.lifecycleState ==
            AppLifecycleState.resumed) {
          _prompt();
        }
      });
    }
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    super.dispose();
  }

  void _hidden() {
    // The prompt itself can briefly hide the app; that is not leaving it,
    // except when turning off an already-enabled lock so app-switching can
    // never leave the app unlocked.
    if (_app.authenticating && !_app.disablingLock) return;
    _app.appHidden();
    _promptDue = _app.locked;
  }

  /// Opens the prompt once per return. After the user closes it, they
  /// choose when to try again, so it never reopens on its own in a loop.
  void _prompt() {
    if (!_promptDue) return;
    _promptDue = false;
    if (_app.locked) _app.unlock();
  }

  @override
  Widget build(BuildContext context) {
    final locked = _app.inApp && _app.locked;
    final noMotion = hpNoMotion(context);
    return Stack(
      fit: StackFit.expand,
      children: [
        // Out of reach for touch, focus, and screen readers while locked.
        ExcludeSemantics(
          excluding: locked,
          child: FocusScope(
            canRequestFocus: !locked,
            descendantsAreFocusable: !locked,
            child: AbsorbPointer(absorbing: locked, child: widget.child),
          ),
        ),
        AnimatedSwitcher(
          // A fade only: Remove animations makes it instant, Reduce motion
          // keeps a short fade; neither scales.
          duration: hpFadeDuration(context, const Duration(milliseconds: 280)),
          switchInCurve: HpCurves.easeOut,
          switchOutCurve: HpCurves.easeIn,
          transitionBuilder: (child, animation) => FadeTransition(
            opacity: animation,
            child: noMotion
                ? child
                : ScaleTransition(
                    scale: Tween(begin: 1.03, end: 1.0).animate(animation),
                    child: child,
                  ),
          ),
          child: locked
              // Its own overlay, since it sits above the app's navigator
              // (tooltips and the like need one).
              ? PopScope(
                  key: const ValueKey('lock'),
                  canPop: false,
                  child: Overlay(
                    initialEntries: [
                      OverlayEntry(
                        builder: (_) => LockScreen(controller: _app),
                      ),
                    ],
                  ),
                )
              : const SizedBox.shrink(key: ValueKey('open')),
        ),
      ],
    );
  }
}

/// Theme-aware Habits Pen lock screen: opaque backdrop (never exposes unlocked
/// content behind Liquid Glass), notebook mark, Outfit heading with orange
/// stop, status line, and circular fingerprint unlock button.
class LockScreen extends StatelessWidget {
  const LockScreen({super.key, required this.controller});

  final AppController controller;

  @override
  Widget build(BuildContext context) =>
      ListenableBuilder(listenable: controller, builder: _build);

  Widget _build(BuildContext context, Widget? _) {
    final tokens = context.hp;
    final app = controller;
    final message = app.lockMessage;
    final noMotion = hpNoMotion(context);
    final circleRadius = BorderRadius.circular(48);

    return HpBackdrop(
      child: HpSurface(
        background: Colors.transparent,
        child: Material(
          color: Colors.transparent,
          child: SafeArea(
            // Scrolls when the text size (or a short screen) needs more room,
            // and fills the screen otherwise.
            child: LayoutBuilder(
              builder: (context, viewport) => SingleChildScrollView(
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: viewport.maxHeight),
                  child: IntrinsicHeight(
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 32),
                      child: Column(
                        children: [
                          const Spacer(flex: 3),
                          const HpBrandMark(size: 76),
                          const SizedBox(height: 28),
                          const HpPageTitle(
                            'Habits Pen is locked.',
                            fontSize: 34,
                            letterSpacing: -1.0,
                            textAlign: TextAlign.center,
                          ),
                          const SizedBox(height: 10),
                          // A live region: a failed fingerprint is read out when it shows.
                          Semantics(
                            liveRegion: message != null,
                            child: AnimatedSwitcher(
                              duration: hpFadeDuration(
                                context,
                                const Duration(milliseconds: 220),
                              ),
                              child: Text(
                                message ?? 'Use your fingerprint to open it.',
                                key: ValueKey(message),
                                textAlign: TextAlign.center,
                                style: HpType.body(
                                  16,
                                  weight: message == null
                                      ? FontWeight.w500
                                      : FontWeight.w600,
                                  color: message == null
                                      ? tokens.mute
                                      : tokens.del,
                                  height: 1.4,
                                ),
                              ),
                            ),
                          ),
                          const Spacer(flex: 2),
                          TweenAnimationBuilder<double>(
                            tween: Tween(
                              begin: noMotion ? 1.0 : 0.72,
                              end: 1.0,
                            ),
                            duration: hpDuration(
                              context,
                              const Duration(milliseconds: 480),
                            ),
                            curve: HpCurves.spring,
                            builder: (context, scale, child) =>
                                Transform.scale(scale: scale, child: child),
                            child: Tooltip(
                              message: 'Unlock',
                              child: HpPress(
                                pressedScale: 0.94,
                                semanticLabel: 'Unlock',
                                enabled: !app.authenticating,
                                onTap: app.authenticating ? null : app.unlock,
                                child: AnimatedOpacity(
                                  opacity: app.authenticating ? 0.65 : 1.0,
                                  duration: hpFadeDuration(
                                    context,
                                    const Duration(milliseconds: 180),
                                  ),
                                  child: HpFrost(
                                    borderRadius: circleRadius,
                                    sigma: tokens.isGlass
                                        ? tokens.surfaceBlurSigma
                                        : 0,
                                    topHighlight: tokens.isGlass
                                        ? tokens.raiseTopHighlight
                                        : null,
                                    shadows: tokens.isDark
                                        ? tokens.raiseShadows
                                        : const [
                                            BoxShadow(
                                              color: Color(0x330A0A0A),
                                              blurRadius: 24,
                                              spreadRadius: -6,
                                              offset: Offset(0, 12),
                                            ),
                                          ],
                                    child: Container(
                                      width: 96,
                                      height: 96,
                                      decoration: BoxDecoration(
                                        color: tokens.isDark
                                            ? tokens.raise
                                            : tokens.rev,
                                        shape: BoxShape.circle,
                                        border: Border.all(
                                          color: tokens.acc,
                                          width: 2.5,
                                        ),
                                      ),
                                      alignment: Alignment.center,
                                      child: HpIcon(
                                        HpIconName.finger,
                                        size: 44,
                                        strokeWidth: 1.9,
                                        color: tokens.acc,
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(height: 16),
                          Text(
                            'Tap to unlock',
                            style: HpType.body(
                              15,
                              weight: FontWeight.w600,
                              color: tokens.mute,
                            ),
                          ),
                          const Spacer(flex: 2),
                        ],
                      ),
                    ),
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
