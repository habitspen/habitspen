/// Habits Pen design system for Android (4 themes: Light Grey mist, Dark
/// Graphite, Black OLED, Liquid Glass; Outfit display + Urbanist
/// UI/body; 14 px logical minimum).
library;

import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';

import '../app_controller.dart';
import '../core/models.dart';
import 'hp_icons.dart';

export '../app_controller.dart' show HpAccentId, HpThemeId;

/// What the app says when the server no longer serves this version. The web
/// app says the same when an open page is out of date.
const updateRequiredTitle = 'Update required';
const updateRequiredMessage =
    'Install the latest version of Habits Pen to keep syncing.';

abstract final class HpFonts {
  /// Display font for page headings, numbers, and CTA labels (weights 300–600).
  static const display = 'Outfit';

  /// Body and UI font (weights 400–700, never 800).
  static const body = 'Urbanist';
}

/// Legacy Light-mode constants kept for backward compatibility while screens
/// migrate to `context.hp` (`HpTokens`) across Prompts 07–11.
abstract final class HpColors {
  static const page = Color(0xFFFFFFFF);
  static const pageWide = Color(0xFFF7F7F8);
  static const surface = Color(0xFFF4F4F5);
  static const surfaceHover = Color(0xFFEDEDF0);
  static const line = Color(0xFFDFDFE5);
  static const ink = Color(0xFF0A0A0A);
  static const ink2 = Color(0xFF404040);
  static const muted = Color(0xFF505262);
  static const subtle = Color(0xFFA3A3A3);

  /// Soft hint placeholder text in inputs (~3.1:1 on card, ~3.4:1 on page;
  /// visible field labels above inputs stay ≥ 4.5:1).
  static const placeholder = Color(0xFF888A98);

  /// Decorative orange: rings, icons, full stops, active dots, focus borders.
  static const accent = Color(0xFFEA580C);

  /// Accessible orange for text on white (≥ 4.5:1 contrast).
  static const accentText = Color(0xFFC2410C);

  /// True red: reserved strictly for errors and destructive actions.
  static const error = Color(0xFFDC2626);

  /// Positive trend indicator (e.g. +4% delta).
  static const good = Color(0xFF15803D);

  /// Perfect-day crown & celebration flame inner core.
  static const gold = Color(0xFFE0A100);

  /// Legacy bottom-bar constants (retained until all tests migrate to tokens).
  static const barBg = Color(0xF2EAEAEF);
  static const barIcon = Color(0xFF555662);

  /// Six Light calendar heat shades:
  ///   0 = 0% / missed / unlogged (neutral grey tint)
  ///   1..5 = 1–19%, 20–39%, 40–59%, 60–79%, 80–100% (#C2410C at 100 for 4.5:1)
  static const shades = [
    Color(0xFFE4E4E7),
    Color(0xFFFCE6DB),
    Color(0xFFF8C5AA),
    Color(0xFFF3A379),
    Color(0xFFEE7D40),
    Color(0xFFC2410C),
  ];

  static int shadeLevel(num value) {
    final clamped = value.clamp(0, 100).toDouble();
    if (clamped <= 0) return 0;
    return (clamped / 20).floor().clamp(0, 4) + 1;
  }

  static Color shadeOf(num value) => shades[shadeLevel(value)];
}

/// Day-number colour on a Light calendar [shade] (0..5): ink on pale shades,
/// white on the deepest one. Every pair is at least 4.5:1.
Color hpShadeText(int shade) => shade >= 5 ? Colors.white : HpColors.ink;

/// Linear sRGB colour mix matching CSS `color-mix(in srgb, fg percent%, bg)`.
Color hpColorMix(Color fg, double percent, Color bg) =>
    Color.lerp(bg, fg, (percent / 100.0).clamp(0.0, 1.0))!;

/// Verified WCAG AA accent colour bundle for one of the four [HpAccentId]
/// choices across Light, Dark, Black, and Liquid Glass.
@immutable
class HpAccentSpec {
  const HpAccentSpec({
    required this.id,
    required this.lightAcc,
    required this.lightAcct,
    required this.darkAcc,
    required this.avatarBg,
    required this.toastIcon,
    required this.toastAction,
    required this.glassGlows,
    required this.glassPreviewGlows,
    required this.lightCalShades,
    required this.darkCalSteps,
  });

  final HpAccentId id;
  final Color lightAcc;
  final Color lightAcct;
  final Color darkAcc;
  final Color avatarBg;
  final Color toastIcon;
  final Color toastAction;

  /// Three Liquid Glass backdrop glow colours (top-left, right, bottom).
  final List<Color> glassGlows;

  /// Higher-alpha glow colours for the small Liquid Glass preview card.
  final List<Color> glassPreviewGlows;

  /// Six Light calendar shades (0..5; index 0 is neutral `#E4E4E7`).
  final List<Color> lightCalShades;

  /// Five Dark/Black/Glass heat shades (1..5; index 0 is theme-specific).
  final List<Color> darkCalSteps;

  Color swatchColor(bool isDark) => isDark ? darkAcc : lightAcc;
}

const _accentSpecs = <HpAccentId, HpAccentSpec>{
  HpAccentId.orange: HpAccentSpec(
    id: HpAccentId.orange,
    lightAcc: Color(0xFFEA580C),
    lightAcct: Color(0xFFC2410C),
    darkAcc: Color(0xFFFB923C),
    avatarBg: Color(0xFFEA580C),
    toastIcon: Color(0xFFFB923C),
    toastAction: Color(0xFFFDBA74),
    glassGlows: [Color(0x47EA580C), Color(0x383B82F6), Color(0x387C3AED)],
    glassPreviewGlows: [
      Color(0xA6EA580C),
      Color(0x883B82F6),
      Color(0x787C3AED),
    ],
    lightCalShades: HpColors.shades,
    darkCalSteps: [
      Color(0xFF3A2215),
      Color(0xFF633116),
      Color(0xFF9A4315),
      Color(0xFFD96F26),
      Color(0xFFFB923C),
    ],
  ),
  HpAccentId.blue: HpAccentSpec(
    id: HpAccentId.blue,
    lightAcc: Color(0xFF2563EB),
    lightAcct: Color(0xFF1D4ED8),
    darkAcc: Color(0xFF60A5FA),
    avatarBg: Color(0xFF2563EB),
    toastIcon: Color(0xFF60A5FA),
    toastAction: Color(0xFF93C5FD),
    glassGlows: [Color(0x472563EB), Color(0x3806B6D4), Color(0x386366F1)],
    glassPreviewGlows: [
      Color(0xA62563EB),
      Color(0x8806B6D4),
      Color(0x786366F1),
    ],
    lightCalShades: [
      Color(0xFFE4E4E7),
      Color(0xFFDBEAFE),
      Color(0xFFBFDBFE),
      Color(0xFF93C5FD),
      Color(0xFF60A5FA),
      Color(0xFF1D4ED8),
    ],
    darkCalSteps: [
      Color(0xFF172554),
      Color(0xFF1E3A8A),
      Color(0xFF1D4ED8),
      Color(0xFF3B82F6),
      Color(0xFF60A5FA),
    ],
  ),
  HpAccentId.green: HpAccentSpec(
    id: HpAccentId.green,
    lightAcc: Color(0xFF15803D),
    lightAcct: Color(0xFF15803D),
    darkAcc: Color(0xFF4ADE80),
    avatarBg: Color(0xFF15803D),
    toastIcon: Color(0xFF4ADE80),
    toastAction: Color(0xFF86EFAC),
    glassGlows: [Color(0x4716A34A), Color(0x380D9488), Color(0x382563EB)],
    glassPreviewGlows: [
      Color(0xA616A34A),
      Color(0x880D9488),
      Color(0x782563EB),
    ],
    lightCalShades: [
      Color(0xFFE4E4E7),
      Color(0xFFDCFCE7),
      Color(0xFFBBF7D0),
      Color(0xFF86EFAC),
      Color(0xFF4ADE80),
      Color(0xFF15803D),
    ],
    darkCalSteps: [
      Color(0xFF0F2E1B),
      Color(0xFF14532D),
      Color(0xFF166534),
      Color(0xFF22C55E),
      Color(0xFF4ADE80),
    ],
  ),
  HpAccentId.magenta: HpAccentSpec(
    id: HpAccentId.magenta,
    lightAcc: Color(0xFFDB2777),
    lightAcct: Color(0xFFBE185D),
    darkAcc: Color(0xFFF472B6),
    avatarBg: Color(0xFFBE185D),
    toastIcon: Color(0xFFF472B6),
    toastAction: Color(0xFFF9A8D4),
    glassGlows: [Color(0x47DB2777), Color(0x388B5CF6), Color(0x383B82F6)],
    glassPreviewGlows: [
      Color(0xA6DB2777),
      Color(0x888B5CF6),
      Color(0x783B82F6),
    ],
    lightCalShades: [
      Color(0xFFE4E4E7),
      Color(0xFFFCE7F3),
      Color(0xFFFBCFE8),
      Color(0xFFF9A8D4),
      Color(0xFFF472B6),
      Color(0xFFBE185D),
    ],
    darkCalSteps: [
      Color(0xFF3B1124),
      Color(0xFF6B143B),
      Color(0xFF9D174D),
      Color(0xFFEC4899),
      Color(0xFFF472B6),
    ],
  ),
};

HpAccentSpec hpAccentSpec(HpAccentId accent) => _accentSpecs[accent]!;

// ---------------------------------------------------------------- HpTokens

/// Complete 4-theme token set (`SPEC-tokens-and-icons.md` §1) with WCAG AA
/// contrast verified across Light, Dark, Black, and Liquid Glass and all 4
/// accent colours.
@immutable
class HpTokens extends ThemeExtension<HpTokens> {
  const HpTokens({
    required this.id,
    this.accentId = HpAccentId.orange,
    required this.isDark,
    required this.isGlass,
    required this.glassFactor,
    required this.bg,
    required this.deskBg,
    required this.panel,
    required this.card,
    required this.ink,
    required this.mute,
    required this.placeholder,
    required this.line,
    required this.line2,
    required this.acc,
    required this.acct,
    required this.bacc,
    required this.ctaBg,
    required this.ctaFg,
    required this.avatarBg,
    required this.toastIcon,
    required this.toastAction,
    required this.glassGlows,
    required this.gold,
    required this.good,
    required this.rev,
    required this.revi,
    required this.srf,
    required this.hsrf,
    required this.raise,
    required this.on2,
    required this.off,
    required this.tint,
    required this.hov,
    required this.del,
    required this.cor,
    required this.corb,
    required this.sxk,
    required this.navFill,
    required this.hairBorder,
    required this.hairTopHighlight,
    required this.raiseBorder,
    required this.raiseTopHighlight,
    required this.raiseShadows,
    required this.barShadows,
    required this.barBlurSigma,
    required this.surfaceBlurSigma,
    required this.sheetBg,
    required this.sheetBlurSigma,
    required this.scrim,
    required this.menuScrim,
    required this.navBlurWash,
    required this.calShades,
    required this.calShadeTexts,
  });

  final HpThemeId id;
  final HpAccentId accentId;
  final bool isDark;
  final bool isGlass;

