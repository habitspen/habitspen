/// Frame timing for profile builds only: every 10 seconds of use it writes
/// how long frames took to logcat (tag `HP_FRAMES`), so smoothness can be
/// measured on a real phone (`adb logcat -s flutter | findstr HP_FRAMES`).
/// Does nothing in release builds and tests.
library;

import 'dart:ui' show FramePhase;

import 'package:flutter/foundation.dart';
import 'package:flutter/scheduler.dart';

/// Starts the logger when this is a profile build.
void startFrameStats() {
  if (!kProfileMode) return;
  SchedulerBinding.instance.addTimingsCallback(_FrameStats().add);
}

class _FrameStats {
  final _build = <int>[];
  final _raster = <int>[];
  final _vsyncStarts = <int>[];
  var _started = DateTime.now();

  /// The screen's nominal display mode rate (may still read 90/120 Hz on
  /// Android 11+ even when Surface.setFrameRate paces the app at 60 Hz).
  static double get _displayHz {
    final views = PlatformDispatcher.instance.views;
    return views.isEmpty ? 60.0 : views.first.display.refreshRate;
  }

  void add(List<FrameTiming> timings) {
    for (final t in timings) {
      _build.add(t.buildDuration.inMicroseconds);
      _raster.add(t.rasterDuration.inMicroseconds);
      _vsyncStarts.add(t.timestampInMicroseconds(FramePhase.vsyncStart));
    }
    if (DateTime.now().difference(_started).inSeconds < 10) return;
    _report();
    _build.clear();
    _raster.clear();
    _vsyncStarts.clear();
    _started = DateTime.now();
  }

  void _report() {
    if (_build.isEmpty) return;
    String ms(int micros) => (micros / 1000).toStringAsFixed(1);
    String line(List<int> values) {
      final sorted = [...values]..sort();
      int at(double q) => sorted[((sorted.length - 1) * q).round()];
      return 'p50 ${ms(at(0.5))} p90 ${ms(at(0.9))} p99 ${ms(at(0.99))} '
          'max ${ms(sorted.last)}';
    }

    final hz = effectiveRefreshRate(_vsyncStarts, _displayHz);
    final budget = frameBudgetMicros(hz);
    var janky = 0;
    for (var i = 0; i < _build.length; i++) {
      if (_build[i] > budget || _raster[i] > budget) janky++;
    }
    debugPrint(
      'HP_FRAMES ${hz.round()} Hz frames ${_build.length} janky $janky | '
      'build ${line(_build)} | raster ${line(_raster)}',
    );
  }
}

/// Derives the app's actual vsync refresh rate from consecutive [vsyncStarts]
/// (microseconds), falling back to [displayHz] when too few consecutive frames
/// were observed. On Android 11+ adaptive panels, `Surface.setFrameRate(60)`
/// paces the app at 60 Hz even when `display.refreshRate` still reports 90/120.
@visibleForTesting
double effectiveRefreshRate(List<int> vsyncStarts, double displayHz) {
  final fallback = displayHz.isFinite && displayHz >= 30 ? displayHz : 60.0;
  final deltas = <int>[];
  for (var i = 1; i < vsyncStarts.length; i++) {
    final dt = vsyncStarts[i] - vsyncStarts[i - 1];
    // Consecutive active frames lie between ~160 Hz (6.2 ms) and ~40 Hz (25 ms).
    if (dt >= 6000 && dt <= 25000) deltas.add(dt);
  }
  if (deltas.length < 5) return fallback;
  deltas.sort();
  // Use the lower quartile (p25) rather than median so occasional dropped
  // frames (e.g. 2x vsync gaps) don't drag a 90 Hz cadence down to 60 Hz.
  final cadenceUs = deltas[(deltas.length * 0.25).floor()];
  final measured = 1000000.0 / cadenceUs;
  for (final nominal in const [60.0, 90.0, 120.0, 144.0]) {
    if ((measured - nominal).abs() <= 3.0) return nominal;
  }
  return (measured * 10).round() / 10.0;
}

/// A frame is janky when building or drawing it took longer than one frame
/// at [hz]: about 11.1 ms at 90 Hz, 8.3 ms at 120 Hz. An unknown rate counts
/// as 60 Hz.
@visibleForTesting
int frameBudgetMicros(double hz) =>
    (1000000 / (hz.isFinite && hz >= 30 ? hz : 60)).floor();
