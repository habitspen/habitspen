part of 'settings_screen.dart';

// Settings' account changes as 4-theme Habits Pen bottom sheets and dialogs:
// Change email, Change password, Sign out confirmation, and Delete account.

Future<void> _confirmSignOut(BuildContext context) async {
  final tokens = context.hp;
  final app = AppScope.read(context);
  final pending = app.repository.pendingChanges;
  await showDialog<void>(
    context: context,
    barrierDismissible: true,
    barrierColor: tokens.scrim,
    builder: (dialogContext) => _SignOutDialog(app: app, pending: pending),
  );
}

class _SignOutDialog extends StatefulWidget {
  const _SignOutDialog({required this.app, required this.pending});

  final AppController app;
  final int pending;

  @override
  State<_SignOutDialog> createState() => _SignOutDialogState();
}

class _SignOutDialogState extends State<_SignOutDialog> {
  bool _busy = false;

  Future<void> _signOut() async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await widget.app.logout();
    } finally {
      if (mounted) Navigator.of(context).pop();
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final pending = widget.pending;
    final radius = BorderRadius.circular(28);
    final dangerFg = tokens.isDark ? const Color(0xFF0A0A0A) : Colors.white;

    return PopScope(
      canPop: !_busy,
      child: Align(
        alignment: Alignment.bottomCenter,
        child: Padding(
          padding: EdgeInsets.fromLTRB(18, 18, 18, 18 + bottomPad),
          child: HpFrost(
            borderRadius: radius,
            sigma: tokens.sheetBlurSigma,
            topHighlight: tokens.hairTopHighlight,
            child: Material(
              color: tokens.sheetBg,
              shape: RoundedRectangleBorder(
                borderRadius: radius,
                side: BorderSide(color: tokens.hairBorder, width: 1),
              ),
              elevation: tokens.isDark ? 0 : 20,
              shadowColor: const Color(0x800A0A0A),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 22, 20, 16),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text(
                      'Sign out of this phone?',
                      style: HpType.display(
                        22,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        letterSpacing: -0.4,
                      ),
                    ),
                    const SizedBox(height: 10),
                    if (pending > 0)
                      Text.rich(
                        TextSpan(
                          text:
                              'Habits Pen’s data is removed from this phone. ',
                          style: HpType.body(
                            15,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.45,
                          ),
                          children: [
                            TextSpan(
                              text:
                                  '$pending ${pending == 1 ? 'change' : 'changes'}',
                              style: TextStyle(
                                fontWeight: FontWeight.w700,
                                color: tokens.del,
                              ),
                            ),
                            TextSpan(
                              text:
                                  ' ${pending == 1 ? 'hasn’t' : 'haven’t'} '
                                  'synced yet and would be lost.',
                            ),
                          ],
                        ),
                      )
                    else
                      Text(
                        'Your data is removed from this phone. It stays on the '
                        'server and comes back when you log in again.',
                        style: HpType.body(
                          15,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.45,
                        ),
                      ),
                    const SizedBox(height: 18),
                    HpPress(
                      pressedScale: 0.97,
                      semanticLabel: _busy ? 'Signing out' : 'Sign out',
                      enabled: !_busy,
                      onTap: _busy ? null : _signOut,
                      child: Container(
                        height: 56,
                        decoration: BoxDecoration(
                          color: tokens.del,
                          borderRadius: BorderRadius.circular(28),
                        ),
                        alignment: Alignment.center,
                        child: _busy
                            ? Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  SizedBox(
                                    width: 18,
                                    height: 18,
                                    child: CircularProgressIndicator(
                                      strokeWidth: 2.3,
                                      color: dangerFg,
                                    ),
                                  ),
                                  const SizedBox(width: 10),
                                  Text(
                                    'Signing out…',
                                    style: HpType.body(
                                      16,
                                      weight: FontWeight.w700,
                                      color: dangerFg,
                                    ),
                                  ),
                                ],
                              )
                            : Text(
                                'Sign out',
                                style: HpType.body(
                                  16,
                                  weight: FontWeight.w700,
                                  color: dangerFg,
                                ),
                              ),
                      ),
                    ),
                    const SizedBox(height: 6),
                    HpPress(
                      pressedScale: 0.97,
                      semanticLabel: 'Stay signed in',
                      enabled: !_busy,
                      onTap: _busy ? null : () => Navigator.of(context).pop(),
                      child: Container(
                        height: 48,
                        alignment: Alignment.center,
                        child: Text(
                          'Stay signed in',
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: _busy ? tokens.mute : tokens.ink,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Change email: form step → "Check your new inbox" confirmation step.
Future<void> _changeEmail(BuildContext context) {
  return showHpBottomSheet<void>(
    context: context,
    tall: false,
    builder: (_) => const _ChangeEmailSheet(),
  );
}

bool _emailValid(String email) {
  final trimmed = email.trim();
  if (trimmed.isEmpty || RegExp(r'\s').hasMatch(trimmed)) return false;
  final at = trimmed.indexOf('@');
  if (at <= 0 || at != trimmed.lastIndexOf('@')) return false;
  final domain = trimmed.substring(at + 1);
  final labels = domain.split('.');
  return labels.length >= 2 && labels.every((l) => l.isNotEmpty);
}

bool _emailLooksWrong(String email) {
  final value = email.trim();
  return RegExp(r'\s').hasMatch(value) || '@'.allMatches(value).length > 1;
}

class _ChangeEmailSheet extends StatefulWidget {
  const _ChangeEmailSheet();

  @override
  State<_ChangeEmailSheet> createState() => _ChangeEmailSheetState();
}

class _ChangeEmailSheetState extends State<_ChangeEmailSheet> {
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;
  bool _touched = false;
  bool _submitted = false;
  String? _error;
  String? _sentTo;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final next = _email.text.trim();
    if (_busy) return;
    setState(() => _submitted = true);
    if (!_emailValid(next) || _password.text.isEmpty) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await AppScope.read(context).changeEmail(next, _password.text);
      if (mounted) setState(() => _sentTo = next);
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final sent = _sentTo;
    final trimmed = _email.text.trim();
    final canSubmit =
        !_busy && _emailValid(trimmed) && _password.text.isNotEmpty;
    final showEmailError =
        _emailLooksWrong(_email.text) ||
        ((_touched || _submitted) &&
            trimmed.isNotEmpty &&
            !_emailValid(trimmed)) ||
        (_submitted && !_emailValid(trimmed));
    final problem = showEmailError
        ? 'That doesn’t look like an email address.'
        : _error;

    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(20, 14, 20, 24 + bottomPad),
      child: AutofillGroup(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              sent != null ? 'Check your new inbox' : 'Change email',
              style: HpType.display(
                26,
                weight: FontWeight.w600,
                color: tokens.ink,
                letterSpacing: -0.6,
              ),
            ),
            const SizedBox(height: 10),
            if (sent != null) ...[
              const SizedBox(height: 6),
              Center(
                child: Container(
                  width: 64,
                  height: 64,
                  decoration: BoxDecoration(
                    color: tokens.rev,
                    shape: BoxShape.circle,
                  ),
                  alignment: Alignment.center,
                  child: HpIcon(HpIconName.mail, size: 28, color: tokens.acc),
                ),
              ),
              const SizedBox(height: 14),
              Text.rich(
                TextSpan(
                  text: 'We sent a link to ',
                  style: HpType.body(
                    16,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                    height: 1.5,
                  ),
                  children: [
                    TextSpan(
                      text: sent,
                      style: TextStyle(
                        fontWeight: FontWeight.w700,
                        color: tokens.ink,
                      ),
                    ),
                    TextSpan(
                      text:
                          '. Open it within 24 hours to switch. Until then you log in with ${app.email}.',
                    ),
                  ],
                ),
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 20),
              _SheetPrimaryButton(
                label: 'Done',
                onTap: () => Navigator.of(context).pop(),
              ),
            ] else ...[
              Text(
                'We’ll send a link to the new address. Your account keeps its '
                'current address until you open it.',
                style: HpType.body(
                  15,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                  height: 1.45,
                ),
              ),
              const SizedBox(height: 16),
              Focus(
                skipTraversal: true,
                onFocusChange: (hasFocus) {
                  if (!hasFocus && !_touched) setState(() => _touched = true);
                },
                child: HpAuthField(
                  controller: _email,
                  label: 'New email',
                  hint: 'you@example.com',
                  keyboardType: TextInputType.emailAddress,
                  autofillHints: const [AutofillHints.email],
                  invalid: showEmailError,
                  onChanged: (_) => setState(() => _error = null),
                ),
              ),
              const SizedBox(height: 12),
              HpPasswordField(
                controller: _password,
                label: 'Password',
                onChanged: (_) => setState(() => _error = null),
                onSubmitted: (_) => _send(),
              ),
              if (problem != null) ...[
                const SizedBox(height: 12),
                Text(
                  problem,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w600,
                    color: tokens.del,
                  ),
                ),
              ],
              const SizedBox(height: 18),
              _SheetPrimaryButton(
                label: _busy ? 'Sending…' : 'Send the link',
                enabled: canSubmit,
                onTap: canSubmit ? _send : null,
              ),
              const SizedBox(height: 6),
              _SheetCancelButton(onTap: () => Navigator.of(context).pop()),
            ],
          ],
        ),
      ),
    );
  }
}