  /// Smooth 0..1 interpolation weight for Liquid Glass glows during theme fades.
  final double glassFactor;

  final Color bg;
  final Color deskBg;
  final Color panel;
  final Color card;
  final Color ink;
  final Color mute;
  final Color placeholder;
  final Color line;
  final Color line2;
  final Color acc;
  final Color acct;
  final Color bacc;
  final Color ctaBg;
  final Color ctaFg;
  final Color avatarBg;
  final Color toastIcon;
  final Color toastAction;
  final List<Color> glassGlows;
  final Color gold;
  final Color good;
  final Color rev;
  final Color revi;
  final Color srf;
  final Color hsrf;
  final Color raise;
  final Color on2;
  final Color off;
  final Color tint;
  final Color hov;
  final Color del;
  final Color cor;
  final Color corb;
  final Color sxk;
  final Color navFill;

  final Color hairBorder;
  final Color? hairTopHighlight;
  final Color raiseBorder;
  final Color? raiseTopHighlight;
  final List<BoxShadow> raiseShadows;
  final List<BoxShadow> barShadows;

  /// The tab bar's frost: 8 Light/Dark, 12 Liquid Glass, 0 Black (halved on
  /// the phone on 12 Dec 2026, the owner: "way too strong"; the web keeps
  /// 16 / 22 px). The strip above the bar blurs in all three; the bar itself
  /// only in Liquid Glass, where its fill is see-through ([HpBottomBar]).
  final double barBlurSigma;

  /// Blur behind cards, tiles, pills and buttons that sit in the page: 0 in
  /// every theme. In Liquid Glass they sit on [HpBackdrop]'s fixed, soft
  /// glows, and blurring a soft gradient gives back the same gradient, while
  /// each blur costs a copy of the whole screen on every frame (the jank on
  /// mid-range phones, 15 Dec 2026). Surfaces that float over moving content
  /// (the bar, sheets, the Create and New entry buttons) still blur.
  final double surfaceBlurSigma;

  /// Frost for a small surface lifted over other content: 0 across all themes
  /// (steady 60 fps with zero live blur).
  double get liftedBlurSigma => 0.0;
  final Color sheetBg;
  final double sheetBlurSigma;
  final Color scrim;
  final Color menuScrim;
  final Color navBlurWash;
  final List<Color> calShades;
  final List<Color> calShadeTexts;

  /// Colour for a calendar shade level `0..5` in this theme.
  Color calShade(int level) => calShades[level.clamp(0, calShades.length - 1)];

  /// Text colour for a calendar shade level `0..5` in this theme.
  Color calShadeText(int level) =>
      calShadeTexts[level.clamp(0, calShadeTexts.length - 1)];

  /// Decoration for `.surf` controls (`--srf` + `--hair`).
  BoxDecoration surfaceDecoration({
    BorderRadius? borderRadius,
    BoxShape shape = BoxShape.rectangle,
    Color? color,
  }) => BoxDecoration(
    color: color ?? srf,
    shape: shape,
    borderRadius: shape == BoxShape.circle ? null : borderRadius,
    border: Border.all(color: hairBorder, width: 1),
  );

  /// Decoration for `.raised` pills and buttons (`--raise` + `--raisesh`).
  BoxDecoration raisedDecoration({
    BorderRadius? borderRadius,
    BoxShape shape = BoxShape.rectangle,
    Color? color,
  }) => BoxDecoration(
    color: color ?? raise,
    shape: shape,
    borderRadius: shape == BoxShape.circle ? null : borderRadius,
    border: Border.all(color: raiseBorder, width: 1),
    boxShadow: raiseShadows,
  );

  static const _darkCalShades = <Color>[
    Color(0xFF26262A),
    Color(0xFF3A2215),
    Color(0xFF633116),
    Color(0xFF9A4315),
    Color(0xFFD96F26),
    Color(0xFFFB923C),
  ];

  static const _blackCalShades = <Color>[
    Color(0xFF1C1C1F),
    Color(0xFF3A2215),
    Color(0xFF633116),
    Color(0xFF9A4315),
    Color(0xFFD96F26),
    Color(0xFFFB923C),
  ];

  static const _glassCalShades = <Color>[
    Color(0x17FFFFFF),
    Color(0xFF3A2215),
    Color(0xFF633116),
    Color(0xFF9A4315),
    Color(0xFFD96F26),
    Color(0xFFFB923C),
  ];

  static const _darkCalShadeTexts = <Color>[
    Color(0xFFF5F5F5),
    Color(0xFFF5F5F5),
    Color(0xFFF5F5F5),
    Color(0xFFFFFFFF),
    Color(0xFF0A0A0A),
    Color(0xFF0A0A0A),
  ];

  static const _lightCalShadeTexts = <Color>[
    Color(0xFF0A0A0A),
    Color(0xFF0A0A0A),
    Color(0xFF0A0A0A),
    Color(0xFF0A0A0A),
    Color(0xFF0A0A0A),
    Color(0xFFFFFFFF),
  ];

  static const _orangeGlassGlows = <Color>[
    Color(0x47EA580C),
    Color(0x383B82F6),
    Color(0x387C3AED),
  ];

  /// Light (*Grey mist*, Free).
  static const light = HpTokens(
    id: HpThemeId.light,
    accentId: HpAccentId.orange,
    isDark: false,
    isGlass: false,
    glassFactor: 0.0,
    bg: Color(0xFFFFFFFF),
    deskBg: Color(0xFFF7F7F8),
    panel: Color(0xFFFFFFFF),
    card: Color(0xFFF4F4F5),
    ink: Color(0xFF0A0A0A),
    mute: Color(0xFF505262),
    placeholder: Color(0xFF888A98),
    line: Color(0xFFDFDFE5),
    line2: Color(0xFFBFC0C9),
    acc: Color(0xFFEA580C),
    acct: Color(0xFFC2410C),
    bacc: Color(0xFFEA580C),
    ctaBg: Color(0xFFC2410C),
    ctaFg: Color(0xFFFFFFFF),
    avatarBg: Color(0xFFEA580C),
    toastIcon: Color(0xFFFB923C),
    toastAction: Color(0xFFFDBA74),
    glassGlows: _orangeGlassGlows,
    gold: Color(0xFFE0A100),
    good: Color(0xFF15803D),
    rev: Color(0xFF2E2E33),
    revi: Color(0xFFFFFFFF),
    srf: Color(0xF2EAEAEF),
    hsrf: Color(0xF2EFEFF3),
    raise: Color(0xFFFFFFFF),
    on2: Color(0xFF18181B),
    // Strong WCAG AA contrast (>= 6:1) on Light --srf.
    off: Color(0xFF555662),
    tint: Color(0x1218181B),
    hov: Color(0xFFE4E4E9),
    del: Color(0xFFDC2626),
    cor: Color(0xFFB4443B),
    corb: Color(0x1FDC5046),
    sxk: Color(0xFFFFFFFF),
    navFill: Color(0xFF18181B),
    hairBorder: Color(0x1C0A0A0A),
    hairTopHighlight: null,
    raiseBorder: Color(0x1A0A0A0A),
    raiseTopHighlight: null,
    raiseShadows: [
      BoxShadow(
        color: Color(0x2E000000),
        blurRadius: 8,
        spreadRadius: -2,
        offset: Offset(0, 2),
      ),
    ],
    barShadows: [
      BoxShadow(
        color: Color(0x2E000000),
        blurRadius: 30,
        spreadRadius: -12,
        offset: Offset(0, 10),
      ),
    ],
    barBlurSigma: 0.0,
    surfaceBlurSigma: 0.0,
    sheetBg: Color(0xFFFFFFFF),
    sheetBlurSigma: 0.0,
    scrim: Color(0x6B0A0A0A),
    menuScrim: Color(0x8C0A0A0C),
    navBlurWash: Color(0xB3F0F0F2),
    calShades: HpColors.shades,
    calShadeTexts: _lightCalShadeTexts,
  );

  /// Dark (*Graphite*, Free). Default accent is `#FB923C` (`U7`).
  static const dark = HpTokens(
    id: HpThemeId.dark,
    accentId: HpAccentId.orange,
    isDark: true,
    isGlass: false,
    glassFactor: 0.0,
    bg: Color(0xFF0A0A0A),
    deskBg: Color(0xFF0A0A0A),
    panel: Color(0xFF0A0A0A),
    card: Color(0xFF19191C),
    ink: Color(0xFFF5F5F5),
    mute: Color(0xFFB2B2BC),
    placeholder: Color(0xFF6F6F7D),
    line: Color(0xFF303036),
    line2: Color(0xFF4B4B54),
    acc: Color(0xFFFB923C),
    acct: Color(0xFFFB923C),
    bacc: Color(0xFFFB923C),
    ctaBg: Color(0xFFFB923C),
    ctaFg: Color(0xFF0A0A0A),
    avatarBg: Color(0xFFEA580C),
    toastIcon: Color(0xFFFB923C),
    toastAction: Color(0xFFFDBA74),
    glassGlows: _orangeGlassGlows,
    gold: Color(0xFFE0A100),
    good: Color(0xFF4ADE80),
    rev: Color(0xFF2E2E33),
    revi: Color(0xFFF4F4F5),
    srf: Color(0xF01C1C1F),
    hsrf: Color(0xF01C1C1F),
    raise: Color(0xFF2E2E33),
    on2: Color(0xFFF4F4F5),
    off: Color(0xFF9F9FAA),
    tint: Color(0x14FFFFFF),
    hov: Color(0xFF232327),
    del: Color(0xFFF87171),
    cor: Color(0xFFFCA5A5),
    corb: Color(0x29F87171),
    sxk: Color(0xFF0A0A0A),
    navFill: Color(0xFF4A4A52),
    hairBorder: Color(0x21FFFFFF),
    hairTopHighlight: null,
    raiseBorder: Color(0x26FFFFFF),
    raiseTopHighlight: null,
    raiseShadows: [
      BoxShadow(
        color: Color(0x99000000),
        blurRadius: 8,
        spreadRadius: -2,
        offset: Offset(0, 2),
      ),
    ],
    barShadows: [
      BoxShadow(
        color: Color(0xB3000000),
        blurRadius: 30,
        spreadRadius: -10,
        offset: Offset(0, 10),
      ),
    ],
    barBlurSigma: 0.0,
    surfaceBlurSigma: 0.0,
    sheetBg: Color(0xFF0A0A0A),
    sheetBlurSigma: 0.0,
    scrim: Color(0x99000000),
    menuScrim: Color(0x99000000),
    navBlurWash: Color(0xBF0A0A0A),
    calShades: _darkCalShades,
    calShadeTexts: _darkCalShadeTexts,
  );

