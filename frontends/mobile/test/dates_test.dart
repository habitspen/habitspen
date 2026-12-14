import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';

/// The way `addDays` and `weekdayIndex` worked until 3.1.0 (local-time
/// [DateTime]s). The faster UTC versions must give the same answers.
String oldAddDays(String day, int amount) {
  final date = parseDay(day);
  return dayString(DateTime(date.year, date.month, date.day + amount));
}

int oldWeekdayIndex(String day) => parseDay(day).weekday - 1;

void main() {
  test('addDays and weekdayIndex match the local-time versions', () {
    var day = '2016-01-01';
    while (day.compareTo('2036-12-31') <= 0) {
      expect(weekdayIndex(day), oldWeekdayIndex(day), reason: day);
      for (final amount in const [1, -1, 7, -7, 30, -400, 3660]) {
        expect(addDays(day, amount), oldAddDays(day, amount), reason: day);
      }
      // Twice, so remembered answers are checked as well.
      expect(addDays(day, 1), oldAddDays(day, 1), reason: day);
      day = oldAddDays(day, 1);
    }
  });
}
