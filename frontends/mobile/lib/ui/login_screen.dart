import 'dart:async';
import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app_controller.dart';
import '../core/cooldown.dart';
import '../data/api_client.dart';
import '../data/device_feedback.dart';
import 'account_screens.dart';
import 'guest_login_sheet.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'links.dart';
import 'reset_code_screen.dart';

/// Opens Log in or Create account for a guest (Settings, the owner's choice
/// of 15 December 2026), on the mode that was tapped. A new account receives
/// everything on this phone once it logs in; logging in to an existing one
/// asks what happens to the phone's data ([askGuestLoginChoice]).
Future<void> openGuestAccount(BuildContext context, {required bool signUp}) {
  return Navigator.of(context).push<void>(
    MaterialPageRoute(
      settings: const RouteSettings(name: loginRouteName),
      builder: (_) =>
          LoginScreen(showBack: true, guest: true, initialSignUp: signUp),
    ),
  );
}

/// Unified Habits Pen phone log-in & sign-up screen (`AuthSignup.dc.html` +
/// web `< 900 px`): in-place Log in | Sign up pill toggle, animated Name row,
/// single message/error line, black CTA + grey secondary button, and Terms &
/// Privacy Policy links.
///
/// With [guest], the phone's data comes along: Sign up creates the account
/// with the phone's main journal (T8), logging in to the address signed up
/// with moves everything into it, and logging in to any other account asks
/// first ([askGuestLoginChoice]).
class LoginScreen extends StatefulWidget {
  const LoginScreen({
    super.key,
    this.initialSignUp = false,
    this.initialEmail = '',
    this.showBack = false,
    this.guest = false,
  });

  final bool initialSignUp;
  final String initialEmail;

  /// Opened on top of another screen (the welcome screen, guest Settings).
  final bool showBack;

  /// A guest, whose data on this phone comes along.
  final bool guest;

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _server = TextEditingController();
  final _serverFocus = FocusNode();
  final _name = TextEditingController();
  final _email = TextEditingController();
  final _password = TextEditingController();

  late bool _signup = widget.initialSignUp;
  bool _showSelfHost = false;
  bool _busy = false;
  bool _prefilled = false;

  String? _error;
  bool _unverified = false;
  bool _emailTaken = false;
  bool _passwordOnlyError = false;
  String? _resentMessage;

  /// Post-signup "Check your email." step.
  String? _sentTo;
  late final DeadlineCooldown _resendCooldown = DeadlineCooldown(
    onTick: () {
      if (mounted) setState(() {});
    },
  );
  late final DeadlineCooldown _submitCooldown = DeadlineCooldown(
    onTick: () {
      if (!mounted) return;
      if (_submitCooldown.expired && _submitCooldown.baseMessage != null) {
        _error = null;
        _resentMessage = 'You can try again now.';
        _submitCooldown.baseMessage = null;
      }
      setState(() {});
    },
  );

  /// What the server offers (sign-up, emailed links); null until it answers.
  ({bool signup, bool email})? _features;

  late final AppLifecycleListener _lifecycle;

