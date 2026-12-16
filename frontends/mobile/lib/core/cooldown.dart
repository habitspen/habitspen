import 'dart:async';
import 'dart:math' as math;

import 'dates.dart';

/// Compact live timer for buttons: "60s", "1m 01s", "1h 02m 05s".
String formatCountdown(int seconds) {
  final s = seconds < 0 ? 0 : seconds;
  if (s <= 60) return '${s}s';
  final h = s ~/ 3600;
  final m = (s % 3600) ~/ 60;
  final rem = s % 60;
  String two(int n) => n.toString().padLeft(2, '0');
  if (h > 0) return '${h}h ${two(m)}m ${two(rem)}s';
  return '${m}m ${two(rem)}s';
}

/// Natural live timer for error sentences: "45 seconds", "1m 30s".
String formatCountdownWords(int seconds) {
  final s = seconds < 0 ? 0 : seconds;
  if (s <= 1) return '1 second';
  if (s < 60) return '$s seconds';
  return formatCountdown(s);
}

final _tryAgainPattern = RegExp(
  r'\bTry again in (?:about )?[^.]+\.?',
  caseSensitive: false,
);
final _waitMomentPattern = RegExp(
  r'\bWait a moment and try again\.?',
  caseSensitive: false,
);

/// Replaces a static server wait ("Try again in 1 minute.") with a live
/// ticking countdown while leaving calendar-date refusals untouched.
String formatRateLimitMessage(String message, int remainingSeconds) {
  if (remainingSeconds <= 0) return 'You can try again now.';
  final live = 'Try again in ${formatCountdownWords(remainingSeconds)}.';
  if (_tryAgainPattern.hasMatch(message)) {
    return message.replaceFirst(_tryAgainPattern, live);
  }
  if (_waitMomentPattern.hasMatch(message)) {
    return message.replaceFirst(_waitMomentPattern, live);
  }
  return message;
}

/// Deadline-based countdown timer driven by [clock] so backgrounding the app
/// never freezes or drifts the remaining time.
class DeadlineCooldown {
  DeadlineCooldown({required this.onTick});

  final void Function() onTick;
  DateTime? _startedAt;
  Timer? _timer;
  int _totalSeconds = 0;
  int _elapsedTicks = 0;
  int _seconds = 0;
  bool _expired = false;
  String? baseMessage;

  int get seconds => _seconds;
  bool get active => _seconds > 0;
  bool get expired => _expired;

  void start(int durationSeconds, {String? message}) {
    _timer?.cancel();
    if (message != null) baseMessage = message;
    if (durationSeconds <= 0) {
      _startedAt = null;
      _totalSeconds = 0;
      _elapsedTicks = 0;
      _seconds = 0;
      _expired = false;
      onTick();
      return;
    }
    _startedAt = clock();
    _totalSeconds = durationSeconds;
    _elapsedTicks = 0;
    _seconds = durationSeconds;
    _expired = false;
    onTick();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      _elapsedTicks++;
      sync();
    });
  }

  void sync() {
    final started = _startedAt;
    if (started == null) return;
    final wallMs = clock().difference(started).inMilliseconds;
    final wallSeconds = wallMs <= 0 ? 0 : wallMs ~/ 1000;
    final elapsed = math.max(_elapsedTicks, wallSeconds);
    final left = math.max(0, _totalSeconds - elapsed);
    if (left <= 0) {
      _timer?.cancel();
      _timer = null;
      _startedAt = null;
      _totalSeconds = 0;
      _elapsedTicks = 0;
      _seconds = 0;
      _expired = true;
      onTick();
      return;
    }
    if (left != _seconds) {
      _seconds = left;
      onTick();
    }
  }

  void clear() {
    _timer?.cancel();
    _timer = null;
    _startedAt = null;
    _totalSeconds = 0;
    _elapsedTicks = 0;
    _seconds = 0;
    _expired = false;
    baseMessage = null;
  }

  void dispose() {
    _timer?.cancel();
    _timer = null;
  }
}
