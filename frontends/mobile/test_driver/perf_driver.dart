/// Host side of `integration_test/walkthrough_test.dart`: writes what the
/// walk-through measured to `build/perf/<HP_WALK_NAME>.json`.
library;

import 'dart:convert';
import 'dart:io';

import 'package:integration_test/integration_test_driver.dart';

Future<void> main() => integrationDriver(
  responseDataCallback: (data) async {
    final name = Platform.environment['HP_WALK_NAME'] ?? 'walkthrough';
    final file = File('build/perf/$name.json');
    await file.create(recursive: true);
    await file.writeAsString(const JsonEncoder.withIndent('  ').convert(data));
  },
);
