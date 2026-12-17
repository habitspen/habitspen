part of 'settings_screen.dart';

// Settings' group bodies and cards: Account, Appearance (4 themes + Motion &
// feel), Notifications, Privacy & security, Data & sync, and About.

class _AccountCard extends StatefulWidget {
  const _AccountCard();

  @override
  State<_AccountCard> createState() => _AccountCardState();
}

class _AccountCardState extends State<_AccountCard> {
  final _nameController = TextEditingController();
  final _nameFocus = FocusNode();
  bool _started = false;
  bool _saving = false;
  String? _error;
  String _lastSyncedName = '';

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final app = AppScope.of(context);
    if (!_started) {
      _started = true;
      _lastSyncedName = app.displayName;
      _nameController.text = app.displayName;
      _nameFocus.addListener(() {
        if (mounted) setState(() {});
      });
      // The email or name may have been changed on the web meanwhile.
      AppScope.read(context).refreshAccount();
    } else if (app.displayName != _lastSyncedName) {
      // Only overwrite the draft if the user hasn't edited it.
      if (_nameController.text == _lastSyncedName) {
        _nameController.text = app.displayName;
      }
      _lastSyncedName = app.displayName;
    }
  }

  @override
  void dispose() {
    _nameController.dispose();
    _nameFocus.dispose();
    super.dispose();
  }

  Future<void> _saveName() async {
    final app = AppScope.read(context);
    final next = _nameController.text.trim();
    if (_saving || next == app.displayName.trim()) return;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await app.updateDisplayName(next);
      if (!mounted) return;
      _lastSyncedName = next;
      _nameController.text = next;
      FocusScope.of(context).unfocus();
      showHpToast(context, 'Name saved');
    } on ApiException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final hasName = app.displayName.trim().isNotEmpty;
    final shownName = hasName ? app.displayName.trim() : app.email;
    final trimmed = _nameController.text.trim();
    final canSave = !_saving && trimmed != app.displayName.trim();
    final radius = BorderRadius.circular(24);
    final fieldFill = tokens.isDark ? tokens.srf : tokens.bg;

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
            Row(
              children: [
                Container(
                  width: 52,
                  height: 52,
                  decoration: BoxDecoration(
                    color: tokens.avatarBg,
                    shape: BoxShape.circle,
                  ),
                  alignment: Alignment.center,
                  child: Text(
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
                        style: HpType.display(
                          21,
                          weight: FontWeight.w600,
                          color: tokens.ink,
                          letterSpacing: -0.3,
                        ),
                      ),
                      if (hasName) ...[
                        const SizedBox(height: 2),
                        Text(
                          app.email,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: 14),
            Text(
              'Name',
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                color: tokens.mute,
              ),
            ),
            const SizedBox(height: 6),
            Row(
              children: [
                Expanded(
                  child: AnimatedContainer(
                    duration: hpDuration(
                      context,
                      const Duration(milliseconds: 180),
                    ),
                    constraints: const BoxConstraints(minHeight: 52),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 16,
                      vertical: 10,
                    ),
                    decoration: BoxDecoration(
                      color: fieldFill,
                      borderRadius: BorderRadius.circular(16),
                      border: Border.all(
                        color: _nameFocus.hasFocus
                            ? tokens.acc
                            : tokens.hairBorder,
                        width: _nameFocus.hasFocus ? 2 : 1,
                      ),
                    ),
                    alignment: Alignment.centerLeft,
                    child: TextField(
                      controller: _nameController,
                      focusNode: _nameFocus,
                      maxLength: 100,
                      textCapitalization: TextCapitalization.words,
                      textInputAction: TextInputAction.done,
                      onChanged: (_) => setState(() => _error = null),
                      onSubmitted: (_) => _saveName(),
                      style: HpType.body(
                        17,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                      ),
                      decoration: InputDecoration(
                        isDense: true,
                        isCollapsed: true,
                        border: InputBorder.none,
                        counterText: '',
                        hintText: 'Your name',
                        hintStyle: HpType.body(
                          17,
                          weight: FontWeight.w500,
                          color: tokens.placeholder,
                        ),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                HpPress(
                  pressedScale: 0.96,
                  semanticLabel: 'Save',
                  enabled: canSave,
                  onTap: canSave ? _saveName : null,
                  child: Container(
                    constraints: const BoxConstraints(minHeight: 52),
                    padding: const EdgeInsets.symmetric(horizontal: 18),
                    decoration: BoxDecoration(
                      color: canSave ? tokens.rev : tokens.line,
                      borderRadius: BorderRadius.circular(16),
                      border: canSave && tokens.isGlass
                          ? Border.all(color: tokens.raiseBorder)
                          : null,
                    ),
                    alignment: Alignment.center,
                    child: Text(
                      _saving ? 'Saving…' : 'Save',
                      style: HpType.body(
                        16,
                        weight: FontWeight.w700,
                        color: canSave ? tokens.revi : tokens.mute,
                      ),
                    ),
                  ),
                ),
              ],
            ),
            if (_error != null) ...[
              const SizedBox(height: 8),
              Text(
                _error!,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: tokens.del,
                ),
              ),
            ],
            const SizedBox(height: 14),
            _OutlinePillButton(
              label: 'Change email',
              icon: HpIconName.mail,
              onTap: () => _changeEmail(context),
            ),
          ],
        ),
      ),
    );
  }
}

class _PasswordCard extends StatelessWidget {
  const _PasswordCard();

  @override
  Widget build(BuildContext context) {
    return _OutlinePillButton(
      label: 'Change password',
      icon: HpIconName.key,
      onTap: () => _changePassword(context),
    );
  }
}

class _SignOutButton extends StatelessWidget {
  const _SignOutButton();

  @override
  Widget build(BuildContext context) {
    return _OutlinePillButton(
      label: 'Sign out',
      danger: true,
      onTap: () => _confirmSignOut(context),
    );
  }
}

// ---------------------------------------------------------------- Appearance

