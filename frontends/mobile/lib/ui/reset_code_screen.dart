import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/services.dart';

import '../app_controller.dart';
import '../core/cooldown.dart';
import '../data/api_client.dart';
import 'account_screens.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// A password reset by code (the owner's choice, 24 November 2026) in the
/// Habits Pen white design: six grey boxes over one hidden numeric input, each
/// digit dropping in with vertical motion blur; ACCEPT rolls up on black boxes
/// on the right code, FAILED rolls down in red on a wrong one.
class ResetCodeScreen extends StatefulWidget {
  const ResetCodeScreen({super.key, required this.server, required this.email});

  final String server;
  final String email;

  @override
  State<ResetCodeScreen> createState() => _ResetCodeScreenState();
}

enum CodePhase { idle, verifying, accepted, failed }

/// Seconds before "Resend code" can be pressed again (matches server 1-minute cooldown).
const resendWaitSeconds = 60;

class _ResetCodeScreenState extends State<ResetCodeScreen> {
  final _field = TextEditingController();
  final _focus = FocusNode();
  final _timers = <Timer>[];
  late final AppLifecycleListener _lifecycle;
  late final DeadlineCooldown _cooldown = DeadlineCooldown(
    onTick: () {
      if (!mounted) return;
      if (_cooldown.expired && _cooldown.baseMessage != null) {
        _error = null;
        _note = 'You can try again now.';
        _cooldown.baseMessage = null;
      }
      setState(() {});
    },
  );

  String _code = '';
  CodePhase _phase = CodePhase.idle;

  /// How many boxes show ACCEPT / FAILED so far (the letters come in a wave).
  int _wave = 0;
  String? _error;
  String? _note;
  bool _resending = false;

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(onResume: _cooldown.sync);
    _startWait(resendWaitSeconds);
    _focus.addListener(_onFocusChange);
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    for (final timer in _timers) {
      timer.cancel();
    }
    _cooldown.dispose();
    _focus.removeListener(_onFocusChange);
    _field.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _onFocusChange() {
    if (mounted) setState(() {});
  }

  void _later(Duration delay, VoidCallback then) {
    _timers.add(
      Timer(delay, () {
        if (mounted) then();
      }),
    );
  }

  void _startWait(int seconds, {String? rateLimitMessage}) {
    _cooldown.start(seconds, message: rateLimitMessage);
  }

  void _changed(String raw) {
    if (_phase != CodePhase.idle) return;
    final digits = raw.replaceAll(RegExp(r'\D'), '');
    final code = digits.length > 6 ? digits.substring(0, 6) : digits;
    setState(() {
      _code = code;
      _error = null;
      _note = null;
    });
    if (code.length == 6) _later(const Duration(milliseconds: 120), _verify);
  }

  void _submitButton() {
    if (_phase != CodePhase.idle) return;
    if (_code.length < 6) {
      setState(() => _error = 'Enter the 6-digit code from your email.');
      _focus.requestFocus();
      return;
    }
    _verify();
  }

  /// The letters of ACCEPT / FAILED come in one box after another.
  void _wordWave(Duration step) {
    // Reduce motion / Remove animations: the whole word appears at once.
    if (hpNoMotion(context)) {
      setState(() => _wave = 6);
      return;
    }
    for (var i = 1; i <= 6; i++) {
      _later(step * (i - 1), () => setState(() => _wave = i));
    }
  }

