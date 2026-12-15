"use client";

import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useId, useMemo, useRef, useState } from "react";
import { CircleButton } from "@/components/hp";
import { CalGrid } from "@/components/hp/cal-grid";
import { HabitEditorSheet } from "@/components/habits/editors";
import { JournalComposerSheet } from "@/components/journal/journal-composer";
import { HpCountUp } from "@/components/stats/count-up";
import type { Entry, Habit, HabitStats, JournalEntry } from "@/lib/api";
import { motionReduced } from "@/lib/appearance";
import { useBrowserOnly } from "@/lib/browser";
import { currentWeekdays } from "@/lib/habits";
import {
  clockToMins,
  DAY_SHORT,
  daysText,
  JOURNAL_MOOD_COLORS,
  logLabel,
  maskToDays,
  paletteEntry,
  timeText,
  WEIGHT_LABEL,
} from "@/lib/hp-days";
import { notifyDone, notifyProblem } from "@/lib/hp-toast";
import { HpIcon as Icon } from "@/lib/icons";
import { entrySnippet, formatEntryTime, moodMeta } from "@/lib/journal-view";
import {
  useArchiveHabit,
  useCategories,
  useHabitEntries,
  useHabits,
  useHabitStats,
  useJournalEntries,
  useLogEntry,
} from "@/lib/queries";
import { habitCategoryIds, inDayOrder } from "@/lib/routine";
import {
  buildHabitMonthGrid,
  earliestHabitDay,
  habitDayStatusText,
  type HabitMonthCell,
  habitWindowAverage,
  longDateLabel,
  monthsBetween,
  shiftMonth,
  splitDay,
  splitTrailingStop,
  throughDate,
} from "@/lib/stats-view";
import { habitIcon } from "@/lib/today-view";
import { useToday } from "@/lib/use-today";

/**
 * A habit's own page (/habits/<id>), composed from the Habits Pen design's
 * parts (no separate canvas in the handoff). One tree across every screen size:
 *   phone (<1024): back + Edit bar, title with orange stop, 2x2 tiles, month
 *     calendar (swipeable, Stats shades, tap for details + Open day),
 *     completion bars (7/30/90), notes. A picked day that was logged has
 *     "Add note" / "Edit note"; tapping a note picks its day here.
 *   desktop (1024..1799): 4 tiles across, calendar left | completion + notes right.
 *   ultra-wide (>=1800): 4 tiles across, calendar | completion | notes.
 */