/// Change password: signs out every other device.
Future<void> _changePassword(BuildContext context) {
  return showHpBottomSheet<void>(
    context: context,
    tall: false,
    builder: (_) => const _ChangePasswordSheet(),
  );
}

class _ChangePasswordSheet extends StatefulWidget {
  const _ChangePasswordSheet();

  @override
  State<_ChangePasswordSheet> createState() => _ChangePasswordSheetState();
}

class _ChangePasswordSheetState extends State<_ChangePasswordSheet> {
  final _current = TextEditingController();
  final _next = TextEditingController();
  final _repeat = TextEditingController();
  bool _busy = false;
  bool _touchedNext = false;
  bool _touchedRepeat = false;
  bool _submitted = false;
  String? _serverError;

  @override
  void dispose() {
    _current.dispose();
    _next.dispose();
    _repeat.dispose();
    super.dispose();
  }

  String? get _validationError {
    final show = _submitted || _touchedNext || _touchedRepeat;
    if (!show) return null;
    if (_next.text.isNotEmpty && _next.text.length < 8) {
      return 'Use at least 8 characters.';
    }
    if (_repeat.text.isNotEmpty && _next.text != _repeat.text) {
      return "The passwords don't match.";
    }
    return null;
  }

  bool get _canSubmit =>
      !_busy &&
      _current.text.isNotEmpty &&
      _next.text.length >= 8 &&
      _next.text == _repeat.text;

