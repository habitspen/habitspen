import 'dart:async';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import '../data/sync_service.dart';
import 'account_screens.dart';
import 'hp_icons.dart';
import 'hp_skeleton.dart';
import 'hp_theme.dart';

/// Brief Habits Pen greeting shown right after logging in while the first sync
/// pulls down the account's data. Tapping or pressing Back skips straight to Today.
///
/// With [moving], it is the screen shown while a guest's data moves into a
/// new account ("Moving your phone's data to your account…"), and it waits
/// longer for that first sync.
class WelcomeBackScreen extends StatefulWidget {
  const WelcomeBackScreen({
    super.key,
    required this.displayName,
    required this.onDone,
    this.moving = false,
  });

  final String displayName;
  final VoidCallback onDone;
  final bool moving;

  static const movingTitle = "Moving your phone's data to your account…";

  @override
  State<WelcomeBackScreen> createState() => _WelcomeBackScreenState();
}

class _WelcomeBackScreenState extends State<WelcomeBackScreen>
    with SingleTickerProviderStateMixin {
  static const _maxSyncWait = Duration(milliseconds: 2100);
  static const _maxMoveWait = Duration(seconds: 12);

  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1550),
  );
  late final CurvedAnimation _burstAnim = CurvedAnimation(
    parent: _controller,
    curve: const Interval(0.0, 0.76),
  );
  SyncService? _sync;
  Repository? _repo;
  Timer? _capTimer;
  bool _started = false;
  bool _finished = false;
  bool _waitingForSync = false;

  @override
  void initState() {
    super.initState();
    _controller.addStatusListener((status) {
      if (status == AnimationStatus.completed) _onAnimationDone();
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final app = AppScope.maybeOf(context);
    if (_sync != app?.sync) {
      _sync?.removeListener(_onSyncChanged);
      _sync = app?.sync;
      _sync?.addListener(_onSyncChanged);
    }
    if (_repo != app?.repository) {
      _repo?.removeListener(_onRepoChanged);
      _repo = app?.repository;
      _repo?.addListener(_onRepoChanged);
    }
    if (_started) return;
    _started = true;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    if (hpNoMotion(context)) {
      _controller.duration = const Duration(milliseconds: 550);
    }
    _controller.forward();
  }

  void _onRepoChanged() {
    if (mounted) setState(() {});
  }

  void _onSyncChanged() {
    if (!mounted) return;
    if (_waitingForSync && (_sync == null || !_sync!.syncing)) {
      _finish();
      return;
    }
    setState(() {});
  }

  void _onAnimationDone() {
    if (_finished || !mounted) return;
    final sync = _sync;
    if (sync != null && sync.syncing) {
      setState(() => _waitingForSync = true);
      _capTimer ??= Timer(widget.moving ? _maxMoveWait : _maxSyncWait, _finish);
      return;
    }
    _finish();
  }

  void _finish() {
    if (_finished || !mounted) return;
    _finished = true;
    _capTimer?.cancel();
    widget.onDone();
  }

  @override
  void dispose() {
    _capTimer?.cancel();
    _sync?.removeListener(_onSyncChanged);
    _repo?.removeListener(_onRepoChanged);
    _burstAnim.dispose();
    _controller.dispose();
    super.dispose();
  }

  bool get _isFirstLogin => _repo != null && _repo!.habits.isEmpty;

  String _greetingTitle() {
    if (widget.moving) return WelcomeBackScreen.movingTitle;
    final trimmed = widget.displayName.trim();
    final prefix = _isFirstLogin ? 'Welcome' : 'Welcome back';
    if (trimmed.isEmpty) return '$prefix.';
    final first = trimmed.split(RegExp(r'\s+')).first;
    return first.length <= 18 ? '$prefix,\n$first.' : '$prefix.';
  }

  String _subtitle() {
    if (widget.moving) return 'Your habits stay on this phone too.';
    if (_isFirstLogin) return 'Getting things ready.';
    if (_sync?.syncing == true) return 'Downloading your data…';
    return 'Your habits are ready.';
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final title = _greetingTitle();
    final subtitle = _subtitle();
    final sync = _sync;
    final syncing = sync != null && sync.syncing;
    final rows = sync?.downloadedRows ?? 0;

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _finish();
      },
      child: HpBackdrop(
        child: HpSurface(
          background: Colors.transparent,
          child: Scaffold(
            backgroundColor: Colors.transparent,
            body: Semantics(
              button: true,
              label: '$title $subtitle',
              hint: 'Tap to skip',
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: _finish,
                child: SafeArea(
                  child: Center(
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 28),
                      child: AnimatedBuilder(
                        animation: _controller,
                        builder: (context, _) {
                          final v = _controller.value;
                          final leaving =
                              !noMotion &&
                              !_waitingForSync &&
                              v > 0.84 &&
                              (_sync == null || !_sync!.syncing);
                          final leaveT = leaving
                              ? HpCurves.easeIn.transform(
                                  ((v - 0.84) / 0.16).clamp(0.0, 1.0),
                                )
                              : 0.0;
                          final double outerOpacity = (1.0 - leaveT).clamp(
                            0.0,
                            1.0,
                          );
                          final double outerDy = -8.0 * leaveT;
                          final double outerScale = 1.0 + 0.03 * leaveT;

                          final titleT = noMotion || _waitingForSync
                              ? 1.0
                              : HpCurves.easeOut.transform(
                                  ((v - 0.14) / 0.30).clamp(0.0, 1.0),
                                );
                          final subT = noMotion || _waitingForSync
                              ? 1.0
                              : HpCurves.easeOut.transform(
                                  ((v - 0.22) / 0.28).clamp(0.0, 1.0),
                                );

                          return FadeTransition(
                            opacity: AlwaysStoppedAnimation<double>(
                              outerOpacity,
                            ),
                            child: Transform.translate(
                              offset: Offset(0, outerDy),
                              child: Transform.scale(
                                scale: outerScale,
                                child: Column(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    HpAuthSuccessBurst(
                                      progress: _burstAnim,
                                      emblem: const HpBrandMark(size: 84),
                                      emblemSize: 84,
                                      cornerRadius: 21,
                                      noMotion: noMotion,
                                    ),
                                    const SizedBox(height: 12),
                                    FadeTransition(
                                      opacity: AlwaysStoppedAnimation<double>(
                                        titleT,
                                      ),
                                      child: Transform.translate(
                                        offset: Offset(
                                          0,
                                          14.0 * (1.0 - titleT),
                                        ),
                                        child: RepaintBoundary(
                                          child: HpPageTitle(
                                            title,
                                            fontSize: widget.moving ? 30 : 38,
                                            letterSpacing: -1.1,
                                            textAlign: TextAlign.center,
                                          ),
                                        ),
                                      ),
                                    ),
                                    const SizedBox(height: 10),
                                    FadeTransition(
                                      opacity: AlwaysStoppedAnimation<double>(
                                        subT,
                                      ),
                                      child: Transform.translate(
                                        offset: Offset(0, 10.0 * (1.0 - subT)),
                                        child: RepaintBoundary(
                                          child: Text(
                                            subtitle,
                                            textAlign: TextAlign.center,
                                            style: HpType.body(
                                              16,
                                              weight: FontWeight.w500,
                                              color: tokens.mute,
                                            ),
                                          ),
                                        ),
                                      ),
                                    ),
                                    if (syncing) ...[
                                      const SizedBox(height: 24),
                                      Row(
                                        key: const ValueKey(
                                          'hp-welcome-sync-spinner',
                                        ),
                                        mainAxisSize: MainAxisSize.min,
                                        mainAxisAlignment:
                                            MainAxisAlignment.center,
                                        children: [
                                          HpSpinner(
                                            size: 18,
                                            strokeWidth: 2.2,
                                            color: tokens.acc,
                                          ),
                                          if (rows > 0 || _waitingForSync) ...[
                                            const SizedBox(width: 10),
                                            Flexible(
                                              child: HpAnimatedCountText(
                                                count: rows,
                                                animateInitial: true,
                                                format: (n) =>
                                                    '${groupDigits(n)} items downloaded',
                                                zeroText: widget.moving
                                                    ? 'Moving your data…'
                                                    : 'Downloading your data…',
                                                textAlign: TextAlign.center,
                                                style: HpType.body(
                                                  14,
                                                  weight: FontWeight.w600,
                                                  color: tokens.mute,
                                                  tabular: true,
                                                ),
                                              ),
                                            ),
                                          ],
                                        ],
                                      ),
                                      if (_waitingForSync) ...[
                                        const SizedBox(height: 10),
                                        Text(
                                          'Tap anywhere to open while it finishes',
                                          textAlign: TextAlign.center,
                                          style: HpType.body(
                                            14,
                                            weight: FontWeight.w500,
                                            color: tokens.mute.withValues(
                                              alpha: 0.78,
                                            ),
                                          ),
                                        ),
                                      ],
                                    ],
                                  ],
                                ),
                              ),
                            ),
                          );
                        },
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
