import type { CSSProperties, ReactNode } from "react";

/**
 * Role-based SVG icon parts (SPEC-tokens-and-icons.md §4):
 * - `.f`  : outline at rest; filled when active (--nav-fill on bar, 28% tint on tiles)
 * - `.o`  : single accent shape; filled & stroked with --acc / --c when active
 * - `.os` : accent stroke when active
 * - `.ko` : accent stroke when active, supporting dashoffset draw animation
 * - `.dp`, `.rb`, `.br`, `.k1`, `.k2`: per-tab micro-animation roles
 */
export type IconPart =
  | { tag: "path"; d: string; cls?: string; pathLength?: number }
  | {
      tag: "rect";
      x: number;
      y: number;
      width: number;
      height: number;
      rx?: number;
      cls?: string;
    }
  | { tag: "circle"; cx: number; cy: number; r: number; cls?: string }
  | {
      tag: "g";
      transform?: string;
      cls?: string;
      children: readonly IconPart[];
    };

/**
 * Single-path definitions for UI icons and shared cross-platform server paths.
 * Multi-part role-based icons live in ICON_PARTS below and take precedence in
 * HpIcon.
 */
export const ICONS = {
  check: "M5 12.5l4.5 4.5L19 7.5",
  plus: "M12 5v14M5 12h14",
  upload: "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M17 8l-5-5-5 5M12 3v12",
  bell: "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0",
  later: "M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM12 7.5V12l3 2",
  pen: "M15.5 4.5a2.12 2.12 0 0 1 3 3L8 18l-4 1 1-4zM13.5 6.5l3 3",
  sound:
    "M11 5L6 9H2v6h4l5 4V5zM15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14",
  vibe: "M8 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM3 9v6M21 9v6",
  left: "M14.5 6l-6 6 6 6",
  right: "M9.5 6l6 6-6 6",
  cl: "m14.5 6-6 6 6 6",
  cr: "m9.5 6 6 6-6 6",
  arrow: "M5 12h14M13 6l6 6-6 6",
  layout:
    "M5 3.5h14a1.5 1.5 0 0 1 1.5 1.5v4.25a1.5 1.5 0 0 1-1.5 1.5H5a1.5 1.5 0 0 1-1.5-1.5V5A1.5 1.5 0 0 1 5 3.5zM5 13.25h4.25a1.5 1.5 0 0 1 1.5 1.5V19a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 19v-4.25a1.5 1.5 0 0 1 1.5-1.5zM14.75 13.25H19a1.5 1.5 0 0 1 1.5 1.5V19a1.5 1.5 0 0 1-1.5 1.5h-4.25a1.5 1.5 0 0 1-1.5-1.5v-4.25a1.5 1.5 0 0 1 1.5-1.5z",
  expand: "M20.5 3.5l-6 6M3.5 20.5l6-6M14.5 3.5h6v6M9.5 20.5h-6v-6",
  grow: "M20.5 3.5l-6 6M3.5 20.5l6-6M14.5 3.5h6v6M9.5 20.5h-6v-6",
  shrink: "M14 10l6.5-6.5M10 14l-6.5 6.5M14 4v6h6M10 20v-6H4",
  today:
    "M6.5 5h11A3.5 3.5 0 0 1 21 8.5V17a3.5 3.5 0 0 1-3.5 3.5h-11A3.5 3.5 0 0 1 3 17V8.5A3.5 3.5 0 0 1 6.5 5zM8 3v4M16 3v4M8.75 13l2.25 2.25 4.25-4.5",
  tiles:
    "M5 3.5h4.25a1.5 1.5 0 0 1 1.5 1.5v4.25a1.5 1.5 0 0 1-1.5 1.5H5a1.5 1.5 0 0 1-1.5-1.5V5A1.5 1.5 0 0 1 5 3.5zM14.75 3.5H19a1.5 1.5 0 0 1 1.5 1.5v4.25a1.5 1.5 0 0 1-1.5 1.5h-4.25a1.5 1.5 0 0 1-1.5-1.5V5a1.5 1.5 0 0 1 1.5-1.5zM5 13.25h4.25a1.5 1.5 0 0 1 1.5 1.5V19a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 19v-4.25a1.5 1.5 0 0 1 1.5-1.5zM14.75 13.25H19a1.5 1.5 0 0 1 1.5 1.5V19a1.5 1.5 0 0 1-1.5 1.5h-4.25a1.5 1.5 0 0 1-1.5-1.5v-4.25a1.5 1.5 0 0 1 1.5-1.5z",
  list: "M10 6h11M10 12h11M10 18h11M3 6l1.5 1.5L7 5M3 12l1.5 1.5L7 11M3 18l1.5 1.5L7 17",
  stats: "M18 20V10M12 20V4M6 20v-6",
  settings: "M3 7.5h9.5M17.5 7.5H21M3 16.5h3.5M11.5 16.5H21",
  diamond:
    "M6.5 4.5h11l3 4.5L12 20 3.5 9zM3.5 9h17M10 4.5 8.5 9 12 20l3.5-11L14 4.5",
  slip: "M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM9.5 9.5l5 5M14.5 9.5l-5 5",
  crown: "M2 18 4 7l5 5 3-7 3 7 5-5 2 11z",
  filter: "M3 5h18M6 12h12M10 19h4",
  hash: "M4 9h16M4 15h16M10 3 8 21M16 3l-2 18",
  idea: "M12 2.5a6.5 6.5 0 0 0-3.7 11.8V17h7.4v-2.7A6.5 6.5 0 0 0 12 2.5zM9.5 20.5h5",
  offline:
    "M1 1l22 22M16.72 11.06A10.94 10.94 0 0 1 19 12.55M5 12.55a10.94 10.94 0 0 1 5.17-2.39M10.71 5.05A16 16 0 0 1 22.58 9M1.42 9a15.91 15.91 0 0 1 4.7-2.88M8.53 16.11a6 6 0 0 1 6.95 0M12 20h.01",
  finger:
    "M12 11v4M8 8.5a5 5 0 0 1 8.5 2.5c0 3-1 5-2 7M6.5 12c0 3.5.8 5.5 2 7.5M12 3a8 8 0 0 1 8 8c0 2.5-.3 4.5-1 6.5M4.3 8A8 8 0 0 1 8 4",
  sync: "M23 4v6h-6M1 20v-6h6M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15",
  streak:
    "M12 2c1.5 3 4.5 5 4.5 9.2A4.5 4.5 0 0 1 12 15.7a4.5 4.5 0 0 1-4.5-4.5c0-2 1-3.3 2-4.4.2 1.6 1 2.4 2 2.6-.4-2.3-.3-4.6.5-7.4z",
  /** The Flame habit icon: the same flame, full size and centred. */
  trash:
    "M4 6.5h16M9.5 6.5V4.75c0-.7.55-1.25 1.25-1.25h2.5c.7 0 1.25.55 1.25 1.25V6.5M6 6.5l.9 12.1a2 2 0 0 0 2 1.9h6.2a2 2 0 0 0 2-1.9L18 6.5",
  key: "M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.78 7.78 5.5 5.5 0 0 1 7.78-7.78zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4",
  signin: "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3",
  signout: "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9",
  download: "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3",
  info: "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 16v-4M12 8h.01",
  external:
    "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3",
  down: "M6 9l6 6 6-6",
  close: "M18 6L6 18M6 6l12 12",
  shieldAlert: "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10zM12 8v4M12 16h.01",
  history: "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 3",
  cloudCheck:
    "M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9zM9 14l2 2 4-4",
  refresh: "M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5",
  bellOff:
    "M13.73 21a2 2 0 0 1-3.46 0M18.63 13A17.9 17.9 0 0 1 18 8M6.26 6.26A5.9 5.9 0 0 0 6 8c0 7-3 9-3 9h14M18 8a6 6 0 0 0-9.33-5M1 1l22 22",
  user: "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z",
  sparkle:
    "M12 2.5l2.6 5.6 6.1.7-4.5 4.2 1.2 6-5.4-3-5.4 3 1.2-6-4.5-4.2 6.1-.7z",
  monitor:
    "M4 4h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8 20h8M12 16v4",
  arrowUpRight: "M7 17L17 7M8 7h9v9",
  arrowDownRight: "M7 7l10 10M17 8v9H8",
  play: "M7 4l13 8-13 8z",
  minus: "M5 12h14",
  /** Six dots: a drag handle (reordering habits). */
  grip: "M9 5h.01M15 5h.01M9 12h.01M15 12h.01M9 19h.01M15 19h.01",
  up: "M18 15l-6-6-6 6",
  journal:
    "M7 3.5h10.5A3.5 3.5 0 0 1 21 7v10a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V7A3.5 3.5 0 0 1 7 3.5zM13 3.5v6l2-1.5 2 1.5v-6",
  search: "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM21 21l-4.35-4.35",
  shuffle: "M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5",
  calendar:
    "M7 5h10A3.5 3.5 0 0 1 20.5 8.5V17a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V8.5A3.5 3.5 0 0 1 7 5zM8 3v3.5M16 3v3.5M3.5 10h17",
  calendarMonth:
    "M7 5h10A3.5 3.5 0 0 1 20.5 8.5V17a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V8.5A3.5 3.5 0 0 1 7 5zM8 3v3.5M16 3v3.5M3.5 10h17",
  tag: "M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82zM7 7h.01",
  link: "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
  bold: "M7 5h6a3.5 3.5 0 0 1 0 7H7zM7 12h7a3.5 3.5 0 0 1 0 7H7z",
  italic: "M10 5h8M6 19h8M14 5l-4 14",
  underline: "M7 4.5v7a5 5 0 0 0 10 0v-7M5.5 19.5h13",
  bullets: "M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01",
  ai: "M12 3c.6 4.2 2.8 6.4 7 7-4.2.6-6.4 2.8-7 7-.6-4.2-2.8-6.4-7-7 4.2-.6 6.4-2.8 7-7zM19 16c.3 1.4 1.1 2.2 2.5 2.5-1.4.3-2.2 1.1-2.5 2.5-.3-1.4-1.1-2.2-2.5-2.5 1.4-.3 2.2-1.1 2.5-2.5z",
  copy: "M9 9h11a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2zM5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1",
} as const;

