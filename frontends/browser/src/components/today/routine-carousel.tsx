"use client";

import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
  type MouseEvent,
} from "react";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { HpIcon as Icon } from "@/lib/icons";
import type { TodayRoutineCard } from "@/lib/today-view";

export interface RoutineCarouselProps {
  routines: TodayRoutineCard[];
  /** Selected day ("YYYY-MM-DD"): switching days re-centres on that day's next routine. */
  day: string;
  isFuture?: boolean;
  /** The routine whose time it is (today only, todayCurrentRoutine); null or
   * undefined hides "Current". */
  currentIndex?: number | null;
  /** Toggle a habit from inside an open Snap Card (updates the shared Today cache). */
  onTickHabit: (habitId: string) => void;
}

/**
 * Routine Snap Cards:
 * - Phone (<1024px): CSS scroll-snap carousel (82% width, 10px gap), initially
 *   centred on the next routine (preserving focus across ticks), dimming
 *   non-centred cards to scale(.96)/opacity(.72) with animated pagination dots.
 * - Desktop (>=1024px, U6): stacked full-width cards in the right column so
 *   titles and status pills never overlap.
 * - Tapping a card header (or closed card) unfolds its due habits in-place:
 *   the footer's arrow turns over ("Tap to open" / "Close") and the rows fold
 *   open or closed (12 Dec 2026, as on the phone).
 * - On today, "Current" beside the dots slides to the routine whose time it is.
 */
