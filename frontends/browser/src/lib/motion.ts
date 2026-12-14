// The Habits Pen motion rule for the account pages (the owner's design, 25
// November 2026; kept exactly as given): every element that differs between
// log in and sign up is a Swap (components/auth/swap.tsx) styled by slotStyle.

import type { CSSProperties } from "react";

export type Mode = "login" | "signup";

const IN = "cubic-bezier(0.22, 1, 0.36, 1)";
const OUT = "cubic-bezier(0.4, 0, 1, 1)";

type SlotOpts = { dx?: number; dy?: number; delay?: number; scale?: number };

/**
 * One rule for every element that changes between log in and sign up:
 * the leaving copy exits fast and soft (no delay), the arriving copy follows
 * a beat later and settles. Log-in copy rests to the left (negative dx),
 * sign-up copy to the right, so text always travels with the toggle pill.
 */
export function slotStyle(
  active: boolean,
  { dx = 0, dy = 0, delay = 0, scale }: SlotOpts = {},
): CSSProperties {
  if (active) {
    return {
      opacity: 1,
      transform: "translate3d(0, 0, 0)",
      filter: "blur(0px)",
      transition: `opacity 0.42s ${IN} ${delay}ms, transform 0.62s ${IN} ${delay}ms, filter 0.42s ${IN} ${delay}ms`,
    };
  }
  return {
    opacity: 0,
    transform: `translate3d(${dx}px, ${dy}px, 0)${scale ? ` scale(${scale})` : ""}`,
    filter: "blur(6px)",
    pointerEvents: "none",
    transition: `opacity 0.18s ${OUT}, transform 0.24s ${OUT}, filter 0.18s ${OUT}`,
  };
}
