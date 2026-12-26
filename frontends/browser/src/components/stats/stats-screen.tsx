"use client";

import { useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useMemo, useRef, useState } from "react";
import { CircleButton, Segmented } from "@/components/hp";
import { CalGrid } from "@/components/hp/cal-grid";
import type { Habit, HabitStats, MoodStats, ScorePoint } from "@/lib/api";
import { useBrowserOnly } from "@/lib/browser";
import { DAY_SHORT, paletteEntry } from "@/lib/hp-days";
import { HpIcon as Icon } from "@/lib/icons";
import { moodMeta } from "@/lib/journal-view";
import {
  prefetchHabit,
  statsRange,
  useHabits,
  useHabitStats,
  useMoodStats,
  useScores,
} from "@/lib/queries";
import {
  buildChartGeometry,
  buildStatsMonthGrid,
  buildTrendSeries,
  buildYearHeatmap,
  computeStatsSummary,
  earliestStatsDay,
  extraMonthFetchRange,
  longDateLabel,
  monthsBetween,
  SHADES,
  shadeLevel,
  shiftMonth,
  splitDay,
  STATS_RANGES,
  type StatsRange,
  throughDate,
  yearHeatmapRange,
} from "@/lib/stats-view";
import { nextGridIndex } from "@/lib/roving";
import { useBreakpoint } from "@/lib/use-breakpoint";
import { useToday } from "@/lib/use-today";
import { HpCountUp } from "./count-up";

const ROVING_KEYS = [
  "ArrowLeft",
  "ArrowRight",
  "ArrowUp",
  "ArrowDown",
  "Home",
  "End",
];

const RATE_KEY: Record<StatsRange, "rate_7" | "rate_30" | "rate_90"> = {
  7: "rate_7",
  30: "rate_30",
  90: "rate_90",
};

/**
 * /stats in the Habits Pen design.
 * One React tree across every screen size (CSS switches layouts so resizing
 * across 1024px / 1800px never unmounts state):
 *   phone (<1024): 2x2 tiles, swipeable month calendar, trends (touch read-out), completion by habit.
 *   desktop (1024..1799): 4 tiles, full-year heatmap, trends + chart (hover tooltip + table) beside completion (3:2).
 *   ultra-wide (>=1800): title + 4 tiles in one row; heatmap + trends/chart left, completion in two columns right.
 */
