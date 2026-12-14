// The landing page's colours that need contrast care, in one place so the
// tests (lib/hp-days.test.ts) can compute their WCAG ratios.

export const LANDING_COLORS = {
  /** The final call-to-action band and the hero's "New" pill: white text on it is 5.2:1. */
  ctaBg: "#C2410C",
  /** The two decorative circles in the band (white at these opacities); the text over them stays 4.5:1. */
  ctaBubbleAlphas: [0.06, 0.05],
  /** The routines showcase's inactive dot: 7.7:1 on the black panel. */
  dotOff: "#A1A1AA",
  /** The black panel behind the routines showcase. */
  panel: "#0A0A0A",
} as const;
