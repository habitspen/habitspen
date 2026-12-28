// Runs around every test file of this folder (Flutter finds it by its name).
import 'dart:async';

import 'package:habits/core/dates.dart';

/// The app's clock stands still at noon of today, unless a test sets it.
///
/// The screens refresh when a new minute begins. With the computer's clock
/// that moment came by itself, in the middle of whichever test was running at
/// :59: one that counts how often the tiles are drawn then counted one more,
/// and failed without a fault (25 December 2026). Now a minute passes only when
/// a test lets it pass.
Future<void> testExecutable(FutureOr<void> Function() testMain) async {
  final today = DateTime.now();
  clock = () => DateTime(today.year, today.month, today.day, 12);
  await testMain();
}
