import 'package:flutter/material.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../data/api_client.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// Recent activity (backend/app/activity.py): the account's sign-ins, failed
/// sign-ins, password and email changes, sign-outs, exports and deletion
/// requests, kept 90 days. Read from the server when Settings opens (it isn't
/// kept on the phone).

/// The Habits Pen icon for each kind of event; an unknown kind gets a plain one.
HpIconName activityIcon(String kind) => switch (kind) {
  'sign_in' => HpIconName.signin,
  'sign_in_failed' => HpIconName.shieldAlert,
  'password_changed' || 'reset_requested' => HpIconName.key,
  'email_change_requested' || 'email_changed' => HpIconName.mail,
  'signed_out' ||
  'signed_out_others' ||
  'signed_out_everywhere' => HpIconName.signout,
  'export' => HpIconName.download,
  'deletion_requested' => HpIconName.trash,
  'mcp_connected' => HpIconName.ai,
  'mcp_key_created' => HpIconName.key,
  'mcp_permissions_changed' => HpIconName.settings,
  'mcp_revoked' => HpIconName.shieldAlert,
  'plan_changed' || 'purchase' => HpIconName.star,
  _ => HpIconName.history,
};

/// Shown in red: someone else may be trying to get in, or deletion was asked for.
bool activityAlarming(String kind) =>
    kind == 'sign_in_failed' || kind == 'deletion_requested';

/// "Nov 19, 14:05 · Pixel 7 · 203.0.113.9": when, and from where.
String activityLine(ActivityItem item, {DateTime? now}) => [
  dateTimeShort(item.at, now: now),
  if (item.device.isNotEmpty) item.device,
  if (item.ip.isNotEmpty) item.ip,
].join(' · ');

class ActivityRow extends StatelessWidget {
  const ActivityRow({super.key, required this.item, this.iconBackground});

