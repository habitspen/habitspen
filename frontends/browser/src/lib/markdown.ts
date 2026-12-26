// Safe, pure-TypeScript Markdown parser and composer toolbar helpers.
// Supports paragraphs, line breaks, bullet lists (- / *), **bold**, and *italic*.
// Raw HTML and javascript: links stay plain literal text (zero dangerouslySetInnerHTML).

export type InlineToken =
  | { type: "text"; text: string }
  | { type: "bold"; children: InlineToken[] }
  | { type: "italic"; children: InlineToken[] }
  | { type: "underline"; children: InlineToken[] }
  | { type: "tag"; tag: string; raw: string };

export const INLINE_TAG_RE =
  /(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])/g;
const INLINE_TAG_START_RE =
  /^#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])/;

export type MarkdownBlock =
  | { type: "paragraph"; lines: InlineToken[][] }
  | { type: "list"; items: InlineToken[][] };

function pushText(out: InlineToken[], text: string): void {
  if (!text) return;
  const prev = out[out.length - 1];
  if (prev && prev.type === "text") {
    prev.text += text;
  } else {
    out.push({ type: "text", text });
  }
}

// The phone writer's buttons put asterisks side by side: `***Wow***` is bold and
// italic, `*a***b**` is italic "a" followed by bold "b". The rules below read
// such runs; `journal_markdown.dart` and the Kotlin app's `JournalText.kt`
// follow the same ones, and all three are tested with
// `shared/journal-format-cases.json`.

/**
 * How many asterisks stand side by side from [at] on, counted up to four: the
 * rules need no more, and a very long row of them stays quick to read.
 */
function starsAt(input: string, at: number): number {
  let end = at;
  while (end < at + 4 && input[end] === "*") end += 1;
  return end - at;
}

function isSpaceAt(input: string, at: number): boolean {
  return input[at].trim() === "";
}

/**
 * Whether the `***` at [at] is italic around bold, as in `***a** b*`: the next
 * asterisks close the bold alone.
 */
function opensItalicFirst(input: string, at: number): boolean {
  if (starsAt(input, at) !== 3) return false;
  const next = input.indexOf("*", at + 3);
  return next !== -1 && starsAt(input, next) === 2;
}

/**
 * Whether the `**` at [at], inside italic, ends one italic stretch and starts
 * the next, as in `*a**__b__*`: no spaces around it and `__` on one side only.
 */
function splitsItalic(input: string, at: number): boolean {
  if (at === 0 || at + 2 >= input.length) return false;
  if (isSpaceAt(input, at - 1) || isSpaceAt(input, at + 2)) return false;
  const underlineBefore = at >= 2 && input.startsWith("__", at - 2);
  const underlineAfter = input.startsWith("__", at + 2);
  return underlineBefore !== underlineAfter;
}

/**
 * Where the `**` that closes bold starts. If italic was opened inside, the first
 * asterisk of a run of three or more closes that italic.
 */
function findClosingBold(input: string, from: number): number {
  let italicOpen = false;
  let i = from;
  while (i < input.length) {
    if (input[i] !== "*") {
      i += 1;
      continue;
    }
    const stars = starsAt(input, i);
    if (stars === 1) {
      italicOpen =
        !italicOpen && i + 1 < input.length && !isSpaceAt(input, i + 1);
      i += 1;
    } else if (italicOpen && stars >= 3) {
      return i + 1;
    } else if (i > from) {
      return i;
    } else {
      i += 1;
    }
  }
  return -1;
}

/**
 * Where the `*` that closes italic stands. A `**` pair is bold inside the italic
 * and is stepped over.
 */