  /// Black (*True black for OLED*). Default accent is `#FB923C` (`U7`).
  static const black = HpTokens(
    id: HpThemeId.black,
    accentId: HpAccentId.orange,
    isDark: true,
    isGlass: false,
    glassFactor: 0.0,
    bg: Color(0xFF000000),
    deskBg: Color(0xFF000000),
    panel: Color(0xFF000000),
    card: Color(0xFF0E0E10),
    ink: Color(0xFFF5F5F5),
    mute: Color(0xFFB4B4BE),
    placeholder: Color(0xFF6B6B78),
    line: Color(0xFF28282E),
    line2: Color(0xFF43434C),
    acc: Color(0xFFFB923C),
    acct: Color(0xFFFB923C),
    bacc: Color(0xFFFB923C),
    ctaBg: Color(0xFFFB923C),
    ctaFg: Color(0xFF0A0A0A),
    avatarBg: Color(0xFFEA580C),
    toastIcon: Color(0xFFFB923C),
    toastAction: Color(0xFFFDBA74),
    glassGlows: _orangeGlassGlows,
    gold: Color(0xFFE0A100),
    good: Color(0xFF4ADE80),
    rev: Color(0xFF18181B),
    revi: Color(0xFFF4F4F5),
    srf: Color(0xFF000000),
    hsrf: Color(0xFF0E0E10),
    raise: Color(0xFF18181B),
    on2: Color(0xFFE4E4E7),
    // Strong WCAG AA contrast on Black --srf.
    off: Color(0xFF9696A2),
    tint: Color(0x14FFFFFF),
    hov: Color(0xFF141416),
    del: Color(0xFFF87171),
    cor: Color(0xFFFCA5A5),
    corb: Color(0x29F87171),
    sxk: Color(0xFF0A0A0A),
    navFill: Color(0xFF2E2E33),
    hairBorder: Color(0x29FFFFFF),
    hairTopHighlight: null,
    raiseBorder: Color(0x29FFFFFF),
    raiseTopHighlight: null,
    raiseShadows: [],
    barShadows: [],
    barBlurSigma: 0.0,
    surfaceBlurSigma: 0.0,
    sheetBg: Color(0xFF000000),
    sheetBlurSigma: 0.0,
    scrim: Color(0xB3000000),
    menuScrim: Color(0xB3000000),
    navBlurWash: Color(0xCC000000),
    calShades: _blackCalShades,
    calShadeTexts: _darkCalShadeTexts,
  );

  /// Liquid Glass (*Frosted, see-through*). Default accent is `#FB923C` (`U7`).
  static const glass = HpTokens(
    id: HpThemeId.glass,
    accentId: HpAccentId.orange,
    isDark: true,
    isGlass: true,
    glassFactor: 1.0,
    bg: Color(0xFF0B0B10),
    deskBg: Color(0xFF0B0B10),
    panel: Color(0x0DFFFFFF),
    card: Color(0x16FFFFFF),
    ink: Color(0xFFF5F5F5),
    mute: Color(0xFFB8B8C4),
    placeholder: Color(0xFF787886),
    line: Color(0x26FFFFFF),
    line2: Color(0x4DFFFFFF),
    acc: Color(0xFFFB923C),
    acct: Color(0xFFFB923C),
    bacc: Color(0xFFFB923C),
    ctaBg: Color(0xFFFB923C),
    ctaFg: Color(0xFF0A0A0A),
    avatarBg: Color(0xFFEA580C),
    toastIcon: Color(0xFFFB923C),
    toastAction: Color(0xFFFDBA74),
    glassGlows: _orangeGlassGlows,
    gold: Color(0xFFE0A100),
    good: Color(0xFF4ADE80),
    rev: Color(0x1FFFFFFF),
    revi: Color(0xFFF4F4F5),
    srf: Color(0x8028282E),
    hsrf: Color(0x12FFFFFF),
    raise: Color(0x1FFFFFFF),
    on2: Color(0xFFFAFAFA),
    off: Color(0xFFB4B4C0),
    tint: Color(0x18FFFFFF),
    hov: Color(0x14FFFFFF),
    del: Color(0xFFF87171),
    cor: Color(0xFFFCA5A5),
    corb: Color(0x29F87171),
    sxk: Color(0xFF0A0A0A),
    navFill: Color(0x29FFFFFF),
    hairBorder: Color(0x26FFFFFF),
    hairTopHighlight: Color(0x2EFFFFFF),
    raiseBorder: Color(0x2BFFFFFF),
    raiseTopHighlight: Color(0x33FFFFFF),
    raiseShadows: [],
    barShadows: [
      BoxShadow(
        color: Color(0x99000000),
        blurRadius: 30,
        spreadRadius: -10,
        offset: Offset(0, 10),
      ),
    ],
    barBlurSigma: 0.0,
    // Was 18: invisible over the fixed glows, and the main cost on weak GPUs.
    surfaceBlurSigma: 0.0,
    sheetBg: Color(0xFF14141A),
    sheetBlurSigma: 0.0,
    scrim: Color(0x7305050A),
    menuScrim: Color(0x8C05050A),
    navBlurWash: Color(0x8C0B0B10),
    calShades: _glassCalShades,
    calShadeTexts: _darkCalShadeTexts,
  );

  static HpTokens forTheme(
    HpThemeId id, {
    HpAccentId accent = HpAccentId.orange,
  }) {
    final base = switch (id) {
      HpThemeId.light => light,
      HpThemeId.dark => dark,
      HpThemeId.black => black,
      HpThemeId.glass => glass,
    };
    if (accent == HpAccentId.orange) return base;
    final spec = hpAccentSpec(accent);
    if (!base.isDark) {
      return base.copyWith(
        accentId: accent,
        acc: spec.lightAcc,
        acct: spec.lightAcct,
        bacc: spec.lightAcc,
        ctaBg: spec.lightAcct,
        ctaFg: const Color(0xFFFFFFFF),
        avatarBg: spec.avatarBg,
        toastIcon: spec.toastIcon,
        toastAction: spec.toastAction,
        glassGlows: spec.glassGlows,
        calShades: spec.lightCalShades,
      );
    }
    return base.copyWith(
      accentId: accent,
      acc: spec.darkAcc,
      acct: spec.darkAcc,
      bacc: spec.darkAcc,
      ctaBg: spec.darkAcc,
      ctaFg: const Color(0xFF0A0A0A),
      avatarBg: spec.avatarBg,
      toastIcon: spec.toastIcon,
      toastAction: spec.toastAction,
      glassGlows: spec.glassGlows,
      calShades: [base.calShades.first, ...spec.darkCalSteps],
    );
  }

  static HpTokens of(BuildContext context) =>
      Theme.of(context).extension<HpTokens>() ?? light;

  @override
  HpTokens copyWith({
    HpThemeId? id,
    HpAccentId? accentId,
    bool? isDark,
    bool? isGlass,
    double? glassFactor,
    Color? bg,
    Color? deskBg,
    Color? panel,
    Color? card,
    Color? ink,
    Color? mute,
    Color? placeholder,
    Color? line,
    Color? line2,
    Color? acc,
    Color? acct,
    Color? bacc,
    Color? ctaBg,
    Color? ctaFg,
    Color? avatarBg,
    Color? toastIcon,
    Color? toastAction,
    List<Color>? glassGlows,
    Color? gold,
    Color? good,
    Color? rev,
    Color? revi,
    Color? srf,
    Color? hsrf,
    Color? raise,
    Color? on2,
    Color? off,
    Color? tint,
    Color? hov,
    Color? del,
    Color? cor,
    Color? corb,
    Color? sxk,
    Color? navFill,
    Color? hairBorder,
    Color? hairTopHighlight,
    Color? raiseBorder,
    Color? raiseTopHighlight,
    List<BoxShadow>? raiseShadows,
    List<BoxShadow>? barShadows,
    double? barBlurSigma,
    double? surfaceBlurSigma,
    Color? sheetBg,
    double? sheetBlurSigma,
    Color? scrim,
    Color? menuScrim,
    Color? navBlurWash,
    List<Color>? calShades,
    List<Color>? calShadeTexts,
  }) => HpTokens(
    id: id ?? this.id,
    accentId: accentId ?? this.accentId,
    isDark: isDark ?? this.isDark,
    isGlass: isGlass ?? this.isGlass,
    glassFactor: glassFactor ?? this.glassFactor,
    bg: bg ?? this.bg,
    deskBg: deskBg ?? this.deskBg,
    panel: panel ?? this.panel,
    card: card ?? this.card,
    ink: ink ?? this.ink,
    mute: mute ?? this.mute,
    placeholder: placeholder ?? this.placeholder,
    line: line ?? this.line,
    line2: line2 ?? this.line2,
    acc: acc ?? this.acc,
    acct: acct ?? this.acct,
    bacc: bacc ?? this.bacc,
    ctaBg: ctaBg ?? this.ctaBg,
    ctaFg: ctaFg ?? this.ctaFg,
    avatarBg: avatarBg ?? this.avatarBg,
    toastIcon: toastIcon ?? this.toastIcon,
    toastAction: toastAction ?? this.toastAction,
    glassGlows: glassGlows ?? this.glassGlows,
    gold: gold ?? this.gold,
    good: good ?? this.good,
    rev: rev ?? this.rev,
    revi: revi ?? this.revi,
    srf: srf ?? this.srf,
    hsrf: hsrf ?? this.hsrf,
    raise: raise ?? this.raise,
    on2: on2 ?? this.on2,
    off: off ?? this.off,
    tint: tint ?? this.tint,
    hov: hov ?? this.hov,
    del: del ?? this.del,
    cor: cor ?? this.cor,
    corb: corb ?? this.corb,
    sxk: sxk ?? this.sxk,
    navFill: navFill ?? this.navFill,
    hairBorder: hairBorder ?? this.hairBorder,
    hairTopHighlight: hairTopHighlight ?? this.hairTopHighlight,
    raiseBorder: raiseBorder ?? this.raiseBorder,
    raiseTopHighlight: raiseTopHighlight ?? this.raiseTopHighlight,
    raiseShadows: raiseShadows ?? this.raiseShadows,
    barShadows: barShadows ?? this.barShadows,
    barBlurSigma: barBlurSigma ?? this.barBlurSigma,
    surfaceBlurSigma: surfaceBlurSigma ?? this.surfaceBlurSigma,
    sheetBg: sheetBg ?? this.sheetBg,
    sheetBlurSigma: sheetBlurSigma ?? this.sheetBlurSigma,
    scrim: scrim ?? this.scrim,
    menuScrim: menuScrim ?? this.menuScrim,
    navBlurWash: navBlurWash ?? this.navBlurWash,
    calShades: calShades ?? this.calShades,
    calShadeTexts: calShadeTexts ?? this.calShadeTexts,
  );

