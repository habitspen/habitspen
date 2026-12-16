import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/cooldown.dart';
import 'package:habits/core/dates.dart';

void main() {
  test('formats countdowns and rate limit messages', () {
    expect(formatCountdown(0), '0s');
    expect(formatCountdown(45), '45s');
    expect(formatCountdown(119), '1m 59s');
    expect(formatCountdown(3665), '1h 01m 05s');

    expect(
      formatRateLimitMessage('Too many sign-ups. Try again in 1 minute.', 58),
      'Too many sign-ups. Try again in 58 seconds.',
    );
    expect(
      formatRateLimitMessage(
        'Too many sign-ups. Try again in 1 minute.',
        0,
      ),
      'You can try again now.',
    );
    const dateMsg =
        'Emails can\'t be requested from your internet address until 18 Dec 2026.';
    expect(formatRateLimitMessage(dateMsg, 90), dateMsg);
  });

  test('DeadlineCooldown stays accurate when clock jumps forward', () {
    final previous = clock;
    var now = DateTime(2026, 12, 16, 12, 0, 0);
    clock = () => now;
    addTearDown(() => clock = previous);

    var ticks = 0;
    final cooldown = DeadlineCooldown(onTick: () => ticks++);
    addTearDown(cooldown.dispose);

    cooldown.start(60, message: 'Too many sign-ups. Try again in 1 minute.');
    expect(cooldown.active, isTrue);
    expect(cooldown.seconds, 60);

    now = now.add(const Duration(seconds: 35));
    cooldown.sync();
    expect(cooldown.active, isTrue);
    expect(cooldown.seconds, 25);

    now = now.add(const Duration(seconds: 26));
    cooldown.sync();
    expect(cooldown.active, isFalse);
    expect(cooldown.expired, isTrue);
    expect(cooldown.seconds, 0);
    expect(ticks, greaterThanOrEqualTo(3));
  });
}
