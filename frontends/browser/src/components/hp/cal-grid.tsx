"use client";

import { type HTMLAttributes, type ReactNode, useRef } from "react";
import { nextGridIndex } from "@/lib/roving";

/** What each cell must spread on its button to join the grid's one tab stop. */
export interface CalCellProps {
  tabIndex: 0 | -1;
  "data-day": string;
}

/**
 * A month calendar as an ARIA grid: seven columns, one `row` per week (the
 * rows are `display: contents`, so the layout stays one CSS grid), leading
 * blanks as empty cells, and a single tab stop that moves with the arrow keys
 * (Left/Right a day, Up/Down a week, Home/End the ends of the week); days that
 * can't be used are skipped. Enter and Space press the focused day: each cell
 * is a native button.
 *
 * The tab stop is the picked day, else today, else the first usable day.
 */
export function CalGrid<C extends { day: string }>({
  lead,
  cells,
  isDisabled,
  pickedDay,
  today,
  renderCell,
  ...gridProps
}: {
  /** Blank cells before the 1st (weekday index of the 1st, Monday = 0). */
  lead: number;
  cells: readonly C[];
  isDisabled: (cell: C) => boolean;
  pickedDay: string | null;
  today: string;
  renderCell: (cell: C, nav: CalCellProps) => ReactNode;
} & Omit<HTMLAttributes<HTMLDivElement>, "role" | "children" | "onKeyDown">) {
  const grid = useRef<HTMLDivElement>(null);
  const count = lead + cells.length;
  const off = (i: number) => i < lead || isDisabled(cells[i - lead]);

  const enabled = cells.filter((c) => !isDisabled(c));
  const stop = (
    enabled.find((c) => c.day === pickedDay) ??
    enabled.find((c) => c.day === today) ??
    enabled[0]
  )?.day;

  const items: ReactNode[] = [];
  for (let i = 0; i < lead; i++) {
    items.push(<span key={`l${i}`} role="gridcell" aria-hidden="true" />);
  }
  for (const cell of cells) {
    items.push(
      renderCell(cell, {
        tabIndex: !isDisabled(cell) && cell.day === stop ? 0 : -1,
        "data-day": cell.day,
      }),
    );
  }
  const rows: ReactNode[] = [];
  for (let r = 0; r * 7 < items.length; r++) {
    rows.push(
      <div key={r} role="row" className="hp-cal__row">
        {items.slice(r * 7, r * 7 + 7)}
      </div>,
    );
  }

  return (
    <div
      {...gridProps}
      ref={grid}
      role="grid"
      onKeyDown={(event) => {
        if (event.altKey || event.ctrlKey || event.metaKey) return;
        const from = (event.target as Element).closest<HTMLElement>(
          "[data-day]",
        );
        if (!from) return;
        const index = lead + cells.findIndex((c) => c.day === from.dataset.day);
        const next = nextGridIndex(index, event.key, {
          count,
          stepX: 1,
          stepY: 7,
          isDisabled: off,
          rowSize: 7,
        });
        const handled = ["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"];
        if (
          !handled.includes(event.key) &&
          !["Home", "End"].includes(event.key)
        )
          return;
        event.preventDefault();
        if (next === index) return;
        grid.current
          ?.querySelector<HTMLElement>(`[data-day="${cells[next - lead].day}"]`)
          ?.focus();
      }}
    >
      {rows}
    </div>
  );
}