  final ActivityItem item;
  final Color? iconBackground;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final alarming = activityAlarming(item.kind);
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: alarming ? tokens.corb : (iconBackground ?? tokens.raise),
              border: alarming ? null : Border.all(color: tokens.hairBorder),
            ),
            alignment: Alignment.center,
            child: HpIcon(
              activityIcon(item.kind),
              size: 19,
              strokeWidth: 2.0,
              color: alarming ? tokens.del : tokens.ink,
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Padding(
              padding: const EdgeInsets.only(top: 1),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text.rich(
                    TextSpan(
                      text: item.title,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        height: 1.35,
                      ),
                      children: [
                        if (item.current)
                          TextSpan(
                            text: ' · this device',
                            style: HpType.body(
                              15,
                              weight: FontWeight.w600,
                              color: tokens.acct,
                              height: 1.35,
                            ),
                          ),
                      ],
                    ),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                  ),
                  const SizedBox(height: 3),
                  Text(
                    activityLine(item),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.35,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The newest few events in Settings › Privacy & security, with a button to
/// open the full 90-day log in a bottom sheet.
class ActivityCard extends StatefulWidget {
  const ActivityCard({super.key, this.refresh});

  /// Notifies the card to reload immediately (e.g. after revoking a device).
  final Listenable? refresh;

  @override
  State<ActivityCard> createState() => _ActivityCardState();
}

class _ActivityCardState extends State<ActivityCard> {
  static const _shown = 5;

  List<ActivityItem>? _items;
  String? _error;
  bool _busy = false;
  bool _started = false;

  @override
  void initState() {
    super.initState();
    widget.refresh?.addListener(_onRefresh);
  }

  @override
  void didUpdateWidget(covariant ActivityCard old) {
    super.didUpdateWidget(old);
    if (old.refresh != widget.refresh) {
      old.refresh?.removeListener(_onRefresh);
      widget.refresh?.addListener(_onRefresh);
    }
  }

  @override
  void dispose() {
    widget.refresh?.removeListener(_onRefresh);
    super.dispose();
  }

  void _onRefresh() {
    if (mounted) _load();
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _load();
  }

  Future<void> _load() async {
    final api = AppScope.read(context).api;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final found = await api.activity(limit: _shown + 1);
      if (mounted) setState(() => _items = found.items);
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) AppScope.read(context).handleUnauthorized(error);
        return;
      }
      if (mounted) {
        setState(
          () => _error = error.offline
              ? 'Connect to the internet to see your recent activity.'
              : error.message,
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final items = _items;
    final radius = BorderRadius.circular(24);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: tokens.hairTopHighlight,
          child: Container(
            width: double.infinity,
            padding: const EdgeInsets.all(6),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: radius,
              border: Border.all(color: tokens.hairBorder, width: 1),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (_error != null)
                  Padding(
                    padding: const EdgeInsets.all(10),
                    child: Row(
                      children: [
                        HpIcon(HpIconName.offline, size: 20, color: tokens.del),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(
                            _error!,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w600,
                              color: tokens.del,
                              height: 1.4,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Flexible(
                          child: HpRaisedButton(
                            label: 'Try again',
                            minHeight: 40,
                            enabled: !_busy,
                            semanticLabel: 'Try again',
                            onTap: _busy ? null : _load,
                          ),
                        ),
                      ],
                    ),
                  )
                else if (items == null)
                  Padding(
                    padding: const EdgeInsets.all(10),
                    child: Column(
                      children: [
                        for (var i = 0; i < 3; i++) ...[
                          if (i > 0) const SizedBox(height: 12),
                          const _ActivityPlaceholderRow(),
                        ],
                      ],
                    ),
                  )
                else if (items.isEmpty)
                  Padding(
                    padding: const EdgeInsets.all(12),
                    child: Text(
                      'Nothing yet.',
                      style: HpType.body(
                        15,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                      ),
                    ),
                  )
                else
                  for (var i = 0; i < items.take(_shown).length; i++) ...[
                    if (i > 0)
                      Divider(
                        height: 1,
                        indent: 12,
                        endIndent: 12,
                        color: tokens.line,
                      ),
                    ActivityRow(item: items[i]),
                  ],
              ],
            ),
          ),
        ),
        if (items != null && items.length > _shown) ...[
          const SizedBox(height: 10),
          HpRaisedButton(
            label: 'Show all activity',
            minHeight: 48,
            padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
            semanticLabel: 'Show all activity',
            onTap: () => showActivitySheet(context),
          ),
        ],
      ],
    );
  }
}