  @override
  HpTokens lerp(ThemeExtension<HpTokens>? other, double t) {
    if (other is! HpTokens) return this;
    Color c(Color a, Color b) => Color.lerp(a, b, t)!;
    return HpTokens(
      id: t < 0.5 ? id : other.id,
      accentId: t < 0.5 ? accentId : other.accentId,
      isDark: t < 0.5 ? isDark : other.isDark,
      isGlass: t < 0.5 ? isGlass : other.isGlass,
      glassFactor: ui.lerpDouble(glassFactor, other.glassFactor, t)!,
      bg: c(bg, other.bg),
      deskBg: c(deskBg, other.deskBg),
      panel: c(panel, other.panel),
      card: c(card, other.card),
      ink: c(ink, other.ink),
      mute: c(mute, other.mute),
      placeholder: c(placeholder, other.placeholder),
      line: c(line, other.line),
      line2: c(line2, other.line2),
      acc: c(acc, other.acc),
      acct: c(acct, other.acct),
      bacc: c(bacc, other.bacc),
      ctaBg: c(ctaBg, other.ctaBg),
      ctaFg: c(ctaFg, other.ctaFg),
      avatarBg: c(avatarBg, other.avatarBg),
      toastIcon: c(toastIcon, other.toastIcon),
      toastAction: c(toastAction, other.toastAction),
      glassGlows: [
        for (var i = 0; i < glassGlows.length; i++)
          c(glassGlows[i], other.glassGlows[i]),
      ],
      gold: c(gold, other.gold),
      good: c(good, other.good),
      rev: c(rev, other.rev),
      revi: c(revi, other.revi),
      srf: c(srf, other.srf),
      hsrf: c(hsrf, other.hsrf),
      raise: c(raise, other.raise),
      on2: c(on2, other.on2),
      off: c(off, other.off),
      tint: c(tint, other.tint),
      hov: c(hov, other.hov),
      del: c(del, other.del),
      cor: c(cor, other.cor),
      corb: c(corb, other.corb),
      sxk: c(sxk, other.sxk),
      navFill: c(navFill, other.navFill),
      hairBorder: c(hairBorder, other.hairBorder),
      hairTopHighlight: Color.lerp(hairTopHighlight, other.hairTopHighlight, t),
      raiseBorder: c(raiseBorder, other.raiseBorder),
      raiseTopHighlight: Color.lerp(
        raiseTopHighlight,
        other.raiseTopHighlight,
        t,
      ),
      raiseShadows:
          BoxShadow.lerpList(raiseShadows, other.raiseShadows, t) ??
          (t < 0.5 ? raiseShadows : other.raiseShadows),
      barShadows:
          BoxShadow.lerpList(barShadows, other.barShadows, t) ??
          (t < 0.5 ? barShadows : other.barShadows),
      barBlurSigma: ui.lerpDouble(barBlurSigma, other.barBlurSigma, t)!,
      surfaceBlurSigma: ui.lerpDouble(
        surfaceBlurSigma,
        other.surfaceBlurSigma,
        t,
      )!,
      sheetBg: c(sheetBg, other.sheetBg),
      sheetBlurSigma: ui.lerpDouble(sheetBlurSigma, other.sheetBlurSigma, t)!,
      scrim: c(scrim, other.scrim),
      menuScrim: c(menuScrim, other.menuScrim),
      navBlurWash: c(navBlurWash, other.navBlurWash),
      calShades: [
        for (var i = 0; i < calShades.length; i++)
          c(calShades[i], other.calShades[i]),
      ],
      calShadeTexts: [
        for (var i = 0; i < calShadeTexts.length; i++)
          c(calShadeTexts[i], other.calShadeTexts[i]),
      ],
    );
  }
}

/// Concise semantic token access on any [BuildContext].
extension HpTokensContext on BuildContext {
  HpTokens get hp => HpTokens.of(this);
}

// ---------------------------------------------------------------- Palette

/// One of the nine Habits Pen habit/routine colours with dual Light & Dark
/// tones (`SPEC-tokens-and-icons.md` §3).
@immutable
class HpPaletteEntry {
  const HpPaletteEntry({
    required this.key,
    required this.name,
    required this.color,
    required this.light,
    required this.dark,
    required this.tint,
    required this.deep,
  });

  final String key;
  final String name;

  /// Active tone (`light` by default, or `dark` when resolved with `isDark: true`).
  final Color color;

  /// Light-mode tone (`--hcl`).
  final Color light;

  /// Dark / Black / Liquid Glass tone (`--hcd`).
  final Color dark;

  /// Soft surface tint (`tint` in Light, 16% dark wash when resolved for Dark).
  final Color tint;

  /// Text colour on [tint] (≥ 4.5:1).
  final Color deep;

  Color resolve(bool isDark) => isDark ? dark : light;

  HpPaletteEntry get forDark => HpPaletteEntry(
    key: key,
    name: name,
    color: dark,
    light: light,
    dark: dark,
    tint: dark.withValues(alpha: 0.16),
    deep: dark,
  );
}

/// Nine habit & routine colours matching `frontends/browser/src/lib/hp-days.ts`
/// and `SPEC-tokens-and-icons.md` §3.
/// `red` is berry red (#9F1239 / #FB7185) so error red stays distinct.
/// `gray` is real neutral slate/gray (#52525B / #A1A1AA).
const hpPalette = <HpPaletteEntry>[
  HpPaletteEntry(
    key: 'blue',
    name: 'Blue',
    color: Color(0xFF1D4ED8),
    light: Color(0xFF1D4ED8),
    dark: Color(0xFF60A5FA),
    tint: Color(0xFFD6DFF8),
    deep: Color(0xFF1E40AF),
  ),
  HpPaletteEntry(
    key: 'orange',
    name: 'Orange',
    color: Color(0xFFC2410C),
    light: Color(0xFFC2410C),
    dark: Color(0xFFFB923C),
    tint: Color(0xFFF4DDD3),
    deep: Color(0xFF9A3412),
  ),
  HpPaletteEntry(
    key: 'aqua',
    name: 'Aqua',
    color: Color(0xFF0E7490),
    light: Color(0xFF0E7490),
    dark: Color(0xFF22D3EE),
    tint: Color(0xFFD4E6EB),
    deep: Color(0xFF155E75),
  ),
  HpPaletteEntry(
    key: 'yellow',
    name: 'Yellow',
    color: Color(0xFFB45309),
    light: Color(0xFFB45309),
    dark: Color(0xFFFBBF24),
    tint: Color(0xFFF2E6C9),
    deep: Color(0xFF854D0E),
  ),
  HpPaletteEntry(
    key: 'magenta',
    name: 'Magenta',
    color: Color(0xFFBE185D),
    light: Color(0xFFBE185D),
    dark: Color(0xFFF472B6),
    tint: Color(0xFFF3D5E2),
    deep: Color(0xFF9D174D),
  ),
  HpPaletteEntry(
    key: 'green',
    name: 'Green',
    color: Color(0xFF15803D),
    light: Color(0xFF15803D),
    dark: Color(0xFF4ADE80),
    tint: Color(0xFFD5E8DC),
    deep: Color(0xFF166534),
  ),
  HpPaletteEntry(
    key: 'violet',
    name: 'Violet',
    color: Color(0xFF7C3AED),
    light: Color(0xFF7C3AED),
    dark: Color(0xFFA78BFA),
    tint: Color(0xFFE5D8F8),
    deep: Color(0xFF5B21B6),
  ),
  HpPaletteEntry(
    key: 'red',
    name: 'Red',
    color: Color(0xFF9F1239),
    light: Color(0xFF9F1239),
    dark: Color(0xFFFB7185),
    tint: Color(0xFFF2D4DA),
    deep: Color(0xFF881337),
  ),
  HpPaletteEntry(
    key: 'gray',
    name: 'Gray',
    color: Color(0xFF52525B),
    light: Color(0xFF52525B),
    dark: Color(0xFFA1A1AA),
    tint: Color(0xFFE4E4E7),
    deep: Color(0xFF404040),
  ),
];

final _paletteByKey = {for (final entry in hpPalette) entry.key: entry};

const _legacyColorMap = <String, String>{
  'sky': 'aqua',
  'teal': 'aqua',
  'cyan': 'aqua',
  'purple': 'violet',
  'indigo': 'violet',
  'pink': 'magenta',
  'rose': 'red',
  'amber': 'yellow',
  'gold': 'yellow',
  'emerald': 'green',
  'lime': 'green',
  'grey': 'gray',
  'slate': 'gray',
  'zinc': 'gray',
  'neutral': 'gray',
};

String hpNormalizeColor(String? name, {String fallback = 'blue'}) {
  if (name == null || name.isEmpty) return fallback;
  final lower = name.toLowerCase();
  if (_paletteByKey.containsKey(lower)) return lower;
  return _legacyColorMap[lower] ?? fallback;
}

HpPaletteEntry hpHabitColor(String? name, [bool isDark = false]) {
  final entry = _paletteByKey[hpNormalizeColor(name, fallback: 'blue')]!;
  return isDark ? entry.forDark : entry;
}

HpPaletteEntry hpRoutineColor(String? name, [bool isDark = false]) {
  final entry = _paletteByKey[hpNormalizeColor(name, fallback: 'gray')]!;
  return isDark ? entry.forDark : entry;
}

/// Journal mood accent colours (`SPEC-tokens-and-icons.md` §3).
Color hpMoodColor(JournalMood mood) => switch (mood) {
  JournalMood.great => const Color(0xFF15803D),
  JournalMood.good => const Color(0xFF0E7490),
  JournalMood.okay => const Color(0xFFA16207),
  JournalMood.low => const Color(0xFF6D28D9),
  JournalMood.rough => const Color(0xFFB91C1C),
};

/// 15% mood chip background wash.
Color hpMoodFillColor(JournalMood mood) =>
    hpMoodColor(mood).withValues(alpha: 0.15);

/// Readable mood chip text: mood colour on Light; `color-mix(mood 55%, #FFF)`
/// on Dark / Black / Liquid Glass.
Color hpMoodTextColor(JournalMood mood, bool isDark) {
  final base = hpMoodColor(mood);
  return isDark ? hpColorMix(base, 55, Colors.white) : base;
}

const _checkIconByColor = <String, HpIconName>{
  'orange': HpIconName.run,
  'aqua': HpIconName.water,
  'violet': HpIconName.calm,
  'blue': HpIconName.book,
  'green': HpIconName.shield,
  'magenta': HpIconName.phone,
  'yellow': HpIconName.sun,
  'red': HpIconName.flame,
  'gray': HpIconName.leaf,
};

/// Saved habit icon when valid, or (icon '') the web's deterministic one by
/// kind & colour. The automatic icon is always one of the 24 the editor
/// offers, so the editor can show it as picked (matches the web's habitIcon).
HpIconName hpHabitIcon(Habit habit) {
  if (hpHabitIconNames.contains(habit.icon)) {
    final parsed = hpIconByName(habit.icon);
    if (parsed != null) return parsed;
  }
  final color = hpNormalizeColor(habit.color, fallback: 'blue');
  if (habit.kind == HabitKind.percent) {
    return color == 'yellow' ? HpIconName.sun : HpIconName.book;
  }
  if (habit.kind == HabitKind.avoid) {
    return color == 'magenta' || color == 'red'
        ? HpIconName.phone
        : HpIconName.shield;
  }
  return _checkIconByColor[color] ?? HpIconName.book;
}

/// Routine icon from explicit [HabitCategory.icon] or auto-picked by time.
HpIconName hpRoutineIcon(HabitCategory category) =>
    hpIconByName(resolveRoutineIcon(category.icon, category.startTime)) ??
    HpIconName.clock;

// ---------------------------------------------------------------- Motion

/// Motion curves from `SPEC-components-and-motion.md` §1.
abstract final class HpCurves {
  /// Bar/segment indicators, Clean/Slip knob, calendar, FLIP, fill bar.
  static const easeSlide = Cubic(0.3, 0.8, 0.25, 1.0);

