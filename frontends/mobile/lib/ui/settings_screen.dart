import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../core/version.dart';
import '../data/api_client.dart';
import '../data/backup.dart';
import '../data/device_feedback.dart';
import '../data/reminders.dart';
import 'account_screens.dart';
import 'activity.dart';
import 'collection_sheet.dart';
import 'habit_form_screen.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'import_sheet.dart';
import 'links.dart';
import 'login_screen.dart';

part 'settings_cards.dart';
part 'settings_sheets.dart';
part 'settings_ai.dart';
part 'settings_guest.dart';

/// Settings' groups: same names, order and contents as the web app
/// (`frontends/browser/src/lib/settings.ts`). Each opens its own page.
enum SettingsGroup {
  account('Account', HpIconName.user),
  appearance('Appearance', HpIconName.sparkle),
  notifications('Notifications', HpIconName.bell),
  privacy('Privacy & security', HpIconName.shield),
  data('Data & sync', HpIconName.refresh),
  ai('AI & MCP', HpIconName.ai),
  about('About', HpIconName.info);

  const SettingsGroup(this.title, this.icon);

  final String title;
  final HpIconName icon;
}

/// The version people see: "3.0.0", without the build number.
String get shownVersion => appVersion.split('+').first;

String _accountInitial(AppController app) {
  final source = app.displayName.trim().isNotEmpty
      ? app.displayName.trim()
      : app.email.trim();
  return source.isEmpty ? '?' : source.characters.first.toUpperCase();
}

