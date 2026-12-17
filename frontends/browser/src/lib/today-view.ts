import type {
  Category,
  DayItem,
  DayView,
  Habit,
  HabitStats,
  RoutineIcon,
  ScorePoint,
  TileSize,
} from "./api";
import {
  addDays,
  daysBetween,
  describeWeekdays,
  parseDay,
  toDayString,
  weekdayIndex,
} from "./dates";
import { currentWeekdays, isFinished, isScheduled, isSuccess } from "./habits";
import {
  isPerfect,
  liveHabitStreak,
  streakBeforeTodayFromStats,
} from "./streak";
import {
  daysText,
  HABIT_ICON_CHOICES,
  type HpColorKey,
  HP_PALETTE,
  isHabitIcon,
  maskToDays,
  normalizeColor,
  paletteEntry,
  resolveRoutineIcon,
  routineAlertText,
  routineWeekdays,
} from "./hp-days";
import type { IconName } from "./icons";
import {
  currentRoutineIndex,
  habitCategoryIds,
  inDayOrder,
  minuteOf,
  routine,
} from "./routine";

export const MIN_WEEK_OFFSET = -53;
export const MAX_WEEK_OFFSET = 4;
export const EARLIEST_ALLOWED_DAY = "2000-01-01";

export const DAY_INITIALS = ["M", "T", "W", "T", "F", "S", "S"] as const;
export const DAY_NAMES = [
  "Monday",
  "Tuesday",
  "Wednesday",
  "Thursday",
  "Friday",
  "Saturday",
  "Sunday",
] as const;
export const MONTH_NAMES = [
  "January",
  "February",
  "March",
  "April",
  "May",
  "June",
  "July",
  "August",
  "September",
  "October",
  "November",
  "December",
] as const;

export interface ColorPair {
  color: string;
  tint: string;
}

/**
 * Habits Pen colour pairs for the backend's colour names: the design's nine
 * (lib/hp-days.ts, HP_PALETTE). Old grey routines were recoloured orange once
 * in migration 0012, so "gray" is now the design's real Gray (#525252).
 */
export const HP_COLORS: Record<string, ColorPair> = Object.fromEntries(
  HP_PALETTE.map((p) => [p.key, { color: p.color, tint: p.tint }]),
);

export function habitColorPair(colorName: string): ColorPair {
  const p = paletteEntry(colorName, "blue");
  return { color: p.color, tint: p.tint };
}

export function routineColorPair(colorName: string): ColorPair {
  const p = paletteEntry(colorName, "gray");
  return { color: p.color, tint: p.tint };
}

const CHECK_ICON_BY_COLOR: Record<HpColorKey, HabitIconName> = {
  orange: "run",
  aqua: "water",
  violet: "calm",
  blue: "book",
  green: "shield",
  magenta: "phone",
  yellow: "sun",
  red: "flame",
  gray: "leaf",
};

type HabitIconName = (typeof HABIT_ICON_CHOICES)[number]["name"];

/**
 * Habit's own saved icon, or (icon "") a deterministic one from kind and
 * colour. The automatic icon is always one of the 24 the editor offers, so the
 * editor can show it as picked (matches the phone's hpHabitIcon).
 */
export function habitIcon(
  habit: Pick<Habit, "kind" | "color" | "icon">,
): HabitIconName {
  if (isHabitIcon(habit.icon)) return habit.icon;
  const color = normalizeColor(habit.color, "blue");
  if (habit.kind === "percent") {
    return color === "yellow" ? "sun" : "book";
  }
  if (habit.kind === "avoid") {
    return color === "magenta" || color === "red" ? "phone" : "shield";
  }
  return CHECK_ICON_BY_COLOR[color];
}

/** Monday..Sunday YYYY-MM-DD strings for [today]'s week shifted by [weekOffset]. */
export function weekDates(today: string, weekOffset: number): string[] {
  const thisMonday = addDays(today, -weekdayIndex(today));
  const monday = addDays(thisMonday, weekOffset * 7);
  return Array.from({ length: 7 }, (_, i) => addDays(monday, i));
}