export type IconName = keyof typeof ICONS | keyof typeof NEW_ICON_PARTS;
/**
 * Habit and routine icons added with server migration 0023 (listed with their
 * groups in shared/habit-icons.json), drawn like the Android app's
 * (lib/ui/hp_icons.dart) on the same 24-grid.
 */
const NEW_ICON_PARTS = {
  // Habit & routine icons + archive, bottom-bar style (18 Dec 2026); the
  // same shapes as the phone's hp_icons.dart (icons.test.tsx compares them).
  // Habit & routine icons + archive, bottom-bar style (18 Dec 2026); the
  // same shapes as the phone's hp_icons.dart (icons.test.tsx compares them).
  // Habit & routine icons + archive, bottom-bar style (18 Dec 2026); the
  // same shapes as the phone's hp_icons.dart (icons.test.tsx compares them).
  heart: [
    {
      tag: "path",
      cls: "f",
      d: "M12 20c-4.9-3-8.5-6.4-8.5-10.6A4.4 4.4 0 0 1 7.9 5c1.75 0 3.2.9 4.1 2.3.9-1.4 2.35-2.3 4.1-2.3a4.4 4.4 0 0 1 4.4 4.4c0 4.2-3.6 7.6-8.5 10.6z",
    },
    { tag: "path", cls: "os", d: "M7 11.5h2.25l1.5-2.5 2.5 5 1.5-2.5H17" },
  ],
  water: [
    {
      tag: "path",
      cls: "f",
      d: "M12 3.5c2.9 3.3 6.5 7 6.5 10.75a6.5 6.5 0 0 1-13 0C5.5 10.5 9.1 6.8 12 3.5z",
    },
    { tag: "path", cls: "os", d: "M12 17.75a3.25 3.25 0 0 1-3.25-3.25" },
  ],
  pill: [
    {
      tag: "rect",
      cls: "f",
      x: 3.5,
      y: 8.25,
      width: 17,
      height: 7.5,
      rx: 3.75,
    },
    { tag: "path", cls: "o", d: "M12 8.25h4.75a3.75 3.75 0 0 1 0 7.5H12z" },
  ],
  bed: [
    { tag: "path", d: "M3.5 5.5v14M20.5 17.5v2" },
    { tag: "path", cls: "f", d: "M3.5 11.5H18a2.5 2.5 0 0 1 2.5 2.5v3.5h-17z" },
    { tag: "rect", cls: "o", x: 6.25, y: 7.5, width: 5.5, height: 4, rx: 1.75 },
  ],
  alarm: [
    { tag: "circle", cls: "f", cx: 12, cy: 13, r: 7 },
    { tag: "path", d: "M4 6.75 6.75 4M20 6.75 17.25 4" },
    { tag: "path", cls: "os", d: "M12 9.5V13l2.5 1.75" },
  ],
  tooth: [
    {
      tag: "path",
      cls: "f",
      d: "M7.5 3.5C5 3.5 3.5 5.5 3.5 8c0 2.5 1 4 1.5 6.5.45 2.2.9 6 2.75 6 1.75 0 1.75-4.5 3.25-4.5h2c1.5 0 1.5 4.5 3.25 4.5 1.85 0 2.3-3.8 2.75-6 .5-2.5 1.5-4 1.5-6.5 0-2.5-1.5-4.5-4-4.5-1.8 0-2.7 1-4.5 1s-2.7-1-4.5-1z",
    },
    { tag: "path", cls: "os", d: "M9 8c.9.4 1.9.6 3 .6" },
  ],
  eye: [
    {
      tag: "path",
      cls: "f",
      d: "M3 12c2-3.85 5.25-6 9-6s7 2.15 9 6c-2 3.85-5.25 6-9 6s-7-2.15-9-6z",
    },
    { tag: "circle", cls: "o", cx: 12, cy: 12, r: 2.75 },
  ],
  scale: [
    { tag: "rect", cls: "f", x: 3.5, y: 3.5, width: 17, height: 17, rx: 4 },
    { tag: "path", d: "M7.75 11a4.25 4.25 0 0 1 8.5 0" },
    { tag: "path", cls: "os", d: "M12 11l1.75-2.5" },
  ],
  bath: [
    {
      tag: "path",
      cls: "f",
      d: "M3.5 12h17v1.5a5.5 5.5 0 0 1-5.5 5.5H9a5.5 5.5 0 0 1-5.5-5.5z",
    },
    {
      tag: "path",
      d: "M6.5 12V7.25a2.5 2.5 0 0 1 4.6-1.35M7.5 19l-1 1.5M16.5 19l1 1.5",
    },
    { tag: "circle", cls: "o", cx: 16, cy: 8, r: 1.5 },
  ],
  run: [
    {
      tag: "path",
      cls: "f",
      d: "M3.5 6.5h4l1.75 4 6.25 2A5 5 0 0 1 20.5 17.25v.75a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18z",
    },
    { tag: "path", d: "M3.5 15.75h16.75" },
    { tag: "path", cls: "os", d: "M10.25 12.75l1.25-1.5M13 13.5l1.25-1.5" },
  ],
  walk: [
    {
      tag: "rect",
      cls: "f",
      x: 4.5,
      y: 3.5,
      width: 5.5,
      height: 9.5,
      rx: 2.75,
    },
    { tag: "rect", x: 5, y: 15, width: 4.5, height: 3.5, rx: 1.75 },
    { tag: "rect", cls: "f", x: 14, y: 6.5, width: 5.5, height: 9.5, rx: 2.75 },
    { tag: "rect", cls: "o", x: 14.5, y: 18, width: 4.5, height: 3, rx: 1.5 },
  ],
  dumbbell: [
    { tag: "rect", cls: "f", x: 4, y: 6.5, width: 4, height: 11, rx: 1.75 },
    { tag: "rect", cls: "o", x: 16, y: 6.5, width: 4, height: 11, rx: 1.75 },
    { tag: "path", d: "M8 12h8M2.5 10v4M21.5 10v4" },
  ],
  bike: [
    { tag: "circle", cls: "f", cx: 6, cy: 16, r: 3.5 },
    { tag: "circle", cls: "f", cx: 18, cy: 16, r: 3.5 },
    {
      tag: "path",
      d: "M6 16l3.5-7.5h5.5L18 16M9.5 8.5 12 16l3-7.5M9.5 8.5V6.5M8 6.5h3",
    },
    { tag: "circle", cls: "o", cx: 12, cy: 16, r: 1.25 },
  ],
  swim: [
    { tag: "circle", cls: "o", cx: 17, cy: 6.5, r: 2.25 },
    { tag: "path", d: "M4 13l4.5-4 3 2.5 3.5-2.5" },
    {
      tag: "path",
      d: "M2.5 17.5c1.5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1M2.5 21c1.5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1",
    },
  ],
  stretch: [
    { tag: "circle", cls: "o", cx: 12, cy: 4.75, r: 2.25 },
    {
      tag: "path",
      d: "M3.5 10l8.5 1.75L20.5 10M12 11.75v4.25M8 20.5l4-4.5 4 4.5",
    },
  ],
  ball: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "path", d: "M3.5 12h17M12 3.5v17" },
    {
      tag: "path",
      cls: "os",
      d: "M6 6c2.75 2.75 2.75 9.25 0 12M18 6c-2.75 2.75-2.75 9.25 0 12",
    },
  ],
  hike: [
    { tag: "path", cls: "f", d: "M2.5 20 9 9l3.75 6L15 12l6.5 8z" },
    { tag: "path", d: "M15 12V3.5" },
    { tag: "path", cls: "o", d: "M15 3.5h4.25L18 5.25 19.25 7H15z" },
  ],
  timer: [
    { tag: "circle", cls: "f", cx: 12, cy: 13.5, r: 7 },
    { tag: "path", d: "M10 3h4M12 3v3.5M18.25 7.75 19.5 6.5" },
    { tag: "path", cls: "o", d: "M12 13.5V9.5a4 4 0 0 1 4 4z" },
  ],
  flame: [
    {
      tag: "path",
      cls: "f",
      d: "M12 3c1.6 3.4 6.5 6 6.5 11a6.5 6.5 0 0 1-13 0c0-2.5 1.2-4.3 2.6-5.8.3 2 1.3 3.1 2.6 3.4-.4-3-.2-5.8 1.3-8.6z",
    },
    {
      tag: "path",
      cls: "o",
      d: "M12 18.5a2.5 2.5 0 0 1-2.5-2.5c0-1.5 1.2-2.6 2.5-4.25 1.3 1.65 2.5 2.75 2.5 4.25a2.5 2.5 0 0 1-2.5 2.5z",
    },
  ],
  calm: [
    { tag: "path", d: "M3.5 9h9.5a2.5 2.5 0 1 0-2.5-2.5" },
    { tag: "path", cls: "os", d: "M3.5 13h13.5a2.5 2.5 0 1 1-2.5 2.5" },
    { tag: "path", d: "M3.5 17h5" },
  ],
  prayer: [
    { tag: "path", cls: "f", d: "M6 12a6 6 0 0 1 12 0z" },
    { tag: "path", d: "M3 20.5h18M5 20.5V12h14v8.5M12 6V3.5" },
    { tag: "path", cls: "o", d: "M10 20.5v-3a2 2 0 0 1 4 0v3z" },
  ],
  smile: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "circle", cx: 9, cy: 10, r: 0.8 },
    { tag: "circle", cx: 15, cy: 10, r: 0.8 },
    { tag: "path", cls: "os", d: "M8.5 14.25a4.2 4.2 0 0 0 7 0" },
  ],
  target: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "circle", cx: 12, cy: 12, r: 4.75 },
    { tag: "circle", cls: "o", cx: 12, cy: 12, r: 1.75 },
  ],
  hourglass: [
    { tag: "path", d: "M6 3.5h12M6 20.5h12" },
    {
      tag: "path",
      cls: "f",
      d: "M7.5 3.5v3c0 2.5 4.5 3.5 4.5 5.5 0-2 4.5-3 4.5-5.5v-3zM7.5 20.5v-3c0-2.5 4.5-3.5 4.5-5.5 0 2 4.5 3 4.5 5.5v3z",
    },
    {
      tag: "path",
      cls: "o",
      d: "M9.5 20.5v-1c0-1 1.25-1.75 2.5-2.25 1.25.5 2.5 1.25 2.5 2.25v1z",
    },
  ],
  star: [
    {
      tag: "path",
      cls: "f",
      d: "M12 3.5l2.6 5.3 5.9.85-4.25 4.15 1 5.85L12 16.9l-5.25 2.75 1-5.85L3.5 9.65l5.9-.85z",
    },
    { tag: "circle", cls: "o", cx: 12, cy: 12.25, r: 1.75 },
  ],
  utensils: [
    { tag: "path", d: "M5.5 3.5v5a2.5 2.5 0 0 0 5 0v-5M8 3.5v17" },
    { tag: "path", cls: "o", d: "M18.5 3.5c-2 1-3.25 3.5-3.25 6.5v4h3.25z" },
    { tag: "path", d: "M18.5 13.5v7" },
  ],
  coffee: [
    {
      tag: "path",
      cls: "f",
      d: "M4 8.5h12v5.5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5z",
    },
    { tag: "path", d: "M16 10.25h1.25a2.75 2.75 0 0 1 0 5.5H16" },
    { tag: "path", cls: "os", d: "M8 3.5v2M12 3.5v2" },
  ],
  fruit: [
    {
      tag: "path",
      cls: "f",
      d: "M12 8c-1-1.5-2.75-2-4.25-2C5 6 3.5 8.5 3.5 11.5c0 4.5 3 9 6 9 1 0 1.5-.5 2.5-.5s1.5.5 2.5.5c3 0 6-4.5 6-9 0-3-1.5-5.5-4.25-5.5-1.5 0-3.25.5-4.25 2z",
    },
    { tag: "path", cls: "o", d: "M12 8c0-2.4 1.5-4 4-4.5 0 2.4-1.5 4-4 4.5z" },
  ],
  veggies: [
    {
      tag: "path",
      cls: "f",
      d: "M15.5 8.5c-2-2-5-1.5-6.5 0L3 21l12.5-6c1.5-1.5 2-4.5 0-6.5z",
    },
    {
      tag: "path",
      cls: "os",
      d: "M15.5 8.5L20.5 3.5M15.5 8.5c0-2 1-4 3-5M15.5 8.5c2 0 4-1 5-3",
    },
    { tag: "path", d: "M8 13.5l1.5 1.5M10.5 11l1 1" },
  ],
  salad: [
    { tag: "path", cls: "f", d: "M3 11.5h18a9 9 0 0 1-18 0z" },
    { tag: "path", d: "M7.5 11.5c0-2.5 1.5-4.25 4-4.75" },
    { tag: "path", cls: "o", d: "M12 11.5c0-3.5 2.5-6 6-6.5.5 3.5-2 6-6 6.5z" },
  ],
  drink: [
    {
      tag: "path",
      cls: "f",
      d: "M5.5 3.5h13l-1.6 16.15a2 2 0 0 1-2 1.85H9.1a2 2 0 0 1-2-1.85z",
    },
    { tag: "path", cls: "os", d: "M6.3 10h11.4" },
  ],
  cooking: [
    {
      tag: "path",
      cls: "f",
      d: "M4 10.5h16v5.5a4.5 4.5 0 0 1-4.5 4.5h-7A4.5 4.5 0 0 1 4 16z",
    },
    { tag: "path", d: "M2 10.5h20" },
    {
      tag: "path",
      cls: "os",
      d: "M9 7.5c0-1.25 1.25-1.25 1.25-2.5S9 3.75 9 2.5M14.25 7.5c0-1.25 1.25-1.25 1.25-2.5s-1.25-1.25-1.25-2.5",
    },
  ],
  book: [
    {
      tag: "path",
      cls: "f",
      d: "M3.5 5.5h5A3.5 3.5 0 0 1 12 9v11.5a2.5 2.5 0 0 0-2.5-2.5h-6z",
    },
    {
      tag: "path",
      d: "M20.5 5.5h-5A3.5 3.5 0 0 0 12 9v11.5a2.5 2.5 0 0 1 2.5-2.5h6z",
    },
    { tag: "path", cls: "o", d: "M15.5 5.5h3v5.5l-1.5-1.25-1.5 1.25z" },
  ],
  graduation: [
    { tag: "path", cls: "f", d: "M12 4.5 2.5 9.25 12 14l9.5-4.75z" },
    {
      tag: "path",
      d: "M6.5 11.5v4.25c0 1.5 2.5 3 5.5 3s5.5-1.5 5.5-3V11.5M20.75 9.5v3.5",
    },
    { tag: "circle", cls: "o", cx: 20.75, cy: 14.5, r: 1.1 },
  ],
  pencil: [
    {
      tag: "path",
      cls: "f",
      d: "M15.5 4a2.12 2.12 0 0 1 3 3L8 17.5l-4 1 1-4z",
    },
    { tag: "path", cls: "os", d: "M13.5 6l3 3" },
  ],
  laptop: [
    { tag: "rect", cls: "f", x: 4.5, y: 5, width: 15, height: 10.5, rx: 2 },
    {
      tag: "rect",
      cls: "o",
      x: 2.5,
      y: 17.5,
      width: 19,
      height: 2.5,
      rx: 1.25,
    },
  ],
  briefcase: [
    { tag: "rect", cls: "f", x: 3, y: 7.5, width: 18, height: 12.5, rx: 3 },
    {
      tag: "path",
      d: "M9 7.5V6a1.5 1.5 0 0 1 1.5-1.5h3A1.5 1.5 0 0 1 15 6v1.5M3 13h7.5M13.5 13H21",
    },
    { tag: "rect", cls: "o", x: 10.5, y: 11.5, width: 3, height: 3, rx: 1 },
  ],
  lightbulb: [
    {
      tag: "path",
      cls: "f",
      d: "M9 14.5c0-1-.6-1.9-1.4-2.6A6 6 0 1 1 16.4 11.9c-.8.7-1.4 1.6-1.4 2.6v.5H9z",
    },
    { tag: "rect", cls: "o", x: 9, y: 17.5, width: 6, height: 3.5, rx: 1.5 },
  ],
  code: [
    { tag: "rect", cls: "f", x: 3, y: 4.5, width: 18, height: 15, rx: 3.5 },
    {
      tag: "path",
      cls: "os",
      d: "M9.5 9.5 7 12l2.5 2.5M14.5 9.5 17 12l-2.5 2.5",
    },
  ],
  checklist: [
    { tag: "rect", cls: "f", x: 4, y: 3.5, width: 16, height: 17, rx: 3.5 },
    { tag: "path", cls: "ko", d: "M7.75 9.25l1.5 1.5 2.75-2.75" },
    { tag: "path", d: "M14 9.5h2.25M7.75 15h8.5" },
  ],
  mail: [
    { tag: "rect", cls: "f", x: 3, y: 5, width: 18, height: 14, rx: 3.5 },
    { tag: "path", cls: "os", d: "M7 9.5l5 3.5 5-3.5" },
  ],
  house: [
    {
      tag: "path",
      cls: "f",
      d: "M3.5 10.5 12 3.75l8.5 6.75V18a2.5 2.5 0 0 1-2.5 2.5H6A2.5 2.5 0 0 1 3.5 18z",
    },
    {
      tag: "path",
      cls: "o",
      d: "M9.75 20.5v-4.25a2.25 2.25 0 0 1 4.5 0v4.25z",
    },
  ],
  broom: [
    {
      tag: "path",
      cls: "f",
      d: "M10.5 9.5C7 10.5 4.5 13.5 3 18l3 3c4.5-1.5 7.5-4 8.5-7.5",
    },
    { tag: "path", d: "M21 3l-8.5 8.5M10.5 9.5l4 4" },
    { tag: "path", cls: "os", d: "M7.5 14.5L5 17M10 16.5l-2 2" },
  ],
  laundry: [
    {
      tag: "path",
      cls: "f",
      d: "M8.5 3.5L3 6.5 5 11l2-1v10.5h10V10l2 1 2-4.5-5.5-3a3.5 3.5 0 0 1-7 0z",
    },
    { tag: "path", cls: "os", d: "M10 14.5h4" },
  ],
  dishes: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 9 },
    { tag: "circle", cls: "o", cx: 12, cy: 12, r: 5 },
  ],
  plant: [
    {
      tag: "path",
      cls: "f",
      d: "M6.5 13.5h11l-1.4 6.6a1.5 1.5 0 0 1-1.5 1.4H9.4a1.5 1.5 0 0 1-1.5-1.4z",
    },
    { tag: "path", d: "M12 13.5V8" },
    {
      tag: "path",
      cls: "o",
      d: "M12 10c0-3-2-5-5.5-5 0 3 2 5 5.5 5zM12 8.5c0-2.5 2-4.5 5-4.5 0 2.5-2 4.5-5 4.5z",
    },
  ],
  groceries: [
    { tag: "path", d: "M3 4h2.5l.7 3.5" },
    {
      tag: "path",
      cls: "f",
      d: "M6.2 7.5h14.3l-1.8 6.9a1.5 1.5 0 0 1-1.45 1.1H8.9a1.5 1.5 0 0 1-1.47-1.2z",
    },
    { tag: "circle", cls: "o", cx: 9.5, cy: 19.5, r: 1.5 },
    { tag: "circle", cls: "o", cx: 17, cy: 19.5, r: 1.5 },
  ],
  wallet: [
    { tag: "rect", cls: "f", x: 3.5, y: 6.5, width: 17, height: 13, rx: 3 },
    {
      tag: "path",
      d: "M6.5 6.5v-1A1.5 1.5 0 0 1 8 4h8.5A1.5 1.5 0 0 1 18 5.5v1",
    },
    {
      tag: "rect",
      cls: "o",
      x: 14,
      y: 10.75,
      width: 6.5,
      height: 4.5,
      rx: 2.25,
    },
  ],
  savings: [
    {
      tag: "path",
      cls: "o",
      d: "M12 7.5c4.15 0 7.5-1.1 7.5-2.5S16.15 2.5 12 2.5 4.5 3.6 4.5 5s3.35 2.5 7.5 2.5z",
    },
    {
      tag: "path",
      cls: "f",
      d: "M4.5 5v14c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5V5",
    },
    { tag: "path", d: "M4.5 12c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5" },
  ],
  card: [
    { tag: "rect", cls: "f", x: 3, y: 5.5, width: 18, height: 13, rx: 3 },
    { tag: "path", d: "M3 10h18" },
    { tag: "rect", cls: "o", x: 6.25, y: 13.5, width: 4.5, height: 2, rx: 1 },
  ],
  budget: [
    {
      tag: "path",
      cls: "f",
      d: "M5 2.5h14v19l-2.5-1.5-2.25 1.5-2.25-1.5-2.25 1.5-2.25-1.5L5 21.5z",
    },
    { tag: "path", cls: "os", d: "M8.5 7.5h7M8.5 11.5h7" },
    { tag: "path", d: "M8.5 15.5h4" },
  ],
  investing: [
    { tag: "rect", cls: "f", x: 3.5, y: 3.5, width: 17, height: 17, rx: 4 },
    { tag: "path", cls: "os", d: "M7.5 15l3-3 2.5 2.5 3.5-4" },
    { tag: "path", d: "M13.75 10.5h2.75v2.75" },
  ],
  shopping: [
    {
      tag: "path",
      cls: "f",
      d: "M5 8h14l-.9 11a1.5 1.5 0 0 1-1.5 1.5H7.4A1.5 1.5 0 0 1 5.9 19z",
    },
    { tag: "path", cls: "os", d: "M9 8V6.5a3 3 0 0 1 6 0V8" },
  ],
  phone: [
    { tag: "rect", cls: "f", x: 6.5, y: 3, width: 11, height: 18, rx: 3.5 },
    { tag: "path", cls: "os", d: "M10.5 17.5h3" },
  ],
  friends: [
    { tag: "circle", cls: "f", cx: 9, cy: 7.5, r: 3.5 },
    { tag: "path", d: "M2.5 20.5v-1a5 5 0 0 1 5-5h3a5 5 0 0 1 5 5v1" },
    {
      tag: "path",
      cls: "os",
      d: "M16 4.25a3.5 3.5 0 0 1 0 6.5M21.5 20.5v-1a5 5 0 0 0-3.5-4.75",
    },
  ],
  chat: [
    {
      tag: "path",
      cls: "f",
      d: "M7 4.5h10A3.5 3.5 0 0 1 20.5 8v6a3.5 3.5 0 0 1-3.5 3.5h-7l-4.5 3.5v-3.65A3.5 3.5 0 0 1 3.5 14V8A3.5 3.5 0 0 1 7 4.5z",
    },
    { tag: "path", cls: "os", d: "M8 9.5h8M8 13h5" },
  ],
  gift: [
    { tag: "rect", cls: "f", x: 5, y: 12, width: 14, height: 8.5, rx: 1.5 },
    { tag: "rect", x: 3.5, y: 8, width: 17, height: 4, rx: 1 },
    { tag: "path", d: "M12 8v12.5" },
    {
      tag: "path",
      cls: "os",
      d: "M12 8C10.5 4 6.5 4 7.5 6.5 8 8 12 8 12 8zM12 8c1.5-4 5.5-4 4.5-1.5C16 8 12 8 12 8z",
    },
  ],
  pet: [
    {
      tag: "path",
      cls: "f",
      d: "M12 12c-3 0-5.5 3.5-5.5 6a2.5 2.5 0 0 0 2.5 2.5c1.2 0 1.8-.75 3-.75s1.8.75 3 .75a2.5 2.5 0 0 0 2.5-2.5c0-2.5-2.5-6-5.5-6z",
    },
    { tag: "circle", cls: "o", cx: 5.5, cy: 10, r: 1.75 },
    { tag: "circle", cls: "o", cx: 9.5, cy: 5.5, r: 1.75 },
    { tag: "circle", cls: "o", cx: 14.5, cy: 5.5, r: 1.75 },
    { tag: "circle", cls: "o", cx: 18.5, cy: 10, r: 1.75 },
  ],
  music: [
    { tag: "path", d: "M9 17.5V6l11-2.5v12" },
    { tag: "circle", cls: "f", cx: 6.5, cy: 17.5, r: 2.5 },
    { tag: "circle", cls: "o", cx: 17.5, cy: 15.5, r: 2.5 },
  ],
  headphones: [
    { tag: "path", d: "M3.5 18v-6a8.5 8.5 0 0 1 17 0v6" },
    {
      tag: "path",
      cls: "f",
      d: "M3.5 14h3a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1h-1a2 2 0 0 1-2-2z",
    },
    {
      tag: "path",
      cls: "o",
      d: "M20.5 14h-3a1 1 0 0 0-1 1v4.5a1 1 0 0 0 1 1h1a2 2 0 0 0 2-2z",
    },
  ],
  mic: [
    { tag: "rect", cls: "f", x: 9, y: 2.5, width: 6, height: 11.5, rx: 3 },
    {
      tag: "path",
      cls: "os",
      d: "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5v4M9 21.5h6",
    },
  ],
  camera: [
    {
      tag: "path",
      cls: "f",
      d: "M4 7h3l1.5-2.5h7L17 7h3a1.5 1.5 0 0 1 1.5 1.5v10A1.5 1.5 0 0 1 20 20H4a1.5 1.5 0 0 1-1.5-1.5v-10A1.5 1.5 0 0 1 4 7z",
    },
    { tag: "circle", cls: "o", cx: 12, cy: 13.25, r: 3.5 },
  ],
  art: [
    {
      tag: "path",
      cls: "f",
      d: "M12 3a9 9 0 0 0 0 18c1.2 0 1.8-.8 1.8-1.8 0-1.3-1-1.5-1-2.6 0-1 .8-1.6 1.8-1.6H17a4 4 0 0 0 4-4C21 6.6 17 3 12 3z",
    },
    { tag: "circle", cls: "o", cx: 7.5, cy: 11, r: 1.25 },
    { tag: "circle", cls: "o", cx: 10, cy: 7, r: 1.25 },
    { tag: "circle", cls: "o", cx: 14.75, cy: 7, r: 1.25 },
  ],
  games: [
    {
      tag: "path",
      cls: "f",
      d: "M7 7h10a5 5 0 0 1 5 5v1.5a3.5 3.5 0 0 1-6.25 2.15L14.5 14h-5l-1.25 1.65A3.5 3.5 0 0 1 2 13.5V12a5 5 0 0 1 5-5z",
    },
    { tag: "path", d: "M7 9.75v4M5 11.75h4" },
    { tag: "circle", cls: "o", cx: 16.25, cy: 11.75, r: 1.25 },
  ],
  movies: [
    { tag: "rect", cls: "f", x: 3, y: 4, width: 18, height: 16, rx: 2.5 },
    { tag: "path", d: "M7.5 4v16M16.5 4v16" },
    { tag: "path", cls: "os", d: "M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21" },
  ],
  sun: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 4 },
    {
      tag: "path",
      cls: "os",
      d: "M12 3.5v2M12 18.5v2M3.5 12h2M18.5 12h2M6 6l1.4 1.4M16.6 16.6 18 18M6 18l1.4-1.4M16.6 7.4 18 6",
    },
  ],
  sunrise: [
    { tag: "path", d: "M3 19h18" },
    { tag: "path", cls: "f", d: "M6.5 19a5.5 5.5 0 0 1 11 0z" },
    { tag: "path", cls: "os", d: "M12 5v3M5.3 8.8l1.8 1.8M18.7 8.8l-1.8 1.8" },
  ],
  moon: [
    {
      tag: "path",
      cls: "f",
      d: "M19.5 14.5A7.5 7.5 0 0 1 9.5 4.5a7.5 7.5 0 1 0 10 10z",
    },
    { tag: "circle", cls: "o", cx: 17.5, cy: 5.5, r: 1.2 },
  ],
  leaf: [
    {
      tag: "path",
      cls: "f",
      d: "M19.5 4.5c0 9-4.5 15-11 15-1.4 0-2.6-.3-3.5-.9-.6-.9-.9-2.1-.9-3.5 0-6.5 6-10.6 15.4-10.6z",
    },
    { tag: "path", cls: "os", d: "M3.5 20.5 12 12" },
  ],
  tree: [
    { tag: "path", cls: "f", d: "M12 2.5l6 8h-2.5l4 5.5h-15l4-5.5H6z" },
    { tag: "path", cls: "os", d: "M12 16v5.5" },
  ],
  globe: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    {
      tag: "path",
      cls: "os",
      d: "M3.5 12h17M12 3.5c2.3 2.3 3.5 5.2 3.5 8.5s-1.2 6.2-3.5 8.5c-2.3-2.3-3.5-5.2-3.5-8.5s1.2-6.2 3.5-8.5z",
    },
  ],
  car: [
    {
      tag: "path",
      d: "M5.5 10.5l1.75-4.25A2 2 0 0 1 9.1 5h5.8a2 2 0 0 1 1.85 1.25l1.75 4.25",
    },
    { tag: "rect", cls: "f", x: 3, y: 10.5, width: 18, height: 7, rx: 2.5 },
    { tag: "path", d: "M6.5 17.5v2M17.5 17.5v2" },
    { tag: "circle", cls: "o", cx: 7.25, cy: 14, r: 1.1 },
    { tag: "circle", cls: "o", cx: 16.75, cy: 14, r: 1.1 },
  ],
  shield: [
    {
      tag: "path",
      cls: "f",
      d: "M12 3.5l7 2.5v5.5c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z",
    },
    { tag: "path", cls: "ko", d: "M9 12.25l2 2 4-4.25" },
  ],
  ban: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "path", cls: "os", d: "M6 6l12 12" },
  ],
  smoking: [
    { tag: "rect", cls: "f", x: 2.5, y: 14.5, width: 11.5, height: 4, rx: 1.5 },
    { tag: "rect", cls: "o", x: 14, y: 14.5, width: 3.5, height: 4, rx: 1 },
    { tag: "path", d: "M20.5 14.5v4M17.5 11.5c0-2 2-2 2-4s-2-2-2-4" },
  ],
  alcohol: [
    { tag: "path", cls: "f", d: "M7.5 2.5h9v4.5a4.5 4.5 0 0 1-9 0z" },
    { tag: "path", d: "M12 11.5v9.5M8.5 21h7" },
    { tag: "path", cls: "os", d: "M7.75 5.5h8.5" },
  ],
  sweets: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 4.75 },
    { tag: "path", cls: "os", d: "M7.25 12L3 8v8zM16.75 12L21 8v8z" },
    { tag: "path", d: "M10 9.5l3.5 5" },
  ],
  tv: [
    { tag: "rect", cls: "f", x: 2.5, y: 6, width: 19, height: 13, rx: 2.5 },
    { tag: "path", d: "M8 21.5h8" },
    { tag: "path", cls: "os", d: "M8.5 2.5L12 6l3.5-3.5" },
  ],
  clock: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "path", d: "M12 7.5V12" },
    { tag: "path", cls: "os", d: "m12 12 3 2" },
  ],
  archive: [
    { tag: "rect", cls: "o", x: 3, y: 4, width: 18, height: 5, rx: 1.75 },
    {
      tag: "path",
      cls: "f",
      d: "M4.5 9h15v8.5a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3z",
    },
    { tag: "path", d: "M10 13h4" },
  ],
} satisfies Record<string, readonly IconPart[]>;

