"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { CircleButton, PillButton, ScoreRing } from "@/components/hp";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { parseDay } from "@/lib/dates";
import { HpIcon as Icon } from "@/lib/icons";
import {
  DAY_INITIALS,
  DAY_NAMES,
  MAX_WEEK_OFFSET,
  MIN_WEEK_OFFSET,
  MONTH_NAMES,
  monthCalendarCells,
  monthYearLabel,
  shortMonthName,
  type WeekBarData,
} from "@/lib/today-view";
import { ScoreRingCelebration } from "./celebration";

const EASE_SLIDE = "cubic-bezier(0.3, 0.8, 0.25, 1)";

function animateEl(
  el: Element | null,
  keyframes: Keyframe[],
  options: KeyframeAnimationOptions,
): Animation | null {
  if (!el || typeof el.animate !== "function") return null;
  return el.animate(keyframes, options);
}

export interface WeekHeaderProps {
  today: string;
  selectedDay: string;
  weekOffset: number;
  minWeekOffset?: number;
  earliestMonth: { year: number; month: number };
  bars: WeekBarData[];
  score: number;
  exactScore: number | null;
  isFuture: boolean;
  perfect: boolean;
  isToday: boolean;
  celebrationCount: number;
  celebrationLive: boolean;
  celebrationsEnabled: boolean;
  calendarOpen: boolean;
  onCalendarOpenChange: (open: boolean) => void;
  onSelectDay: (day: string) => void;
  onChangeWeek: (nextWeek: number, direction: number) => void;
  onGoToday: () => void;
}

/**
 * Today header (short month + orange dot, optional Today pill, Calendar toggle,
 * Pro diamond, 56px animated ScoreRing with adapted 100% celebration) and the
 * 7-day week strip that smoothly unfolds into a month calendar.
 */
