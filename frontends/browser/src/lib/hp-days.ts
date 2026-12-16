// Shared words, icons, and colours of the Habits Pen design (the handoff's
// lib/habits-data.ts helpers): weekday names (Monday first), how a set of days
// and a time of day read, the 24 habit icons, and the nine habit colours.

import type {
  Category,
  HabitIcon,
  Kind,
  RoutineIcon,
  RoutineSound,
  RoutineVibration,
} from "./api";

export const DAY_SHORT = ["M", "T", "W", "T", "F", "S", "S"] as const;
export const DAY_LONG = [
  "Monday",
  "Tuesday",
  "Wednesday",
  "Thursday",
  "Friday",
  "Saturday",
  "Sunday",
] as const;
const DAY_3 = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"] as const;

/** Monday-first flags (1 = on) as words: "Every day", "Weekdays", "Mon, Wed", "4 days a week". */
export function daysText(days: readonly number[]): string {
  const n = days.filter(Boolean).length;
  if (n === 7) return "Every day";
  if (n === 0) return "No days";
  if (n === 5 && days.slice(0, 5).every(Boolean)) return "Weekdays";
  if (n === 2 && days[5] && days[6]) return "Weekends";
  if (n <= 3)
    return days
      .map((on, i) => (on ? DAY_3[i] : ""))
      .filter(Boolean)
      .join(", ");
  return `${n} days a week`;
}

/** Server weekday bitmask (bit 0 = Monday .. bit 6 = Sunday) -> Monday-first 0/1 flags. */
export function maskToDays(mask: number): number[] {
  return Array.from({ length: 7 }, (_, i) => (((mask >> i) & 1) === 1 ? 1 : 0));
}

/** Monday-first 0/1 flags -> server weekday bitmask (1..127, or 0 if none). */
export function daysToMask(days: readonly number[]): number {
  return days.reduce((mask, on, i) => (on ? mask | (1 << i) : mask), 0);
}

/** Minutes after midnight as a 12-hour clock: 390 -> { clock: "6:30", ampm: "AM" }. */
export function clockOf(mins: number): { clock: string; ampm: "AM" | "PM" } {
  const wrapped = ((mins % 1440) + 1440) % 1440;
  const h = Math.floor(wrapped / 60);
  const m = wrapped % 60;
  return {
    clock: `${((h + 11) % 12) + 1}:${m < 10 ? "0" : ""}${m}`,
    ampm: h < 12 ? "AM" : "PM",
  };
}

/** Minutes after midnight as "6:30 AM". */
export function timeText(mins: number): string {
  const c = clockOf(mins);
  return `${c.clock} ${c.ampm}`;
}

/** Minutes after midnight as 24-hour "HH:MM" for the API. */
export function minsToClock(mins: number): string {
  const wrapped = ((mins % 1440) + 1440) % 1440;
  const h = Math.floor(wrapped / 60);
  const m = wrapped % 60;
  return `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}`;
}

/** 24-hour "HH:MM" from the API -> minutes after midnight, or null. */
export function clockToMins(time: string | null | undefined): number | null {
  if (!time || !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) return null;
  return Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
}

/**
 * The app's nine habit colours (SPEC-tokens-and-icons.md §3): dual Light
 * (`light` / `--hcl`, mirrored on `color` for legacy callers) and Dark
 * (`dark` / `--hcd`, used on Dark, Black, and Liquid Glass) hex pairs, plus
 * soft light `tint` and deeper small-text shade `deep`. "red" is a berry red,
 * keeping true error red apart for destructive actions.
 */
