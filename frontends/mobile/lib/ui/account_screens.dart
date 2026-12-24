/// Habits Pen account screen building blocks and secondary flows
/// (ForgotPasswordScreen, SignUpScreen alias).
library;

import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../core/cooldown.dart';
import '../data/api_client.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'login_screen.dart';
import 'reset_code_screen.dart';

// ---------------------------------------------------------------- Habits Pen auth building blocks

/// The phone account layout (matches `AuthSignup.dc.html` & web `< 900 px`):
/// logo + wordmark at top, content centred vertically when room permits,
/// scrolling smoothly when the keyboard opens.
/// The login screen's route name when it is opened on top of another screen
/// (the welcome screen, guest Settings), so "Log in" after a password reset
/// returns to it rather than to the very first screen.
const loginRouteName = 'login';

/// Pops back to the login screen: the first screen, or the one opened above.
bool isLoginRoute(Route<dynamic> route) =>
    route.isFirst || route.settings.name == loginRouteName;

class HpAuthScaffold extends StatelessWidget {
  const HpAuthScaffold({
    super.key,
    required this.child,
    this.showBack = false,
    this.footer,
  });

  final Widget child;
  final bool showBack;
  final Widget? footer;

  @override
  Widget build(BuildContext context) {
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    return HpBackdrop(
      child: HpSurface(
        background: Colors.transparent,
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: SafeArea(
            bottom: false,
            child: LayoutBuilder(
              builder: (context, constraints) {
                final minHeight = math.max(
                  0.0,
                  constraints.maxHeight -
                      16.0 -
                      math.max(20.0, bottomPad + 16.0),
                );
                return SingleChildScrollView(
                  keyboardDismissBehavior:
                      ScrollViewKeyboardDismissBehavior.onDrag,
                  padding: EdgeInsets.fromLTRB(
                    20,
                    16,
                    20,
                    math.max(20.0, bottomPad + 16.0),
                  ),
                  child: ConstrainedBox(
                    constraints: BoxConstraints(minHeight: minHeight),
                    child: Align(
                      alignment: Alignment.topCenter,
                      child: ConstrainedBox(
                        constraints: BoxConstraints(
                          maxWidth: 420,
                          minHeight: minHeight,
                        ),
                        child: AutofillGroup(
                          child: Column(
                            mainAxisAlignment: footer != null
                                ? MainAxisAlignment.spaceBetween
                                : MainAxisAlignment.start,
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  const SizedBox(height: 8),
                                  Row(
                                    children: [
                                      if (showBack) ...[
                                        Tooltip(
                                          message: 'Back',
                                          child: HpCircleButton(
                                            icon: HpIconName.left,
                                            size: 44,
                                            iconSize: 20,
                                            raised: false,
                                            semanticLabel: 'Back',
                                            onTap: () =>
                                                Navigator.of(context)
                                                    .maybePop(),
                                          ),
                                        ),
                                        const SizedBox(width: 12),
                                      ],
                                      const Flexible(
                                        child: FittedBox(
                                          fit: BoxFit.scaleDown,
                                          alignment: Alignment.centerLeft,
                                          child: HpBrandLockup(markSize: 52),
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 36),
                                  child,
                                ],
                              ),
                              if (footer != null)
                                Padding(
                                  padding: const EdgeInsets.only(top: 20),
                                  child: footer!,
                                ),
                            ],
                          ),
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
}

/// Hidden-password dots (and the `••••••••` placeholder): Outfit SemiBold's
/// bullet (0.227 em; Urbanist's is a tiny 0.12 em) at 20 px, so each dot is
/// about 4.5 dp wide and 10 dp from the next, like the web app's 22 px
/// system bullet and Android's own password boxes, and no bigger than the
/// lowercase letters of the email above it. Was 30 px (7 dp dots, "way too
/// big", the owner, 15 Dec 2026). The line is exactly as tall as the 17 px
/// text, so Show/Hide never moves anything.
TextStyle hpPasswordDotStyle(Color color) => HpType.display(
  20,
  weight: FontWeight.w600,
  color: color,
  height: 17 * 1.25 / 20,
  letterSpacing: 3.2,
);

/// 64 px rounded Habits Pen input with top inside label, orange focus ring,
/// and red error border.
class HpAuthField extends StatefulWidget {
  const HpAuthField({
    super.key,
    required this.controller,
    required this.label,
    this.hint,
    this.keyboardType,
    this.textInputAction = TextInputAction.next,
    this.textCapitalization = TextCapitalization.none,
    this.autocorrect = false,
    this.autofillHints,
    this.maxLength,
    this.invalid = false,
    this.obscureText = false,
    this.trailing,
    this.onChanged,
    this.onSubmitted,
    this.focusNode,
  });

  final TextEditingController controller;
  final String label;
  final String? hint;
  final TextInputType? keyboardType;
  final TextInputAction textInputAction;
  final TextCapitalization textCapitalization;
  final bool autocorrect;
  final Iterable<String>? autofillHints;
  final int? maxLength;
  final bool invalid;
  final bool obscureText;
  final Widget? trailing;
  final ValueChanged<String>? onChanged;
  final ValueChanged<String>? onSubmitted;
  final FocusNode? focusNode;

  @override
  State<HpAuthField> createState() => _HpAuthFieldState();
}

class _HpAuthFieldState extends State<HpAuthField> {
  FocusNode? _ownedFocus;
  bool _focused = false;

  FocusNode get _focus => widget.focusNode ?? (_ownedFocus ??= FocusNode());

  @override
  void initState() {
    super.initState();
    _focus.addListener(_onFocus);
  }

  @override
  void didUpdateWidget(covariant HpAuthField old) {
    super.didUpdateWidget(old);
    if (old.focusNode != widget.focusNode) {
      (old.focusNode ?? _ownedFocus)?.removeListener(_onFocus);
      _focus.addListener(_onFocus);
    }
  }

  @override
  void dispose() {
    _focus.removeListener(_onFocus);
    _ownedFocus?.dispose();
    super.dispose();
  }

  void _onFocus() {
    if (_focused != _focus.hasFocus) {
      setState(() => _focused = _focus.hasFocus);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final borderColor = widget.invalid
        ? tokens.del
        : _focused
        ? tokens.acc
        : tokens.isDark
        ? tokens.hairBorder
        : Colors.transparent;
    final borderWidth = widget.invalid || _focused
        ? 2.0
        : tokens.isDark
        ? 1.0
        : 0.01;
    final labelColor = widget.invalid
        ? tokens.del
        : _focused
        ? tokens.acct
        : tokens.mute;
    final haloColor = widget.invalid
        ? tokens.del.withValues(alpha: tokens.isDark ? 0.22 : 0.12)
        : tokens.acc.withValues(alpha: tokens.isDark ? 0.22 : 0.14);
    final fillColor = _focused
        ? (tokens.isGlass ? tokens.raise : tokens.bg)
        : tokens.card;
    final labelHeight = MediaQuery.textScalerOf(context).scale(14) * 1.15;
    final radius = BorderRadius.circular(20);

    return GestureDetector(
      onTap: () => _focus.requestFocus(),
      child: AnimatedContainer(
        duration: hpDuration(context, const Duration(milliseconds: 200)),
        curve: HpCurves.easeOut,
        decoration: BoxDecoration(
          borderRadius: radius,
          boxShadow: _focused
              ? [BoxShadow(color: haloColor, spreadRadius: 4)]
              : null,
        ),
        child: HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: tokens.hairTopHighlight,
          child: AnimatedContainer(
            duration: hpDuration(context, const Duration(milliseconds: 200)),
            curve: HpCurves.easeOut,
            // At least 64 tall; it grows with the phone's text size so the label
            // and the password dots are never clipped.
            constraints: const BoxConstraints(minHeight: 64),
            padding: EdgeInsets.fromLTRB(
              18,
              0,
              widget.trailing != null ? 8 : 18,
              0,
            ),
            decoration: BoxDecoration(
              color: fillColor,
              borderRadius: radius,
              border: Border.all(color: borderColor, width: borderWidth),
            ),
            child: Row(
              children: [
                Expanded(
                  // The label is drawn over the top of the input, which is as
                  // tall as the whole field's content (at least 48 dp), so its
                  // TalkBack and touch area is the whole box, not a 21 dp strip.
                  child: Stack(
                    children: [
                      Semantics(
                        label: widget.label,
                        child: TextField(
                          controller: widget.controller,
                          focusNode: _focus,
                          obscureText: widget.obscureText,
                          obscuringCharacter: '•',
                          cursorHeight: 20,
                          keyboardType: widget.keyboardType,
                          textInputAction: widget.textInputAction,
                          textCapitalization: widget.textCapitalization,
                          autocorrect: widget.autocorrect,
                          autofillHints: widget.autofillHints,
                          maxLength: widget.maxLength,
                          onChanged: widget.onChanged,
                          onSubmitted: widget.onSubmitted,
                          style: widget.obscureText
                              ? hpPasswordDotStyle(tokens.ink)
                              : HpType.body(
                                  17,
                                  weight: FontWeight.w500,
                                  color: tokens.ink,
                                  height: 1.25,
                                ),
                          decoration: InputDecoration(
                            isDense: true,
                            isCollapsed: true,
                            contentPadding: EdgeInsets.only(
                              top: 8 + labelHeight + 2,
                              bottom: 6,
                            ),
                            border: InputBorder.none,
                            enabledBorder: InputBorder.none,
                            focusedBorder: InputBorder.none,
                            counterText: '',
                            hintText: widget.hint,
                            hintStyle: (widget.hint?.startsWith('•') ?? false)
                                ? hpPasswordDotStyle(tokens.placeholder)
                                : HpType.body(
                                    17,
                                    weight: FontWeight.w500,
                                    color: tokens.placeholder,
                                    height: 1.25,
                                  ),
                            // Keeps `find.widgetWithText(TextField, label)` working
                            // without drawing a duplicate floating label.
                            labelText: null,
                          ),
                        ),
                      ),
                      Positioned(
                        left: 0,
                        right: 0,
                        top: 8,
                        child: IgnorePointer(
                          child: ExcludeSemantics(
                            child: Text(
                              widget.label,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: HpType.body(
                                14,
                                weight: FontWeight.w600,
                                color: labelColor,
                                height: 1.15,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                if (widget.trailing != null) ...[
                  const SizedBox(width: 8),
                  widget.trailing!,
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Habits Pen password input with the white 44×44 circular eye toggle.
class HpPasswordField extends StatefulWidget {
  const HpPasswordField({
    super.key,
    required this.controller,
    this.label = 'Password',
    this.newPassword = false,
    this.invalid = false,
    this.textInputAction = TextInputAction.done,
    this.onChanged,
    this.onSubmitted,
  });

  final TextEditingController controller;
  final String label;
  final bool newPassword;
  final bool invalid;
  final TextInputAction textInputAction;
  final ValueChanged<String>? onChanged;
  final ValueChanged<String>? onSubmitted;

  @override
  State<HpPasswordField> createState() => _HpPasswordFieldState();
}

class _HpPasswordFieldState extends State<HpPasswordField> {
  bool _shown = false;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final circleBg = tokens.isDark ? tokens.raise : tokens.bg;
    final slashCutoutBg = tokens.isGlass ? const Color(0xFF222228) : circleBg;
    return HpAuthField(
      controller: widget.controller,
      label: widget.label,
      hint: '••••••••',
      obscureText: !_shown,
      invalid: widget.invalid,
      textInputAction: widget.textInputAction,
      autofillHints: [
        widget.newPassword ? AutofillHints.newPassword : AutofillHints.password,
      ],
      onChanged: widget.onChanged,
      onSubmitted: widget.onSubmitted,
      trailing: HpPress(
        pressedScale: 0.95,
        minTap: 48,
        semanticLabel: _shown ? 'Hide password' : 'Show password',
        toggled: _shown,
        onTap: () => setState(() => _shown = !_shown),
        child: Container(
          width: 44,
          height: 44,
          decoration: BoxDecoration(
            color: circleBg,
            shape: BoxShape.circle,
            border: tokens.isDark ? Border.all(color: tokens.hairBorder) : null,
          ),
          alignment: Alignment.center,
          child: HpEyeIcon(
            obscured: !_shown,
            color: tokens.ink,
            bgColor: slashCutoutBg,
          ),
        ),
      ),
    );
  }
}

/// Single animated message line under auth fields: errors in red (with optional
/// inline links), or notes with an orange info mark.
class HpAuthMessage extends StatelessWidget {
  const HpAuthMessage({
    super.key,
    this.error,
    this.errorActions = const [],
    this.note,
    this.noteAction,
  });

  final String? error;
  final List<Widget> errorActions;
  final String? note;
  final Widget? noteAction;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final hasError = error != null && error!.isNotEmpty;
    final hasNote = !hasError && note != null && note!.isNotEmpty;
    // A live region: TalkBack reads a new error or note when it appears.
    return Semantics(
      container: true,
      liveRegion: hasError || hasNote,
      child: AnimatedSize(
        duration: hpDuration(context, const Duration(milliseconds: 240)),
        curve: HpCurves.easeOut,
        alignment: Alignment.topCenter,
        child: !hasError && !hasNote
            ? const SizedBox(width: double.infinity)
            : Padding(
                padding: const EdgeInsets.only(top: 10, left: 4, right: 4),
                child: hasError
                    ? Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            error!,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w600,
                              color: tokens.del,
                              height: 1.38,
                            ),
                          ),
                          if (errorActions.isNotEmpty) ...[
                            const SizedBox(height: 6),
                            Wrap(
                              spacing: 14,
                              runSpacing: 6,
                              crossAxisAlignment: WrapCrossAlignment.center,
                              children: errorActions,
                            ),
                          ],
                        ],
                      )
                    : Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Padding(
                            padding: const EdgeInsets.only(top: 2),
                            child: HpIcon(
                              HpIconName.info,
                              size: 16,
                              color: tokens.acc,
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  note!,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w500,
                                    color: tokens.ink,
                                    height: 1.4,
                                  ),
                                ),
                                if (noteAction != null) ...[
                                  const SizedBox(height: 6),
                                  noteAction!,
                                ],
                              ],
                            ),
                          ),
                        ],
                      ),
              ),
      ),
    );
  }
}

/// Inline orange text button used inside [HpAuthMessage] and resend rows.
class HpInlineAction extends StatelessWidget {
  const HpInlineAction({
    super.key,
    required this.label,
    required this.onTap,
    this.enabled = true,
  });

  final String label;
  final VoidCallback? onTap;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    return HpPress(
      pressedScale: 0.96,
      minTap: 48,
      semanticLabel: label,
      enabled: active,
      onTap: active ? onTap : null,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Text(
          label,
          style: HpType.body(
            15,
            weight: FontWeight.w600,
            color: active ? tokens.acct : tokens.mute,
          ),
        ),
      ),
    );
  }
}

/// 60 px reversed pill main button with Outfit 18 px label and orange arrow /
/// spinner / tick (`U3`).
class HpMainButton extends StatelessWidget {
  const HpMainButton({
    super.key,
    required this.label,
    this.onPressed,
    this.busy = false,
    this.done = false,
    this.child,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool busy;
  final bool done;

  /// Optional custom label content (used for animated Log in / Create account swap).
  final Widget? child;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = !busy && !done && onPressed != null;
    // Not available yet: grey pill with muted text, not a faded primary one.
    final disabled = onPressed == null && !busy && !done;
    final trailingColor = disabled ? tokens.mute : tokens.acc;
    final radius = BorderRadius.circular(30);
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      enabled: active,
      onTap: active ? onPressed : null,
      child: HpFrost(
        borderRadius: radius,
        sigma: !disabled && tokens.isGlass ? tokens.surfaceBlurSigma : 0,
        topHighlight: !disabled ? tokens.raiseTopHighlight : null,
        child: AnimatedContainer(
          duration: hpFadeDuration(context, const Duration(milliseconds: 160)),
          constraints: const BoxConstraints(minHeight: 60),
          width: double.infinity,
          decoration: BoxDecoration(
            color: disabled ? tokens.line : tokens.rev,
            borderRadius: radius,
            border: !disabled && tokens.isDark
                ? Border.all(color: tokens.raiseBorder)
                : null,
          ),
          alignment: Alignment.center,
          child:
              child ??
              Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 8,
                ),
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        label,
                        style: HpType.display(
                          18,
                          weight: FontWeight.w500,
                          color: disabled ? tokens.mute : tokens.revi,
                        ),
                      ),
                      const SizedBox(width: 10),
                      HpButtonTrailingIcon(
                        busy: busy,
                        done: done,
                        color: trailingColor,
                      ),
                    ],
                  ),
                ),
              ),
        ),
      ),
    );
  }
}

class HpButtonTrailingIcon extends StatelessWidget {
  const HpButtonTrailingIcon({
    super.key,
    this.busy = false,
    this.done = false,
    this.color,
  });

  final bool busy;
  final bool done;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final fg = color ?? context.hp.acc;
    if (busy) {
      return SizedBox(
        width: 18,
        height: 18,
        child: CircularProgressIndicator(strokeWidth: 2.3, color: fg),
      );
    }
    if (done) {
      return HpIcon(HpIconName.check, size: 20, color: fg, strokeWidth: 2.6);
    }
    return HpIcon(HpIconName.arrow, size: 20, color: fg, strokeWidth: 2.6);
  }
}

/// 48 px soft secondary pill button (phone layout).
class HpSecondaryButton extends StatelessWidget {
  const HpSecondaryButton({
    super.key,
    required this.label,
    this.onPressed,
    this.child,
  });

  final String label;
  final VoidCallback? onPressed;

  /// Optional custom label content (used for animated Log in / Sign up swap).
  final Widget? child;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = onPressed != null;
    final radius = BorderRadius.circular(24);
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      enabled: active,
      onTap: onPressed,
      child: HpFrost(
        borderRadius: radius,
        sigma: active ? tokens.surfaceBlurSigma : 0,
        topHighlight: active ? tokens.hairTopHighlight : null,
        child: AnimatedContainer(
          duration: hpFadeDuration(context, const Duration(milliseconds: 160)),
          constraints: const BoxConstraints(minHeight: 48),
          width: double.infinity,
          decoration: BoxDecoration(
            color: active ? tokens.card : tokens.line,
            borderRadius: radius,
            border: active && tokens.isDark
                ? Border.all(color: tokens.hairBorder)
                : null,
          ),
          alignment: Alignment.center,
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
          child:
              child ??
              Text(
                label,
                textAlign: TextAlign.center,
                style: HpType.body(
                  16,
                  weight: FontWeight.w600,
                  color: active ? tokens.ink : tokens.mute,
                ),
              ),
        ),
      ),
    );
  }
}

/// Alias kept for direct callers: opens the unified login/signup flow in Sign up mode.
class SignUpScreen extends StatelessWidget {
  const SignUpScreen({super.key, required this.server, this.email = ''});

  final String server;
  final String email;

  @override
  Widget build(BuildContext context) =>
      LoginScreen(initialSignUp: true, initialEmail: email);
}

// ---------------------------------------------------------------- Forgot password

/// Asking for a 6-digit code to choose a new password (Habits Pen design).
class ForgotPasswordScreen extends StatefulWidget {
  const ForgotPasswordScreen({
    super.key,
    required this.server,
    this.email = '',
  });

  final String server;
  final String email;

  @override
  State<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends State<ForgotPasswordScreen> {
  late final _email = TextEditingController(text: widget.email);
  late final AppLifecycleListener _lifecycle;
  late final DeadlineCooldown _cooldown = DeadlineCooldown(
    onTick: () {
      if (!mounted) return;
      if (_cooldown.expired && _cooldown.baseMessage != null) {
        _error = null;
        _cooldown.baseMessage = null;
      }
      setState(() {});
    },
  );
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(onResume: _cooldown.sync);
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    _cooldown.dispose();
    _email.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy || _cooldown.active) return;
    if (_email.text.trim().isEmpty) {
      setState(() => _error = 'Enter your email.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final email = _email.text.trim();
      await AppScope.read(context).forgotPassword(widget.server, email);
      if (!mounted) return;
      await Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) => ResetCodeScreen(server: widget.server, email: email),
        ),
      );
    } on ApiException catch (error) {
      if (mounted) {
        setState(() => _error = error.message);
        final wait = error.retryAfter;
        if (error.rateLimited && wait != null && wait.inSeconds > 0) {
          _cooldown.start(wait.inSeconds, message: error.message);
        }
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpAuthScaffold(
      showBack: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const HpPageTitle('Forgot password?', fontSize: 40),
          const SizedBox(height: 8),
          Text(
            "Enter your email and we'll send you a 6-digit code to choose a new one.",
            style: HpType.body(
              17,
              weight: FontWeight.w400,
              color: tokens.mute,
              height: 1.38,
            ),
          ),
          const SizedBox(height: 28),
          HpAuthField(
            controller: _email,
            label: 'Email',
            hint: 'you@example.com',
            keyboardType: TextInputType.emailAddress,
            textInputAction: TextInputAction.done,
            autofillHints: const [AutofillHints.email],
            invalid: _error != null,
            onChanged: (_) {
              if (_error != null) setState(() => _error = null);
            },
            onSubmitted: (_) => _submit(),
          ),
          HpAuthMessage(
            error: _cooldown.active && _cooldown.baseMessage != null
                ? formatRateLimitMessage(
                    _cooldown.baseMessage!,
                    _cooldown.seconds,
                  )
                : _error,
          ),
          const SizedBox(height: 28),
          HpMainButton(
            label: _cooldown.active
                ? 'Try again in ${formatCountdown(_cooldown.seconds)}'
                : 'Send reset code',
            busy: _busy,
            onPressed: _cooldown.active ? null : _submit,
          ),
          const SizedBox(height: 12),
          HpSecondaryButton(
            label: 'Back to log in',
            onPressed: () => Navigator.of(context).pop(),
          ),
        ],
      ),
    );
  }
}

/// The words under a new-password box, the same as the web app's.
const newPasswordHelp = 'At least 8 characters.';

/// Premium, GPU-light acceptance burst shown when login or sign-up succeeds:
/// layered radial aura, three staggered expanding rings, eight geometric
/// glints, emblem spring-pop with a dual-band diagonal sheen sweep, and a
/// corner verified checkmark badge — with static layers cached in
/// [RepaintBoundary]s for locked 60 fps on slow phones.
class HpAuthSuccessBurst extends StatelessWidget {
  const HpAuthSuccessBurst({
    super.key = const ValueKey('hp-auth-success-burst'),
    required this.progress,
    required this.emblem,
    this.emblemSize = 84,
    this.cornerRadius = 22,
    this.noMotion = false,
  });

  final Animation<double> progress;
  final Widget emblem;
  final double emblemSize;
  final double cornerRadius;
  final bool noMotion;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final stageSize = emblemSize * 2.05;
    final badgeSize = (emblemSize * 0.32).clamp(24.0, 29.0);
    final cachedEmblem = RepaintBoundary(child: emblem);

    return SizedBox(
      width: stageSize,
      height: stageSize,
      child: AnimatedBuilder(
        animation: progress,
        child: cachedEmblem,
        builder: (context, emblemChild) {
          final p = noMotion ? 1.0 : progress.value.clamp(0.0, 1.0);
          final popT = noMotion
              ? 1.0
              : HpCurves.springPop.transform((p / 0.42).clamp(0.0, 1.0));
          final emblemScale = noMotion ? 1.0 : 0.68 + 0.32 * popT;
          final tiltRad = noMotion
              ? 0.0
              : (-4.5 * math.pi / 180.0) * (1.0 - popT);
          final sheenT = noMotion ? -1.0 : ((p - 0.16) / 0.38).clamp(0.0, 1.0);
          final badgePop = noMotion
              ? 1.0
              : HpCurves.springStrong.transform(
                  ((p - 0.14) / 0.30).clamp(0.0, 1.0),
                );
          final checkDraw = noMotion
              ? 1.0
              : Curves.easeOutCubic.transform(
                  ((p - 0.24) / 0.34).clamp(0.0, 1.0),
                );
          final badgeHaloT = noMotion
              ? 0.0
              : ((p - 0.18) / 0.36).clamp(0.0, 1.0);

          return Stack(
            clipBehavior: Clip.none,
            alignment: Alignment.center,
            children: [
              RepaintBoundary(
                child: CustomPaint(
                  size: Size.square(stageSize),
                  painter: _AuthBurstPainter(
                    progress: p,
                    emblemSize: emblemSize,
                    accent: tokens.acc,
                    gold: tokens.gold,
                    isDark: tokens.isDark,
                    noMotion: noMotion,
                  ),
                ),
              ),
              Transform.rotate(
                angle: tiltRad,
                child: Transform.scale(
                  scale: emblemScale,
                  child: SizedBox(
                    width: emblemSize,
                    height: emblemSize,
                    child: Stack(
                      clipBehavior: Clip.none,
                      children: [
                        Positioned.fill(child: emblemChild!),
                        if (!noMotion && sheenT > 0.0 && sheenT < 1.0)
                          Positioned.fill(
                            child: IgnorePointer(
                              child: RepaintBoundary(
                                child: ClipRRect(
                                  borderRadius: BorderRadius.circular(
                                    cornerRadius,
                                  ),
                                  child: CustomPaint(
                                    painter: _SheenPainter(progress: sheenT),
                                  ),
                                ),
                              ),
                            ),
                          ),
                        Positioned(
                          right: -badgeSize * 0.16,
                          bottom: -badgeSize * 0.16,
                          child: Stack(
                            clipBehavior: Clip.none,
                            alignment: Alignment.center,
                            children: [
                              if (!noMotion &&
                                  badgeHaloT > 0.0 &&
                                  badgeHaloT < 1.0)
                                IgnorePointer(
                                  child: Transform.scale(
                                    scale: 1.0 + 0.72 * badgeHaloT,
                                    child: Container(
                                      width: badgeSize,
                                      height: badgeSize,
                                      decoration: BoxDecoration(
                                        shape: BoxShape.circle,
                                        border: Border.all(
                                          color: tokens.acc.withValues(
                                            alpha: 0.55 * (1.0 - badgeHaloT),
                                          ),
                                          width: 1.8 * (1.0 - badgeHaloT * 0.5),
                                        ),
                                      ),
                                    ),
                                  ),
                                ),
                              Transform.scale(
                                scale: badgePop.clamp(0.0, 1.28),
                                child: Container(
                                  width: badgeSize,
                                  height: badgeSize,
                                  decoration: BoxDecoration(
                                    color: tokens.acc,
                                    shape: BoxShape.circle,
                                    border: Border.all(
                                      color: tokens.bg,
                                      width: 2.0,
                                    ),
                                  ),
                                  alignment: Alignment.center,
                                  child: HpIcon(
                                    HpIconName.check,
                                    size: badgeSize * 0.56,
                                    strokeWidth: 2.6,
                                    color: tokens.sxk,
                                    active: true,
                                    accentColor: tokens.sxk,
                                    motionState: HpIconMotionState(
                                      koDraw: checkDraw,
                                    ),
                                  ),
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
            ],
          );
        },
      ),
    );
  }
}

class _AuthBurstPainter extends CustomPainter {
  const _AuthBurstPainter({
    required this.progress,
    required this.emblemSize,
    required this.accent,
    required this.gold,
    required this.isDark,
    required this.noMotion,
  });

  final double progress;
  final double emblemSize;
  final Color accent;
  final Color gold;
  final bool isDark;
  final bool noMotion;

  static const _glints =
      <
        ({
          double angle,
          bool diamond,
          bool useGold,
          double size,
          double reach,
          double delay,
        })
      >[
        (
          angle: -2.44,
          diamond: true,
          useGold: false,
          size: 6.2,
          reach: 0.44,
          delay: 0.06,
        ),
        (
          angle: -1.62,
          diamond: false,
          useGold: true,
          size: 3.2,
          reach: 0.38,
          delay: 0.10,
        ),
        (
          angle: -0.92,
          diamond: true,
          useGold: true,
          size: 5.4,
          reach: 0.42,
          delay: 0.08,
        ),
        (
          angle: -0.22,
          diamond: false,
          useGold: false,
          size: 3.0,
          reach: 0.36,
          delay: 0.13,
        ),
        (
          angle: 0.48,
          diamond: true,
          useGold: false,
          size: 5.0,
          reach: 0.40,
          delay: 0.11,
        ),
        (
          angle: 1.46,
          diamond: false,
          useGold: true,
          size: 3.1,
          reach: 0.36,
          delay: 0.14,
        ),
        (
          angle: 2.08,
          diamond: true,
          useGold: true,
          size: 5.4,
          reach: 0.44,
          delay: 0.09,
        ),
        (
          angle: 2.74,
          diamond: false,
          useGold: false,
          size: 2.9,
          reach: 0.34,
          delay: 0.12,
        ),
      ];

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);

    // 1. Layered warm radial aura behind the emblem
    final auraPeak = isDark ? 0.32 : 0.22;
    final auraRest = isDark ? 0.12 : 0.09;
    final auraAlpha = noMotion
        ? auraRest
        : progress < 0.32
        ? Curves.easeOut.transform(((progress - 0.02) / 0.30).clamp(0.0, 1.0)) *
              auraPeak
        : auraPeak -
              ((progress - 0.32) / 0.68).clamp(0.0, 1.0) *
                  (auraPeak - auraRest);
    if (auraAlpha > 0.005) {
      final auraScale = noMotion
          ? 0.92
          : (0.86 + 0.16 * Curves.easeOut.transform(progress.clamp(0.0, 1.0)));
      final auraR = emblemSize * auraScale;
      final goldShimmer = noMotion
          ? 0.0
          : (1.0 - ((progress - 0.12).abs() / 0.38).clamp(0.0, 1.0));
      final midColor = Color.lerp(accent, gold, 0.35 * goldShimmer)!;
      canvas.drawCircle(
        center,
        auraR,
        Paint()
          ..shader = RadialGradient(
            stops: const [0.0, 0.55, 1.0],
            colors: [
              accent.withValues(alpha: auraAlpha),
              midColor.withValues(alpha: auraAlpha * 0.46),
              accent.withValues(alpha: 0.0),
            ],
          ).createShader(Rect.fromCircle(center: center, radius: auraR)),
      );
    }

    if (noMotion) return;

    // 2. Three staggered concentric expanding rings (accent, warm gold, echo)
    const ringCurve = Cubic(0.18, 0.72, 0.28, 1.0);
    const rings =
        <
          ({
            double start,
            double dur,
            double fromR,
            double spanR,
            double alpha,
            double stroke,
            bool useGold,
          })
        >[
          (
            start: 0.04,
            dur: 0.46,
            fromR: 0.48,
            spanR: 0.54,
            alpha: 0.60,
            stroke: 2.6,
            useGold: false,
          ),
          (
            start: 0.14,
            dur: 0.50,
            fromR: 0.50,
            spanR: 0.58,
            alpha: 0.48,
            stroke: 2.0,
            useGold: true,
          ),
          (
            start: 0.25,
            dur: 0.52,
            fromR: 0.54,
            spanR: 0.62,
            alpha: 0.32,
            stroke: 1.5,
            useGold: false,
          ),
        ];
    for (final ring in rings) {
      if (progress >= ring.start && progress <= ring.start + ring.dur) {
        final t = ringCurve.transform(
          ((progress - ring.start) / ring.dur).clamp(0.0, 1.0),
        );
        final r = emblemSize * (ring.fromR + ring.spanR * t);
        final alpha = ring.alpha * (1.0 - t);
        if (alpha > 0.005) {
          canvas.drawCircle(
            center,
            r,
            Paint()
              ..color = (ring.useGold ? gold : accent).withValues(alpha: alpha)
              ..style = PaintingStyle.stroke
              ..strokeWidth = (ring.stroke * (1.0 - 0.65 * t)).clamp(0.5, 3.0),
          );
        }
      }
    }

    // 3. Eight crisp geometric micro-glints radiating outward with gentle drift
    const glintDur = 0.58;
    for (final g in _glints) {
      if (progress < g.delay || progress > g.delay + glintDur) continue;
      final t = Curves.easeOutCubic.transform(
        ((progress - g.delay) / glintDur).clamp(0.0, 1.0),
      );
      final alpha = t < 0.20
          ? t / 0.20
          : (1.0 - (t - 0.20) / 0.80).clamp(0.0, 1.0);
      if (alpha <= 0.01) continue;
      final r = emblemSize * (0.50 + g.reach * t);
      final driftedAngle = g.angle + 0.08 * t;
      final pos = Offset(
        center.dx + math.cos(driftedAngle) * r,
        center.dy + math.sin(driftedAngle) * r,
      );
      final color = (g.useGold ? gold : accent).withValues(alpha: alpha * 0.96);
      final s = g.size * (0.58 + 0.52 * (1.0 - t * 0.45));
      if (g.diamond) {
        final path = Path()
          ..moveTo(pos.dx, pos.dy - s)
          ..quadraticBezierTo(pos.dx, pos.dy, pos.dx + s, pos.dy)
          ..quadraticBezierTo(pos.dx, pos.dy, pos.dx, pos.dy + s)
          ..quadraticBezierTo(pos.dx, pos.dy, pos.dx - s, pos.dy)
          ..quadraticBezierTo(pos.dx, pos.dy, pos.dx, pos.dy - s)
          ..close();
        canvas.drawPath(path, Paint()..color = color);
      } else {
        canvas.drawCircle(pos, s, Paint()..color = color);
      }
    }
  }

  @override
  bool shouldRepaint(_AuthBurstPainter old) =>
      old.progress != progress ||
      old.emblemSize != emblemSize ||
      old.accent != accent ||
      old.gold != gold ||
      old.isDark != isDark ||
      old.noMotion != noMotion;
}

class _SheenPainter extends CustomPainter {
  const _SheenPainter({required this.progress});

  final double progress;

  @override
  void paint(Canvas canvas, Size size) {
    final dx = -size.width * 0.75 + size.width * 2.5 * progress;
    final rect = Offset.zero & size;
    final band = Rect.fromLTWH(
      dx - size.width * 0.42,
      0,
      size.width * 0.84,
      size.height,
    );
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment(-0.85, -0.55),
          end: Alignment(0.85, 0.55),
          colors: [
            Color(0x00FFFFFF),
            Color(0x59FFFFFF),
            Color(0x18FFFFFF),
            Color(0x38FFFFFF),
            Color(0x00FFFFFF),
          ],
          stops: [0.0, 0.36, 0.54, 0.72, 1.0],
        ).createShader(band),
    );
  }

  @override
  bool shouldRepaint(_SheenPainter old) => old.progress != progress;
}
