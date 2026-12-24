// What the save_*.dart scripts share.
import 'dart:convert';
import 'dart:io';

const _answers = '../../core/testing/src/main/resources/flutter-answers';

/// One case to a line, so a change shows as the lines it touched.
void saveAnswers(String name, Map<String, List<Object?>> parts) {
  final out = StringBuffer('{\n');
  var firstPart = true;
  for (final part in parts.entries) {
    if (!firstPart) out.write(',\n');
    firstPart = false;
    out
      ..write('${jsonEncode(part.key)}: [\n')
      ..write(part.value.map(jsonEncode).join(',\n'))
      ..write('\n]');
  }
  out.write('\n}\n');
  File('$_answers/$name')
    ..createSync(recursive: true)
    ..writeAsStringSync(out.toString());
}
