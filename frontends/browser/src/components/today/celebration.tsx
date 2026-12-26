"use client";

import type { CSSProperties } from "react";

/**
 * 100% celebration adapted to the 56 px header ScoreRing (U5):
 * When today crosses into exact 100% (server-confirmed, Celebrations ON, motion
 * not reduced), subtle shockwave rings in the accent colour expand from the score ring, tiny
 * embers rise, and a compact flame badge ignites on the ring's corner without
 * adding any extra summary bar. At rest (or Celebrations OFF / Reduce Motion),
 * rings and embers stay hidden and the flame badge sits still.
 */
const RING_EMBERS: readonly [
  dx0: number,
  dx: number,
  r: number,
  color: string,
][] = [
  [-6, -12, 2.2, "#F59E0B"],
  [5, 10, 2, "var(--accent-lt)"],
  [0, -3, 1.8, "var(--accent-toast-action)"],
  [-3, 13, 2, "#F59E0B"],
  [6, -14, 1.8, "var(--accent-lt)"],
];

export function ScoreRingCelebration({
  live,
  still = false,
}: {
  live: boolean;
  /** Celebrations switched off (Settings › Appearance): badge rests still. */
  still?: boolean;
}) {
  const cls = (name: string) => `hp-cel__${name}${live ? " is-live" : ""}`;
  return (
    <>
      <svg
        aria-hidden="true"
        width={56}
        height={56}
        viewBox="0 0 56 56"
        overflow="visible"
        className={`hp-cel${still ? " hp-cel--still" : ""}`}
      >
        {[0, 1, 2].map((i) => (
          <circle
            key={i}
            className={`hp-cel-fx ${cls("ring")} hp-cel__ring--${i}`}
            cx={28}
            cy={28}
            r={25}
            fill="none"
            stroke="var(--acc)"
            strokeWidth={2.2}
          />
        ))}
        {RING_EMBERS.map(([dx0, dx, r, color], i) => (
          <circle
            key={i}
            className={`hp-cel-fx ${cls("ember")} hp-cel__ember--${i}`}
            cx={28 + dx0}
            cy={12}
            r={r}
            fill={color}
            style={{ "--dx": `${dx}px` } as CSSProperties}
          />
        ))}
      </svg>
      <span
        aria-hidden="true"
        className={`hp-cel-flame${live ? " is-live" : ""}${still ? " is-still" : ""}`}
      >
        <svg width={12} height={12} viewBox="0 0 24 24" fill="var(--acc)">
          <path d="M12 23c-4.4 0-8-3-8-7.5 0-4 2.5-6.3 4-8.3.3 2.3 1.3 3.3 2.7 3.6-.7-3.3-.3-6.6 1.3-9.8 2.3 4.3 8 7.3 8 14.5 0 4.5-3.6 7.5-8 7.5z" />
        </svg>
      </span>
    </>
  );
}