export function WeekHeader({
  today,
  selectedDay,
  weekOffset,
  minWeekOffset = MIN_WEEK_OFFSET,
  earliestMonth,
  bars,
  score,
  exactScore,
  isFuture,
  perfect,
  isToday,
  celebrationCount,
  celebrationLive,
  celebrationsEnabled,
  calendarOpen,
  onCalendarOpenChange,
  onSelectDay,
  onChangeWeek,
  onGoToday,
}: WeekHeaderProps) {
  const motionPref = useMotionChoice();
  const isReduced = () =>
    motionPref === "reduce" ||
    (typeof document !== "undefined" && motionReduced());

  const todayDate = parseDay(today);
  const todayYear = todayDate.getFullYear();
  const todayMonth = todayDate.getMonth();
  const selDate = parseDay(selectedDay);

  const [viewYear, setViewYear] = useState(selDate.getFullYear());
  const [viewMonth, setViewMonth] = useState(selDate.getMonth());
  const [calTilting, setCalTilting] = useState(false);
  const [calTiltSeq, setCalTiltSeq] = useState(0);

  useEffect(() => {
    if (!calTilting) return;
    const id = window.setTimeout(() => setCalTilting(false), 450);
    return () => window.clearTimeout(id);
  }, [calTilting, calTiltSeq]);

  // Refs for smooth WAAPI height & slide transitions (no state-in-effect needed)
  const wkcRef = useRef<HTMLDivElement | null>(null);
  const headingRef = useRef<HTMLHeadingElement | null>(null);
  const mcalRef = useRef<HTMLDivElement | null>(null);
  const mhdLabelRef = useRef<HTMLSpanElement | null>(null);
  const prevHeightRef = useRef(0);
  const pendingAnimRef = useRef<"toggle" | "month" | null>(null);
  const pendingDirRef = useRef<-1 | 1>(1);
  const dragStart = useRef<{ x: number; y: number } | null>(null);
  const suppressClick = useRef(false);

  // Displayed short month in the header: calendar's browsed month while open,
  // selected day's month otherwise.
  const displayedMonthKey = calendarOpen
    ? `${viewYear}-${String(viewMonth + 1).padStart(2, "0")}`
    : selectedDay.slice(0, 7);
  const displayedMonthShort = calendarOpen
    ? MONTH_NAMES[viewMonth].slice(0, 3)
    : shortMonthName(selectedDay);

  // Track month heading changes so we only slide ±12px vertically on actual change.
  const [monthSlide, setMonthSlide] = useState<{
    key: string;
    dir: -1 | 1;
    seq: number;
  }>({ key: displayedMonthKey, dir: 1, seq: 0 });
  if (displayedMonthKey !== monthSlide.key) {
    setMonthSlide({
      key: displayedMonthKey,
      dir: displayedMonthKey < monthSlide.key ? -1 : 1,
      seq: monthSlide.seq + 1,
    });
  }

  // Animate header short month ±12px vertically on change (340ms ease-slide).
  useLayoutEffect(() => {
    if (monthSlide.seq === 0 || isReduced()) return;
    animateEl(
      headingRef.current,
      [
        { opacity: 0, transform: `translateY(${monthSlide.dir * 12}px)` },
        { opacity: 1, transform: "none" },
      ],
      { duration: 340, easing: EASE_SLIDE },
    );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [monthSlide.seq]);

  // Animate calendar open/close container height (400ms) + fade (300ms, 60ms delay)
  // and month-step slide (±28px grid 380ms, ±16px label 340ms, height 360ms).
  useLayoutEffect(() => {
    const kind = pendingAnimRef.current;
    const h0 = prevHeightRef.current;
    const dir = pendingDirRef.current;
    pendingAnimRef.current = null;
    prevHeightRef.current = 0;

    const el = wkcRef.current;
    if (!kind || !el || isReduced()) return;

    if (kind === "toggle") {
      const h1 = el.offsetHeight;
      if (h0 > 0 && h1 !== h0) {
        el.style.overflow = "hidden";
        const anim = animateEl(
          el,
          [{ height: `${h0}px` }, { height: `${h1}px` }],
          { duration: 400, easing: EASE_SLIDE },
        );
        if (anim) {
          const cleanup = () => {
            el.style.overflow = "";
          };
          anim.onfinish = cleanup;
          anim.oncancel = cleanup;
        } else {
          el.style.overflow = "";
        }
      }
      Array.from(el.children).forEach((child) => {
        animateEl(
          child,
          [
            { opacity: 0, transform: "translateY(-6px)" },
            { opacity: 1, transform: "none" },
          ],
          {
            duration: 300,
            delay: 60,
            easing: EASE_SLIDE,
            fill: "backwards",
          },
        );
      });
      return;
    }

    if (kind === "month") {
      const h1 = el.offsetHeight;
      if (h0 > 0 && h1 !== h0) {
        el.style.overflow = "hidden";
        const anim = animateEl(
          el,
          [{ height: `${h0}px` }, { height: `${h1}px` }],
          { duration: 360, easing: EASE_SLIDE },
        );
        if (anim) {
          const cleanup = () => {
            el.style.overflow = "";
          };
          anim.onfinish = cleanup;
          anim.oncancel = cleanup;
        } else {
          el.style.overflow = "";
        }
      }
      animateEl(
        mcalRef.current,
        [
          { opacity: 0, transform: `translateX(${dir * 28}px)` },
          { opacity: 1, transform: "none" },
        ],
        { duration: 380, easing: EASE_SLIDE },
      );
      animateEl(
        mhdLabelRef.current,
        [
          { opacity: 0, transform: `translateX(${dir * 16}px)` },
          { opacity: 1, transform: "none" },
        ],
        { duration: 340, easing: EASE_SLIDE },
      );
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [calendarOpen, viewYear, viewMonth]);

  const canPrevWeek = weekOffset > minWeekOffset;
  const canNextWeek = weekOffset < MAX_WEEK_OFFSET;

  const viewMonthNum = viewYear * 12 + viewMonth;
  const minMonthNum = earliestMonth.year * 12 + earliestMonth.month;
  const maxMonthNum = todayYear * 12 + todayMonth;
  const canPrevMonth = viewMonthNum > minMonthNum;
  const canNextMonth = viewMonthNum < maxMonthNum;

  const isViewingTodayMonth =
    viewYear === todayYear && viewMonth === todayMonth;
  const showTodayPill =
    selectedDay !== today || (calendarOpen && !isViewingTodayMonth);

  const toggleCalendar = () => {
    prevHeightRef.current = wkcRef.current?.offsetHeight ?? 0;
    pendingAnimRef.current = "toggle";
    if (!calendarOpen) {
      const d = parseDay(selectedDay);
      const clampedNum = Math.max(
        minMonthNum,
        Math.min(maxMonthNum, d.getFullYear() * 12 + d.getMonth()),
      );
      setViewYear(Math.floor(clampedNum / 12));
      setViewMonth(clampedNum % 12);
    }
    setCalTilting(true);
    setCalTiltSeq((n) => n + 1);
    onCalendarOpenChange(!calendarOpen);
  };

  const stepMonth = (delta: -1 | 1) => {
    const nextNum = Math.max(
      minMonthNum,
      Math.min(maxMonthNum, viewMonthNum + delta),
    );
    if (nextNum === viewMonthNum) return;
    prevHeightRef.current = wkcRef.current?.offsetHeight ?? 0;
    pendingAnimRef.current = "month";
    pendingDirRef.current = delta;
    setViewYear(Math.floor(nextNum / 12));
    setViewMonth(nextNum % 12);
  };

  const handlePickMonthDay = (day: string) => {
    prevHeightRef.current = wkcRef.current?.offsetHeight ?? 0;
    pendingAnimRef.current = "toggle";
    onSelectDay(day);
    onCalendarOpenChange(false);
  };

  const handleGoToday = () => {
    if (calendarOpen) {
      prevHeightRef.current = wkcRef.current?.offsetHeight ?? 0;
      pendingAnimRef.current = "toggle";
      onCalendarOpenChange(false);
    }
    setViewYear(todayYear);
    setViewMonth(todayMonth);
    onGoToday();
  };

  const ringLabel = isFuture
    ? "Future day preview"
    : exactScore === null
      ? "No habits due"
      : `Daily score ${score} out of 100`;

  const showCelebration = isToday && perfect;
  const liveCelebration =
    showCelebration &&
    celebrationCount > 0 &&
    celebrationLive &&
    celebrationsEnabled;

  const cells = calendarOpen ? monthCalendarCells(viewYear, viewMonth) : [];

  return (
    <>
      <header className="hp-a-title hp-thd">
        <div className="hp-thd__left">
          <h1 ref={headingRef} className="hp-h1 hp-thd__month">
            {displayedMonthShort}
            <span className="hp-dot">.</span>
          </h1>
        </div>
        <div className="hp-thd__right">
          {showTodayPill && (
            <PillButton active onClick={handleGoToday}>
              Today
            </PillButton>
          )}
          <CircleButton
            size={44}
            variant="raised"
            icon="calendarMonth"
            iconSize={22}
            active={calendarOpen}
            tilt={calTilting}
            aria-label={calendarOpen ? "Close calendar" : "Open calendar"}
            aria-expanded={calendarOpen}
            onClick={toggleCalendar}
          />
          <div
            className="hp-ring-wrap"
            data-daily-score={
              isFuture || exactScore === null ? "" : String(score)
            }
            data-celebrate={showCelebration ? "true" : undefined}
          >
            <ScoreRing score={score} size={56} label={ringLabel} />
            {showCelebration && (
              <ScoreRingCelebration
                key={`cel-${celebrationCount}`}
                live={liveCelebration}
                still={!celebrationsEnabled}
              />
            )}
          </div>
        </div>
      </header>

      <section
        aria-label={calendarOpen ? "Month calendar" : "Week"}
        className="hp-a-week hp-box"
      >
        <div ref={wkcRef} className="hp-wkc">
          {calendarOpen ? (
            <>
              <div className="hp-mhd">
                <CircleButton
                  size={40}
                  variant="raised"
                  icon="cl"
                  iconSize={20}
                  nudge="left"
                  disabled={!canPrevMonth}
                  aria-label="Previous month"
                  onClick={() => stepMonth(-1)}
                />
                <span ref={mhdLabelRef} className="hp-mhd__label">
                  {monthYearLabel(viewYear, viewMonth)}
                </span>
                <CircleButton
                  size={40}
                  variant="raised"
                  icon="cr"
                  iconSize={20}
                  nudge="right"
                  disabled={!canNextMonth}
                  aria-label="Next month"
                  onClick={() => stepMonth(1)}
                />
              </div>
              <div
                ref={mcalRef}
                className="hp-mcal"
                role="grid"
                aria-label={monthYearLabel(viewYear, viewMonth)}
              >
                {DAY_INITIALS.map((letter, idx) => (
                  <span
                    key={`h-${idx}`}
                    className="hp-mcal__wd"
                    aria-hidden="true"
                  >
                    {letter}
                  </span>
                ))}
                {cells.map((day, idx) => {
                  if (!day) {
                    return (
                      <span
                        key={`sp-${idx}`}
                        className="hp-mcal__sp"
                        aria-hidden="true"
                      />
                    );
                  }
                  const d = parseDay(day);
                  const isSel = day === selectedDay;
                  const isTd = day === today;
                  const disabled = day > today;
                  const wd = (d.getDay() + 6) % 7;
                  const yearPart =
                    d.getFullYear() !== todayYear ? `, ${d.getFullYear()}` : "";
                  const label = `${DAY_NAMES[wd]} ${MONTH_NAMES[d.getMonth()]} ${d.getDate()}${yearPart}${isTd ? ", today" : ""}${disabled ? ", future" : ""}`;
                  return (
                    <button
                      key={day}
                      type="button"
                      disabled={disabled}
                      aria-pressed={isSel}
                      aria-label={label}
                      data-day={day}
                      className={`hp-mcal__day hp-hit${isSel ? " is-sel" : ""}${isTd ? " is-td" : ""}`}
                      onClick={() => handlePickMonthDay(day)}
                    >
                      {d.getDate()}
                    </button>
                  );
                })}
              </div>
            </>
          ) : (
            <div
              role="group"
              aria-label="Week days"
              className="hp-week"
              onPointerDown={(e) => {
                dragStart.current = { x: e.clientX, y: e.clientY };
                suppressClick.current = false;
              }}
              onPointerCancel={() => {
                dragStart.current = null;
              }}
              onPointerUp={(e) => {
                if (!dragStart.current) return;
                const dx = e.clientX - dragStart.current.x;
                const dy = e.clientY - dragStart.current.y;
                dragStart.current = null;
                if (Math.abs(dx) > 50 && Math.abs(dx) > Math.abs(dy) * 1.5) {
                  suppressClick.current = true;
                  if (dx > 0 && canPrevWeek) {
                    onChangeWeek(weekOffset - 1, -1);
                  } else if (dx < 0 && canNextWeek) {
                    onChangeWeek(weekOffset + 1, 1);
                  }
                }
              }}
              onClickCapture={(e) => {
                if (suppressClick.current) {
                  suppressClick.current = false;
                  e.stopPropagation();
                  e.preventDefault();
                }
              }}
            >
              {bars.map((b) => {
                const selected = b.day === selectedDay;
                return (
                  <button
                    key={b.day}
                    type="button"
                    className="hp-week__day hp-press-btn hp-hit"
                    aria-pressed={selected}
                    aria-label={b.ariaLabel}
                    data-day={b.day}
                    onClick={() => onSelectDay(b.day)}
                  >
                    <span className="hp-crown" aria-hidden="true">
                      {b.perfect && (
                        <span data-crown="true" className="hp-crown__icon">
                          <Icon name="crown" size={14} width={2} />
                        </span>
                      )}
                    </span>
                    <span className="hp-week__wd" aria-hidden="true">
                      {b.initial}
                    </span>
                    <span
                      className={`hp-dn${selected ? " is-sel" : ""}${b.isToday && !selected ? " is-td" : ""}${b.isFuture && !selected ? " is-fut" : ""}`}
                    >
                      {b.dateNum}
                    </span>
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </section>
    </>
  );
}
