// Keyboard helpers for composite widgets that keep one tab stop ("roving
// tabindex"): the calendar and heatmap grids, radio groups and tabs. Pure
// functions, so the arrow-key rules are tested without a browser.

export interface GridMove {
  /** How many items there are in all. */
  count: number;
  /** Index change for ArrowRight (ArrowLeft is the negative). */
  stepX: number;
  /** Index change for ArrowDown (ArrowUp is the negative). */
  stepY: number;
  /** Items that can't take focus (blank cells, days outside the data). */
  isDisabled?: (index: number) => boolean;
  /**
   * Home and End go to the start and end of the row the item is in when this
   * is set (a calendar's week); otherwise to the first and last item.
   */
  rowSize?: number;
}

const STEPS: Record<string, (m: GridMove) => number> = {
  ArrowRight: (m) => m.stepX,
  ArrowLeft: (m) => -m.stepX,
  ArrowDown: (m) => m.stepY,
  ArrowUp: (m) => -m.stepY,
};

/**
 * Where focus goes from [index] on [key]: one step the way the arrow points,
 * skipping disabled items by repeating the step, never wrapping and never
 * leaving the grid. Returns [index] itself when nothing can take focus that
 * way, and for keys that aren't navigation.
 */
export function nextGridIndex(
  index: number,
  key: string,
  move: GridMove,
): number {
  const off = (i: number) => i < 0 || i >= move.count || !!move.isDisabled?.(i);
  const firstFrom = (from: number, to: number) => {
    const dir = to >= from ? 1 : -1;
    for (let i = from; dir > 0 ? i <= to : i >= to; i += dir) {
      if (!off(i)) return i;
    }
    return index;
  };
  if (key === "Home" || key === "End") {
    const start = move.rowSize
      ? Math.floor(index / move.rowSize) * move.rowSize
      : 0;
    const end = move.rowSize
      ? Math.min(start + move.rowSize, move.count) - 1
      : move.count - 1;
    return key === "Home" ? firstFrom(start, end) : firstFrom(end, start);
  }
  const step = STEPS[key]?.(move);
  if (!step) return index;
  for (let i = index + step; i >= 0 && i < move.count; i += step) {
    if (!off(i)) return i;
  }
  return index;
}

/**
 * The item a radio group or tab list moves to on [key] (arrows wrap around,
 * Home and End jump to the ends), or null for any other key. Disabled items
 * are skipped.
 */
export function radioNextIndex(
  index: number,
  key: string,
  count: number,
  isDisabled?: (index: number) => boolean,
): number | null {
  if (count <= 0) return null;
  let dir = 0;
  let from = index;
  if (key === "ArrowRight" || key === "ArrowDown") dir = 1;
  else if (key === "ArrowLeft" || key === "ArrowUp") dir = -1;
  else if (key === "Home") {
    dir = 1;
    from = -1;
  } else if (key === "End") {
    dir = -1;
    from = count;
  } else return null;
  for (let n = 0; n < count; n++) {
    from = (((from + dir) % count) + count) % count;
    if (!isDisabled?.(from)) return from;
  }
  return null;
}

/** The tabIndex of item [index] in a group whose checked item is [checked]. */
export function rovingTabIndex(
  index: number,
  checked: number,
  isDisabled?: (index: number) => boolean,
): 0 | -1 {
  return index === (checked >= 0 ? checked : 0) && !isDisabled?.(index)
    ? 0
    : -1;
}

/**
 * onKeyDown for a radio group or tab list: arrows move focus to the next
 * item (items are the container's children matching [selector]) and click it,
 * so the choice follows focus. Use as `onKeyDown={radioKeyHandler()}` on the
 * element with role radiogroup / tablist.
 */
export function radioKeyHandler(
  selector = '[role="radio"], [role="tab"]',
): (event: {
  key: string;
  currentTarget: Element;
  target: EventTarget;
  preventDefault: () => void;
  altKey?: boolean;
  ctrlKey?: boolean;
  metaKey?: boolean;
}) => void {
  return (event) => {
    if (event.altKey || event.ctrlKey || event.metaKey) return;
    const items = Array.from(
      event.currentTarget.querySelectorAll<HTMLElement>(selector),
    );
    const from = items.findIndex(
      (el) => el === event.target || el.contains(event.target as Node),
    );
    if (from < 0) return;
    const to = radioNextIndex(
      from,
      event.key,
      items.length,
      (i) => (items[i] as HTMLButtonElement).disabled === true,
    );
    if (to === null || to === from) {
      if (to !== null) event.preventDefault();
      return;
    }
    event.preventDefault();
    items[to].focus();
    items[to].click();
  };
}
