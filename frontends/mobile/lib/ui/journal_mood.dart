/// WCAG AA mood pill & chart colours for Journal and Stats.
library;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../core/models.dart';
import 'hp_theme.dart';

@immutable
class HpMoodStyle {
  const HpMoodStyle({
    required this.mood,
    required this.label,
    required this.tint,
    required this.text,
    required this.bar,
  });

  final JournalMood mood;
  final String label;
  final Color tint;

  /// Foreground text colour on [tint] (all ≥ 4.5:1 WCAG AA).
  final Color text;

  /// Bar / dot accent colour (`SPEC-tokens-and-icons.md` §3).
  final Color bar;
}

const hpMoodStyles = <JournalMood, HpMoodStyle>{
  JournalMood.great: HpMoodStyle(
    mood: JournalMood.great,
    label: 'Great',
    tint: Color(0x2615803D),
    text: Color(0xFF166534),
    bar: Color(0xFF15803D),
  ),
  JournalMood.good: HpMoodStyle(
    mood: JournalMood.good,
    label: 'Good',
    tint: Color(0x260E7490),
    text: Color(0xFF155E75),
    bar: Color(0xFF0E7490),
  ),
  JournalMood.okay: HpMoodStyle(
    mood: JournalMood.okay,
    label: 'Okay',
    tint: Color(0x26A16207),
    text: Color(0xFF854D0E),
    bar: Color(0xFFA16207),
  ),
  JournalMood.low: HpMoodStyle(
    mood: JournalMood.low,
    label: 'Low',
    tint: Color(0x266D28D9),
    text: Color(0xFF5B21B6),
    bar: Color(0xFF6D28D9),
  ),
  JournalMood.rough: HpMoodStyle(
    mood: JournalMood.rough,
    label: 'Rough',
    tint: Color(0x26B91C1C),
    text: Color(0xFF991B1B),
    bar: Color(0xFFB91C1C),
  ),
};

HpMoodStyle hpMoodStyle(JournalMood mood, {bool isDark = false}) {
  final light = hpMoodStyles[mood]!;
  if (!isDark) return light;
  final bright = hpMoodTextColor(mood, true);
  return HpMoodStyle(
    mood: mood,
    label: light.label,
    tint: hpMoodFillColor(mood),
    text: bright,
    bar: bright,
  );
}