const CALENDAR_MONTH_PARTS: readonly IconPart[] = [
  { tag: "rect", cls: "f", x: 3.5, y: 5, width: 17, height: 15.5, rx: 3.5 },
  { tag: "path", d: "M8 3v3.5M16 3v3.5M3.5 10h17" },
  { tag: "circle", cls: "o", cx: 15.5, cy: 15.25, r: 1.5 },
];

const GROW_PARTS: readonly IconPart[] = [
  { tag: "path", d: "M20.5 3.5l-6 6M3.5 20.5l6-6" },
  { tag: "path", cls: "os", d: "M14.5 3.5h6v6M9.5 20.5h-6v-6" },
];

const CLOCK_PARTS: readonly IconPart[] = [
  { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
  { tag: "path", d: "M12 7.5V12" },
  { tag: "path", cls: "os", d: "m12 12 3 2" },
];

/**
 * Verbatim role-classed SVG definitions from SPEC-tokens-and-icons.md §4:
 * all 5 bottom-bar icons, all UI/header/routine icons, and all 24 habit icons.
 */
export const ICON_PARTS: Partial<Record<IconName, readonly IconPart[]>> = {
  ...NEW_ICON_PARTS,
  // ---- Bottom Bar (NI + TILES_TAB) ----
  today: [
    { tag: "rect", cls: "f", x: 3, y: 5, width: 18, height: 15.5, rx: 3.5 },
    { tag: "path", d: "M8 3v4M16 3v4" },
    { tag: "path", cls: "ko", d: "M8.75 13l2.25 2.25 4.25-4.5" },
  ],
  tiles: [
    {
      tag: "rect",
      cls: "f dp",
      x: 3.5,
      y: 3.5,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
    {
      tag: "rect",
      cls: "o dp",
      x: 13.25,
      y: 3.5,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
    {
      tag: "rect",
      cls: "f dp",
      x: 3.5,
      y: 13.25,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
    {
      tag: "rect",
      cls: "f dp",
      x: 13.25,
      y: 13.25,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
  ],
  journal: [
    {
      tag: "g",
      children: [
        {
          tag: "path",
          cls: "f",
          d: "M7 3.5h10.5A3.5 3.5 0 0 1 21 7v10a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V7A3.5 3.5 0 0 1 7 3.5z",
        },
        { tag: "path", cls: "o rb", d: "M13 3.5v6l2-1.5 2 1.5v-6" },
      ],
    },
  ],
  stats: [
    { tag: "rect", cls: "f br", x: 3.5, y: 12, width: 4, height: 8.5, rx: 1.5 },
    { tag: "rect", cls: "o br", x: 10, y: 3.5, width: 4, height: 17, rx: 1.5 },
    {
      tag: "rect",
      cls: "f br",
      x: 16.5,
      y: 8,
      width: 4,
      height: 12.5,
      rx: 1.5,
    },
  ],
  settings: [
    { tag: "path", d: "M3 7.5h9.5M17.5 7.5H21M3 16.5h3.5M11.5 16.5H21" },
    { tag: "circle", cls: "f k1", cx: 15, cy: 7.5, r: 2.5 },
    { tag: "circle", cls: "o k2", cx: 9, cy: 16.5, r: 2.5 },
  ],

  // ---- UI, Header & Routine Icons (NV2, RI, Diamond) ----
  cl: [{ tag: "path", d: "m14.5 6-6 6 6 6" }],
  cr: [{ tag: "path", d: "m9.5 6 6 6-6 6" }],
  pen: [
    { tag: "path", d: "M15.5 4.5a2.12 2.12 0 0 1 3 3L8 18l-4 1 1-4z" },
    { tag: "path", cls: "os", d: "M13.5 6.5l3 3" },
  ],
  trash: [
    {
      tag: "path",
      cls: "f",
      d: "M6 6.5l.9 12.1a2 2 0 0 0 2 1.9h6.2a2 2 0 0 0 2-1.9L18 6.5",
    },
    {
      tag: "path",
      cls: "os",
      d: "M4 6.5h16M9.5 6.5V4.75c0-.7.55-1.25 1.25-1.25h2.5c.7 0 1.25.55 1.25 1.25V6.5",
    },
  ],
  check: [
    { tag: "path", cls: "ko", pathLength: 1, d: "M5 12.5l4.5 4.5L19 7.5" },
  ],
  calendar: CALENDAR_MONTH_PARTS,
  calendarMonth: CALENDAR_MONTH_PARTS,
  layout: [
    { tag: "rect", cls: "o", x: 3.5, y: 3.5, width: 17, height: 7.25, rx: 1.5 },
    {
      tag: "rect",
      cls: "f",
      x: 3.5,
      y: 13.25,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
    {
      tag: "rect",
      cls: "f",
      x: 13.25,
      y: 13.25,
      width: 7.25,
      height: 7.25,
      rx: 1.5,
    },
  ],
  grow: GROW_PARTS,
  expand: GROW_PARTS,
  shrink: [
    { tag: "path", d: "M14 10l6.5-6.5M10 14l-6.5 6.5" },
    { tag: "path", cls: "os", d: "M14 4v6h6M10 20v-6H4" },
  ],
  diamond: [
    { tag: "path", cls: "f", d: "M6.5 4.5h11l3 4.5L12 20 3.5 9z" },
    { tag: "path", d: "M3.5 9h17M10 4.5 8.5 9 12 20l3.5-11L14 4.5" },
  ],
  later: CLOCK_PARTS,
  slip: [
    { tag: "circle", cls: "f", cx: 12, cy: 12, r: 8.5 },
    { tag: "path", cls: "os", d: "M9.5 9.5l5 5M14.5 9.5l-5 5" },
  ],
  crown: [{ tag: "path", cls: "f", d: "M2 18 4 7l5 5 3-7 3 7 5-5 2 11z" }],
  idea: [
    {
      tag: "path",
      cls: "f",
      d: "M12 2.5a6.5 6.5 0 0 0-3.7 11.8V17h7.4v-2.7A6.5 6.5 0 0 0 12 2.5z",
    },
    { tag: "path", cls: "os", d: "M9.5 20.5h5" },
  ],

  // ---- All 24 Habit Icons (HPI verbatim + 15 server icons with .f/.os roles) ----
};

function renderPart(part: IconPart, key: number): ReactNode {
  switch (part.tag) {
    case "path":
      return (
        <path
          key={key}
          className={part.cls}
          d={part.d}
          pathLength={part.pathLength}
        />
      );
    case "rect":
      return (
        <rect
          key={key}
          className={part.cls}
          x={part.x}
          y={part.y}
          width={part.width}
          height={part.height}
          rx={part.rx}
        />
      );
    case "circle":
      return (
        <circle
          key={key}
          className={part.cls}
          cx={part.cx}
          cy={part.cy}
          r={part.r}
        />
      );
    case "g":
      return (
        <g key={key} className={part.cls} transform={part.transform}>
          {part.children.map((child, index) => renderPart(child, index))}
        </g>
      );
  }
}

export interface HpIconProps {
  name: IconName;
  size?: number;
  color?: string;
  width?: number;
  /** Activates role fills (.f, .o, .os, .ko) when not controlled by a parent class. */
  active?: boolean;
  className?: string;
  style?: CSSProperties;
}

export function HpIcon({
  name,
  size = 20,
  color = "currentColor",
  width = 1.8,
  active = false,
  className,
  style,
}: HpIconProps) {
  const parts = ICON_PARTS[name];
  const cls = ["hp-nv", active ? "is-active" : "", className ?? ""]
    .filter(Boolean)
    .join(" ");
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke={color}
      strokeWidth={width}
      strokeLinecap="round"
      strokeLinejoin="round"
      overflow="visible"
      aria-hidden="true"
      className={cls}
      style={style}
    >
      {parts ? (
        parts.map((part, index) => renderPart(part, index))
      ) : (
        <path d={ICONS[name as keyof typeof ICONS]} />
      )}
    </svg>
  );
}

/** Alias for HpIcon. */
export const Icon = HpIcon;