function findClosingItalic(input: string, from: number): number {
  let boldOpen = false;
  let i = from;
  while (i < input.length) {
    if (input[i] !== "*") {
      i += 1;
      continue;
    }
    const stars = starsAt(input, i);
    if (stars === 1) {
      if (i > from) return i;
      i += 1;
    } else if (stars >= 3 && i > from) {
      return boldOpen ? i + 2 : i;
    } else if (stars === 2 && !boldOpen && i > from && splitsItalic(input, i)) {
      return i;
    } else {
      boldOpen = !boldOpen;
      i += 2;
    }
  }
  return -1;
}

/** Where the `__` that closes underline starts, after at least one character. */
function findClosingUnderline(input: string, from: number): number {
  return from < input.length ? input.indexOf("__", from + 1) : -1;
}

export function parseInline(input: string): InlineToken[] {
  const tokens: InlineToken[] = [];
  let i = 0;
  while (i < input.length) {
    if (input.startsWith("**", i) && !opensItalicFirst(input, i)) {
      const close = findClosingBold(input, i + 2);
      if (close !== -1) {
        const inner = input.slice(i + 2, close);
        if (inner.trim().length > 0) {
          tokens.push({ type: "bold", children: parseInline(inner) });
          i = close + 2;
          continue;
        }
      }
      pushText(tokens, "**");
      i += 2;
      continue;
    }
    if (input.startsWith("__", i)) {
      const close = findClosingUnderline(input, i + 2);
      if (close !== -1) {
        const inner = input.slice(i + 2, close);
        if (inner.trim().length > 0) {
          tokens.push({ type: "underline", children: parseInline(inner) });
          i = close + 2;
          continue;
        }
      }
      pushText(tokens, "__");
      i += 2;
      continue;
    }
    if (input[i] === "*") {
      const close = findClosingItalic(input, i + 1);
      if (close !== -1) {
        const inner = input.slice(i + 1, close);
        if (inner.trim().length > 0) {
          tokens.push({ type: "italic", children: parseInline(inner) });
          i = close + 1;
          continue;
        }
      }
      pushText(tokens, "*");
      i += 1;
      continue;
    }
    if (input[i] === "#") {
      const precededByWord = i > 0 && /[A-Za-z0-9_/]/.test(input[i - 1]);
      if (!precededByWord) {
        const match = INLINE_TAG_START_RE.exec(input.slice(i));
        if (match) {
          tokens.push({
            type: "tag",
            tag: match[1].toLowerCase(),
            raw: match[0],
          });
          i += match[0].length;
          continue;
        }
      }
      pushText(tokens, "#");
      i += 1;
      continue;
    }
    const nextStar = input.indexOf("*", i);
    const nextHash = input.indexOf("#", i);
    const nextUnder = input.indexOf("__", i);
    let nextSpecial = -1;
    for (const candidate of [nextStar, nextHash, nextUnder]) {
      if (candidate !== -1 && (nextSpecial === -1 || candidate < nextSpecial)) {
        nextSpecial = candidate;
      }
    }
    if (nextSpecial === -1) {
      pushText(tokens, input.slice(i));
      break;
    }
    pushText(tokens, input.slice(i, nextSpecial));
    i = nextSpecial;
  }
  return tokens;
}

const BULLET_LINE_RE = /^[ \t]*[-*][ \t]+(.*)$/;

export function parseMarkdown(source: string): MarkdownBlock[] {
  const normalized = source.replace(/\r\n?/g, "\n");
  const rawLines = normalized.split("\n");
  const blocks: MarkdownBlock[] = [];
  let paragraphLines: InlineToken[][] = [];
  let listItems: InlineToken[][] = [];

  const flushParagraph = () => {
    if (paragraphLines.length > 0) {
      blocks.push({ type: "paragraph", lines: paragraphLines });
      paragraphLines = [];
    }
  };
  const flushList = () => {
    if (listItems.length > 0) {
      blocks.push({ type: "list", items: listItems });
      listItems = [];
    }
  };

  for (const line of rawLines) {
    if (line.trim() === "") {
      flushParagraph();
      flushList();
      continue;
    }
    const bulletMatch = BULLET_LINE_RE.exec(line);
    if (bulletMatch) {
      flushParagraph();
      listItems.push(parseInline(bulletMatch[1]));
    } else {
      flushList();
      paragraphLines.push(parseInline(line));
    }
  }
  flushParagraph();
  flushList();
  return blocks;
}