/** Exact week offset of [day] relative to [today]'s Monday-first week (unclamped). */
export function weekOffsetFor(today: string, day: string): number {
  const thisMonday = addDays(today, -weekdayIndex(today));
  const targetMonday = addDays(day, -weekdayIndex(day));
  return Math.round(daysBetween(thisMonday, targetMonday) / 7);
}

/**
 * Earliest reachable week offset on Today: covers at least MIN_WEEK_OFFSET (-53),
 * the earliest habit start_date, and any explicitly opened historical [selectedDay],
 * floored at EARLIEST_ALLOWED_DAY.
 */
export function minWeekOffsetFor(
  today: string,
  allHabits: readonly Pick<Habit, "start_date">[],
  selectedDay?: string,
): number {
  let earliest = addDays(today, MIN_WEEK_OFFSET * 7);
  for (const h of allHabits) {
    if (
      h.start_date &&
      h.start_date >= EARLIEST_ALLOWED_DAY &&
      h.start_date < earliest
    ) {
      earliest = h.start_date;
    }
  }
  if (
    selectedDay &&
    selectedDay >= EARLIEST_ALLOWED_DAY &&
    selectedDay < earliest
  ) {
    earliest = selectedDay;
  }
  if (earliest < EARLIEST_ALLOWED_DAY) earliest = EARLIEST_ALLOWED_DAY;
  return Math.min(MIN_WEEK_OFFSET, weekOffsetFor(today, earliest));
}

/** Read-only preview DayView for a future day computed from scheduled habits (no server mutation). */
export function buildFutureDayView(
  day: string,
  allHabits: readonly Habit[],
): DayView {
  const scheduled = allHabits.filter((h) => isScheduled(h, day));
  return {
    day,
    score: null,
    due: scheduled.length,
    done: 0,
    complete: 0,
    logged: 0,
    is_perfect: false,
    note: "",
    items: scheduled.map((habit) => ({ habit, entry: null })),
  };
}

export function weekLabel(weekOffset: number): string {
  if (weekOffset === 0) return "This week";
  if (weekOffset === -1) return "Last week";
  if (weekOffset === 1) return "Next week";
  if (weekOffset < 0) return `${-weekOffset} weeks ago`;
  return `In ${weekOffset} weeks`;
}

export function shortMonthDay(day: string, includeYear = false): string {
  const date = parseDay(day);
  const base = `${MONTH_NAMES[date.getMonth()].slice(0, 3)} ${date.getDate()}`;
  return includeYear ? `${base}, ${date.getFullYear()}` : base;
}

export function longWeekdayMonthDay(day: string, today?: string): string {
  const date = parseDay(day);
  const wd = weekdayIndex(day);
  const base = `${DAY_NAMES[wd]}, ${MONTH_NAMES[date.getMonth()]} ${date.getDate()}`;
  if (today && date.getFullYear() !== parseDay(today).getFullYear()) {
    return `${base}, ${date.getFullYear()}`;
  }
  return base;
}

export function weekRangeText(
  firstDay: string,
  lastDay: string,
  today?: string,
): string {
  const firstYear = parseDay(firstDay).getFullYear();
  const lastYear = parseDay(lastDay).getFullYear();
  const curYear = today ? parseDay(today).getFullYear() : firstYear;
  if (firstYear !== lastYear) {
    return `${shortMonthDay(firstDay, true)} – ${shortMonthDay(lastDay, true)}`;
  }
  if (firstYear !== curYear) {
    return `${shortMonthDay(firstDay)} – ${shortMonthDay(lastDay, true)}`;
  }
  return `${shortMonthDay(firstDay)} – ${shortMonthDay(lastDay)}`;
}

export function weekdayName(day: string): string {
  return DAY_NAMES[weekdayIndex(day)];
}

/** Short month name for the Today header (e.g. "Dec" for "2026-12-08"). */
export function shortMonthName(day: string): string {
  return MONTH_NAMES[parseDay(day).getMonth()].slice(0, 3);
}

/** Full month + year label for the collapsible month calendar (e.g. "December 2026"). */
export function monthYearLabel(year: number, monthIndex: number): string {
  const date = new Date(year, monthIndex, 1);
  return `${MONTH_NAMES[date.getMonth()]} ${date.getFullYear()}`;
}

