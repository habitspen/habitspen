"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
  type KeyboardEvent,
  type MouseEvent,
  type PointerEvent as ReactPointerEvent,
} from "react";
import { GroupHeading } from "@/components/habits/group-ui";
import type { Group, TileSize } from "@/lib/api";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { vibrate } from "@/lib/browser";
import {
  habitParts,
  inParts,
  liveGroupId,
  readFolded,
  TODAY_FOLDED_KEY,
  UNGROUPED,
  writeFolded,
} from "@/lib/groups";
import { HpIcon as Icon } from "@/lib/icons";
import type { TodayHabitTile } from "@/lib/today-view";

const EASE_SLIDE = "cubic-bezier(0.3, 0.8, 0.25, 1)";
const HOLD_EDIT_MS = 420;
const HOLD_MOVE_SLOP_PX = 8;
/** How far a dragged tile may lift past the edge of its own part (Edit layout). */
const PART_EDGE_SLACK_PX = 16;
/** Remembered per browser: whether Today's Completed part is folded (G2). */
export const COMPLETED_FOLDED_KEY = "hp-today-completed-folded";

function readCompletedFolded(): boolean {
  if (typeof window === "undefined") return false;
  try {
    return window.localStorage.getItem(COMPLETED_FOLDED_KEY) === "on";
  } catch {
    return false;
  }
}

function writeCompletedFolded(folded: boolean): void {
  try {
    if (folded) window.localStorage.setItem(COMPLETED_FOLDED_KEY, "on");
    else window.localStorage.removeItem(COMPLETED_FOLDED_KEY);
  } catch {}
}

/** Today's centred "Write about today · N" pill (also in the empty state). */
export function TodayWritePill({
  count,
  onClick,
}: {
  count: number;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      className="hp-qj hp-surf hp-press-btn hp-hit"
      aria-label={
        count === 0
          ? "Write about today"
          : `Write about today, ${count} ${count === 1 ? "entry" : "entries"}`
      }
      onClick={onClick}
    >
      <Icon name="pen" size={18} />
      {count === 0 ? "Write about today" : `Write about today · ${count}`}
    </button>
  );
}

/** Where a habit tile's body leads: its page, with Back returning to Today. */
export function habitPageHref(habitId: string): string {
  return `/habits/${encodeURIComponent(habitId)}?from=today`;
}

function animateEl(
  el: Element | null,
  keyframes: Keyframe[],
  options: KeyframeAnimationOptions,
): Animation | null {
  if (!el || typeof el.animate !== "function") return null;
  return el.animate(keyframes, options);
}

export interface HabitGridProps {
  habits: TodayHabitTile[];
  /** Whether the account has any active habit (picks the empty state's words). */
  hasAnyHabits?: boolean;
  selectedDay: string;
  isFuture?: boolean;
  /** Edit layout on or off: Today owns it, swapping its + button for a floating Done. */
  editing: boolean;
  onEditingChange: (editing: boolean) => void;
  /** The day's journal entries, for the empty state's Write pill. */
  journalEntryCount?: number;
  onWriteToday?: () => void;
  onTick: (habit: TodayHabitTile) => void;
  onSetValue: (habit: TodayHabitTile, value: number) => void;
  onSetTileSize: (habitId: string, size: TileSize) => void;
  /** Edit layout keyboard / step reorder: move one place earlier (-1) or later (1). */
  onMove?: (habit: TodayHabitTile, delta: -1 | 1) => void;
  /** Edit layout pointer drag reorder: commit full visible order on drop. */
  onReorder?: (orderedVisibleIds: string[]) => void;
  onAddHabit: () => void;
  /** The live groups, in order: the not-done part shows them (G9). */
  groups?: readonly Group[];
}

const tileGroup = (t: TodayHabitTile) => t.habit.group_id;

interface DragState {
  id: string;
  el: HTMLElement;
  x0: number;
  y0: number;
  ox: number;
  oy: number;
  px: number;
  py: number;
  active: boolean;
  moved: boolean;
  lastTargetId: string | null;
  raf: number;
}

/**
 * Masonry Habit Tiles (2-column phone / 4-column desktop) with live animated
 * streaks, Check/Avoid/Percent tiles, Habit Detail tap navigation, and Edit
 * Layout mode (jiggle, top-right resize badge, pointer FLIP drag + keyboard
 * reorder).
 *
 * Two parts (owner, 19 Dec 2026, G2/G3): habits not done yet, with no
 * heading, then a count-free "Completed" heading that folds its part away
 * (remembered per browser). Edit layout keeps the same two parts: a drag or a
 * step move stays inside its own part and stops at its edge. Future days show
 * one part.
 */