export function StatsScreen() {
  useBrowserOnly();
  const bp = useBreakpoint();
  const today = useToday();
  const client = useQueryClient();

  const todayParts = useMemo(() => splitDay(today), [today]);
  const [range, setRange] = useState<StatsRange>(30);
  const [rangeN, setRangeN] = useState(0);
  const [pickedDay, setPickedDay] = useState<string | null>(null);
  const [viewedMonth, setViewedMonth] = useState<{
    year: number;
    month: number;
  }>(() => ({ year: todayParts.year, month: todayParts.month }));
  const [followingCurrentMonth, setFollowingCurrentMonth] = useState(true);
  const [syncedToday, setSyncedToday] = useState(today);
  const [monthAnim, setMonthAnim] = useState<{ n: number; dir: number }>({
    n: 0,
    dir: 1,
  });
  const [heatmapYear, setHeatmapYear] = useState<number>(todayParts.year);

  if (today !== syncedToday) {
    setSyncedToday(today);
    if (
      followingCurrentMonth &&
      (viewedMonth.year !== todayParts.year ||
        viewedMonth.month !== todayParts.month)
    ) {
      setViewedMonth({ year: todayParts.year, month: todayParts.month });
      setPickedDay(null);
    }
    if (heatmapYear > todayParts.year) {
      setHeatmapYear(todayParts.year);
    }
  }

  const [yearStart, yearEnd] = useMemo(() => statsRange(today), [today]);
  const scoresQuery = useScores(yearStart, yearEnd);
  const statsQuery = useHabitStats(today);
  const habitsQuery = useHabits();
  const moodQuery = useMoodStats(range, today);

  const shownMonth = useMemo(
    () =>
      followingCurrentMonth
        ? { year: todayParts.year, month: todayParts.month }
        : viewedMonth,
    [followingCurrentMonth, todayParts.year, todayParts.month, viewedMonth],
  );
  const extraRange = useMemo(
    () => extraMonthFetchRange(shownMonth.year, shownMonth.month, yearStart),
    [shownMonth.year, shownMonth.month, yearStart],
  );
  const extraScoresQuery = useScores(
    extraRange?.[0] ?? yearStart,
    extraRange?.[1] ?? yearEnd,
    extraRange !== null,
  );

  const points = scoresQuery.data;
  const habitStats = statsQuery.data;
  const habits = habitsQuery.data;

  const earliestDay = useMemo(
    () =>
      habits && points ? earliestStatsDay(habits, points, today) : yearStart,
    [habits, points, today, yearStart],
  );

  const earliestParts = useMemo(() => splitDay(earliestDay), [earliestDay]);
  const effectiveHeatmapYear = Math.max(
    earliestParts.year,
    Math.min(todayParts.year, heatmapYear),
  );
  const heatRange = useMemo(
    () =>
      effectiveHeatmapYear < todayParts.year
        ? yearHeatmapRange(effectiveHeatmapYear, today)
        : null,
    [effectiveHeatmapYear, todayParts.year, today],
  );
  const heatScoresQuery = useScores(
    heatRange?.[0] ?? yearStart,
    heatRange?.[1] ?? yearEnd,
    heatRange !== null,
  );

  const scoresByDay = useMemo(() => {
    const map = new Map<string, ScorePoint>();
    for (const p of extraScoresQuery.data ?? []) map.set(p.day, p);
    for (const p of heatScoresQuery.data ?? []) map.set(p.day, p);
    for (const p of scoresQuery.data ?? []) map.set(p.day, p);
    return map;
  }, [extraScoresQuery.data, heatScoresQuery.data, scoresQuery.data]);

  const loading =
    (!points && !scoresQuery.error) ||
    (!habitStats && !statsQuery.error) ||
    (!habits && !habitsQuery.error);
  const loadError = scoresQuery.error ?? statsQuery.error ?? habitsQuery.error;

  const summary = useMemo(
    () =>
      points && habits && habitStats
        ? computeStatsSummary(points, habits, habitStats, today)
        : null,
    [points, habits, habitStats, today],
  );
  const effectiveMonth = useMemo(() => {
    if (
      monthsBetween(
        earliestParts.year,
        earliestParts.month,
        shownMonth.year,
        shownMonth.month,
      ) < 0
    ) {
      return { year: earliestParts.year, month: earliestParts.month };
    }
    if (
      monthsBetween(
        shownMonth.year,
        shownMonth.month,
        todayParts.year,
        todayParts.month,
      ) < 0
    ) {
      return { year: todayParts.year, month: todayParts.month };
    }
    return shownMonth;
  }, [
    earliestParts.year,
    earliestParts.month,
    shownMonth,
    todayParts.year,
    todayParts.month,
  ]);
  const canPrevMonth =
    monthsBetween(
      earliestParts.year,
      earliestParts.month,
      effectiveMonth.year,
      effectiveMonth.month,
    ) > 0;
  const canNextMonth =
    monthsBetween(
      effectiveMonth.year,
      effectiveMonth.month,
      todayParts.year,
      todayParts.month,
    ) > 0;

  const monthGrid = useMemo(
    () =>
      buildStatsMonthGrid(
        effectiveMonth.year,
        effectiveMonth.month,
        today,
        earliestDay,
        scoresByDay,
      ),
    [
      effectiveMonth.year,
      effectiveMonth.month,
      today,
      earliestDay,
      scoresByDay,
    ],
  );

  const heatmapPoints = heatRange !== null ? heatScoresQuery.data : points;
  const heatmapWeeks = useMemo(
    () => (heatmapPoints ? buildYearHeatmap(heatmapPoints) : []),
    [heatmapPoints],
  );

  const trendSeries = useMemo(
    () => (points ? buildTrendSeries(points, today, range) : []),
    [points, today, range],
  );

  const activeHabits = useMemo(
    () => (habits ?? []).filter((h) => !h.archived_on),
    [habits],
  );

  const statsById = useMemo(
    () => new Map((habitStats ?? []).map((s) => [s.habit_id, s])),
    [habitStats],
  );

  const header = (
    <div className="hp-stats__head">
      <div>
        <h1 className="hp-h1">
          Stats<span className="hp-dot">.</span>
        </h1>
        <p className="hp-muted hp-stats__sub">
          Through {throughDate(today)} · averages use completed days
        </p>
      </div>
    </div>
  );

  if (loading) {
    return (
      <div className="hp-apage hp-stats" role="status" aria-label="Loading">
        {header}
        <div className="hp-tiles">
          {[0, 1, 2, 3].map((k) => (
            <div
              key={k}
              style={{
                minHeight: 118,
                borderRadius: 22,
                background: "var(--card)",
              }}
            />
          ))}
        </div>
        <div
          style={{
            height: 280,
            borderRadius: 22,
            background: "var(--card)",
          }}
        />
        <div
          style={{
            height: 300,
            borderRadius: 22,
            background: "var(--card)",
          }}
        />
      </div>
    );
  }

  if (loadError || !points || !habits || !habitStats || !summary) {
    const message =
      loadError instanceof Error ? loadError.message : "Something went wrong.";
    return (
      <div className="hp-apage hp-stats">
        {header}
        <div
          role="alert"
          className="hp-statcard hp-card-white"
          style={{ padding: "22px 20px", gap: 14, alignItems: "flex-start" }}
        >
          <p className="hp-err" style={{ fontSize: 15 }}>
            {message}
          </p>
          <button
            type="button"
            className="hp-abtn hp-abtn--fill hp-press"
            onClick={() => {
              void scoresQuery.refetch();
              void statsQuery.refetch();
              void habitsQuery.refetch();
            }}
          >
            Try again
          </button>
        </div>
      </div>
    );
  }

  if (habits.length === 0 || points.length === 0) {
    return (
      <div className="hp-apage hp-stats">
        {header}
        <div
          className="hp-statcard hp-card-white"
          style={{
            padding: "32px 24px",
            gap: 12,
            alignItems: "center",
            textAlign: "center",
          }}
        >
          <h2 className="hp-h2" style={{ fontSize: 22 }}>
            Nothing to show yet
          </h2>
          <p
            className="hp-muted"
            style={{ margin: 0, fontSize: 15, fontWeight: 500, maxWidth: 360 }}
          >
            Create a habit and log a few days to see your progress.
          </p>
          <Link
            href="/habits"
            transitionTypes={["tab"]}
            className="hp-abtn hp-abtn--fill hp-press"
            style={{ marginTop: 6 }}
          >
            <Icon name="plus" size={18} width={2.4} />
            Go to Tiles
          </Link>
        </div>
      </div>
    );
  }

  const pickedPoint = pickedDay ? (scoresByDay.get(pickedDay) ?? null) : null;
  const monthPickedDay =
    pickedDay &&
    monthGrid.cells.some(
      (c) => c.day === pickedDay && c.kind !== "before" && c.kind !== "future",
    )
      ? pickedDay
      : null;
  const monthPickedPoint = monthPickedDay
    ? (scoresByDay.get(monthPickedDay) ?? null)
    : null;

  const moveMonth = (delta: -1 | 1) => {
    if (delta < 0 && !canPrevMonth) return;
    if (delta > 0 && !canNextMonth) return;
    const next = shiftMonth(effectiveMonth.year, effectiveMonth.month, delta);
    setViewedMonth(next);
    setFollowingCurrentMonth(
      next.year === todayParts.year && next.month === todayParts.month,
    );
    setMonthAnim((a) => ({ n: a.n + 1, dir: delta }));
    setPickedDay(null);
  };

  return (
    <div className="hp-apage hp-stats">
      <div className="hp-stats__top">
        {header}
        <SummaryTiles summary={summary} />
      </div>

      <div className="hp-stats__body">
        <MonthCalendar
          grid={monthGrid}
          today={today}
          canPrev={canPrevMonth}
          canNext={canNextMonth}
          anim={monthAnim}
          pickedDay={monthPickedDay}
          pickedPoint={monthPickedPoint}
          onPick={(day) => setPickedDay((cur) => (cur === day ? null : day))}
          onMove={moveMonth}
        />

        <YearHeatmap
          weeks={heatmapWeeks}
          today={today}
          year={effectiveHeatmapYear}
          earliestYear={earliestParts.year}
          currentYear={todayParts.year}
          loading={heatRange !== null && heatScoresQuery.isPending}
          onChangeYear={(y) => {
            setHeatmapYear(y);
            setPickedDay(null);
          }}
          pickedDay={pickedDay}
          pickedPoint={pickedPoint}
          onPick={(day) => setPickedDay((cur) => (cur === day ? null : day))}
        />

        <div className="hp-stats__trends">
          <h2 className="hp-h2 hp-stats__trends-title">Trends</h2>
          <div className="hp-stats__trends-seg">
            <Segmented
              label="Trend range"
              variant="slide"
              tone="dark"
              value={range}
              onChange={(r) => {
                if (r !== range) {
                  setRange(r);
                  setRangeN((n) => n + 1);
                }
              }}
              options={STATS_RANGES.map((r) => ({
                value: r,
                label: `${r} days`,
              }))}
            />
          </div>
        </div>

        <TrendChart
          series={trendSeries}
          today={today}
          range={range}
          rangeN={rangeN}
          avg7Now={summary.avg7}
          hover={bp !== "phone"}
        />

        <ByHabit
          habits={activeHabits}
          statsById={statsById}
          range={range}
          rangeN={rangeN}
          onPrefetch={(id) => prefetchHabit(client, id)}
        />

        <MoodJournalCard
          stats={moodQuery.data ?? null}
          range={range}
          loading={moodQuery.isPending}
          error={moodQuery.error}
          onRetry={() => void moodQuery.refetch()}
        />
      </div>
    </div>
  );
}