  Future<void> _save() async {
    setState(() => _submitted = true);
    if (!_canSubmit) return;
    setState(() {
      _busy = true;
      _serverError = null;
    });
    try {
      await AppScope.read(context).changePassword(_current.text, _next.text);
      if (!mounted) return;
      Navigator.of(context).pop();
      showHpToast(
        context,
        'Password changed. Your other devices were signed out.',
      );
    } on ApiException catch (error) {
      if (mounted) setState(() => _serverError = error.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final error = _validationError ?? _serverError;

    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(20, 14, 20, 24 + bottomPad),
      child: AutofillGroup(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              'Change password',
              style: HpType.display(
                26,
                weight: FontWeight.w600,
                color: tokens.ink,
                letterSpacing: -0.6,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              'Changing it signs out every other device.',
              style: HpType.body(
                15,
                weight: FontWeight.w500,
                color: tokens.mute,
                height: 1.45,
              ),
            ),
            const SizedBox(height: 16),
            HpPasswordField(
              controller: _current,
              label: 'Current password',
              textInputAction: TextInputAction.next,
              onChanged: (_) => setState(() => _serverError = null),
            ),
            const SizedBox(height: 12),
            Focus(
              skipTraversal: true,
              onFocusChange: (hasFocus) {
                if (!hasFocus && !_touchedNext) {
                  setState(() => _touchedNext = true);
                }
              },
              child: HpPasswordField(
                controller: _next,
                label: 'New password',
                newPassword: true,
                textInputAction: TextInputAction.next,
                onChanged: (_) => setState(() => _serverError = null),
              ),
            ),
            const SizedBox(height: 6),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 4),
              child: Text(
                newPasswordHelp,
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                ),
              ),
            ),
            const SizedBox(height: 12),
            Focus(
              skipTraversal: true,
              onFocusChange: (hasFocus) {
                if (!hasFocus && !_touchedRepeat) {
                  setState(() => _touchedRepeat = true);
                }
              },
              child: HpPasswordField(
                controller: _repeat,
                label: 'Repeat new password',
                newPassword: true,
                onChanged: (_) => setState(() => _serverError = null),
                onSubmitted: (_) => _save(),
              ),
            ),
            if (error != null) ...[
              const SizedBox(height: 12),
              Text(
                error,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: tokens.del,
                ),
              ),
            ],
            const SizedBox(height: 18),
            _SheetPrimaryButton(
              label: _busy ? 'Changing…' : 'Change password',
              enabled: _canSubmit,
              onTap: _canSubmit ? _save : null,
            ),
            const SizedBox(height: 6),
            _SheetCancelButton(onTap: () => Navigator.of(context).pop()),
          ],
        ),
      ),
    );
  }
}