/// Settings index in the 4-theme Habits Pen design (matching
/// `settings-{light,dark}.png` and Web Prompt 06).
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, this.onOpenHabits});

  /// Switches to the Tiles tab from Settings › Notifications › "Change times on Habits".
  final VoidCallback? onOpenHabits;

  void _openGroup(BuildContext context, SettingsGroup group) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) =>
            SettingsGroupScreen(group: group, onOpenHabits: onOpenHabits),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.stableOf(context);
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final cardRadius = BorderRadius.circular(24);

    return HpSurface(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: HpActiveListenableBuilder(
            listenable: Listenable.merge([app, app.sync, app.repository]),
            builder: (context, _) {
              final guest = app.isGuest;
              final pending = app.pendingGuestEmail;
              final hasName = !guest && app.displayName.trim().isNotEmpty;
              final shownName = guest
                  ? guestTitle
                  : hasName
                  ? app.displayName.trim()
                  : app.email;
              final subtitle = guest
                  ? pending != null
                        ? 'Waiting for you to confirm $pending'
                        : 'No account · this phone only'
                  : app.email;

              final profileRow = Row(
                children: [
                  Container(
                    width: 52,
                    height: 52,
                    decoration: BoxDecoration(
                      color: tokens.avatarBg,
                      shape: BoxShape.circle,
                    ),
                    alignment: Alignment.center,
                    child: guest
                        ? const HpIcon(
                            HpIconName.phone,
                            size: 22,
                            strokeWidth: 2.1,
                            color: Colors.white,
                          )
                        : Text(
                            _accountInitial(app),
                            style: HpType.display(
                              20,
                              weight: FontWeight.w600,
                              color: Colors.white,
                            ),
                          ),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          shownName,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: HpType.body(
                            18,
                            weight: FontWeight.w700,
                            color: tokens.ink,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          subtitle,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 8),
                  HpIcon(
                    HpIconName.cr,
                    size: 18,
                    strokeWidth: 2.1,
                    color: tokens.off,
                  ),
                ],
              );

              Widget profileFrame(Widget child) => HpFrost(
                borderRadius: cardRadius,
                sigma: tokens.surfaceBlurSigma,
                topHighlight: tokens.hairTopHighlight,
                child: Container(
                  padding: const EdgeInsets.all(18),
                  decoration: BoxDecoration(
                    color: tokens.card,
                    borderRadius: cardRadius,
                    border: Border.all(color: tokens.hairBorder, width: 1),
                  ),
                  child: child,
                ),
              );

              return ListView(
                padding: EdgeInsets.fromLTRB(
                  18,
                  hpTabTopPadding,
                  18,
                  120 + bottomPad,
                ),
                children: [
                  const HpTabHeader(
                    title: HpPageTitle('Settings.', fontSize: 40),
                  ),
                  // The title row leaves ~7 dp under the title: 18 dp in all.
                  const SizedBox(height: 11),

                  // Profile card (--card, radius 24, padding 18, 52 dp orange
                  // avatar). A guest's also holds Log in | Create account,
                  // below the part that opens Account.
                  if (guest)
                    profileFrame(
                      Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          HpPress(
                            key: const ValueKey('hp-settings-profile-card'),
                            pressedScale: 0.98,
                            semanticLabel: 'Account: $shownName, $subtitle',
                            onTap: () =>
                                _openGroup(context, SettingsGroup.account),
                            child: profileRow,
                          ),
                          const SizedBox(height: 16),
                          _GuestAccountButtons(pending: pending),
                        ],
                      ),
                    )
                  else
                    HpPress(
                      key: const ValueKey('hp-settings-profile-card'),
                      pressedScale: 0.98,
                      semanticLabel: 'Account: $shownName, $subtitle',
                      onTap: () => _openGroup(context, SettingsGroup.account),
                      child: profileFrame(profileRow),
                    ),

                  const SizedBox(height: HpSpace.l),

                  // 7-row grouped card with live values
                  HpFrost(
                    borderRadius: cardRadius,
                    sigma: tokens.surfaceBlurSigma,
                    topHighlight: tokens.hairTopHighlight,
                    child: Container(
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: cardRadius,
                        border: Border.all(color: tokens.hairBorder, width: 1),
                      ),
                      child: Column(
                        children: [
                          for (
                            var i = 0;
                            i < SettingsGroup.values.length;
                            i++
                          ) ...[
                            if (i > 0)
                              Divider(
                                height: 1,
                                indent: 18,
                                endIndent: 18,
                                color: tokens.line,
                              ),
                            _GroupRow(
                              group: SettingsGroup.values[i],
                              value: _value(app, SettingsGroup.values[i]),
                              warning:
                                  !guest &&
                                  SettingsGroup.values[i] ==
                                      SettingsGroup.data &&
                                  (app.sync.outdated || app.sync.offline),
                              onTap: () =>
                                  _openGroup(context, SettingsGroup.values[i]),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }

  static String _value(AppController app, SettingsGroup group) {
    if (app.isGuest) {
      return switch (group) {
        // Account, Appearance and Notifications show no value (the owner,
        // 12 Dec 2026): their details live on their own pages.
        SettingsGroup.account => '',
        SettingsGroup.appearance => '',
        SettingsGroup.notifications => '',
        SettingsGroup.privacy => app.lockEnabled ? 'Locked' : '',
        SettingsGroup.data => 'Backup file',
        SettingsGroup.ai => 'Needs account',
        SettingsGroup.about => shownVersion,
      };
    }
    return switch (group) {
      SettingsGroup.account => '',
      SettingsGroup.appearance => '',
      SettingsGroup.notifications => '',
      SettingsGroup.privacy => app.lockEnabled ? 'Locked' : '',
      SettingsGroup.data =>
        app.sync.outdated
            ? updateRequiredTitle
            : app.sync.syncing
            ? 'Syncing…'
            : app.sync.offline
            ? 'Offline'
            : app.repository.pendingChanges > 0
            ? '${app.repository.pendingChanges} pending'
            : 'Up to date',
      SettingsGroup.ai => 'Enabled',
      SettingsGroup.about => shownVersion,
    };
  }
}

class _GroupRow extends StatelessWidget {
  const _GroupRow({
    required this.group,
    required this.value,
    required this.warning,
    required this.onTap,
  });

  final SettingsGroup group;
  final String value;

  /// Something here needs attention (update or offline): highlighted in `--del`.
  final bool warning;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final stacked = MediaQuery.textScalerOf(context).scale(14) >= 20;
    final valueStyle = HpType.body(
      15,
      weight: warning ? FontWeight.w600 : FontWeight.w500,
      color: warning ? tokens.del : tokens.mute,
    );

    return HpPress(
      key: ValueKey('hp-settings-row-${group.name}'),
      pressedScale: 0.98,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 56),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
        child: Row(
          children: [
            if (stacked)
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      group.title,
                      style: HpType.body(
                        16,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                      ),
                    ),
                    if (value.isNotEmpty) ...[
                      const SizedBox(height: 2),
                      Text(
                        value,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: valueStyle,
                      ),
                    ],
                  ],
                ),
              )
            else
              Expanded(
                child: LayoutBuilder(
                  builder: (context, constraints) {
                    return Row(
                      children: [
                        ConstrainedBox(
                          constraints: BoxConstraints(
                            maxWidth: value.isEmpty
                                ? constraints.maxWidth
                                : math.max(0.0, constraints.maxWidth * 0.62),
                          ),
                          child: Text(
                            group.title,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.body(
                              16,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                            ),
                          ),
                        ),
                        if (value.isNotEmpty) ...[
                          const SizedBox(width: 12),
                          Expanded(
                            child: Text(
                              value,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              textAlign: TextAlign.end,
                              style: valueStyle,
                            ),
                          ),
                        ],
                      ],
                    );
                  },
                ),
              ),
            const SizedBox(width: 8),
            HpIcon(
              HpIconName.cr,
              size: 18,
              strokeWidth: 2.1,
              color: tokens.off,
            ),
          ],
        ),
      ),
    );
  }
}

