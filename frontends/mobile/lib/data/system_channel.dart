/// Small things the app asks Android for (`MainActivity.kt`, MethodChannel
/// `"habits/system"`): where the app's files live (was path_provider), the
/// phone's time zone (was flutter_timezone), opening a web page (was
/// url_launcher) and the screen's refresh rate.
library;

import 'package:flutter/services.dart';

/// Lets tests answer the channel's calls instead of Android.
typedef SystemChannelHandler = Future<Object?> Function(
  String method,
  Object? arguments,
);

class SystemChannel {
  static const _channel = MethodChannel('habits/system');

  /// When set (tests), answers every call instead of Android.
  static SystemChannelHandler? testHandler;

  static Future<Object?> _invoke(String method, [Object? arguments]) {
    final hook = testHandler;
    if (hook != null) return hook(method, arguments);
    return _channel.invokeMethod<Object?>(method, arguments);
  }

  /// The app's private files folder (Android's `Context.getFilesDir()`, the
  /// folder path_provider called the application support directory).
  static Future<String> filesDir() async {
    final path = await _invoke('filesDir');
    if (path is String && path.isNotEmpty) return path;
    throw PlatformException(
      code: 'no_files_dir',
      message: "Android didn't say where the app's files are.",
    );
  }

  /// The phone's time zone as an IANA name, such as `Asia/Karachi`.
  static Future<String> timeZone() async {
    final name = await _invoke('timeZone');
    return name is String ? name : '';
  }

  /// Settings › Appearance › High refresh rate: when [on], asks Android for
  /// the screen's fastest mode (90 or 120 Hz); when off, Android picks the
  /// rate as for any app. Never fails: a phone without the channel (tests)
  /// just keeps its rate.
  static Future<void> setHighRefreshRate(bool on) async {
    try {
      await _invoke('setHighRefreshRate', on);
    } catch (_) {}
  }

  /// Settings › Appearance › Lighter effects: asks Android for a steady
  /// 60 Hz (the screen's mode nearest 60), whatever High refresh rate says.
  /// Never fails.
  static Future<void> setSteadyRefreshRate() async {
    try {
      await _invoke('setSteadyRefreshRate');
    } catch (_) {}
  }

  /// Whether Android calls this a low-memory phone (`isLowRamDevice`:
  /// Android Go and phones with about 1 GB of memory or less). False when it
  /// can't tell (tests).
  static Future<bool> isLowRamDevice() async {
    try {
      return await _invoke('isLowRamDevice') == true;
    } catch (_) {
      return false;
    }
  }

  /// Opens [url] in the phone's browser. False when there is no browser.
  static Future<bool> openUrl(Uri url) async =>
      await _invoke('openUrl', url.toString()) == true;
}
