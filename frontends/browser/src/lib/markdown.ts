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

function applyWrap(
  value: string,
  start: number,
  end: number,
  marker: "**" | "*",
): TextEditResult {
  const s = Math.max(0, Math.min(start, value.length));
  const e = Math.max(s, Math.min(end, value.length));
  const len = marker.length;
  const before = value.slice(0, s);
  const selected = value.slice(s, e);
  const after = value.slice(e);

  // Unwrap if selection is already wrapped with the marker.
  if (
    s >= len &&
    before.endsWith(marker) &&
    after.startsWith(marker) &&
    !(marker === "*" && before.endsWith("**") && after.startsWith("**"))
  ) {
    return {
      value: before.slice(0, -len) + selected + after.slice(len),
      selectionStart: s - len,
      selectionEnd: e - len,
    };
  }

  if (s === e) {
    return {
      value: before + marker + marker + after,
      selectionStart: s + len,
      selectionEnd: s + len,
    };
  }

  return {
    value: before + marker + selected + marker + after,
    selectionStart: s + len,
    selectionEnd: e + len,
  };
}

export function applyBold(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  return applyWrap(value, selectionStart, selectionEnd, "**");
}

export function applyItalic(
  value: string,
  selectionStart: number,
  selectionEnd: number,
): TextEditResult {
  return applyWrap(value, selectionStart, selectionEnd, "*");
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
