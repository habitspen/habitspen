"use client";

import type { Entry } from "@/lib/api";
import { HpIcon } from "@/lib/icons";
import {
  habitIcon,
  type TodayRoutineCard,
  type TodayRoutineHabitItem,
} from "@/lib/today-view";

/**
 * Vertical "Today's timeline" rail at the bottom of the Tiles tab:
 * every routine in time order with its habits as live-ticking pill chips.
 */
export function TodayTimeline({
  routines,
  entriesByHabit,
  onToggle,
}: {
  routines: readonly TodayRoutineCard[];
  entriesByHabit: ReadonlyMap<string, Entry>;
  onToggle: (item: TodayRoutineHabitItem, entry: Entry | null) => void;
}) {
  if (routines.length === 0) return null;

  return (
    <section aria-label="Today’s timeline" className="hp-tv-sec-wrap">
      <h2 className="hp-tv-sec">Today’s timeline</h2>
      <p className="hp-tv-sub">
        Every routine in time order, with its habits to tick.
      </p>
      <div className="hp-tv">
        {routines.map((r) => {
          const isNext = r.state === "next";
          const isFull = r.allDone;
          const rowCls = [
            "hp-tv-r",
            "hp-tinted",
            isNext ? "is-next" : "",
            isFull ? "is-full" : "",
          ]
            .filter(Boolean)
            .join(" ");
          return (
            <div
              key={r.id}
              className={rowCls}
              style={
                {
                  "--hcl": r.colorLight,
                  "--hcd": r.colorDark,
                } as React.CSSProperties
              }
            >
              <span className="hp-tv-tm">
                {r.time}
                {r.ampm && <small>{r.ampm}</small>}
              </span>
              <span className="hp-tv-n">
                <i aria-hidden="true" />
              </span>
              <div className="hp-tv-b">
                <div className="hp-tv-h">
                  <b className="hp-tv-name">{r.name}</b>
                  <span
                    className={`hp-sn-st${r.pillKind === "next" ? " hp-sn-st--next" : r.pillKind === "done" ? " hp-sn-st--done" : ""}`}
                  >
                    {r.pillKind === "done" && (
                      <HpIcon name="check" size={14} width={2.2} />
                    )}
                    {r.pillText}
                  </span>
                </div>
                <div className="hp-tv-ch">
                  {r.items.length === 0 ? (
                    <span className="hp-tv-empty">No habits due today</span>
                  ) : (
                    r.items.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        role="checkbox"
                        aria-checked={item.done}
                        data-timeline-chip={item.id}
                        className={`hp-tv-c hp-tinted hp-hit${item.done ? " is-on" : ""}`}
                        style={
                          {
                            "--hcl": item.colorLight,
                            "--hcd": item.colorDark,
                          } as React.CSSProperties
                        }
                        onClick={() =>
                          onToggle(item, entriesByHabit.get(item.id) ?? null)
                        }
                      >
                        <span className="hp-tv-x" aria-hidden="true">
                          <HpIcon
                            name={habitIcon(item.habit)}
                            size={17}
                            active={item.done}
                            color="var(--c)"
                          />
                        </span>
                        <span>{item.name}</span>
                        {item.done && (
                          <span className="hp-tv-chk" aria-hidden="true">
                            ✓
                          </span>
                        )}
                      </button>
                    ))
                  )}
                </div>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
