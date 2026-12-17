/// Watches how smoothly the app draws on this phone, and turns on Settings ›
/// Appearance › Lighter effects when the phone can't keep up (owner,
/// 17 Dec 2026: "automatic, with a switch to undo").
///
/// Frames only arrive while something moves (a scroll, a swipe, a sheet), so
/// every frame it sees is one the person watched. It judges them in windows
/// of [SmoothnessWatch.windowFrames]: a window is struggling when more than
/// a quarter of its frames were late (building or drawing took longer than
/// one frame at the screen's rate) or when drawing a typical frame (the
/// median) took longer than a frame. Two struggling windows among the last
/// three turn Lighter effects on, once. One slow moment (the first open of a
/// screen) never does: that is one window at most.
///
/// It runs only in release and profile builds (debug builds are slow on
/// every phone), only while the setting is still automatic, and ignores the
/// first seconds after the start (the launch animation, first frames).
library;

import 'dart:ui' show FrameTiming, PlatformDispatcher;

import 'package:flutter/scheduler.dart';

class SmoothnessWatch {
  SmoothnessWatch({
    required this.onStruggling,
    required this.stillWatching,
    double Function()? refreshRate,
    DateTime Function()? now,
  }) : _refreshRate = refreshRate ?? _screenRate,
       _now = now ?? DateTime.now;

  /// Turns Lighter effects on (`AppController.autoLighterEffects`).
  final void Function() onStruggling;

  /// False once the person has chosen in Settings (or it is on already):
  /// the watch then stops.
  final bool Function() stillWatching;

  final double Function() _refreshRate;
  final DateTime Function() _now;

  static const windowFrames = 90;
  static const lateShare = 0.25;
  static const settle = Duration(seconds: 3);

  DateTime? _startedAt;
  bool _listening = false;

  /// It turned Lighter effects on, or the person chose: it never judges
  /// again.
  bool _finished = false;
  final _build = <int>[];
  final _raster = <int>[];
  final _verdicts = <bool>[];

  /// Starts listening to the frame timings Flutter reports.
  void start() {
    if (_listening || _finished) return;
    _startedAt = _now();
    _listening = true;
    SchedulerBinding.instance.addTimingsCallback(_onTimings);
  }

  void stop() {
    _finished = true;
    if (!_listening) return;
    _listening = false;
    SchedulerBinding.instance.removeTimingsCallback(_onTimings);
  }

  void _onTimings(List<FrameTiming> timings) {
    addFrames([
      for (final t in timings)
        (t.buildDuration.inMicroseconds, t.rasterDuration.inMicroseconds),
    ]);
  }

  /// Takes frames' (build, raster) times in microseconds (tests feed it
  /// directly). Returns true when this call turned Lighter effects on.
  bool addFrames(List<(int, int)> frames) {
    if (_finished) return false;
    final started = _startedAt ??= _now();
    if (_now().difference(started) < settle) return false;
    for (final (build, raster) in frames) {
      _build.add(build);
      _raster.add(raster);
      if (_build.length < windowFrames) continue;
      if (!stillWatching()) {
        stop();
        return false;
      }
      _verdicts.add(_struggling());
      _build.clear();
      _raster.clear();
      if (_verdicts.length > 3) _verdicts.removeAt(0);
      if (_verdicts.where((v) => v).length >= 2) {
        stop();
        onStruggling();
        return true;
      }
    }
    return false;
  }

  bool _struggling() {
    final rate = _refreshRate();
    final budget = (1000000 / (rate.isFinite && rate >= 30 ? rate : 60))
        .floor();
    var late = 0;
    for (var i = 0; i < _build.length; i++) {
      if (_build[i] > budget || _raster[i] > budget) late++;
    }
    final sorted = [..._raster]..sort();
    final medianRaster = sorted[sorted.length ~/ 2];
    return late > _build.length * lateShare || medianRaster > budget;
  }

  static double _screenRate() {
    final views = PlatformDispatcher.instance.views;
    return views.isEmpty ? 60.0 : views.first.display.refreshRate;
  }
}
