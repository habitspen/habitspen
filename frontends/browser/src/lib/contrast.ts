// WCAG 2.1 contrast maths: sRGB colours, relative luminance, contrast ratio,
// and alpha compositing (for translucent fills over a known surface). Used by
// the colour tests (lib/hp-days.test.ts) so the "passes AA" claims are
// computed from the shipping values, never typed in by hand.

export interface Rgb {
  r: number;
  g: number;
  b: number;
}
export interface Rgba extends Rgb {
  a: number;
}

/** "#rgb", "#rrggbb", "rgb(r g b)", "rgb(r g b / a)" or "rgba(r, g, b, a)". */
export function parseColor(input: string): Rgba {
  const s = input.trim().toLowerCase();
  const hex = /^#([0-9a-f]{3}|[0-9a-f]{6})$/.exec(s);
  if (hex) {
    const h =
      hex[1].length === 3
        ? hex[1]
            .split("")
            .map((c) => c + c)
            .join("")
        : hex[1];
    return {
      r: parseInt(h.slice(0, 2), 16),
      g: parseInt(h.slice(2, 4), 16),
      b: parseInt(h.slice(4, 6), 16),
      a: 1,
    };
  }
  const fn = /^rgba?\(([^)]+)\)$/.exec(s);
  if (fn) {
    const parts = fn[1].split(/[\s,/]+/).filter(Boolean);
    if (parts.length >= 3) {
      const [r, g, b] = parts.slice(0, 3).map(Number);
      let a = 1;
      if (parts[3] !== undefined) {
        a = parts[3].endsWith("%")
          ? Number(parts[3].slice(0, -1)) / 100
          : Number(parts[3]);
      }
      if ([r, g, b, a].every(Number.isFinite)) return { r, g, b, a };
    }
  }
  throw new Error(`Unsupported colour: ${input}`);
}

function linear(channel: number): number {
  const c = channel / 255;
  return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
}

/** The WCAG relative luminance of an opaque colour (0 = black, 1 = white). */
export function luminance(color: string | Rgb): number {
  const { r, g, b } = typeof color === "string" ? parseColor(color) : color;
  return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
}

/**
 * Lays [fg] (with its own alpha, or [alpha]) over the opaque [bg]; returns
 * the opaque colour the eye sees.
 */
export function composite(
  fg: string | Rgba,
  bg: string | Rgb,
  alpha?: number,
): Rgb {
  const f = typeof fg === "string" ? parseColor(fg) : fg;
  const b = typeof bg === "string" ? parseColor(bg) : bg;
  const a = alpha ?? f.a;
  return {
    r: Math.round(f.r * a + b.r * (1 - a)),
    g: Math.round(f.g * a + b.g * (1 - a)),
    b: Math.round(f.b * a + b.b * (1 - a)),
  };
}

/**
 * The WCAG contrast ratio, 1 to 21, of [fg] on [bg]. A translucent [fg] is
 * composited over [bg] first.
 */
export function contrastRatio(fg: string | Rgba, bg: string | Rgb): number {
  const back = typeof bg === "string" ? parseColor(bg) : bg;
  const front = typeof fg === "string" ? parseColor(fg) : fg;
  const seen = front.a < 1 ? composite(front, back) : front;
  const l1 = luminance(seen);
  const l2 = luminance(back);
  const [hi, lo] = l1 >= l2 ? [l1, l2] : [l2, l1];
  return (hi + 0.05) / (lo + 0.05);
}

/** WCAG AA: 4.5 for text, 3 for large text and UI parts. */
export const AA_TEXT = 4.5;
export const AA_UI = 3;
