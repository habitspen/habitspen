"use client";

import { useRef, useState, type CSSProperties, type PointerEvent } from "react";

const EASE = "0.6s cubic-bezier(0.25, 0.8, 0.25, 1)";

type Opts = {
  count: number;
  initial?: number;
  /** px between card centres before perspective */
  spacing: number;
  /** colour of the haze laid over cards behind the front one */
  haze: string;
  hazeMax: number;
  /** depth-of-field: cards behind the front one get a soft blur (Today screen) */
  depthBlur?: boolean;
  /** shadow for a card at distance `near` (0 = front, 1 = side) */
  shadow?: (near: number) => string;
};

/**
 * Cover-flow carousel: cards slide on X, sink on Z and turn on Y; drag or flick to move,
 * edge resistance at the ends, the arriving card focuses in (blur -> sharp).
 * Drag left = next, drag right = previous.
 */
export function useCoverFlow({
  count,
  initial = 0,
  spacing,
  haze,
  hazeMax,
  depthBlur = false,
  shadow,
}: Opts) {
  const [rawIdx, setIdx] = useState(initial);
  const [dx, setDx] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [arrive, setArrive] = useState({ n: 0, i: -1 });
  const start = useRef<{ x: number; t: number } | null>(null);

  const idx = count > 0 ? Math.max(0, Math.min(count - 1, rawIdx)) : 0;

  const go = (i: number) => {
    if (count <= 0) return;
    const next = Math.max(0, Math.min(count - 1, i));
    if (next === idx) return;
    setIdx(next);
    setArrive((a) => ({ n: a.n + 1, i: next }));
    setDx(0);
  };

  const end = () => {
    if (!start.current) return;
    const flick = Date.now() - start.current.t < 260 && Math.abs(dx) > 18;
    const limit = flick ? 18 : 60;
    start.current = null;
    setDragging(false);
    if (dx < -limit) go(idx + 1);
    else if (dx > limit) go(idx - 1);
    setDx(0);
  };

  const handlers = {
    onPointerDown: (e: PointerEvent<HTMLElement>) => {
      start.current = { x: e.clientX, t: Date.now() };
      try {
        e.currentTarget.setPointerCapture(e.pointerId);
      } catch {}
      setDragging(true);
      setDx(0);
    },
    onPointerMove: (e: PointerEvent<HTMLElement>) => {
      if (start.current) setDx(e.clientX - start.current.x);
    },
    onPointerUp: end,
    onPointerCancel: end,
  };

  let d = dx;
  if ((idx === 0 && d > 0) || (idx === count - 1 && d < 0)) d *= 0.35; // edge resistance
  const frac = d / spacing;
  const transition = dragging
    ? "none"
    : `transform ${EASE}, opacity ${EASE}, box-shadow ${EASE}, filter ${EASE}`;

  const card = (i: number) => {
    const p = i - idx + frac;
    const a = Math.min(Math.abs(p), 1.6);
    const near = Math.min(Math.abs(p), 1);
    const mid = Math.abs(p) <= 1 ? 1 - Math.abs(1 - 2 * Math.abs(p)) : 0; // 1 when two cards overlap
    const rot = Math.max(-1.4, Math.min(1.4, p)) * -18;
    const front = Math.round(Math.abs(p)) === 0;
    const blur = depthBlur
      ? dragging
        ? 1.2 * near + 1.2 * mid
        : front
          ? 0
          : 1.2
      : 0;
    const arriving = !dragging && arrive.n > 0 && arrive.i === i;
    const style: CSSProperties = {
      transform: `translateX(${(p * spacing).toFixed(1)}px) translateZ(${(-a * 150).toFixed(1)}px) rotateY(${rot.toFixed(1)}deg)`,
      zIndex: front ? 10 : Math.max(1, Math.round(8 - a * 4)),
      pointerEvents: front ? "auto" : "none",
      opacity: Math.abs(p) > 1.5 ? 0 : 1,
      boxShadow: shadow
        ? shadow(near)
        : `0 ${Math.round(18 - near * 10)}px ${Math.round(48 - near * 20)}px -18px rgb(10 10 10 / ${(0.3 - near * 0.2).toFixed(2)})`,
      filter: `blur(${blur.toFixed(2)}px)`,
      transition,
      animation:
        arriving && depthBlur
          ? `${arrive.n % 2 ? "hp-appearA" : "hp-appearB"} 0.65s cubic-bezier(0.22, 1, 0.36, 1)`
          : undefined,
    };
    const hazeStyle: CSSProperties = {
      background: haze,
      opacity: +(near * hazeMax).toFixed(3),
      transition,
    };
    return { style, hazeStyle, front };
  };

  return { idx, go, handlers, card, dragging };
}