  Future<void> _verify() async {
    if (_phase != CodePhase.idle || _code.length < 6) return;
    final code = _code;
    final app = AppScope.read(context);
    setState(() {
      _phase = CodePhase.verifying;
      _error = null;
      _note = null;
    });
    try {
      final token = await app.checkResetCode(widget.server, widget.email, code);
      if (!mounted) return;
      setState(() {
        _phase = CodePhase.accepted;
        _wave = 0;
      });
      _wordWave(const Duration(milliseconds: 62));
      _later(const Duration(milliseconds: 62 * 5 + 900), () {
        Navigator.of(context).pushReplacement(
          MaterialPageRoute<void>(
            builder: (_) => NewPasswordScreen(
              server: widget.server,
              email: widget.email,
              token: token,
            ),
          ),
        );
      });
    } on ApiException catch (error) {
      if (!mounted) return;
      if (error.code == 'code_wrong' || error.status == 422) {
        // A wrong code: FAILED wave, then clear for another try.
        setState(() {
          _phase = CodePhase.failed;
          _wave = 0;
        });
        _wordWave(const Duration(milliseconds: 44));
        _later(const Duration(milliseconds: 44 * 5 + 1100), () {
          _field.clear();
          setState(() {
            _code = '';
            _phase = CodePhase.idle;
            _wave = 0;
            _error = error.message;
          });
          _focus.requestFocus();
        });
        return;
      }
      // Tried too often, waits, no connection: no FAILED, just the reason.
      _field.clear();
      setState(() {
        _code = '';
        _phase = CodePhase.idle;
        _error = error.message;
      });
      final wait = error.retryAfter;
      if (wait != null && wait.inSeconds > _cooldown.seconds) {
        _startWait(
          wait.inSeconds,
          rateLimitMessage: error.rateLimited ? error.message : null,
        );
      }
    }
  }

  Future<void> _resend() async {
    if (_cooldown.active || _resending || _phase != CodePhase.idle) return;
    setState(() {
      _resending = true;
      _error = null;
      _note = null;
    });
    try {
      await AppScope.read(context).forgotPassword(widget.server, widget.email);
      if (!mounted) return;
      _field.clear();
      setState(() {
        _code = '';
        _note = 'A fresh 6-digit code was sent.';
      });
      _startWait(resendWaitSeconds);
    } on ApiException catch (error) {
      if (mounted) {
        setState(() => _error = error.message);
        final wait = error.retryAfter;
        if (wait != null && wait.inSeconds > _cooldown.seconds) {
          _startWait(
            wait.inSeconds,
            rateLimitMessage: error.rateLimited ? error.message : null,
          );
        }
      }
    } finally {
      if (mounted) setState(() => _resending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final settled = _phase == CodePhase.accepted;
    return HpAuthScaffold(
      showBack: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const HpPageTitle('Enter the code.', fontSize: 40),
          const SizedBox(height: 8),
          Text.rich(
            TextSpan(
              text: 'If ',
              style: HpType.body(
                17,
                weight: FontWeight.w400,
                color: tokens.mute,
                height: 1.4,
              ),
              children: [
                TextSpan(
                  text: widget.email,
                  style: TextStyle(
                    fontWeight: FontWeight.w700,
                    color: tokens.ink,
                  ),
                ),
                const TextSpan(
                  text: ' has a Habits Pen account, we sent it a 6-digit code. It works for 15 minutes.',
                ),
              ],
            ),
          ),
          const SizedBox(height: 26),
          CodeBoxes(
            code: _code,
            phase: _phase,
            wave: _wave,
            focused: _focus.hasFocus,
            field: _field,
            focus: _focus,
            onChanged: _changed,
          ),
          HpAuthMessage(
            error: _cooldown.active && _cooldown.baseMessage != null
                ? formatRateLimitMessage(
                    _cooldown.baseMessage!,
                    _cooldown.seconds,
                  )
                : _error,
            note: _note,
          ),
          const SizedBox(height: 28),
          HpMainButton(
            label: 'Verify code',
            busy: _phase == CodePhase.verifying,
            done: settled,
            onPressed: settled ? null : _submitButton,
          ),
          const SizedBox(height: 16),
          Wrap(
            alignment: WrapAlignment.center,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              Text(
                "Didn't get it? ",
                style: HpType.body(
                  15,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                ),
              ),
              HpInlineAction(
                label: _resending
                    ? 'Sending…'
                    : _cooldown.active
                    ? 'Resend in ${formatCountdown(_cooldown.seconds)}'
                    : 'Resend code',
                enabled:
                    !_resending &&
                    !_cooldown.active &&
                    _phase == CodePhase.idle,
                onTap: _resend,
              ),
            ],
          ),
          const SizedBox(height: 14),
          HpSecondaryButton(
            label: 'Use a different email',
            onPressed: _phase == CodePhase.verifying || settled
                ? null
                : () => Navigator.of(context).pop(),
          ),
        ],
      ),
    );
  }
}

