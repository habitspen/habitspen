import 'dart:async';
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';

import 'app_controller.dart';
import 'data/api_client.dart';
import 'data/local_db.dart';
import 'data/reminders.dart';
import 'data/repository.dart';
import 'data/system_channel.dart';
import 'ui/frame_stats.dart';
import 'ui/home_shell.dart';
import 'ui/hp_theme.dart';
import 'ui/launch_intro.dart';
import 'ui/lock_screen.dart';
import 'ui/login_screen.dart';
import 'ui/welcome_back_screen.dart';
import 'ui/welcome_screen.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  LicenseRegistry.addLicense(() async* {
    final outfit = await rootBundle.loadString('assets/fonts/Outfit-OFL.txt');
    yield LicenseEntryWithLineBreaks(['Outfit'], outfit);
    final urbanist = await rootBundle.loadString(
      'assets/fonts/Urbanist-OFL.txt',
    );
    yield LicenseEntryWithLineBreaks(['Urbanist'], urbanist);
  });
  // Draw behind the status and navigation bars.
  SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  SystemChrome.setSystemUIOverlayStyle(hpSystemOverlay);

  startFrameStats();
  final folder = await SystemChannel.filesDir();
  // Reminders start after the first frame (below): decoding the time zone
  // database and setting up notifications needn't delay the app's start.
  final reminders = Reminders();

  final controller = AppController(
    repository: Repository(LocalDb.open('$folder/habits.db')),
    api: ApiClient(),
    reminders: reminders,
  );
  await controller.start();
  SystemChrome.setSystemUIOverlayStyle(
    hpSystemOverlayFor(controller.activeTheme),
  );

  final introDone = Completer<void>();
  runApp(
    HabitsApp(
      controller: controller,
      launchIntro: true,
      onIntroDone: () {
        if (!introDone.isCompleted) introDone.complete();
      },
    ),
  );
  // Defer timezone decoding and reminder scheduling until after the launch
  // intro finishes so nothing competes with the cold-start animation.
  unawaited(() async {
    await introDone.future.timeout(
      const Duration(seconds: 3),
      onTimeout: () {},
    );
    try {
      await Reminders.preloadTimeZones();
    } catch (error) {
      debugPrint('Time zones decoded on the main isolate instead: $error');
    }
    await reminders.init();
  }());
}

class HabitsApp extends StatefulWidget {
  const HabitsApp({
    super.key,
    required this.controller,
    this.launchIntro = false,
    this.onIntroDone,
  });

  final AppController controller;

  /// Play the short logo animation after Android's splash screen (a real
  /// cold start; tests build the app without it).
  final bool launchIntro;

  /// Called once [HpLaunchIntro] completes.
  final VoidCallback? onIntroDone;

  @override
  State<HabitsApp> createState() => _HabitsAppState();
}

