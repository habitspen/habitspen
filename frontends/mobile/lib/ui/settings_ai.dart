part of 'settings_screen.dart';

// Settings › AI & MCP: hosted Server URL, quick setup guides, connected OAuth
// apps & Personal Access Keys, live per-connection permissions, and key
// creation / revocation.

class _McpGuide {
  const _McpGuide({
    required this.id,
    required this.label,
    required this.summary,
    required this.steps,
  });

  final String id;
  final String label;
  final String summary;
  final List<String> steps;
}

const _mcpGuides = <_McpGuide>[
  _McpGuide(
    id: 'claude',
    label: 'Claude',
    summary: 'One-click OAuth sign-in in Claude Desktop or claude.ai.',
    steps: [
      'Open Claude Settings › Connectors (or Integrations) and choose Add custom connector.',
      'Paste the Server URL above (https://web.habitspen.com/mcp).',
      'Click Connect and choose Log in with Habits Pen to approve permissions.',
    ],
  ),
  _McpGuide(
    id: 'chatgpt',
    label: 'ChatGPT',
    summary: 'Connect via ChatGPT MCP / Developer mode with OAuth.',
    steps: [
      'Open ChatGPT Settings › Connectors and add a new MCP server.',
      'Enter https://web.habitspen.com/mcp as the server URL.',
      'Sign in with your Habits Pen account when prompted, or pass a Personal Access Key as a Bearer token.',
    ],
  ),
  _McpGuide(
    id: 'cursor',
    label: 'Cursor',
    summary:
        'Add Habits Pen to Cursor MCP settings using OAuth or an Access key.',
    steps: [
      'Open Cursor Settings › Tools & MCP and add a new remote HTTP server.',
      'Set the server URL to https://web.habitspen.com/mcp.',
      'Complete Log in with Habits Pen OAuth, or set Authorization: Bearer <your key>.',
    ],
  ),
  _McpGuide(
    id: 'antigravity',
    label: 'Antigravity',
    summary: 'Connect Antigravity to your Habits Pen remote MCP server.',
    steps: [
      'Open Antigravity MCP configuration and add a Streamable HTTP server named habitspen.',
      'Point it to https://web.habitspen.com/mcp.',
      'Approve access with Log in with Habits Pen OAuth, or paste a Personal Access Key header.',
    ],
  ),
  _McpGuide(
    id: 'other',
    label: 'Other MCP apps',
    summary: 'Works with any Streamable HTTP MCP client.',
    steps: [
      'Use https://web.habitspen.com/mcp as the Streamable HTTP endpoint.',
      'If your app supports OAuth 2.1 + PKCE, sign in directly with Habits Pen.',
      'Otherwise create a Personal Access Key below and send it as Authorization: Bearer hp_pat_...',
    ],
  ),
];

class _McpPermMeta {
  const _McpPermMeta({
    required this.key,
    required this.label,
    required this.getValue,
    required this.setValue,
    this.caption,
  });

  final String key;
  final String label;
  final String? caption;
  final bool Function(McpPermissions p) getValue;
  final McpPermissions Function(McpPermissions p, bool v) setValue;
}

final _mcpPermMetas = <_McpPermMeta>[
  _McpPermMeta(
    key: 'can_log_habits',
    label: 'Check / log habits',
    getValue: (p) => p.canLogHabits,
    setValue: (p, v) => p.copyWith(canLogHabits: v),
  ),
  _McpPermMeta(
    key: 'can_write_habits',
    label: 'Create / edit habits & routines',
    caption: 'Up to 32 habits and 8 routines per batch',
    getValue: (p) => p.canWriteHabits,
    setValue: (p, v) => p.copyWith(canWriteHabits: v),
  ),
  _McpPermMeta(
    key: 'can_read_journal',
    label: 'Read journal entries',
    caption: 'Off by default',
    getValue: (p) => p.canReadJournal,
    setValue: (p, v) => p.copyWith(canReadJournal: v),
  ),
  _McpPermMeta(
    key: 'can_write_journal',
    label: 'Write journal entries',
    caption: 'Add new entries only · up to 3 per batch',
    getValue: (p) => p.canWriteJournal,
    setValue: (p, v) => p.copyWith(canWriteJournal: v),
  ),
  _McpPermMeta(
    key: 'can_archive_habits',
    label: 'Archive habits',
    caption: 'Off by default',
    getValue: (p) => p.canArchiveHabits,
    setValue: (p, v) => p.copyWith(canArchiveHabits: v),
  ),
];

class _AiMcpBody extends StatefulWidget {
  const _AiMcpBody();

