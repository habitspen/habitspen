part of 'settings_screen.dart';

// Settings for a guest (T6): the phone has no account, so Account offers
// Log in and Create account (both bring the phone's data along), Privacy
// keeps only the fingerprint lock, AI & MCP needs an account, and Data &
// sync holds the backup file (T7) and "Delete guest data".

/// The profile card's and Account page's name for a guest.
const guestTitle = 'Guest on this phone';

/// AI & MCP for a guest, in Settings' list and on its page.
const guestAiLine = 'Needs an account.';

/// Privacy & security for a guest: why the account-only parts are hidden.
const guestPrivacyLine =
    'Signed-in devices, sign-in emails and recent activity belong to an '
    'account, so they are hidden while you use Habits Pen without one.';

const _guestDeleteTitle = 'Delete everything on this phone?';
const _guestDeleteBody = 'Save a backup file first if you may want it.';
const _restoreTitle = 'Replace everything on this phone with this backup?';

/// Log in | Create account for a guest (the owner's choice, 15 December
/// 2026), in the profile card and on the Account, Data & sync and AI & MCP
/// pages. While a sign-up waits for its emailed confirmation ([pending]),
/// one "Log in to finish" instead.
class _GuestAccountButtons extends StatelessWidget {
  const _GuestAccountButtons({required this.pending});

  final String? pending;

  @override
  Widget build(BuildContext context) {
    if (pending != null) {
      return _GuestButton(
        key: const ValueKey('hp-guest-finish'),
        label: 'Log in to finish',
        reversed: true,
        onTap: () => openGuestAccount(context, signUp: false),
      );
    }
    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        Expanded(
          flex: 2,
          child: _GuestButton(
            key: const ValueKey('hp-guest-log-in'),
            label: 'Log in',
            reversed: false,
            onTap: () => openGuestAccount(context, signUp: false),
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          flex: 3,
          child: _GuestButton(
            key: const ValueKey('hp-guest-create-account'),
            label: 'Create account',
            reversed: true,
            onTap: () => openGuestAccount(context, signUp: true),
          ),
        ),
      ],
    );
  }
}

/// A 48 dp pill: outlined, or [reversed] (ink background) for the main one.
class _GuestButton extends StatelessWidget {
  const _GuestButton({
    super.key,
    required this.label,
    required this.reversed,
    required this.onTap,
  });

  final String label;
  final bool reversed;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.96,
      semanticLabel: label,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 48),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: reversed ? tokens.rev : tokens.raise,
          borderRadius: BorderRadius.circular(24),
          border: reversed
              ? tokens.isGlass
                    ? Border.all(color: tokens.raiseBorder, width: 1)
                    : null
              : Border.all(color: tokens.line2, width: 1.5),
        ),
        child: FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            label,
            maxLines: 1,
            softWrap: false,
            textAlign: TextAlign.center,
            style: HpType.body(
              15,
              weight: FontWeight.w700,
              color: reversed ? tokens.revi : tokens.ink,
            ),
          ),
        ),
      ),
    );
  }
}

class _GuestAccountBody extends StatelessWidget {
  const _GuestAccountBody();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final pending = AppScope.of(context).pendingGuestEmail;
    final radius = BorderRadius.circular(24);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _SettingsSection(
          label: guestTitle,
          description:
              'You are using Habits Pen without an account. Your habits, '
              'routines and journal are kept on this phone only, and nothing '
              'is sent to Habits Pen. If this phone is lost or reset, they '
              'are gone, unless you saved a backup file.',
          child: HpFrost(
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
                    'Cloud sync',
                    style: HpType.body(
                      16,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    pending != null
                        ? 'Waiting for you to confirm $pending. Open the '
                              "emailed link, then log in to move this phone's "
                              'data into your account.'
                        : 'Log in to an account you already have, or create a '
                              'free one. Your habits come with you, then stay '
                              'in step with the web app and your other devices.',
                    key: const ValueKey('hp-guest-account-line'),
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.4,
                    ),
                  ),
                  const SizedBox(height: 14),
                  _GuestAccountButtons(pending: pending),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _GuestPrivacyBody extends StatelessWidget {
  const _GuestPrivacyBody();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const _SettingsSection(
          label: 'Fingerprint lock',
          description: 'Protect the app with your phone’s biometrics every time it opens.',
          child: _LockCard(),
        ),
        const SizedBox(height: 26),
        _InfoNote(
          icon: HpIconName.shield,
          child: Text(
            guestPrivacyLine,
            key: const ValueKey('hp-guest-privacy-line'),
            style: HpType.body(
              15,
              weight: FontWeight.w500,
              color: tokens.mute,
              height: 1.45,
            ),
          ),
        ),
      ],
    );
  }
}