class _AppearanceBody extends StatelessWidget {
  const _AppearanceBody();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final cardRadius = BorderRadius.circular(24);
    final stackMotion = MediaQuery.textScalerOf(context).scale(14) >= 20;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'Theme',
          style: HpType.display(
            20,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.2,
          ),
        ),
        const SizedBox(height: 12),

        // 2×2 Theme picker grid
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: _ThemeOptionCard(
                  theme: HpThemeId.light,
                  selected: tokens.id == HpThemeId.light,
                  onTap: () => app.selectTheme(HpThemeId.light),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: _ThemeOptionCard(
                  theme: HpThemeId.dark,
                  selected: tokens.id == HpThemeId.dark,
                  onTap: () => app.selectTheme(HpThemeId.dark),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 10),
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: _ThemeOptionCard(
                  theme: HpThemeId.black,
                  selected: tokens.id == HpThemeId.black,
                  onTap: () => app.selectTheme(HpThemeId.black),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: _ThemeOptionCard(
                  theme: HpThemeId.glass,
                  selected: tokens.id == HpThemeId.glass,
                  onTap: () => app.selectTheme(HpThemeId.glass),
                ),
              ),
            ],
          ),
        ),

        const SizedBox(height: 24),
        Text(
          'Accent colour',
          style: HpType.display(
            20,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.2,
          ),
        ),
        const SizedBox(height: 12),

        _AccentPickerCard(
          selected: tokens.accentId,
          onSelect: (next) {
            if (next == app.activeAccent) return;
            DeviceFeedback.tick(enabled: hpHapticsOn(context));
            app.selectAccent(next);
          },
        ),

        const SizedBox(height: 24),
        Text(
          'Motion and feel',
          style: HpType.display(
            20,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.2,
          ),
        ),
        const SizedBox(height: 12),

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
                // Celebrate perfect days
                Padding(
                  padding: const EdgeInsets.fromLTRB(18, 12, 8, 12),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Celebrate perfect days',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              'Rings and flame at 100%',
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
                      HpSwitch(
                        value: app.celebrationsEnabled,
                        activeColor: tokens.acc,
                        semanticLabel: 'Celebrate perfect days',
                        onChanged: app.setCelebrationsEnabled,
                      ),
                    ],
                  ),
                ),

                Divider(
                  height: 1,
                  indent: 18,
                  endIndent: 18,
                  color: tokens.line,
                ),

                // Motion (Match device / Reduce)
                Padding(
                  padding: const EdgeInsets.fromLTRB(18, 14, 14, 14),
                  child: stackMotion
                      ? Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Text(
                              'Motion',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 10),
                            _MotionMiniSegmented(
                              reduceMotion: app.reduceMotion,
                              onChanged: app.setReduceMotion,
                            ),
                          ],
                        )
                      : Row(
                          children: [
                            Expanded(
                              child: Text(
                                'Motion',
                                style: HpType.body(
                                  16,
                                  weight: FontWeight.w700,
                                  color: tokens.ink,
                                ),
                              ),
                            ),
                            const SizedBox(width: 10),
                            SizedBox(
                              width: 224,
                              child: _MotionMiniSegmented(
                                reduceMotion: app.reduceMotion,
                                onChanged: app.setReduceMotion,
                              ),
                            ),
                          ],
                        ),
                ),

                Divider(
                  height: 1,
                  indent: 18,
                  endIndent: 18,
                  color: tokens.line,
                ),

                // Vibrate on ticks
                Padding(
                  padding: const EdgeInsets.fromLTRB(18, 12, 8, 12),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Vibrate on ticks',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              'Android',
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
                      HpSwitch(
                        value: app.hapticsEnabled,
                        activeColor: tokens.acc,
                        semanticLabel: 'Vibrate on ticks',
                        onChanged: (on) {
                          app.setHapticsEnabled(on);
                          if (on) DeviceFeedback.tick(enabled: true);
                        },
                      ),
                    ],
                  ),
                ),

                Divider(
                  height: 1,
                  indent: 18,
                  endIndent: 18,
                  color: tokens.line,
                ),

                // High refresh rate
                Padding(
                  key: const ValueKey('hp-high-refresh-row'),
                  padding: const EdgeInsets.fromLTRB(18, 12, 8, 12),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'High refresh rate',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              app.lighterEffects
                                  ? '60 Hz while Lighter effects is on'
                                  : 'Smoother motion · uses a little more battery',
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
                      HpSwitch(
                        value: app.highRefreshRate,
                        activeColor: tokens.acc,
                        semanticLabel: 'High refresh rate',
                        onChanged: app.setHighRefreshRate,
                      ),
                    ],
                  ),
                ),

                Divider(
                  height: 1,
                  indent: 18,
                  endIndent: 18,
                  color: tokens.line,
                ),

                // Lighter effects (owner, 17 Dec 2026): on by default on
                // phones weaker than an A15; this switch undoes or forces it.
                Padding(
                  key: const ValueKey('hp-lighter-effects-row'),
                  padding: const EdgeInsets.fromLTRB(18, 12, 8, 12),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Lighter effects',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              app.lighterEffectsAuto
                                  ? 'On by default on slower phones like this one.'
                                  : 'Smoother on slower phones.',
                              key: const ValueKey('hp-lighter-effects-hint'),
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
                      HpSwitch(
                        key: const ValueKey('hp-lighter-effects-switch'),
                        value: app.lighterEffects,
                        activeColor: tokens.acc,
                        semanticLabel: 'Lighter effects',
                        onChanged: app.setLighterEffects,
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),

        const SizedBox(height: 10),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 4),
          child: Text(
            'Appearance is remembered on this phone.',
            style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
          ),
        ),
      ],
    );
  }
}

class _ThemeOptionCard extends StatelessWidget {
  const _ThemeOptionCard({
    required this.theme,
    required this.selected,
    required this.onTap,
  });

  final HpThemeId theme;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(20);