/// Six Habits Pen boxes over one hidden numeric input.
class CodeBoxes extends StatelessWidget {
  const CodeBoxes({
    super.key,
    required this.code,
    required this.phase,
    required this.wave,
    required this.field,
    required this.focus,
    required this.onChanged,
    this.focused = true,
  });

  final String code;
  final CodePhase phase;
  final int wave;
  final bool focused;
  final TextEditingController field;
  final FocusNode focus;
  final ValueChanged<String> onChanged;

  static const _accept = 'ACCEPT';
  static const _failed = 'FAILED';

  @override
  Widget build(BuildContext context) {
    // At least 64 tall; taller when the phone's text size needs it.
    final boxes = IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (var i = 0; i < 6; i++) ...[
            if (i > 0) const SizedBox(width: 8),
            Expanded(child: _box(context, i)),
          ],
        ],
      ),
    );
    return _Shake(
      active: phase == CodePhase.failed,
      child: Stack(
        children: [
          ExcludeSemantics(child: boxes),
          // The real input, invisible, over the boxes: a tap focuses it.
          // It stays in the semantics tree (a fully transparent Opacity
          // would hide it from TalkBack, which then had no code field).
          Positioned.fill(
            child: Opacity(
              opacity: 0,
              alwaysIncludeSemantics: true,
              child: TextField(
                key: const ValueKey('reset-code'),
                controller: field,
                focusNode: focus,
                autofocus: true,
                enabled: phase == CodePhase.idle,
                keyboardType: TextInputType.number,
                autofillHints: const [AutofillHints.oneTimeCode],
                inputFormatters: [
                  FilteringTextInputFormatter.digitsOnly,
                  LengthLimitingTextInputFormatter(6),
                ],
                showCursor: false,
                cursorColor: Colors.transparent,
                enableInteractiveSelection: true,
                decoration: const InputDecoration(
                  labelText: '6-digit code',
                  border: InputBorder.none,
                  counterText: '',
                ),
                onChanged: onChanged,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _box(BuildContext context, int i) {
    final tokens = context.hp;
    final accepted = phase == CodePhase.accepted && wave > i;
    final failed = phase == CodePhase.failed && wave > i;
    final digit = i < code.length ? code[i] : '';
    final current =
        phase == CodePhase.idle &&
        focused &&
        i == math.min(code.length, 5) &&
        code.length < 6;
    final shown = accepted
        ? _accept[i]
        : failed
        ? _failed[i]
        : digit;

    final Color fill;
    final Color borderColor;
    final double borderWidth;
    final Color textColor;

    if (accepted) {
      fill = tokens.rev;
      borderColor = tokens.rev;
      borderWidth = 2;
      textColor = tokens.revi;
    } else if (failed) {
      fill = tokens.corb;
      borderColor = tokens.del;
      borderWidth = 2;
      textColor = tokens.del;
    } else if (current) {
      fill = tokens.isGlass ? tokens.raise : tokens.bg;
      borderColor = tokens.acc;
      borderWidth = 2;
      textColor = tokens.ink;
    } else {
      fill = tokens.card;
      borderColor = tokens.isDark ? tokens.hairBorder : Colors.transparent;
      borderWidth = tokens.isDark ? 1 : 0.01;
      textColor = tokens.ink;
    }

    return AnimatedContainer(
      duration: hpFadeDuration(context, const Duration(milliseconds: 200)),
      curve: HpCurves.easeOut,
      constraints: const BoxConstraints(minHeight: 64),
      alignment: Alignment.center,
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        color: fill,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: borderColor, width: borderWidth),
        boxShadow: current
            ? [
                BoxShadow(
                  color: tokens.acc.withValues(
                    alpha: tokens.isDark ? 0.22 : 0.14,
                  ),
                  spreadRadius: 3,
                ),
              ]
            : null,
      ),
      child: shown.isNotEmpty
          ? DropInGlyph(
              key: ValueKey(
                accepted
                    ? 'accept-$i'
                    : failed
                    ? 'failed-$i'
                    : 'digit-$i-${code.length > i ? code.substring(0, i + 1) : ''}',
              ),
              fromBelow: accepted,
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Text(
                  shown,
                  style: HpType.display(
                    26,
                    weight: FontWeight.w600,
                    color: textColor,
                  ),
                ),
              ),
            )
          : current
          ? Container(
              width: 2.5,
              height: 24,
              decoration: BoxDecoration(
                color: tokens.acc,
                borderRadius: BorderRadius.circular(2),
              ),
            )
          : null,
    );
  }
}

/// A character landing in its box with vertical motion blur, settling sharp.
/// Still when Android's "Remove animations" is enabled.
class DropInGlyph extends StatefulWidget {
  const DropInGlyph({super.key, required this.child, this.fromBelow = false});

  final Widget child;
  final bool fromBelow;

  @override
  State<DropInGlyph> createState() => _DropInGlyphState();
}

class _DropInGlyphState extends State<DropInGlyph>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 380),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.value = 1;
    } else if (_controller.value == 0 && !_controller.isAnimating) {
      // Reduce motion keeps a short fade; the drop and blur are movement.
      _controller.duration = Duration(
        milliseconds: hpNoMotion(context) ? 120 : 380,
      );
      _controller.forward();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
    animation: _controller,
    child: widget.child,
    builder: (context, child) {
      final t = HpCurves.easeOut.transform(_controller.value);
      if (hpNoMotion(context)) return Opacity(opacity: t, child: child);
      final left = 1 - t;
      final direction = widget.fromBelow ? 1.0 : -1.0;
      final sigma = 5.5 * left;
      Widget glyph = Transform(
        alignment: Alignment.center,
        transform: Matrix4.identity()
          ..translateByDouble(0, direction * 26 * left, 0, 1)
          ..scaleByDouble(1 - 0.1 * left, 1 + 0.75 * left, 1, 1),
        child: Opacity(opacity: math.min(1, t * 2.2), child: child),
      );
      if (sigma > 0.05) {
        glyph = ImageFiltered(
          imageFilter: ImageFilter.blur(
            sigmaX: 0.0001,
            sigmaY: sigma,
            tileMode: TileMode.decal,
          ),
          child: glyph,
        );
      }
      return glyph;
    },
  );
}