class _GuestAiBody extends StatelessWidget {
  const _GuestAiBody();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    return _SettingsSection(
      label: 'AI assistants',
      description:
          'Connect Claude, ChatGPT, Cursor and more to read and update your '
          'habits.',
      child: HpFrost(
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
                guestAiLine,
                key: const ValueKey('hp-guest-ai-line'),
                style: HpType.body(
                  16,
                  weight: FontWeight.w700,
                  color: tokens.ink,
                ),
              ),
              const SizedBox(height: 14),
              _GuestAccountButtons(
                pending: AppScope.of(context).pendingGuestEmail,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _GuestDataBody extends StatefulWidget {
  const _GuestDataBody();

  @override
  State<_GuestDataBody> createState() => _GuestDataBodyState();
}

class _GuestDataBodyState extends State<_GuestDataBody> {
  bool _busy = false;

  /// Why the last restore was refused, shown under the buttons.
  String? _problem;

  Future<void> _save() async {
    if (_busy) return;
    final app = AppScope.read(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final outcome = await app.saveBackup();
      if (mounted && outcome == BackupSaveOutcome.saved) {
        showHpToast(context, 'Backup file saved.');
      }
    } on Exception {
      if (mounted) {
        showHpToast(
          context,
          "Couldn't save the backup file. Try again.",
          isError: true,
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _restore() async {
    if (_busy) return;
    final app = AppScope.read(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final contents = await app.pickBackup();
      if (contents == null || !mounted) return;
      final replace = await _confirmGuestAction(
        context,
        title: _restoreTitle,
        body: _restoreSummary(contents),
        confirmLabel: 'Replace',
        confirmKey: 'hp-backup-restore-confirm',
        cancelLabel: 'Keep what’s here',
        cancelKey: 'hp-backup-restore-cancel',
        danger: false,
      );
      if (replace != true || !mounted) return;
      await app.restoreBackup(contents);
      if (mounted) showHpToast(context, 'Backup restored.');
    } on BackupRefused catch (refused) {
      if (mounted) setState(() => _problem = refused.message);
    } catch (error) {
      debugPrint('Restore failed: $error');
      if (mounted) setState(() => _problem = backupRestoreFailedMessage);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  static String _restoreSummary(BackupContents contents) {
    String count(int n, String one, String many) => '$n ${n == 1 ? one : many}';
    final habits = contents.habits.length;
    final routines = contents.categories.length;
    final entries = contents.journalEntries.length;
    return 'The file holds ${count(habits, 'habit', 'habits')}, '
        '${count(routines, 'routine', 'routines')} and '
        '${count(entries, 'journal entry', 'journal entries')}. They replace '
        'everything on this phone now.';
  }

  Future<void> _delete() async {
    if (_busy) return;
    final app = AppScope.read(context);
    final delete = await _confirmGuestAction(
      context,
      title: _guestDeleteTitle,
      body: _guestDeleteBody,
      confirmLabel: 'Delete',
      confirmKey: 'hp-guest-delete-confirm',
      cancelLabel: 'Keep my data',
      cancelKey: 'hp-guest-delete-cancel',
      danger: true,
      extra: (dialogContext) => _OutlinePillButton(
        key: const ValueKey('hp-guest-delete-backup'),
        label: 'Save a backup file',
        icon: HpIconName.download,
        onTap: _save,
      ),
    );
    if (delete == true) await app.deleteGuestData();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final problem = _problem;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _SettingsSection(
          label: 'Backup file',
          description:
              'Without an account, nothing is synced. Save everything on '
              'this phone as one file, or put a saved one back.',
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              _OutlinePillButton(
                key: const ValueKey('hp-backup-save'),
                label: 'Save a backup file',
                icon: HpIconName.download,
                enabled: !_busy,
                onTap: _save,
              ),
              const SizedBox(height: 10),
              _OutlinePillButton(
                key: const ValueKey('hp-backup-restore'),
                label: 'Restore from a backup file',
                icon: HpIconName.history,
                enabled: !_busy,
                onTap: _restore,
              ),
              const SizedBox(height: 10),
              _OutlinePillButton(
                label: 'Export habits log (CSV)',
                icon: HpIconName.download,
                enabled: !_busy,
                onTap: () async {
                  if (_busy) return;
                  final app = AppScope.read(context);
                  setState(() => _busy = true);
                  try {
                    final outcome = await app.saveHabitsCsv();
                    if (mounted && outcome == BackupSaveOutcome.saved) {
                      showHpToast(this.context, 'Habits CSV saved.');
                    }
                  } finally {
                    if (mounted) setState(() => _busy = false);
                  }
                },
              ),
              const SizedBox(height: 10),
              _OutlinePillButton(
                label: 'Export journal (CSV)',
                icon: HpIconName.download,
                enabled: !_busy,
                onTap: () async {
                  if (_busy) return;
                  final app = AppScope.read(context);
                  setState(() => _busy = true);
                  try {
                    final outcome = await app.saveJournalCsv();
                    if (mounted && outcome == BackupSaveOutcome.saved) {
                      showHpToast(this.context, 'Journal CSV saved.');
                    }
                  } finally {
                    if (mounted) setState(() => _busy = false);
                  }
                },
              ),
              const SizedBox(height: 10),
              _OutlinePillButton(
                label: 'Import data (JSON, CSV, Loop)',
                icon: HpIconName.history,
                enabled: !_busy,
                onTap: () => openImportSheet(context),
              ),
              if (problem != null) ...[
                const SizedBox(height: 12),
                Semantics(
                  liveRegion: true,
                  child: Text(
                    problem,
                    key: const ValueKey('hp-backup-problem'),
                    style: HpType.body(
                      14,
                      weight: FontWeight.w600,
                      color: tokens.del,
                      height: 1.4,
                    ),
                  ),
                ),
              ],
              const SizedBox(height: 12),
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: HpIcon(
                      HpIconName.shieldAlert,
                      size: 16,
                      color: tokens.acc,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      backupWarning,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                        height: 1.4,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 26),
        _SettingsSection(
          label: 'Cloud sync',
          description:
              'Sync with the web app and your other devices: log in, or '
              'create a free account. This phone’s data comes with you.',
          child: _GuestAccountButtons(
            pending: AppScope.of(context).pendingGuestEmail,
          ),
        ),
        const SizedBox(height: 26),
        _SettingsSection(
          label: 'Delete guest data',
          description:
              'Remove everything from this phone and go back to the first '
              'screen.',
          child: _OutlinePillButton(
            key: const ValueKey('hp-guest-delete'),
            label: 'Delete guest data',
            danger: true,
            enabled: !_busy,
            onTap: _delete,
          ),
        ),
      ],
    );
  }
}

/// Themed bottom dialog card matching all 4 themes. True when confirmed.
Future<bool?> _confirmGuestAction(
  BuildContext context, {
  required String title,
  required String body,
  required String confirmLabel,
  required String confirmKey,
  required String cancelLabel,
  required String cancelKey,
  required bool danger,
  Widget Function(BuildContext dialogContext)? extra,
}) {
  final tokens = context.hp;
  return showDialog<bool>(
    context: context,
    barrierDismissible: true,
    barrierColor: tokens.scrim,
    builder: (dialogContext) {
      final t = dialogContext.hp;
      final bottomPad = MediaQuery.paddingOf(dialogContext).bottom;
      final radius = BorderRadius.circular(28);
      final dangerFg = t.isDark ? const Color(0xFF0A0A0A) : Colors.white;

      return Align(
        alignment: Alignment.bottomCenter,
        child: Padding(
          padding: EdgeInsets.fromLTRB(18, 18, 18, 18 + bottomPad),
          child: HpFrost(
            borderRadius: radius,
            sigma: t.sheetBlurSigma,
            topHighlight: t.hairTopHighlight,
            child: Material(
              color: t.sheetBg,
              shape: RoundedRectangleBorder(
                borderRadius: radius,
                side: BorderSide(color: t.hairBorder, width: 1),
              ),
              elevation: t.isDark ? 0 : 20,
              shadowColor: const Color(0x800A0A0A),
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(20, 22, 20, 16),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text(
                      title,
                      style: HpType.display(
                        22,
                        weight: FontWeight.w600,
                        color: t.ink,
                        letterSpacing: -0.4,
                      ),
                    ),
                    const SizedBox(height: 10),
                    Text(
                      body,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w500,
                        color: t.mute,
                        height: 1.45,
                      ),
                    ),
                    if (extra != null) ...[
                      const SizedBox(height: 14),
                      extra(dialogContext),
                    ],
                    const SizedBox(height: 18),
                    HpPress(
                      key: ValueKey(confirmKey),
                      pressedScale: 0.97,
                      semanticLabel: confirmLabel,
                      onTap: () => Navigator.of(dialogContext).pop(true),
                      child: Container(
                        constraints: const BoxConstraints(minHeight: 56),
                        decoration: BoxDecoration(
                          color: danger ? t.del : t.rev,
                          borderRadius: BorderRadius.circular(28),
                          border: !danger && t.isGlass
                              ? Border.all(color: t.raiseBorder)
                              : null,
                        ),
                        alignment: Alignment.center,
                        child: Text(
                          confirmLabel,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: danger ? dangerFg : t.revi,
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 6),
                    HpPress(
                      key: ValueKey(cancelKey),
                      pressedScale: 0.97,
                      semanticLabel: cancelLabel,
                      onTap: () => Navigator.of(dialogContext).pop(false),
                      child: Container(
                        constraints: const BoxConstraints(minHeight: 48),
                        alignment: Alignment.center,
                        child: Text(
                          cancelLabel,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: t.ink,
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
      );
    },
  );
}
