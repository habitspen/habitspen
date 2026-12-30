// What the importers of files from elsewhere have in common.

import { addDays, isDayString } from "../dates";

/**
 * Tells of a day whether anything can be logged for it: a real day of the
 * calendar, from 2000 on, and at most one day ahead of the server's (UTC). The
 * server refuses a whole file for one other day (store.py latest_day).
 */
export function logDays(): (day: string) => boolean {
  const latest = addDays(new Date().toISOString().slice(0, 10), 1);
  return (day) => day >= "2000-01-01" && day <= latest && isDayString(day);
}

/** The first [max] characters of [text] as the server counts them, never half of an emoji. */
export function cut(text: string, max: number): string {
  return text.length <= max ? text : Array.from(text).slice(0, max).join("");
}
