// Days are handled as "YYYY-MM-DD" strings in the device's local time.

export function toDayString(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function today(): string {
  return toDayString(new Date());
}

export function parseDay(day: string): Date {
  const [y, m, d] = day.split("-").map(Number);
  return new Date(y, m - 1, d);
}

/** Whether [value] is a real calendar day written as "YYYY-MM-DD". */
export function isDayString(value: string | null | undefined): value is string {
  return (
    !!value &&
    /^\d{4}-\d{2}-\d{2}$/.test(value) &&
    // A date that does not exist (the 31st of February, month 13) is moved
    // along by Date to one that does, so it no longer reads back the same.
    toDayString(parseDay(value)) === value
  );
}

export function addDays(day: string, amount: number): string {
  const [y, m, d] = day.split("-").map(Number);
  const utc = new Date(Date.UTC(y, m - 1, d + amount));
  const uy = utc.getUTCFullYear();
  const um = String(utc.getUTCMonth() + 1).padStart(2, "0");
  const ud = String(utc.getUTCDate()).padStart(2, "0");
  return `${uy}-${um}-${ud}`;
}

/** Monday = 0 ... Sunday = 6, matching the backend's weekday bitmask. */
export function weekdayIndex(day: string): number {
  const [y, m, d] = day.split("-").map(Number);
  return (new Date(Date.UTC(y, m - 1, d)).getUTCDay() + 6) % 7;
}

// One formatter per set of options, made once: building a formatter is slow,
// and screens like Stats word hundreds of dates at a time.
const formatters = new Map<string, Intl.DateTimeFormat>();

export function formatDay(
  day: string,
  options: Intl.DateTimeFormatOptions,
): string {
  const key = JSON.stringify(options);
  let formatter = formatters.get(key);
  if (!formatter) {
    formatter = new Intl.DateTimeFormat(undefined, options);
    formatters.set(key, formatter);
  }
  return formatter.format(parseDay(day));
}

export function longDay(day: string): string {
  return formatDay(day, { weekday: "long", month: "long", day: "numeric" });
}

export function shortDay(day: string): string {
  return formatDay(day, { month: "short", day: "numeric" });
}

/** "Today", "Yesterday" or a readable date. */
export function relativeDay(day: string): string {
  const now = today();
  if (day === now) return "Today";
  if (day === addDays(now, -1)) return "Yesterday";
  const sameYear = day.slice(0, 4) === now.slice(0, 4);
  return formatDay(day, {
    weekday: "short",
    month: "short",
    day: "numeric",
    ...(sameYear ? {} : { year: "numeric" }),
  });
}

/** The pieces of a day as the person's browser words them, for headings and date tiles. */
export function dayParts(day: string) {
  const date = parseDay(day);
  return {
    weekday: formatDay(day, { weekday: "long" }),
    weekdayShort: formatDay(day, { weekday: "short" }),
    date: date.getDate(),
    month: formatDay(day, { month: "long" }),
    monthShort: formatDay(day, { month: "short" }),
    year: date.getFullYear(),
  };
}

/** "16 November 2026" (or "November 16, 2026"): the whole date, always with its month and year. */
export function fullDate(day: string): string {
  return formatDay(day, { day: "numeric", month: "long", year: "numeric" });
}

/** The first day of [day]'s month. */
export function monthStart(day: string): string {
  return `${day.slice(0, 7)}-01`;
}

/** The last day of [day]'s month. */
export function monthEnd(day: string): string {
  const date = parseDay(day);
  return toDayString(new Date(date.getFullYear(), date.getMonth() + 1, 0));
}

/** Whole days from [from] to [to] (negative when [to] is earlier). */
export function daysBetween(from: string, to: string): number {
  const [fy, fm, fd] = from.split("-").map(Number);
  const [ty, tm, td] = to.split("-").map(Number);
  return Math.round(
    (Date.UTC(ty, tm - 1, td) - Date.UTC(fy, fm - 1, fd)) / 86_400_000,
  );
}

/** "Today", "Yesterday", "3 days ago": how far [day] is from [now], or null when that is no help. */
export function relativeBadge(day: string, now: string): string | null {
  const ago = daysBetween(day, now);
  if (ago === 0) return "Today";
  if (ago === 1) return "Yesterday";
  if (ago > 1 && ago <= 6) return `${ago} days ago`;
  return null;
}

/** "5 minutes ago" style text for a millisecond timestamp. */
export function timeAgo(timestampMs: number): string {
  const seconds = Math.max(0, Math.round((Date.now() - timestampMs) / 1000));
  if (seconds < 90) return "just now";
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} minutes ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return hours === 1 ? "1 hour ago" : `${hours} hours ago`;
  const days = Math.round(hours / 24);
  if (days < 30) return days === 1 ? "yesterday" : `${days} days ago`;
  return new Date(timestampMs).toLocaleDateString(undefined, {
    year: "numeric",
    month: "short",
    day: "numeric",
  });
}

export const WEEKDAY_LABELS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
export const EVERY_DAY = 127;

/** "Every day", "Weekdays", or "Mon, Wed, Fri". */
export function describeWeekdays(mask: number): string {
  if (mask === EVERY_DAY) return "Every day";
  if (mask === 0b0011111) return "Weekdays";
  if (mask === 0b1100000) return "Weekends";
  return WEEKDAY_LABELS.filter((_, i) => (mask >> i) & 1).join(", ");
}