const UUID_RE =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function HabitDetailScreen() {
  useBrowserOnly();
  const { id } = useParams<{ id: string }>();
  const searchParams = useSearchParams();
  const router = useRouter();
  const today = useToday();

  const from = searchParams.get("from");
  const fromStats = from === "stats";
  const fromToday = from === "today";
  const fromJournal = from === "journal";
  const backHref = fromStats
    ? "/stats"
    : fromToday
      ? "/"
      : fromJournal
        ? "/journal"
        : "/habits";
  const backLabel = fromStats
    ? "Back to stats"
    : fromToday
      ? "Back to today"
      : fromJournal
        ? "Back to journal"
        : "Back to tiles";
  const backText = fromStats
    ? "Stats"
    : fromToday
      ? "Today"
      : fromJournal
        ? "Journal"
        : "Tiles";

  const habitsQuery = useHabits();
  const categoriesQuery = useCategories();
  const statsQuery = useHabitStats(today);
  const archiveHabit = useArchiveHabit();
  const logEntry = useLogEntry();

  const [editing, setEditing] = useState(false);
  const [writingJournal, setWritingJournal] = useState(false);
  // Leave at once on delete so "This habit was deleted." never flashes while
  // the habit list refetches in the background.
  const [deleted, setDeleted] = useState(false);
  const validId = UUID_RE.test(id);
  const habit = useMemo(
    () => habitsQuery.data?.find((candidate) => candidate.id === id) ?? null,
    [habitsQuery.data, id],
  );
  const entriesQuery = useHabitEntries(
    id,
    !deleted && (validId || habit !== null),
  );
  const journalQuery = useJournalEntries(
    { habit_id: id, limit: 50 },
    !deleted && (validId || habit !== null),
  );

  const todayParts = useMemo(() => splitDay(today), [today]);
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
  const [pickedDay, setPickedDay] = useState<string | null>(null);
  const calendarId = `hp-habit-cal-${useId().replace(/:/g, "")}`;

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
  }

  useEffect(() => {
    document.title = habit
      ? `${habit.name} · Habits Pen`
      : "Habit · Habits Pen";
    return () => {
      document.title = "Habit · Habits Pen";
    };
  }, [habit]);
  const habitStats = useMemo(
    () => statsQuery.data?.find((item) => item.habit_id === id),
    [statsQuery.data, id],
  );
  const entries = useMemo(() => entriesQuery.data ?? [], [entriesQuery.data]);
  const entriesByDay = useMemo(
    () => new Map<string, Entry>(entries.map((entry) => [entry.day, entry])),
    [entries],
  );
  const notes = useMemo(
    () => entries.filter((entry) => entry.note.trim().length > 0),
    [entries],
  );

  const earliestDay = useMemo(
    () => (habit ? earliestHabitDay(habit, entries, today) : today),
    [habit, entries, today],
  );
  const earliestParts = useMemo(() => splitDay(earliestDay), [earliestDay]);
  const shownMonth = useMemo(() => {
    const active = followingCurrentMonth
      ? { year: todayParts.year, month: todayParts.month }
      : viewedMonth;
    if (
      monthsBetween(
        earliestParts.year,
        earliestParts.month,
        active.year,
        active.month,
      ) < 0
    ) {
      return { year: earliestParts.year, month: earliestParts.month };
    }
    if (
      monthsBetween(
        active.year,
        active.month,
        todayParts.year,
        todayParts.month,
      ) < 0
    ) {
      return { year: todayParts.year, month: todayParts.month };
    }
    return active;
  }, [
    earliestParts.year,
    earliestParts.month,
    followingCurrentMonth,
    todayParts.year,
    todayParts.month,
    viewedMonth,
  ]);
  const canPrevMonth =
    monthsBetween(
      earliestParts.year,
      earliestParts.month,
      shownMonth.year,
      shownMonth.month,
    ) > 0;
  const canNextMonth =
    monthsBetween(
      shownMonth.year,
      shownMonth.month,
      todayParts.year,
      todayParts.month,
    ) > 0;
  const monthGrid = useMemo(
    () =>
      habit
        ? buildHabitMonthGrid(
            habit,
            entriesByDay,
            shownMonth.year,
            shownMonth.month,
            today,
            earliestDay,
          )
        : null,
    [
      habit,
      entriesByDay,
      shownMonth.year,
      shownMonth.month,
      today,
      earliestDay,
    ],
  );

  const backLink = (
    <Link
      href={backHref}
      transitionTypes={["nav-back"]}
      aria-label={backLabel}
      className="hp-surf hp-press-btn"
      style={{ height: 44, padding: "0 16px 0 12px", fontSize: 15 }}
    >
      <Icon name="left" size={18} width={2.2} />
      {backText}
    </Link>
  );

  if (!habitsQuery.data || !categoriesQuery.data || deleted) {
    const loadError = !deleted
      ? (habitsQuery.error ?? categoriesQuery.error)
      : null;
    if (loadError) {
      const message =
        loadError instanceof Error
          ? loadError.message
          : "Something went wrong.";
      return (
        <div className="hp-apage hp-hdetail">
          <div className="hp-hdetail__bar">{backLink}</div>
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
                void habitsQuery.refetch();
                void categoriesQuery.refetch();
              }}
            >
              Try again
            </button>
          </div>
        </div>
      );
    }
    return (
      <div className="hp-apage hp-hdetail" role="status" aria-label="Loading">
        <div
          style={{
            height: 44,
            width: 110,
            borderRadius: 22,
            background: "var(--hp-surface)",
          }}
        />
        <div
          style={{
            height: 56,
            width: 260,
            borderRadius: 18,
            background: "var(--hp-surface)",
          }}
        />
        <div className="hp-tiles">
          {[0, 1, 2, 3].map((k) => (
            <div
              key={k}
              style={{
                minHeight: 132,
                borderRadius: 26,
                background: "var(--hp-surface)",
              }}
            />
          ))}
        </div>
        <div
          style={{
            height: 320,
            borderRadius: 28,
            background: "var(--hp-surface)",
          }}
        />
      </div>
    );
  }

  if (!habit || !monthGrid) {
    return (
      <div className="hp-apage hp-hdetail">
        <div className="hp-hdetail__bar">{backLink}</div>
        <div
          className="hp-statcard hp-card-white"
          style={{
            padding: "32px 24px",
            gap: 12,
            alignItems: "center",
            textAlign: "center",
          }}
        >
          <h1 className="hp-h2" style={{ fontSize: 22 }}>
            {validId ? "This habit was deleted." : "Habit not found."}
          </h1>
          <Link
            href="/habits"
            transitionTypes={["nav-back"]}
            className="hp-abtn hp-abtn--fill hp-press"
          >
            All habits
          </Link>
        </div>
      </div>
    );
  }

  const col = paletteEntry(habit.color, "blue");
  const { text: titleText, stop: titleStop } = splitTrailingStop(habit.name);
  const categories = inDayOrder(categoriesQuery.data);
  const routineIds = habitCategoryIds(habit);
  const routines = categories.filter((c) => routineIds.includes(c.id));
  const days = maskToDays(currentWeekdays(habit));
  const remMins = clockToMins(habit.reminder_time);
  const weight = habit.weight === 1 || habit.weight === 3 ? habit.weight : 2;
  const metaParts = [
    daysText(days),
    logLabel(habit.kind),
    `${WEIGHT_LABEL[weight]} importance`,
    remMins !== null ? `Reminder ${timeText(remMins)}` : null,
    `Since ${throughDate(habit.start_date)}`,
  ].filter(Boolean);

  const pickedCell = pickedDay
    ? (monthGrid.cells.find(
        (c) =>
          c.day === pickedDay && c.status !== "before" && c.status !== "future",
      ) ?? null)
    : null;
  const effectivePickedDay = pickedCell ? pickedCell.day : null;

  const moveMonth = (delta: -1 | 1) => {
    if (delta < 0 && !canPrevMonth) return;
    if (delta > 0 && !canNextMonth) return;
    const next = shiftMonth(shownMonth.year, shownMonth.month, delta);
    setViewedMonth(next);
    setFollowingCurrentMonth(
      next.year === todayParts.year && next.month === todayParts.month,
    );
    setMonthAnim((a) => ({ n: a.n + 1, dir: delta }));
    setPickedDay(null);
  };

  const restoreHabit = () => {
    const name = habit.name;
    archiveHabit
      .mutateAsync({ id: habit.id, archived_on: null })
      .then(() => notifyDone(`${name} restored`))
      .catch(() => {
        /* useArchiveHabit already said it failed */
      });
  };

  /** Picks [day] on this page's calendar (its month) and brings it into view. */
  const showDay = (day: string) => {
    const parts = splitDay(day);
    const target = { year: parts.year, month: parts.month };
    setViewedMonth(target);
    setFollowingCurrentMonth(
      target.year === todayParts.year && target.month === todayParts.month,
    );
    setPickedDay(day);
    document.getElementById(calendarId)?.scrollIntoView?.({
      behavior: motionReduced() ? "auto" : "smooth",
      block: "start",
    });
  };

  /** Saves [note] on [day]'s entry, keeping its value ("" removes the note). */
  const saveNote = async (day: string, note: string): Promise<boolean> => {
    const entry = entriesByDay.get(day);
    if (!entry) return false;
    try {
      await logEntry.mutateAsync({
        day,
        habitId: habit.id,
        value: entry.value,
        note: note.trim(),
      });
      notifyDone(note.trim() ? "Note saved" : "Note removed");
      return true;
    } catch (error) {
      notifyProblem(
        "The note was not saved",
        error instanceof Error ? error.message : undefined,
      );
      return false;
    }
  };

  const isPercent = habit.kind === "percent";
  const currentStreak = habitStats?.current_streak ?? 0;
  const bestStreak = habitStats?.best_streak ?? 0;
  const metric30Raw = isPercent
    ? (habitStats?.average_30 ?? null)
    : (habitStats?.rate_30 ?? null);
  const metric30 = metric30Raw !== null ? Math.round(metric30Raw) : null;
  const totalDone = habitStats?.total_done ?? 0;

  return (
    <div className="hp-apage hp-hdetail">
      <div className="hp-hdetail__bar">
        {backLink}
        <button
          type="button"
          onClick={() => setEditing(true)}
          className="hp-abtn hp-abtn--fill hp-press"
          style={{ height: 44, padding: "0 18px", fontSize: 15 }}
        >
          <Icon name="pencil" size={17} width={2.2} />
          Edit
        </button>
      </div>

      <header className="hp-hdetail__head">
        <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
          <span
            className="hp-tinted"
            style={
              {
                "--hcl": col.light,
                "--hcd": col.dark,
                flex: "0 0 56px",
                width: 56,
                height: 56,
                borderRadius: 18,
                background: "color-mix(in srgb, var(--c) 14%, transparent)",
                display: "grid",
                placeItems: "center",
              } as React.CSSProperties
            }
          >
            <Icon name={habitIcon(habit)} size={26} active color="var(--c)" />
          </span>
          <h1
            className="hp-h1"
            style={{
              fontSize: "var(--hp-title)",
              minWidth: 0,
              overflowWrap: "anywhere",
            }}
          >
            {titleText}
            <span className="hp-dot">{titleStop}</span>
          </h1>
        </div>
        {habit.description && (
          <p
            className="hp-muted"
            style={{
              margin: 0,
              fontSize: 16,
              fontWeight: 500,
              lineHeight: 1.45,
            }}
          >
            {habit.description}
          </p>
        )}
        <p
          className="hp-muted"
          style={{ margin: 0, fontSize: 15, fontWeight: 600, lineHeight: 1.4 }}
        >
          {metaParts.join(" · ")}
        </p>
        {routines.length > 0 && (
          <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
            {routines.map((r) => {
              const rc = paletteEntry(r.color, "gray");
              return (
                <span key={r.id} className="hp-hdetail__rchip">
                  <span
                    className="hp-tinted"
                    style={
                      {
                        "--hcl": rc.light,
                        "--hcd": rc.dark,
                        width: 7,
                        height: 7,
                        borderRadius: 4,
                        background: "var(--c)",
                      } as React.CSSProperties
                    }
                  />
                  {r.name}
                </span>
              );
            })}
          </div>
        )}
      </header>

      {habit.archived_on && (
        <div
          className="hp-anote"
          style={{
            alignItems: "center",
            background: "var(--card)",
            boxShadow: "var(--hair)",
            color: "var(--ink)",
          }}
        >
          <Icon
            name="archive"
            size={20}
            color="var(--mute)"
            style={{ flex: "0 0 auto" }}
          />
          <span style={{ flex: 1, fontSize: 15, fontWeight: 500 }}>
            Archived on {throughDate(habit.archived_on)}. Its history still
            counts.
          </span>
          <button
            type="button"
            onClick={restoreHabit}
            className="hp-abtn hp-abtn--out hp-press"
            style={{ height: 44, flex: "0 0 auto" }}
          >
            Restore
          </button>
        </div>
      )}

      {entriesQuery.error && (
        <div
          role="alert"
          className="hp-statcard hp-card-white"
          style={{ padding: "16px 18px", gap: 10, alignItems: "flex-start" }}
        >
          <p className="hp-err">
            {entriesQuery.error instanceof Error
              ? entriesQuery.error.message
              : "Could not load this habit's history."}
          </p>
          <button
            type="button"
            className="hp-abtn hp-abtn--out hp-press"
            style={{ height: 44 }}
            onClick={() => void entriesQuery.refetch()}
          >
            Try again
          </button>
        </div>
      )}

      <div className="hp-tiles">
        <div
          role="group"
          aria-label={`Current streak: ${currentStreak > 0 ? `${currentStreak} ${currentStreak === 1 ? "day" : "days"}` : "none"}`}
          className="hp-tile-stat is-dark"
          style={{ animationDelay: "0s" }}
        >
          <span className="hp-tile-stat__label">Current streak</span>
          <span className="hp-display hp-tile-stat__num">
            {currentStreak > 0 ? <HpCountUp value={currentStreak} /> : "–"}
            {currentStreak > 0 && (
              <span
                style={{
                  fontSize: 16,
                  letterSpacing: 0,
                  marginLeft: 2,
                  color: "var(--acc)",
                }}
              >
                {currentStreak === 1 ? " day" : " days"}
              </span>
            )}
          </span>
          <span className="hp-tile-stat__sub">
            <Icon
              name="streak"
              size={14}
              width={0}
              style={{
                fill: currentStreak > 0 ? "var(--acc)" : "var(--mute)",
                flex: "0 0 auto",
              }}
            />
            {currentStreak > 0 ? "Running now" : "No streak running"}
          </span>
        </div>

        <div
          role="group"
          aria-label={`Best streak: ${bestStreak > 0 ? `${bestStreak} ${bestStreak === 1 ? "day" : "days"}` : "none"}`}
          className="hp-tile-stat"
          style={{ animationDelay: "0.06s" }}
        >
          <span className="hp-tile-stat__label">Best streak</span>
          <span className="hp-display hp-tile-stat__num">
            {bestStreak > 0 ? <HpCountUp value={bestStreak} /> : "–"}
            {bestStreak > 0 && (
              <span
                style={{
                  fontSize: 16,
                  letterSpacing: 0,
                  marginLeft: 2,
                  color: "var(--acct)",
                }}
              >
                {bestStreak === 1 ? " day" : " days"}
              </span>
            )}
          </span>
          <span className="hp-tile-stat__sub">
            <Icon
              name="streak"
              size={14}
              width={0}
              style={{
                fill: bestStreak > 0 ? "var(--acc)" : "var(--mute)",
                flex: "0 0 auto",
              }}
            />
            All-time best
          </span>
        </div>

        <div
          role="group"
          aria-label={`${isPercent ? "30-day average" : "30-day completion"}: ${metric30 === null ? "not due" : `${metric30}%`}`}
          className="hp-tile-stat"
          style={{ animationDelay: "0.12s" }}
        >
          <span className="hp-tile-stat__label">
            {isPercent ? "30-day average" : "30-day completion"}
          </span>
          <span className="hp-display hp-tile-stat__num">
            {metric30 === null ? "–" : <HpCountUp value={metric30} />}
            {metric30 !== null && (
              <span
                style={{
                  fontSize: 16,
                  letterSpacing: 0,
                  marginLeft: 2,
                  color: "var(--acct)",
                }}
              >
                %
              </span>
            )}
          </span>
          <span className="hp-tile-stat__sub">
            {metric30 === null
              ? "Not due in 30 days"
              : isPercent
                ? "Average on due days"
                : "Share of due days"}
          </span>
        </div>

        <div
          role="group"
          aria-label={`${isPercent ? "Days with progress" : "Days completed"}: ${totalDone}`}
          className="hp-tile-stat"
          style={{ animationDelay: "0.18s" }}
        >
          <span className="hp-tile-stat__label">
            {isPercent ? "Days with progress" : "Days completed"}
          </span>
          <span className="hp-display hp-tile-stat__num">
            <HpCountUp value={totalDone} />
            <span
              style={{
                fontSize: 16,
                letterSpacing: 0,
                marginLeft: 2,
                color: "var(--acct)",
              }}
            >
              {totalDone === 1 ? " day" : " days"}
            </span>
          </span>
          <span className="hp-tile-stat__sub">Logged all time</span>
        </div>
      </div>

      <div className="hp-hdetail__grid">
        <HabitMonthCalendar
          id={calendarId}
          grid={monthGrid}
          isPercent={isPercent}
          entry={
            effectivePickedDay
              ? (entriesByDay.get(effectivePickedDay) ?? null)
              : null
          }
          onSaveNote={saveNote}
          today={today}
          canPrev={canPrevMonth}
          canNext={canNextMonth}
          anim={monthAnim}
          pickedDay={effectivePickedDay}
          pickedCell={pickedCell}
          onPick={(day) => setPickedDay((cur) => (cur === day ? null : day))}
          onMove={moveMonth}
        />

        <HabitCompletionCard
          habit={habit}
          entriesByDay={entriesByDay}
          today={today}
          stats={habitStats}
          colorLight={col.light}
          colorDark={col.dark}
        />

        <HabitNotesCard
          notes={notes}
          today={today}
          colorLight={col.light}
          colorDark={col.dark}
          pickedDay={effectivePickedDay}
          onPick={showDay}
        />

        <HabitJournalCard
          entries={journalQuery.data?.items ?? []}
          loading={journalQuery.isPending}
          today={today}
          colorLight={col.light}
          colorDark={col.dark}
          onWrite={() => setWritingJournal(true)}
        />
      </div>

      <JournalComposerSheet
        open={writingJournal}
        initialDay={today}
        initialHabitId={habit.id}
        today={today}
        habits={habitsQuery.data}
        categories={categories}
        existingTags={journalQuery.data?.tags ?? []}
        onClose={() => setWritingJournal(false)}
      />

      <HabitEditorSheet
        open={editing}
        habit={habit}
        categories={categories}
        today={today}
        onClose={() => setEditing(false)}
        showHistoryLink={false}
        onDeleted={() => {
          setDeleted(true);
          setEditing(false);
          router.push(backHref, { transitionTypes: ["nav-back"] });
        }}
      />
    </div>
  );
}