/// Short side-to-side shake on a refused code.
class _Shake extends StatefulWidget {
  const _Shake({required this.active, required this.child});

  final bool active;
  final Widget child;

  @override
  State<_Shake> createState() => _ShakeState();
}

class _ShakeState extends State<_Shake> with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 460),
  );

  @override
  void didUpdateWidget(covariant _Shake old) {
    super.didUpdateWidget(old);
    if (widget.active && !old.active && !hpNoMotion(context)) {
      _controller.forward(from: 0);
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
    animation: _controller,
    child: widget.child,
    builder: (context, child) {
      final t = _controller.value;
      final dx = math.sin(t * math.pi * 6) * 10 * (1 - t);
      return Transform.translate(offset: Offset(dx, 0), child: child);
    },
  );
}

/// Setting the new password after the right 6-digit code.
class NewPasswordScreen extends StatefulWidget {
  const NewPasswordScreen({
    super.key,
    required this.server,
    required this.email,
    required this.token,
  });

  final String server;
  final String email;
  final String token;

  @override
  State<NewPasswordScreen> createState() => _NewPasswordScreenState();
}

class _NewPasswordScreenState extends State<NewPasswordScreen> {
  final _password = TextEditingController();
  final _repeat = TextEditingController();
  bool _busy = false;
  bool _done = false;
  bool _expired = false;
  String? _error;