class _HabitsAppState extends State<HabitsApp>
    with WidgetsBindingObserver, SingleTickerProviderStateMixin {
  final _navigator = GlobalKey<NavigatorState>();
  final _themeBoundary = GlobalKey();
  late AppMode _mode;
  late HpThemeId _shownTheme;
  late HpAccentId _shownAccent;
  late final AnimationController _themeFade = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 360),
    value: 1.0,
  );
  ui.Image? _themeSnapshot;
  double _snapshotRatio = 1.0;
  bool _capturePending = false;
  late bool _showIntro = widget.launchIntro;
  late final ValueNotifier<double> _introReveal = ValueNotifier<double>(
    widget.launchIntro ? 0.0 : 1.0,
  );

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _mode = widget.controller.mode;
    _shownTheme = widget.controller.activeTheme;
    _shownAccent = widget.controller.activeAccent;
    _themeFade.addStatusListener(_onThemeFadeStatus);
    widget.controller.addListener(_onControllerChanged);
    HpScreenSnapshot.boundary = _themeBoundary;
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    if (HpScreenSnapshot.boundary == _themeBoundary) {
      HpScreenSnapshot.boundary = null;
    }
    widget.controller.removeListener(_onControllerChanged);
    _themeFade.removeStatusListener(_onThemeFadeStatus);
    _themeFade.dispose();
    _introReveal.dispose();
    _disposeSnapshot();
    super.dispose();
  }

  void _disposeSnapshot() {
    _themeSnapshot?.dispose();
    _themeSnapshot = null;
  }

  void _onThemeFadeStatus(AnimationStatus status) {
    if (status == AnimationStatus.completed && _themeSnapshot != null) {
      setState(_disposeSnapshot);
    }
  }

  /// Android is short of memory (weak phones with 2–3 GB of RAM): give back
  /// what can be worked out again, so Android is less likely to close the
  /// app in the background. Flutter empties its own image cache itself.
  @override
  void didHaveMemoryPressure() {
    widget.controller.repository.trimMemory();
  }

  /// Intercepts Android system Back while the app is locked so it never pops
  /// underlying routes or sheets behind [LockScreen].
  @override
  Future<bool> didPopRoute() async {
    if (widget.controller.inApp && widget.controller.locked) {
      return true;
    }
    return false;
  }

  void _onControllerChanged() {
    _closePagesOnSignOut();
    _syncAppearance();
  }

  /// Pages opened on top of the tabs (a group of Settings, a habit) belong
  /// to the account or guest: signing out (or in), starting as a guest,
  /// deleting the account or guest data, or a session the server ended
  /// closes them, so the sign-in screen isn't left beneath them. After the
  /// frame, so a sheet that signed out closes itself first.
  void _closePagesOnSignOut() {
    if (widget.controller.mode == _mode) return;
    _mode = widget.controller.mode;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _navigator.currentState?.popUntil((route) => route.isFirst);
    });
  }

  /// Captures the current screen into a single GPU texture and smoothly
  /// cross-dissolves to the newly selected theme or accent colour, so every
  /// surface (including Liquid Glass glows) shifts in one frame with zero
  /// mid-fade pop or multi-frame rebuild stutter.
  void _syncAppearance() {
    final c = widget.controller;
    if (c.activeTheme == _shownTheme && c.activeAccent == _shownAccent) return;
    final disableAnimations = WidgetsBinding
        .instance
        .platformDispatcher
        .accessibilityFeatures
        .disableAnimations;
    if (disableAnimations) {
      _capturePending = false;
      _themeFade.value = 1.0;
      setState(() {
        _disposeSnapshot();
        _shownTheme = c.activeTheme;
        _shownAccent = c.activeAccent;
      });
      SystemChrome.setSystemUIOverlayStyle(hpSystemOverlayFor(_shownTheme));
      return;
    }

    final boundary =
        _themeBoundary.currentContext?.findRenderObject()
            as RenderRepaintBoundary?;
    if (boundary != null && boundary.hasSize && !boundary.debugNeedsPaint) {
      _captureAndSwitch(boundary);
      return;
    }
    if (_capturePending) return;
    _capturePending = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _capturePending = false;
      if (!mounted) return;
      final cNow = widget.controller;
      if (cNow.activeTheme == _shownTheme &&
          cNow.activeAccent == _shownAccent) {
        return;
      }
      final b =
          _themeBoundary.currentContext?.findRenderObject()
              as RenderRepaintBoundary?;
      if (b != null && b.hasSize && !b.debugNeedsPaint) {
        _captureAndSwitch(b);
      } else {
        setState(() {
          _disposeSnapshot();
          _shownTheme = cNow.activeTheme;
          _shownAccent = cNow.activeAccent;
        });
        SystemChrome.setSystemUIOverlayStyle(hpSystemOverlayFor(_shownTheme));
      }
    });
  }

  void _captureAndSwitch(RenderRepaintBoundary boundary) {
    final c = widget.controller;
    final ratio =
        MediaQuery.maybeDevicePixelRatioOf(context) ??
        WidgetsBinding.instance.platformDispatcher.views.first.devicePixelRatio;
    ui.Image? captured;
    try {
      captured = boundary.toImageSync(pixelRatio: ratio);
    } catch (_) {
      captured = null;
    }
    setState(() {
      _disposeSnapshot();
      _themeSnapshot = captured;
      _snapshotRatio = ratio;
      _shownTheme = c.activeTheme;
      _shownAccent = c.activeAccent;
    });
    SystemChrome.setSystemUIOverlayStyle(hpSystemOverlayFor(_shownTheme));
    if (captured != null) {
      _themeFade.duration = c.reduceMotion
          ? const Duration(milliseconds: 120)
          : const Duration(milliseconds: 360);
      _themeFade.forward(from: 0.0);
    }
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    final dissolveActive = _themeSnapshot != null;
    return AppScope(
      controller: controller,
      child: ListenableBuilder(
        listenable: controller,
        builder: (context, _) => MaterialApp(
          navigatorKey: _navigator,
          title: 'Habits Pen',
          debugShowCheckedModeBanner: false,
          theme: hpThemeData(_shownTheme, accent: _shownAccent),
          themeAnimationDuration: dissolveActive
              ? Duration.zero
              : (controller.reduceMotion
                    ? const Duration(milliseconds: 120)
                    : const Duration(milliseconds: 360)),
          themeAnimationCurve: Curves.easeInOutCubic,
          builder: (context, child) => HpMotionScope(
            reduceMotion: controller.reduceMotion,
            celebrations: controller.celebrationsEnabled,
            haptics: controller.hapticsEnabled,
            child: RepaintBoundary(
              key: _themeBoundary,
              child: Stack(
                fit: StackFit.expand,
                children: [
                  ValueListenableBuilder<double>(
                    valueListenable: _introReveal,
                    builder: (context, reveal, inner) {
                      final scale =
                          controller.reduceMotion ||
                              !_showIntro ||
                              reveal >= 1.0
                          ? 1.0
                          : 0.985 + 0.015 * reveal;
                      return Transform.scale(scale: scale, child: inner);
                    },
                    child: RepaintBoundary(
                      child: HpBackdrop(
                        child: LockGate(controller: controller, child: child!),
                      ),
                    ),
                  ),
                  if (_themeSnapshot != null)
                    Positioned.fill(
                      child: IgnorePointer(
                        key: const ValueKey('hp-theme-dissolve'),
                        child: _ThemeDissolveOverlay(
                          image: _themeSnapshot!,
                          pixelRatio: _snapshotRatio,
                          animation: _themeFade,
                        ),
                      ),
                    ),
                  if (_showIntro)
                    Positioned.fill(
                      child: HpLaunchIntro(
                        reduceMotion: controller.reduceMotion,
                        onRevealProgress: (p) => _introReveal.value = p,
                        onDone: () {
                          setState(() => _showIntro = false);
                          widget.onIntroDone?.call();
                        },
                      ),
                    ),
                ],
              ),
            ),
          ),
          // A different key per state, so signing in or out starts from a clean screen.
          home: AnimatedSwitcher(
            duration: controller.reduceMotion
                ? Duration.zero
                : const Duration(milliseconds: 420),
            reverseDuration: controller.reduceMotion
                ? Duration.zero
                : const Duration(milliseconds: 260),
            layoutBuilder: (currentChild, previousChildren) => Stack(
              fit: StackFit.expand,
              children: [...previousChildren, ?currentChild],
            ),
            transitionBuilder: (child, animation) {
              if (controller.reduceMotion ||
                  MediaQuery.disableAnimationsOf(context)) {
                return child;
              }
              return _RootSwitchTransition(
                animation: animation,
                homeEntrance: child.key == const ValueKey('home'),
                child: child,
              );
            },
            child: !controller.inApp
                ? controller.showWelcome
                      ? const WelcomeScreen(key: ValueKey('start'))
                      : const LoginScreen(key: ValueKey('login'))
                : controller.showWelcomeBack
                ? WelcomeBackScreen(
                    key: const ValueKey('welcome'),
                    displayName: controller.displayName,
                    moving: controller.movingGuestData,
                    onDone: controller.dismissWelcomeBack,
                  )
                : const HomeShell(key: ValueKey('home')),
          ),
        ),
      ),
    );
  }
}