/**
 * Earliest reachable { year, month } (0-indexed month) in Today's month calendar:
 * at least 11 months before [today]'s month, expanding dynamically to cover the
 * earliest habit start_date and any explicitly opened historical [selectedDay],
 * floored at EARLIEST_ALLOWED_DAY (2000-01).
 */
export function earliestMonthFor(
  today: string,
  allHabits: readonly Pick<Habit, "start_date">[],
  selectedDay?: string,
): { year: number; month: number } {
  const todayDate = parseDay(today);
  const elevenMonthsBack = new Date(
    todayDate.getFullYear(),
    todayDate.getMonth() - 11,
    1,
  );
  let earliest = toDayString(elevenMonthsBack);
  for (const h of allHabits) {
    if (
      h.start_date &&
      h.start_date >= EARLIEST_ALLOWED_DAY &&
      h.start_date < earliest
    ) {
      earliest = h.start_date;
    }
  }
  if (
    selectedDay &&
    selectedDay >= EARLIEST_ALLOWED_DAY &&
    selectedDay < earliest
  ) {
    earliest = selectedDay;
  }
  if (earliest < EARLIEST_ALLOWED_DAY) earliest = EARLIEST_ALLOWED_DAY;
  const d = parseDay(earliest);
  return { year: d.getFullYear(), month: d.getMonth() };
}

/** Monday-first grid cells for a calendar month: leading nulls + "YYYY-MM-DD" strings. */
export function monthCalendarCells(
  year: number,
  monthIndex: number,
): (string | null)[] {
  const first = new Date(year, monthIndex, 1);
  const offset = (first.getDay() + 6) % 7;
  const daysInMonth = new Date(year, monthIndex + 1, 0).getDate();
  const cells: (string | null)[] = Array.from({ length: offset }, () => null);
  for (let d = 1; d <= daysInMonth; d++) {
    cells.push(toDayString(new Date(year, monthIndex, d)));
  }
  return cells;
}

/** Format "HH:MM" (24h) into { time: "6:30", ampm: "AM" }; null -> { time: "Any", ampm: "" }. */
export function formatRoutineClock(startTime: string | null): {
  time: string;
  ampm: string;
} {
  if (!startTime || !/^\d\d:\d\d$/.test(startTime)) {
    return { time: "Any", ampm: "" };
  }
  const h24 = Number(startTime.slice(0, 2));
  const m = startTime.slice(3, 5);
  const ampm = h24 >= 12 ? "PM" : "AM";
  const h12 = h24 % 12 === 0 ? 12 : h24 % 12;
  return { time: `${h12}:${m}`, ampm };
}

/** Format a positive minute delta as "in 1 h 10 m" or "in 25 m" or "in 2 h". */
export function formatCountdown(minutesAhead: number): string {
  if (minutesAhead <= 0) return "now";
  const h = Math.floor(minutesAhead / 60);
  const m = minutesAhead % 60;
  if (h > 0 && m > 0) return `in ${h} h ${m} m`;
  if (h > 0) return `in ${h} h`;
  return `in ${m} m`;
}

/** Format a positive minute delta for Snap Card status pills: "Starts in 58 min" / "Starts in 2 h 10 min". */
export function formatStartsIn(minutesAhead: number): string {
  if (minutesAhead <= 0) return "Now";
  const h = Math.floor(minutesAhead / 60);
  const m = minutesAhead % 60;
  if (h > 0 && m > 0) return `Starts in ${h} h ${m} min`;
  if (h > 0) return `Starts in ${h} h`;
  return `Starts in ${m} min`;
}

/**
 * Duration between a routine's start_time and optional end_time ("4 h", "1 h 30 m", "45 m").
 * Overnight ranges (end_time < start_time) wrap across midnight. Returns null when either is unset
 * or equal (U8: never invent a duration when end_time is null).
 */
