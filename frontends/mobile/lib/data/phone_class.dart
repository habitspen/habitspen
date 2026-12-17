// Is this phone weaker than a Samsung Galaxy A15? (owner, 17 Dec 2026:
// Lighter effects is on by default on such phones, and off on the A15 and
// anything faster, whatever the theme.)
//
// Two signals, checked once after the app has settled:
// - memory: Android's low-memory flag, or less than [weakMemoryBytes] (the
//   A15's 4 GB reports about 3.75 GB, a 3 GB phone about 2.8 GB);
// - speed: [speedTestMicros], a fixed piece of Dart work like the app's own
//   (lists, maps, sorting, doubles), timed on a background isolate so it
//   never holds up a frame. Slower than [a15SpeedMicros] × [slowerFactor]
//   is weaker.
// While Power saving is on the phone runs slower than it is, so the check
// waits for a later start.

import 'dart:isolate';

import 'system_channel.dart';

/// Memory below this (bytes Android lets apps use) is weaker than an A15.
const weakMemoryBytes = 3200 * 1024 * 1024;

/// [speedTestMicros] on the Galaxy A15 (13.6–14.2 ms in a profile build,
/// Power saving off; 17 Dec 2026).
const a15SpeedMicros = 14000;

/// How much slower than [a15SpeedMicros] counts as a weaker phone: enough
/// margin that an A15 on a busy moment never lands there.
const slowerFactor = 1.4;

enum PhoneVerdict {
  /// Weaker than an A15: Lighter effects on by default.
  weaker,

  /// An A15 or faster: effects stay as they are.
  notWeaker,

  /// Can't tell now (Power saving on, or no answer): ask again next start.
  unknown,
}

/// The verdict for [facts] and a measured [speedMicros] (null: not
/// measured, e.g. memory alone decided).
PhoneVerdict judgePhone(PhoneFacts? facts, int? speedMicros) {
  if (facts == null) return PhoneVerdict.unknown;
  if (facts.lowRam) return PhoneVerdict.weaker;
  if (facts.totalMemory > 0 && facts.totalMemory < weakMemoryBytes) {
    return PhoneVerdict.weaker;
  }
  if (facts.powerSave || speedMicros == null) return PhoneVerdict.unknown;
  return speedMicros > a15SpeedMicros * slowerFactor
      ? PhoneVerdict.weaker
      : PhoneVerdict.notWeaker;
}

/// Asks Android about the phone and, when memory doesn't decide, times
/// [speedTestMicros] on a background isolate.
Future<({PhoneVerdict verdict, int? speedMicros})> checkPhone() async {
  final facts = await SystemChannel.phoneFacts();
  final quick = judgePhone(facts, null);
  if (facts == null || quick == PhoneVerdict.weaker || facts.powerSave) {
    return (verdict: quick, speedMicros: null);
  }
  final micros = await Isolate.run(speedTestMicros);
  return (verdict: judgePhone(facts, micros), speedMicros: micros);
}

/// Runs a fixed workload [rounds] times and returns the fastest round in
/// microseconds. The fastest, because Android first puts a new thread on a
/// slow core and moves it to a fast one once it keeps busy.
int speedTestMicros({int rounds = 6}) {
  var best = 1 << 62;
  var sink = 0;
  for (var r = 0; r < rounds; r++) {
    final watch = Stopwatch()..start();
    sink ^= _work(r);
    watch.stop();
    if (watch.elapsedMicroseconds < best) best = watch.elapsedMicroseconds;
  }
  // Keeps the work from being optimised away.
  if (sink == 42) best += 1;
  return best;
}

int _work(int seed) {
  var x = 12345 + seed;
  int next() => x = (x * 1103515245 + 12345) & 0x7fffffff;

  // A year of "days" per habit, like the app's history and scores.
  final days = <String, List<double>>{};
  for (var h = 0; h < 14; h++) {
    days['habit-$h'] = [for (var d = 0; d < 365; d++) (next() % 100) / 100.0];
  }
  var total = 0.0;
  for (final entry in days.entries) {
    var streak = 0;
    for (final v in entry.value) {
      streak = v > 0.5 ? streak + 1 : 0;
      total += v * 0.75 + streak * 0.01;
    }
  }
  final list = [for (var i = 0; i < 7000; i++) next()]..sort();
  final words = <String, int>{};
  for (var i = 0; i < 1400; i++) {
    final key = 'k${list[i] % 997}';
    words[key] = (words[key] ?? 0) + 1;
  }
  return total.toInt() ^ list[list.length ~/ 2] ^ words.length;
}