function SummaryTiles({
  summary,
}: {
  summary: ReturnType<typeof computeStatsSummary>;
}) {
  const {
    todayScore,
    todayDue,
    todayComplete,
    avg7,
    delta7,
    avg30,
    longestStreak,
  } = summary;

  const tiles: {
    label: string;
    num: number | null;
    unit: string;
    sub: string;
    ariaValue: string;
    dark?: boolean;
    arrow?: "up" | "down";
  }[] = [
    {
      label: "Today",
      num: todayScore,
      unit: "",
      sub:
        todayScore === null
          ? "Nothing due"
          : `${todayComplete} of ${todayDue} done`,
      ariaValue: todayScore === null ? "none" : `${todayScore}%`,
      dark: true,
    },
    {
      label: "7-day average",
      num: avg7,
      unit: avg7 === null ? "" : "%",
      sub:
        delta7 === null
          ? "Last 7 full days"
          : delta7 === 0
            ? "0 pts vs prior 7 days"
            : `${delta7 > 0 ? "+" : "−"}${Math.abs(delta7)} pts vs prior 7 days`,
      ariaValue: avg7 === null ? "none" : `${avg7}%`,
      arrow:
        delta7 === null || delta7 === 0
          ? undefined
          : delta7 > 0
            ? "up"
            : "down",
    },
    {
      label: "30-day average",
      num: avg30,
      unit: avg30 === null ? "" : "%",
      sub: "Last 30 full days",
      ariaValue: avg30 === null ? "none" : `${avg30}%`,
    },
    {
      label: "Longest streak",
      num: longestStreak ? longestStreak.streak : null,
      unit: longestStreak
        ? longestStreak.streak === 1
          ? " day"
          : " days"
        : "",
      sub: longestStreak ? longestStreak.habitName : "No streak running",
      ariaValue: longestStreak
        ? `${longestStreak.streak} ${longestStreak.streak === 1 ? "day" : "days"}`
        : "none",
    },
  ];

  return (
    <div className="hp-tiles">
      {tiles.map((t, i) => (
        <div
          key={t.label}
          role="group"
          aria-label={`${t.label}: ${t.ariaValue}, ${t.sub}`}
          className={`hp-tile-stat${t.dark ? " is-dark" : ""}`}
          style={{ animationDelay: `${i * 0.06}s` }}
        >
          <span className="hp-tile-stat__label">{t.label}</span>
          <span className="hp-display hp-tile-stat__num">
            {t.num === null ? "–" : <HpCountUp value={t.num} />}
            {t.unit && <span className="hp-tile-stat__unit">{t.unit}</span>}
          </span>
          <span className="hp-tile-stat__sub">
            {t.arrow && (
              <Icon
                name={t.arrow === "up" ? "arrowUpRight" : "arrowDownRight"}
                size={14}
                width={2.6}
                color={
                  t.arrow === "up"
                    ? "var(--hp-trend-up)"
                    : "var(--hp-trend-down)"
                }
                style={{ flex: "0 0 auto" }}
              />
            )}
            <span
              style={{
                minWidth: 0,
                overflow: "hidden",
                textOverflow: "ellipsis",
              }}
            >
              {t.sub}
            </span>
          </span>
        </div>
      ))}
    </div>
  );
}

function ScoreLegend() {
  return (
    <span
      style={{
        display: "flex",
        alignItems: "center",
        flexWrap: "wrap",
        gap: 6,
        fontSize: 14,
        fontWeight: 600,
      }}
      className="hp-muted"
    >
      0%
      {SHADES.map((_, i) => (
        <span
          key={i}
          style={{
            width: 13,
            height: 13,
            borderRadius: 4,
            background: `var(--hp-cal-s${i})`,
          }}
        />
      ))}
      100%
      <span
        style={{
          width: 13,
          height: 13,
          borderRadius: 4,
          boxShadow: "inset 0 0 0 1.5px var(--line2)",
          marginLeft: 8,
        }}
      />
      Nothing due
    </span>
  );
}

function PickLine({
  day,
  point,
  today,
}: {
  day: string;
  point: ScorePoint | null;
  today: string;
}) {
  const score = point && point.score !== null ? Math.round(point.score) : null;
  const href = day === today ? "/" : `/?day=${day}`;
  return (
    <>
      <span
        style={{
          display: "flex",
          alignItems: "center",
          gap: 8,
          fontSize: 14,
          fontWeight: 700,
          minWidth: 0,
          flexWrap: "wrap",
        }}
      >
        <span
          style={{
            flex: "0 0 14px",
            width: 14,
            height: 14,
            borderRadius: 4,
            background:
              score === null
                ? "transparent"
                : `var(--hp-cal-s${shadeLevel(score)})`,
            boxShadow:
              score === null ? "inset 0 0 0 1.5px var(--line2)" : "none",
          }}
        />
        <span>
          {score === null
            ? "Nothing due"
            : `${score}% · ${point!.complete} of ${point!.due} done`}{" "}
          · {longDateLabel(day, today)}
        </span>
      </span>
      <Link
        href={href}
        prefetch={false}
        transitionTypes={["tab"]}
        className="hp-abtn hp-abtn--fill hp-press"
        style={{ height: 44, fontSize: 14, flex: "0 0 auto" }}
      >
        Open day
      </Link>
    </>
  );
}