export function formatRoutineDuration(
  startTime: string | null | undefined,
  endTime: string | null | undefined,
): string | null {
  const s = minuteOf(startTime);
  const e = minuteOf(endTime);
  if (s === null || e === null) return null;
  const diff = e > s ? e - s : e < s ? e + 1440 - s : 0;
  if (diff <= 0) return null;
  const h = Math.floor(diff / 60);
  const m = diff % 60;
  if (h > 0 && m > 0) return `${h} h ${m} m`;
  if (h > 0) return `${h} h`;
  return `${m} m`;
}

export interface TodayRoutineHabitItem {
  id: string;
  habit: Habit;
  name: string;
  kind: Habit["kind"];
  colorLight: string;
  colorDark: string;
  /** The habit's own icon (or its automatic one), shown at the row's start. */
  icon: HabitIconName;
  value: number;
  logged: boolean;
  /** True when fully done on this day (Check ticked, Avoid Clean, Percent 100%). */
  done: boolean;
}

export interface TodayRoutineCard {
  id: string;
  category: Category;
  name: string;
  icon: Exclude<RoutineIcon, "">;
  hasTime: boolean;
  time: string;
  ampm: string;
  endTime: string | null;
  endAmpm: string;
  duration: string | null;
  days: string;
  /** Sound and vibration display names when the routine rings; null when untimed or muted. */
  soundName: string | null;
  vibeName: string | null;
  color: string;
  colorLight: string;
  colorDark: string;
  tint: string;
  state: "done" | "next" | "later";
  pillKind: "done" | "next" | "left" | "later";
  pillText: string;
  status: string;
  /**
   * Whether the routine actually rings that day: a start time, at least one
   * ringing weekday and at least one habit due.
   */
  rings: boolean;
  /** Icons of the first habits due that day (at most 5); empty when none are due. */
  habits: IconName[];
  /** The names that go with [habits], for accessible labels and tooltips. */
  habitLabels: string[];
  /** How many habits are due in it that day (all of them, not just the icons shown). */
  habitCount: number;
  /** The names of the routine's habits (due that day, or all of them). */
  habitNames: string[];
  /** Interactive habit rows shown when the Snap Card is opened. */
  items: TodayRoutineHabitItem[];
  /** Its habits due that day, how many are finished (`isFinished`), and how many are fully done (value >= 100). */
  total: number;
  finished: number;
  doneCount: number;
  allDone: boolean;
}

/**
 * Build the Routine Snap Cards from the user's categories and the day's items,
 * using the shared `routine()` rules (lib/routine.ts) for Now / Next / Done order.
 */
/**
 * The card the "Current" button slides to on today: the routine whose time it
 * is (currentRoutineIndex, shared with the phone), else the featured card,
 * else the first. Null when there are no cards. Mirrors the phone's
 * todayCurrentRoutine.
 */
export function todayCurrentRoutine(
  routines: TodayRoutineCard[],
  minute: number,
): number | null {
  if (routines.length === 0) return null;
  const byTime = currentRoutineIndex(
    routines.map((r) => r.category),
    minute,
    new Set(routines.filter((r) => r.total > 0).map((r) => r.id)),
  );
  if (byTime !== null) return byTime;
  const featured = routines.findIndex((r) => r.state === "next");
  return featured >= 0 ? featured : 0;
}