  @override
  void initState() {
    super.initState();
    _serverFocus.addListener(() {
      if (!_serverFocus.hasFocus && mounted) _askServer();
    });
    _lifecycle = AppLifecycleListener(
      onResume: () {
        if (_features == null && mounted) _askServer();
        _resendCooldown.sync();
        _submitCooldown.sync();
      },
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_prefilled) return;
    _prefilled = true;
    final app = AppScope.of(context);
    _server.text = app.serverUrl;
    _email.text = widget.initialEmail.isNotEmpty
        ? widget.initialEmail
        : app.email;
    final pending = widget.guest ? app.pendingGuestEmail : null;
    if (pending != null) {
      // Signed up already: what's left is logging in once it's confirmed.
      _signup = false;
      _email.text = pending;
    }
    _askServer();
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    _resendCooldown.dispose();
    _submitCooldown.dispose();
    _serverFocus.dispose();
    _server.dispose();
    _name.dispose();
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  void _openTerms() => openPageInBrowser(
    context,
    termsUrl(_server.text),
    fallbackLabel: 'The terms',
  );

  void _openPrivacy() => openPageInBrowser(
    context,
    privacyPolicyUrl(_server.text),
    fallbackLabel: 'The policy',
  );

  /// Whether this server offers sign-up and emailed links. Asked again when
  /// the server address changes.
  Future<void> _askServer() async {
    final server = _server.text;
    final features = await AppScope.read(context).features(server);
    if (mounted && server == _server.text) {
      setState(() {
        _features = features;
        if (features?.signup == false && _signup) _signup = false;
      });
    }
  }

  void _switchMode(bool toSignUp) {
    if (_signup == toSignUp || _busy) return;
    setState(() {
      _signup = toSignUp;
      _error = null;
      _unverified = false;
      _emailTaken = false;
      _passwordOnlyError = false;
      _resentMessage = null;
    });
  }

  void _clearFeedback() {
    if (_error != null ||
        _unverified ||
        _emailTaken ||
        _passwordOnlyError ||
        _resentMessage != null) {
      setState(() {
        if (!_submitCooldown.active) {
          _error = null;
        }
        _unverified = false;
        _emailTaken = false;
        _passwordOnlyError = false;
        _resentMessage = null;
      });
    }
  }

  void _startResendCooldown([int seconds = resendWaitSeconds]) {
    _resendCooldown.start(seconds);
  }

  Future<void> _submit() async {
    if (_busy || _submitCooldown.active) return;
    final email = _email.text.trim();
    final password = _password.text;

    if (_signup) {
      if (email.isEmpty || password.isEmpty) {
        setState(() {
          _error = 'Enter your email and a password.';
          _passwordOnlyError = email.isNotEmpty && password.isEmpty;
        });
        return;
      }
      if (password.length < 8) {
        setState(() {
          _error = 'Use at least 8 characters.';
          _passwordOnlyError = true;
        });
        return;
      }
      if (_features == null) unawaited(_askServer());
      setState(() {
        _busy = true;
        _error = null;
        _emailTaken = false;
        _passwordOnlyError = false;
        _resentMessage = null;
      });
      final app = AppScope.read(context);
      final pending = widget.guest ? app.pendingGuestEmail : null;
      try {
        if (widget.guest) {
          await app.guestSignUp(email, password, _name.text);
        } else {
          await app.signUp(_server.text, email, password, _name.text);
        }
        TextInput.finishAutofillContext();
        if (mounted) {
          DeviceFeedback.tick(enabled: hpHapticsOn(context));
          setState(() {
            _sentTo = email;
            _password.clear();
          });
          _startResendCooldown(resendWaitSeconds);
        }
      } on ApiException catch (error) {
        if (!mounted) return;
        if (error.emailTaken &&
            pending != null &&
            pending.toLowerCase() == email.toLowerCase()) {
          // The account this guest signed up for is confirmed now.
          setState(() {
            _signup = false;
            _resentMessage =
                'Your account is confirmed. Log in to move '
                "this phone's data into it.";
          });
          return;
        }
        setState(() {
          _error = error.message;
          _emailTaken = error.emailTaken;
          _passwordOnlyError = error.code == 'weak_password';
        });
        final wait = error.retryAfter;
        if (error.rateLimited && wait != null && wait.inSeconds > 0) {
          _submitCooldown.start(wait.inSeconds, message: error.message);
        }
      } finally {
        if (mounted) setState(() => _busy = false);
      }
      return;
    }

    if (email.isEmpty || password.isEmpty) {
      setState(() {
        _error = 'Enter your email and password.';
        _passwordOnlyError = email.isNotEmpty && password.isEmpty;
      });
      return;
    }
    if (_features == null) unawaited(_askServer());
    setState(() {
      _busy = true;
      _error = null;
      _unverified = false;
      _emailTaken = false;
      _passwordOnlyError = false;
      _resentMessage = null;
    });
    try {
      // On success the app swaps this screen for HomeShell. A guest logging
      // in to an account it didn't create here chooses first what happens
      // to the phone's data.
      final choice = await AppScope.read(context)
          .login(_server.text, email, password);
      TextInput.finishAutofillContext();
      if (choice != null && mounted) {
        setState(() => _busy = false);
        await askGuestLoginChoice(context, choice);
      }
    } on ApiException catch (error) {
      if (mounted) {
        setState(() {
          _error = error.message;
          _unverified = error.emailUnverified;
        });
        final wait = error.retryAfter;
        if (error.rateLimited && wait != null && wait.inSeconds > 0) {
          _submitCooldown.start(wait.inSeconds, message: error.message);
        }
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _resendVerification(String email) async {
    if (_busy || _resendCooldown.active) return;
    setState(() {
      _busy = true;
      _error = null;
      _resentMessage = null;
    });
    try {
      final said = await AppScope.read(context)
          .resendVerification(_server.text, email);
      if (mounted) {
        setState(() => _resentMessage = said);
        _startResendCooldown(resendWaitSeconds);
      }
    } on ApiException catch (error) {
      if (mounted) {
        setState(() => _error = error.message);
        final wait = error.retryAfter;
        if (wait != null && wait.inSeconds > _resendCooldown.seconds) {
          _startResendCooldown(wait.inSeconds);
        }
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _openForgotPassword() async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => ForgotPasswordScreen(
          server: _server.text,
          email: _email.text.trim(),
        ),
      ),
    );
  }

  Widget _buildCheckEmailStep(String sentTo) {
    return _CheckEmailStep(
      sentTo: sentTo,
      showBack: widget.showBack,
      guest: widget.guest,
      busy: _busy,
      resendSeconds: _resendCooldown.active ? _resendCooldown.seconds : 0,
      error: _error,
      resentMessage: _resentMessage,
      onBackToLogin: () {
        _resendCooldown.clear();
        setState(() {
          _sentTo = null;
          _signup = false;
          _email.text = sentTo;
          _error = null;
          _resentMessage = null;
        });
      },
      onResend: () => _resendVerification(sentTo),
    );
  }

  @override
  Widget build(BuildContext context) {
    final sentTo = _sentTo;
    if (sentTo != null) return _buildCheckEmailStep(sentTo);

    final tokens = context.hp;
    final app = AppScope.of(context);
    final notice = app.notice;
    final features = _features;
    final canSignUp = features?.signup ?? true;
    final canReset = features?.email ?? true;
    final isLogin = !_signup;

    // Single message line: error wins, then unverified note, then app notice.
    String? msgError;
    List<Widget> msgErrorActions = const [];
    String? msgNote;
    Widget? msgNoteAction;

    if (_error != null && !_unverified) {
      msgError = _submitCooldown.active && _submitCooldown.baseMessage != null
          ? formatRateLimitMessage(
              _submitCooldown.baseMessage!,
              _submitCooldown.seconds,
            )
          : _error;
      if (_emailTaken) {
        msgErrorActions = [
          HpInlineAction(label: 'Log in', onTap: () => _switchMode(false)),
          if (canReset)
            HpInlineAction(
              label: 'Forgot password?',
              onTap: _openForgotPassword,
            ),
        ];
      }
    } else if (_resentMessage != null) {
      msgNote = _resentMessage;
    } else if (_unverified && _error != null) {
      msgNote = _error;
      msgNoteAction = HpInlineAction(
        label: _busy
            ? 'Sending…'
            : _resendCooldown.active
            ? 'Send a new link in ${formatCountdown(_resendCooldown.seconds)}'
            : 'Send a new link',
        enabled: !_busy && !_resendCooldown.active,
        onTap: () => _resendVerification(_email.text.trim()),
      );
    } else if (notice != null && notice.isNotEmpty) {
      msgNote = notice;
    } else if (widget.guest && isLogin && app.pendingGuestEmail != null) {
      msgNote =
          'Waiting for you to confirm ${app.pendingGuestEmail}. Open the '
          'emailed link, then log in.';
    }

    final hasCustomServer =
        _server.text.trim().isNotEmpty &&
        ApiClient.normalizeUrl(_server.text) !=
            ApiClient.normalizeUrl(AppController.defaultServer);
    final serverActive = _showSelfHost || hasCustomServer;

    return HpAuthScaffold(
      showBack: widget.showBack,
      footer: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _BlurReveal(
            visible: _showSelfHost,
            dy: 8,
            delayMs: 0,
            child: Padding(
              padding: const EdgeInsets.only(bottom: 12),
              child: HpAuthField(
                key: const ValueKey('hp-selfhost-url'),
                controller: _server,
                focusNode: _serverFocus,
                label: 'Server URL (HTTPS)',
                hint: AppController.defaultServer,
                keyboardType: TextInputType.url,
                textInputAction: TextInputAction.done,
                onChanged: (_) => _clearFeedback(),
                onSubmitted: (_) => _askServer(),
              ),
            ),
          ),
          Align(
            alignment: Alignment.centerRight,
            child: Tooltip(
              message: 'Self-hosted server',
              child: HpPress(
                key: const ValueKey('hp-selfhost-toggle'),
                pressedScale: 0.94,
                minTap: 48,
                semanticLabel: _showSelfHost
                    ? 'Hide self-hosted server'
                    : 'Self-hosted server',
                toggled: _showSelfHost,
                onTap: () => setState(() => _showSelfHost = !_showSelfHost),
                child: HpFrost(
                  borderRadius: BorderRadius.circular(22),
                  sigma: tokens.surfaceBlurSigma,
                  topHighlight: tokens.hairTopHighlight,
                  child: Container(
                    width: 44,
                    height: 44,
                    decoration: BoxDecoration(
                      color: tokens.isDark ? tokens.card : tokens.srf,
                      shape: BoxShape.circle,
                      border: Border.all(
                        color: serverActive
                            ? tokens.acc.withValues(alpha: 0.55)
                            : tokens.hairBorder,
                        width: 1,
                      ),
                    ),
                    alignment: Alignment.center,
                    child: HpIcon(
                      HpIconName.server,
                      size: 20,
                      strokeWidth: 1.8,
                      color: serverActive ? tokens.ink : tokens.mute,
                      active: serverActive,
                      fillColor: tokens.navFill,
                      accentColor: tokens.acc,
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // Heading + subtitle swap (matches web dx=18, delay=110ms + blur)
          _ModeSwap(
            isLogin: isLogin,
            dx: 18,
            delayMs: 110,
            login: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                HpPageTitle(
                  !widget.guest
                      ? 'Welcome back.'
                      : app.pendingGuestEmail != null
                      ? 'Log in to finish.'
                      : 'Log in.',
                  fontSize: 42,
                ),
                const SizedBox(height: 6),
                Text(
                  !widget.guest
                      ? 'Pick up your streaks where you left them.'
                      : app.pendingGuestEmail != null
                      ? 'Log in to the account you just created. '
                            "This phone's data moves into it."
                      : 'Your habits on this phone can come with you.',
                  style: HpType.body(
                    17,
                    weight: FontWeight.w400,
                    color: tokens.mute,
                  ),
                ),
              ],
            ),
            signup: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                HpPageTitle(
                  widget.guest ? 'Create an account.' : 'Start fresh.',
                  fontSize: 42,
                ),
                const SizedBox(height: 6),
                Text(
                  widget.guest
                      ? 'Free. Everything on this phone moves into it.'
                      : 'One small habit a day.',
                  style: HpType.body(
                    17,
                    weight: FontWeight.w400,
                    color: tokens.mute,
                  ),
                ),
              ],
            ),
          ),

          if (canSignUp) ...[
            const SizedBox(height: 22),
            _ModeToggle(
              isLogin: isLogin,
              onSelect: (login) => _switchMode(!login),
            ),
          ],

          const SizedBox(height: 20),

          // Name row opens smoothly in Sign up mode with motion blur (matches web)
          _BlurReveal(
            visible: !isLogin,
            dy: -8,
            scale: 0.97,
            delayMs: 120,
            child: Padding(
              padding: const EdgeInsets.only(bottom: 10),
              child: HpAuthField(
                controller: _name,
                label: 'Name (optional)',
                hint: 'What should we call you?',
                textCapitalization: TextCapitalization.words,
                autofillHints: const [AutofillHints.name],
                maxLength: 100,
                onChanged: (_) => _clearFeedback(),
              ),
            ),
          ),

          HpAuthField(
            controller: _email,
            label: 'Email',
            hint: 'you@example.com',
            keyboardType: TextInputType.emailAddress,
            autofillHints: [
              isLogin ? AutofillHints.username : AutofillHints.email,
            ],
            invalid:
                _emailTaken ||
                (_error != null && !_unverified && !_passwordOnlyError),
            onChanged: (_) => _clearFeedback(),
          ),
          const SizedBox(height: 10),
          HpPasswordField(
            controller: _password,
            newPassword: _signup,
            invalid: _error != null && !_unverified && !_emailTaken,
            onChanged: (_) => _clearFeedback(),
            onSubmitted: (_) => _submit(),
          ),

          // Single message/error slot
          HpAuthMessage(
            error: msgError,
            errorActions: msgErrorActions,
            note: msgNote,
            noteAction: msgNoteAction,
          ),

          // Aux row: Forgot password? (right) or At least 8 characters (left)
          const SizedBox(height: 8),
          ConstrainedBox(
            constraints: const BoxConstraints(minHeight: 48),
            child: _ModeSwap(
              isLogin: isLogin,
              dx: 8,
              delayMs: 190,
              login: canReset
                  ? Align(
                      alignment: Alignment.centerRight,
                      child: HpPress(
                        pressedScale: 0.96,
                        minTap: 48,
                        semanticLabel: 'Forgot password?',
                        onTap: _openForgotPassword,
                        child: Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 4,
                            vertical: 10,
                          ),
                          child: Text(
                            'Forgot password?',
                            style: HpType.body(
                              15,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                            ),
                          ),
                        ),
                      ),
                    )
                  : const SizedBox.shrink(),
              signup: Align(
                alignment: Alignment.centerLeft,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 4),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      HpIcon(HpIconName.info, size: 16, color: tokens.acc),
                      const SizedBox(width: 6),
                      Flexible(
                        child: Text(
                          'At least 8 characters',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),

          const SizedBox(height: 26),

          // Main reversed CTA + secondary pill (labels swap with web motion blur)
          HpMainButton(
            label: _submitCooldown.active
                ? 'Try again in ${formatCountdown(_submitCooldown.seconds)}'
                : isLogin
                ? 'Log in'
                : 'Create account',
            busy: _busy,
            onPressed: _submitCooldown.active ? null : _submit,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              child: _ModeSwap(
                isLogin: isLogin,
                dx: 14,
                delayMs: 70,
                alignment: Alignment.center,
                login: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        _submitCooldown.active
                            ? 'Try again in ${formatCountdown(_submitCooldown.seconds)}'
                            : 'Log in',
                        style: HpType.display(
                          18,
                          weight: FontWeight.w500,
                          color: tokens.revi,
                        ),
                      ),
                      const SizedBox(width: 10),
                      HpButtonTrailingIcon(busy: _busy),
                    ],
                  ),
                ),
                signup: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        _submitCooldown.active
                            ? 'Try again in ${formatCountdown(_submitCooldown.seconds)}'
                            : 'Create account',
                        style: HpType.display(
                          18,
                          weight: FontWeight.w500,
                          color: tokens.revi,
                        ),
                      ),
                      const SizedBox(width: 10),
                      HpButtonTrailingIcon(busy: _busy),
                    ],
                  ),
                ),
              ),
            ),
          ),

