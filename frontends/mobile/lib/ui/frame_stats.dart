/// Frame timing for profile builds only: every 10 seconds of use it writes
/// how long frames took to logcat (tag `HP_FRAMES`), so smoothness can be
/// measured on a real phone (`adb logcat -s flutter | findstr HP_FRAMES`).
/// Does nothing in release builds and tests.
library;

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
  var _started = DateTime.now();

  /// The screen's refresh rate (Pixel 7: 90 Hz; many phones 120 Hz).
  static double get _hz {
    final views = PlatformDispatcher.instance.views;
    return views.isEmpty ? 60.0 : views.first.display.refreshRate;
  }

  void add(List<FrameTiming> timings) {
    for (final t in timings) {
      _build.add(t.buildDuration.inMicroseconds);
      _raster.add(t.rasterDuration.inMicroseconds);
    }
    if (DateTime.now().difference(_started).inSeconds < 10) return;
    _report();
    _build.clear();
    _raster.clear();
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

    final hz = _hz;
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

/// A frame is janky when building or drawing it took longer than one frame
/// at [hz]: about 11.1 ms at 90 Hz, 8.3 ms at 120 Hz. An unknown rate counts
/// as 60 Hz.
@visibleForTesting
int frameBudgetMicros(double hz) =>
    (1000000 / (hz.isFinite && hz >= 30 ? hz : 60)).floor();