  @override
  State<_AiMcpBody> createState() => _AiMcpBodyState();
}

class _AiMcpBodyState extends State<_AiMcpBody> {
  String _guideId = 'claude';
  String _serverUrl = 'https://web.habitspen.com/mcp';
  int _maxConnections = 20;
  List<McpConnection>? _connections;
  String? _error;
  bool _loading = false;
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _load();
  }

  Future<void> _load() async {
    final app = AppScope.read(context);
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final result = await app.api.mcpConnections();
      if (!mounted) return;
      setState(() {
        _serverUrl = result.serverUrl;
        _maxConnections = result.maxConnections;
        _connections = result.connections;
      });
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) app.handleUnauthorized(error);
        return;
      }
      if (mounted) {
        setState(
          () => _error = error.offline
              ? 'Connect to the internet to manage AI & MCP connections.'
              : error.message,
        );
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _copy(String text, String toastMessage) async {
    await Clipboard.setData(ClipboardData(text: text));
    if (mounted) showHpToast(context, toastMessage);
  }

  Future<void> _togglePermission(
    McpConnection conn,
    _McpPermMeta perm,
    bool nextValue,
  ) async {
    final list = _connections;
    if (list == null) return;
    final idx = list.indexWhere((c) => c.id == conn.id);
    if (idx < 0) return;

    final previous = list[idx];
    final updated = previous.copyWith(
      permissions: perm.setValue(previous.permissions, nextValue),
    );
    setState(() {
      _connections = [
        for (var i = 0; i < list.length; i++) i == idx ? updated : list[i],
      ];
    });

    final app = AppScope.read(context);
    try {
      final saved = await app.api.updateMcpConnection(conn.id, {
        perm.key: nextValue,
      });
      if (!mounted) return;
      setState(() {
        final cur = _connections;
        if (cur == null) return;
        _connections = [for (final c in cur) c.id == saved.id ? saved : c];
      });
      showHpToast(context, 'Permissions updated');
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) app.handleUnauthorized(error);
        return;
      }
      if (!mounted) return;
      setState(() {
        final cur = _connections;
        if (cur == null) return;
        _connections = [
          for (final c in cur) c.id == previous.id ? previous : c,
        ];
      });
      showHpToast(context, error.message);
    }
  }

  Future<void> _openCreateKey() async {
    final created = await showHpBottomSheet<McpConnection>(
      context: context,
      tall: true,
      builder: (_) => const _NewAccessKeySheet(),
    );
    if (created == null || !mounted) return;
    setState(() {
      _connections = [created, ...?_connections];
    });
  }

  Future<void> _confirmRevoke(McpConnection conn) async {
    final tokens = context.hp;
    final confirmed = await showDialog<bool>(
      context: context,
      barrierDismissible: true,
      barrierColor: tokens.scrim,
      builder: (_) => _RevokeConfirmDialog(name: conn.name),
    );
    if (confirmed != true || !mounted) return;
    final app = AppScope.read(context);
    try {
      await app.api.revokeMcpConnection(conn.id);
      if (!mounted) return;
      setState(() {
        _connections = _connections
            ?.where((c) => c.id != conn.id)
            .toList(growable: false);
      });
      showHpToast(context, '${conn.name} revoked');
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) app.handleUnauthorized(error);
        return;
      }
      if (mounted) showHpToast(context, error.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final guide = _mcpGuides.firstWhere(
      (g) => g.id == _guideId,
      orElse: () => _mcpGuides.first,
    );
    final connections = _connections;
    final cardRadius = BorderRadius.circular(24);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _SettingsSection(
                  label: 'Server URL',
                  description:
                      'Connect any compatible AI assistant to your Habits Pen account over hosted Streamable HTTP.',
                  child: HpFrost(
                    borderRadius: cardRadius,
                    sigma: tokens.surfaceBlurSigma,
                    topHighlight: tokens.hairTopHighlight,
                    child: Container(
                      padding: const EdgeInsets.all(16),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: cardRadius,
                        border: Border.all(color: tokens.hairBorder, width: 1),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          SelectableText(
                            _serverUrl,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                            ),
                          ),
                          const SizedBox(height: 12),
                          _OutlinePillButton(
                            label: 'Copy URL',
                            icon: HpIconName.copy,
                            onTap: () =>
                                _copy(_serverUrl, 'Server URL copied'),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 26),
                _SettingsSection(
                  label: 'Quick setup',
                  description:
                      'Sign in with one-click OAuth where supported, or paste a Personal Access Key.',
                  child: HpFrost(
                    borderRadius: cardRadius,
                    sigma: tokens.surfaceBlurSigma,
                    topHighlight: tokens.hairTopHighlight,
                    child: Container(
                      padding: const EdgeInsets.all(16),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: cardRadius,
                        border: Border.all(color: tokens.hairBorder, width: 1),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Wrap(
                            spacing: 8,
                            runSpacing: 8,
                            children: [
                              for (final item in _mcpGuides)
                                HpPress(
                                  pressedScale: 0.96,
                                  semanticLabel: item.label,
                                  onTap: () =>
                                      setState(() => _guideId = item.id),
                                  child: Container(
                                    constraints: const BoxConstraints(
                                      minHeight: 40,
                                    ),
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 14,
                                      vertical: 8,
                                    ),
                                    decoration: BoxDecoration(
                                      color: item.id == _guideId
                                          ? tokens.rev
                                          : tokens.raise,
                                      borderRadius: BorderRadius.circular(20),
                                      border: Border.all(
                                        color: item.id == _guideId
                                            ? (tokens.isGlass
                                                  ? tokens.raiseBorder
                                                  : Colors.transparent)
                                            : tokens.hairBorder,
                                      ),
                                    ),
                                    child: Text(
                                      item.label,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w700,
                                        color: item.id == _guideId
                                            ? tokens.revi
                                            : tokens.mute,
                                      ),
                                    ),
                                  ),
                                ),
                            ],
                          ),
                          const SizedBox(height: 14),
                          Text(
                            guide.summary,
                            style: HpType.body(
                              15,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                            ),
                          ),
                          const SizedBox(height: 8),
                          for (var i = 0; i < guide.steps.length; i++) ...[
                            if (i > 0) const SizedBox(height: 6),
                            Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  '${i + 1}. ',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: tokens.mute,
                                  ),
                                ),
                                Expanded(
                                  child: Text(
                                    guide.steps[i],
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w500,
                                      color: tokens.mute,
                                      height: 1.45,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                ),
        const SizedBox(height: 26),
        _SettingsSection(
          label: 'Connected apps & keys',
          description:
              'Manage OAuth apps and personal access keys. Permission changes take effect on the next tool call. Permanent deletion is never allowed.',
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Wrap(
                spacing: 12,
                runSpacing: 10,
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(
                    '${connections?.length ?? 0} of $_maxConnections active',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w600,
                      color: tokens.mute,
                    ),
                  ),
                  HpPress(
                    pressedScale: 0.96,
                    semanticLabel: 'New access key',
                    enabled:
                        connections == null ||
                        connections.length < _maxConnections,
                    onTap: connections != null &&
                            connections.length >= _maxConnections
                        ? null
                        : _openCreateKey,
                    child: Opacity(
                      opacity:
                          connections != null &&
                              connections.length >= _maxConnections
                          ? 0.45
                          : 1.0,
                      child: Container(
                        constraints: const BoxConstraints(minHeight: 48),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 18,
                          vertical: 10,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.rev,
                          borderRadius: BorderRadius.circular(24),
                          border: tokens.isGlass
                              ? Border.all(color: tokens.raiseBorder)
                              : null,
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            HpIcon(
                              HpIconName.plus,
                              size: 18,
                              color: tokens.revi,
                            ),
                            const SizedBox(width: 8),
                            Flexible(
                              child: Text(
                                'New access key',
                                style: HpType.body(
                                  15,
                                  weight: FontWeight.w700,
                                  color: tokens.revi,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              if (_error != null)
                HpFrost(
                  borderRadius: cardRadius,
                  sigma: tokens.surfaceBlurSigma,
                  topHighlight: tokens.hairTopHighlight,
                  child: Container(
                    padding: const EdgeInsets.all(16),
                    decoration: BoxDecoration(
                      color: tokens.card,
                      borderRadius: cardRadius,
                      border: Border.all(color: tokens.hairBorder, width: 1),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Text(
                          _error!,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: tokens.del,
                            height: 1.4,
                          ),
                        ),
                        const SizedBox(height: 10),
                        _OutlinePillButton(
                          label: 'Try again',
                          enabled: !_loading,
                          onTap: _loading ? null : _load,
                        ),
                      ],
                    ),
                  ),
                )
              else if (connections == null)
                Container(
                  height: 140,
                  decoration: BoxDecoration(
                    color: tokens.card,
                    borderRadius: cardRadius,
                    border: Border.all(color: tokens.hairBorder, width: 1),
                  ),
                )
              else if (connections.isEmpty)
                _InfoNote(
                  icon: HpIconName.ai,
                  child: Text(
                    'No AI apps or access keys connected yet. Connect with OAuth from your AI app or create a Personal Access Key.',
                    style: HpType.body(
                      15,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.45,
                    ),
                  ),
                )
              else
                for (var i = 0; i < connections.length; i++) ...[
                  if (i > 0) const SizedBox(height: 12),
                  _ConnectionCard(
                    connection: connections[i],
                    onTogglePermission: (perm, val) =>
                        _togglePermission(connections[i], perm, val),
                    onRevoke: () => _confirmRevoke(connections[i]),
                  ),
                ],
            ],
          ),
        ),
      ],
    );
  }
}

class _ConnectionCard extends StatelessWidget {
  const _ConnectionCard({
    required this.connection,
    required this.onTogglePermission,
    required this.onRevoke,
  });

  final McpConnection connection;
  final void Function(_McpPermMeta perm, bool value) onTogglePermission;
  final VoidCallback onRevoke;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final lastUsed = connection.lastUsedAt != null
        ? 'Last used ${timeAgo(connection.lastUsedAt!)}'
        : 'Never used';
    final cardRadius = BorderRadius.circular(24);

    return HpFrost(
      borderRadius: cardRadius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: cardRadius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Wrap(
              spacing: 8,
              runSpacing: 6,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text(
                  connection.name,
                  style: HpType.body(
                    16,
                    weight: FontWeight.w700,
                    color: tokens.ink,
                  ),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 4,
                  ),
                  decoration: BoxDecoration(
                    color: tokens.raise,
                    borderRadius: BorderRadius.circular(13),
                    border: Border.all(color: tokens.hairBorder),
                  ),
                  child: Text(
                    connection.kind == 'oauth' ? 'OAuth app' : 'Access key',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w600,
                      color: tokens.mute,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Text(
              '${connection.tokenPrefix}… · Created ${dateTimeShort(connection.createdAt)} · $lastUsed',
              style: HpType.body(
                14,
                weight: FontWeight.w500,
                color: tokens.mute,
                height: 1.4,
              ),
            ),
            const SizedBox(height: 12),
            _OutlinePillButton(label: 'Revoke', danger: true, onTap: onRevoke),
            const SizedBox(height: 14),
            Divider(height: 1, color: tokens.line),
            const SizedBox(height: 12),
            _PermissionsList(
              permissions: connection.permissions,
              enabled: true,
              onChanged: onTogglePermission,
            ),
          ],
        ),
      ),
    );
  }
}