export function buildTodayRoutines(
  items: DayItem[],
  categories: Category[],
  allHabits: Habit[],
  minute: number | null,
  isFuture = false,
): TodayRoutineCard[] {
  const stops = routine(items, categories, minute);
  const stopByCat = new Map(
    stops.filter((s) => s.category !== null).map((s) => [s.category!.id, s]),
  );

  // Show categories in timeline order (timed first, then untimed), including
  // newly created routines that don't have habits due today yet.
  const ordered = inDayOrder(categories);
  const habitsByCat = new Map<string, Habit[]>();
  for (const h of allHabits) {
    if (h.archived_on) continue;
    for (const cid of habitCategoryIds(h)) {
      const list = habitsByCat.get(cid) ?? [];
      list.push(h);
      habitsByCat.set(cid, list);
    }
  }

  return ordered.map((category) => {
    const stop = stopByCat.get(category.id);
    const catHabits = habitsByCat.get(category.id) ?? [];
    const displayHabits = stop ? stop.items.map((it) => it.habit) : catHabits;
    const hasTime = minuteOf(category.start_time) !== null;
    const rMask = routineWeekdays(category);
    const rings = hasTime && rMask > 0;
    const unionMask = displayHabits.reduce(
      (mask, h) => mask | currentWeekdays(h),
      0,
    );
    const days = hasTime
      ? daysText(maskToDays(rMask))
      : unionMask > 0
        ? describeWeekdays(unionMask)
        : "No habits yet";
    // "Silent · Banner only" / "Chime · No vibration" (routineAlertText).
    const [soundName, vibeName] = rings
      ? routineAlertText(category.sound, category.vibration).split(" · ")
      : [null, null];
    const { time, ampm } = formatRoutineClock(category.start_time);
    const hasEnd = hasTime && minuteOf(category.end_time) !== null;
    const endClock = hasEnd
      ? formatRoutineClock(category.end_time ?? null)
      : null;
    const duration = hasEnd
      ? formatRoutineDuration(category.start_time, category.end_time)
      : null;
    const pal = paletteEntry(category.color, "gray");
    const icon = resolveRoutineIcon(category.icon, category.start_time);

    const cardItems: TodayRoutineHabitItem[] = (stop?.items ?? []).map((it) => {
      const hPal = paletteEntry(it.habit.color, "blue");
      const value = it.entry?.value ?? 0;
      const logged = it.entry !== null;
      return {
        id: it.habit.id,
        habit: it.habit,
        name: it.habit.name,
        kind: it.habit.kind,
        colorLight: hPal.light,
        colorDark: hPal.dark,
        icon: habitIcon(it.habit),
        value,
        logged,
        done: value >= 100,
      };
    });
    const total = cardItems.length;
    const doneCount = cardItems.filter((it) => it.done).length;
    const allDone = !isFuture && total > 0 && doneCount === total;

    let state: "done" | "next" | "later" = "later";
    let pillKind: "done" | "next" | "left" | "later" = "later";
    let pillText = isFuture ? "No habits planned" : "No habits due";

    if (stop && total > 0) {
      const left = total - doneCount;
      if (isFuture) {
        state = "later";
        pillKind = "later";
        pillText = `${total} ${total === 1 ? "habit" : "habits"} planned`;
      } else if (allDone) {
        state = "done";
        pillKind = "done";
        pillText = "Done";
      } else if (stop.featured) {
        state = "next";
        pillKind = "next";
        const startMin = minuteOf(category.start_time);
        if (minute !== null && startMin !== null && startMin > minute) {
          pillText = formatStartsIn(startMin - minute);
        } else {
          pillText = `${left} left`;
        }
      } else if (stop.passed) {
        state = "later";
        pillKind = "left";
        pillText = `${left} left`;
      } else {
        state = "later";
        pillKind = "later";
        pillText = "Later";
      }
    }

    // Only habits due that day show as icons: a routine with "No habits due"
    // never shows its other habits as if they were waiting.
    const dueHabits = stop ? displayHabits : [];
    return {
      id: category.id,
      category,
      name: category.name,
      icon,
      hasTime,
      time,
      ampm,
      endTime: endClock ? endClock.time : null,
      endAmpm: endClock ? endClock.ampm : "",
      duration,
      days,
      soundName,
      vibeName,
      color: pal.color,
      colorLight: pal.light,
      colorDark: pal.dark,
      tint: pal.tint,
      state,
      pillKind,
      pillText,
      status: pillText,
      rings: rings && dueHabits.length > 0,
      habits: dueHabits.slice(0, 5).map((h) => habitIcon(h)),
      habitLabels: dueHabits.slice(0, 5).map((h) => h.name),
      habitCount: dueHabits.length,
      habitNames: displayHabits.map((h) => h.name),
      items: cardItems,
      total,
      finished: stop?.finished ?? 0,
      doneCount,
      allDone,
    };
  });
}