export const HP_PALETTE = [
  {
    key: "blue",
    name: "Blue",
    light: "#1D4ED8",
    dark: "#60A5FA",
    color: "#1D4ED8",
    tint: "#D6DFF8",
    deep: "#1E40AF",
  },
  {
    key: "orange",
    name: "Orange",
    light: "#C2410C",
    dark: "#FB923C",
    color: "#C2410C",
    tint: "#F4DDD3",
    deep: "#9A3412",
  },
  {
    key: "aqua",
    name: "Aqua",
    light: "#0E7490",
    dark: "#22D3EE",
    color: "#0E7490",
    tint: "#D4E6EB",
    deep: "#155E75",
  },
  {
    key: "yellow",
    name: "Yellow",
    light: "#B45309",
    dark: "#FBBF24",
    color: "#B45309",
    tint: "#F2E6C9",
    deep: "#854D0E",
  },
  {
    key: "magenta",
    name: "Magenta",
    light: "#BE185D",
    dark: "#F472B6",
    color: "#BE185D",
    tint: "#F3D5E2",
    deep: "#9D174D",
  },
  {
    key: "green",
    name: "Green",
    light: "#15803D",
    dark: "#4ADE80",
    color: "#15803D",
    tint: "#D5E8DC",
    deep: "#166534",
  },
  {
    key: "violet",
    name: "Violet",
    light: "#7C3AED",
    dark: "#A78BFA",
    color: "#7C3AED",
    tint: "#E5D8F8",
    deep: "#5B21B6",
  },
  {
    key: "red",
    name: "Red",
    light: "#9F1239",
    dark: "#FB7185",
    color: "#9F1239",
    tint: "#F2D4DA",
    deep: "#881337",
  },
  {
    key: "gray",
    name: "Gray",
    light: "#52525B",
    dark: "#A1A1AA",
    color: "#52525B",
    tint: "#E4E4E7",
    deep: "#404040",
  },
] as const;

/** Journal mood colours (SPEC-tokens-and-icons.md §3). */
export const JOURNAL_MOOD_COLORS = {
  great: "#15803D",
  good: "#0E7490",
  okay: "#A16207",
  low: "#6D28D9",
  rough: "#B91C1C",
} as const;

/** A disabled button: grey fill, text at 6.2:1 (never faded with opacity). */
export const DISABLED_TEXT = "#525252";
export const DISABLED_BG = "#E4E4E7";

export type HpColorKey = (typeof HP_PALETTE)[number]["key"];
export type HpPaletteEntry = (typeof HP_PALETTE)[number];

const PALETTE_BY_KEY = new Map<string, HpPaletteEntry>(
  HP_PALETTE.map((entry) => [entry.key, entry]),
);

const LEGACY_COLOR_MAP: Record<string, HpColorKey> = {
  sky: "aqua",
  teal: "aqua",
  cyan: "aqua",
  purple: "violet",
  indigo: "violet",
  pink: "magenta",
  rose: "red",
  amber: "yellow",
  gold: "yellow",
  emerald: "green",
  lime: "green",
  grey: "gray",
  slate: "gray",
  zinc: "gray",
  neutral: "gray",
};

/** Maps any stored backend colour name onto one of the nine HP_PALETTE keys. */
export function normalizeColor(
  name: string | null | undefined,
  fallback: HpColorKey = "blue",
): HpColorKey {
  if (!name) return fallback;
  const lower = name.toLowerCase();
  if (PALETTE_BY_KEY.has(lower)) return lower as HpColorKey;
  return LEGACY_COLOR_MAP[lower] ?? fallback;
}

/** Palette entry ({ key, name, color, tint }) for any stored backend colour name. */
export function paletteEntry(
  name: string | null | undefined,
  fallback: HpColorKey = "blue",
): HpPaletteEntry {
  return PALETTE_BY_KEY.get(normalizeColor(name, fallback))!;
}

/**
 * The 81 icons the habit editor offers, in its groups (shared/habit-icons.json,
 * backend/app/models.py HABIT_ICONS and the phone's hpHabitIconGroups).
 */
