import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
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

  runApp(HabitsApp(controller: controller));
  WidgetsBinding.instance.addPostFrameCallback((_) async {
    try {
      await Reminders.preloadTimeZones();
    } catch (error) {
      debugPrint('Time zones decoded on the main isolate instead: $error');
    }
    await reminders.init();
  });
}

class HabitsApp extends StatefulWidget {
  const HabitsApp({super.key, required this.controller});

  final AppController controller;

  @override
  State<HabitsApp> createState() => _HabitsAppState();
}

class _HabitsAppState extends State<HabitsApp> with WidgetsBindingObserver {
  final _navigator = GlobalKey<NavigatorState>();
  late AppMode _mode;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _mode = widget.controller.mode;
    widget.controller.addListener(_closePagesOnSignOut);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    widget.controller.removeListener(_closePagesOnSignOut);
    super.dispose();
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

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    return AppScope(
      controller: controller,
      child: ListenableBuilder(
        listenable: controller,
        builder: (context, _) => MaterialApp(
          navigatorKey: _navigator,
          title: 'Habits Pen',
          debugShowCheckedModeBanner: false,
          theme: hpThemeData(controller.activeTheme),
          builder: (context, child) => HpMotionScope(
            reduceMotion: controller.reduceMotion,
            celebrations: controller.celebrationsEnabled,
            haptics: controller.hapticsEnabled,
            child: HpBackdrop(
              child: LockGate(controller: controller, child: child!),
            ),
          ),
          // A different key per state, so signing in or out starts from a clean screen.
          home: AnimatedSwitcher(
            duration: controller.reduceMotion
                ? Duration.zero
                : const Duration(milliseconds: 240),
            switchInCurve: HpCurves.easeOut,
            switchOutCurve: HpCurves.easeIn,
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