          // Terms & Privacy Policy line on sign-up
          _BlurReveal(
            visible: !isLogin,
            dy: 6,
            delayMs: 160,
            child: Padding(
              padding: const EdgeInsets.only(top: 14),
              child: Wrap(
                alignment: WrapAlignment.center,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(
                    'By signing up you agree to the ',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                    ),
                  ),
                  HpPress(
                    pressedScale: 0.96,
                    minTap: 48,
                    semanticLabel: 'Terms',
                    onTap: _openTerms,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Text(
                        'Terms',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.acct,
                        ),
                      ),
                    ),
                  ),
                  Text(
                    ' and ',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                    ),
                  ),
                  HpPress(
                    pressedScale: 0.96,
                    minTap: 48,
                    semanticLabel: 'Privacy Policy',
                    onTap: _openPrivacy,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Text(
                        'Privacy Policy',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.acct,
                        ),
                      ),
                    ),
                  ),
                  Text(
                    '.',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
          if (!widget.guest &&
              !widget.showBack &&
              app.repository.db.meta('user_email') == null) ...[
            HpSecondaryButton(
              key: const ValueKey('hp-login-guest'),
              label: 'Start without an account',
              onPressed: _busy ? null : app.startGuest,
            ),
          ],
        ],
      ),
    );
  }
}

