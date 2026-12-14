/// Platform feedback channel for Habits Pen on Android: plays the bundled
/// routine reminder sounds (`res/raw/hp_*.wav`) and buzzes the exact vibration
/// patterns (`VibrationEffect.createWaveform`) in the routine editor, plus
/// tick haptics gated by the user's Settings › Appearance › Haptics switch.
library;

import 'package:flutter/services.dart';

/// Optional test hook so widget tests can inspect sound/vibration previews
/// without invoking Android platform channels.
typedef FeedbackCallHandler = Future<Object?> Function(
  String method,
  Object? arguments,
);

class DeviceFeedback {
  static const _channel = MethodChannel('habits/feedback');

  /// When set in tests, intercepts all channel calls instead of talking to Android.
  static FeedbackCallHandler? testHandler;

  static Future<Object?> _invoke(String method, [Object? arguments]) async {
    final hook = testHandler;
    if (hook != null) return hook(method, arguments);
    try {
      return await _channel.invokeMethod<Object?>(method, arguments);
    } on MissingPluginException {
      return null;
    } on PlatformException {
      return null;
    }
  }

  /// Plays the bundled audio file for [soundId] (`sunrise`, `chime`,
  /// `soft_bell`, `marimba`). Returns immediately for `silent`.
  static Future<void> playSoundPreview(String soundId) async {
    if (soundId == 'silent') {
      await stopSoundPreview();
      return;
    }
    await _invoke('playSound', soundId);
  }

  /// Stops any currently playing preview sound.
  static Future<void> stopSoundPreview() async {
    await _invoke('stopSound');
  }

  /// Buzzes a custom on/off millisecond [pattern] (e.g. Heartbeat `[120, 80, 220]`).
  static Future<void> vibratePattern(List<int> pattern) async {
    if (pattern.isEmpty) return;
    await _invoke('vibratePattern', pattern);
  }

  /// Light haptic tick when logging a habit (skipped when [enabled] is false).
  static void tick({required bool enabled}) {
    if (!enabled) return;
    HapticFeedback.lightImpact();
  }

  /// Medium haptic impact when marking an Avoid habit Slip.
  static void slip({required bool enabled}) {
    if (!enabled) return;
    HapticFeedback.mediumImpact();
  }

  /// Heavier haptic impact when today reaches 100% (skipped when [enabled] is false).
  static void celebrate({required bool enabled}) {
    if (!enabled) return;
    HapticFeedback.heavyImpact();
  }
}