class _ActivityPlaceholderRow extends StatelessWidget {
  const _ActivityPlaceholderRow();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Row(
      children: [
        Container(
          width: 40,
          height: 40,
          decoration: BoxDecoration(color: tokens.line, shape: BoxShape.circle),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                height: 14,
                width: 180,
                decoration: BoxDecoration(
                  color: tokens.line,
                  borderRadius: BorderRadius.circular(7),
                ),
              ),
              const SizedBox(height: 8),
              Container(
                height: 12,
                width: 130,
                decoration: BoxDecoration(
                  color: tokens.line,
                  borderRadius: BorderRadius.circular(6),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Opens the full 90-day Recent activity bottom sheet.
Future<void> showActivitySheet(BuildContext context) {
  return showHpBottomSheet<void>(
    context: context,
    tall: true,
    builder: (_) => const ActivitySheetBody(),
  );
}

/// Full-page alias kept for callers/tests that push Recent activity directly.
class ActivityScreen extends StatelessWidget {
  const ActivityScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return HpBackdrop(
      child: HpSurface(
        background: Colors.transparent,
        child: const Scaffold(
          backgroundColor: Colors.transparent,
          body: SafeArea(child: ActivitySheetBody(standalone: true)),
        ),
      ),
    );
  }
}

/// All recent activity (90 days), newest first, 50 items per page.
class ActivitySheetBody extends StatefulWidget {
  const ActivitySheetBody({super.key, this.standalone = false});

  final bool standalone;

  @override
  State<ActivitySheetBody> createState() => _ActivitySheetBodyState();
}

class _ActivitySheetBodyState extends State<ActivitySheetBody> {
  static const _page = 50;

  final _items = <ActivityItem>[];
  bool _more = true;
  bool _busy = false;
  String? _error;
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _next();
  }

  Future<void> _next() async {
    final api = AppScope.read(context).api;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final found = await api.activity(offset: _items.length, limit: _page);
      if (mounted) {
        setState(() {
          _items.addAll(found.items);
          _more = found.more;
        });
      }
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) AppScope.read(context).handleUnauthorized(error);
        return;
      }
      if (mounted) {
        setState(
          () => _error = error.offline
              ? 'Connect to the internet to see your recent activity.'
              : error.message,
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 14, 16, 10),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  'Recent activity',
                  style: HpType.display(
                    26,
                    weight: FontWeight.w600,
                    color: tokens.ink,
                    letterSpacing: -0.6,
                  ),
                ),
              ),
              HpCircleButton(
                icon: HpIconName.close,
                size: 40,
                iconSize: 18,
                raised: false,
                semanticLabel: 'Close',
                onTap: () => Navigator.of(context).pop(),
              ),
            ],
          ),
        ),
        Expanded(
          child: ListView(
            padding: EdgeInsets.fromLTRB(12, 0, 12, 24 + bottomPad),
            children: [
              for (var i = 0; i < _items.length; i++) ...[
                if (i > 0)
                  Divider(
                    height: 1,
                    indent: 10,
                    endIndent: 10,
                    color: tokens.line,
                  ),
                ActivityRow(item: _items[i], iconBackground: tokens.card),
              ],
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.all(12),
                  child: Row(
                    children: [
                      HpIcon(HpIconName.offline, size: 20, color: tokens.del),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          _error!,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: tokens.del,
                          ),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Flexible(
                        child: HpRaisedButton(
                          label: 'Try again',
                          minHeight: 40,
                          enabled: !_busy,
                          semanticLabel: 'Try again',
                          onTap: _busy ? null : _next,
                        ),
                      ),
                    ],
                  ),
                )
              else if (_busy && _items.isEmpty)
                Padding(
                  padding: const EdgeInsets.all(12),
                  child: Column(
                    children: [
                      for (var i = 0; i < 4; i++) ...[
                        if (i > 0) const SizedBox(height: 14),
                        const _ActivityPlaceholderRow(),
                      ],
                    ],
                  ),
                )
              else if (!_busy && _items.isEmpty)
                Padding(
                  padding: const EdgeInsets.all(16),
                  child: Text(
                    'Nothing yet.',
                    style: HpType.body(
                      15,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                    ),
                  ),
                )
              else if (_more)
                Padding(
                  padding: const EdgeInsets.only(top: 6),
                  child: HpPress(
                    pressedScale: 0.97,
                    semanticLabel: 'Show older',
                    enabled: !_busy,
                    onTap: _busy ? null : _next,
                    child: Container(
                      height: 48,
                      alignment: Alignment.center,
                      child: Text(
                        _busy ? 'Loading…' : 'Show older',
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: tokens.mute,
                        ),
                      ),
                    ),
                  ),
                ),
              const SizedBox(height: 10),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 8),
                child: HpPress(
                  pressedScale: 0.97,
                  semanticLabel: 'Done',
                  onTap: () => Navigator.of(context).pop(),
                  child: Container(
                    height: 56,
                    decoration: BoxDecoration(
                      color: tokens.rev,
                      borderRadius: BorderRadius.circular(28),
                      border: tokens.isGlass
                          ? Border.all(color: tokens.raiseBorder)
                          : null,
                    ),
                    alignment: Alignment.center,
                    child: Text(
                      'Done',
                      style: HpType.body(
                        16,
                        weight: FontWeight.w700,
                        color: tokens.revi,
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