    return HpPress(
      key: ValueKey('hp-theme-card-${theme.name}'),
      pressedScale: 0.97,
      selected: selected,
      semanticLabel: '${theme.label}: ${theme.subtitle}',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: tokens.hairTopHighlight,
        child: AnimatedContainer(
          duration: hpFadeDuration(context, const Duration(milliseconds: 200)),
          padding: EdgeInsets.all(selected ? 9 : 10),
          decoration: BoxDecoration(
            color: tokens.card,
            borderRadius: radius,
            border: Border.all(
              color: selected ? tokens.acc : tokens.hairBorder,
              width: selected ? 2.0 : 1.0,
            ),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              _ThemePreviewArt(theme: theme),
              const SizedBox(height: 10),
              Wrap(
                spacing: 6,
                runSpacing: 4,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(
                    theme.label,
                    style: HpType.body(
                      16,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                      height: 1.2,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 3),
              Text(
                theme.subtitle,
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                  height: 1.25,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _AccentPickerCard extends StatelessWidget {
  const _AccentPickerCard({required this.selected, required this.onSelect});

  final HpAccentId selected;
  final ValueChanged<HpAccentId> onSelect;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    final twoRows = MediaQuery.textScalerOf(context).scale(14) >= 20;

    Widget option(HpAccentId accent) {
      final spec = hpAccentSpec(accent);
      final swatch = spec.swatchColor(tokens.isDark);
      final isSelected = accent == selected;
      return HpPress(
        key: ValueKey('hp-accent-option-${accent.name}'),
        pressedScale: 0.94,
        minTap: 48,
        selected: isSelected,
        semanticLabel: '${accent.label} accent colour',
        onTap: () => onSelect(accent),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 6, horizontal: 4),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                width: 46,
                height: 46,
                padding: const EdgeInsets.all(3),
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: isSelected ? swatch : Colors.transparent,
                    width: 2,
                  ),
                ),
                child: Container(
                  decoration: BoxDecoration(
                    color: swatch,
                    shape: BoxShape.circle,
                  ),
                  alignment: Alignment.center,
                  child: isSelected
                      ? HpIcon(
                          HpIconName.check,
                          size: 18,
                          strokeWidth: 2.4,
                          color: tokens.sxk,
                        )
                      : null,
                ),
              ),
              const SizedBox(height: 6),
              Text(
                accent.label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: isSelected ? FontWeight.w700 : FontWeight.w500,
                  color: isSelected ? tokens.ink : tokens.mute,
                  height: 1.2,
                ),
              ),
            ],
          ),
        ),
      );
    }

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: twoRows
            ? Column(
                children: [
                  Row(
                    children: [
                      Expanded(child: option(HpAccentId.values[0])),
                      Expanded(child: option(HpAccentId.values[1])),
                    ],
                  ),
                  const SizedBox(height: 6),
                  Row(
                    children: [
                      Expanded(child: option(HpAccentId.values[2])),
                      Expanded(child: option(HpAccentId.values[3])),
                    ],
                  ),
                ],
              )
            : Row(
                children: [
                  for (final accent in HpAccentId.values)
                    Expanded(child: option(accent)),
                ],
              ),
      ),
    );
  }
}

/// Live `70 dp` preview box (`radius 14`) matching `settings-appearance-{light,dark}.png`.
class _ThemePreviewArt extends StatelessWidget {
  const _ThemePreviewArt({required this.theme});

  final HpThemeId theme;