export const HABIT_ICON_GROUPS: readonly {
  name: string;
  icons: readonly { name: Exclude<HabitIcon, "">; label: string }[];
}[] = [
  {
    name: "Health",
    icons: [
      { name: "heart", label: "Heart" },
      { name: "water", label: "Water" },
      { name: "pill", label: "Medicine" },
      { name: "bed", label: "Sleep" },
      { name: "alarm", label: "Wake up" },
      { name: "tooth", label: "Teeth" },
      { name: "eye", label: "Eyes" },
      { name: "scale", label: "Weight" },
      { name: "bath", label: "Bath" },
    ],
  },
  {
    name: "Fitness",
    icons: [
      { name: "run", label: "Running" },
      { name: "walk", label: "Walking" },
      { name: "dumbbell", label: "Workout" },
      { name: "bike", label: "Cycling" },
      { name: "swim", label: "Swimming" },
      { name: "stretch", label: "Stretching" },
      { name: "ball", label: "Sports" },
      { name: "hike", label: "Hiking" },
      { name: "timer", label: "Timer" },
      { name: "flame", label: "Flame" },
    ],
  },
  {
    name: "Mind",
    icons: [
      { name: "calm", label: "Breathing" },
      { name: "prayer", label: "Prayer" },
      { name: "smile", label: "Mood" },
      { name: "journal", label: "Journal" },
      { name: "target", label: "Goal" },
      { name: "hourglass", label: "Patience" },
      { name: "star", label: "Star" },
    ],
  },
  {
    name: "Food & drink",
    icons: [
      { name: "utensils", label: "Meal" },
      { name: "coffee", label: "Cup" },
      { name: "fruit", label: "Fruit" },
      { name: "veggies", label: "Veggies" },
      { name: "salad", label: "Salad" },
      { name: "drink", label: "Drink" },
      { name: "cooking", label: "Cooking" },
    ],
  },
  {
    name: "Learning & work",
    icons: [
      { name: "book", label: "Book" },
      { name: "graduation", label: "Study" },
      { name: "pencil", label: "Pen" },
      { name: "laptop", label: "Laptop" },
      { name: "briefcase", label: "Work" },
      { name: "lightbulb", label: "Idea" },
      { name: "code", label: "Code" },
      { name: "checklist", label: "To-do" },
      { name: "calendar", label: "Plan" },
      { name: "mail", label: "Email" },
    ],
  },
  {
    name: "Home",
    icons: [
      { name: "house", label: "Home" },
      { name: "broom", label: "Cleaning" },
      { name: "laundry", label: "Laundry" },
      { name: "dishes", label: "Dishes" },
      { name: "plant", label: "Plants" },
      { name: "trash", label: "Bins" },
      { name: "groceries", label: "Groceries" },
    ],
  },
  {
    name: "Money",
    icons: [
      { name: "wallet", label: "Money" },
      { name: "savings", label: "Savings" },
      { name: "card", label: "Spending" },
      { name: "budget", label: "Budget" },
      { name: "investing", label: "Investing" },
      { name: "shopping", label: "Shopping" },
    ],
  },
  {
    name: "People",
    icons: [
      { name: "phone", label: "Phone" },
      { name: "friends", label: "Friends" },
      { name: "chat", label: "Message" },
      { name: "gift", label: "Gift" },
      { name: "pet", label: "Pet" },
    ],
  },
  {
    name: "Hobbies",
    icons: [
      { name: "music", label: "Music" },
      { name: "headphones", label: "Listening" },
      { name: "mic", label: "Singing" },
      { name: "camera", label: "Photos" },
      { name: "art", label: "Art" },
      { name: "games", label: "Games" },
      { name: "movies", label: "Movies" },
    ],
  },
  {
    name: "Outdoors",
    icons: [
      { name: "sun", label: "Sun" },
      { name: "sunrise", label: "Sunrise" },
      { name: "moon", label: "Moon" },
      { name: "leaf", label: "Leaf" },
      { name: "tree", label: "Nature" },
      { name: "globe", label: "Travel" },
      { name: "car", label: "Driving" },
    ],
  },
  {
    name: "Cut back",
    icons: [
      { name: "shield", label: "Shield" },
      { name: "ban", label: "Stop" },
      { name: "smoking", label: "Smoking" },
      { name: "alcohol", label: "Alcohol" },
      { name: "sweets", label: "Sweets" },
      { name: "tv", label: "TV" },
    ],
  },
];

/** Every habit icon, group by group. */
export const HABIT_ICON_CHOICES: readonly {
  name: Exclude<HabitIcon, "">;
  label: string;
}[] = HABIT_ICON_GROUPS.flatMap((g) => g.icons);

const HABIT_ICON_SET = new Set<string>(HABIT_ICON_CHOICES.map((c) => c.name));

export function isHabitIcon(
  value: string | null | undefined,
): value is Exclude<HabitIcon, ""> {
  return typeof value === "string" && HABIT_ICON_SET.has(value);
}