  /// Icon tilt, check draw, Snap Card list rise.
  static const easeTilt = Cubic(0.22, 0.8, 0.24, 1.0);

  /// Create menu scale-in (`scale 0.6 -> 1`).
  static const springSoft = Cubic(0.3, 1.25, 0.5, 1.0);

  /// Menu rows, streak roll, switch knob, resize badge pop.
  static const spring = Cubic(0.3, 1.3, 0.5, 1.0);

  /// FAB press & 135° plus rotation.
  static const springStrong = Cubic(0.3, 1.4, 0.5, 1.0);

  /// Tick pop (`0.8 -> 1.14 -> 1`), flame ignite.
  static const springTick = Cubic(0.3, 1.5, 0.5, 1.0);

  /// Settings-icon knobs sliding ±7 dp.
  static const springKnob = Cubic(0.3, 1.6, 0.5, 1.0);

  /// Tiles 2×2 squares pop, Stats bars rise.
  static const springPop = Cubic(0.3, 1.2, 0.5, 1.0);

  /// Legacy standard ease-out (`cubic-bezier(0.22, 1, 0.36, 1)`).
  static const easeOut = Cubic(0.22, 1.0, 0.36, 1.0);

  /// Legacy cover-flow carousel curve.
  static const carousel = Cubic(0.25, 0.8, 0.25, 1.0);

  /// Leaving copy curve (`cubic-bezier(0.4, 0, 1, 1)`).
  static const easeIn = Cubic(0.4, 0.0, 1.0, 1.0);

  /// Bottom bar pill glide and tab colour fade (phone only, 12 Dec 2026):
  /// CSS `ease`, a gentle start and a long settle, no overshoot.
  static const navGlide = Cubic(0.25, 0.1, 0.25, 1.0);
}

/// The Appearance choices that change motion and feedback (Reduce motion,
/// Celebrations, Haptics), given to the whole app by `HabitsApp`.
///
/// Widgets that only need these depend on this scope instead of the whole
/// [AppController], so they rebuild when one of these three changes and not
/// on every sync, sign-in state or plan change.
class HpMotionScope extends InheritedWidget {
  const HpMotionScope({
    super.key,
    required this.reduceMotion,
    required this.celebrations,
    required this.haptics,
    required super.child,
  });

  final bool reduceMotion;
  final bool celebrations;
  final bool haptics;

  static HpMotionScope? maybeOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<HpMotionScope>();

  @override
  bool updateShouldNotify(HpMotionScope oldWidget) =>
      reduceMotion != oldWidget.reduceMotion ||
      celebrations != oldWidget.celebrations ||
      haptics != oldWidget.haptics;
}

/// Settings › Appearance › Reduce motion. Outside `HabitsApp` (isolated
/// widget tests) it falls back to the [AppScope], or off.
bool _hpReduceMotion(BuildContext context) {
  final scope = HpMotionScope.maybeOf(context);
  if (scope != null) return scope.reduceMotion;
  return AppScope.maybeOf(context)?.reduceMotion ?? false;
}

/// Settings › Appearance › Celebrations (on unless turned off).
bool hpCelebrationsOn(BuildContext context) {
  final scope = HpMotionScope.maybeOf(context);
  if (scope != null) return scope.celebrations;
  return AppScope.maybeOf(context)?.celebrationsEnabled ?? true;
}

/// Settings › Appearance › Haptics, for event handlers: reads the current
/// choice without making the caller rebuild when it changes.
bool hpHapticsOn(BuildContext context) =>
    context.getInheritedWidgetOfExactType<HpMotionScope>()?.haptics ??
    AppScope.maybeRead(context)?.hapticsEnabled ??
    true;

/// True when either Android's "Remove animations" setting or Habits Pen's
/// Settings › Appearance › Reduce motion choice is enabled.
bool hpNoMotion(BuildContext context) =>
    MediaQuery.disableAnimationsOf(context) || _hpReduceMotion(context);

/// Returns [Duration.zero] when reduced/removed animations are requested.
Duration hpDuration(BuildContext context, Duration normal) =>
    hpNoMotion(context) ? Duration.zero : normal;

/// Duration for a pure opacity or colour fade (no movement). Android's
/// "Remove animations" removes it; the in-app Reduce motion choice keeps a
/// short fade ("Fades only: no sliding, bouncing or celebrations").
Duration hpFadeDuration(BuildContext context, Duration normal) {
  if (MediaQuery.disableAnimationsOf(context)) return Duration.zero;
  if (_hpReduceMotion(context)) {
    return const Duration(milliseconds: 120);
  }
  return normal;
}

/// Height of the floating frosted bottom bar (`9 + 30 + 4 + 17 + 8 = 68 dp`).
const hpBottomBarHeight = 68.0;

/// Distance from the screen's bottom edge to the top of the bottom bar for a
/// bottom system gesture inset of [inset] (`12 dp` inset + system inset).
double hpBottomBarTop(double inset) => inset + 12.0 + hpBottomBarHeight;

/// Tells descendants of [HomeShell] that the floating bottom bar is on
/// screen, so toasts rise clear of it. Pushed pages sit outside the scope.
class HpBottomBarScope extends InheritedWidget {
  const HpBottomBarScope({super.key, required super.child});

  static bool shownIn(BuildContext context) =>
      context.getInheritedWidgetOfExactType<HpBottomBarScope>() != null;

  @override
  bool updateShouldNotify(HpBottomBarScope oldWidget) => false;
}

/// Lets nested horizontal pagers (`HpSlidePager`, `TodayRoutineCarousel`)
/// cooperate with `HomeShell`'s outer tab swipe without causing rebuilds.
class HpTabSwipeScope extends InheritedWidget {
  const HpTabSwipeScope({
    super.key,
    required this.isTabSwiping,
    required this.driveEdgeDrag,
    required this.endEdgeDrag,
    required super.child,
  });

  /// True while the user is actively dragging across main tabs.
  final bool Function() isTabSwiping;

  /// Forwards an inner pager's edge overscroll drag into `HomeShell`'s swipe.
  final void Function(DragUpdateDetails details) driveEdgeDrag;

  /// Completes a swipe that was driven via [driveEdgeDrag].
  final void Function(double primaryVelocity) endEdgeDrag;

  static HpTabSwipeScope? maybeOf(BuildContext context) =>
      context.getInheritedWidgetOfExactType<HpTabSwipeScope>();

  @override
  bool updateShouldNotify(HpTabSwipeScope oldWidget) => false;
}

// ---------------------------------------------------------------- Typography

/// Typography helpers: Outfit for display/numbers, Urbanist for body/UI.
/// Enforces the 14 logical px minimum (`U7`) and never uses Urbanist weight 800.
abstract final class HpType {
  static TextStyle display(
    double size, {
    FontWeight weight = FontWeight.w600,
    Color color = HpColors.ink,
    double? letterSpacing,
    double? height,
  }) => TextStyle(
    fontFamily: HpFonts.display,
    fontSize: size < 14 ? 14 : size,
    fontWeight: weight,
    color: color,
    letterSpacing: letterSpacing,
    height: height,
    fontFeatures: const [FontFeature.tabularFigures()],
  );

  static TextStyle body(
    double size, {
    FontWeight weight = FontWeight.w500,
    Color color = HpColors.ink,
    double? letterSpacing,
    double? height,
    bool tabular = false,
  }) => TextStyle(
    fontFamily: HpFonts.body,
    fontSize: size < 14 ? 14 : size,
    // Never use weight 800 with Urbanist.
    fontWeight: weight.value >= 800 ? FontWeight.w700 : weight,
    color: color,
    letterSpacing: letterSpacing,
    height: height,
    fontFeatures: tabular ? const [FontFeature.tabularFigures()] : null,
  );
}

/// Splits trailing punctuation (`.`, `?`, `!`, `…`) so adding an orange stop
/// never doubles punctuation.
({String text, String stop}) hpSplitTrailingStop(String title) {
  final trimmed = title.trimRight();
  if (trimmed.isEmpty) return (text: '', stop: '.');
  final last = trimmed[trimmed.length - 1];
  if (last == '.' || last == '?' || last == '!' || last == '…') {
    return (text: trimmed.substring(0, trimmed.length - 1), stop: last);
  }
  return (text: trimmed, stop: '.');
}

/// Big Outfit page heading with the Habits Pen orange full stop.
class HpPageTitle extends StatelessWidget {
  const HpPageTitle(
    this.title, {
    super.key,
    this.fontSize = 40,
    this.letterSpacing = -0.8,
    this.maxLines,
    this.textAlign = TextAlign.start,
  });

  final String title;
  final double fontSize;
  final double letterSpacing;
  final int? maxLines;
  final TextAlign textAlign;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final parts = hpSplitTrailingStop(title);
    return Text.rich(
      TextSpan(
        text: parts.text,
        style: HpType.display(
          fontSize,
          weight: FontWeight.w600,
          color: tokens.ink,
          letterSpacing: letterSpacing,
          height: 1.04,
        ),
        children: [
          TextSpan(
            text: parts.stop,
            style: TextStyle(color: tokens.acc),
          ),
        ],
      ),
      textAlign: textAlign,
      maxLines: maxLines,
      overflow: maxLines == null ? TextOverflow.visible : TextOverflow.ellipsis,
    );
  }
}

/// Space between the status bar and the title row on each of the five tabs.
const hpTabTopPadding = 30.0;

/// Each tab's title row is at least this tall (Today's score ring), with the
/// title and any buttons centred in it.
const hpTabTitleRowHeight = 56.0;

/// The top of a tab (Today, Tiles, Journal, Stats, Settings): the big title
/// centred in a [hpTabTitleRowHeight] row with [trailing] buttons centred on
/// it, and an optional [subtitle] under it. Placed [hpTabTopPadding] below the
/// status bar, every tab's title sits exactly where Today's month name does,
/// at any text size (owner, 16 Dec 2026: the other titles sat 12–21 dp
/// higher).
class HpTabHeader extends StatelessWidget {
  const HpTabHeader({
    super.key,
    required this.title,
    this.trailing = const [],
    this.subtitle,
  });

  final Widget title;
  final List<Widget> trailing;
  final Widget? subtitle;

  @override
  Widget build(BuildContext context) {
    final row = ConstrainedBox(
      constraints: const BoxConstraints(minHeight: hpTabTitleRowHeight),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          Expanded(
            child: Align(alignment: Alignment.centerLeft, child: title),
          ),
          ...trailing,
        ],
      ),
    );
    if (subtitle == null) return row;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [row, subtitle!],
    );
  }
}

// ---------------------------------------------------------------- ThemeData & Backdrop

/// Status and navigation bar icon style for [theme].
SystemUiOverlayStyle hpSystemOverlayFor(HpThemeId theme) {
  final isDark = theme.isDark;
  return SystemUiOverlayStyle(
    statusBarColor: Colors.transparent,
    systemNavigationBarColor: Colors.transparent,
    systemNavigationBarDividerColor: Colors.transparent,
    statusBarIconBrightness: isDark ? Brightness.light : Brightness.dark,
    statusBarBrightness: isDark ? Brightness.dark : Brightness.light,
    systemNavigationBarIconBrightness: isDark
        ? Brightness.light
        : Brightness.dark,
  );
}