class _PermissionsList extends StatelessWidget {
  const _PermissionsList({
    required this.permissions,
    required this.enabled,
    required this.onChanged,
  });

  final McpPermissions permissions;
  final bool enabled;
  final void Function(_McpPermMeta perm, bool value) onChanged;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                'Read habits, routines & stats',
                style: HpType.body(
                  15,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                ),
              ),
            ),
            const SizedBox(width: 10),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
              decoration: BoxDecoration(
                color: tokens.raise,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: tokens.hairBorder),
              ),
              child: Text(
                'Always on',
                style: HpType.body(
                  14,
                  weight: FontWeight.w700,
                  color: tokens.acct,
                ),
              ),
            ),
          ],
        ),
        for (final perm in _mcpPermMetas) ...[
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      perm.label,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                      ),
                    ),
                    if (perm.caption != null) ...[
                      const SizedBox(height: 2),
                      Text(
                        perm.caption!,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.35,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(width: 12),
              HpSwitch(
                value: perm.getValue(permissions),
                enabled: enabled,
                semanticLabel: perm.label,
                onChanged: enabled ? (v) => onChanged(perm, v) : null,
              ),
            ],
          ),
        ],
        const SizedBox(height: 12),
        Text(
          'Permanent deletion is never allowed.',
          style: HpType.body(14, weight: FontWeight.w600, color: tokens.mute),
        ),
      ],
    );
  }
}