export interface TextEditResult {
  value: string;
  selectionStart: number;
  selectionEnd: number;
}

// The writer's Bold, Italic and Underline buttons. The text box shows the marks
// themselves, so a button reads the words and their marks, changes one mark and
// writes the stretch again the way the phone apps store it. With nothing
// selected the text stays as it is: as in the phone's writer, the button is
// remembered and applied to what is typed next, so no empty marks are left.

const MARK_BIT = { bold: 1, italic: 2, underline: 4 } as const;
const MARKERS = [
  [MARK_BIT.bold, "**"],
  [MARK_BIT.italic, "*"],
  [MARK_BIT.underline, "__"],
] as const;

export type Mark = keyof typeof MARK_BIT;

/** A character that is shown (not part of a mark): where, and its marks. */
interface ShownChar {
  at: number;
  mask: number;
}

/**
 * Walks parsed tokens back over the text they were read from, adding every
 * shown character to [out]. Answers where the tokens end.
 */
function findShown(
  tokens: readonly InlineToken[],
  at: number,
  mask: number,
  out: ShownChar[],
): number {
  for (const token of tokens) {
    if (token.type === "text" || token.type === "tag") {
      const text = token.type === "text" ? token.text : token.raw;
      for (let k = 0; k < text.length; k += 1) out.push({ at: at + k, mask });
      at += text.length;
    } else {
      const width = token.type === "italic" ? 1 : 2;
      const inner = mask | MARK_BIT[token.type];
      at = findShown(token.children, at + width, inner, out) + width;
    }
  }
  return at;
}

/** One top-level stretch of a line: formatted, or plain between formatted. */
interface Part {
  start: number;
  end: number;
  chars: ShownChar[];
  marked: boolean;
}

/** A line of the text, with its bullet (if any) set aside. */
interface Line {
  from: number;
  text: string;
  prefix: number;
  body: string;
  parts: Part[];
}

function readLine(text: string, from: number): Line {
  const bullet = BULLET_LINE_RE.exec(text);
  const prefix = bullet ? text.length - bullet[1].length : 0;
  const body = text.slice(prefix);
  let at = 0;
  const parts = parseInline(body).map((token) => {
    const chars: ShownChar[] = [];
    const start = at;
    at = findShown([token], at, 0, chars);
    const marked = token.type !== "text" && token.type !== "tag";
    return { start, end: at, chars, marked };
  });
  return { from, text, prefix, body, parts };
}

/** The line the position [at] is on. */
function lineAround(value: string, at: number): Line {
  const from = at === 0 ? 0 : value.lastIndexOf("\n", at - 1) + 1;
  const end = value.indexOf("\n", at);
  return readLine(value.slice(from, end === -1 ? value.length : end), from);
}

/**
 * Writes characters with their marks the way the phone apps store them, with
 * spaces at either end of a stretch left outside its marks. [at] says where
 * each character landed.
 */
function writeMarked(chars: readonly { char: string; mask: number }[]): {
  text: string;
  at: number[];
} {
  let text = "";
  const at: number[] = [];
  let i = 0;
  while (i < chars.length) {
    const { mask } = chars[i];
    let j = i + 1;
    while (j < chars.length && chars[j].mask === mask) j += 1;
    const run = chars
      .slice(i, j)
      .map((c) => c.char)
      .join("");
    const core = run.trim();
    const lead = run.length - run.trimStart().length;
    const marks = core ? MARKERS.filter(([bit]) => mask & bit) : [];
    const open = marks.map(([, mark]) => mark).join("");
    const close = marks
      .map(([, mark]) => mark)
      .reverse()
      .join("");
    for (let k = 0; k < run.length; k += 1) {
      const opened = k >= lead ? open.length : 0;
      const closed = k >= lead + core.length ? close.length : 0;
      at.push(text.length + k + opened + closed);
    }
    text += core
      ? run.slice(0, lead) + open + core + close + run.slice(lead + core.length)
      : run;
    i = j;
  }
  return { text, at };
}

