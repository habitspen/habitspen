"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRouter, useSearchParams } from "next/navigation";
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
} from "react";
import {
  HabitEditorSheet,
  RoutineEditorSheet,
} from "@/components/habits/editors";
import { JournalComposerSheet } from "@/components/journal/journal-composer";
import type { Category, TileSize } from "@/lib/api";
import { useCelebrations } from "@/lib/appearance";
import { useBrowserOnly, vibrate } from "@/lib/browser";
import { addDays, isDayString } from "@/lib/dates";
import { applyLogChange, type LogChange } from "@/lib/habits";
import { liveGroupId, orderedGroups } from "@/lib/groups";
import { moveNextTo, reorderedHabitIds } from "@/lib/habits-editor";
import { showHpToast } from "@/lib/hp-toast";
import { HpIcon as Icon } from "@/lib/icons";
import {
  prefetchScores,
  prefetchScreens,
  useCategories,
  useDay,
  useGroups,
  useHabits,
  useHabitStats,
  useJournalEntries,
  useLogEntry,
  usePerfectRun,
  useReorderHabits,
  useScores,
  useSetTileSize,
} from "@/lib/queries";
import {
  crossesIntoPerfect,
  isPerfect,
  streakBeforeTodayFromStats,
} from "@/lib/streak";
import {
  buildFutureDayView,
  buildTodayHabitTiles,
  buildTodayRoutines,
  todayCurrentRoutine,
  buildWeekBars,
  EARLIEST_ALLOWED_DAY,
  earliestMonthFor,
  MAX_WEEK_OFFSET,
  minWeekOffsetFor,
  weekDates,
  weekOffsetFor,
  type TodayHabitTile,
} from "@/lib/today-view";
import { useMinute, useToday } from "@/lib/use-today";
import { HabitGrid, TodayWritePill } from "./habit-grid";
import { RoutineCarousel } from "./routine-carousel";
import { WeekHeader } from "./week-header";

/** How long the 100% ring celebration plays before resting. */
const CELEBRATION_MS = 2200;

/**
 * Habits Pen Today screen (`/`, `/today`).
 * One shared TanStack Query cache drives the header score ring, week strip /
 * month calendar, Routine Snap Cards, masonry Habit Tiles, and "Write about
 * today" count together across all 4 themes.
 */