function MonthCalendar({
  grid,
  today,
  canPrev,
  canNext,
  anim,
  pickedDay,
  pickedPoint,
  onPick,
  onMove,
}: {
  grid: ReturnType<typeof buildStatsMonthGrid>;
  today: string;
  canPrev: boolean;
  canNext: boolean;
  anim: { n: number; dir: number };
  pickedDay: string | null;
  pickedPoint: ScorePoint | null;
  onPick: (day: string) => void;
  onMove: (delta: -1 | 1) => void;
}) {
  const dragStart = useRef<{ x: number; y: number } | null>(null);
  const suppressClick = useRef(false);
  const isCurrentMonth = !canNext;

  return (
    <section
      aria-label="Daily score by month"
      className="hp-statcard hp-stats__cal"
      style={{ padding: "16px", gap: 12 }}
    >
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 8,
        }}
      >
        <CircleButton
          size={40}
          variant="raised"
          icon="left"
          nudge="left"
          aria-label="Previous month"
          disabled={!canPrev}
          onClick={() => onMove(-1)}
        />
        <div
          aria-live="polite"
          style={{
            flex: 1,
            textAlign: "center",
            display: "flex",
            flexDirection: "column",
            gap: 2,
          }}
        >
          <h2
            className="hp-display"
            style={{
              margin: 0,
              fontSize: 18,
              fontWeight: 600,
              letterSpacing: -0.2,
            }}
          >
            {grid.name}
          </h2>
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 500 }}>
            {isCurrentMonth
              ? "Tap a day to open it"
              : grid.average === null
                ? "No finished days yet"
                : `avg ${grid.average}%`}
          </span>
        </div>
        <CircleButton
          size={40}
          variant="raised"
          icon="right"
          nudge="right"
          aria-label="Next month"
          disabled={!canNext}
          onClick={() => onMove(1)}
        />
      </div>

      <div
        aria-hidden="true"
        className="hp-cal hp-muted"
        style={{ fontSize: 14, fontWeight: 500, textAlign: "center" }}
      >
        {DAY_SHORT.map((w, i) => (
          <span key={i}>{w}</span>
        ))}
      </div>

      <CalGrid
        lead={grid.lead}
        cells={grid.cells}
        isDisabled={(cell) => cell.kind === "before" || cell.kind === "future"}
        pickedDay={pickedDay}
        today={today}
        aria-label={`${grid.name}, one square per day`}
        className="hp-cal"
        key={anim.n}
        onPointerDown={(e) => {
          dragStart.current = { x: e.clientX, y: e.clientY };
          suppressClick.current = false;
        }}
        onPointerUp={(e) => {
          if (!dragStart.current) return;
          const dx = e.clientX - dragStart.current.x;
          const dy = e.clientY - dragStart.current.y;
          dragStart.current = null;
          if (Math.abs(dx) > 50 && Math.abs(dx) > Math.abs(dy) * 1.5) {
            suppressClick.current = true;
            if (dx > 0) onMove(-1);
            else onMove(1);
          }
        }}
        onPointerCancel={() => {
          dragStart.current = null;
        }}
        onClickCapture={(e) => {
          if (suppressClick.current) {
            suppressClick.current = false;
            e.stopPropagation();
            e.preventDefault();
          }
        }}
        style={{
          touchAction: "pan-y",
          animation: anim.n
            ? `${anim.dir > 0 ? "hp-inR" : "hp-inL"} 0.38s var(--ease-slide) both`
            : undefined,
        }}
        renderCell={(cell, nav) => {
          if (cell.kind === "before" || cell.kind === "future") {
            return (
              <button
                key={cell.day}
                type="button"
                role="gridcell"
                {...nav}
                aria-disabled="true"
                aria-label={`${longDateLabel(cell.day, today)}: ${cell.kind === "before" ? "before you started" : "still to come"}`}
                className="hp-cal__day hp-cal__day--dim"
              >
                {cell.dayOfMonth}
              </button>
            );
          }
          const sel = pickedDay === cell.day;
          const isNothingDue = cell.kind === "nothing-due" || cell.shade === -1;
          return (
            <button
              key={cell.day}
              type="button"
              role="gridcell"
              {...nav}
              aria-selected={sel}
              onClick={() => onPick(cell.day)}
              className={`hp-cal__day hp-hit${cell.isToday ? " is-today" : ""}${sel ? " is-picked" : ""}${isNothingDue ? " is-empty" : ""}`}
              aria-label={`${longDateLabel(cell.day, today)}${cell.isToday ? " (today, in progress)" : ""}: ${cell.score === null ? "nothing due" : `${cell.score}%, ${cell.complete} of ${cell.due} done`}`}
              style={
                isNothingDue
                  ? undefined
                  : {
                      background: `var(--hp-cal-s${cell.shade})`,
                      color: `var(--hp-cal-t${cell.shade})`,
                    }
              }
            >
              {cell.dayOfMonth}
            </button>
          );
        }}
      />

      <div
        aria-live="polite"
        style={{
          minHeight: 44,
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 10,
          padding: "2px 2px 0",
        }}
      >
        {pickedDay ? (
          <PickLine day={pickedDay} point={pickedPoint} today={today} />
        ) : (
          <ScoreLegend />
        )}
      </div>
    </section>
  );
}