/// Owns and disposes the [CurvedAnimation]s used by [HabitsApp]'s root
/// [AnimatedSwitcher], so unrelated [AppController] rebuilds never allocate or
/// leak fresh animation listeners.
class _RootSwitchTransition extends StatefulWidget {
  const _RootSwitchTransition({
    required this.animation,
    required this.homeEntrance,
    required this.child,
  });

  final Animation<double> animation;
  final bool homeEntrance;
  final Widget child;

  @override
  State<_RootSwitchTransition> createState() => _RootSwitchTransitionState();
}

class _RootSwitchTransitionState extends State<_RootSwitchTransition> {
  static final _homeSlideTween = Tween<Offset>(
    begin: const Offset(0, 0.035),
    end: Offset.zero,
  );
  static final _homeScaleTween = Tween<double>(begin: 0.975, end: 1.0);
  static final _defaultScaleTween = Tween<double>(begin: 0.96, end: 1.0);

  late CurvedAnimation _homeFade;
  late CurvedAnimation _homeMotion;
  late CurvedAnimation _defaultScaleCurve;

  @override
  void initState() {
    super.initState();
    _initCurves();
  }

  void _initCurves() {
    _homeFade = CurvedAnimation(
      parent: widget.animation,
      curve: const Interval(0.10, 1.0, curve: Curves.easeOutCubic),
    );
    _homeMotion = CurvedAnimation(
      parent: widget.animation,
      curve: HpCurves.easeOut,
    );
    _defaultScaleCurve = CurvedAnimation(
      parent: widget.animation,
      curve: Curves.easeInOutCubic,
    );
  }