/// Status and navigation bar icon style for Light Habits Pen screens.
const hpSystemOverlay = SystemUiOverlayStyle(
  statusBarColor: Colors.transparent,
  systemNavigationBarColor: Colors.transparent,
  systemNavigationBarDividerColor: Colors.transparent,
  statusBarIconBrightness: Brightness.dark,
  statusBarBrightness: Brightness.light,
  systemNavigationBarIconBrightness: Brightness.dark,
);

final _hpThemeDataCache = <(HpThemeId, HpAccentId), ThemeData>{};

/// Builds the full Material [ThemeData] carrying [HpTokens] for [theme] and
/// [accent].
///
/// Built once per `(theme, accent)` pair and reused: a new [ThemeData] on
/// every app-level rebuild would make every widget that reads the theme
/// rebuild with it.
/// Opening and closing a page on Android:
/// - Opaque themes (Light, Dark, Black): pure GPU slide of both pages (no
///   `saveLayer` opacity or synchronous `SnapshotWidget` capture on Frame 1)
///   plus a light dimming scrim over the outgoing page.
/// - Liquid Glass: symmetric slide + fade so the transparent surfaces never
///   overlap awkwardly over the root `HpBackdrop`.
/// - Predictive back gestures delegate directly to Flutter's predictive back
///   builder.
class HpPageTransitionsBuilder extends PageTransitionsBuilder {
  const HpPageTransitionsBuilder();

  static const _flutter = PredictiveBackPageTransitionsBuilder();
  static const _flutterGlass = PredictiveBackPageTransitionsBuilder(
    fallbackColor: Colors.transparent,
  );

  @override
  Duration get transitionDuration => const Duration(milliseconds: 320);

  @override
  Duration get reverseTransitionDuration => const Duration(milliseconds: 280);

  @override
  DelegatedTransitionBuilder? get delegatedTransition => null;

  @override
  Widget buildTransitions<T>(
    PageRoute<T> route,
    BuildContext context,
    Animation<double> animation,
    Animation<double> secondaryAnimation,
    Widget child,
  ) {
    final bounded = RepaintBoundary(child: child);
    if (route.popGestureInProgress) {
      final builder = context.hp.isGlass ? _flutterGlass : _flutter;
      return builder.buildTransitions(
        route,
        context,
        animation,
        secondaryAnimation,
        bounded,
      );
    }
    if (MediaQuery.disableAnimationsOf(context)) {
      return bounded;
    }
    if (hpNoMotion(context)) {
      return FadeTransition(
        opacity: animation.drive(CurveTween(curve: Curves.easeOut)),
        child: bounded,
      );
    }
    return _HpPageTransition(
      animation: animation,
      secondaryAnimation: secondaryAnimation,
      isGlass: context.hp.isGlass,
      child: bounded,
    );
  }
}

class _HpPageTransition extends StatefulWidget {
  const _HpPageTransition({
    required this.animation,
    required this.secondaryAnimation,
    required this.isGlass,
    required this.child,
  });

  final Animation<double> animation;
  final Animation<double> secondaryAnimation;
  final bool isGlass;
  final Widget child;

  @override
  State<_HpPageTransition> createState() => _HpPageTransitionState();
}

class _HpPageTransitionState extends State<_HpPageTransition> {
  static final _opaqueInTween = Tween<Offset>(
    begin: const Offset(1.0, 0.0),
    end: Offset.zero,
  );
  static final _opaqueOutTween = Tween<Offset>(
    begin: Offset.zero,
    end: const Offset(-0.22, 0.0),
  );
  static final _glassInTween = Tween<Offset>(
    begin: const Offset(0.18, 0.0),
    end: Offset.zero,
  );
  static final _glassOutTween = Tween<Offset>(
    begin: Offset.zero,
    end: const Offset(-0.12, 0.0),
  );
  static final _reverseOpacityTween = Tween<double>(begin: 1.0, end: 0.0);

  late CurvedAnimation _inCurve;
  late CurvedAnimation _outCurve;
  late CurvedAnimation _glassInFade;
  late CurvedAnimation _glassOutFade;

  @override
  void initState() {
    super.initState();
    _initCurves();
  }

  void _initCurves() {
    _inCurve = CurvedAnimation(
      parent: widget.animation,
      curve: Curves.easeOutCubic,
      reverseCurve: Curves.easeOutCubic.flipped,
    );
    _outCurve = CurvedAnimation(
      parent: widget.secondaryAnimation,
      curve: Curves.easeOutCubic,
      reverseCurve: Curves.easeOutCubic.flipped,
    );
    _glassInFade = CurvedAnimation(
      parent: widget.animation,
      curve: const Interval(0.15, 0.90, curve: Curves.easeOut),
      reverseCurve: const Interval(0.35, 1.0, curve: Curves.easeIn),
    );
    _glassOutFade = CurvedAnimation(
      parent: widget.secondaryAnimation,
      curve: const Interval(0.0, 0.50, curve: Curves.easeOut),
      reverseCurve: const Interval(0.20, 0.85, curve: Curves.easeIn),
    );
  }

  void _disposeCurves() {
    _inCurve.dispose();
    _outCurve.dispose();
    _glassInFade.dispose();
    _glassOutFade.dispose();
  }

  @override
  void didUpdateWidget(covariant _HpPageTransition oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.animation != widget.animation ||
        oldWidget.secondaryAnimation != widget.secondaryAnimation) {
      _disposeCurves();
      _initCurves();
    }
  }

  @override
  void dispose() {
    _disposeCurves();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (widget.isGlass) {
      return FadeTransition(
        opacity: _reverseOpacityTween.animate(_glassOutFade),
        child: SlideTransition(
          position: _glassOutTween.animate(_outCurve),
          child: FadeTransition(
            opacity: _glassInFade,
            child: SlideTransition(
              position: _glassInTween.animate(_inCurve),
              child: widget.child,
            ),
          ),
        ),
      );
    }

    return SlideTransition(
      position: _opaqueOutTween.animate(_outCurve),
      child: Stack(
        fit: StackFit.passthrough,
        children: [
          SlideTransition(
            position: _opaqueInTween.animate(_inCurve),
            child: widget.child,
          ),
          Positioned.fill(
            child: IgnorePointer(
              child: AnimatedBuilder(
                animation: _outCurve,
                builder: (context, _) {
                  final a = _outCurve.value;
                  if (a <= 0.001) return const SizedBox.shrink();
                  return ColoredBox(
                    color: Colors.black.withValues(alpha: 0.14 * a),
                  );
                },
              ),
            ),
          ),
        ],
      ),
    );
  }
}

ThemeData hpThemeData(
  HpThemeId theme, {
  HpAccentId accent = HpAccentId.orange,
}) => _hpThemeDataCache[(theme, accent)] ??= _buildHpThemeData(theme, accent);

ThemeData _buildHpThemeData(HpThemeId theme, HpAccentId accent) {
  final tokens = HpTokens.forTheme(theme, accent: accent);
  final scheme = tokens.isDark
      ? ColorScheme.dark(
          primary: tokens.acc,
          onPrimary: const Color(0xFF0A0A0A),
          secondary: tokens.rev,
          onSecondary: tokens.revi,
          surface: tokens.bg,
          onSurface: tokens.ink,
          surfaceContainerLowest: tokens.bg,
          surfaceContainer: tokens.card,
          outline: tokens.line,
          outlineVariant: tokens.line2,
          error: tokens.del,
          onError: const Color(0xFF0A0A0A),
        )
      : ColorScheme.light(
          primary: tokens.acc,
          onPrimary: Colors.white,
          secondary: tokens.rev,
          onSecondary: tokens.revi,
          surface: tokens.bg,
          onSurface: tokens.ink,
          surfaceContainerLowest: tokens.bg,
          surfaceContainer: tokens.card,
          outline: tokens.line,
          outlineVariant: tokens.line2,
          error: tokens.del,
          onError: Colors.white,
        );

  return ThemeData(
    useMaterial3: true,
    brightness: tokens.isDark ? Brightness.dark : Brightness.light,
    colorScheme: scheme,
    pageTransitionsTheme: const PageTransitionsTheme(
      builders: {TargetPlatform.android: HpPageTransitionsBuilder()},
    ),
    fontFamily: HpFonts.body,
    scaffoldBackgroundColor: tokens.isGlass ? Colors.transparent : tokens.bg,
    canvasColor: tokens.isGlass ? Colors.transparent : tokens.bg,
    extensions: [tokens],
    textSelectionTheme: TextSelectionThemeData(
      cursorColor: tokens.acc,
      selectionColor: tokens.acc.withValues(alpha: tokens.isDark ? 0.28 : 0.24),
      selectionHandleColor: tokens.acc,
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor: const Color(0xFF0A0A0A),
      contentTextStyle: HpType.body(
        15,
        weight: FontWeight.w600,
        color: Colors.white,
      ),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      elevation: 10,
    ),
  );
}

/// Light Material theme for Habits Pen screens (kept for existing callers).
final ThemeData hpLightTheme = hpThemeData(HpThemeId.light);

/// Root page backdrop mounted once at `HabitsApp` (and reusable in standalone
/// previews): paints `--bg` on Light/Dark/Black and the exact 3-radial-glow
/// `#0B0B10` canvas on Liquid Glass, plus the matching system-bar overlay.
class HpBackdrop extends StatelessWidget {
  const HpBackdrop({super.key, required this.child, this.tokens});

  final Widget child;
  final HpTokens? tokens;

  @override
  Widget build(BuildContext context) {
    final t = tokens ?? context.hp;
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: hpSystemOverlayFor(t.id),
      child: Stack(
        fit: StackFit.expand,
        children: [
          Positioned.fill(child: HpBackdropFill(tokens: t)),
          child,
        ],
      ),
    );
  }
}

/// The page canvas alone: `--bg` on Light/Dark/Black, the glow canvas on
/// Liquid Glass. Used by [HpBackdrop] and by the tab-switch cover in
/// `HomeShell`, so the cover always matches the real background. Painted in
/// its own layer, once.
class HpBackdropFill extends StatefulWidget {
  const HpBackdropFill({super.key, this.tokens});

  final HpTokens? tokens;

  @override
  State<HpBackdropFill> createState() => _HpBackdropFillState();
}

class _HpBackdropFillState extends State<HpBackdropFill> {
  static int _glassMounts = 0;
  bool _countedGlass = false;