function YearHeatmap({
  weeks,
  today,
  year,
  earliestYear,
  currentYear,
  loading,
  onChangeYear,
  pickedDay,
  pickedPoint,
  onPick,
}: {
  weeks: ReturnType<typeof buildYearHeatmap>;
  today: string;
  year: number;
  earliestYear: number;
  currentYear: number;
  loading: boolean;
  onChangeYear: (year: number) => void;
  pickedDay: string | null;
  pickedPoint: ScorePoint | null;
  onPick: (day: string) => void;
}) {
  const cell = 19;
  const heatGrid = useRef<HTMLDivElement>(null);
  // Every day in time order (week by week, Monday first; null where the
  // year's data has no day). Right and left in the grid are a week later and
  // earlier, down and up a day later and earlier.
  const flat: (ScorePoint | null)[] = Array.from(
    { length: weeks.length * 7 },
    () => null,
  );
  for (const week of weeks) {
    week.days.forEach((point, r) => {
      flat[week.weekIndex * 7 + r] = point;
    });
  }
  const tabDay =
    flat.find((p) => p && p.day === pickedDay)?.day ??
    flat.findLast((p) => p !== null)?.day;
  const multiYear = earliestYear < currentYear;
  const canPrev = year > earliestYear;
  const canNext = year < currentYear;
  const heading =
    year === currentYear ? "Daily score, past year" : `Daily score, ${year}`;
  const visibleYears: number[] = [];
  if (multiYear) {
    const startY = Math.max(earliestYear, Math.min(year, currentYear - 1));
    const endY = Math.min(currentYear, startY + 1);
    for (let y = startY; y <= endY; y++) visibleYears.push(y);
  }
  return (
    <section
      aria-label={heading}
      className="hp-statcard hp-card-white hp-stats__heat"
      style={{ padding: "18px 0 16px", gap: 12 }}
    >
      <div
        style={{
          margin: "0 18px",
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 12,
          flexWrap: "wrap",
        }}
      >
        <h2
          className="hp-display"
          style={{
            margin: 0,
            fontSize: 20,
            fontWeight: 600,
            letterSpacing: -0.3,
          }}
        >
          {heading}
        </h2>
        {multiYear && (
          <div
            role="group"
            aria-label="Heatmap year"
            data-heatmap-years
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: 4,
              padding: 3,
              borderRadius: 22,
              background: "var(--hp-surface)",
            }}
          >
            <CircleButton
              size={44}
              variant="raised"
              icon="left"
              iconSize={16}
              nudge="left"
              aria-label="Previous year"
              disabled={!canPrev}
              onClick={() => onChangeYear(year - 1)}
            />
            {visibleYears.map((y, idx) => {
              const on = y === year;
              return (
                <span
                  key={y}
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    gap: 4,
                  }}
                >
                  {idx > 0 && (
                    <span
                      aria-hidden="true"
                      style={{ color: "var(--line2)", fontSize: 14 }}
                    >
                      |
                    </span>
                  )}
                  <button
                    type="button"
                    aria-pressed={on}
                    onClick={() => onChangeYear(y)}
                    className="hp-press"
                    style={{
                      height: 44,
                      padding: "0 12px",
                      border: 0,
                      borderRadius: 22,
                      background: on ? "var(--rev)" : "transparent",
                      color: on ? "var(--revi)" : "var(--ink)",
                      font: "inherit",
                      fontSize: 14,
                      fontWeight: 700,
                      cursor: "pointer",
                    }}
                  >
                    {y}
                  </button>
                </span>
              );
            })}
            <CircleButton
              size={44}
              variant="raised"
              icon="right"
              iconSize={16}
              nudge="right"
              aria-label="Next year"
              disabled={!canNext}
              onClick={() => onChangeYear(year + 1)}
            />
          </div>
        )}
      </div>
      {loading && weeks.length === 0 ? (
        <div
          role="status"
          aria-label="Loading year"
          style={{
            margin: "0 18px",
            height: 174,
            borderRadius: 16,
            background: "var(--hp-surface)",
          }}
        />
      ) : (
        <div style={{ display: "flex", gap: 6, paddingLeft: 14 }}>
          <div
            aria-hidden="true"
            className="hp-muted"
            style={{
              flex: "0 0 34px",
              display: "grid",
              gridTemplateRows: `18px repeat(7, ${cell}px)`,
              rowGap: 3,
              paddingTop: 2,
              fontSize: 14,
              fontWeight: 700,
            }}
          >
            <span />
            <span style={{ lineHeight: `${cell}px` }}>Mon</span>
            <span />
            <span style={{ lineHeight: `${cell}px` }}>Wed</span>
            <span />
            <span style={{ lineHeight: `${cell}px` }}>Fri</span>
            <span />
            <span />
          </div>
          <div
            ref={heatGrid}
            role="grid"
            aria-label="One square per day, Monday on top, newest week on the right"
            className="hp-scroll hp-heat-grid"
            onKeyDown={(event) => {
              if (event.altKey || event.ctrlKey || event.metaKey) return;
              if (!ROVING_KEYS.includes(event.key)) return;
              const from = (event.target as Element).closest<HTMLElement>(
                "[data-day]",
              );
              if (!from) return;
              const index = flat.findIndex((p) => p?.day === from.dataset.day);
              const next = nextGridIndex(index, event.key, {
                count: flat.length,
                stepX: 7,
                stepY: 1,
                isDisabled: (i) => flat[i] === null,
              });
              event.preventDefault();
              const target = flat[next];
              if (next === index || !target) return;
              if (target.day !== pickedDay) onPick(target.day);
              heatGrid.current
                ?.querySelector<HTMLElement>(`[data-day="${target.day}"]`)
                ?.focus();
            }}
            style={{
              flex: 1,
              minWidth: 0,
              overflowX: "auto",
              display: "flex",
              flexDirection: "row-reverse",
              gap: 3,
              paddingRight: 4,
              paddingTop: 2,
              paddingBottom: 2,
            }}
          >
            {weeks.map((week) => {
              const alignRight =
                week.weekIndex === weeks.length - 1 ||
                (week.weekIndex >= weeks.length - 3 && week.label.length > 4);
              return (
                <div
                  key={week.weekIndex}
                  role="row"
                  style={{
                    flex: `0 0 ${cell}px`,
                    display: "grid",
                    gridTemplateRows: `18px repeat(7, ${cell}px)`,
                    rowGap: 3,
                  }}
                >
                  <span
                    className="hp-muted"
                    style={{
                      position: "relative",
                      fontSize: 14,
                      fontWeight: 700,
                      whiteSpace: "nowrap",
                    }}
                  >
                    <span
                      style={{
                        position: "absolute",
                        top: 0,
                        ...(alignRight ? { right: 0 } : { left: 0 }),
                      }}
                    >
                      {week.label}
                    </span>
                  </span>
                  {week.days.map((point, r) => {
                    if (!point) return <span key={r} />;
                    const sel = pickedDay === point.day;
                    const score =
                      point.score === null ? null : Math.round(point.score);
                    return (
                      <button
                        key={point.day}
                        type="button"
                        role="gridcell"
                        aria-selected={sel}
                        data-day={point.day}
                        tabIndex={point.day === tabDay ? 0 : -1}
                        className="hp-heat"
                        onClick={() => onPick(point.day)}
                        aria-label={`${longDateLabel(point.day, today)}: ${score === null ? "nothing due" : `${score}%, ${point.complete} of ${point.due} done`}`}
                        style={{
                          width: cell,
                          height: cell,
                          background:
                            score === null
                              ? "transparent"
                              : `var(--hp-cal-s${shadeLevel(score)})`,
                          boxShadow:
                            [
                              score === null
                                ? "inset 0 0 0 1.5px var(--line2)"
                                : "",
                              sel
                                ? "0 0 0 2px var(--panel), 0 0 0 4px var(--ink)"
                                : "",
                            ]
                              .filter(Boolean)
                              .join(", ") || "none",
                        }}
                      />
                    );
                  })}
                </div>
              );
            })}
          </div>
        </div>
      )}
      <div
        aria-live="polite"
        style={{
          margin: "0 18px",
          minHeight: 44,
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 10,
        }}
      >
        {pickedDay ? (
          <PickLine day={pickedDay} point={pickedPoint} today={today} />
        ) : (
          <ScoreLegend />
        )}
      </div>
      {!pickedDay && (
        <p className="hp-ahint" style={{ margin: "-6px 18px 0" }}>
          Click a day for details.
        </p>
      )}
    </section>
  );
}