export function RoutineCarousel({
  routines,
  day,
  isFuture = false,
  currentIndex = null,
  onTickHabit,
}: RoutineCarouselProps) {
  const motionPref = useMotionChoice();
  const count = routines.length;
  const featuredIdx = routines.findIndex((r) => r.state === "next");
  const startIdx =
    currentIndex !== null && currentIndex >= 0 && currentIndex < count
      ? currentIndex
      : featuredIdx >= 0
        ? featuredIdx
        : 0;
  const hasDue = routines.some((r) => r.total > 0);

  const [activeIdx, setActiveIdx] = useState(startIdx);
  const [openIds, setOpenIds] = useState<Record<string, boolean>>({});
  const [justOpenedId, setJustOpenedId] = useState<string | null>(null);

  const carRef = useRef<HTMLDivElement | null>(null);
  const centeredKeyRef = useRef<string>("");
  const programmaticTimerRef = useRef<number | null>(null);

  const markProgrammaticScroll = useCallback((ms: number) => {
    if (programmaticTimerRef.current !== null) {
      window.clearTimeout(programmaticTimerRef.current);
    }
    programmaticTimerRef.current = window.setTimeout(() => {
      programmaticTimerRef.current = null;
    }, ms);
  }, []);

  useEffect(() => {
    return () => {
      if (programmaticTimerRef.current !== null) {
        window.clearTimeout(programmaticTimerRef.current);
      }
    };
  }, []);

  // Re-sync activeIdx only when the selected day changes, routines first load,
  // or due habits arrive after routines before the user picks a card
  // (never jump away while scrolling, ticking habits, or across minute ticks).
  const daySyncKey = `${day}|${count > 0 ? "ready" : "empty"}`;
  const [syncState, setSyncState] = useState<{
    key: string;
    hadDue: boolean;
    userPicked: boolean;
  }>({ key: daySyncKey, hadDue: hasDue, userPicked: false });

  if (syncState.key !== daySyncKey) {
    setSyncState({ key: daySyncKey, hadDue: hasDue, userPicked: false });
    setActiveIdx(startIdx);
  } else if (!syncState.userPicked && !syncState.hadDue && hasDue) {
    setSyncState({ key: daySyncKey, hadDue: true, userPicked: false });
    setActiveIdx(startIdx);
  } else if (hasDue && !syncState.hadDue) {
    setSyncState((prev) => ({ ...prev, hadDue: true }));
  }

  useEffect(() => {
    if (!justOpenedId) return;
    const id = window.setTimeout(() => setJustOpenedId(null), 500);
    return () => window.clearTimeout(id);
  }, [justOpenedId]);

  const syncCentered = useCallback(() => {
    const el = carRef.current;
    if (!el || el.children.length === 0) return;
    if (el.scrollWidth <= el.clientWidth + 4) return;
    const cr = el.getBoundingClientRect();
    if (cr.width <= 0) return;
    const mid = cr.left + cr.width / 2;
    let best = 0;
    let bestDist = Number.POSITIVE_INFINITY;
    Array.from(el.children).forEach((child, idx) => {
      const r = child.getBoundingClientRect();
      const dist = Math.abs(r.left + r.width / 2 - mid);
      if (dist < bestDist) {
        bestDist = dist;
        best = idx;
      }
    });
    if (programmaticTimerRef.current === null) {
      setSyncState((prev) =>
        prev.userPicked ? prev : { ...prev, userPicked: true },
      );
    }
    setActiveIdx((prev) => (prev === best ? prev : best));
  }, []);

  // Scroll the default routine into the centre on initial mount, day change,
  // or once due habits land before the user picks a card.
  const centerToken = `${daySyncKey}|${syncState.hadDue ? "due" : "nodue"}`;
  useLayoutEffect(() => {
    if (count === 0 || syncState.userPicked) return;
    if (centeredKeyRef.current === centerToken) return;
    centeredKeyRef.current = centerToken;

    const el = carRef.current;
    if (!el) return;
    const target = el.children[startIdx] as HTMLElement | undefined;
    const first = el.firstElementChild as HTMLElement | undefined;
    if (target && first && el.clientWidth > 0) {
      markProgrammaticScroll(250);
      el.scrollLeft =
        target.offsetLeft -
        first.offsetLeft -
        (el.clientWidth - target.clientWidth) / 2;
    }
  }, [
    centerToken,
    count,
    markProgrammaticScroll,
    startIdx,
    syncState.userPicked,
  ]);

  // Keep active card dim/dot state in sync when viewport resizes.
  useEffect(() => {
    const el = carRef.current;
    if (!el || typeof ResizeObserver === "undefined") return;
    const ro = new ResizeObserver(syncCentered);
    ro.observe(el);
    return () => ro.disconnect();
  }, [count, syncCentered]);

  if (count === 0) return null;

  const clampedActive = Math.max(0, Math.min(count - 1, activeIdx));

  const scrollToCard = (index: number) => {
    const clamped = Math.max(0, Math.min(count - 1, index));
    setSyncState((prev) =>
      prev.userPicked ? prev : { ...prev, userPicked: true },
    );
    setActiveIdx(clamped);
    const el = carRef.current;
    const target = el?.children[clamped] as HTMLElement | undefined;
    const first = el?.firstElementChild as HTMLElement | undefined;
    if (!el || !target || !first) return;
    const left =
      target.offsetLeft -
      first.offsetLeft -
      (el.clientWidth - target.clientWidth) / 2;
    const instant =
      motionPref === "reduce" ||
      (typeof document !== "undefined" && motionReduced());
    markProgrammaticScroll(instant ? 150 : 500);
    if (typeof el.scrollTo === "function") {
      el.scrollTo({ left, behavior: instant ? "auto" : "smooth" });
    } else {
      el.scrollLeft = left;
    }
  };

  const toggleOpen = (id: string, index: number) => {
    setOpenIds((prev) => {
      const nextOpen = !prev[id];
      if (nextOpen) {
        setJustOpenedId(id);
        if (index !== clampedActive) scrollToCard(index);
      }
      return { ...prev, [id]: nextOpen };
    });
  };

  const handleCardSurfaceClick = (
    e: MouseEvent<HTMLElement>,
    id: string,
    index: number,
  ) => {
    const target = e.target as Element;
    if (target.closest("button")) return;
    if (index !== clampedActive && carRef.current) {
      const el = carRef.current;
      // On phone carousel (horizontally scrollable), tapping a peeking card brings it into focus.
      if (el.scrollWidth > el.clientWidth + 4) {
        scrollToCard(index);
        return;
      }
    }
    toggleOpen(id, index);
  };

  return (
    <section aria-label="Routines" className="hp-sn-sec">
      <div
        ref={carRef}
        className={`hp-sn-car${count === 1 ? " is-single" : ""}`}
        onScroll={syncCentered}
      >
        {routines.map((r, idx) => {
          const isOpen = Boolean(openIds[r.id]);
          const isDim = count > 1 && idx !== clampedActive;
          const isNext = r.state === "next";
          const animateRows = justOpenedId === r.id;

          return (
            <article
              key={r.id}
              data-routine-id={r.id}
              data-state={r.state}
              className={`hp-sn-c hp-tinted${isNext ? " is-nx" : ""}${r.allDone ? " is-full" : ""}${isDim ? " is-dim" : ""}`}
              style={
                {
                  "--hcl": r.colorLight,
                  "--hcd": r.colorDark,
                } as CSSProperties
              }
              onClick={(e) => handleCardSurfaceClick(e, r.id, idx)}
            >
              <button
                type="button"
                className="hp-sn-h"
                aria-expanded={isOpen}
                onClick={() => toggleOpen(r.id, idx)}
              >
                <span className="hp-sn-ic" aria-hidden="true">
                  <Icon name={r.icon} size={24} active={r.allDone} />
                </span>
                <b className="hp-sn-name">{r.name}</b>
                <span className={`hp-sn-st hp-sn-st--${r.pillKind}`}>
                  {r.pillKind === "done" && (
                    <Icon name="check" size={14} width={2.1} />
                  )}
                  {r.pillText}
                </span>
              </button>

              <div className="hp-sn-tm">
                <Icon name="clock" size={18} />
                <b className="hp-sn-clock">
                  {!r.hasTime ? (
                    "Any"
                  ) : !r.endTime ? (
                    <>
                      {r.time}
                      {r.ampm && <small>{r.ampm}</small>}
                    </>
                  ) : r.ampm === r.endAmpm ? (
                    <>
                      {r.time}
                      <i>–</i>
                      {r.endTime}
                      {r.endAmpm && <small>{r.endAmpm}</small>}
                    </>
                  ) : (
                    <>
                      {r.time}
                      {r.ampm && <small>{r.ampm}</small>}
                      <i>–</i>
                      {r.endTime}
                      {r.endAmpm && <small>{r.endAmpm}</small>}
                    </>
                  )}
                </b>
                {r.duration && <span className="hp-sn-dur">{r.duration}</span>}
              </div>

              <div className="hp-sn-cb">
                <span>
                  {r.total === 0
                    ? isFuture
                      ? "No habits planned"
                      : "No habits due"
                    : `${r.doneCount} of ${r.total} ${r.total === 1 ? "habit" : "habits"}`}
                </span>
                {r.total > 0 && (
                  <span className="hp-sn-tg">
                    {isOpen ? "Close" : "Tap to open"}
                    <span
                      className={`hp-sn-ar${isOpen ? " is-up" : ""}`}
                      aria-hidden="true"
                    >
                      <Icon name="down" size={18} width={2} />
                    </span>
                  </span>
                )}
              </div>

              {r.items.length > 0 && (
                <div
                  className={`hp-sn-fold${isOpen ? " is-open" : ""}`}
                  inert={!isOpen}
                  aria-hidden={!isOpen}
                >
                  <div className={`hp-sn-hl${animateRows ? " is-in" : ""}`}>
                    {r.items.map((item, rowIdx) => (
                      <button
                        key={item.id}
                        type="button"
                        role="checkbox"
                        aria-checked={item.done}
                        disabled={isFuture}
                        className={`hp-sn-hm hp-tinted${item.done ? " is-on" : ""}`}
                        style={
                          {
                            "--hcl": item.colorLight,
                            "--hcd": item.colorDark,
                            "--idx": rowIdx,
                          } as CSSProperties
                        }
                        onClick={() => {
                          if (!isFuture) onTickHabit(item.id);
                        }}
                      >
                        <span className="hp-sn-hi" aria-hidden="true">
                          <Icon name={item.icon} size={18} active={item.done} />
                        </span>
                        <span className="hp-sn-hm__name">{item.name}</span>
                        <span className="hp-sn-mk" aria-hidden="true">
                          <Icon name="check" size={16} width={2.1} />
                        </span>
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </article>
          );
        })}
      </div>

      {count > 1 && (
        <div className={`hp-sn-foot${currentIndex !== null ? " has-cur" : ""}`}>
          <div className="hp-sn-nav" role="tablist" aria-label="Routines">
            {routines.map((r, idx) => {
              const on = idx === clampedActive;
              return (
                <button
                  key={r.id}
                  type="button"
                  role="tab"
                  aria-selected={on}
                  aria-label={`Show ${r.name}`}
                  className="hp-sn-dot hp-hit"
                  onClick={() => scrollToCard(idx)}
                >
                  <span
                    className={`hp-sn-dot__pip${on ? " is-on" : ""}`}
                    aria-hidden="true"
                  />
                </button>
              );
            })}
          </div>
          {currentIndex !== null && (
            <button
              type="button"
              className={`hp-sn-cur${currentIndex === clampedActive ? " is-here" : ""}`}
              aria-label={
                currentIndex === clampedActive
                  ? "Current routine, shown"
                  : "Show the current routine"
              }
              onClick={() => {
                if (currentIndex !== clampedActive) scrollToCard(currentIndex);
              }}
            >
              <Icon name="clock" size={16} width={2} />
              Current
            </button>
          )}
        </div>
      )}
    </section>
  );
}