  void _disposeCurves() {
    _homeFade.dispose();
    _homeMotion.dispose();
    _defaultScaleCurve.dispose();
  }

  @override
  void didUpdateWidget(covariant _RootSwitchTransition oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.animation != widget.animation) {
      _disposeCurves();
      _initCurves();
    }
  }

  @override
  void dispose() {
    _disposeCurves();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (widget.homeEntrance &&
        widget.animation.status != AnimationStatus.reverse) {
      return RepaintBoundary(
        child: FadeTransition(
          opacity: _homeFade,
          child: SlideTransition(
            position: _homeSlideTween.animate(_homeMotion),
            child: ScaleTransition(
              scale: _homeScaleTween.animate(_homeMotion),
              child: widget.child,
            ),
          ),
        ),
      );
    }
    return RepaintBoundary(
      child: FadeTransition(
        opacity: widget.animation,
        child: ScaleTransition(
          scale: _defaultScaleTween.animate(_defaultScaleCurve),
          child: widget.child,
        ),
      ),
    );
  }
}

/// Fades a single captured frame of the previous theme/accent out over the
/// newly switched theme as one GPU quad per frame.
class _ThemeDissolveOverlay extends StatelessWidget {
  const _ThemeDissolveOverlay({
    required this.image,
    required this.pixelRatio,
    required this.animation,
  });

  final ui.Image image;
  final double pixelRatio;
  final Animation<double> animation;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
    animation: animation,
    builder: (context, _) {
      final opacity = (1.0 - Curves.easeInOutCubic.transform(animation.value))
          .clamp(0.0, 1.0);
      return CustomPaint(
        painter: _SnapshotPainter(
          image: image,
          pixelRatio: pixelRatio,
          opacity: opacity,
        ),
      );
    },
  );
}

class _SnapshotPainter extends CustomPainter {
  const _SnapshotPainter({
    required this.image,
    required this.pixelRatio,
    required this.opacity,
  });

  final ui.Image image;
  final double pixelRatio;
  final double opacity;

  @override
  void paint(Canvas canvas, Size size) {
    if (opacity <= 0.001) return;
    canvas.drawImageRect(
      image,
      Offset.zero & Size(image.width.toDouble(), image.height.toDouble()),
      Offset.zero & Size(image.width / pixelRatio, image.height / pixelRatio),
      Paint()
        ..filterQuality = FilterQuality.low
        ..color = Color.fromRGBO(0, 0, 0, opacity),
    );
  }

  @override
  bool shouldRepaint(_SnapshotPainter old) =>
      old.image != image ||
      old.opacity != opacity ||
      old.pixelRatio != pixelRatio;
}