function TrendChart({
  series,
  today,
  range,
  rangeN,
  avg7Now,
  hover,
}: {
  series: ReturnType<typeof buildTrendSeries>;
  today: string;
  range: StatsRange;
  rangeN: number;
  avg7Now: number | null;
  hover: boolean;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [W, setW] = useState(322);
  const [h, setH] = useState(-1);
  const [table, setTable] = useState(false);

  useEffect(() => {
    const el = box.current;
    if (!el) return;
    const ro = new ResizeObserver(([entry]) => {
      if (entry) setW(Math.max(260, Math.round(entry.contentRect.width)));
    });
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const geom = useMemo(
    () => buildChartGeometry(series, W, range),
    [series, W, range],
  );
  const hasData = useMemo(
    () => series.some((row) => row.score !== null),
    [series],
  );
  const activeIdx = h >= 0 && h < series.length ? h : -1;
  const hx = activeIdx >= 0 ? series[activeIdx] : null;
  const title = `Daily score, last ${range} days`;

  if (!hasData) {
    return (
      <section
        aria-label={title}
        className="hp-statcard hp-card-white hp-stats__chart"
        style={{ padding: "18px 16px 18px", gap: 10 }}
      >
        <h2
          className="hp-display"
          style={{
            margin: "0 2px",
            fontSize: 20,
            fontWeight: 600,
            letterSpacing: -0.3,
          }}
        >
          {title}
        </h2>
        <p
          className="hp-muted"
          style={{
            margin: "6px 2px 2px",
            fontSize: 15,
            fontWeight: 500,
            lineHeight: 1.45,
          }}
        >
          Trends appear after your first full day
        </p>
      </section>
    );
  }

  const shownTicks =
    W < 420 && range === 7
      ? geom.ticks.filter(
          (_, q) => q === 0 || q === geom.ticks.length - 1 || q % 2 === 0,
        )
      : geom.ticks;

  const read = (e: React.PointerEvent<HTMLDivElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    if (rect.width <= 0 || series.length === 0) return;
    const ratio = Math.max(
      0,
      Math.min(1, (e.clientX - rect.left) / rect.width),
    );
    const j = Math.round(ratio * (series.length - 1));
    if (j !== h) setH(j);
  };

  const tipLeft =
    activeIdx >= 0 ? Math.max(92, Math.min(W - 92, geom.xAt(activeIdx))) : 0;

  return (
    <section
      aria-label={title}
      className="hp-statcard hp-card-white hp-stats__chart"
      style={{ padding: "18px 16px 14px", gap: 10 }}
    >
      <h2
        className="hp-display"
        style={{
          margin: "0 2px",
          fontSize: 20,
          fontWeight: 600,
          letterSpacing: -0.3,
        }}
      >
        {title}
      </h2>
      <div ref={box} style={{ position: "relative" }}>
        <svg
          role="img"
          aria-label={`Line chart of the daily score and its 7-day average over the last ${range} days.${avg7Now !== null ? ` 7-day average now ${avg7Now}%.` : ""}`}
          width={W}
          height={196}
          viewBox={`0 0 ${W} 196`}
          style={{ display: "block", overflow: "visible" }}
        >
          {[0, 25, 50, 75, 100].map((v) => (
            <g key={v}>
              <line
                x1={46}
                x2={W - 4}
                y1={geom.yAt(v)}
                y2={geom.yAt(v)}
                stroke="var(--line)"
              />
              <text
                x={0}
                y={geom.yAt(v) + 4}
                fontSize={14}
                fontWeight={600}
                fill="var(--mute)"
              >
                {v}%
              </text>
            </g>
          ))}
          {shownTicks.map((tick) => (
            <text
              key={tick.index}
              x={tick.x}
              y={190}
              textAnchor={tick.anchor}
              fontSize={14}
              fontWeight={600}
              fill="var(--mute)"
            >
              {tick.label}
            </text>
          ))}
          <g key={rangeN}>
            {geom.areaPath && (
              <path
                d={geom.areaPath}
                fill="var(--acc)"
                fillOpacity={0.14}
                style={{ animation: "hp-fade 1s ease 0.3s both" }}
              />
            )}
            {geom.dailyPaths.map((d, q) => (
              <path
                key={q}
                d={d}
                pathLength={1}
                strokeDasharray={1}
                fill="none"
                stroke="var(--mute)"
                strokeWidth={1.6}
                strokeLinejoin="round"
                strokeLinecap="round"
                style={{ animation: "hp-draw 1s var(--hp-ease-out) both" }}
              />
            ))}
            {geom.loneDots.map(([a, b], q) => (
              <circle
                key={q}
                data-lone-dot
                cx={a}
                cy={b}
                r={3}
                fill="var(--mute)"
              />
            ))}
            {geom.avgPath && (
              <path
                d={geom.avgPath}
                pathLength={1}
                strokeDasharray={1}
                fill="none"
                stroke="var(--acc)"
                strokeWidth={3.2}
                strokeLinejoin="round"
                strokeLinecap="round"
                style={{ animation: "hp-draw 1s var(--hp-ease-out) both" }}
              />
            )}
            {geom.avgDot && (
              <circle
                data-avg-dot
                cx={geom.avgDot[0]}
                cy={geom.avgDot[1]}
                r={4}
                fill="var(--acc)"
              />
            )}
          </g>
          {hx && activeIdx >= 0 && (
            <g>
              <line
                x1={geom.xAt(activeIdx)}
                x2={geom.xAt(activeIdx)}
                y1={10}
                y2={160}
                stroke="var(--ink)"
                strokeWidth={1.5}
                strokeDasharray="3 3"
              />
              {hx.score !== null && (
                <circle
                  cx={geom.xAt(activeIdx)}
                  cy={geom.yAt(hx.score)}
                  r={4.5}
                  fill="var(--panel)"
                  stroke="var(--mute)"
                  strokeWidth={2}
                />
              )}
              {hx.avg7 !== null && (
                <circle
                  cx={geom.xAt(activeIdx)}
                  cy={geom.yAt(hx.avg7)}
                  r={5.5}
                  fill="var(--panel)"
                  stroke="var(--acc)"
                  strokeWidth={3}
                />
              )}
            </g>
          )}
        </svg>
        {hover && hx && (
          <div className="hp-tip" style={{ left: tipLeft }}>
            <b>{longDateLabel(hx.day, today)}</b>
            <span>
              Daily score {hx.score === null ? "nothing due" : `${hx.score}%`}
            </span>
            <span style={{ color: "var(--accent-toast-action)" }}>
              7-day average {hx.avg7 === null ? "–" : `${hx.avg7}%`}
            </span>
          </div>
        )}
        <div
          aria-hidden="true"
          data-chart-overlay
          onPointerDown={read}
          onPointerMove={read}
          onPointerLeave={() => setH(-1)}
          style={{
            position: "absolute",
            left: 46,
            right: 4,
            top: 0,
            height: 170,
            cursor: "crosshair",
            touchAction: "pan-y",
          }}
        />
      </div>

      <div
        aria-live="polite"
        style={{
          minHeight: 44,
          display: "flex",
          alignItems: "center",
          flexWrap: "wrap",
          gap: "6px 16px",
          fontSize: 14,
          fontWeight: 700,
        }}
      >
        {hx && !hover ? (
          <>
            <span>{longDateLabel(hx.day, today)}</span>
            <span
              className="hp-muted"
              style={{ display: "flex", alignItems: "center", gap: 6 }}
            >
              <span
                style={{
                  width: 14,
                  height: 2,
                  borderRadius: 1,
                  background: "var(--mute)",
                }}
              />
              Daily {hx.score === null ? "nothing due" : `${hx.score}%`}
            </span>
            <span style={{ display: "flex", alignItems: "center", gap: 6 }}>
              <span
                style={{
                  width: 14,
                  height: 3.5,
                  borderRadius: 2,
                  background: "var(--acc)",
                }}
              />
              7-day avg {hx.avg7 === null ? "–" : `${hx.avg7}%`}
            </span>
          </>
        ) : (
          <>
            <span style={{ display: "flex", alignItems: "center", gap: 8 }}>
              <span
                style={{
                  width: 18,
                  height: 3.5,
                  borderRadius: 2,
                  background: "var(--acc)",
                }}
              />
              7-day average
            </span>
            <span
              className="hp-muted"
              style={{ display: "flex", alignItems: "center", gap: 8 }}
            >
              <span
                style={{
                  width: 18,
                  height: 2,
                  borderRadius: 1,
                  background: "var(--mute)",
                }}
              />
              Daily score
            </span>
          </>
        )}
      </div>

      {!hx && (
        <p className="hp-ahint" style={{ margin: "-6px 2px 0" }}>
          {hover
            ? "Hover the chart to read a day."
            : "Touch the chart to read a day."}
        </p>
      )}

      <>
        <button
          type="button"
          aria-expanded={table}
          onClick={() => setTable((t) => !t)}
          className="hp-abtn hp-abtn--ghost"
          style={{
            alignSelf: "flex-start",
            height: 44,
            padding: "0 6px",
            fontSize: 14,
          }}
        >
          {table ? "Hide table" : "Show as table"}
          <Icon
            name="down"
            size={16}
            width={2.4}
            style={{
              transform: table ? "rotate(180deg)" : "none",
              transition: "transform 0.3s ease",
            }}
          />
        </button>
        {table && (
          <div
            className="hp-scroll"
            role="region"
            aria-label={`Daily scores for the last ${range} days, as a table`}
            tabIndex={0}
            style={{
              maxHeight: 260,
              overflowY: "auto",
              borderRadius: 16,
              boxShadow: "inset 0 0 0 1px var(--hp-line)",
            }}
          >
            <table className="hp-table">
              <thead>
                <tr>
                  <th scope="col">Day</th>
                  <th scope="col">Daily score</th>
                  <th scope="col">7-day average</th>
                </tr>
              </thead>
              <tbody>
                {[...series].reverse().map((row) => (
                  <tr key={row.day}>
                    <td>{longDateLabel(row.day, today)}</td>
                    <td>
                      {row.score === null ? "Nothing due" : `${row.score}%`}
                    </td>
                    <td>{row.avg7 === null ? "–" : `${row.avg7}%`}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </>
    </section>
  );
}

function ByHabit({
  habits,
  statsById,
  range,
  rangeN,
  onPrefetch,
}: {
  habits: readonly Habit[];
  statsById: ReadonlyMap<string, HabitStats>;
  range: StatsRange;
  rangeN: number;
  onPrefetch: (id: string) => void;
}) {
  const rateKey = RATE_KEY[range];
  return (
    <section
      aria-label={`Completion by habit, last ${range} days`}
      className="hp-statcard hp-card-white hp-byhabit hp-stats__habits"
    >
      <h2
        className="hp-display"
        style={{
          margin: "0 10px",
          fontSize: 20,
          fontWeight: 600,
          letterSpacing: -0.3,
        }}
      >
        Completion by habit, last {range} days
      </h2>
      <p
        className="hp-muted"
        style={{
          margin: "2px 10px 8px",
          fontSize: 14,
          fontWeight: 500,
          lineHeight: 1.4,
        }}
      >
        Share of due days completed (30-day average for percentage habits), with
        streaks.
      </p>
      {habits.length === 0 ? (
        <div
          style={{
            margin: "6px 10px 10px",
            display: "flex",
            flexDirection: "column",
            alignItems: "flex-start",
            gap: 10,
          }}
        >
          <p
            className="hp-muted"
            style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
          >
            All habits are archived.
          </p>
          <Link
            href="/habits"
            transitionTypes={["tab"]}
            className="hp-abtn hp-abtn--out hp-press"
            style={{ height: 44, fontSize: 14 }}
          >
            Manage habits
          </Link>
        </div>
      ) : (
        habits.map((habit) => {
          const stat = statsById.get(habit.id);
          const isPercent = habit.kind === "percent";
          const rawValue = isPercent
            ? (stat?.average_30 ?? null)
            : (stat?.[rateKey] ?? null);
          const pct = rawValue === null ? null : Math.round(rawValue);
          const streak = stat?.current_streak ?? 0;
          const best = stat?.best_streak ?? 0;
          const palette = paletteEntry(habit.color, "blue");
          const streakLabel = `${streak ? `${streak}-day streak` : "No streak running"} · best ${best}`;
          const rowSub = isPercent
            ? pct === null
              ? `Not due in 30 days · ${streakLabel}`
              : `30-day average: ${pct}% · ${streakLabel}`
            : streakLabel;
          return (
            <Link
              key={habit.id}
              href={`/habits/${habit.id}?from=stats`}
              transitionTypes={["nav-forward"]}
              className="hp-hrow hp-tinted hp-press"
              style={
                {
                  "--hcl": palette.light,
                  "--hcd": palette.dark,
                } as React.CSSProperties
              }
              onMouseEnter={() => onPrefetch(habit.id)}
              onFocus={() => onPrefetch(habit.id)}
              aria-label={`${habit.name}, ${pct === null ? "not due" : isPercent ? `30-day average ${pct}%` : `${pct}% of due days`}, ${streak ? `${streak}-day streak` : "no streak running"}, best ${best}. Open habit.`}
            >
              <span
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 10,
                  width: "100%",
                }}
              >
                <span
                  style={{
                    flex: "0 0 10px",
                    width: 10,
                    height: 10,
                    borderRadius: 5,
                    background: "var(--c)",
                  }}
                />
                <span
                  style={{
                    flex: 1,
                    minWidth: 0,
                    fontSize: 16,
                    fontWeight: 600,
                    overflow: "hidden",
                    textOverflow: "ellipsis",
                    whiteSpace: "nowrap",
                  }}
                >
                  {habit.name}
                </span>
                <span
                  className={pct === null ? "hp-muted" : "hp-display"}
                  style={{
                    fontSize: pct === null ? 14 : 18,
                    fontWeight: 600,
                    fontVariantNumeric: "tabular-nums",
                    flex: "0 0 auto",
                  }}
                >
                  {pct === null
                    ? "Not due"
                    : isPercent
                      ? `Avg ${pct}%`
                      : `${pct}%`}
                </span>
              </span>
              <span className="hp-hrow__track">
                <span
                  key={rangeN}
                  className="hp-hrow__fill"
                  style={{ width: `${pct ?? 0}%` }}
                />
              </span>
              <span
                className="hp-muted"
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 6,
                  fontSize: 14,
                  fontWeight: 500,
                }}
              >
                <Icon
                  name="streak"
                  size={13}
                  width={0}
                  style={{
                    fill: streak ? "var(--acc)" : "var(--mute)",
                    flex: "0 0 auto",
                  }}
                />
                {rowSub}
              </span>
            </Link>
          );
        })
      )}
    </section>
  );
}

export function MoodJournalCard({
  stats,
  range,
  loading = false,
  error = null,
  onRetry,
}: {
  stats: MoodStats | null;
  range: StatsRange;
  loading?: boolean;
  error?: unknown;
  onRetry?: () => void;
}) {
  const [asTable, setAsTable] = useState(false);
  const buckets = stats?.by_mood ?? [];
  const maxEntries = Math.max(1, ...buckets.map((b) => b.entry_count));

  return (
    <section
      aria-label="Mood and journal"
      className="hp-statcard hp-card-white hp-stats__mood"
      style={{ padding: "18px 18px 18px", gap: 14 }}
    >
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 10,
          flexWrap: "wrap",
        }}
      >
        <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
          <h2
            className="hp-display"
            style={{
              margin: 0,
              fontSize: 20,
              fontWeight: 600,
              letterSpacing: -0.3,
            }}
          >
            Mood &amp; Journal
          </h2>
          <p
            className="hp-muted"
            style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
          >
            Last {range} days · completed days use your latest mood
          </p>
        </div>

        {stats && stats.total_entries > 0 && (
          <button
            type="button"
            aria-pressed={asTable}
            onClick={() => setAsTable((v) => !v)}
            className="hp-abtn hp-abtn--surface hp-press"
            style={{ height: 44, padding: "0 14px", fontSize: 14 }}
          >
            {asTable ? "Show as chart" : "Show as table"}
          </button>
        )}
      </div>

      {loading && !stats ? (
        <div
          aria-hidden="true"
          style={{
            height: 120,
            borderRadius: 18,
            background: "var(--hp-surface)",
          }}
        />
      ) : error && !stats ? (
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <p role="alert" className="hp-err">
            {error instanceof Error
              ? error.message
              : "Could not load mood stats."}
          </p>
          {onRetry && (
            <button
              type="button"
              onClick={onRetry}
              className="hp-abtn hp-abtn--out hp-press"
              style={{ height: 44 }}
            >
              Try again
            </button>
          )}
        </div>
      ) : !stats || stats.total_entries === 0 ? (
        <div
          style={{
            display: "flex",
            flexDirection: "column",
            alignItems: "flex-start",
            gap: 10,
          }}
        >
          <p
            className="hp-muted"
            style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
          >
            No moods logged in the last {range} days yet.
          </p>
          <Link
            href="/journal"
            className="hp-abtn hp-abtn--out hp-press"
            style={{ height: 44, fontSize: 14 }}
          >
            Open Journal
          </Link>
        </div>
      ) : asTable ? (
        <div style={{ overflowX: "auto" }}>
          <table
            className="hp-table"
            style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}
          >
            <thead>
              <tr>
                <th style={{ textAlign: "left", padding: "8px 6px" }}>Mood</th>
                <th style={{ textAlign: "right", padding: "8px 6px" }}>
                  Entries
                </th>
                <th style={{ textAlign: "right", padding: "8px 6px" }}>
                  Completed days
                </th>
                <th style={{ textAlign: "right", padding: "8px 6px" }}>
                  Avg habit score
                </th>
              </tr>
            </thead>
            <tbody>
              {buckets.map((bucket) => {
                const meta = moodMeta(bucket.mood);
                return (
                  <tr
                    key={bucket.mood}
                    style={{ borderTop: "1px solid var(--hp-line)" }}
                  >
                    <td style={{ padding: "10px 6px", fontWeight: 700 }}>
                      {meta?.label ?? bucket.mood}
                    </td>
                    <td style={{ textAlign: "right", padding: "10px 6px" }}>
                      {bucket.entry_count}
                    </td>
                    <td style={{ textAlign: "right", padding: "10px 6px" }}>
                      {bucket.days_count}
                    </td>
                    <td style={{ textAlign: "right", padding: "10px 6px" }}>
                      {bucket.average_score !== null
                        ? `${Math.round(bucket.average_score)}%`
                        : "–"}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="hp-mood__rows">
          {buckets.map((bucket) => {
            const meta = moodMeta(bucket.mood);
            if (!meta) return null;
            const pct = Math.round((bucket.entry_count / maxEntries) * 100);
            return (
              <div key={bucket.mood} className="hp-mood__row">
                <div className="hp-mood__row-head">
                  <span
                    style={{ display: "flex", alignItems: "center", gap: 8 }}
                  >
                    <span
                      className="hp-mood"
                      style={{ "--m": meta.color } as React.CSSProperties}
                    >
                      {meta.label}
                    </span>
                    <span style={{ fontSize: 14, fontWeight: 700 }}>
                      {bucket.entry_count}{" "}
                      {bucket.entry_count === 1 ? "entry" : "entries"}
                    </span>
                  </span>
                  <span
                    className="hp-muted"
                    style={{ fontSize: 14, fontWeight: 600 }}
                  >
                    {bucket.average_score !== null
                      ? `${Math.round(bucket.average_score)}% avg score (${bucket.days_count} ${bucket.days_count === 1 ? "day" : "days"})`
                      : "No completed days"}
                  </span>
                </div>
                <div className="hp-mood__track">
                  <div
                    className="hp-mood__fill"
                    style={
                      {
                        width: `${bucket.entry_count > 0 ? Math.max(6, pct) : 0}%`,
                        "--m": meta.color,
                      } as React.CSSProperties
                    }
                  />
                </div>
              </div>
            );
          })}
        </div>
      )}
    </section>
  );
}