  void _syncGlassCount(bool wantsGlass) {
    if (wantsGlass == _countedGlass) return;
    _countedGlass = wantsGlass;
    if (wantsGlass) {
      _glassMounts++;
    } else {
      _glassMounts = math.max(0, _glassMounts - 1);
      if (_glassMounts == 0) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (_glassMounts == 0) _HpGlassBackdropPainter.release();
        });
      }
    }
  }

  @override
  void dispose() {
    _syncGlassCount(false);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final t = widget.tokens ?? context.hp;
    final gf = t.glassFactor.clamp(0.0, 1.0);
    _syncGlassCount(gf > 0.0);
    final ratio = MediaQuery.maybeDevicePixelRatioOf(context) ?? 1.0;

    if (gf >= 1.0) {
      return RepaintBoundary(
        child: CustomPaint(
          key: const ValueKey('hp-glass-backdrop'),
          painter: _HpGlassBackdropPainter(
            pixelRatio: ratio,
            accent: t.accentId,
            glowColors: t.glassGlows,
          ),
        ),
      );
    }
    if (gf <= 0.0) {
      return RepaintBoundary(
        child: ColoredBox(
          key: ValueKey('hp-backdrop-${t.id.name}'),
          color: t.bg,
        ),
      );
    }
    return RepaintBoundary(
      child: Stack(
        fit: StackFit.expand,
        children: [
          ColoredBox(color: t.bg),
          Opacity(
            opacity: gf,
            child: CustomPaint(
              painter: _HpGlassBackdropPainter(
                pixelRatio: ratio,
                accent: t.accentId,
                glowColors: t.glassGlows,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Liquid Glass's canvas: `#0B0B10` and three soft colour glows.
///
/// Drawn once into a picture the size of the screen and reused (15 Dec
/// 2026): Impeller works the three screen-sized gradients out again on every
/// frame, which cost a Galaxy A15 about 4 ms a frame (Today scrolling 19.8 ms
/// -> 15.5 ms; switching tabs 18.1 -> 12.2). The picture has the screen's own
/// pixels, so it looks the same (checked pixel by pixel on the phone).
class _HpGlassBackdropPainter extends CustomPainter {
  const _HpGlassBackdropPainter({
    this.pixelRatio = 1.0,
    this.accent = HpAccentId.orange,
    required this.glowColors,
  });

  final double pixelRatio;
  final HpAccentId accent;
  final List<Color> glowColors;

  /// The glows drawn once, for one size, pixel ratio, and accent.
  static ({ui.Image image, Size size, double ratio, HpAccentId accent})?
  _cached;

  /// Frees the picture (a screen's worth of memory) once no theme needs it.
  static void release() {
    _cached?.image.dispose();
    _cached = null;
  }

  static const _base = Color(0xFF0B0B10);
  static const _glowGeometry = [
    // radial-gradient(60% 40% at 15% 10%, ..., transparent 70%)
    (cx: 0.15, cy: 0.10, rx: 0.60, ry: 0.40),
    // radial-gradient(55% 45% at 90% 35%, ..., transparent 70%)
    (cx: 0.90, cy: 0.35, rx: 0.55, ry: 0.45),
    // radial-gradient(60% 45% at 30% 85%, ..., transparent 70%)
    (cx: 0.30, cy: 0.85, rx: 0.60, ry: 0.45),
  ];

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    var cached = _cached;
    if (cached == null ||
        cached.size != size ||
        cached.ratio != pixelRatio ||
        cached.accent != accent) {
      cached?.image.dispose();
      final recorder = ui.PictureRecorder();
      final c = Canvas(recorder)..scale(pixelRatio);
      _paintGlows(c, size);
      final picture = recorder.endRecording();
      final image = picture.toImageSync(
        (size.width * pixelRatio).ceil(),
        (size.height * pixelRatio).ceil(),
      );
      picture.dispose();
      _cached = cached = (
        image: image,
        size: size,
        ratio: pixelRatio,
        accent: accent,
      );
    }
    final image = cached.image;
    canvas.drawImageRect(
      image,
      Offset.zero & Size(image.width.toDouble(), image.height.toDouble()),
      Offset.zero & Size(image.width / pixelRatio, image.height / pixelRatio),
      Paint()..filterQuality = FilterQuality.none,
    );
  }

  void _paintGlows(Canvas canvas, Size size) {
    final bounds = Offset.zero & size;
    canvas.drawRect(bounds, Paint()..color = _base);
    if (size.width <= 0 || size.height <= 0) return;

    for (var i = 0; i < _glowGeometry.length; i++) {
      final g = _glowGeometry[i];
      final color = glowColors[i % glowColors.length];
      final rx = size.width * g.rx;
      final ry = size.height * g.ry;
      if (rx <= 0 || ry <= 0) continue;
      canvas.save();
      canvas.translate(size.width * g.cx, size.height * g.cy);
      canvas.scale(1.0, ry / rx);
      final paint = Paint()
        ..shader = ui.Gradient.radial(
          Offset.zero,
          rx,
          [color, color.withValues(alpha: 0)],
          const [0.0, 0.70],
        );
      canvas.drawCircle(Offset.zero, rx, paint);
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(_HpGlassBackdropPainter oldDelegate) =>
      oldDelegate.pixelRatio != pixelRatio || oldDelegate.accent != accent;
}

/// Applies frosted backdrop blur & Liquid Glass top specular edge when active.
class HpFrost extends StatelessWidget {
  const HpFrost({
    super.key,
    required this.borderRadius,
    required this.child,
    this.sigma = 0,
    this.topHighlight,
    this.shadows = const [],
  });

  final BorderRadius borderRadius;
  final Widget child;
  final double sigma;
  final Color? topHighlight;
  final List<BoxShadow> shadows;

  @override
  Widget build(BuildContext context) {
    Widget body = child;
    if (topHighlight != null) {
      body = CustomPaint(
        foregroundPainter: _TopHighlightPainter(
          borderRadius: borderRadius,
          color: topHighlight!,
        ),
        child: body,
      );
    }
    if (shadows.isNotEmpty) {
      return DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: borderRadius,
          boxShadow: shadows,
        ),
        child: body,
      );
    }
    return body;
  }
}

class _TopHighlightPainter extends CustomPainter {
  const _TopHighlightPainter({required this.borderRadius, required this.color});

  final BorderRadius borderRadius;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final tlx = math.min(borderRadius.topLeft.x, size.width / 2);
    final tly = math.min(borderRadius.topLeft.y, size.height / 2);
    final trx = math.min(borderRadius.topRight.x, size.width / 2);
    final try_ = math.min(borderRadius.topRight.y, size.height / 2);

    double cornerInset(double rx, double ry) {
      if (rx <= 0 || ry <= 0.5) return 0.0;
      final ratio = (ry - 0.5) / ry;
      final sq = math.max(0.0, 1.0 - ratio * ratio);
      return rx * (1.0 - math.sqrt(sq));
    }

    final left = math.max(tlx * 0.35, cornerInset(tlx, tly));
    final right = size.width - math.max(trx * 0.35, cornerInset(trx, try_));
    if (right <= left) return;

    final paint = Paint()
      ..color = color
      ..strokeWidth = 1.0
      ..style = PaintingStyle.stroke;
    // Draw subtle 1 px specular top edge matching `inset 0 1px 0 rgba(...)`
    // without a full-card clipRRect stencil pass.
    canvas.drawLine(Offset(left, 0.5), Offset(right, 0.5), paint);
  }

  @override
  bool shouldRepaint(_TopHighlightPainter old) =>
      old.color != color || old.borderRadius != borderRadius;
}

/// Wraps a Habits Pen screen in the active theme's system-bar overlay and
/// canvas fill (transparent on Liquid Glass so [HpBackdrop] shows through).
class HpSurface extends StatelessWidget {
  const HpSurface({super.key, required this.child, this.background});

  final Widget child;
  final Color? background;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fill =
        background ?? (tokens.isGlass ? Colors.transparent : tokens.bg);
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: hpSystemOverlayFor(tokens.id),
      child: ColoredBox(
        color: fill,
        child: DefaultTextStyle(
          style: HpType.body(15, weight: FontWeight.w500, color: tokens.ink),
          child: child,
        ),
      ),
    );
  }
}

/// Pressable control that shrinks to [pressedScale] on press, stopping motion
/// when reduced motion is enabled.
class HpPress extends StatefulWidget {
  const HpPress({
    super.key,
    required this.child,
    this.onTap,
    this.onLongPress,
    this.pressedScale = 0.96,
    this.pressDuration = const Duration(milliseconds: 150),
    this.forcedPressed = false,
    this.semanticLabel,
    this.selected,
    this.toggled,
    this.enabled = true,
    this.minTap = 0,
  });

  /// Smallest width and height of the tappable area (use 48 for small
  /// controls: the visual stays as drawn, centred in the larger area).
  final double minTap;

  final Widget child;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final double pressedScale;
  final Duration pressDuration;

  /// Visually holds the pressed state (used by the welcome preview's demo).
  final bool forcedPressed;
  final String? semanticLabel;
  final bool? selected;
  final bool? toggled;
  final bool enabled;

  @override
  State<HpPress> createState() => _HpPressState();
}

class _HpPressState extends State<HpPress> {
  bool _down = false;

  void _setDown(bool down) {
    if (_down == down) return;
    setState(() => _down = down);
  }

  @override
  Widget build(BuildContext context) {
    final active =
        widget.enabled && (widget.onTap != null || widget.onLongPress != null);
    final noMotion = hpNoMotion(context);
    final pressed = (_down || widget.forcedPressed) && active && !noMotion;
    final content = GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: active ? (_) => _setDown(true) : null,
      onTapUp: active ? (_) => _setDown(false) : null,
      onTapCancel: active ? () => _setDown(false) : null,
      onTap: active ? widget.onTap : null,
      onLongPress: active ? widget.onLongPress : null,
      child: AnimatedScale(
        scale: pressed ? widget.pressedScale : 1.0,
        duration: noMotion ? Duration.zero : widget.pressDuration,
        curve: HpCurves.easeOut,
        child: widget.minTap > 0
            ? ConstrainedBox(
                constraints: BoxConstraints(
                  minWidth: widget.minTap,
                  minHeight: widget.minTap,
                ),
                child: Center(
                  widthFactor: 1,
                  heightFactor: 1,
                  child: widget.child,
                ),
              )
            : widget.child,
      ),
    );
    // Always a button node for TalkBack: a labelled control hides what is
    // inside it; an unlabelled one reads (and keeps) its inner controls.
    return Semantics(
      container: true,
      button: true,
      enabled: active,
      label: widget.semanticLabel,
      selected: widget.selected,
      toggled: widget.toggled,
      excludeSemantics: widget.semanticLabel != null,
      child: content,
    );
  }
}

/// Lets a tap up to [slop] outside its child land on the child, as if it had
/// hit the child's nearest edge. Layout and painting don't change.
///
/// For grids with gaps (the Stats and habit page calendars): give each day
/// half the gap on every side, and each week row half the gap above and
/// below, so a tap between two days opens the nearer one instead of nothing.
/// Only points inside the parent can reach it, so the parent (the Row or
/// Column holding the cells and their gaps) must contain the gap.
class HpHitSlop extends SingleChildRenderObjectWidget {
  const HpHitSlop({super.key, required this.slop, super.child});

  final EdgeInsets slop;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      RenderHpHitSlop(slop);

  @override
  void updateRenderObject(BuildContext context, RenderHpHitSlop renderObject) {
    renderObject.slop = slop;
  }
}

class RenderHpHitSlop extends RenderProxyBox {
  RenderHpHitSlop(this.slop);

  /// Read only while hit testing, so changing it needs no layout or paint.
  EdgeInsets slop;

  @override
  bool hitTest(BoxHitTestResult result, {required Offset position}) {
    if (!slop.inflateRect(Offset.zero & size).contains(position)) return false;
    // Just inside the far edges: a Size contains 0 <= x < width.
    final inside = Offset(
      position.dx.clamp(0.0, math.max(0.0, size.width - 0.001)),
      position.dy.clamp(0.0, math.max(0.0, size.height - 0.001)),
    );
    if (hitTestChildren(result, position: inside)) {
      result.add(BoxHitTestEntry(this, inside));
      return true;
    }
    return false;
  }
}

/// Shows the Habits Pen floating `#0A0A0A` pill toast (`radius 16 dp`,
/// `#27272A` / `#FDBA74` Undo pill), clearing the bottom bar cleanly.
void showHpToast(
  BuildContext context,
  String message, {
  bool isError = false,

  /// Overrides the computed clearance above the screen's bottom (rarely
  /// needed): by default the toast rises above the floating bottom bar when
  /// the page has one, and above the system inset otherwise.
  double? bottomMargin,
  String? actionLabel,
  VoidCallback? onAction,

  /// How long it stays (default 6 s with an action, 4.5 s without).
  Duration? duration,

  /// Called when the toast closes (`undone` is true only when the user tapped
  /// [actionLabel]).
  void Function(bool undone)? onDismiss,
}) {
  final messenger = ScaffoldMessenger.maybeOf(context);
  if (messenger == null) return;
  final tokens = context.hp;
  final barShown = HpBottomBarScope.shownIn(context);
  final inset = MediaQuery.paddingOf(context).bottom;
  // The scaffold already keeps a floating toast above the system inset, so
  // the margin is only what is left to clear: the bar (plus 14 dp) or 24 dp.
  final margin =
      bottomMargin ??
      (barShown ? math.max(24.0, hpBottomBarTop(inset) + 14 - inset) : 24.0);
  var undone = false;
  messenger.hideCurrentSnackBar();
  final controller = messenger.showSnackBar(
    SnackBar(
      behavior: SnackBarBehavior.floating,
      backgroundColor: const Color(0xFF0A0A0A),
      elevation: 10,
      duration:
          duration ?? Duration(milliseconds: actionLabel != null ? 6000 : 4500),
      margin: EdgeInsets.fromLTRB(20, 0, 20, margin),
      padding: EdgeInsets.fromLTRB(
        18,
        actionLabel != null ? 4 : 12,
        actionLabel != null ? 10 : 18,
        actionLabel != null ? 4 : 12,
      ),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: tokens.isDark
            ? const BorderSide(color: Color(0x1AFFFFFF), width: 1)
            : BorderSide.none,
      ),
      content: Row(
        children: [
          HpIcon(
            isError ? HpIconName.info : HpIconName.check,
            size: 17,
            color: tokens.toastIcon,
            strokeWidth: 2.3,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              message,
              style: HpType.body(
                15,
                weight: FontWeight.w600,
                color: Colors.white,
              ),
            ),
          ),
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(width: 10),
            Semantics(
              button: true,
              container: true,
              label: actionLabel,
              excludeSemantics: true,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: () {
                  undone = true;
                  messenger.hideCurrentSnackBar(
                    reason: SnackBarClosedReason.action,
                  );
                  onAction();
                },
                // 48 dp tall hit area around the 36 dp pill.
                child: ConstrainedBox(
                  constraints: const BoxConstraints(
                    minWidth: 48,
                    minHeight: 48,
                  ),
                  child: Center(
                    widthFactor: 1,
                    child: Container(
                      height: 36,
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      decoration: BoxDecoration(
                        color: const Color(0xFF27272A),
                        borderRadius: BorderRadius.circular(999),
                      ),
                      alignment: Alignment.center,
                      child: Text(
                        actionLabel,
                        style: HpType.body(
                          15,
                          weight: FontWeight.w700,
                          color: tokens.toastAction,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    ),
  );
  if (onDismiss != null) {
    controller.closed.then((_) => onDismiss(undone));
  }
}

/// Habits Pen styled "Update required" banner for Today when the app is older
/// than the server's minimum version (restyled across all 4 themes).
class HpUpdateRequiredCard extends StatelessWidget {
  const HpUpdateRequiredCard({super.key});

  @override
  Widget build(BuildContext context) {
    final sync = AppScope.of(context).sync;
    return ListenableBuilder(
      listenable: sync,
      builder: (context, _) {
        if (!sync.outdated) return const SizedBox.shrink();
        final tokens = context.hp;
        final radius = BorderRadius.circular(24);
        return Padding(
          padding: const EdgeInsets.only(bottom: 14),
          child: HpFrost(
            borderRadius: radius,
            sigma: tokens.surfaceBlurSigma,
            topHighlight: tokens.hairTopHighlight,
            child: Container(
              padding: const EdgeInsets.all(16),
              decoration: BoxDecoration(
                color: tokens.card,
                borderRadius: radius,
                border: Border.all(
                  color: tokens.isGlass ? tokens.hairBorder : tokens.line,
                ),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    width: 44,
                    height: 44,
                    decoration: BoxDecoration(
                      color: tokens.acc.withValues(alpha: 0.14),
                      borderRadius: BorderRadius.circular(14),
                    ),
                    alignment: Alignment.center,
                    child: HpIcon(HpIconName.info, size: 22, color: tokens.acc),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          updateRequiredTitle,
                          style: HpType.display(
                            17,
                            weight: FontWeight.w600,
                            color: tokens.ink,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          updateRequiredMessage,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.35,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

/// A whole number that counts up smoothly from 0 on first mount, skipping
/// animation when reduced motion is enabled.
class HpCountUp extends StatelessWidget {
  const HpCountUp(
    this.value, {
    super.key,
    this.suffix = '',
    this.prefix = '',
    this.style,
    this.duration = const Duration(milliseconds: 520),
  });

  final int value;
  final String prefix;
  final String suffix;
  final TextStyle? style;
  final Duration duration;

  @override
  Widget build(BuildContext context) {
    if (hpNoMotion(context)) {
      return Text('$prefix$value$suffix', style: style);
    }
    return TweenAnimationBuilder<double>(
      tween: Tween(begin: 0, end: value.toDouble()),
      duration: duration,
      curve: HpCurves.easeOut,
      builder: (context, shown, _) =>
          Text('$prefix${shown.round()}$suffix', style: style),
    );
  }
}

// ---------------------------------------------------------------- Tabs

/// Tells a tab's widgets whether that tab is the one on screen. [HomeShell]
/// keeps all five tabs alive; the hidden ones don't redo work for changes
/// nobody can see (see [HpActiveListenableBuilder]).
class HpTabActive extends InheritedWidget {
  const HpTabActive({super.key, required this.active, required super.child});

  final bool active;

  /// True outside [HomeShell] (pages, sheets, tests).
  static bool of(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<HpTabActive>()?.active ?? true;

  @override
  bool updateShouldNotify(HpTabActive oldWidget) => active != oldWidget.active;
}

/// A [ListenableBuilder] that waits while its tab is hidden: changes made
/// meanwhile cause one rebuild when the tab comes back on screen, instead of
/// a rebuild (and the figures it recomputes) on every change. Showing or
/// hiding a tab that missed nothing rebuilds nothing: the last build is
/// reused.
class HpActiveListenableBuilder extends StatefulWidget {
  const HpActiveListenableBuilder({
    super.key,
    required this.listenable,
    required this.builder,
    this.child,
  });

  final Listenable listenable;
  final TransitionBuilder builder;
  final Widget? child;

  @override
  State<HpActiveListenableBuilder> createState() =>
      _HpActiveListenableBuilderState();
}

class _HpActiveListenableBuilderState extends State<HpActiveListenableBuilder> {
  bool _active = true;

  /// The last build, reused while nothing it shows has changed.
  Widget? _built;

  /// Something changed since [_built] was made.
  bool _stale = true;

  @override
  void initState() {
    super.initState();
    widget.listenable.addListener(_changed);
  }

  @override
  void didUpdateWidget(HpActiveListenableBuilder oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.listenable != widget.listenable) {
      oldWidget.listenable.removeListener(_changed);
      widget.listenable.addListener(_changed);
    }
    _stale = true; // a new builder or child
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final active = HpTabActive.of(context);
    // Only the tab being shown or hidden: changes missed while hidden have
    // already marked the build stale; otherwise the last build still holds.
    // Any other dependency (theme, text size...) builds afresh.
    if (active == _active) _stale = true;
    _active = active;
  }

  @override
  void dispose() {
    widget.listenable.removeListener(_changed);
    super.dispose();
  }

  void _changed() {
    _stale = true;
    if (_active) setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    if (_stale || _built == null) {
      _built = widget.builder(context, widget.child);
      _stale = false;
    }
    return _built!;
  }
}

// ---------------------------------------------------------------- Screen snapshot

/// A still picture of the whole app, taken from the root boundary that the
/// theme cross-dissolve also uses (`main.dart`).
///
/// A blur or a half-covered screen behind a sheet or menu otherwise costs a
/// full redraw of everything underneath on every frame (Impeller keeps no
/// cache of unchanged layers): on a Galaxy A15 that alone was 9 ms of the
/// 11 ms a 90 Hz frame has. Drawing one picture instead is close to free.
abstract final class HpScreenSnapshot {
  /// Set by the app while it is showing; null in widget tests that pump a
  /// single screen, where callers keep their live fallback.
  static GlobalKey? boundary;

  /// The screen as last painted, [scale] times its logical size in pixels,
  /// or null when there is nothing to take it from.
  static ui.Image? capture({required double scale}) {
    final object = boundary?.currentContext?.findRenderObject();
    if (object is! RenderRepaintBoundary || !object.hasSize) return null;
    try {
      return object.toImageSync(pixelRatio: scale);
    } catch (_) {
      return null;
    }
  }

  /// [source] blurred by [sigma] of its own pixels, as a new picture.
  static ui.Image blurred(ui.Image source, double sigma) {
    final recorder = ui.PictureRecorder();
    final canvas = Canvas(recorder);
    canvas.drawImage(
      source,
      Offset.zero,
      Paint()
        ..filterQuality = FilterQuality.low
        ..imageFilter = ui.ImageFilter.blur(
          sigmaX: sigma,
          sigmaY: sigma,
          tileMode: TileMode.clamp,
        ),
    );
    final picture = recorder.endRecording();
    try {
      return picture.toImageSync(source.width, source.height);
    } finally {
      picture.dispose();
    }
  }
}

/// One spacing scale for every screen, on a 4 dp grid: gaps inside a control
/// ([xs], [s]), between a label and its control ([m]), between cards ([l]),
/// between sections of a form or page ([xl]) and before a page's end ([xxl]).
abstract final class HpSpace {
  static const xs = 4.0;
  static const s = 8.0;
  static const m = 12.0;
  static const l = 16.0;
  static const xl = 24.0;
  static const xxl = 32.0;

  /// Left and right of a sheet's content (editors).
  static const page = 20.0;

  /// Left and right of a tab's content (Today, Tiles, Stats, Settings).
  static const tab = 18.0;
}