/**
 * The 20 routine icons matching backend/app/models.py ROUTINE_ICONS
 * (migration 0023, shared/habit-icons.json).
 */
export const ROUTINE_ICON_CHOICES: readonly {
  name: Exclude<RoutineIcon, "">;
  label: string;
}[] = [
  { name: "sunrise", label: "Morning" },
  { name: "sun", label: "Day" },
  { name: "moon", label: "Evening" },
  { name: "clock", label: "Any time" },
  { name: "coffee", label: "Break" },
  { name: "utensils", label: "Meal" },
  { name: "briefcase", label: "Work" },
  { name: "book", label: "Study" },
  { name: "dumbbell", label: "Workout" },
  { name: "run", label: "Running" },
  { name: "calm", label: "Mindful" },
  { name: "prayer", label: "Prayer" },
  { name: "house", label: "Home" },
  { name: "broom", label: "Chores" },
  { name: "friends", label: "Family" },
  { name: "car", label: "Commute" },
  { name: "pill", label: "Medicine" },
  { name: "bed", label: "Bedtime" },
  { name: "leaf", label: "Outdoors" },
  { name: "heart", label: "Self-care" },
];

const ROUTINE_ICON_SET = new Set<string>(
  ROUTINE_ICON_CHOICES.map((c) => c.name),
);

export function isRoutineIcon(
  value: string | null | undefined,
): value is Exclude<RoutineIcon, ""> {
  return typeof value === "string" && ROUTINE_ICON_SET.has(value);
}

/**
 * Picks a routine icon automatically from its 24-hour "HH:MM" start time:
 * 05:00–11:59 -> sunrise, 12:00–17:59 -> sun, 18:00–04:59 -> moon,
 * untimed/invalid -> clock.
 */
export function autoRoutineIcon(
  startTime: string | null | undefined,
): Exclude<RoutineIcon, ""> {
  const mins = clockToMins(startTime);
  if (mins === null) return "clock";
  if (mins >= 5 * 60 && mins < 12 * 60) return "sunrise";
  if (mins >= 12 * 60 && mins < 18 * 60) return "sun";
  return "moon";
}

/** Returns explicit routine icon if set, otherwise auto-picks from start_time. */
export function resolveRoutineIcon(
  icon: string | null | undefined,
  startTime: string | null | undefined,
): Exclude<RoutineIcon, ""> {
  return isRoutineIcon(icon) ? icon : autoRoutineIcon(startTime);
}

export const LOG_TYPES: readonly { id: Kind; label: string; hint: string }[] = [
  { id: "check", label: "Tick off", hint: "Tap when done." },
  {
    id: "percent",
    label: "Percentage",
    hint: "Log 0–100%. Partial days count.",
  },
  {
    id: "avoid",
    label: "Avoid",
    hint: "Mark each day clean or slipped.",
  },
];

export function logLabel(kind: Kind): string {
  return LOG_TYPES.find((t) => t.id === kind)?.label ?? "Tick off";
}

export const WEIGHT_LABEL = ["", "Low", "Medium", "High"] as const;
/** The short word on a habit row's importance pill (with 1–3 dots). */
export const WEIGHT_SHORT = ["", "Low", "Med", "High"] as const;
export const WEIGHT_HINT = [
  "",
  "Counts 1× in your daily score.",
  "Counts 2× in your daily score.",
  "Counts 3× in your daily score.",
] as const;

export const DEFAULT_ROUTINE_WEEKDAYS = 127;
export const DEFAULT_ROUTINE_SOUND: RoutineSound = "chime";
export const DEFAULT_ROUTINE_VIBE: RoutineVibration = "pulse";

/**
 * The five routine notification sounds (matching backend/app/models.py
 * ROUTINE_SOUNDS and the phone's bundled audio files).
 */
