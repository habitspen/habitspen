import 'package:flutter/material.dart';

import '../app_controller.dart';
import 'account_screens.dart';
import 'hp_theme.dart';
import 'login_screen.dart';

/// First screen on a fresh install or after signing out (T6): two equal
/// choices, using the app without an account (a guest, data on this phone
/// only) or logging in / signing up.
class WelcomeScreen extends StatelessWidget {
  const WelcomeScreen({super.key});

  static const guestLabel = 'Start without an account';
  static const accountLabel = 'Log in / Sign up';
  static const phoneOnlyLine =
      'Without an account, your habits stay on this phone only.';

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.of(context);
    final notice = app.notice;
    return HpAuthScaffold(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const HpPageTitle('One small habit a day.', fontSize: 42),
          const SizedBox(height: 10),
          Text(
            'Track habits, routines and a journal. Start now, or use your account.',
            style: HpType.body(
              17,
              weight: FontWeight.w400,
              color: tokens.mute,
              height: 1.4,
            ),
          ),
          HpAuthMessage(note: notice),
          const SizedBox(height: 36),
          HpMainButton(
            key: const ValueKey('hp-welcome-guest'),
            label: guestLabel,
            onPressed: app.startGuest,
          ),
          const SizedBox(height: 12),
          HpMainButton(
            key: const ValueKey('hp-welcome-login'),
            label: accountLabel,
            onPressed: () => Navigator.of(context).push<void>(
              MaterialPageRoute(
                settings: const RouteSettings(name: loginRouteName),
                builder: (_) => const LoginScreen(showBack: true),
              ),
            ),
          ),
          const SizedBox(height: 18),
          Text(
            phoneOnlyLine,
            textAlign: TextAlign.center,
            style: HpType.body(
              15,
              weight: FontWeight.w500,
              color: tokens.mute,
              height: 1.45,
            ),
          ),
        ],
      ),
    );
  }
}