/** Widens a stretch over formatted neighbours, which may share asterisks. */
function widen(
  parts: readonly Part[],
  first: number,
  last: number,
): [number, number] {
  while (parts[first - 1]?.marked) first -= 1;
  while (parts[last + 1]?.marked) last += 1;
  return [first, last];
}

/** The marks a letter typed at [at] would get. */
function marksAt(value: string, at: number): number {
  const probe = value.slice(0, at) + "x" + value.slice(at);
  const line = lineAround(probe, at);
  const inBody = at - line.from - line.prefix;
  const found = line.parts
    .flatMap((part) => part.chars)
    .find((c) => c.at === inBody);
  return found ? found.mask : 0;
}

/**
 * Puts [typed] with the marks [mask] at [at] and writes the stretch around it
 * again. The answer's cursor stands right after what was typed.
 */
function typeAt(
  value: string,
  at: number,
  typed: string,
  mask: number,
): TextEditResult {
  const line = lineAround(value, at);
  const inBody = at - line.from - line.prefix;
  const caret = (to: number, text: string) => ({
    value: text,
    selectionStart: to,
    selectionEnd: to,
  });
  if (inBody < 0) {
    return caret(
      at + typed.length,
      value.slice(0, at) + typed + value.slice(at),
    );
  }
  const touching = line.parts.flatMap((part, i) =>
    part.start <= inBody && inBody <= part.end ? [i] : [],
  );
  let start = 0;
  let end = 0;
  let chars: ShownChar[] = [];
  if (touching.length > 0) {
    const [first, last] = widen(
      line.parts,
      touching[0],
      touching[touching.length - 1],
    );
    start = line.parts[first].start;
    end = line.parts[last].end;
    chars = line.parts.slice(first, last + 1).flatMap((part) => part.chars);
  }
  const letters = chars.map((c) => ({ char: line.body[c.at], mask: c.mask }));
  const index = chars.filter((c) => c.at < inBody).length;
  letters.splice(
    index,
    0,
    ...typed.split("").map((char) => ({
      char,
      mask: char === "\n" ? 0 : mask,
    })),
  );
  const written = writeMarked(letters);
  const bodyAt = line.from + line.prefix;
  return caret(
    bodyAt + start + written.at[index + typed.length - 1] + 1,
    value.slice(0, bodyAt + start) + written.text + value.slice(bodyAt + end),
  );
}

/** The shown characters between [start] and [end] that aren't spaces. */
function pickedIn(line: Line, start: number, end: number): ShownChar[] {
  const bodyAt = line.from + line.prefix;
  return line.parts
    .flatMap((part) => part.chars)
    .filter(
      (c) =>
        bodyAt + c.at >= start &&
        bodyAt + c.at < end &&
        line.body[c.at].trim() !== "",
    );
}

function linesOf(value: string): Line[] {
  let from = 0;
  return value.split("\n").map((text) => {
    const line = readLine(text, from);
    from += text.length + 1;
    return line;
  });
}

/**
 * A button pressed with words selected. The mark comes off if all of them have
 * it, and goes on all of them otherwise; every other mark stays.
 */