function HabitMonthCalendar({
  id,
  grid,
  isPercent,
  entry,
  onSaveNote,
  today,
  canPrev,
  canNext,
  anim,
  pickedDay,
  pickedCell,
  onPick,
  onMove,
}: {
  id: string;
  grid: ReturnType<typeof buildHabitMonthGrid>;
  isPercent: boolean;
  /** The picked day's entry, when that day was logged (notes live on entries). */
  entry: Entry | null;
  onSaveNote: (day: string, note: string) => Promise<boolean>;
  today: string;
  canPrev: boolean;
  canNext: boolean;
  anim: { n: number; dir: number };
  pickedDay: string | null;
  pickedCell: HabitMonthCell | null;
  onPick: (day: string) => void;
  onMove: (delta: -1 | 1) => void;
}) {
  const dragStart = useRef<{ x: number; y: number } | null>(null);
  const suppressClick = useRef(false);

  return (
    <section
      id={id}
      aria-label="Habit history by month"
      className="hp-statcard hp-card-white hp-hdetail__cal"
      style={{ padding: "18px 16px 16px", gap: 12, scrollMarginTop: 16 }}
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
              fontSize: 20,
              fontWeight: 600,
              letterSpacing: -0.3,
            }}
          >
            {grid.name}
          </h2>
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 600 }}>
            {grid.dueDays === 0
              ? "No due days yet"
              : `${grid.doneDays} of ${grid.dueDays} due day${grid.dueDays === 1 ? "" : "s"} ${isPercent ? "with progress" : "done"}`}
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
        style={{ fontSize: 14, fontWeight: 700, textAlign: "center" }}
      >
        {DAY_SHORT.map((w, i) => (
          <span key={i}>{w}</span>
        ))}
      </div>

      <CalGrid
        lead={grid.lead}
        cells={grid.cells}
        isDisabled={(cell) =>
          cell.status === "before" || cell.status === "future"
        }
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
            ? `${anim.dir > 0 ? "hp-inR" : "hp-inL"} 0.42s var(--hp-ease-out) both`
            : undefined,
        }}
        renderCell={(cell, nav) => {
          if (cell.status === "before" || cell.status === "future") {
            return (
              <button
                key={cell.day}
                type="button"
                role="gridcell"
                {...nav}
                aria-disabled="true"
                aria-label={`${longDateLabel(cell.day, today)}: ${habitDayStatusText(cell).toLowerCase()}`}
                className="hp-cal__day"
                style={{
                  background: "transparent",
                  color: "var(--mute)",
                  opacity: 0.45,
                  cursor: "default",
                }}
              >
                {cell.dayOfMonth}
              </button>
            );
          }
          const sel = pickedDay === cell.day;
          const outlined = cell.shade < 0;
          const ring = [
            outlined ? "inset 0 0 0 1.5px var(--line2)" : "",
            cell.isToday
              ? "0 0 0 2px var(--hp-cal-bg), 0 0 0 4px var(--acc)"
              : "",
            sel ? "0 0 0 2px var(--hp-cal-bg), 0 0 0 4.5px var(--ink)" : "",
          ]
            .filter(Boolean)
            .join(", ");
          return (
            <button
              key={cell.day}
              type="button"
              role="gridcell"
              {...nav}
              aria-selected={sel}
              onClick={() => onPick(cell.day)}
              className="hp-cal__day hp-hit"
              aria-label={`${longDateLabel(cell.day, today)}${cell.isToday ? " (today)" : ""}: ${habitDayStatusText(cell).toLowerCase()}${cell.note ? `, note: ${cell.note}` : ""}`}
              style={{
                background:
                  cell.shade === -1
                    ? "transparent"
                    : `var(--hp-cal-s${cell.shade})`,
                color:
                  cell.shade === -1
                    ? "var(--ink)"
                    : `var(--hp-cal-t${cell.shade})`,
                boxShadow: ring || "none",
                transform: sel ? "scale(1.08)" : "none",
              }}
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
        {pickedCell ? (
          <>
            <div
              style={{
                display: "flex",
                flexDirection: "column",
                gap: 4,
                minWidth: 0,
              }}
            >
              <span
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 8,
                  fontSize: 14,
                  fontWeight: 700,
                }}
              >
                <span
                  style={{
                    flex: "0 0 14px",
                    width: 14,
                    height: 14,
                    borderRadius: 4,
                    background:
                      pickedCell.shade === -1
                        ? "transparent"
                        : `var(--hp-cal-s${pickedCell.shade})`,
                    boxShadow:
                      pickedCell.shade === -1
                        ? "inset 0 0 0 1.5px var(--line2)"
                        : "none",
                  }}
                />
                <span>
                  {habitDayStatusText(pickedCell)} ·{" "}
                  {longDateLabel(pickedCell.day, today)}
                </span>
              </span>
              {pickedCell.note && (
                <span
                  className="hp-muted hp-clamp2"
                  data-picked-note
                  style={{ fontSize: 14, fontWeight: 500, paddingLeft: 22 }}
                >
                  “{pickedCell.note}”
                </span>
              )}
            </div>
            <Link
              href={pickedCell.day === today ? "/" : `/?day=${pickedCell.day}`}
              prefetch={false}
              transitionTypes={["tab"]}
              className="hp-abtn hp-abtn--fill hp-press"
              style={{ height: 44, fontSize: 14, flex: "0 0 auto" }}
            >
              Open day
            </Link>
          </>
        ) : isPercent ? (
          <span
            data-calendar-legend="percent"
            style={{
              display: "flex",
              alignItems: "center",
              flexWrap: "wrap",
              gap: 6,
              fontSize: 14,
              fontWeight: 700,
            }}
            className="hp-muted"
          >
            0%
            {([0, 1, 2, 3, 4, 5] as const).map((step) => (
              <span
                key={step}
                style={{
                  width: 13,
                  height: 13,
                  borderRadius: 4,
                  background: `var(--hp-cal-s${step})`,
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
            Not due
          </span>
        ) : (
          <span
            data-calendar-legend="binary"
            style={{
              display: "flex",
              alignItems: "center",
              flexWrap: "wrap",
              gap: "6px 12px",
              fontSize: 14,
              fontWeight: 700,
            }}
            className="hp-muted"
          >
            <span
              style={{ display: "inline-flex", alignItems: "center", gap: 6 }}
            >
              <span
                style={{
                  width: 13,
                  height: 13,
                  borderRadius: 4,
                  background: "var(--hp-cal-s5)",
                }}
              />
              Done
            </span>
            <span
              style={{ display: "inline-flex", alignItems: "center", gap: 6 }}
            >
              <span
                style={{
                  width: 13,
                  height: 13,
                  borderRadius: 4,
                  background: "var(--hp-cal-s0)",
                }}
              />
              Missed
            </span>
            <span
              style={{ display: "inline-flex", alignItems: "center", gap: 6 }}
            >
              <span
                style={{
                  width: 13,
                  height: 13,
                  borderRadius: 4,
                  boxShadow: "inset 0 0 0 1.5px var(--line2)",
                }}
              />
              Not due
            </span>
          </span>
        )}
      </div>
      {pickedCell && entry && (
        <DayNoteEditor
          key={pickedCell.day}
          day={pickedCell.day}
          dateLabel={longDateLabel(pickedCell.day, today)}
          note={entry.note}
          onSave={onSaveNote}
        />
      )}
      {!pickedCell && (
        <p className="hp-ahint" style={{ margin: "-6px 2px 0" }}>
          Tap a day for details. Swipe for other months.
        </p>
      )}
    </section>
  );
}

/**
 * "Add note" / "Edit note" for a picked day that was logged: the note is
 * saved on that day's entry (PUT /api/entries/<habit>/<day> with the same
 * value), so it shows in Notes and on every device.
 */
function DayNoteEditor({
  day,
  dateLabel,
  note,
  onSave,
}: {
  day: string;
  dateLabel: string;
  note: string;
  onSave: (day: string, note: string) => Promise<boolean>;
}) {
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(note);
  const [saving, setSaving] = useState(false);
  const boxId = useId();

  if (!editing) {
    return (
      <button
        type="button"
        data-note-edit
        onClick={() => {
          setText(note);
          setEditing(true);
        }}
        className="hp-abtn hp-abtn--surface hp-press"
        style={{ height: 44, fontSize: 15, alignSelf: "flex-start" }}
      >
        <Icon name="pencil" size={16} width={2.2} />
        {note.trim() ? "Edit note" : "Add note"}
      </button>
    );
  }

  const changed = text.trim() !== note.trim();
  return (
    <div
      data-note-editor
      style={{ display: "flex", flexDirection: "column", gap: 8 }}
    >
      <label
        htmlFor={boxId}
        className="hp-afield__label"
        style={{ padding: "0 2px" }}
      >
        Note for {dateLabel}
      </label>
      <textarea
        id={boxId}
        className="hp-input"
        rows={3}
        maxLength={5000}
        autoFocus
        value={text}
        placeholder="How did it go?"
        onChange={(e) => setText(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Escape") {
            e.stopPropagation();
            setEditing(false);
          }
        }}
        style={{ resize: "vertical", minHeight: 88, lineHeight: 1.45 }}
      />
      <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
        <button
          type="button"
          onClick={() => setEditing(false)}
          className="hp-abtn hp-abtn--ghost"
          style={{ height: 44 }}
        >
          Cancel
        </button>
        <button
          type="button"
          aria-disabled={!changed || saving}
          onClick={async () => {
            if (!changed || saving) return;
            setSaving(true);
            const ok = await onSave(day, text);
            setSaving(false);
            if (ok) setEditing(false);
          }}
          className="hp-abtn hp-abtn--fill hp-press"
          style={
            changed && !saving
              ? { height: 44 }
              : {
                  height: 44,
                  background: "var(--tint)",
                  color: "var(--mute)",
                  boxShadow: "none",
                }
          }
        >
          Save note
        </button>
      </div>
    </div>
  );
}

function HabitCompletionCard({
  habit,
  entriesByDay,
  today,
  stats,
  colorLight,
  colorDark,
}: {
  habit: Habit;
  entriesByDay: ReadonlyMap<string, Entry>;
  today: string;
  stats: HabitStats | undefined;
  colorLight: string;
  colorDark: string;
}) {
  const isPercent = habit.kind === "percent";
  const rows: { label: string; rate: number | null }[] = isPercent
    ? [
        {
          label: "Last 7 days",
          rate: habitWindowAverage(habit, entriesByDay, today, 7),
        },
        {
          label: "Last 30 days",
          rate:
            stats?.average_30 ??
            habitWindowAverage(habit, entriesByDay, today, 30),
        },
        {
          label: "Last 90 days",
          rate: habitWindowAverage(habit, entriesByDay, today, 90),
        },
      ]
    : [
        { label: "Last 7 days", rate: stats?.rate_7 ?? null },
        { label: "Last 30 days", rate: stats?.rate_30 ?? null },
        { label: "Last 90 days", rate: stats?.rate_90 ?? null },
      ];
  const heading = isPercent ? "Average progress" : "Completion";
  const desc = isPercent
    ? "Mean percentage across due days."
    : "Share of due days it was completed.";
  return (
    <section
      aria-label={heading}
      className="hp-statcard hp-card-white hp-hdetail__comp"
      style={{ padding: "18px 18px 18px", gap: 16 }}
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
          {heading}
        </h2>
        <p
          className="hp-muted"
          style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
        >
          {desc}
        </p>
      </div>
      <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        {rows.map(({ label, rate }) => {
          const pct = rate === null ? null : Math.round(rate);
          return (
            <div
              key={label}
              style={{ display: "flex", flexDirection: "column", gap: 8 }}
            >
              <div
                style={{
                  display: "flex",
                  alignItems: "baseline",
                  justifyContent: "space-between",
                  gap: 12,
                }}
              >
                <span style={{ fontSize: 15, fontWeight: 700 }}>{label}</span>
                <span
                  className={pct === null ? "hp-muted" : "hp-display"}
                  style={{
                    fontSize: pct === null ? 14 : 18,
                    fontWeight: 600,
                  }}
                >
                  {pct === null ? "Not due" : `${pct}%`}
                </span>
              </div>
              <span className="hp-hdetail__track">
                <span
                  className="hp-tinted"
                  style={
                    {
                      "--hcl": colorLight,
                      "--hcd": colorDark,
                      display: "block",
                      width: `${pct ?? 0}%`,
                      height: 8,
                      borderRadius: 4,
                      background: "var(--c)",
                      transformOrigin: "left center",
                      animation: "hp-barIn 0.8s var(--hp-ease-out) 0.1s both",
                    } as React.CSSProperties
                  }
                />
              </span>
            </div>
          );
        })}
      </div>
    </section>
  );
}

function HabitNotesCard({
  notes,
  today,
  colorLight,
  colorDark,
  pickedDay,
  onPick,
}: {
  notes: readonly Entry[];
  today: string;
  colorLight: string;
  colorDark: string;
  pickedDay: string | null;
  /** Picks that day on this page's calendar (no trip to Today). */
  onPick: (day: string) => void;
}) {
  return (
    <section
      aria-label="Notes"
      className="hp-statcard hp-card-white hp-hdetail__notes"
      style={{ padding: "18px 12px 12px", gap: 8 }}
    >
      <div
        style={{
          display: "flex",
          flexDirection: "column",
          gap: 4,
          padding: "0 6px 4px",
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
          Notes
        </h2>
        <p
          className="hp-muted"
          style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
        >
          Notes logged for this habit. Tap one to see that day.
        </p>
      </div>
      {notes.length === 0 ? (
        <p
          className="hp-muted"
          style={{ margin: "2px 6px 8px", fontSize: 14, fontWeight: 500 }}
        >
          No notes yet. Pick a logged day on the calendar to add one.
        </p>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {notes.map((entry) => {
            const dateText = longDateLabel(entry.day, today);
            return (
              <button
                key={entry.day}
                type="button"
                data-note-day={entry.day}
                aria-pressed={pickedDay === entry.day}
                onClick={() => onPick(entry.day)}
                className="hp-hrow hp-press"
                style={{
                  gap: 4,
                  width: "100%",
                  border: 0,
                  textAlign: "left",
                  cursor: "pointer",
                  font: "inherit",
                  color: "inherit",
                  boxShadow:
                    pickedDay === entry.day
                      ? "inset 0 0 0 2px var(--hp-ink)"
                      : undefined,
                }}
              >
                <span
                  className="hp-tinted"
                  style={
                    {
                      "--hcl": colorLight,
                      "--hcd": colorDark,
                      fontSize: 14,
                      fontWeight: 700,
                      color: "var(--c)",
                    } as React.CSSProperties
                  }
                >
                  {dateText}
                </span>
                <span
                  style={{
                    fontSize: 15,
                    fontWeight: 500,
                    lineHeight: 1.45,
                    whiteSpace: "pre-wrap",
                    overflowWrap: "anywhere",
                  }}
                >
                  {entry.note}
                </span>
              </button>
            );
          })}
        </div>
      )}
    </section>
  );
}

export function HabitJournalCard({
  entries,
  loading = false,
  today,
  accent,
  colorLight,
  colorDark,
  onWrite,
}: {
  entries: readonly JournalEntry[];
  loading?: boolean;
  today: string;
  accent?: string;
  colorLight?: string;
  colorDark?: string;
  onWrite: () => void;
}) {
  const dateColorStyle =
    colorLight && colorDark
      ? ({
          "--hcl": colorLight,
          "--hcd": colorDark,
          fontSize: 14,
          fontWeight: 700,
          color: "var(--c)",
        } as React.CSSProperties)
      : {
          fontSize: 14,
          fontWeight: 700,
          color: accent ?? "var(--acct)",
        };
  return (
    <section
      aria-label="Journal entries"
      className="hp-statcard hp-card-white hp-hdetail__journal"
      style={{ padding: "18px 12px 12px", gap: 10 }}
    >
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 10,
          padding: "0 6px 4px",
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
            Journal entries
          </h2>
          <p
            className="hp-muted"
            style={{ margin: 0, fontSize: 14, fontWeight: 500 }}
          >
            Journal entries linked to this habit.
          </p>
        </div>
        <button
          type="button"
          onClick={onWrite}
          className="hp-abtn hp-abtn--fill hp-press"
          style={{ height: 44, padding: "0 16px", fontSize: 14 }}
        >
          <Icon name="plus" size={16} width={2.4} />
          Write entry
        </button>
      </div>

      {loading ? (
        <div
          aria-hidden="true"
          style={{
            height: 72,
            margin: "2px 6px 8px",
            borderRadius: 16,
            background: "var(--hp-surface)",
          }}
        />
      ) : entries.length === 0 ? (
        <p
          className="hp-muted"
          style={{ margin: "2px 6px 8px", fontSize: 14, fontWeight: 500 }}
        >
          No journal entries linked to this habit yet.
        </p>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {entries.map((entry) => {
            const mood = moodMeta(entry.mood);
            return (
              <Link
                key={entry.id}
                href="/journal"
                className="hp-hrow hp-press"
                style={{ gap: 6 }}
              >
                <span
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: 8,
                    flexWrap: "wrap",
                  }}
                >
                  <span
                    className={
                      colorLight && colorDark ? "hp-tinted" : undefined
                    }
                    style={dateColorStyle}
                  >
                    {longDateLabel(entry.day, today)} ·{" "}
                    {formatEntryTime(entry.entry_at)}
                  </span>
                  {mood && (
                    <span
                      className="hp-mood"
                      style={
                        {
                          "--m":
                            JOURNAL_MOOD_COLORS[
                              entry.mood as keyof typeof JOURNAL_MOOD_COLORS
                            ] ?? mood.deep,
                        } as React.CSSProperties
                      }
                    >
                      {mood.label}
                    </span>
                  )}
                  {entry.source_label.trim().length > 0 && (
                    <span className="hp-journal__source-badge">
                      Added via {entry.source_label}
                    </span>
                  )}
                </span>
                <span
                  style={{
                    fontSize: 15,
                    fontWeight: 500,
                    lineHeight: 1.45,
                    overflowWrap: "anywhere",
                  }}
                >
                  {entrySnippet(entry.body)}
                </span>
              </Link>
            );
          })}
        </div>
      )}
    </section>
  );
}
