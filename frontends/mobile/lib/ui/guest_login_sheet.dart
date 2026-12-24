import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/api_client.dart';
import '../data/guest_merge.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// A guest has logged in to an account it didn't create on this phone (the
/// owner's choice, 15 December 2026): a bottom card asks what happens to the
/// phone's data. *Add them to my account* checks that it all fits, then
/// moves it in; *Use only my account's data* removes it (after offering a
/// backup file); *Cancel* ends the new session and leaves the phone as it
/// was. Returns once the card is closed: either the app is signed in (and
/// this screen closes with the others), or the guest is unchanged.
Future<void> askGuestLoginChoice(
  BuildContext context,
  GuestLoginChoice choice,
) async {
  final app = AppScope.read(context);
  await showDialog<void>(
    context: context,
    barrierDismissible: true,
    barrierColor: context.hp.scrim,
    builder: (_) => _GuestLoginChoiceCard(choice: choice),
  );
  if (app.isGuest) await app.cancelGuestLogin(choice);
}

class _GuestLoginChoiceCard extends StatefulWidget {
  const _GuestLoginChoiceCard({required this.choice});

  final GuestLoginChoice choice;

  @override
  State<_GuestLoginChoiceCard> createState() => _GuestLoginChoiceCardState();
}

class _GuestLoginChoiceCardState extends State<_GuestLoginChoiceCard> {
  /// The second step: confirming that the phone's data is removed.
  bool _replacing = false;
  bool _busy = false;

  /// Why adding didn't happen (it doesn't fit, or the account couldn't be
  /// reached), shown under the text.
  String? _problem;

  Future<void> _finish({required bool add}) async {
    if (_busy) return;
    final app = AppScope.read(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      // On success the app signs in and closes this card with the screen.
      await app.finishGuestLogin(widget.choice, addPhoneData: add);
    } on GuestDataDoesNotFit catch (refused) {
      if (mounted) setState(() => _problem = refused.message);
    } on ApiException catch (error) {
      if (mounted) setState(() => _problem = error.message);
    } catch (error) {
      debugPrint('Guest log-in failed: $error');
      if (mounted) {
        setState(
          () => _problem =
              "Couldn't reach your account. Check your connection and try "
              'again.',
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _saveBackup() async {
    if (_busy) return;
    final app = AppScope.read(context);
    setState(() => _busy = true);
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

  @override
  Widget build(BuildContext context) {
    final t = context.hp;
    final phone = widget.choice.phone.summary;
    final email = widget.choice.email;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final radius = BorderRadius.circular(28);
    final problem = _problem;
    final title = _replacing
        ? "Remove this phone's data?"
        : "Bring this phone's data?";
    final body = _replacing
        ? 'Everything on this phone ($phone) is deleted, and the data in '
              '$email downloads instead. Save a backup file first if you may '
              'want it.'
        : 'This phone has $phone. Add them to $email, or use only what is '
              'already in that account.';

    return PopScope(
      canPop: !_busy,
      child: Align(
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
                      key: const ValueKey('hp-guest-choice-title'),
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
                    if (problem != null) ...[
                      const SizedBox(height: 12),
                      Semantics(
                        liveRegion: true,
                        child: Text(
                          problem,
                          key: const ValueKey('hp-guest-choice-problem'),
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: t.del,
                            height: 1.4,
                          ),
                        ),
                      ),
                    ],
                    const SizedBox(height: 18),
                    if (_replacing) ...[
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-backup'),
                        label: 'Save a backup file',
                        icon: HpIconName.download,
                        style: _CardButtonStyle.outline,
                        enabled: !_busy,
                        onTap: _saveBackup,
                      ),
                      const SizedBox(height: 10),
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-replace-confirm'),
                        label: _busy ? 'Logging in…' : 'Remove and log in',
                        style: _CardButtonStyle.danger,
                        enabled: !_busy,
                        onTap: () => _finish(add: false),
                      ),
                      const SizedBox(height: 6),
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-back'),
                        label: 'Back',
                        style: _CardButtonStyle.plain,
                        enabled: !_busy,
                        onTap: () => setState(() {
                          _replacing = false;
                          _problem = null;
                        }),
                      ),
                    ] else ...[
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-add'),
                        label: _busy
                            ? 'Checking your account…'
                            : 'Add them to my account',
                        style: _CardButtonStyle.main,
                        enabled: !_busy,
                        onTap: () => _finish(add: true),
                      ),
                      const SizedBox(height: 10),
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-replace'),
                        label: "Use only my account's data",
                        style: _CardButtonStyle.outline,
                        enabled: !_busy,
                        onTap: () => setState(() {
                          _replacing = true;
                          _problem = null;
                        }),
                      ),
                      const SizedBox(height: 6),
                      _CardButton(
                        key: const ValueKey('hp-guest-choice-cancel'),
                        label: 'Cancel',
                        style: _CardButtonStyle.plain,
                        enabled: !_busy,
                        onTap: () => Navigator.of(context).pop(),
                      ),
                    ],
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

enum _CardButtonStyle { main, outline, danger, plain }

class _CardButton extends StatelessWidget {
  const _CardButton({
    super.key,
    required this.label,
    required this.style,
    required this.onTap,
    this.icon,
    this.enabled = true,
  });

  final String label;
  final _CardButtonStyle style;
  final VoidCallback onTap;
  final HpIconName? icon;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final t = context.hp;
    final dangerFg = t.isDark ? const Color(0xFF0A0A0A) : Colors.white;
    final (Color? bg, Color fg, BoxBorder? border) = switch (style) {
      _CardButtonStyle.main => (
        t.rev,
        t.revi,
        t.isGlass ? Border.all(color: t.raiseBorder) : null,
      ),
      _CardButtonStyle.danger => (t.del, dangerFg, null),
      _CardButtonStyle.outline => (
        t.raise,
        t.ink,
        Border.all(color: t.line2, width: 1.5),
      ),
      _CardButtonStyle.plain => (null, t.ink, null),
    };
    final plain = style == _CardButtonStyle.plain;
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      enabled: enabled,
      onTap: onTap,
      child: Container(
        constraints: BoxConstraints(minHeight: plain ? 48 : 56),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 10),
        decoration: plain
            ? null
            : BoxDecoration(
                color: bg,
                borderRadius: BorderRadius.circular(28),
                border: border,
              ),
        alignment: Alignment.center,
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (icon != null) ...[
              HpIcon(icon!, size: 18, color: fg),
              const SizedBox(width: 8),
            ],
            Flexible(
              child: Text(
                label,
                textAlign: TextAlign.center,
                style: HpType.body(16, weight: FontWeight.w700, color: fg),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