export function TodayScreen() {
  useBrowserOnly();
  const router = useRouter();
  const searchParams = useSearchParams();
  const client = useQueryClient();
  const today = useToday();
  const minute = useMinute();

  // Optional ?day=YYYY-MM-DD deep-link (e.g. from Stats / Habit calendar notes).
  const requested = searchParams.get("day");
  const initialDay =
    isDayString(requested) &&
    requested >= EARLIEST_ALLOWED_DAY &&
    requested <= today
      ? requested
      : today;

  // Store explicit ISO date string + followingToday flag so midnight & Sunday->Monday
  // rollovers advance Today cleanly while keeping explicit past/future selections pinned.
  const [selectedDay, setSelectedDay] = useState(initialDay);
  const [followingToday, setFollowingToday] = useState(initialDay === today);
  const [syncedToday, setSyncedToday] = useState(today);
  const [syncedRequested, setSyncedRequested] = useState(requested);
  const [calendarOpen, setCalendarOpen] = useState(false);

  // Crossings into exact 100% today: server-confirmed only.
  const [celebration, setCelebration] = useState({ count: 0, live: false });
  const [confirming, setConfirming] = useState(false);

  // Create FAB + popup menu (U1: Routine + Habit only).
  const [fabOpen, setFabOpen] = useState(false);
  const fabRef = useRef<HTMLButtonElement | null>(null);
  // Edit layout: the + button becomes a floating Done while it is on.
  const [editingLayout, setEditingLayout] = useState(false);
  const doneRef = useRef<HTMLButtonElement | null>(null);

  const [addingHabit, setAddingHabit] = useState(false);
  const [journalOpen, setJournalOpen] = useState(false);
  const [editingRoutine, setEditingRoutine] = useState<{
    category: Category | null;
  } | null>(null);

  if (today !== syncedToday) {
    setSyncedToday(today);
    if (followingToday) {
      setSelectedDay(today);
      setCelebration({ count: 0, live: false });
    }
  }
  if (requested !== syncedRequested) {
    setSyncedRequested(requested);
    if (
      isDayString(requested) &&
      requested >= EARLIEST_ALLOWED_DAY &&
      requested <= today
    ) {
      setSelectedDay(requested);
      setFollowingToday(requested === today);
    }
  }

  const celebrate = useCelebrations();
  useEffect(() => {
    if (!celebration.live) return;
    const id = window.setTimeout(
      () => setCelebration((c) => ({ ...c, live: false })),
      CELEBRATION_MS,
    );
    return () => window.clearTimeout(id);
  }, [celebration]);

  const categoriesQuery = useCategories();
  const habitsQuery = useHabits();
  const groupsQuery = useGroups();
  const groups = useMemo(
    () => orderedGroups(groupsQuery.data ?? []),
    [groupsQuery.data],
  );
  const allHabits = habitsQuery.data ?? [];
  const categories = categoriesQuery.data ?? [];

  const effectiveSelectedDay = followingToday ? today : selectedDay;
  const weekOffset = weekOffsetFor(today, effectiveSelectedDay);
  const minWeekOffset = minWeekOffsetFor(
    today,
    allHabits,
    effectiveSelectedDay,
  );
  const earliestMonth = earliestMonthFor(
    today,
    allHabits,
    effectiveSelectedDay,
  );
  const visibleDays = weekDates(today, weekOffset);
  const isSelectedFuture = effectiveSelectedDay > today;
  const isToday = effectiveSelectedDay === today;

  // Week history: fetch visible week scores (clamped to today when current week,
  // skipped when the entire week is in the future), plus prefetch ±1 week.
  const weekStart = visibleDays[0];
  const weekEnd = visibleDays[6];
  const scoreEnd = weekEnd > today ? today : weekEnd;
  const hasPastInWeek = weekStart <= today;

  const scoresQuery = useScores(weekStart, scoreEnd, hasPastInWeek);
  const dayQuery = useDay(effectiveSelectedDay, !isSelectedFuture);
  const statsQuery = useHabitStats(today);

  // Live entry count for "Write about today" row + existing tags for composer.
  const dayJournalQuery = useJournalEntries(
    { start: effectiveSelectedDay, end: effectiveSelectedDay, limit: 1 },
    !isSelectedFuture,
  );
  const journalTagsQuery = useJournalEntries({ limit: 1 });

  // Perfect days in a row before today: used for the 100% streak toast.
  const earliestHabitDay =
    habitsQuery.data === undefined
      ? undefined
      : habitsQuery.data.length === 0
        ? today
        : habitsQuery.data.reduce(
            (min, h) => (h.start_date < min ? h.start_date : min),
            habitsQuery.data[0].start_date,
          );
  const perfectRunQuery = usePerfectRun(
    today,
    earliestHabitDay,
    habitsQuery.isSuccess,
  );

  const logEntry = useLogEntry();
  const setTileSize = useSetTileSize();
  const reorderHabits = useReorderHabits();

  // Snapshot each habit's streak up to yesterday whenever server stats arrive
  // while no log mutation is in flight, so optimistic Today ticks animate +1 / 0
  // immediately without double-jumping once stats refetch.
  const [streakSnap, setStreakSnap] = useState<{
    day: string;
    updatedAt: number;
    bases: Map<string, number>;
  }>({ day: today, updatedAt: -1, bases: new Map() });

  if (
    isToday &&
    dayQuery.data &&
    statsQuery.data &&
    !logEntry.isPending &&
    (streakSnap.day !== today ||
      streakSnap.updatedAt !== statsQuery.dataUpdatedAt)
  ) {
    const entryByHabit = new Map(
      dayQuery.data.items.map((it) => [it.habit.id, it]),
    );
    const nextBases = new Map<string, number>();
    for (const stat of statsQuery.data) {
      const item = entryByHabit.get(stat.habit_id);
      if (!item) {
        nextBases.set(stat.habit_id, Math.max(0, stat.current_streak));
        continue;
      }
      const slippedNow =
        item.habit.kind === "avoid" &&
        item.entry !== null &&
        item.entry.value === 0;
      if (
        slippedNow &&
        stat.current_streak === 0 &&
        streakSnap.day === today &&
        streakSnap.bases.has(stat.habit_id)
      ) {
        nextBases.set(stat.habit_id, streakSnap.bases.get(stat.habit_id)!);
      } else {
        nextBases.set(
          stat.habit_id,
          streakBeforeTodayFromStats(
            stat.current_streak,
            item.habit.kind,
            item.entry !== null,
            item.entry?.value ?? null,
          ),
        );
      }
    }
    setStreakSnap({
      day: today,
      updatedAt: statsQuery.dataUpdatedAt,
      bases: nextBases,
    });
  }

  // Prefetch ±1 week scores and the other app screens once idle.
  useEffect(() => {
    if (weekOffset - 1 >= minWeekOffset) {
      const prev = weekDates(today, weekOffset - 1);
      if (prev[0] <= today) {
        prefetchScores(client, prev[0], prev[6] > today ? today : prev[6]);
      }
    }
    if (weekOffset + 1 <= MAX_WEEK_OFFSET) {
      const next = weekDates(today, weekOffset + 1);
      if (next[0] <= today) {
        prefetchScores(client, next[0], next[6] > today ? today : next[6]);
      }
    }
  }, [client, minWeekOffset, today, weekOffset]);

  useEffect(() => {
    const run = () => prefetchScreens(client, today);
    const id =
      typeof requestIdleCallback === "function"
        ? requestIdleCallback(run)
        : window.setTimeout(run, 400);
    return () => {
      if (typeof cancelIdleCallback === "function") cancelIdleCallback(id);
      else window.clearTimeout(id);
    };
  }, [client, today]);

  // Edit layout: focus starts on the floating Done; Done (or Escape) ends it,
  // handing focus back to "Edit layout".
  const finishEditingLayout = useCallback(() => {
    setEditingLayout(false);
    window.requestAnimationFrame(() =>
      document
        .querySelector<HTMLButtonElement>(".hp-edit-btn")
        ?.focus({ preventScroll: true }),
    );
  }, []);

  useEffect(() => {
    if (!editingLayout) return;
    doneRef.current?.focus({ preventScroll: true });
    const onEsc = (event: KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented) return;
      const hasOpenDialog = Array.from(
        document.querySelectorAll("[role=dialog], [role=alertdialog]"),
      ).some((el) => !el.closest('[aria-hidden="true"], [inert]'));
      if (hasOpenDialog) return;
      event.preventDefault();
      finishEditingLayout();
    };
    window.addEventListener("keydown", onEsc);
    return () => window.removeEventListener("keydown", onEsc);
  }, [editingLayout, finishEditingLayout]);

  // Escape closes the Create FAB menu and restores focus to the FAB.
  useEffect(() => {
    if (!fabOpen) return;
    const onEsc = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        setFabOpen(false);
        fabRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onEsc);
    return () => window.removeEventListener("keydown", onEsc);
  }, [fabOpen]);

  // Keyboard shortcuts: ← / → move one day backward/forward, T returns to Today.
  // Strictly ignored while typing or while any Sheet, Confirm dialog, or Create menu is open.
  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (
        event.defaultPrevented ||
        event.metaKey ||
        event.ctrlKey ||
        event.altKey
      ) {
        return;
      }
      if (addingHabit || editingRoutine !== null || journalOpen || fabOpen) {
        return;
      }
      const hasOpenDialog = Array.from(
        document.querySelectorAll("[role=dialog], [role=alertdialog]"),
      ).some((el) => !el.closest('[aria-hidden="true"], [inert]'));
      if (hasOpenDialog) return;
      const target = event.target;
      if (target instanceof HTMLElement && target.isContentEditable) return;
      if (
        target instanceof Element &&
        target.closest(
          "input, textarea, select, [contenteditable]:not([contenteditable='false']), [role=slider], [role=dialog], [role=alertdialog], [aria-roledescription=carousel], [aria-roledescription='reorderable habit']",
        )
      ) {
        return;
      }

      const key = event.key;
      if (key === "ArrowLeft" || key === "ArrowRight") {
        const delta = key === "ArrowLeft" ? -1 : 1;
        const nextDay = addDays(effectiveSelectedDay, delta);
        const nextWeek = weekOffsetFor(today, nextDay);
        if (nextWeek < minWeekOffset || nextWeek > MAX_WEEK_OFFSET) return;
        event.preventDefault();
        setSelectedDay(nextDay);
        setFollowingToday(nextDay === today);
        if (requested) router.replace("/", { scroll: false });
        return;
      }

      if (
        key.toLowerCase() === "t" &&
        (effectiveSelectedDay !== today || !followingToday || calendarOpen)
      ) {
        event.preventDefault();
        setSelectedDay(today);
        setFollowingToday(true);
        setCalendarOpen(false);
        if (requested) router.replace("/", { scroll: false });
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [
    addingHabit,
    calendarOpen,
    editingRoutine,
    effectiveSelectedDay,
    fabOpen,
    followingToday,
    journalOpen,
    minWeekOffset,
    requested,
    router,
    today,
  ]);

  const handleChangeWeek = (nextWeek: number) => {
    if (nextWeek > MAX_WEEK_OFFSET || nextWeek < minWeekOffset) return;
    const nextDays = weekDates(today, nextWeek);
    const nextDay = nextWeek === 0 ? today : nextDays[nextWeek < 0 ? 6 : 0];
    setSelectedDay(nextDay);
    setFollowingToday(nextDay === today);
    if (requested) router.replace("/", { scroll: false });
  };

  const handleSelectDay = (day: string) => {
    setSelectedDay(day);
    setFollowingToday(day === today);
    if (requested) router.replace("/", { scroll: false });
  };

  const handleGoToday = () => {
    setSelectedDay(today);
    setFollowingToday(true);
    if (requested) router.replace("/", { scroll: false });
  };

  const scoresByDay = new Map(
    (scoresQuery.data ?? []).map((point) => [point.day, point]),
  );
  const statsByHabit = new Map(
    (statsQuery.data ?? []).map((s) => [s.habit_id, s]),
  );

  const bars = buildWeekBars(
    visibleDays,
    today,
    scoresByDay,
    isSelectedFuture ? undefined : dayQuery.data,
    allHabits,
  );

  const dayView = isSelectedFuture
    ? habitsQuery.data
      ? buildFutureDayView(effectiveSelectedDay, allHabits)
      : undefined
    : dayQuery.data;
  const tiles = dayView
    ? buildTodayHabitTiles(
        dayView,
        statsByHabit,
        [],
        today,
        isToday && streakSnap.day === today && streakSnap.updatedAt >= 0
          ? streakSnap.bases
          : undefined,
      )
    : [];
  const routines = buildTodayRoutines(
    dayView?.items ?? [],
    categories,
    allHabits,
    isToday ? minute : null,
    isSelectedFuture,
  );
  const currentRoutine = isToday ? todayCurrentRoutine(routines, minute) : null;
  const exactScore = isSelectedFuture ? null : (dayView?.score ?? null);
  const liveScore = exactScore !== null ? Math.round(exactScore) : 0;
  const perfect = !isSelectedFuture && isPerfect(dayView);
  const hasAnyHabits = allHabits.some((h) => !h.archived_on);
  const dayJournalCount = dayJournalQuery.data?.total ?? 0;

  function applyChange(habit: TodayHabitTile, change: LogChange) {
    if (isSelectedFuture || !dayView) return;
    if ("clear" in change && !habit.logged) return;
    // Clearing an entry clears its note too: keep both for Undo (D3).
    const cleared =
      "clear" in change
        ? (dayView.items.find((it) => it.habit.id === habit.id)?.entry ?? null)
        : null;
    const day = effectiveSelectedDay;
    const after = applyLogChange(dayView, habit.id, change);
    const crossing = isToday && celebrate && crossesIntoPerfect(dayView, after);
    if (crossing) {
      setConfirming(true);
    } else if (isToday && !isPerfect(after) && celebration.live) {
      setCelebration((c) => ({ ...c, live: false }));
    }
    void logEntry
      .mutateAsync({ day, habitId: habit.id, ...change })
      .then(() => {
        if (cleared && cleared.note.trim()) {
          showHpToast(`Cleared ${habit.name} and its note`, {
            ms: 6500,
            undo: () => {
              void logEntry
                .mutateAsync({
                  day,
                  habitId: habit.id,
                  value: cleared.value,
                  note: cleared.note,
                })
                .catch(() => {});
            },
          });
        }
        if (!crossing) return;
        vibrate([14, 70, 28]);
        setCelebration((c) => ({ count: c.count + 1, live: true }));
        const nextStreak =
          perfectRunQuery.data !== undefined ? perfectRunQuery.data + 1 : null;
        showHpToast(
          nextStreak !== null
            ? `Perfect day · ${nextStreak}-day streak`
            : "Perfect day!",
        );
      })
      .catch(() => {})
      .finally(() => {
        if (crossing) setConfirming(false);
      });
  }

  function applyValue(habit: TodayHabitTile, value: number) {
    if (isSelectedFuture || !dayView) return;
    if (habit.kind === "avoid") {
      // Tapping an already-selected Clean or Slip pill clears back to unlogged.
      if (
        habit.logged &&
        ((value >= 100 && habit.value >= 100) ||
          (value === 0 && habit.value === 0))
      ) {
        applyChange(habit, { clear: true });
      } else {
        applyChange(habit, { value });
      }
      return;
    }
    // Dragging a percentage slider to 0% or un-checking clears back to unlogged (D2).
    if (value <= 0) {
      applyChange(habit, { clear: true });
    } else {
      applyChange(habit, { value });
    }
  }

  function handleTick(habit: TodayHabitTile) {
    if (isSelectedFuture || !dayView) return;
    // Un-ticking any completed habit (Check, Avoid Clean, or Percent 100%) clears to unlogged.
    if (habit.complete) {
      applyChange(habit, { clear: true });
    } else {
      applyChange(habit, { value: 100 });
    }
  }

  function handleRoutineTick(habitId: string) {
    const tile = tiles.find((t) => t.id === habitId);
    if (tile) handleTick(tile);
  }

  function handleSetTileSize(habitId: string, tile_size: TileSize) {
    setTileSize.mutate({ id: habitId, tile_size });
  }

  /** Keyboard / step reorder: move past the neighbouring tile in the same part (not done or done, G3). */
  function handleMove(habit: TodayHabitTile, delta: -1 | 1) {
    // A tile moves within its own part: done or not, and its group (G24).
    const ids = new Set(groups.map((g) => g.id));
    const groupOf = (t: TodayHabitTile) => liveGroupId(t.habit, ids);
    const part = tiles.filter(
      (t) => t.complete === habit.complete && groupOf(t) === groupOf(habit),
    );
    const i = part.findIndex((t) => t.id === habit.id);
    const neighbour = part[i + delta];
    if (i < 0 || !neighbour) return;
    const activeOrder = allHabits
      .filter((h) => !h.archived_on)
      .map((h) => h.id);
    const next = moveNextTo(activeOrder, habit.id, neighbour.id, delta > 0);
    reorderHabits.mutate(reorderedHabitIds(allHabits, next));
  }

  /** Pointer drag reorder: merge visible order back into full habit order and save. */
  function handleReorder(orderedVisibleIds: string[]) {
    const visibleSet = new Set(orderedVisibleIds);
    let vi = 0;
    const activeOrder = allHabits
      .filter((h) => !h.archived_on)
      .map((h) => (visibleSet.has(h.id) ? orderedVisibleIds[vi++] : h.id));
    reorderHabits.mutate(reorderedHabitIds(allHabits, activeOrder));
  }

  const loadError = isSelectedFuture ? habitsQuery.error : dayQuery.error;
  const loading = !dayView && !loadError;

  return (
    <div className="hp-today">
      <div className="hp-today__col">
        <WeekHeader
          today={today}
          selectedDay={effectiveSelectedDay}
          weekOffset={weekOffset}
          minWeekOffset={minWeekOffset}
          earliestMonth={earliestMonth}
          bars={bars}
          score={liveScore}
          exactScore={exactScore}
          isFuture={isSelectedFuture}
          perfect={perfect && !confirming}
          isToday={isToday}
          celebrationCount={celebration.count}
          celebrationLive={celebration.live}
          celebrationsEnabled={celebrate}
          calendarOpen={calendarOpen}
          onCalendarOpenChange={setCalendarOpen}
          onSelectDay={handleSelectDay}
          onChangeWeek={(nextWeek) => handleChangeWeek(nextWeek)}
          onGoToday={handleGoToday}
        />

        {loadError ? (
          <div role="alert" className="hp-today-error hp-a-error">
            <span className="hp-today-error__msg">
              {loadError instanceof Error
                ? loadError.message
                : "Could not load today's habits."}
            </span>
            <button
              type="button"
              onClick={() =>
                void (isSelectedFuture
                  ? habitsQuery.refetch()
                  : dayQuery.refetch())
              }
              className="hp-raised hp-press-btn hp-hit"
            >
              Try again
            </button>
          </div>
        ) : (
          <>
            {(loading || routines.length > 0) && (
              <div className="hp-a-rout">
                {loading ? (
                  <div
                    data-slot="skeleton"
                    role="status"
                    aria-label="Loading"
                    className="hp-skel hp-skel--card"
                  />
                ) : (
                  <RoutineCarousel
                    routines={routines}
                    day={effectiveSelectedDay}
                    isFuture={isSelectedFuture}
                    currentIndex={currentRoutine}
                    onTickHabit={handleRoutineTick}
                  />
                )}
              </div>
            )}

            <div className="hp-a-habits hp-box">
              {loading ? (
                <div className="hp-skel-grid">
                  <div className="hp-skel hp-skel--row" />
                  <div className="hp-skel hp-skel--tile" />
                  <div className="hp-skel hp-skel--tile" />
                </div>
              ) : (
                <HabitGrid
                  habits={tiles}
                  hasAnyHabits={hasAnyHabits}
                  selectedDay={effectiveSelectedDay}
                  isFuture={isSelectedFuture}
                  editing={editingLayout}
                  onEditingChange={setEditingLayout}
                  journalEntryCount={dayJournalCount}
                  onWriteToday={() => setJournalOpen(true)}
                  onTick={handleTick}
                  onSetValue={applyValue}
                  onSetTileSize={handleSetTileSize}
                  onMove={isSelectedFuture ? undefined : handleMove}
                  onReorder={isSelectedFuture ? undefined : handleReorder}
                  onAddHabit={() => setAddingHabit(true)}
                  groups={groups}
                />
              )}
            </div>

            {/* An empty day has this pill in its empty state instead. */}
            {!loading && !isSelectedFuture && tiles.length > 0 && (
              <div className="hp-a-qj">
                <TodayWritePill
                  count={dayJournalCount}
                  onClick={() => setJournalOpen(true)}
                />
              </div>
            )}
          </>
        )}
      </div>

      {/* Create FAB + popup menu (U1: Routine and Habit only; never Task) */}
      {fabOpen && (
        <>
          <div
            className="hp-adds"
            aria-hidden="true"
            onClick={() => setFabOpen(false)}
          />
          <div className="hp-addm" role="menu" aria-label="Create">
            <div className="hp-addm__hdr">Create</div>
            <button
              type="button"
              role="menuitem"
              className="hp-addm__item"
              style={
                {
                  "--c1": "#A78BFA",
                  "--c2": "#6D28D9",
                } as CSSProperties
              }
              onClick={() => {
                setFabOpen(false);
                setEditingRoutine({ category: null });
              }}
            >
              <span className="hp-addm__mi" aria-hidden="true">
                <Icon name="bell" size={20} width={2} />
              </span>
              <span className="hp-addm__text">
                <b>Routine</b>
                <span className="hp-addm__hint">Habits for a time of day</span>
              </span>
              <span className="hp-addm__chev" aria-hidden="true">
                <Icon name="cr" size={18} width={2} />
              </span>
            </button>
            <button
              type="button"
              role="menuitem"
              className="hp-addm__item"
              style={
                {
                  "--c1": "#FB923C",
                  "--c2": "#EA580C",
                } as CSSProperties
              }
              onClick={() => {
                setFabOpen(false);
                setAddingHabit(true);
              }}
            >
              <span className="hp-addm__mi" aria-hidden="true">
                <Icon name="plus" size={20} width={2} />
              </span>
              <span className="hp-addm__text">
                <b>Habit</b>
                <span className="hp-addm__hint">Something to do or avoid</span>
              </span>
              <span className="hp-addm__chev" aria-hidden="true">
                <Icon name="cr" size={18} width={2} />
              </span>
            </button>
          </div>
        </>
      )}

      {editingLayout ? (
        <button
          ref={doneRef}
          type="button"
          className="hp-edit-done hp-tlt hp-press-btn"
          onClick={finishEditingLayout}
        >
          <Icon name="check" size={19} width={2.2} color="var(--bacc)" />
          Done
        </button>
      ) : (
        <button
          ref={fabRef}
          type="button"
          className={`hp-addb${fabOpen ? " is-open" : ""}`}
          aria-label={fabOpen ? "Close create menu" : "Create new"}
          aria-expanded={fabOpen}
          aria-haspopup="menu"
          onClick={() => setFabOpen((o) => !o)}
        >
          <Icon name="plus" size={26} width={2} />
        </button>
      )}

      <HabitEditorSheet
        open={addingHabit}
        habit={null}
        categories={categories}
        today={today}
        onClose={() => setAddingHabit(false)}
      />

      <RoutineEditorSheet
        open={editingRoutine !== null}
        category={editingRoutine?.category ?? null}
        habits={allHabits}
        onClose={() => setEditingRoutine(null)}
      />

      <JournalComposerSheet
        open={journalOpen}
        initialDay={effectiveSelectedDay}
        today={today}
        habits={allHabits}
        categories={categories}
        existingTags={
          dayJournalQuery.data?.tags ?? journalTagsQuery.data?.tags ?? []
        }
        onClose={() => setJournalOpen(false)}
      />
    </div>
  );
}
