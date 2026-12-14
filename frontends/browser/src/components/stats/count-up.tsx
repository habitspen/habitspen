"use client";

import { useEffect, useRef } from "react";
import { motionReduced } from "@/lib/appearance";

/**
 * Counts a number from 0 to [value] over 900 ms (ease-out cubic) after a
 * 150 ms beat, writing directly to the DOM so React never re-renders per
 * frame. Instant when the device or Settings asks for less motion.
 */
export function HpCountUp({ value }: { value: number }) {
  const ref = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (motionReduced() || value === 0) {
      el.textContent = String(value);
      return;
    }
    el.textContent = "0";
    let raf = 0;
    const t0 = performance.now() + 150;
    const step = (now: number) => {
      const x = Math.min(1, Math.max(0, (now - t0) / 900));
      const eased = 1 - Math.pow(1 - x, 3);
      el.textContent = String(Math.round(value * eased));
      if (x < 1) {
        raf = requestAnimationFrame(step);
      }
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [value]);

  return <span ref={ref}>{value}</span>;
}