function toggleSelected(
  value: string,
  start: number,
  end: number,
  bit: number,
): TextEditResult {
  const lines = linesOf(value);
  const all = lines.flatMap((line) => pickedIn(line, start, end));
  if (all.length === 0) {
    return { value, selectionStart: start, selectionEnd: end };
  }
  const off = all.every((c) => c.mask & bit);

  let out = "";
  let from = -1;
  let to = -1;
  lines.forEach((line, n) => {
    if (n > 0) out += "\n";
    if (pickedIn(line, start, end).length === 0) {
      out += line.text;
      return;
    }
    const bodyAt = line.from + line.prefix;
    const selected = (c: ShownChar) =>
      bodyAt + c.at >= start && bodyAt + c.at < end;
    const [first, last] = widen(
      line.parts,
      line.parts.findIndex((part) => part.chars.some(selected)),
      line.parts.findLastIndex((part) => part.chars.some(selected)),
    );
    const chars = line.parts
      .slice(first, last + 1)
      .flatMap((part) => part.chars);
    const written = writeMarked(
      chars.map((c) => ({
        char: line.body[c.at],
        mask: !selected(c) ? c.mask : off ? c.mask & ~bit : c.mask | bit,
      })),
    );
    out += line.text.slice(0, line.prefix + line.parts[first].start);
    chars.forEach((c, i) => {
      if (!selected(c)) return;
      if (from === -1) from = out.length + written.at[i];
      to = out.length + written.at[i] + 1;
    });
    out += written.text + line.body.slice(line.parts[last].end);
  });
  return { value: out, selectionStart: from, selectionEnd: to };
}

function toggleMark(
  value: string,
  selectionStart: number,
  selectionEnd: number,
  mark: Mark,
): TextEditResult {
  const s = Math.max(0, Math.min(selectionStart, value.length));
  const e = Math.max(s, Math.min(selectionEnd, value.length));
  return s === e
    ? { value, selectionStart: s, selectionEnd: e }
    : toggleSelected(value, s, e, MARK_BIT[mark]);
}

export function applyBold(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  return toggleMark(value, selectionStart, selectionEnd, "bold");
}

export function applyItalic(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  return toggleMark(value, selectionStart, selectionEnd, "italic");
}

export function applyUnderline(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  return toggleMark(value, selectionStart, selectionEnd, "underline");
}

/** A style picked with nothing selected, waiting for the words to be typed. */
export interface WaitingMarks {
  /** The text and cursor as they stood when the style was picked. */
  text: string;
  at: number;
  mask: number;
}

/** A button pressed with nothing selected. Null when nothing needs to wait. */
export function waitForTyping(
  value: string,
  at: number,
  mark: Mark,
  waiting: WaitingMarks | null,
): WaitingMarks | null {
  const here = marksAt(value, at);
  const held = waiting && waiting.at === at ? waiting.mask : here;
  const mask = held ^ MARK_BIT[mark];
  return mask === here ? null : { text: value, at, mask };
}

/**
 * The text box's new [value] after typing while a style was waiting: the typed
 * words get the style. [edit] is null when the text box is already right.
 */
export function typedWith(
  waiting: WaitingMarks,
  value: string,
): { edit: TextEditResult | null; waiting: WaitingMarks | null } {
  const { text, at, mask } = waiting;
  const length = value.length - text.length;
  const typed = value.slice(at, at + Math.max(0, length));
  if (length <= 0 || value !== text.slice(0, at) + typed + text.slice(at)) {
    return { edit: null, waiting: null };
  }
  // Spaces never carry marks; the style waits for the next word.
  const later = (next: string, to: number) => ({ text: next, at: to, mask });
  if (typed.trim() === "") {
    return {
      edit: null,
      waiting: typed.includes("\n") ? null : later(value, at + length),
    };
  }
  const edit = typeAt(text, at, typed, mask);
  return {
    edit,
    waiting: /\s$/.test(typed) ? later(edit.value, edit.selectionStart) : null,
  };
}