  @override
  void dispose() {
    _password.dispose();
    _repeat.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy) return;
    if (_password.text.isEmpty) {
      setState(() => _error = 'Enter a new password.');
      return;
    }
    if (_password.text != _repeat.text) {
      setState(() => _error = "The passwords don't match.");
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await AppScope.read(context)
          .resetPassword(widget.server, widget.token, _password.text);
      if (mounted) setState(() => _done = true);
    } on ApiException catch (error) {
      if (!mounted) return;
      if (error.code == 'link_gone') {
        setState(() => _expired = true);
      } else {
        setState(() => _error = error.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    if (_done) {
      return PopScope(
        canPop: false,
        onPopInvokedWithResult: (didPop, _) {
          if (!didPop) {
            Navigator.of(context).popUntil(isLoginRoute);
          }
        },
        child: HpAuthScaffold(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const HpPageTitle('Password changed.', fontSize: 40),
              const SizedBox(height: 10),
              Text(
                'Log in with your new password. Every device was signed out, so log in on the web again too.',
                style: HpType.body(
                  17,
                  weight: FontWeight.w400,
                  color: tokens.mute,
                  height: 1.4,
                ),
              ),
              const SizedBox(height: 32),
              HpMainButton(
                label: 'Log in',
                onPressed: () => Navigator.of(context).popUntil(isLoginRoute),
              ),
            ],
          ),
        ),
      );
    }
    if (_expired) {
      return HpAuthScaffold(
        showBack: true,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const HpPageTitle('The code ran out.', fontSize: 40),
            const SizedBox(height: 10),
            Text(
              'That took longer than 30 minutes, so the code no longer works. We can send you a new one.',
              style: HpType.body(
                17,
                weight: FontWeight.w400,
                color: tokens.mute,
                height: 1.4,
              ),
            ),
            const SizedBox(height: 32),
            HpMainButton(
              label: 'Request a new code',
              onPressed: () => Navigator.of(context).pop(),
            ),
          ],
        ),
      );
    }
    return HpAuthScaffold(
      showBack: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const HpPageTitle('Choose a new password.', fontSize: 38),
          const SizedBox(height: 8),
          Text.rich(
            TextSpan(
              text: 'For ',
              style: HpType.body(
                17,
                weight: FontWeight.w400,
                color: tokens.mute,
              ),
              children: [
                TextSpan(
                  text: widget.email,
                  style: TextStyle(
                    fontWeight: FontWeight.w700,
                    color: tokens.ink,
                  ),
                ),
                const TextSpan(text: '.'),
              ],
            ),
          ),
          const SizedBox(height: 24),
          HpPasswordField(
            controller: _password,
            label: 'New password',
            newPassword: true,
            invalid: _error != null,
            textInputAction: TextInputAction.next,
            onChanged: (_) {
              if (_error != null) setState(() => _error = null);
            },
          ),
          const SizedBox(height: 10),
          HpPasswordField(
            controller: _repeat,
            label: 'Repeat new password',
            newPassword: true,
            invalid: _error != null,
            textInputAction: TextInputAction.done,
            onChanged: (_) {
              if (_error != null) setState(() => _error = null);
            },
            onSubmitted: (_) => _submit(),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              HpIcon(HpIconName.info, size: 15, color: tokens.acc),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  newPasswordHelp,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              ),
            ],
          ),
          HpAuthMessage(error: _error),
          const SizedBox(height: 26),
          HpMainButton(
            label: 'Set new password',
            busy: _busy,
            onPressed: _submit,
          ),
        ],
      ),
    );
  }
}