export interface TodayHabitTile {
  id: string;
  habit: Habit;
  name: string;
  icon: IconName;
  color: string;
  colorLight: string;
  colorDark: string;
  tint: string;
  /** The palette's deeper shade, for small text on [tint] (4.5:1 or more). */
  deep: string;
  filled: boolean;
  kind: Habit["kind"];
  weight: number;
  /** 0..100 integer value (0 when unlogged) */
  value: number;
  /** Whether an entry has been explicitly logged on this day */
  logged: boolean;
  /** True when fully completed (value >= 100) */
  complete: boolean;
  tileSize: TileSize;
  /** Live streak count shown next to 🔥 on the Today tile. */
  streak: number;
  /** Whether 🔥 is lit (completed today, or completed on a past day). */
  streakLit: boolean;
  meta: string;
  wideMeta: string;
  /** 7-day Mon..Sun completion flags for check habits */
  week?: (0 | 1)[];
}

const LOWERCASE_SCHEDULES = new Set(["Every day", "Weekdays", "Weekends"]);

/** Lowercase generic phrases after " · " while keeping weekday names capitalized. */
function inlineSchedule(scheduleText: string): string {
  return LOWERCASE_SCHEDULES.has(scheduleText)
    ? scheduleText.toLowerCase()
    : scheduleText;
}

export function buildTodayHabitTiles(
  view: DayView,
  statsByHabit: Map<string, HabitStats>,
  weekViews: (DayView | undefined)[],
  /** The real today: an unlogged today is not yet a day of the week's tally. */
  today: string = view.day,
  /** Optional map of habit id -> streak up to yesterday (keeps optimistic Today ticks exact). */
  streakBeforeTodayByHabit?: Map<string, number>,
): TodayHabitTile[] {
  return view.items.map((item) => {
    const { habit, entry } = item;
    const pal = paletteEntry(habit.color, "blue");
    const color = pal.color;
    const tint = pal.tint;
    const value = entry?.value ?? 0;
    const logged = entry !== null;
    const complete = value >= 100;
    const stats = statsByHabit.get(habit.id);
    const serverStreak = stats?.current_streak ?? 0;
    const best = stats?.best_streak ?? 0;
    const scheduleText = describeWeekdays(currentWeekdays(habit));

    let streakCount: number;
    let streakLit: boolean;
    if (view.day === today) {
      const base =
        streakBeforeTodayByHabit?.get(habit.id) ??
        streakBeforeTodayFromStats(
          serverStreak,
          habit.kind,
          logged,
          entry?.value ?? null,
        );
      const live = liveHabitStreak(base, habit.kind, logged, value);
      streakCount = live.count;
      streakLit = live.lit;
    } else if (view.day < today) {
      const slipped = habit.kind === "avoid" && logged && value === 0;
      streakCount = slipped ? 0 : serverStreak;
      streakLit = habit.kind === "percent" ? logged && value > 0 : complete;
    } else {
      streakCount = serverStreak;
      streakLit = false;
    }

    let week: (0 | 1)[] | undefined;
    let cleanThisWeek = 0;
    let loggedOrPastDays = 0;
    if (habit.kind === "check" || habit.kind === "avoid") {
      const flags: (0 | 1)[] = weekViews.map((wv) => {
        if (!wv) return 0;
        const found = wv.items.find((it) => it.habit.id === habit.id);
        if (!found) return 0;
        // Today counts once it is logged; until then it is still open.
        if (wv.day >= today && found.entry === null) return 0;
        loggedOrPastDays++;
        const ok = isSuccess(habit.kind, found.entry?.value);
        if (ok) cleanThisWeek++;
        return ok ? 1 : 0;
      });
      if (habit.kind === "check") week = flags;
    }

    let meta = "";
    let wideMeta = scheduleText;
    if (habit.kind === "check") {
      meta = serverStreak > 0 ? `${serverStreak}-day streak` : scheduleText;
      const lead =
        serverStreak > 0 ? `${serverStreak}-day streak` : habit.description;
      wideMeta = lead
        ? `${lead} · ${inlineSchedule(scheduleText)}`
        : scheduleText;
    } else if (habit.kind === "avoid") {
      meta =
        serverStreak > 0
          ? `${serverStreak} ${serverStreak === 1 ? "day" : "days"} clean`
          : "";
      if (serverStreak > 0 && best > 0) {
        wideMeta = `${serverStreak} ${serverStreak === 1 ? "day" : "days"} clean · best ${best}`;
      } else if (loggedOrPastDays > 0) {
        wideMeta = `${cleanThisWeek} of ${loggedOrPastDays} clean this week`;
      } else if (view.day === today) {
        wideMeta = "Ready for today";
      } else {
        wideMeta = scheduleText;
      }
    } else {
      // percent
      meta = "";
      wideMeta = habit.description
        ? `${habit.description} · ${inlineSchedule(scheduleText)}`
        : scheduleText;
    }

    return {
      id: habit.id,
      habit,
      name: habit.name,
      icon: habitIcon(habit),
      color,
      colorLight: pal.light,
      colorDark: pal.dark,
      tint,
      deep: pal.deep,
      // Completed check or clean avoid habits render as tinted/active tiles;
      // incomplete or percentage habits render on the base tile surface.
      filled: habit.kind !== "percent" && complete,
      kind: habit.kind,
      weight: habit.weight,
      value,
      logged,
      complete,
      tileSize: habit.tile_size === "wide" ? "wide" : "compact",
      streak: streakCount,
      streakLit,
      meta,
      wideMeta,
      week,
    };
  });
}