  @override
  Widget build(BuildContext context) {
    final activeAccent = context.hp.accentId;
    final previewTokens = HpTokens.forTheme(theme, accent: activeAccent);
    final radius = BorderRadius.circular(14);
    final borderColor = switch (theme) {
      HpThemeId.light => const Color(0x140A0A0A),
      HpThemeId.dark => const Color(0x14FFFFFF),
      HpThemeId.black => const Color(0x1AFFFFFF),
      HpThemeId.glass => const Color(0x24FFFFFF),
    };
    final barBorder = switch (theme) {
      HpThemeId.light => const Color(0x0D0A0A0A),
      HpThemeId.dark => const Color(0x0FFFFFFF),
      HpThemeId.black => const Color(0x26FFFFFF),
      HpThemeId.glass => const Color(0x2EFFFFFF),
    };
    final pillColor = switch (theme) {
      HpThemeId.light => const Color(0xFFFFFFFF),
      HpThemeId.dark => const Color(0xFF2E2E33),
      HpThemeId.black => const Color(0xFF18181B),
      HpThemeId.glass => const Color(0x3DFFFFFF),
    };

    return ClipRRect(
      borderRadius: radius,
      child: SizedBox(
        height: 70,
        child: Stack(
          fit: StackFit.expand,
          children: [
            if (theme == HpThemeId.glass)
              CustomPaint(
                painter: _GlassMiniPreviewPainter(accent: activeAccent),
              )
            else
              ColoredBox(color: previewTokens.bg),
            // Mini floating bottom bar + active pill
            Positioned(
              left: 8,
              right: 8,
              bottom: 8,
              child: Container(
                height: 20,
                padding: const EdgeInsets.all(3),
                decoration: BoxDecoration(
                  color: previewTokens.srf,
                  borderRadius: BorderRadius.circular(999),
                  border: Border.all(color: barBorder, width: 1),
                ),
                alignment: Alignment.centerLeft,
                child: Container(
                  width: 28,
                  height: 12,
                  decoration: BoxDecoration(
                    color: pillColor,
                    borderRadius: BorderRadius.circular(999),
                  ),
                ),
              ),
            ),
            // Subtle outer border inside clip
            IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  borderRadius: radius,
                  border: Border.all(color: borderColor, width: 1),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _GlassMiniPreviewPainter extends CustomPainter {
  const _GlassMiniPreviewPainter({required this.accent});

  final HpAccentId accent;

  static const _geometry = [
    (cx: 0.22, cy: 0.15, r: 0.72),
    (cx: 0.88, cy: 0.40, r: 0.65),
    (cx: 0.35, cy: 0.90, r: 0.65),
  ];

  @override
  void paint(Canvas canvas, Size size) {
    canvas.drawRect(
      Offset.zero & size,
      Paint()..color = const Color(0xFF0B0B10),
    );
    final colors = hpAccentSpec(accent).glassPreviewGlows;
    for (var i = 0; i < _geometry.length; i++) {
      final g = _geometry[i];
      final color = colors[i % colors.length];
      final radius = size.width * g.r;
      final center = Offset(size.width * g.cx, size.height * g.cy);
      final paint = Paint()
        ..shader = ui.Gradient.radial(
          center,
          radius,
          [color, color.withValues(alpha: 0)],
          const [0.0, 0.75],
        );
      canvas.drawCircle(center, radius, paint);
    }
  }

  @override
  bool shouldRepaint(_GlassMiniPreviewPainter old) => old.accent != accent;
}

/// Two-way mini segmented control (`Match device` / `Reduce`) matching
/// `settings-appearance-{light,dark}.png`.
///
/// Intentional exception to in-app Reduce motion: toggling between
/// `Match device` and `Reduce` always glides smoothly back and forth unless
/// Android's system-wide "Remove animations" is enabled.
class _MotionMiniSegmented extends StatelessWidget {
  const _MotionMiniSegmented({
    required this.reduceMotion,
    required this.onChanged,
  });

  final bool reduceMotion;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final osDisabled = MediaQuery.disableAnimationsOf(context);
    final dur = osDisabled ? Duration.zero : const Duration(milliseconds: 300);
    final radius = BorderRadius.circular(999);
    final trackBg = tokens.isGlass ? tokens.srf : tokens.bg;

    return Container(
      key: const ValueKey('hp-motion-segmented'),
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(
        color: trackBg,
        borderRadius: radius,
        border: Border.all(color: tokens.hairBorder, width: 1),
      ),
      child: Stack(
        children: [
          Positioned.fill(
            child: IgnorePointer(
              child: Align(
                alignment: Alignment.centerLeft,
                child: FractionallySizedBox(
                  widthFactor: 0.5,
                  heightFactor: 1.0,
                  child: RepaintBoundary(
                    child: AnimatedSlide(
                      key: const ValueKey('hp-motion-knob'),
                      offset: Offset(reduceMotion ? 1.0 : 0.0, 0.0),
                      duration: dur,
                      curve: HpCurves.navGlide,
                      child: DecoratedBox(
                        decoration: BoxDecoration(
                          color: tokens.rev,
                          borderRadius: radius,
                          border: tokens.isGlass
                              ? Border.all(color: tokens.raiseBorder, width: 1)
                              : null,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
          IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(
                  child: _MotionMiniTab(
                    label: 'Match device',
                    selected: !reduceMotion,
                    osDisabled: osDisabled,
                    onTap: () => onChanged(false),
                  ),
                ),
                Expanded(
                  child: _MotionMiniTab(
                    label: 'Reduce',
                    selected: reduceMotion,
                    osDisabled: osDisabled,
                    onTap: () => onChanged(true),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _MotionMiniTab extends StatelessWidget {
  const _MotionMiniTab({
    required this.label,
    required this.selected,
    required this.osDisabled,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final bool osDisabled;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Semantics(
      button: true,
      selected: selected,
      inMutuallyExclusiveGroup: true,
      label: label,
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 40),
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          alignment: Alignment.center,
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: AnimatedDefaultTextStyle(
              duration: osDisabled
                  ? Duration.zero
                  : const Duration(milliseconds: 200),
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                color: selected ? tokens.revi : tokens.mute,
              ),
              child: Text(label, maxLines: 1),
            ),
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- Privacy

/// The fingerprint lock switch. Turning it on or off asks for the
/// fingerprint first.
class _LockCard extends StatelessWidget {
  const _LockCard();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final radius = BorderRadius.circular(24);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 6, 10),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Row(
          children: [
            Container(
              width: 40,
              height: 40,
              decoration: BoxDecoration(
                color: tokens.raise,
                shape: BoxShape.circle,
                border: Border.all(color: tokens.hairBorder),
              ),
              alignment: Alignment.center,
              child: HpIcon(
                HpIconName.finger,
                size: 20,
                strokeWidth: 2.0,
                color: tokens.ink,
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Lock with fingerprint',
                    style: HpType.body(
                      16,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    'Your phone’s PIN or pattern works too.',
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
            HpSwitch(
              value: app.lockEnabled,
              activeColor: tokens.acc,
              enabled: !app.authenticating,
              semanticLabel: 'Lock with fingerprint',
              onChanged: app.authenticating
                  ? null
                  : (on) async {
                      final problem = await app.setLockEnabled(on);
                      if (problem != null && context.mounted) {
                        showHpToast(context, problem, isError: true);
                      }
                    },
            ),
          ],
        ),
      ),
    );
  }
}

class _PrivacyBody extends StatefulWidget {
  const _PrivacyBody();

  @override
  State<_PrivacyBody> createState() => _PrivacyBodyState();
}

class _PrivacyBodyState extends State<_PrivacyBody> {
  final _activityRefresh = ValueNotifier<int>(0);
  int? _deviceCount;

  @override
  void dispose() {
    _activityRefresh.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    const deviceLimit = 8;
    final devicesLabel = _deviceCount == null
        ? 'Signed-in devices'
        : 'Signed-in devices · $_deviceCount of $deviceLimit';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const _SettingsSection(
          label: 'Fingerprint lock',
          description: 'Protect the app with your phone’s biometrics every time it opens.',
          child: _LockCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        const _SettingsSection(
          label: 'New sign-in emails',
          description: 'Get an email when a device that never signed in before signs in to your account.',
          child: _SignInEmailsCard(),
        ),
        const SizedBox(height: HpSpace.xl),
        _SettingsSection(
          label: devicesLabel,
          description:
              'A device stays signed in until you sign it out or it goes unused for 14 days. '
              'Up to $deviceLimit signed-in devices.',
          child: _DevicesCard(
            onCount: (n) {
              if (_deviceCount != n && mounted) {
                setState(() => _deviceCount = n);
              }
            },
            onChanged: () => _activityRefresh.value++,
          ),
        ),
        const SizedBox(height: HpSpace.xl),
        _SettingsSection(
          label: 'Recent activity',
          description: 'Account security events from the last 90 days, newest first: sign-ins, password and email changes, sign-outs, exports and deletion requests. Something you don’t recognise? Change your password, then sign out your other devices.',
          child: ActivityCard(refresh: _activityRefresh),
        ),
      ],
    );
  }
}

/// Whether a sign-in from a new device sends an email. Kept on the server,
/// for the account; the web app has the same switch.
class _SignInEmailsCard extends StatefulWidget {
  const _SignInEmailsCard();

  @override
  State<_SignInEmailsCard> createState() => _SignInEmailsCardState();
}

class _SignInEmailsCardState extends State<_SignInEmailsCard> {
  bool _busy = false;
  bool _retrying = false;

  @override
  void initState() {
    super.initState();
    AppScope.read(context).refreshAccount();
  }

  Future<void> _retry() async {
    if (_retrying) return;
    setState(() => _retrying = true);
    try {
      await AppScope.read(context).refreshAccount();
    } finally {
      if (mounted) setState(() => _retrying = false);
    }
  }

  Future<void> _set(bool on) async {
    setState(() => _busy = true);
    try {
      await AppScope.read(context).setSignInEmails(on);
      if (mounted) {
        showHpToast(
          context,
          on ? 'We’ll email you about new sign-ins' : 'New sign-in emails off',
        );
      }
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) AppScope.read(context).handleUnauthorized(error);
        return;
      }
      if (mounted) {
        showHpToast(context, error.message, isError: true);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final on = app.signInEmails;
    final radius = BorderRadius.circular(24);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 10, 6, 14),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    'Email me about new sign-ins',
                    style: HpType.body(
                      16,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                    ),
                  ),
                ),
                HpSwitch(
                  value: on ?? false,
                  activeColor: tokens.acc,
                  enabled: on != null && !_busy,
                  semanticLabel: 'Email me about new sign-ins',
                  onChanged: on == null || _busy ? null : _set,
                ),
              ],
            ),
            const SizedBox(height: 6),
            Padding(
              padding: const EdgeInsets.only(right: 10),
              child: on == null
                  ? Row(
                      children: [
                        Expanded(
                          child: Text(
                            'Connect to the internet to see this setting.',
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                              height: 1.45,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Flexible(
                          child: HpRaisedButton(
                            label: 'Try again',
                            minHeight: 40,
                            enabled: !_retrying,
                            semanticLabel: 'Try again',
                            onTap: _retrying ? null : _retry,
                          ),
                        ),
                      ],
                    )
                  : Text(
                      'The email has a “This wasn’t me” link. New sign-ins show '
                      'in Recent activity either way, and a changed password '
                      'or email is always emailed.',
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
      ),
    );
  }
}

// ---------------------------------------------------------------- Sync

class _SyncCard extends StatelessWidget {
  const _SyncCard();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final radius = BorderRadius.circular(24);
    return ListenableBuilder(
      listenable: Listenable.merge([app.sync, app.repository]),
      builder: (context, _) {
        final sync = app.sync;
        final pending = app.repository.pendingChanges;
        final String title;
        final HpIconName icon;
        final Color iconColor;
        final isDownloading =
            sync.isInitialSync || sync.phase == SyncPhase.downloading;
        if (sync.syncing) {
          title = sync.isInitialSync ? 'Downloading your data…' : 'Syncing…';
          icon = HpIconName.refresh;
          iconColor = tokens.acc;
        } else if (sync.outdated) {
          title = '$updateRequiredTitle. $updateRequiredMessage';
          icon = HpIconName.info;
          iconColor = tokens.del;
        } else if (sync.offline) {
          title = 'Offline.';
          icon = HpIconName.offline;
          iconColor = tokens.del;
        } else if (sync.lastError != null) {
          title = sync.lastError!;
          icon = HpIconName.info;
          iconColor = tokens.del;
        } else if (sync.lastSyncedAt != null) {
          title = 'Synced ${timeAgo(sync.lastSyncedAt!)}.';
          icon = HpIconName.cloudCheck;
          iconColor = tokens.good;
        } else {
          title = 'Not synced yet.';
          icon = HpIconName.cloudCheck;
          iconColor = tokens.mute;
        }
        final waiting = sync.syncing
            ? (isDownloading
                  ? (sync.downloadedRows > 0
                        ? '${groupDigits(sync.downloadedRows)} items loaded so far'
                        : 'Downloading from your account…')
                  : 'Uploading your changes')
            : pending == 0
            ? 'Nothing waiting to upload.'
            : '$pending ${pending == 1 ? 'change' : 'changes'} waiting to upload.';

        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            HpFrost(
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
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Container(
                          width: 40,
                          height: 40,
                          decoration: BoxDecoration(
                            color: tokens.raise,
                            shape: BoxShape.circle,
                            border: Border.all(color: tokens.hairBorder),
                          ),
                          alignment: Alignment.center,
                          child: sync.syncing
                              ? HpSpinner(
                                  size: 20,
                                  strokeWidth: 2.2,
                                  color: iconColor,
                                )
                              : HpIcon(icon, size: 20, color: iconColor),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Padding(
                            padding: const EdgeInsets.only(top: 1),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  title,
                                  style: HpType.body(
                                    16,
                                    weight: FontWeight.w700,
                                    color: tokens.ink,
                                  ),
                                ),
                                const SizedBox(height: 3),
                                Text(
                                  waiting,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w500,
                                    color: tokens.mute,
                                  ),
                                ),
                                if (sync.rejectedNote != null) ...[
                                  const SizedBox(height: 6),
                                  Text(
                                    sync.rejectedNote!,
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w500,
                                      color: tokens.mute,
                                    ),
                                  ),
                                  const SizedBox(height: 4),
                                  HpPress(
                                    pressedScale: 0.96,
                                    minTap: 48,
                                    semanticLabel: 'Dismiss sync note',
                                    onTap: sync.dismissRejectedNote,
                                    child: Padding(
                                      padding: const EdgeInsets.symmetric(
                                        vertical: 4,
                                      ),
                                      child: Text(
                                        'Dismiss',
                                        style: HpType.body(
                                          14,
                                          weight: FontWeight.w700,
                                          color: tokens.acct,
                                        ),
                                      ),
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 14),
                    _TonalPillButton(
                      label: 'Sync now',
                      enabled: !sync.syncing,
                      onTap: sync.syncing
                          ? null
                          : () async {
                              final ok = await sync.sync(manual: true);
                              if (context.mounted) {
                                showHpToast(
                                  context,
                                  ok
                                      ? 'Everything is synced.'
                                      : (sync.lastError ?? 'Could not sync.'),
                                  isError: !ok,
                                );
                              }
                            },
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 10),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 4),
              child: Text(
                'Everything you do is saved on this phone first, so the app '
                'works offline and syncs when you reconnect.',
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                  height: 1.45,
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

// ---------------------------------------------------------------- Devices

/// The devices signed in to this account. Needs a connection.
class _DevicesCard extends StatefulWidget {
  const _DevicesCard({this.onChanged, this.onCount});

  final VoidCallback? onChanged;
  final ValueChanged<int>? onCount;

  @override
  State<_DevicesCard> createState() => _DevicesCardState();
}

class _DevicesCardState extends State<_DevicesCard> {
  List<DeviceSession>? _sessions;
  String? _error;
  bool _busy = false;
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _run(null);
  }

  /// Runs [action] (if any), then reloads the list.
  Future<void> _run(
    Future<void> Function(ApiClient api)? action, {
    String? toast,
  }) async {
    final api = AppScope.read(context).api;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      if (action != null) await action(api);
      final sessions = await api.sessions();
      sessions.sort((a, b) {
        if (a.current != b.current) return a.current ? -1 : 1;
        return b.lastUsedAt.compareTo(a.lastUsedAt);
      });
      if (mounted) {
        setState(() => _sessions = sessions);
        widget.onCount?.call(sessions.length);
        if (action != null) widget.onChanged?.call();
        if (toast != null) showHpToast(context, toast);
      }
    } on ApiException catch (error) {
      if (error.unauthorized) {
        if (mounted) AppScope.read(context).handleUnauthorized(error);
        return;
      }
      if (mounted) {
        setState(
          () => _error = error.offline
              ? 'Connect to the internet to see your devices.'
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
    final sessions = _sessions;
    final others = sessions?.where((s) => !s.current).length ?? 0;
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
                            onTap: _busy ? null : () => _run(null),
                          ),
                        ),
                      ],
                    ),
                  )
                else if (sessions == null)
                  const Padding(
                    padding: EdgeInsets.all(10),
                    child: Column(
                      children: [
                        _DevicePlaceholderRow(),
                        SizedBox(height: 12),
                        _DevicePlaceholderRow(),
                      ],
                    ),
                  )
                else
                  for (var i = 0; i < sessions.length; i++) ...[
                    if (i > 0)
                      Divider(
                        height: 1,
                        indent: 12,
                        endIndent: 12,
                        color: tokens.line,
                      ),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(10, 8, 6, 8),
                      child: Row(
                        children: [
                          Container(
                            width: 40,
                            height: 40,
                            decoration: BoxDecoration(
                              color: sessions[i].current
                                  ? tokens.rev
                                  : tokens.raise,
                              shape: BoxShape.circle,
                              border: Border.all(color: tokens.hairBorder),
                            ),
                            alignment: Alignment.center,
                            child: HpIcon(
                              sessions[i].platform == 'android'
                                  ? HpIconName.phone
                                  : HpIconName.laptop,
                              size: 20,
                              strokeWidth: 2.0,
                              color: sessions[i].current
                                  ? tokens.acc
                                  : tokens.ink,
                            ),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text.rich(
                                  TextSpan(
                                    text: sessions[i].deviceName,
                                    style: HpType.body(
                                      15,
                                      weight: FontWeight.w700,
                                      color: tokens.ink,
                                    ),
                                    children: [
                                      if (sessions[i].current)
                                        TextSpan(
                                          text: ' · this device',
                                          style: HpType.body(
                                            15,
                                            weight: FontWeight.w600,
                                            color: tokens.acct,
                                          ),
                                        ),
                                    ],
                                  ),
                                ),
                                const SizedBox(height: 2),
                                Text(
                                  'Active ${timeAgo(sessions[i].lastUsedAt)}',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w500,
                                    color: tokens.mute,
                                  ),
                                ),
                              ],
                            ),
                          ),
                          if (!sessions[i].current)
                            HpPress(
                              pressedScale: 0.96,
                              minTap: 48,
                              semanticLabel:
                                  'Sign out ${sessions[i].deviceName}',
                              enabled: !_busy,
                              onTap: _busy
                                  ? null
                                  : () => _run(
                                      (api) =>
                                          api.revokeSession(sessions[i].id),
                                      toast:
                                          '${sessions[i].deviceName} signed out',
                                    ),
                              child: Container(
                                constraints: const BoxConstraints(
                                  minHeight: 44,
                                ),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                ),
                                alignment: Alignment.center,
                                child: Text(
                                  'Sign out',
                                  style: HpType.body(
                                    15,
                                    weight: FontWeight.w700,
                                    color: tokens.ink,
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  ],
              ],
            ),
          ),
        ),
        if (others > 0) ...[
          const SizedBox(height: 10),
          _OutlinePillButton(
            label: 'Sign out all other devices',
            enabled: !_busy,
            onTap: _busy
                ? null
                : () => _run(
                    (api) => api.revokeOtherSessions(),
                    toast: others == 1
                        ? '1 other device signed out'
                        : '$others devices signed out',
                  ),
          ),
        ],
      ],
    );
  }
}

class _DevicePlaceholderRow extends StatelessWidget {
  const _DevicePlaceholderRow();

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
                width: 160,
                decoration: BoxDecoration(
                  color: tokens.line,
                  borderRadius: BorderRadius.circular(7),
                ),
              ),
              const SizedBox(height: 6),
              Container(
                height: 12,
                width: 100,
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

// ---------------------------------------------------------------- Notifications

/// Whether Android lets reminders through, and on time, with a button to
/// fix whichever permission is missing.
class _RemindersCard extends StatefulWidget {
  const _RemindersCard();

  @override
  State<_RemindersCard> createState() => _RemindersCardState();
}

class _RemindersCardState extends State<_RemindersCard> {
  ReminderStatus? _status;
  bool _started = false;
  late final AppLifecycleListener _lifecycle;

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(onResume: _load);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _load();
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final app = AppScope.read(context);
    final status = await app.reminders.status();
    await app.refreshReminders();
    if (mounted) setState(() => _status = status);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final reminders = AppScope.of(context).reminders;
    final status = _status;
    final radius = BorderRadius.circular(24);

    final String title;
    final String message;
    final HpIconName icon;
    final bool reversed;
    final Color iconFg;
    String? action;
    Future<void> Function()? onAction;
    String? secondaryAction;
    Future<void> Function()? onSecondaryAction;

    if (status == null) {
      title = 'Checking…';
      message = 'Looking at Android’s settings for Habits Pen.';
      icon = HpIconName.refresh;
      reversed = false;
      iconFg = tokens.mute;
    } else if (!status.available) {
      title = 'Reminders unavailable';
      message = "Reminders aren't available on this device.";
      icon = HpIconName.bellOff;
      reversed = false;
      iconFg = tokens.mute;
    } else if (!status.notificationsAllowed) {
      title = 'Notifications are off';
      message = 'Android is blocking notifications for Habits Pen, so nothing will ring.';
      icon = HpIconName.bellOff;
      reversed = true;
      iconFg = tokens.acc;
      action = 'Allow notifications';
      onAction = reminders.allowNotifications;
      if (reminders.permissionDeniedOnce) {
        secondaryAction = 'Open system settings';
        onSecondaryAction = reminders.openNotificationSettings;
      }
    } else if (!status.onTime) {
      title = 'Reminders may be late';
      message =
          'Android may show reminders up to an hour late to save battery. '
          'Allow alarms and reminders for Habits Pen to get them on time.';
      icon = HpIconName.clock;
      reversed = false;
      iconFg = tokens.acct;
      action = 'Allow on-time reminders';
      onAction = reminders.allowOnTime;
    } else {
      title = 'Reminders are on';
      message =
          'Reminders arrive at the time you set on each habit and routine.';
      icon = HpIconName.bell;
      reversed = false;
      iconFg = tokens.good;
    }

    final cardBg = reversed ? tokens.rev : tokens.card;
    final fg = reversed ? tokens.revi : tokens.ink;
    final msgFg = reversed ? tokens.revi.withValues(alpha: 0.78) : tokens.mute;
    final iconBg = reversed
        ? (tokens.isDark ? tokens.bg : const Color(0xFF262626))
        : tokens.raise;

    final truncatedWarning = status != null && status.truncatedCount > 0
        ? 'Android allows up to $maxScheduledReminders scheduled reminders at once. '
              '${status.truncatedCount} later reminders were skipped.'
        : null;

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: reversed
          ? (tokens.isGlass ? tokens.raiseTopHighlight : null)
          : tokens.hairTopHighlight,
      child: AnimatedContainer(
        duration: hpDuration(context, const Duration(milliseconds: 260)),
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: cardBg,
          borderRadius: radius,
          border: Border.all(
            color: reversed
                ? (tokens.isGlass ? tokens.raiseBorder : Colors.transparent)
                : tokens.hairBorder,
            width: 1,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(
                    color: iconBg,
                    shape: BoxShape.circle,
                    border: reversed
                        ? null
                        : Border.all(color: tokens.hairBorder),
                  ),
                  alignment: Alignment.center,
                  child: HpIcon(icon, size: 20, color: iconFg),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.only(top: 1),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          title,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: fg,
                          ),
                        ),
                        const SizedBox(height: 3),
                        Text(
                          message,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: msgFg,
                            height: 1.4,
                          ),
                        ),
                        if (truncatedWarning != null) ...[
                          const SizedBox(height: 6),
                          Text(
                            truncatedWarning,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w600,
                              color: reversed ? tokens.acc : tokens.acct,
                              height: 1.4,
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ),
              ],
            ),
            if (action != null && onAction != null) ...[
              const SizedBox(height: 14),
              _TonalPillButton(
                label: action,
                onTap: () async {
                  await onAction!();
                  await _load();
                },
              ),
            ],
            if (secondaryAction != null && onSecondaryAction != null) ...[
              const SizedBox(height: 8),
              _TonalPillButton(
                label: secondaryAction,
                onTap: () async {
                  await onSecondaryAction!();
                  await _load();
                },
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// One row in Settings › Notifications › What rings (routine or habit).
class _RingingRowData {
  const _RingingRowData({
    required this.minutes,
    required this.isRoutine,
    required this.color,
    required this.name,
    required this.sub,
    this.category,
    this.habit,
  });

  final int minutes;
  final bool isRoutine;
  final Color color;
  final String name;
  final String sub;
  final HabitCategory? category;
  final Habit? habit;
}

class _WhatRingsCard extends StatelessWidget {
  const _WhatRingsCard({required this.onOpenHabits});

  final VoidCallback onOpenHabits;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.of(context).repository;
    final radius = BorderRadius.circular(24);
    return ListenableBuilder(
      listenable: repo,
      builder: (context, _) {
        final activeHabits = [
          for (final h in repo.habits)
            if (!h.archived) h,
        ];
        final rows = <_RingingRowData>[];

        for (final cat in repo.categories) {
          final mins = hpClockToMins(cat.startTime);
          if (mins == null || (cat.weekdays & 127) == 0) continue;
          final hasActive = activeHabits.any(
            (h) => h.effectiveCategoryIds.contains(cat.id),
          );
          if (!hasActive) continue;
          final sound = hpRoutineSoundEntry(cat.sound);
          final days = hpLowerDaysPhrase(hpDaysText(cat.weekdays));
          rows.add(
            _RingingRowData(
              minutes: mins,
              isRoutine: true,
              color: hpRoutineColor(cat.color, tokens.isDark).color,
              name: cat.name,
              sub: 'Routine · ${sound.name} · $days',
              category: cat,
            ),
          );
        }

        for (final habit in activeHabits) {
          final mins = hpClockToMins(habit.reminderTime);
          if (mins == null) continue;
          final days = hpLowerDaysPhrase(hpDaysText(habit.currentWeekdays));
          rows.add(
            _RingingRowData(
              minutes: mins,
              isRoutine: false,
              color: hpHabitColor(habit.color, tokens.isDark).color,
              name: habit.name,
              sub: 'Habit reminder · $days',
              habit: habit,
            ),
          );
        }

        rows.sort((a, b) {
          final byTime = a.minutes.compareTo(b.minutes);
          if (byTime != 0) return byTime;
          if (a.isRoutine != b.isRoutine) return a.isRoutine ? -1 : 1;
          return a.name.toLowerCase().compareTo(b.name.toLowerCase());
        });

        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            HpFrost(
              borderRadius: radius,
              sigma: tokens.surfaceBlurSigma,
              topHighlight: tokens.hairTopHighlight,
              child: Container(
                width: double.infinity,
                padding: rows.isEmpty
                    ? const EdgeInsets.all(16)
                    : const EdgeInsets.all(6),
                decoration: BoxDecoration(
                  color: tokens.card,
                  borderRadius: radius,
                  border: Border.all(color: tokens.hairBorder, width: 1),
                ),
                child: rows.isEmpty
                    ? Text(
                        'Nothing is set to ring yet. Turn on a reminder on any habit or routine.',
                        style: HpType.body(
                          15,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.45,
                        ),
                      )
                    : Column(
                        children: [
                          for (var i = 0; i < rows.length; i++) ...[
                            if (i > 0)
                              Divider(
                                height: 1,
                                indent: 12,
                                endIndent: 12,
                                color: tokens.line,
                              ),
                            _WhatRingsRow(row: rows[i]),
                          ],
                        ],
                      ),
              ),
            ),
            const SizedBox(height: 12),
            _OutlinePillButton(
              label: 'Change times on Habits',
              onTap: onOpenHabits,
            ),
          ],
        );
      },
    );
  }
}

class _WhatRingsRow extends StatelessWidget {
  const _WhatRingsRow({required this.row});

  final _RingingRowData row;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
    final c = hpClockOf(row.minutes, use24Hour: use24);
    final timeStr = c.ampm.isEmpty ? c.clock : '${c.clock} ${c.ampm}';

    return HpPress(
      pressedScale: 0.97,
      semanticLabel: 'Edit ${row.name}, $timeStr, ${row.sub}',
      onTap: () {
        if (row.category != null) {
          editCollection(context, category: row.category);
        } else if (row.habit != null) {
          editHabitSheet(context, habit: row.habit);
        }
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 60),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        child: Row(
          children: [
            Flexible(
              flex: 0,
              child: ConstrainedBox(
                constraints: const BoxConstraints(minWidth: 78),
                child: Padding(
                  padding: const EdgeInsets.only(right: 4),
                  child: Text.rich(
                    TextSpan(
                      text: c.clock,
                      style: HpType.display(
                        18,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        letterSpacing: -0.4,
                      ),
                      children: [
                        if (c.ampm.isNotEmpty)
                          TextSpan(
                            text: ' ${c.ampm}',
                            style: HpType.body(
                              14,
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
            Container(
              width: 10,
              height: 10,
              decoration: BoxDecoration(
                color: row.color,
                shape: BoxShape.circle,
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    row.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.body(
                      15,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    row.sub,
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
              size: 16,
              strokeWidth: 2.1,
              color: tokens.off,
            ),
          ],
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- About

class _AboutBody extends StatelessWidget {
  const _AboutBody();

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final radius = BorderRadius.circular(24);
    final rows = [
      _AboutRow(
        icon: HpIconName.shield,
        title: 'Privacy policy',
        subtitle: 'What Habits Pen keeps about you, for how long, and how to reach us.',
        trailing: HpIconName.external,
        onTap: () => openPageInBrowser(
          context,
          privacyPolicyUrl(app.serverUrl),
          fallbackLabel: 'The policy',
        ),
      ),
      _AboutRow(
        icon: HpIconName.book,
        title: 'Terms of use',
        subtitle:
            'Your account, your data, fair use, and how the service runs.',
        trailing: HpIconName.external,
        onTap: () => openPageInBrowser(
          context,
          termsUrl(app.serverUrl),
          fallbackLabel: 'The terms',
        ),
      ),
      _AboutRow(
        icon: HpIconName.info,
        title: 'Help & support',
        subtitle: 'Answers to common questions · support@habitspen.com',
        trailing: HpIconName.external,
        onTap: () => openPageInBrowser(
          context,
          helpUrl(app.serverUrl),
          fallbackLabel: 'Help',
        ),
      ),
      _AboutRow(
        icon: HpIconName.code,
        title: 'Open-source licences',
        subtitle: 'Everything Habits Pen is built with',
        trailing: HpIconName.cr,
        onTap: () => showLicensePage(
          context: context,
          applicationName: 'Habits Pen',
          applicationVersion: shownVersion,
        ),
      ),
      _AboutRow(
        icon: HpIconName.phone,
        title: 'Version',
        subtitle: 'Habits Pen for Android, version $shownVersion',
      ),
      if (app.serverUrl != AppController.defaultServer)
        _AboutRow(
          icon: HpIconName.globe,
          title: 'Server',
          subtitle: app.serverUrl,
        ),
    ];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: tokens.hairTopHighlight,
          child: Container(
            padding: const EdgeInsets.all(6),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: radius,
              border: Border.all(color: tokens.hairBorder, width: 1),
            ),
            child: Column(
              children: [
                for (var i = 0; i < rows.length; i++) ...[
                  if (i > 0)
                    Divider(
                      height: 1,
                      indent: 12,
                      endIndent: 12,
                      color: tokens.line,
                    ),
                  rows[i],
                ],
              ],
            ),
          ),
        ),
        const SizedBox(height: 28),
        Column(
          children: [
            const HpBrandMark(size: 72),
            const SizedBox(height: 10),
            Text.rich(
              TextSpan(
                text: 'Habits ',
                style: HpType.display(
                  20,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                ),
                children: [
                  TextSpan(
                    text: 'Pen',
                    style: TextStyle(
                      fontWeight: FontWeight.w300,
                      color: tokens.acct,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _AboutRow extends StatelessWidget {
  const _AboutRow({
    required this.icon,
    required this.title,
    required this.subtitle,
    this.trailing,
    this.onTap,
  });

  final HpIconName icon;
  final String title;
  final String subtitle;
  final HpIconName? trailing;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final row = Container(
      constraints: const BoxConstraints(minHeight: 68),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      child: Row(
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              color: tokens.raise,
              shape: BoxShape.circle,
              border: Border.all(color: tokens.hairBorder),
            ),
            alignment: Alignment.center,
            child: HpIcon(icon, size: 20, strokeWidth: 2.0, color: tokens.acct),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: HpType.body(
                    16,
                    weight: FontWeight.w700,
                    color: tokens.ink,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  subtitle,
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
          if (trailing != null) ...[
            const SizedBox(width: 8),
            HpIcon(trailing!, size: 18, strokeWidth: 2.1, color: tokens.off),
          ],
        ],
      ),
    );
    if (onTap == null) return row;
    return HpPress(pressedScale: 0.97, onTap: onTap, child: row);
  }
}