const _deletionEffect =
    'This removes your habits, your log, your notes and the account itself, '
    "and signs out every device. It can't be undone.";

/// Deleting the account, after its password. Immediate; the phone's copy
/// goes too and the sign-in screen says so.
class _DeleteCard extends StatelessWidget {
  const _DeleteCard();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              '$_deletionEffect Export your data first if you want a copy.',
              style: HpType.body(
                15,
                weight: FontWeight.w500,
                color: tokens.ink,
                height: 1.45,
              ),
            ),
            const SizedBox(height: 14),
            _OutlinePillButton(
              label: 'Delete account',
              icon: HpIconName.trash,
              danger: true,
              onTap: () => showHpBottomSheet<void>(
                context: context,
                tall: false,
                builder: (_) => const _DeleteAccountSheet(),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _DeleteAccountSheet extends StatefulWidget {
  const _DeleteAccountSheet();

  @override
  State<_DeleteAccountSheet> createState() => _DeleteAccountSheetState();
}

class _DeleteAccountSheetState extends State<_DeleteAccountSheet> {
  final _password = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<void> _delete() async {
    if (_busy || _password.text.isEmpty) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await AppScope.read(context).deleteAccount(_password.text);
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final canSubmit = !_busy && _password.text.isNotEmpty;

    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(20, 14, 20, 24 + bottomPad),
      child: AutofillGroup(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              'Delete your account?',
              style: HpType.display(
                26,
                weight: FontWeight.w600,
                color: tokens.ink,
                letterSpacing: -0.6,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              "$_deletionEffect Copies in the server's encrypted backups "
              'disappear within 30 days.',
              style: HpType.body(
                15,
                weight: FontWeight.w500,
                color: tokens.mute,
                height: 1.45,
              ),
            ),
            const SizedBox(height: 16),
            HpPasswordField(
              controller: _password,
              label: 'Enter your password to confirm',
              onChanged: (_) => setState(() => _error = null),
              onSubmitted: (_) => _delete(),
            ),
            if (_error != null) ...[
              const SizedBox(height: 12),
              Text(
                _error!,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: tokens.del,
                ),
              ),
            ],
            const SizedBox(height: 18),
            _SheetPrimaryButton(
              label: _busy ? 'Deleting…' : 'Delete my account',
              danger: true,
              enabled: canSubmit,
              onTap: canSubmit ? _delete : null,
            ),
            const SizedBox(height: 6),
            _SheetCancelButton(
              label: 'Keep my account',
              onTap: () => Navigator.of(context).pop(),
            ),
          ],
        ),
      ),
    );
  }
}

class _SheetPrimaryButton extends StatelessWidget {
  const _SheetPrimaryButton({
    required this.label,
    required this.onTap,
    this.danger = false,
    this.enabled = true,
  });

  final String label;
  final VoidCallback? onTap;
  final bool danger;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    final bg = active ? (danger ? tokens.del : tokens.rev) : tokens.line;
    final dangerFg = tokens.isDark ? const Color(0xFF0A0A0A) : Colors.white;
    final fg = active ? (danger ? dangerFg : tokens.revi) : tokens.mute;
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      enabled: active,
      onTap: active ? onTap : null,
      child: Container(
        height: 56,
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(28),
          border: active && !danger && tokens.isGlass
              ? Border.all(color: tokens.raiseBorder)
              : null,
        ),
        alignment: Alignment.center,
        child: Text(
          label,
          style: HpType.body(16, weight: FontWeight.w700, color: fg),
        ),
      ),
    );
  }
}

class _SheetCancelButton extends StatelessWidget {
  const _SheetCancelButton({required this.onTap, this.label = 'Cancel'});

  final VoidCallback onTap;
  final String label;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      onTap: onTap,
      child: Container(
        height: 48,
        alignment: Alignment.center,
        child: Text(
          label,
          style: HpType.body(16, weight: FontWeight.w700, color: tokens.ink),
        ),
      ),
    );
  }
}
