/// Days are handled as "YYYY-MM-DD" strings in the phone's local time.
/// Such strings sort and compare in calendar order.
library;

String _two(int n) => n.toString().padLeft(2, '0');

String dayString(DateTime date) =>
    '${date.year.toString().padLeft(4, '0')}-${_two(date.month)}-${_two(date.day)}';

/// The time now. Tests and the screenshot tool set it to fix the clock.
DateTime Function() clock = DateTime.now;

String todayString() => dayString(clock());

DateTime parseDay(String day) => DateTime(
  int.parse(day.substring(0, 4)),
  int.parse(day.substring(5, 7)),
  int.parse(day.substring(8, 10)),
);

/// [day] as a UTC midnight: pure calendar arithmetic, with no time zone
/// lookup (a local [DateTime] asks the time zone database every time it is
/// made, which made walking two years of history day by day slow).
DateTime _utcDay(String day) => DateTime.utc(
  int.parse(day.substring(0, 4)),
  int.parse(day.substring(5, 7)),
  int.parse(day.substring(8, 10)),
);

/// Calendar arithmetic, so daylight-saving changes cannot shift the result.
String addDays(String day, int amount) {
  if (amount == 1) return _nextDay[day] ??= _shift(day, 1, _nextDay);
  if (amount == -1) return _previousDay[day] ??= _shift(day, -1, _previousDay);
  final date = _utcDay(day);
  return dayString(DateTime.utc(date.year, date.month, date.day + amount));
}

/// Streaks and charts walk history one day at a time, so the day after and
/// before are remembered (about ten years of days each, then started over).
final _nextDay = <String, String>{};
final _previousDay = <String, String>{};
const _dayMemoLimit = 4096;

String _shift(String day, int amount, Map<String, String> memo) {
  if (memo.length >= _dayMemoLimit) memo.clear();
  final date = _utcDay(day);
  return dayString(DateTime.utc(date.year, date.month, date.day + amount));
}

/// Monday = 0 ... Sunday = 6, matching the server's weekday bitmask.
int weekdayIndex(String day) {
  final known = _weekdays[day];
  if (known != null) return known;
  if (_weekdays.length >= _dayMemoLimit) _weekdays.clear();
  return _weekdays[day] = _utcDay(day).weekday - 1;
}

final _weekdays = <String, int>{};

const weekdayShort = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const monthShort = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec', //
];

const everyDay = 127;

/// "Every day", "Weekdays", "Weekends" or "Mon, Wed, Fri".
String describeWeekdays(int mask) {
  if (mask == everyDay) return 'Every day';
  if (mask == 31) return 'Weekdays';
  if (mask == 96) return 'Weekends';
  return [
    for (var i = 0; i < 7; i++)
      if ((mask >> i) & 1 == 1) weekdayShort[i],
  ].join(', ');
}

/// "14 Jan 2027": day, short month, and 4-digit year.
String dayMonthYear(DateTime moment) =>
    '${moment.day} ${monthShort[moment.month - 1]} ${moment.year}';

/// "Nov 19, 14:05", with the year when it isn't this year: always the month.
String dateTimeShort(DateTime moment, {DateTime? now}) {
  final year = moment.year == (now ?? DateTime.now()).year
      ? ''
      : ', ${moment.year}';
  return '${monthShort[moment.month - 1]} ${moment.day}$year, '
      '${_two(moment.hour)}:${_two(moment.minute)}';
}

/// "5 minutes ago" style text for a past moment.
String timeAgo(DateTime moment) {
  final seconds = DateTime.now().difference(moment).inSeconds;
  if (seconds < 90) return 'just now';
  final minutes = (seconds / 60).round();
  if (minutes < 60) return '$minutes minutes ago';
  final hours = (minutes / 60).round();
  if (hours < 24) return hours == 1 ? '1 hour ago' : '$hours hours ago';
  final days = (hours / 24).round();
  return days == 1 ? 'yesterday' : '$days days ago';
}