export const ROUTINE_SOUNDS: readonly {
  id: RoutineSound;
  name: string;
  desc: string;
  notes: readonly (readonly [freq: number, dur: number])[];
}[] = [
  {
    id: "sunrise",
    name: "Sunrise",
    desc: "Four rising tones",
    notes: [
      [523, 0.28],
      [659, 0.28],
      [784, 0.28],
      [1047, 0.5],
    ],
  },
  {
    id: "chime",
    name: "Chime",
    desc: "Two bright notes",
    notes: [
      [880, 0.35],
      [1319, 0.6],
    ],
  },
  {
    id: "soft_bell",
    name: "Soft bell",
    desc: "One warm ring",
    notes: [[660, 1.2]],
  },
  {
    id: "marimba",
    name: "Marimba",
    desc: "A quick wooden roll",
    notes: [
      [587, 0.14],
      [740, 0.14],
      [880, 0.14],
      [740, 0.14],
      [988, 0.3],
    ],
  },
  {
    id: "silent",
    name: "Silent",
    desc: "Vibration only",
    notes: [],
  },
];

/**
 * The five routine vibration choices (matching backend/app/models.py
 * ROUTINE_VIBRATIONS and the phone's hpRoutineVibes): "None" rings with sound
 * only, the other four are the phone's Android waveform patterns.
 */
export const ROUTINE_VIBES: readonly {
  id: RoutineVibration;
  name: string;
  /** What the choice means, under its name. */
  desc: string;
  pattern: readonly number[];
  segs: readonly (readonly [width: number, on: 0 | 1])[];
}[] = [
  {
    id: "none",
    name: "None",
    desc: "Sound only",
    pattern: [],
    segs: [],
  },
  {
    id: "heartbeat",
    name: "Heartbeat",
    desc: "Two quick beats",
    pattern: [120, 80, 220],
    segs: [
      [14, 1],
      [8, 0],
      [28, 1],
    ],
  },
  {
    id: "pulse",
    name: "Pulse",
    desc: "Three even buzzes",
    pattern: [150, 150, 150, 150, 150],
    segs: [
      [16, 1],
      [10, 0],
      [16, 1],
      [10, 0],
      [16, 1],
    ],
  },
  {
    id: "long_wave",
    name: "Long wave",
    desc: "One long buzz",
    pattern: [700],
    segs: [[72, 1]],
  },
  {
    id: "rapid",
    name: "Rapid",
    desc: "Four short taps",
    pattern: [60, 50, 60, 50, 60, 50, 60],
    segs: [
      [8, 1],
      [6, 0],
      [8, 1],
      [6, 0],
      [8, 1],
      [6, 0],
      [8, 1],
    ],
  },
];

const SOUND_BY_ID = new Map(ROUTINE_SOUNDS.map((s) => [s.id, s]));
const VIBE_BY_ID = new Map(ROUTINE_VIBES.map((v) => [v.id, v]));

export function normalizeRoutineSound(
  value: string | null | undefined,
): RoutineSound {
  return value && SOUND_BY_ID.has(value as RoutineSound)
    ? (value as RoutineSound)
    : DEFAULT_ROUTINE_SOUND;
}

export function normalizeRoutineVibe(
  value: string | null | undefined,
): RoutineVibration {
  return value && VIBE_BY_ID.has(value as RoutineVibration)
    ? (value as RoutineVibration)
    : DEFAULT_ROUTINE_VIBE;
}

export function routineSoundEntry(value: string | null | undefined) {
  return SOUND_BY_ID.get(normalizeRoutineSound(value))!;
}

export function routineVibeEntry(value: string | null | undefined) {
  return VIBE_BY_ID.get(normalizeRoutineVibe(value))!;
}

/**
 * How a routine that rings will sound, for cards and the editor's preview:
 * "Chime · Pulse", "Chime · No vibration", or "Silent · Banner only" when it
 * neither plays a sound nor vibrates (matches the phone's hpRoutineAlertText).
 */
export function routineAlertText(
  sound: string | null | undefined,
  vibe: string | null | undefined,
): string {
  const s = routineSoundEntry(sound);
  const v = routineVibeEntry(vibe);
  if (s.id === "silent" && v.id === "none") return "Silent · Banner only";
  return `${s.name} · ${v.id === "none" ? "No vibration" : v.name}`;
}

export function routineWeekdays(category: Pick<Category, "weekdays">): number {
  const w = category.weekdays;
  return typeof w === "number" && Number.isInteger(w) && w >= 0 && w <= 127
    ? w
    : DEFAULT_ROUTINE_WEEKDAYS;
}