class _NewAccessKeySheet extends StatefulWidget {
  const _NewAccessKeySheet();

  @override
  State<_NewAccessKeySheet> createState() => _NewAccessKeySheetState();
}

class _NewAccessKeySheetState extends State<_NewAccessKeySheet> {
  final _nameController = TextEditingController();
  McpPermissions _permissions = const McpPermissions();
  bool _saving = false;
  String? _error;
  McpKeyCreateResult? _created;

  @override
  void dispose() {
    _nameController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final name = _nameController.text.trim();
    if (name.isEmpty || _saving) return;
    final app = AppScope.read(context);
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final result = await app.api.createMcpKey(
        name: name,
        permissions: _permissions,
      );
      if (!mounted) return;
      setState(() {
        _created = result;
      });
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) {
          Navigator.of(context).pop();
          app.handleUnauthorized(error);
        }
        return;
      }
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final created = _created;

    return PopScope(
      canPop: !_saving,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 14, 16, 10),
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    created != null ? 'Save your access key' : 'New access key',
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
                  enabled: !_saving,
                  semanticLabel: 'Close',
                  onTap: _saving
                      ? null
                      : () => Navigator.of(context).pop(created?.connection),
                ),
              ],
            ),
          ),
          Expanded(
            child: ListView(
              padding: EdgeInsets.fromLTRB(20, 6, 20, 24 + bottomPad),
              children: [
                if (created != null) ...[
                  Text(
                    'Key created for ${created.connection.name}. Save this key now — you won’t be able to see it again.',
                    style: HpType.body(
                      15,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.45,
                    ),
                  ),
                  const SizedBox(height: 14),
                  Container(
                    padding: const EdgeInsets.all(16),
                    decoration: BoxDecoration(
                      color: tokens.card,
                      borderRadius: BorderRadius.circular(18),
                      border: Border.all(color: tokens.hairBorder),
                    ),
                    child: SelectableText(
                      created.secret,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                      ),
                    ),
                  ),
                  const SizedBox(height: 14),
                  _OutlinePillButton(
                    label: 'Copy key',
                    icon: HpIconName.copy,
                    onTap: () async {
                      await Clipboard.setData(
                        ClipboardData(text: created.secret),
                      );
                      if (context.mounted) {
                        showHpToast(context, 'Access key copied');
                      }
                    },
                  ),
                  const SizedBox(height: 14),
                  HpMainButton(
                    label: 'Done',
                    onPressed: () =>
                        Navigator.of(context).pop(created.connection),
                  ),
                ] else ...[
                  TextField(
                    controller: _nameController,
                    maxLength: 60,
                    onChanged: (_) => setState(() {}),
                    style: HpType.body(
                      16,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                    ),
                    decoration: InputDecoration(
                      labelText: 'Key name',
                      labelStyle: HpType.body(
                        14,
                        weight: FontWeight.w600,
                        color: tokens.mute,
                      ),
                      hintText: 'e.g. Claude Desktop',
                      hintStyle: HpType.body(
                        16,
                        weight: FontWeight.w500,
                        color: tokens.placeholder,
                      ),
                      filled: true,
                      fillColor: tokens.card,
                      border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(18),
                        borderSide: BorderSide(color: tokens.hairBorder),
                      ),
                      enabledBorder: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(18),
                        borderSide: BorderSide(color: tokens.hairBorder),
                      ),
                      focusedBorder: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(18),
                        borderSide: BorderSide(color: tokens.acc, width: 2),
                      ),
                    ),
                  ),
                  const SizedBox(height: 12),
                  Container(
                    padding: const EdgeInsets.all(16),
                    decoration: BoxDecoration(
                      color: tokens.card,
                      borderRadius: BorderRadius.circular(24),
                      border: Border.all(color: tokens.hairBorder),
                    ),
                    child: _PermissionsList(
                      permissions: _permissions,
                      enabled: true,
                      onChanged: (perm, val) {
                        setState(() {
                          _permissions = perm.setValue(_permissions, val);
                        });
                      },
                    ),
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
                  const SizedBox(height: 16),
                  HpMainButton(
                    label: _saving ? 'Creating…' : 'Create key',
                    busy: _saving,
                    onPressed: _nameController.text.trim().isEmpty || _saving
                        ? null
                        : _submit,
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _RevokeConfirmDialog extends StatelessWidget {
  const _RevokeConfirmDialog({required this.name});

  final String name;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final radius = BorderRadius.circular(28);
    final dangerFg = tokens.isDark ? const Color(0xFF0A0A0A) : Colors.white;

    return Align(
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
                    'Revoke $name?',
                    style: HpType.display(
                      22,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.4,
                    ),
                  ),
                  const SizedBox(height: 10),
                  Text(
                    'This app or key will lose access to your Habits Pen account immediately.',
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
                    semanticLabel: 'Revoke access',
                    onTap: () => Navigator.of(context).pop(true),
                    child: Container(
                      height: 56,
                      decoration: BoxDecoration(
                        color: tokens.del,
                        borderRadius: BorderRadius.circular(28),
                      ),
                      alignment: Alignment.center,
                      child: Text(
                        'Revoke access',
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: dangerFg,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  HpPress(
                    pressedScale: 0.97,
                    semanticLabel: 'Cancel',
                    onTap: () => Navigator.of(context).pop(false),
                    child: Container(
                      height: 48,
                      alignment: Alignment.center,
                      child: Text(
                        'Cancel',
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: tokens.mute,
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
  }
}