export interface WeekBarData {
  day: string;
  initial: string;
  dateNum: number;
  isFuture: boolean;
  isToday: boolean;
  /** Exact score 0..100 from server/shared rules, or null when nothing due or future */
  exactScore: number | null;
  /** Rounded integer 0..100 for display & bar height */
  displayScore: number;
  /** True only when exactScore === 100 (never 99.6 rounded up) */
  perfect: boolean;
  due: number;
  complete: number;
  /** Accessible label: "Sunday November 15, score 60%, today" */
  ariaLabel: string;
}

export function buildWeekBars(
  days: string[],
  today: string,
  scoresByDay: Map<string, ScorePoint>,
  selectedDayView: DayView | undefined,
  allHabits: Habit[],
): WeekBarData[] {
  return days.map((day, i) => {
    const isFuture = day > today;
    const isToday = day === today;
    const date = parseDay(day);
    const live = selectedDayView?.day === day ? selectedDayView : undefined;
    const point = scoresByDay.get(day);

    let exactScore: number | null = null;
    let due = 0;
    let complete = 0;
    let perfect = false;

    if (isFuture) {
      due = allHabits.filter((h) => isScheduled(h, day)).length;
    } else if (live) {
      exactScore = live.score;
      due = live.due;
      complete = live.complete;
      perfect = isPerfect(live);
    } else if (point) {
      exactScore = point.score;
      due = point.due;
      complete = point.complete;
      perfect = isPerfect(point);
    }

    const displayScore =
      isFuture || exactScore === null ? 0 : Math.round(exactScore);

    const todayYear = parseDay(today).getFullYear();
    const yearSuffix =
      date.getFullYear() !== todayYear ? `, ${date.getFullYear()}` : "";
    const ariaLabel = `${DAY_NAMES[i]} ${MONTH_NAMES[date.getMonth()]} ${date.getDate()}${yearSuffix}${
      isFuture ? ", planned" : `, score ${displayScore}%`
    }${perfect ? ", perfect day" : ""}${isToday ? ", today" : ""}`;

    return {
      day,
      initial: DAY_INITIALS[i],
      dateNum: date.getDate(),
      isFuture,
      isToday,
      exactScore,
      displayScore,
      perfect,
      due,
      complete,
      ariaLabel,
    };
  });
}

/** Average score across past/today days in the week that had habits due. */
export function weekAverage(bars: WeekBarData[]): number | null {
  const scored = bars.filter((b) => !b.isFuture && b.exactScore !== null);
  if (scored.length === 0) return null;
  const sum = scored.reduce((acc, b) => acc + (b.exactScore ?? 0), 0);
  return Math.round(sum / scored.length);
}