/// Smoothly sliding Log in | Sign up segmented pill with zero overshoot.
class _ModeToggle extends StatelessWidget {
  const _ModeToggle({required this.isLogin, required this.onSelect});

  final bool isLogin;
  final ValueChanged<bool> onSelect;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final radius = BorderRadius.circular(28);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        height: 56,
        padding: const EdgeInsets.all(4),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: LayoutBuilder(
          builder: (context, constraints) {
            final half = constraints.maxWidth / 2;
            return Stack(
              children: [
                AnimatedAlign(
                  alignment: isLogin
                      ? Alignment.centerLeft
                      : Alignment.centerRight,
                  duration: noMotion
                      ? Duration.zero
                      : const Duration(milliseconds: 360),
                  curve: HpCurves.easeOut,
                  child: Container(
                    width: half,
                    height: 48,
                    decoration: BoxDecoration(
                      color: tokens.rev,
                      borderRadius: BorderRadius.circular(24),
                      boxShadow: tokens.isDark
                          ? const []
                          : const [
                              BoxShadow(
                                color: Color(0x550A0A0A),
                                blurRadius: 14,
                                spreadRadius: -6,
                                offset: Offset(0, 6),
                              ),
                            ],
                    ),
                  ),
                ),
                Row(
                  children: [
                    Expanded(
                      child: _ToggleTab(
                        label: 'Log in',
                        active: isLogin,
                        onTap: () => onSelect(true),
                      ),
                    ),
                    Expanded(
                      child: _ToggleTab(
                        label: 'Sign up',
                        active: !isLogin,
                        onTap: () => onSelect(false),
                      ),
                    ),
                  ],
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _ToggleTab extends StatelessWidget {
  const _ToggleTab({
    required this.label,
    required this.active,
    required this.onTap,
  });

  final String label;
  final bool active;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      selected: active,
      onTap: onTap,
      child: Center(
        child: AnimatedDefaultTextStyle(
          // Colour only: a fade.
          duration: hpFadeDuration(context, const Duration(milliseconds: 260)),
          curve: HpCurves.easeOut,
          style: HpType.body(
            16,
            weight: FontWeight.w600,
            color: active ? tokens.revi : tokens.mute,
          ),
          child: FittedBox(fit: BoxFit.scaleDown, child: Text(label)),
        ),
      ),
    );
  }
}

/// Directional slide + motion blur swap matching the web app's `Swap` /
/// `slotStyle` (`frontends/browser/src/lib/motion.ts`): the leaving copy exits
/// quickly (180 ms, blurring 0 → 6 px), while the arriving copy follows after
/// [delayMs] and clears from 6 px blur into focus over 420 ms.
class _ModeSwap extends StatefulWidget {
  const _ModeSwap({
    required this.isLogin,
    required this.login,
    required this.signup,
    this.dx = 16,
    this.delayMs = 0,
    this.alignment = AlignmentDirectional.centerStart,
  });

  final bool isLogin;
  final Widget login;
  final Widget signup;
  final double dx;
  final int delayMs;
  final AlignmentGeometry alignment;

  @override
  State<_ModeSwap> createState() => _ModeSwapState();
}

class _ModeSwapState extends State<_ModeSwap> with TickerProviderStateMixin {
  static const _leaveMs = 190;
  static const _fadeInMs = 420;
  static const _moveInMs = 560;
  static const _maxBlur = 6.0;

  late final AnimationController _loginCtrl = AnimationController(
    vsync: this,
    value: widget.isLogin ? 1.0 : 0.0,
    duration: Duration(milliseconds: widget.delayMs + _moveInMs),
    reverseDuration: const Duration(milliseconds: _leaveMs),
  );
  late final AnimationController _signupCtrl = AnimationController(
    vsync: this,
    value: widget.isLogin ? 0.0 : 1.0,
    duration: Duration(milliseconds: widget.delayMs + _moveInMs),
    reverseDuration: const Duration(milliseconds: _leaveMs),
  );

  @override
  void didUpdateWidget(covariant _ModeSwap old) {
    super.didUpdateWidget(old);
    if (widget.isLogin == old.isLogin) return;
    if (MediaQuery.disableAnimationsOf(context)) {
      _loginCtrl.value = widget.isLogin ? 1.0 : 0.0;
      _signupCtrl.value = widget.isLogin ? 0.0 : 1.0;
      return;
    }
    if (hpNoMotion(context)) {
      // Reduce motion: a plain 120 ms cross-fade, no slide or blur.
      const fade = Duration(milliseconds: 120);
      if (widget.isLogin) {
        _signupCtrl.animateBack(0.0, duration: fade, curve: Curves.linear);
        _loginCtrl.animateTo(1.0, duration: fade, curve: Curves.linear);
      } else {
        _loginCtrl.animateBack(0.0, duration: fade, curve: Curves.linear);
        _signupCtrl.animateTo(1.0, duration: fade, curve: Curves.linear);
      }
      return;
    }
    if (widget.isLogin) {
      _signupCtrl.reverse();
      _loginCtrl.forward();
    } else {
      _loginCtrl.reverse();
      _signupCtrl.forward();
    }
  }

  @override
  void dispose() {
    _loginCtrl.dispose();
    _signupCtrl.dispose();
    super.dispose();
  }

  Widget _paintSlot({
    required AnimationController ctrl,
    required double restDx,
    required Widget child,
    required bool noMotion,
    bool fadeOnly = false,
  }) {
    final v = ctrl.value;
    if (noMotion || (v == 1.0 && !ctrl.isAnimating)) return child;
    if (fadeOnly) return Opacity(opacity: v.clamp(0.0, 1.0), child: child);

    final leaving = ctrl.status == AnimationStatus.reverse || v == 0.0;
    final double opacity;
    final double blur;
    final double moveT;

    if (leaving) {
      // Leaving: 1 -> 0 over 190 ms with ease-in (fast, soft blur out).
      final p = (1.0 - v).clamp(0.0, 1.0);
      final eased = HpCurves.easeIn.transform(p);
      opacity = (1.0 - eased).clamp(0.0, 1.0);
      blur = _maxBlur * eased;
      moveT = 1.0 - eased;
    } else {
      // Arriving: wait delayMs, then fade & clear blur over 420 ms, slide 560 ms.
      final totalMs = widget.delayMs + _moveInMs;
      final elapsedMs = v * totalMs;
      if (elapsedMs <= widget.delayMs) {
        opacity = 0.0;
        blur = _maxBlur;
        moveT = 0.0;
      } else {
        final after = elapsedMs - widget.delayMs;
        final fadeLinear = (after / _fadeInMs).clamp(0.0, 1.0);
        final moveLinear = (after / _moveInMs).clamp(0.0, 1.0);
        final fadeEased = HpCurves.easeOut.transform(fadeLinear);
        opacity = fadeEased.clamp(0.0, 1.0);
        blur = _maxBlur * (1.0 - fadeEased);
        moveT = HpCurves.easeOut.transform(moveLinear);
      }
    }

    Widget painted = Opacity(
      opacity: opacity,
      child: Transform.translate(
        offset: Offset(restDx * (1.0 - moveT), 0),
        child: child,
      ),
    );
    if (blur > 0.05) {
      painted = ImageFiltered(
        imageFilter: ImageFilter.blur(
          sigmaX: blur,
          sigmaY: blur,
          tileMode: TileMode.decal,
        ),
        child: painted,
      );
    }
    return painted;
  }

  @override
  Widget build(BuildContext context) {
    final noMotion = MediaQuery.disableAnimationsOf(context);
    final fadeOnly = !noMotion && hpNoMotion(context);
    return AnimatedBuilder(
      animation: Listenable.merge([_loginCtrl, _signupCtrl]),
      builder: (context, _) {
        final activeCtrl = widget.isLogin ? _loginCtrl : _signupCtrl;
        final leavingCtrl = widget.isLogin ? _signupCtrl : _loginCtrl;
        final activeChild = widget.isLogin ? widget.login : widget.signup;
        final leavingChild = widget.isLogin ? widget.signup : widget.login;
        final activeDx = widget.isLogin ? -widget.dx : widget.dx;
        final leavingDx = widget.isLogin ? widget.dx : -widget.dx;

        return Stack(
          alignment: widget.alignment,
          clipBehavior: Clip.none,
          children: [
            _paintSlot(
              ctrl: activeCtrl,
              restDx: activeDx,
              child: activeChild,
              noMotion: noMotion,
              fadeOnly: fadeOnly,
            ),
            if (!noMotion && leavingCtrl.value > 0.0)
              Positioned.fill(
                child: IgnorePointer(
                  child: ExcludeSemantics(
                    // The leaving copy can be taller than the arriving one
                    // (large text): let it overflow quietly while it fades.
                    child: OverflowBox(
                      alignment: widget.alignment,
                      minHeight: 0,
                      maxHeight: double.infinity,
                      child: _paintSlot(
                        ctrl: leavingCtrl,
                        restDx: leavingDx,
                        child: leavingChild,
                        noMotion: false,
                        fadeOnly: fadeOnly,
                      ),
                    ),
                  ),
                ),
              ),
          ],
        );
      },
    );
  }
}

/// Reveals or hides a sign-up-only slot (Name box, Terms) with vertical slide,
/// gentle scale, and motion blur matching the web app's `slotStyle`.
class _BlurReveal extends StatefulWidget {
  const _BlurReveal({
    required this.visible,
    required this.child,
    this.dy = -8,
    this.scale = 1.0,
    this.delayMs = 120,
  });

  final bool visible;
  final Widget child;
  final double dy;
  final double scale;
  final int delayMs;

  @override
  State<_BlurReveal> createState() => _BlurRevealState();
}

class _BlurRevealState extends State<_BlurReveal>
    with SingleTickerProviderStateMixin {
  static const _leaveMs = 300;
  static const _enterMs = 420;
  static const _maxBlur = 6.0;

  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    value: widget.visible ? 1.0 : 0.0,
    duration: Duration(milliseconds: widget.delayMs + _enterMs),
    reverseDuration: const Duration(milliseconds: _leaveMs),
  );

  @override
  void didUpdateWidget(covariant _BlurReveal old) {
    super.didUpdateWidget(old);
    if (widget.visible == old.visible) return;
    if (MediaQuery.disableAnimationsOf(context)) {
      _ctrl.value = widget.visible ? 1.0 : 0.0;
      return;
    }
    if (hpNoMotion(context)) {
      // Reduce motion: fade in or out over 120 ms, no slide, scale or blur.
      const fade = Duration(milliseconds: 120);
      if (widget.visible) {
        _ctrl.animateTo(1.0, duration: fade, curve: Curves.linear);
      } else {
        _ctrl.animateBack(0.0, duration: fade, curve: Curves.linear);
      }
      return;
    }
    if (widget.visible) {
      _ctrl.forward();
    } else {
      _ctrl.reverse();
    }
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final noMotion = MediaQuery.disableAnimationsOf(context);
    final fadeOnly = !noMotion && hpNoMotion(context);
    return AnimatedBuilder(
      animation: _ctrl,
      child: widget.child,
      builder: (context, child) {
        final v = _ctrl.value;
        if (!widget.visible && (noMotion || v == 0.0)) {
          return const SizedBox(width: double.infinity);
        }
        if (noMotion || (widget.visible && v == 1.0 && !_ctrl.isAnimating)) {
          return child!;
        }
        if (fadeOnly) {
          final faded = Opacity(opacity: v.clamp(0.0, 1.0), child: child!);
          return widget.visible
              ? faded
              : IgnorePointer(child: ExcludeSemantics(child: faded));
        }

        final leaving = _ctrl.status == AnimationStatus.reverse;
        final double heightFactor;
        final double eased;
        if (leaving) {
          // Collapse height smoothly over 300 ms while blurring out in the first 180 ms.
          final p = (1.0 - v).clamp(0.0, 1.0);
          heightFactor = (1.0 - HpCurves.easeOut.transform(p)).clamp(0.0, 1.0);
          final fadeP = (p / 0.6).clamp(0.0, 1.0);
          eased = (1.0 - HpCurves.easeIn.transform(fadeP)).clamp(0.0, 1.0);
        } else {
          // Open height smoothly from 0 ms while blur/opacity enters after delayMs.
          heightFactor = HpCurves.easeOut.transform(v.clamp(0.0, 1.0));
          final totalMs = widget.delayMs + _enterMs;
          final elapsedMs = v * totalMs;
          if (elapsedMs <= widget.delayMs) {
            eased = 0.0;
          } else {
            final linear = ((elapsedMs - widget.delayMs) / _enterMs).clamp(
              0.0,
              1.0,
            );
            eased = HpCurves.easeOut.transform(linear);
          }
        }

        final blur = _maxBlur * (1.0 - eased);
        final scale = widget.scale + (1.0 - widget.scale) * eased;
        Widget painted = Opacity(
          opacity: eased.clamp(0.0, 1.0),
          child: Transform.translate(
            offset: Offset(0, widget.dy * (1.0 - eased)),
            child: scale == 1.0
                ? child!
                : Transform.scale(scale: scale, child: child!),
          ),
        );
        if (blur > 0.05) {
          painted = ImageFiltered(
            imageFilter: ImageFilter.blur(
              sigmaX: blur,
              sigmaY: blur,
              tileMode: TileMode.decal,
            ),
            child: painted,
          );
        }
        if (!widget.visible) {
          painted = IgnorePointer(child: ExcludeSemantics(child: painted));
        }
        return ClipRect(
          child: Align(
            alignment: Alignment.topCenter,
            heightFactor: heightFactor,
            child: painted,
          ),
        );
      },
    );
  }
}

/// Post-signup confirmation screen with [HpAuthSuccessBurst] and staggered
/// entrance under 1 second so resend cooldown stays responsive.
class _CheckEmailStep extends StatefulWidget {
  const _CheckEmailStep({
    required this.sentTo,
    required this.showBack,
    required this.guest,
    required this.busy,
    required this.resendSeconds,
    required this.error,
    required this.resentMessage,
    required this.onBackToLogin,
    required this.onResend,
  });

  final String sentTo;
  final bool showBack;
  final bool guest;
  final bool busy;
  final int resendSeconds;
  final String? error;
  final String? resentMessage;
  final VoidCallback onBackToLogin;
  final VoidCallback onResend;

  @override
  State<_CheckEmailStep> createState() => _CheckEmailStepState();
}

class _CheckEmailStepState extends State<_CheckEmailStep>
    with SingleTickerProviderStateMixin {
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 760),
  );
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    if (hpNoMotion(context)) {
      _ctrl.value = 1.0;
    } else {
      _ctrl.forward();
    }
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  Widget _stagger(double start, double end, Widget child, bool noMotion) {
    if (noMotion) return child;
    return AnimatedBuilder(
      animation: _ctrl,
      builder: (context, inner) {
        final t = HpCurves.easeOut.transform(
          ((_ctrl.value - start) / (end - start)).clamp(0.0, 1.0),
        );
        return Opacity(
          opacity: t,
          child: Transform.translate(
            offset: Offset(0, 12.0 * (1.0 - t)),
            child: inner,
          ),
        );
      },
      child: child,
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final emblem = Container(
      decoration: BoxDecoration(
        color: tokens.card,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: tokens.hairBorder, width: 1),
      ),
      alignment: Alignment.center,
      child: HpIcon(HpIconName.mail, size: 32, color: tokens.ink),
    );

    return HpAuthScaffold(
      showBack: widget.showBack,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Center(
            child: HpAuthSuccessBurst(
              progress: _ctrl,
              emblem: emblem,
              emblemSize: 76,
              cornerRadius: 20,
              noMotion: noMotion,
            ),
          ),
          const SizedBox(height: 8),
          _stagger(
            0.16,
            0.54,
            const HpPageTitle('Check your email.', fontSize: 40),
            noMotion,
          ),
          const SizedBox(height: 10),
          _stagger(
            0.24,
            0.66,
            Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text.rich(
                  TextSpan(
                    text: 'We sent a confirmation link to ',
                    style: HpType.body(
                      17,
                      weight: FontWeight.w400,
                      color: tokens.mute,
                      height: 1.4,
                    ),
                    children: [
                      TextSpan(
                        text: widget.sentTo,
                        style: TextStyle(
                          fontWeight: FontWeight.w700,
                          color: tokens.ink,
                        ),
                      ),
                      TextSpan(
                        text: widget.guest
                            ? ". Open it to confirm your address, then log in here to move this phone's data into your account."
                            : '. Open it to confirm your address, then log in here or on the web.',
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 20),
                Text(
                  'The link works for 24 hours. Nothing there? Check your spam folder, or send it again.',
                  style: HpType.body(
                    15,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                    height: 1.45,
                  ),
                ),
              ],
            ),
            noMotion,
          ),
          HpAuthMessage(error: widget.error, note: widget.resentMessage),
          const SizedBox(height: 32),
          _stagger(
            0.34,
            0.78,
            Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                HpMainButton(
                  label: 'Back to log in',
                  onPressed: widget.onBackToLogin,
                ),
                const SizedBox(height: 12),
                HpSecondaryButton(
                  label: widget.busy
                      ? 'Sending…'
                      : widget.resendSeconds > 0
                      ? 'Send it again in ${formatCountdown(widget.resendSeconds)}'
                      : 'Send it again',
                  onPressed: widget.busy || widget.resendSeconds > 0
                      ? null
                      : widget.onResend,
                ),
              ],
            ),
            noMotion,
          ),
        ],
      ),
    );
  }
}