/** Which of the three buttons show as on. */
export function activeMarks(
  value: string,
  start: number,
  end: number,
  waiting: WaitingMarks | null = null,
): Record<Mark, boolean> {
  let mask = 0;
  if (start === end) {
    mask = waiting?.at === start ? waiting.mask : marksAt(value, start);
  } else {
    const picked = linesOf(value).flatMap((line) => pickedIn(line, start, end));
    if (picked.length > 0) mask = picked.reduce((all, c) => all & c.mask, 7);
  }
  return {
    bold: (mask & MARK_BIT.bold) !== 0,
    italic: (mask & MARK_BIT.italic) !== 0,
    underline: (mask & MARK_BIT.underline) !== 0,
  };
}

/**
 * Enter inside formatted words would leave the marks on two lines, where they
 * read as asterisks. Answers the text with each half closed, or null when a
 * plain Enter is right.
 */
export function breakLine(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult | null {
  if (selectionStart !== selectionEnd || !marksAt(value, selectionStart)) {
    return null;
  }
  return typeAt(value, selectionStart, "\n", 0);
}

/** Extracts up to [limit] unique lowercase inline #tags from [body]. */
export function extractInlineTags(body: string, limit = 10): string[] {
  const out: string[] = [];
  const seen = new Set<string>();
  INLINE_TAG_RE.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = INLINE_TAG_RE.exec(body)) !== null) {
    const tag = match[1].toLowerCase();
    if (seen.has(tag)) continue;
    seen.add(tag);
    out.push(tag);
    if (out.length >= limit) break;
  }
  return out;
}

/**
 * Extracts inline #tags from [body] while preserving any [legacyTags] that were
 * not inline in [originalBody]. Deleting an inline #tag from [body] removes it.
 */
export function mergeEntryTags(
  body: string,
  legacyTags: readonly string[] = [],
  originalBody = "",
  limit = 10,
): string[] {
  const inlineNow = extractInlineTags(body, limit);
  const inlineOrig = new Set(extractInlineTags(originalBody, limit));
  const out = [...inlineNow];
  const seen = new Set(out);
  for (const raw of legacyTags) {
    const tag = raw.trim().toLowerCase();
    if (!tag || inlineOrig.has(tag) || seen.has(tag)) continue;
    seen.add(tag);
    out.push(tag);
    if (out.length >= limit) break;
  }
  return out;
}

/** Inserts "#" (with a leading space if preceded by non-whitespace) at cursor. */
export function insertHashTag(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  const s = Math.max(0, Math.min(selectionStart, value.length));
  const e = Math.max(s, Math.min(selectionEnd, value.length));
  const before = value.slice(0, s);
  const needsSpace = before.length > 0 && !/\s$/.test(before);
  const insert = needsSpace ? " #" : "#";
  const caret = s + insert.length;
  return {
    value: before + insert + value.slice(e),
    selectionStart: caret,
    selectionEnd: caret,
  };
}

export function applyBullet(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  const s = Math.max(0, Math.min(selectionStart, value.length));
  const e = Math.max(s, Math.min(selectionEnd, value.length));
  const lineStart = value.lastIndexOf("\n", Math.max(0, s - 1)) + 1;
  const endSearch = e > s && value[e - 1] === "\n" ? e - 1 : e;
  const nextNewline = value.indexOf("\n", endSearch);
  const lineEnd = nextNewline === -1 ? value.length : nextNewline;

  const block = value.slice(lineStart, lineEnd);
  const lines = block.split("\n");
  const allBulleted = lines.every((l) => /^[ \t]*[-*][ \t]+/.test(l));

  const nextLines = lines.map((l) =>
    allBulleted ? l.replace(/^[ \t]*[-*][ \t]+/, "") : `- ${l}`,
  );
  const replaced = nextLines.join("\n");
  const deltaFirst = nextLines[0].length - lines[0].length;
  const deltaTotal = replaced.length - block.length;

  return {
    value: value.slice(0, lineStart) + replaced + value.slice(lineEnd),
    selectionStart: Math.max(lineStart, s + deltaFirst),
    selectionEnd: Math.max(lineStart, e + deltaTotal),
  };
}