/// One group's settings, pushed over the floating bar so the bar stays tucked away.
class SettingsGroupScreen extends StatefulWidget {
  const SettingsGroupScreen({
    super.key,
    required this.group,
    this.onOpenHabits,
  });

  final SettingsGroup group;
  final VoidCallback? onOpenHabits;

  @override
  State<SettingsGroupScreen> createState() => _SettingsGroupScreenState();
}

class _SettingsGroupScreenState extends State<SettingsGroupScreen> {
  final ValueNotifier<bool> _scrolled = ValueNotifier<bool>(false);

  @override
  void dispose() {
    _scrolled.dispose();
    super.dispose();
  }

  bool _onScroll(ScrollNotification notification) {
    if (notification.depth != 0) return false;
    final next = notification.metrics.pixels > 2.0;
    if (next != _scrolled.value) _scrolled.value = next;
    return false;
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;

    return HpBackdrop(
      child: HpSurface(
        background: Colors.transparent,
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: SafeArea(
            bottom: false,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                // Pinned header: stays visible while the settings content scrolls.
                Padding(
                  key: const ValueKey('hp-settings-pinned-header'),
                  padding: const EdgeInsets.fromLTRB(18, 12, 18, 14),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Align(
                        alignment: Alignment.centerLeft,
                        child: Tooltip(
                          message: 'Back',
                          child: HpPress(
                            key: const ValueKey('hp-settings-back'),
                            pressedScale: 0.94,
                            minTap: 48,
                            semanticLabel: 'Back to Settings',
                            onTap: () => Navigator.of(context).pop(),
                            child: Container(
                              constraints: const BoxConstraints(minHeight: 44),
                              padding: const EdgeInsets.only(right: 12),
                              child: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  HpIcon(
                                    HpIconName.cl,
                                    size: 18,
                                    strokeWidth: 2.1,
                                    color: tokens.mute,
                                  ),
                                  const SizedBox(width: 4),
                                  Text(
                                    'Settings',
                                    style: HpType.body(
                                      15,
                                      weight: FontWeight.w600,
                                      color: tokens.mute,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 8),
                      HpPageTitle('${widget.group.title}.', fontSize: 40),
                    ],
                  ),
                ),
                ValueListenableBuilder<bool>(
                  valueListenable: _scrolled,
                  builder: (context, scrolled, _) => AnimatedContainer(
                    duration: hpFadeDuration(
                      context,
                      const Duration(milliseconds: 160),
                    ),
                    height: 1,
                    color: scrolled ? tokens.line : Colors.transparent,
                  ),
                ),
                Expanded(
                  child: NotificationListener<ScrollNotification>(
                    onNotification: _onScroll,
                    child: ListView(
                      padding: EdgeInsets.fromLTRB(18, 8, 18, 40 + bottomPad),
                      children: _sections(context),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  List<Widget> _sections(BuildContext context) {
    final group = widget.group;
    final onOpenHabits = widget.onOpenHabits;
    if (AppScope.of(context).isGuest) {
      switch (group) {
        case SettingsGroup.account:
          return const [_GuestAccountBody()];
        case SettingsGroup.privacy:
          return const [_GuestPrivacyBody()];
        case SettingsGroup.data:
          return const [_GuestDataBody()];
        case SettingsGroup.ai:
          return const [_GuestAiBody()];
        case SettingsGroup.appearance ||
            SettingsGroup.notifications ||
            SettingsGroup.about:
          break;
      }
    }
    return switch (group) {
      SettingsGroup.account => [
        const _SettingsSection(
          label: 'Profile',
          description: 'Your display name and the email address linked to your Habits Pen account.',
          child: _AccountCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        const _SettingsSection(
          label: 'Password',
          description: 'Update your password at any time. Changing it signs out every other device.',
          child: _PasswordCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        const _SettingsSection(
          label: 'Session',
          description: 'End your session on this phone.',
          child: _SignOutButton(),
        ),
        const SizedBox(height: HpSpace.xl),
        const _SettingsSection(
          label: 'Danger zone',
          description: 'Permanently remove your account, habits, logs and notes from Habits Pen.',
          child: _DeleteCard(),
        ),
      ],
      SettingsGroup.appearance => [const _AppearanceBody()],
      SettingsGroup.notifications => [
        const _SettingsSection(
          label: 'Reminders',
          description: 'Routines and habit reminders ring on this phone on the days they’re due. Set the times on the Tiles screen.',
          child: _RemindersCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        _SettingsSection(
          label: 'What rings',
          description: 'Everything that can remind you.',
          child: _WhatRingsCard(
            onOpenHabits: () {
              Navigator.of(context).pop();
              onOpenHabits?.call();
            },
          ),
        ),
      ],
      SettingsGroup.privacy => [const _PrivacyBody()],
      SettingsGroup.data => [
        const _SettingsSection(
          label: 'Sync',
          description: 'How your changes stay up to date between this phone and the web.',
          child: _SyncCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        const _SettingsSection(
          label: 'Export & import',
          description: 'Save a complete copy of your habits, logs, and journal, or import from JSON, CSV, or Loop.',
          child: _SignedInExportImportCard(),
        ),
      ],
      SettingsGroup.ai => [const _AiMcpBody()],
      SettingsGroup.about => [const _AboutBody()],
    };
  }
}

class _SettingsSection extends StatelessWidget {
  const _SettingsSection({
    required this.label,
    this.description,
    required this.child,
  });

  final String label;
  final String? description;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          label,
          style: HpType.display(
            20,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.2,
          ),
        ),
        if (description != null && description!.isNotEmpty) ...[
          const SizedBox(height: 5),
          Text(
            description!,
            style: HpType.body(
              14,
              weight: FontWeight.w500,
              color: tokens.mute,
              height: 1.45,
            ),
          ),
        ],
        const SizedBox(height: 12),
        child,
      ],
    );
  }
}

class _InfoNote extends StatelessWidget {
  const _InfoNote({required this.icon, required this.child});

  final HpIconName icon;
  final Widget child;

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
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.only(top: 1),
              child: HpIcon(icon, size: 20, color: tokens.mute),
            ),
            const SizedBox(width: 12),
            Expanded(child: child),
          ],
        ),
      ),
    );
  }
}

class _SignedInExportImportCard extends StatefulWidget {
  const _SignedInExportImportCard();

  @override
  State<_SignedInExportImportCard> createState() =>
      _SignedInExportImportCardState();
}

class _SignedInExportImportCardState extends State<_SignedInExportImportCard> {
  bool _busy = false;

  Future<void> _save(Future<BackupSaveOutcome> Function() action) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      final outcome = await action();
      if (mounted && outcome == BackupSaveOutcome.saved) {
        showHpToast(context, 'File saved.');
      }
    } catch (_) {
      if (mounted) {
        showHpToast(context, 'Could not save the file.', isError: true);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final app = AppScope.read(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _OutlinePillButton(
          label: 'Export everything (JSON)',
          icon: HpIconName.download,
          enabled: !_busy,
          onTap: () => _save(app.saveBackup),
        ),
        const SizedBox(height: 10),
        _OutlinePillButton(
          label: 'Export habits log (CSV)',
          icon: HpIconName.download,
          enabled: !_busy,
          onTap: () => _save(app.saveHabitsCsv),
        ),
        const SizedBox(height: 10),
        _OutlinePillButton(
          label: 'Export journal (CSV)',
          icon: HpIconName.download,
          enabled: !_busy,
          onTap: () => _save(app.saveJournalCsv),
        ),
        const SizedBox(height: 10),
        _OutlinePillButton(
          label: 'Import data (JSON, CSV, Loop)',
          icon: HpIconName.history,
          enabled: !_busy,
          onTap: () => openImportSheet(context),
        ),
        const SizedBox(height: 12),
        const _InfoNote(icon: HpIconName.monitor, child: _ExportNoteText()),
      ],
    );
  }
}

class _ExportNoteText extends StatelessWidget {
  const _ExportNoteText();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Text.rich(
      TextSpan(
        text: 'You can also export or import from ',
        style: HpType.body(
          15,
          weight: FontWeight.w500,
          color: tokens.mute,
          height: 1.45,
        ),
        children: [
          TextSpan(
            text: 'web.habitspen.com',
            style: TextStyle(fontWeight: FontWeight.w700, color: tokens.ink),
          ),
          const TextSpan(text: ' in any browser under Settings › Data & sync.'),
        ],
      ),
    );
  }
}

class _OutlinePillButton extends StatelessWidget {
  const _OutlinePillButton({
    super.key,
    required this.label,
    required this.onTap,
    this.icon,
    this.danger = false,
    this.enabled = true,
  });

  final String label;
  final VoidCallback? onTap;
  final HpIconName? icon;
  final bool danger;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    final fg = danger ? tokens.del : tokens.ink;
    final border = danger ? tokens.del.withValues(alpha: 0.45) : tokens.line2;
    final radius = BorderRadius.circular(24);
    return Align(
      alignment: Alignment.centerLeft,
      child: HpPress(
        pressedScale: 0.96,
        semanticLabel: label,
        enabled: active,
        onTap: active ? onTap : null,
        child: Opacity(
          opacity: active ? 1.0 : 0.45,
          child: HpFrost(
            borderRadius: radius,
            sigma: tokens.surfaceBlurSigma,
            topHighlight: tokens.raiseTopHighlight,
            child: Container(
              constraints: const BoxConstraints(minHeight: 48),
              padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
              decoration: BoxDecoration(
                color: tokens.raise,
                borderRadius: radius,
                border: Border.all(color: border, width: 1.5),
              ),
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
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w700,
                        color: fg,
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
  }
}

class _TonalPillButton extends StatelessWidget {
  const _TonalPillButton({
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
    final radius = BorderRadius.circular(24);
    return Align(
      alignment: Alignment.centerLeft,
      child: HpPress(
        pressedScale: 0.96,
        semanticLabel: label,
        enabled: active,
        onTap: active ? onTap : null,
        child: HpFrost(
          borderRadius: radius,
          sigma: active ? tokens.surfaceBlurSigma : 0,
          topHighlight: active ? tokens.raiseTopHighlight : null,
          shadows: active ? tokens.raiseShadows : const [],
          child: Container(
            constraints: const BoxConstraints(minHeight: 48),
            padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
            decoration: BoxDecoration(
              color: active ? tokens.raise : tokens.line,
              borderRadius: radius,
              border: active
                  ? Border.all(color: tokens.raiseBorder, width: 1)
                  : null,
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Flexible(
                  child: Text(
                    label,
                    textAlign: TextAlign.center,
                    style: HpType.body(
                      15,
                      weight: FontWeight.w700,
                      color: active ? tokens.on2 : tokens.mute,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