/** Count of finished habits on a day (matches isFinished). */
export function countComplete(view: DayView | undefined): number {
  if (!view) return 0;
  return view.items.filter((it) => (it.entry?.value ?? 0) >= 100).length;
}

export function countFinished(view: DayView | undefined): number {
  if (!view) return 0;
  return view.items.filter((it) => isFinished(it.habit.kind, it.entry?.value))
    .length;
}

export interface TimelineRow {
  id: string;
  time: string;
  ampm: string;
  name: string;
  /** The line under the name: "Every day · Sunrise · Heartbeat" (or habit names if untimed). */
  detail: string;
  color: string;
  tint: string;
  /** "next" draws the colour dot solid; the others use the tint. */
  state: TodayRoutineCard["state"];
  status: string;
}

/**
 * "Today's timeline" (ultra-wide): one row per routine in day order. On
 * today the status is the carousel's ("Done · 2 of 2", "Now · 1 of 3",
 * "Next · in 1 h 10 m", "1 left", "Later today"); on another day there is no
 * Now or Next, so it says how the day went ("1 of 2 done").
 */
export function timelineRows(
  cards: readonly TodayRoutineCard[],
  isToday: boolean,
  isFuture = false,
): TimelineRow[] {
  return cards.map((card) => {
    const detail =
      card.soundName && card.vibeName
        ? `${card.days} · ${card.soundName} · ${card.vibeName}`
        : card.category.start_time !== null
          ? `${card.days} · Muted`
          : card.habitNames.length
            ? card.habitNames.join(", ")
            : "No habits yet";
    return {
      id: card.id,
      time: card.time,
      ampm: card.ampm,
      name: card.name,
      detail,
      color: card.color,
      tint: card.tint,
      state: isToday ? card.state : "later",
      status: isToday
        ? card.status
        : isFuture
          ? card.total > 0
            ? `${card.total} planned`
            : "No habits planned"
          : card.total > 0
            ? `${card.finished} of ${card.total} done`
            : "No habits due",
    };
  });
}

export interface DaySummary {
  /** Habits finished at 100% (checked, clean, or a percentage at 100). */
  done: number;
  /** Percentage habits started but not finished. */
  inProgress: number;
  /** Avoid habits logged as a slip (value 0): finished for the day, never "to go". */
  slipped: number;
  /** Everything else: "to go" today, "missed" on a past day, "planned" ahead. */
  left: number;
  /** Habits on the day. */
  total: number;
  /** The one status line under the week strip, e.g. "3 done · 1 in progress · 1 slipped · 1 to go". */
  text: string;
}

/**
 * Today's single status summary (D1, D4): one helper for every count on the
 * screen, so the week card, the banner and screen readers can never disagree.
 * A slipped Avoid habit counts as slipped (it is finished for the day, as the
 * routine card's Done says), never as to go. On a past day the rest were
 * missed (the owner's choice, 26 November 2026); on a future day they are
 * planned.
 */
export function daySummary(
  tiles: readonly Pick<
    TodayHabitTile,
    "complete" | "value" | "kind" | "logged"
  >[],
  when: "past" | "today" | "future",
): DaySummary {
  const total = tiles.length;
  if (when === "future") {
    return {
      done: 0,
      inProgress: 0,
      slipped: 0,
      left: total,
      total,
      text: total ? `${total} planned` : "",
    };
  }
  const done = tiles.filter((t) => t.complete).length;
  const inProgress = tiles.filter(
    (t) => !t.complete && t.kind === "percent" && t.value > 0,
  ).length;
  const slipped = tiles.filter(
    (t) => t.kind === "avoid" && t.logged && t.value === 0,
  ).length;
  const left = total - done - inProgress - slipped;
  let text = "";
  if (total > 0) {
    if (done === total) {
      text = `All ${total} done`;
    } else {
      const parts = [`${done} done`];
      if (inProgress) parts.push(`${inProgress} in progress`);
      if (slipped) parts.push(`${slipped} slipped`);
      if (left) parts.push(`${left} ${when === "past" ? "missed" : "to go"}`);
      text = parts.join(" · ");
    }
  }
  return { done, inProgress, slipped, left, total, text };
}
