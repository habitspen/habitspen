/// Host side of `integration_test/walkthrough_test.dart`: writes what the
/// walk-through measured to `build/perf/<HP_WALK_NAME>.json` (and any
/// timelines it recorded, HP_TRACE, beside it).
library;

import 'dart:convert';
import 'dart:io';

import 'package:integration_test/integration_test_driver.dart';

Future<void> main() => integrationDriver(
  responseDataCallback: (data) async {
    final name = Platform.environment['HP_WALK_NAME'] ?? 'walkthrough';
    final results = {...?data};
    // Timelines (HP_TRACE) go to their own files: they are large.
    for (final key in [...results.keys]) {
      if (!key.startsWith('timeline_')) continue;
      final action = key.substring('timeline_'.length).replaceAll('/', '-');
      final trace = File('build/perf/$name-$action.timeline.json');
      await trace.create(recursive: true);
      await trace.writeAsString(jsonEncode(results.remove(key)));
    }
    final file = File('build/perf/$name.json');
    await file.create(recursive: true);
    await file.writeAsString(
      const JsonEncoder.withIndent('  ').convert(results),
    );
  },
);