export function HabitGrid({
  habits,
  hasAnyHabits = true,
  selectedDay,
  isFuture = false,
  editing,
  onEditingChange,
  journalEntryCount = 0,
  onWriteToday,
  onTick,
  onSetValue,
  onSetTileSize,
  onMove,
  onReorder,
  onAddHabit,
  groups = [],
}: HabitGridProps) {
  const router = useRouter();
  const motionPref = useMotionChoice();
  const isReduced = useCallback(
    () =>
      motionPref === "reduce" ||
      (typeof document !== "undefined" && motionReduced()),
    [motionPref],
  );

  const [draggingId, setDraggingId] = useState<string | null>(null);
  const [dragOrder, setDragOrder] = useState<string[] | null>(null);
  const [completedFolded, setCompletedFolded] = useState(readCompletedFolded);
  /** Groups folded on Today, remembered on this browser (G13). */
  const [foldedGroups, setFoldedGroups] = useState<ReadonlySet<string>>(() =>
    readFolded(TODAY_FOLDED_KEY),
  );
  // Clips a part (Completed, or a group) only while it folds or opens, so
  // tile badges and shadows are never cut off at rest.
  const [foldMoving, setFoldMoving] = useState<string | null>(null);

  // Leaving Edit layout (Today's floating Done) drops any half-made drag.
  const [prevEditing, setPrevEditing] = useState(editing);
  if (prevEditing !== editing) {
    setPrevEditing(editing);
    if (!editing) {
      setDraggingId(null);
      setDragOrder(null);
    }
  }

  /** Every part's grid on screen, by part: not-done per group, Completed. */
  const gridEls = useRef(new Map<string, HTMLDivElement>());
  const gridRef = useCallback(
    (key: string) => (el: HTMLDivElement | null) => {
      if (el) gridEls.current.set(key, el);
      else gridEls.current.delete(key);
    },
    [],
  );
  const dragRef = useRef<DragState | null>(null);
  const dragOrderRef = useRef<string[] | null>(null);
  const flipBeforeRef = useRef<Map<string, DOMRect> | null>(null);
  const splitPrevRef = useRef<{
    day: string;
    completeById: Map<string, boolean>;
    rects: Map<string, DOMRect>;
  } | null>(null);
  const dropSettleRef = useRef<{ id: string; rect: DOMRect } | null>(null);
  const holdCleanupRef = useRef<(() => void) | null>(null);
  const suppressClickUntilRef = useRef(0);

  const cancelHold = useCallback(() => {
    holdCleanupRef.current?.();
    holdCleanupRef.current = null;
  }, []);

  useEffect(() => cancelHold, [cancelHold]);

  useEffect(() => {
    dragOrderRef.current = dragOrder;
  }, [dragOrder]);

  useEffect(() => {
    if (!foldMoving) return;
    const id = window.setTimeout(() => setFoldMoving(null), 320);
    return () => window.clearTimeout(id);
  }, [foldMoving, completedFolded, foldedGroups]);

  const toggleCompletedFold = () => {
    const next = !completedFolded;
    setCompletedFolded(next);
    setFoldMoving("completed");
    writeCompletedFolded(next);
  };

  const toggleGroupFold = (id: string) => {
    setFoldMoving(id);
    setFoldedGroups((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      writeFolded(TODAY_FOLDED_KEY, next);
      return next;
    });
  };

  // Future days show one part; other days keep not-done and done apart,
  // in Edit layout too.
  const split = !isFuture;
  const splitSections = !editing && !isFuture;

  const displayHabits = useMemo<TodayHabitTile[]>(() => {
    if (!dragOrder) return habits;
    const byId = new Map(habits.map((h) => [h.id, h]));
    return [
      ...dragOrder
        .map((id) => byId.get(id))
        .filter((h): h is TodayHabitTile => Boolean(h)),
      ...habits.filter((h) => !dragOrder.includes(h.id)),
    ];
  }, [dragOrder, habits]);

  // Not done (or, on a future day, every habit) in its groups (G9); done
  // ones in one Completed part, kept in group order so each group's tiles
  // sit together there too (G10).
  const firstParts = useMemo(
    () =>
      habitParts(
        split ? displayHabits.filter((h) => !h.complete) : displayHabits,
        groups,
        false,
        tileGroup,
      ),
    [displayHabits, groups, split],
  );
  const incompleteCount = firstParts.reduce((n, p) => n + p.habits.length, 0);
  const completedHabits = useMemo<TodayHabitTile[]>(
    () =>
      split
        ? inParts(
            displayHabits.filter((h) => h.complete),
            groups,
            tileGroup,
          )
        : [],
    [displayHabits, groups, split],
  );
  const groupIds = useMemo(() => new Set(groups.map((g) => g.id)), [groups]);
  /** The part a tile moves within: its group (G24). */
  const partOf = useCallback(
    (h: TodayHabitTile) =>
      liveGroupId({ group_id: h.habit.group_id }, groupIds) ?? UNGROUPED,
    [groupIds],
  );

  const allGrids = useCallback(() => [...gridEls.current.values()], []);

  const packMasonry = useCallback(() => {
    for (const grid of allGrids()) {
      const unit = Number.parseFloat(getComputedStyle(grid).gridAutoRows) || 2;
      Array.from(grid.children).forEach((child) => {
        const item = child as HTMLElement;
        const card = item.querySelector<HTMLElement>(".hp-hcard");
        const h = card ? card.offsetHeight : item.offsetHeight;
        if (h > 0) {
          item.style.gridRowEnd = `span ${Math.max(1, Math.ceil((h + 10) / unit))}`;
        }
      });
    }
  }, [allGrids]);

  const snapshotRects = useCallback(() => {
    if (isReduced()) return;
    const map = new Map<string, DOMRect>();
    for (const grid of allGrids()) {
      Array.from(grid.children).forEach((child) => {
        const el = child as HTMLElement;
        const id = el.dataset.habitId;
        if (id) map.set(id, el.getBoundingClientRect());
      });
    }
    flipBeforeRef.current = map;
  }, [allGrids, isReduced]);

  /** Follows the pointer, held inside the tile's own part (G3). */
  const positionDragged = useCallback(() => {
    const d = dragRef.current;
    if (!d || !d.active) return;
    d.el.style.transform = "";
    const r = d.el.getBoundingClientRect();
    let left = d.px - d.ox;
    let top = d.py - d.oy;
    const part = d.el.parentElement;
    if (part) {
      const g = part.getBoundingClientRect();
      const s = PART_EDGE_SLACK_PX;
      top = Math.min(Math.max(top, g.top - s), g.bottom - r.height + s);
      left = Math.min(Math.max(left, g.left - s), g.right - r.width + s);
    }
    d.el.style.transform = `translate(${left - r.left}px, ${top - r.top}px)`;
  }, []);

  const runFlip = useCallback(
    (skipId: string | null) => {
      const before = flipBeforeRef.current;
      flipBeforeRef.current = null;
      if (!before || isReduced()) return;
      const children = allGrids().flatMap((grid) => Array.from(grid.children));
      children.forEach((child) => {
        const el = child as HTMLElement;
        const id = el.dataset.habitId;
        if (!id || id === skipId) return;
        const r0 = before.get(id);
        if (!r0) return;
        const r1 = el.getBoundingClientRect();
        const dx = r0.left - r1.left;
        const dy = r0.top - r1.top;
        if (dx || dy) {
          animateEl(
            el,
            [
              { transform: `translate(${dx}px, ${dy}px)` },
              { transform: "none" },
            ],
            { duration: 260, easing: EASE_SLIDE },
          );
        }
      });
    },
    [allGrids, isReduced],
  );

  // Pack masonry + apply FLIP transitions after layout/order/size updates.
  useLayoutEffect(() => {
    packMasonry();
    positionDragged();
    runFlip(dragRef.current?.active ? dragRef.current.id : null);

    // Smooth GPU FLIP + reveal for Incomplete <-> Completed transfers while
    // preserving canonical habit order.
    if (splitSections) {
      const grids = allGrids();
      const newRects = new Map<string, DOMRect>();
      const elements = new Map<string, HTMLElement>();
      for (const grid of grids) {
        Array.from(grid.children).forEach((child) => {
          const el = child as HTMLElement;
          const id = el.dataset.habitId;
          if (id) {
            newRects.set(id, el.getBoundingClientRect());
            elements.set(id, el);
          }
        });
      }
      const newComplete = new Map<string, boolean>(
        habits.map((h) => [h.id, h.complete]),
      );
      const prev = splitPrevRef.current;
      if (prev && prev.day === selectedDay && !isReduced()) {
        const transferred = new Set<string>();
        for (const [id, complete] of newComplete) {
          if (
            prev.completeById.has(id) &&
            prev.completeById.get(id) !== complete
          ) {
            transferred.add(id);
          }
        }
        if (transferred.size > 0) {
          for (const [id, el] of elements) {
            if (transferred.has(id)) {
              const returningUp = !newComplete.get(id);
              animateEl(
                el,
                [
                  {
                    opacity: 0,
                    transform: `translateY(${returningUp ? 8 : -8}px) scale(0.95)`,
                  },
                  { opacity: 1, transform: "none" },
                ],
                { duration: 240, easing: "cubic-bezier(0.22, 1, 0.36, 1)" },
              );
              continue;
            }
            const r0 = prev.rects.get(id);
            const r1 = newRects.get(id);
            if (!r0 || !r1) continue;
            const dx = r0.left - r1.left;
            const dy = r0.top - r1.top;
            if (Math.abs(dx) > 0.5 || Math.abs(dy) > 0.5) {
              animateEl(
                el,
                [
                  { transform: `translate(${dx}px, ${dy}px)` },
                  { transform: "none" },
                ],
                { duration: 280, easing: EASE_SLIDE },
              );
            }
          }
        }
      }
      splitPrevRef.current = {
        day: selectedDay,
        completeById: newComplete,
        rects: newRects,
      };
    } else {
      splitPrevRef.current = null;
    }

    if (dropSettleRef.current && !draggingId) {
      const settle = dropSettleRef.current;
      dropSettleRef.current = null;
      if (!isReduced()) {
        const selector = `.hp-hpi[data-habit-id="${CSS.escape ? CSS.escape(settle.id) : settle.id}"]`;
        const el =
          allGrids()
            .map((grid) => grid.querySelector<HTMLElement>(selector))
            .find((found) => found !== null) ?? null;
        if (el) {
          const r1 = el.getBoundingClientRect();
          const dx = settle.rect.left - r1.left;
          const dy = settle.rect.top - r1.top;
          if (dx || dy) {
            animateEl(
              el,
              [
                { transform: `translate(${dx}px, ${dy}px)` },
                { transform: "none" },
              ],
              { duration: 240, easing: EASE_SLIDE },
            );
          }
        }
      }
    }
  }, [
    allGrids,
    displayHabits,
    draggingId,
    editing,
    habits,
    isReduced,
    packMasonry,
    positionDragged,
    runFlip,
    selectedDay,
    splitSections,
  ]);

  // Re-pack on ResizeObserver and once web fonts finish loading.
  useEffect(() => {
    const grids = allGrids();
    if (grids.length === 0) return;
    packMasonry();

    let ro: ResizeObserver | null = null;
    if (typeof ResizeObserver !== "undefined") {
      ro = new ResizeObserver(packMasonry);
      for (const grid of grids) {
        ro.observe(grid);
        Array.from(grid.querySelectorAll<HTMLElement>(".hp-hcard")).forEach(
          (card) => ro!.observe(card),
        );
      }
    }
    let cancelled = false;
    if (typeof document !== "undefined" && document.fonts?.ready) {
      void document.fonts.ready.then(() => {
        if (!cancelled) packMasonry();
      });
    }
    return () => {
      cancelled = true;
      ro?.disconnect();
    };
  }, [
    allGrids,
    habits.length,
    incompleteCount,
    completedHabits.length,
    firstParts.length,
    foldedGroups,
    editing,
    isFuture,
    packMasonry,
  ]);

  // Pointer drag reorder engine (starts after 6px movement; FLIP + auto-scroll).
  useEffect(() => {
    if (!editing) return;

    const evaluateSwap = () => {
      const d = dragRef.current;
      // Only tiles in the dragged tile's own part are targets (G3).
      const grid = d?.el.parentElement;
      if (!d || !d.active || !grid) return;
      positionDragged();
      // ...and in its own group (G24): Completed holds every group's tiles.
      const children = (Array.from(grid.children) as HTMLElement[]).filter(
        (x) => x.dataset.group === d.el.dataset.group,
      );
      if (children.length === 0) return;
      const rects = children.map((x) => x.getBoundingClientRect());
      const top = Math.min(...rects.map((r) => r.top));
      const bottom = Math.max(...rects.map((r) => r.bottom));
      let target: HTMLElement | undefined;
      if (d.py < top) {
        target = children[0]; // past the top edge: first in the part
      } else if (d.py > bottom) {
        target = children[children.length - 1]; // past the bottom: last
      } else {
        target = children.find((x) => {
          const r = x.getBoundingClientRect();
          return (
            d.px >= r.left &&
            d.px <= r.right &&
            d.py >= r.top &&
            d.py <= r.bottom
          );
        });
      }
      if (target === d.el) target = undefined;
      if (!target) {
        d.lastTargetId = null;
        return;
      }
      const targetId = target.dataset.habitId ?? null;
      if (!targetId || targetId === d.lastTargetId) return;
      d.lastTargetId = targetId;
      d.moved = true;

      snapshotRects();
      setDragOrder((prev) => {
        const list = prev ? [...prev] : habits.map((h) => h.id);
        const from = list.indexOf(d.id);
        const to = list.indexOf(targetId);
        if (from < 0 || to < 0 || from === to) return prev;
        list.splice(from, 1);
        list.splice(to, 0, d.id);
        dragOrderRef.current = list;
        return list;
      });
    };

    const autoScrollTick = () => {
      const d = dragRef.current;
      if (!d || !d.active) return;
      let deltaY = 0;
      if (d.py < 60) deltaY = -8;
      else if (d.py > window.innerHeight - 150) deltaY = 8;
      if (deltaY !== 0) {
        const beforeY = window.scrollY;
        window.scrollBy(0, deltaY);
        if (window.scrollY !== beforeY) {
          evaluateSwap();
        }
      }
      d.raf = window.requestAnimationFrame(autoScrollTick);
    };

    const onPointerMove = (e: PointerEvent) => {
      const d = dragRef.current;
      if (!d) return;
      d.px = e.clientX;
      d.py = e.clientY;
      if (!d.active) {
        if (Math.hypot(d.px - d.x0, d.py - d.y0) < 6) return;
        d.active = true;
        const initialOrder = habits.map((h) => h.id);
        dragOrderRef.current = initialOrder;
        setDragOrder(initialOrder);
        setDraggingId(d.id);
        d.raf = window.requestAnimationFrame(autoScrollTick);
      }
      if (e.cancelable) e.preventDefault();
      evaluateSwap();
    };

    const finishDrag = () => {
      const d = dragRef.current;
      if (!d) return;
      dragRef.current = null;
      window.cancelAnimationFrame(d.raf);
      if (!d.active) return;
      const dropRect = d.el.getBoundingClientRect();
      d.el.style.transform = "";
      dropSettleRef.current = { id: d.id, rect: dropRect };
      const finalOrder = dragOrderRef.current;
      dragOrderRef.current = null;
      setDraggingId(null);
      setDragOrder(null);
      if (d.moved && finalOrder && onReorder) {
        onReorder(finalOrder);
      }
    };

    window.addEventListener("pointermove", onPointerMove, { passive: false });
    window.addEventListener("pointerup", finishDrag);
    window.addEventListener("pointercancel", finishDrag);
    return () => {
      window.removeEventListener("pointermove", onPointerMove);
      window.removeEventListener("pointerup", finishDrag);
      window.removeEventListener("pointercancel", finishDrag);
      if (dragRef.current) {
        window.cancelAnimationFrame(dragRef.current.raf);
        dragRef.current.el.style.transform = "";
        dragRef.current = null;
      }
    };
  }, [editing, habits, onReorder, positionDragged, snapshotRects]);

  const enterEditing = () => {
    cancelHold();
    onEditingChange(true);
  };

  const toggleSize = (habit: TodayHabitTile) => {
    snapshotRects();
    const next: TileSize = habit.tileSize === "wide" ? "compact" : "wide";
    onSetTileSize(habit.id, next);
  };

  const handleStepMove = (habit: TodayHabitTile, delta: -1 | 1) => {
    if (!onMove) return;
    snapshotRects();
    onMove(habit, delta);
  };

  const startHoldToEdit = (e: ReactPointerEvent<HTMLDivElement>) => {
    if (editing || isFuture || e.button > 0) return;
    const target = e.target as Element;
    if (
      target.closest("button, input, [role='slider'], .hp-fb, .hp-sw, .hp-ck")
    ) {
      return;
    }
    cancelHold();
    const x0 = e.clientX;
    const y0 = e.clientY;
    const pointerId = e.pointerId;
    const onMoveWin = (ev: PointerEvent) => {
      if (ev.pointerId !== pointerId) return;
      if (Math.hypot(ev.clientX - x0, ev.clientY - y0) > HOLD_MOVE_SLOP_PX) {
        cancelHold();
      }
    };
    const onEndWin = (ev: PointerEvent) => {
      if (ev.pointerId !== pointerId) return;
      cancelHold();
    };
    const onScrollWin = () => cancelHold();
    const timer = window.setTimeout(() => {
      cancelHold();
      suppressClickUntilRef.current = Date.now() + 500;
      vibrate(10);
      onEditingChange(true);
    }, HOLD_EDIT_MS);
    window.addEventListener("pointermove", onMoveWin);
    window.addEventListener("pointerup", onEndWin);
    window.addEventListener("pointercancel", onEndWin);
    window.addEventListener("scroll", onScrollWin, true);
    holdCleanupRef.current = () => {
      window.clearTimeout(timer);
      window.removeEventListener("pointermove", onMoveWin);
      window.removeEventListener("pointerup", onEndWin);
      window.removeEventListener("pointercancel", onEndWin);
      window.removeEventListener("scroll", onScrollWin, true);
    };
  };

  const startItemPointerDown = (
    e: ReactPointerEvent<HTMLDivElement>,
    habitId: string,
  ) => {
    if (!editing) {
      startHoldToEdit(e);
      return;
    }
    if (!onReorder || e.button > 0) return;
    const target = e.target as Element;
    if (target.closest(".hp-rs, .hp-move-sr")) return;
    const el = e.currentTarget;
    const r = el.getBoundingClientRect();
    dragRef.current = {
      id: habitId,
      el,
      x0: e.clientX,
      y0: e.clientY,
      ox: e.clientX - r.left,
      oy: e.clientY - r.top,
      px: e.clientX,
      py: e.clientY,
      active: false,
      moved: false,
      lastTargetId: null,
      raf: 0,
    };
    try {
      el.setPointerCapture(e.pointerId);
    } catch {}
  };

  /** Arrow keys move a tile one place, within its own part. */
  const handleItemKeyDown = (
    e: KeyboardEvent<HTMLDivElement>,
    habit: TodayHabitTile,
    index: number,
    listLength: number,
  ) => {
    if (!editing || !onMove) return;
    if (e.key === "ArrowLeft" || e.key === "ArrowUp") {
      e.preventDefault();
      e.stopPropagation();
      if (index > 0) handleStepMove(habit, -1);
    } else if (e.key === "ArrowRight" || e.key === "ArrowDown") {
      e.preventDefault();
      e.stopPropagation();
      if (index < listLength - 1) handleStepMove(habit, 1);
    }
  };

  const isClickSuppressed = useCallback(
    () => Date.now() < suppressClickUntilRef.current,
    [],
  );

  const renderTileItem = (
    h: TodayHabitTile,
    index: number,
    listLength: number,
  ) => {
    const wide = h.tileSize === "wide";
    const isDragging = draggingId === h.id;
    const isFirst = index === 0;
    const isLast = index === listLength - 1;

    return (
      <div
        key={h.id}
        data-habit-id={h.id}
        data-group={partOf(h)}
        data-size={wide ? "wide" : "compact"}
        tabIndex={editing && onMove ? 0 : undefined}
        aria-roledescription={
          editing && onMove ? "reorderable habit" : undefined
        }
        aria-label={
          editing && onMove
            ? `${h.name}. Use left or right arrow keys to reorder, or drag.`
            : undefined
        }
        className={`hp-hpi${wide ? " is-full" : " is-half"}${isDragging ? " is-drg" : ""}`}
        onPointerDown={(e) => startItemPointerDown(e, h.id)}
        onContextMenu={(e) => {
          if (isClickSuppressed()) e.preventDefault();
        }}
        onKeyDown={(e) => handleItemKeyDown(e, h, index, listLength)}
      >
        <HabitCard
          h={h}
          wide={wide}
          selectedDay={selectedDay}
          editing={editing}
          isFuture={isFuture}
          isClickSuppressed={isClickSuppressed}
          onTick={() => {
            if (!isFuture && !editing) onTick(h);
          }}
          onSet={(val) => {
            if (!isFuture && !editing) onSetValue(h, val);
          }}
          onOpen={() => router.push(habitPageHref(h.id))}
        />

        {editing && (
          <>
            <button
              type="button"
              className="hp-rs hp-hit"
              data-resize=""
              aria-label={`Make ${h.name} ${wide ? "compact" : "wide"}`}
              onPointerDown={(e) => e.stopPropagation()}
              onClick={(e) => {
                e.stopPropagation();
                toggleSize(h);
              }}
            >
              <Icon name={wide ? "shrink" : "grow"} size={16} />
            </button>

            {onMove && (
              <span className="hp-move-sr" data-move="">
                <button
                  type="button"
                  aria-label={`Move ${h.name} earlier`}
                  aria-disabled={isFirst}
                  onPointerDown={(e) => e.stopPropagation()}
                  onClick={(e) => {
                    e.stopPropagation();
                    if (!isFirst) handleStepMove(h, -1);
                  }}
                >
                  Move earlier
                </button>
                <button
                  type="button"
                  aria-label={`Move ${h.name} later`}
                  aria-disabled={isLast}
                  onPointerDown={(e) => e.stopPropagation()}
                  onClick={(e) => {
                    e.stopPropagation();
                    if (!isLast) handleStepMove(h, 1);
                  }}
                >
                  Move later
                </button>
              </span>
            )}
          </>
        )}
      </div>
    );
  };

  const partClass = `hp-hpg${editing ? " is-jig" : ""}`;

  return (
    <section aria-label="Habits" className="hp-hab-sec">
      <div className="hp-sec-row">
        <h2 className="hp-sec-h">Habits</h2>
        {habits.length > 0 && (
          // Hidden, not removed, while editing (Today's floating Done ends
          // it), so the tiles below never move.
          <button
            type="button"
            onClick={enterEditing}
            aria-hidden={editing || undefined}
            tabIndex={editing ? -1 : undefined}
            style={editing ? { visibility: "hidden" } : undefined}
            className="hp-surf hp-press-btn hp-hit hp-edit-btn"
          >
            <Icon name="layout" size={20} />
            Edit layout
          </button>
        )}
      </div>

      {/* No hint line while editing (as on Android): nothing above the tiles
          moves. Each tile's label tells screen readers how to move it. */}
      {isFuture && (
        <div className="hp-fut">Future days are view-only previews.</div>
      )}

      {habits.length === 0 ? (
        <div
          className="hp-today-empty"
          data-empty={hasAnyHabits ? "rest" : "new"}
        >
          <p className="hp-today-empty__hint">
            {hasAnyHabits
              ? "Rest day — nothing scheduled"
              : "No habits yet — add your first habit"}
          </p>
          <div className="hp-today-empty__acts">
            <button
              type="button"
              onClick={onAddHabit}
              className="hp-pill is-on hp-press-btn hp-hit"
            >
              <Icon name="plus" size={18} width={2.4} />
              Create habit
            </button>
            {!isFuture && onWriteToday && (
              <TodayWritePill
                count={journalEntryCount}
                onClick={onWriteToday}
              />
            )}
          </div>
        </div>
      ) : (
        <div className="hp-hsec-groups">
          {firstParts.map((part) => {
            const group = part.group;
            const grid = (
              <div
                key={group ? undefined : part.key}
                ref={gridRef(`todo:${part.key}`)}
                className={`${partClass}${isFuture ? " is-ro" : ""}`}
                data-habit-section={split ? "incomplete" : "all"}
                data-group={part.key}
              >
                {part.habits.map((h, index) =>
                  renderTileItem(h, index, part.habits.length),
                )}
              </div>
            );
            if (!group) return grid;
            const folded = foldedGroups.has(group.id);
            return (
              <div
                key={part.key}
                className="hp-hsec-group hp-group-part"
                data-today-group={group.id}
              >
                <GroupHeading
                  title={group.name}
                  groupId={group.id}
                  open={!folded}
                  onToggle={() => toggleGroupFold(group.id)}
                />
                <div
                  className={`hp-hsec-body${folded ? " is-folded" : ""}${foldMoving === group.id ? " is-moving" : ""}`}
                  inert={folded}
                  aria-hidden={folded || undefined}
                >
                  <div className="hp-hsec-clip">{grid}</div>
                </div>
              </div>
            );
          })}

          {completedHabits.length > 0 && (
            <div className="hp-hsec-group" data-habit-section="completed">
              <h3 className="hp-hsec-hd">
                <button
                  type="button"
                  className="hp-hsec-hd__btn hp-hit"
                  aria-expanded={!completedFolded}
                  onClick={toggleCompletedFold}
                >
                  <span className="hp-hsec-hd__title">Completed</span>
                  <Icon
                    name="right"
                    size={18}
                    width={2.2}
                    color="var(--mute)"
                    className="hp-hsec-hd__arrow"
                  />
                </button>
              </h3>
              <div
                className={`hp-hsec-body${completedFolded ? " is-folded" : ""}${foldMoving === "completed" ? " is-moving" : ""}`}
                inert={completedFolded}
                aria-hidden={completedFolded || undefined}
              >
                <div className="hp-hsec-clip">
                  <div ref={gridRef("completed")} className={partClass}>
                    {completedHabits.map((h) => {
                      // Its place among the done tiles of its own group.
                      const mates = completedHabits.filter(
                        (x) => partOf(x) === partOf(h),
                      );
                      return renderTileItem(h, mates.indexOf(h), mates.length);
                    })}
                  </div>
                </div>
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
}

/** Animated 🔥 + number streak badge. Animates ONLY on live change, never on mount or day switch. */
function HabitStreak({
  count,
  lit,
  selectedDay,
}: {
  count: number;
  lit: boolean;
  selectedDay: string;
}) {
  const [tracker, setTracker] = useState<{
    day: string;
    count: number;
    lit: boolean;
    numAnim: "" | "nu" | "nd";
    flameAnim: "" | "ign" | "out";
    numSeq: number;
    flameSeq: number;
  }>({
    day: selectedDay,
    count,
    lit,
    numAnim: "",
    flameAnim: "",
    numSeq: 0,
    flameSeq: 0,
  });

  if (tracker.day !== selectedDay) {
    setTracker({
      day: selectedDay,
      count,
      lit,
      numAnim: "",
      flameAnim: "",
      numSeq: tracker.numSeq,
      flameSeq: tracker.flameSeq,
    });
  } else if (tracker.count !== count || tracker.lit !== lit) {
    const numChanged = count !== tracker.count;
    const litChanged = lit !== tracker.lit;
    setTracker({
      day: selectedDay,
      count,
      lit,
      numAnim: numChanged ? (count > tracker.count ? "nu" : "nd") : "",
      flameAnim: litChanged ? (lit ? "ign" : "out") : "",
      numSeq: numChanged ? tracker.numSeq + 1 : tracker.numSeq,
      flameSeq: litChanged ? tracker.flameSeq + 1 : tracker.flameSeq,
    });
  }

  const cls = [
    "hp-stk",
    lit ? "is-lit" : "",
    tracker.numAnim === "nu" ? "is-nu" : "",
    tracker.numAnim === "nd" ? "is-nd" : "",
    tracker.flameAnim === "ign" ? "is-ign" : "",
    tracker.flameAnim === "out" ? "is-out" : "",
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <span className={cls} aria-label={`${count}-day streak`}>
      <i
        key={tracker.flameSeq > 0 ? `f-${tracker.flameSeq}` : "f"}
        aria-hidden="true"
      >
        🔥
      </i>
      <b key={tracker.numSeq > 0 ? `n-${tracker.numSeq}` : "n"}>{count}</b>
    </span>
  );
}

/** Tabular percentage readout that tweens over 280ms ease-out cubic on step/tap changes. */
function PercentNumber({
  value,
  instant,
}: {
  value: number;
  instant: boolean;
}) {
  const motionPref = useMotionChoice();
  const [display, setDisplay] = useState(value);
  const prevRef = useRef(value);

  useEffect(() => {
    const from = prevRef.current;
    prevRef.current = value;
    if (from === value) return;
    if (instant || motionPref === "reduce" || motionReduced()) {
      const id = window.requestAnimationFrame(() => setDisplay(value));
      return () => window.cancelAnimationFrame(id);
    }
    let raf = 0;
    const t0 = performance.now();
    const tick = (now: number) => {
      const k = Math.min(1, (now - t0) / 280);
      const eased = 1 - (1 - k) ** 3;
      setDisplay(Math.round(from + (value - from) * eased));
      if (k < 1) raf = window.requestAnimationFrame(tick);
    };
    raf = window.requestAnimationFrame(tick);
    return () => window.cancelAnimationFrame(raf);
  }, [value, instant, motionPref]);

  const shown =
    instant ||
    motionPref === "reduce" ||
    (typeof document !== "undefined" && motionReduced())
      ? value
      : display;

  return (
    <b className="hp-num">
      <span data-pv="">{shown}</span>
      <small>%</small>
    </b>
  );
}

/** 40px Check tick circle with pop-on + check path draw (420ms) and pop-off (300ms) only on change. */
function TickCircle({
  name,
  checked,
  selectedDay,
  disabled,
  editing,
  onClick,
}: {
  name: string;
  checked: boolean;
  selectedDay: string;
  disabled: boolean;
  editing: boolean;
  onClick: () => void;
}) {
  const [tracker, setTracker] = useState<{
    day: string;
    checked: boolean;
    pop: "" | "pop-on" | "pop-off";
    seq: number;
  }>({ day: selectedDay, checked, pop: "", seq: 0 });

  if (tracker.day !== selectedDay) {
    setTracker({ day: selectedDay, checked, pop: "", seq: tracker.seq });
  } else if (tracker.checked !== checked) {
    setTracker({
      day: selectedDay,
      checked,
      pop: checked ? "pop-on" : "pop-off",
      seq: tracker.seq + 1,
    });
  }

  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={checked}
      aria-label={`${name}, ${checked ? "done" : "not done"}`}
      disabled={disabled}
      tabIndex={editing ? -1 : undefined}
      onClick={onClick}
      className={`hp-ck hp-hit${checked ? " is-on" : ""}${tracker.pop ? ` ${tracker.pop}` : ""}`}
    >
      <Icon
        key={tracker.seq > 0 ? `ck-${tracker.seq}` : "ck"}
        name="check"
        size={20}
        width={2.1}
      />
    </button>
  );
}

/** Clean/Slip pill track with sliding knob (380ms Clean<->Slip, 300ms pop from none). */
function AvoidToggle({
  name,
  state,
  selectedDay,
  disabled,
  editing,
  onSelect,
}: {
  name: string;
  state: "none" | "clean" | "slip";
  selectedDay: string;
  disabled: boolean;
  editing: boolean;
  onSelect: (value: 100 | 0) => void;
}) {
  const [tracker, setTracker] = useState<{
    day: string;
    state: "none" | "clean" | "slip";
    from: "" | "f-none" | "f-clean" | "f-slip";
    seq: number;
  }>({ day: selectedDay, state, from: "", seq: 0 });

  if (tracker.day !== selectedDay) {
    setTracker({ day: selectedDay, state, from: "", seq: tracker.seq });
  } else if (tracker.state !== state) {
    setTracker({
      day: selectedDay,
      state,
      from: `f-${tracker.state}`,
      seq: tracker.seq + 1,
    });
  }

  return (
    <span
      className="hp-sw"
      data-s={state}
      role="group"
      aria-label={`${name}, Clean or Slip`}
    >
      <span
        key={tracker.seq > 0 ? `kn-${tracker.seq}` : "kn"}
        className={`hp-kn${tracker.from ? ` ${tracker.from}` : ""}`}
        aria-hidden="true"
      />
      <button
        type="button"
        disabled={disabled}
        tabIndex={editing ? -1 : undefined}
        aria-label={`${name}, stayed clean`}
        aria-pressed={state === "clean"}
        onClick={() => {
          if (!disabled) onSelect(100);
        }}
        className={`hp-b hp-hit${state === "clean" ? " is-on" : ""}`}
      >
        <Icon name="shield" size={18} />
        <span>Clean</span>
      </button>
      <button
        type="button"
        disabled={disabled}
        tabIndex={editing ? -1 : undefined}
        aria-label={`${name}, slipped`}
        aria-pressed={state === "slip"}
        onClick={() => {
          if (!disabled) onSelect(0);
        }}
        className={`hp-b is-sl hp-hit${state === "slip" ? " is-on" : ""}`}
      >
        <Icon name="slip" size={18} />
        <span>Slip</span>
      </button>
    </span>
  );
}

/** 28px fill-bar slider for Percentage habits (5% steps, single commit on release, 0% clears). */
function FillSlider({
  name,
  pct,
  disabled,
  editing,
  isDragging,
  onDrag,
  onCommit,
}: {
  name: string;
  pct: number;
  disabled: boolean;
  editing: boolean;
  isDragging: boolean;
  onDrag: (value: number | null) => void;
  onCommit: (value: number) => void;
}) {
  const draggingRef = useRef(false);
  const draftRef = useRef<number | null>(null);
  const cleanupRef = useRef<(() => void) | null>(null);

  const finishDrag = useCallback(() => {
    if (!draggingRef.current) return;
    draggingRef.current = false;
    cleanupRef.current?.();
    cleanupRef.current = null;
    const committed = draftRef.current;
    draftRef.current = null;
    onDrag(null);
    if (committed !== null && !disabled) {
      onCommit(committed);
    }
  }, [disabled, onCommit, onDrag]);

  useEffect(() => {
    return () => {
      cleanupRef.current?.();
      cleanupRef.current = null;
    };
  }, []);

  return (
    <span
      className={`hp-fb${isDragging ? " is-dragging" : ""}${pct <= 0 ? " is-zero" : ""}`}
    >
      <span className="hp-fb__fill" aria-hidden="true" />
      <input
        type="range"
        disabled={disabled}
        tabIndex={editing ? -1 : undefined}
        min={0}
        max={100}
        step={5}
        value={pct}
        aria-label={`${name} progress`}
        aria-valuetext={`${pct}%`}
        onPointerDown={(e) => {
          e.stopPropagation();
          if (disabled) return;
          draggingRef.current = true;
          draftRef.current = null;
          cleanupRef.current?.();
          const onRelease = () => finishDrag();
          window.addEventListener("pointerup", onRelease);
          window.addEventListener("pointercancel", onRelease);
          cleanupRef.current = () => {
            window.removeEventListener("pointerup", onRelease);
            window.removeEventListener("pointercancel", onRelease);
          };
        }}
        onPointerUp={() => finishDrag()}
        onPointerCancel={() => finishDrag()}
        onChange={(e) => {
          if (disabled) return;
          const next = Number(e.target.value);
          if (draggingRef.current) {
            draftRef.current = next;
            onDrag(next);
          } else {
            onCommit(next);
          }
        }}
      />
    </span>
  );
}

function HabitCard({
  h,
  wide,
  selectedDay,
  editing,
  isFuture,
  isClickSuppressed,
  onTick,
  onSet,
  onOpen,
}: {
  h: TodayHabitTile;
  wide: boolean;
  selectedDay: string;
  editing: boolean;
  isFuture: boolean;
  isClickSuppressed: () => boolean;
  onTick: () => void;
  onSet: (value: number) => void;
  onOpen: () => void;
}) {
  const [draggingPct, setDraggingPct] = useState<number | null>(null);
  const locked = isFuture || editing;
  const pct = !locked && draggingPct !== null ? draggingPct : h.value;

  const openFromBody = (e: MouseEvent<HTMLDivElement>) => {
    if (editing || isClickSuppressed()) return;
    const target = e.target as Element;
    if (target.closest("button, input, a, [role=slider], .hp-sw, .hp-fb")) {
      return;
    }
    onOpen();
  };

  const nameLink = (
    <Link
      href={habitPageHref(h.id)}
      className="hp-nm hp-tile__name"
      tabIndex={editing ? -1 : undefined}
      onClick={(e) => {
        if (editing || isClickSuppressed()) e.preventDefault();
      }}
    >
      {h.name}
    </Link>
  );

  const avoidState: "none" | "clean" | "slip" =
    h.kind === "avoid"
      ? h.logged
        ? h.value >= 100
          ? "clean"
          : "slip"
        : "none"
      : "none";

  const isOn =
    h.kind === "check"
      ? h.complete
      : h.kind === "avoid"
        ? avoidState === "clean"
        : pct >= 100;
  const isSlip = h.kind === "avoid" && avoidState === "slip";

  // Live streak while dragging a percent slider across 0% <-> > 0%
  const wasLit = h.kind === "percent" ? h.logged && h.value > 0 : h.streakLit;
  const dragLit = pct > 0;
  const displayStreakLit =
    h.kind === "percent" && draggingPct !== null ? dragLit : h.streakLit;
  const displayStreakCount =
    h.kind === "percent" && draggingPct !== null
      ? h.streak + (dragLit ? 1 : 0) - (wasLit ? 1 : 0)
      : h.streak;

  const style: CSSProperties = {
    "--hcl": h.colorLight,
    "--hcd": h.colorDark,
    ...(h.kind === "percent" ? { "--p": pct } : {}),
  } as CSSProperties;

  const iconEl = (
    <span className="hp-ic" aria-hidden="true">
      <Icon name={h.icon} size={24} active={isOn} />
    </span>
  );

  const streakEl = (
    <HabitStreak
      count={Math.max(0, displayStreakCount)}
      lit={displayStreakLit}
      selectedDay={selectedDay}
    />
  );

  const cardClasses = [
    "hp-hcard",
    "hp-tinted",
    wide ? "hp-trow" : "hp-tl",
    h.kind === "percent" ? "is-pc" : "",
    isOn ? "is-on" : "",
    isSlip ? "is-slip" : "",
  ]
    .filter(Boolean)
    .join(" ");

  if (h.kind === "check") {
    const tick = (
      <TickCircle
        name={h.name}
        checked={h.complete}
        selectedDay={selectedDay}
        disabled={locked}
        editing={editing}
        onClick={onTick}
      />
    );
    return (
      <div
        className={cardClasses}
        style={style}
        data-kind="check"
        onClick={openFromBody}
      >
        {wide ? (
          <>
            {iconEl}
            <span className="hp-tx">
              {nameLink}
              <span>{streakEl}</span>
            </span>
            {tick}
          </>
        ) : (
          <>
            <span className="hp-th">
              {iconEl}
              {nameLink}
            </span>
            <span className="hp-st">{streakEl}</span>
            {tick}
          </>
        )}
      </div>
    );
  }

  if (h.kind === "avoid") {
    const toggle = (
      <AvoidToggle
        name={h.name}
        state={avoidState}
        selectedDay={selectedDay}
        disabled={locked}
        editing={editing}
        onSelect={onSet}
      />
    );
    return (
      <div
        className={cardClasses}
        style={style}
        data-kind="avoid"
        onClick={openFromBody}
      >
        {wide ? (
          <>
            {iconEl}
            <span className="hp-tx">
              {nameLink}
              <span>{streakEl}</span>
            </span>
            {toggle}
          </>
        ) : (
          <>
            <span className="hp-th">
              {iconEl}
              {nameLink}
            </span>
            <span className="hp-sv">{streakEl}</span>
            {toggle}
          </>
        )}
      </div>
    );
  }

  // Percent habit
  const numEl = <PercentNumber value={pct} instant={draggingPct !== null} />;
  const sliderEl = (
    <FillSlider
      name={h.name}
      pct={pct}
      disabled={locked}
      editing={editing}
      isDragging={draggingPct !== null}
      onDrag={setDraggingPct}
      onCommit={onSet}
    />
  );

  return (
    <div
      className={cardClasses}
      style={style}
      data-kind="percent"
      onClick={openFromBody}
    >
      {wide ? (
        <>
          {iconEl}
          <span className="hp-tx">
            <span className="hp-nl">
              <span className="hp-nl__title">
                {nameLink}
                {streakEl}
              </span>
              {numEl}
            </span>
            {sliderEl}
          </span>
        </>
      ) : (
        <>
          <span className="hp-th">
            {iconEl}
            {nameLink}
          </span>
          <span className="hp-qb">
            {streakEl}
            {numEl}
          </span>
          {sliderEl}
        </>
      )}
    </div>
  );
}
