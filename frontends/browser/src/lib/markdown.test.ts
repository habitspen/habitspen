import { readFileSync } from "node:fs";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { MarkdownBody } from "@/components/journal/markdown-body";
import {
  activeMarks,
  applyBold,
  applyBullet,
  applyItalic,
  applyUnderline,
  breakLine,
  extractInlineTags,
  type InlineToken,
  insertHashTag,
  mergeEntryTags,
  parseInline,
  parseMarkdown,
  typedWith,
  type WaitingMarks,
  waitForTyping,
} from "./markdown";

/**
 * What is shown, with the marks of each stretch as `b`, `i` and `u`; neighbours
 * with the same marks are one stretch.
 */
function spansOf(pieces: readonly [string, string][]): [string, string][] {
  const out: [string, string][] = [];
  for (const [text, marks] of pieces) {
    const last = out[out.length - 1];
    if (last && last[1] === marks) last[0] += text;
    else out.push([text, marks]);
  }
  return out;
}

const LETTERS = { bold: "b", italic: "i", underline: "u" } as const;

function pieces(
  tokens: readonly InlineToken[],
  marks: ReadonlySet<string> = new Set(),
): [string, string][] {
  const shown = ["b", "i", "u"].filter((m) => marks.has(m)).join("");
  return tokens.flatMap((token): [string, string][] => {
    if (token.type === "text") return [[token.text, shown]];
    if (token.type === "tag") return [[token.raw, shown]];
    return pieces(token.children, new Set([...marks, LETTERS[token.type]]));
  });
}

/**
 * What the phone apps store for words typed one after the other, each with its
 * marks (bold 1, italic 2, underline 4). The website has no rich writer of its
 * own, so this repeats theirs.
 */
function stored(runs: readonly [string, number][]): string {
  const merged: [string, number][] = [];
  for (const [text, mask] of runs) {
    const last = merged[merged.length - 1];
    if (last && last[1] === mask) last[0] += text;
    else merged.push([text, mask]);
  }
  return merged
    .map(([text, mask]) => {
      const open = [
        mask & 1 ? "**" : "",
        mask & 2 ? "*" : "",
        mask & 4 ? "__" : "",
      ];
      return open.join("") + text + [...open].reverse().join("");
    })
    .join("");
}

const shared = JSON.parse(
  readFileSync(
    new URL("../../../../shared/journal-format-cases.json", import.meta.url),
    "utf8",
  ),
) as { cases: { text: string; spans: [string, string][] }[] };

describe("bold, italic and underline together", () => {
  it.each(shared.cases)("reads $text as the phone apps do", (c) => {
    expect(spansOf(pieces(parseInline(c.text)))).toEqual(c.spans);
  });

  it("reads back every mix a phone can store side by side", () => {
    const words = ["one", ".", "é", "two"];
    // Eight kinds of writing in each of four places: 8 to the fourth.
    for (let n = 0; n < 4096; n += 1) {
      const runs = words.map((word, i): [string, number] => [
        word,
        (n >> (3 * i)) & 7,
      ]);
      const text = stored(runs);
      const expected = runs.map(([word, mask]): [string, string] => [
        word,
        (mask & 1 ? "b" : "") + (mask & 2 ? "i" : "") + (mask & 4 ? "u" : ""),
      ]);
      expect(spansOf(pieces(parseInline(text))), text).toEqual(
        spansOf(expected),
      );
    }
  });
});

describe("markdown parser", () => {
  it("parses bold, italic, nested, and adjacent formatting", () => {
    expect(parseInline("**bold** and *italic*")).toEqual([
      { type: "bold", children: [{ type: "text", text: "bold" }] },
      { type: "text", text: " and " },
      { type: "italic", children: [{ type: "text", text: "italic" }] },
    ]);

    expect(parseInline("**bold *nested* text**")).toEqual([
      {
        type: "bold",
        children: [
          { type: "text", text: "bold " },
          { type: "italic", children: [{ type: "text", text: "nested" }] },
          { type: "text", text: " text" },
        ],
      },
    ]);

    expect(parseInline("**a***b*")).toEqual([
      { type: "bold", children: [{ type: "text", text: "a" }] },
      { type: "italic", children: [{ type: "text", text: "b" }] },
    ]);

    expect(parseInline("__underlined__ and **__both__**")).toEqual([
      { type: "underline", children: [{ type: "text", text: "underlined" }] },
      { type: "text", text: " and " },
      {
        type: "bold",
        children: [
          { type: "underline", children: [{ type: "text", text: "both" }] },
        ],
      },
    ]);

    const html = renderToStaticMarkup(
      createElement(MarkdownBody, {
        text: "Keep __focus__ and snake_case intact",
      }),
    );
    expect(html).toContain("<u>focus</u>");
    expect(html).toContain("snake_case");
  });

  it("parses paragraphs, line breaks, and bullet lists (- and *)", () => {
    const blocks = parseMarkdown(
      "First line\nSecond line\n\n- One\n* Two\n\nClosing thought",
    );
    expect(blocks).toHaveLength(3);
    expect(blocks[0]).toMatchObject({ type: "paragraph" });
    if (blocks[0].type === "paragraph") {
      expect(blocks[0].lines).toHaveLength(2);
    }
    expect(blocks[1]).toEqual({
      type: "list",
      items: [[{ type: "text", text: "One" }], [{ type: "text", text: "Two" }]],
    });
    expect(blocks[2]).toMatchObject({ type: "paragraph" });
  });

  it("refuses raw HTML and javascript: links as harmless literal text", () => {
    const xss =
      "<script>alert(1)</script> <img src=x onerror=alert(1)> [x](javascript:alert(1))";
    const html = renderToStaticMarkup(
      createElement(MarkdownBody, { text: xss }),
    );
    expect(html).not.toContain("<script>");
    expect(html).not.toContain("<img");
    expect(html).not.toContain("href=");
    expect(html).toContain("&lt;script&gt;alert(1)&lt;/script&gt;");
    expect(html).toContain("[x](javascript:alert(1))");
  });
});

describe("pressing I on words that are italic", () => {
  /** Presses I with the part in [brackets] selected; answers the same way. */
  function pressI(marked: string): string {
    const start = marked.indexOf("[");
    const end = marked.indexOf("]") - 1;
    const next = applyItalic(marked.replace(/[[\]]/g, ""), start, end);
    const { value, selectionStart: from, selectionEnd: to } = next;
    return `${value.slice(0, from)}[${value.slice(from, to)}]${value.slice(to)}`;
  }

  it.each([
    ["bold italic words", "***[Wow]***", "**[Wow]**"],
    [
      "bold italic words in a sentence",
      "I said ***[very good]*** today",
      "I said **[very good]** today",
    ],
    ["a selection that takes the marks along", "[***Wow***]", "**[Wow]**"],
    ["bold, italic and underline", "***__[Wow]__***", "**__[Wow]__**"],
    ["italic and underline", "*__[Wow]__*", "__[Wow]__"],
    [
      "one word inside a bold italic stretch",
      "***very [good] day***",
      "***very*** **[good]** ***day***",
    ],
    ["a list line", "- ***[Wow]***", "- **[Wow]**"],
    ["two lines", "***[one***\n***two]***", "**[one**\n**two]**"],
  ])("takes only the italic off %s", (_, before, after) => {
    expect(pressI(before)).toBe(after);
  });

  it.each([
    ["plain words", "[Wow]", "*[Wow]*"],
    ["bold words", "**[Wow]**", "***[Wow]***"],
    ["italic words", "*[Wow]*", "[Wow]"],
    ["nothing selected", "Wow[]", "Wow[]"],
  ])("still works on %s", (_, before, after) => {
    expect(pressI(before)).toBe(after);
  });

  it("leaves every other mark alone, in every mix a phone can store", () => {
    const words = ["one", ".", "\u00e9", "two"];
    const shown = (mask: number) =>
      (mask & 1 ? "b" : "") + (mask & 2 ? "i" : "") + (mask & 4 ? "u" : "");
    for (let n = 0; n < 4096; n += 1) {
      const masks = words.map((_, i) => (n >> (3 * i)) & 7);
      const text = stored(words.map((word, i) => [word, masks[i]]));
      // Every unbroken run of italic words, as a selection.
      for (let from = 0; from < words.length; from += 1) {
        for (let to = from; to < words.length && masks[to] & 2; to += 1) {
          const start = text.indexOf(words[from]);
          const end = text.indexOf(words[to]) + words[to].length;
          const next = applyItalic(text, start, end);
          const expected = words.map((word, i): [string, string] => [
            word,
            shown(i >= from && i <= to ? masks[i] & ~2 : masks[i]),
          ]);
          expect(
            spansOf(pieces(parseInline(next.value))),
            `${text}: ${words.slice(from, to + 1).join("")}`,
          ).toEqual(spansOf(expected));
        }
      }
    }
  });
});

describe("the writer's Bold, Italic and Underline buttons", () => {
  const BUTTONS = { B: applyBold, I: applyItalic, U: applyUnderline } as const;

  /** `[words]` is a selection, `|` a cursor; answers in the same way. */
  function read(marked: string): [string, number, number] {
    const caret = marked.indexOf("|");
    if (caret !== -1) return [marked.replace("|", ""), caret, caret];
    const start = marked.indexOf("[");
    return [marked.replace(/[[\]]/g, ""), start, marked.indexOf("]") - 1];
  }

  function show(value: string, from: number, to: number): string {
    if (from === to) return `${value.slice(0, from)}|${value.slice(from)}`;
    return `${value.slice(0, from)}[${value.slice(from, to)}]${value.slice(to)}`;
  }

  function press(button: keyof typeof BUTTONS, marked: string): string {
    const next = BUTTONS[button](...read(marked));
    return show(next.value, next.selectionStart, next.selectionEnd);
  }

  const MARKS = { B: "bold", I: "italic", U: "underline" } as const;

  /** Presses buttons, types and presses Enter, as the text box does. */
  function write(start: string, steps: readonly string[]): string {
    let [value, from, to] = read(start);
    let waiting: WaitingMarks | null = null;
    for (const step of steps) {
      if (step === "B" || step === "I" || step === "U") {
        waiting = waitForTyping(value, from, MARKS[step], waiting);
        continue;
      }
      const enter = step === "\n" ? breakLine(value, from, to) : null;
      if (enter) {
        [value, from, to, waiting] = [
          enter.value,
          enter.selectionStart,
          enter.selectionEnd,
          null,
        ];
        continue;
      }
      value = value.slice(0, from) + step + value.slice(to);
      from = to = from + step.length;
      if (!waiting) continue;
      const after = typedWith(waiting, value);
      if (after.edit) {
        value = after.edit.value;
        from = to = after.edit.selectionStart;
      }
      waiting = after.waiting;
    }
    return show(value, from, to);
  }

  it.each([
    ["the last word of bold words", "**one [two]**", "**one** [two]"],
    ["the first word of bold words", "**[one] two**", "[one] **two**"],
    ["underlined bold words", "**__[Wow]__**", "__[Wow]__"],
    ["underlined words", "__[Wow]__", "**__[Wow]__**"],
    ["a word after bold words", "**one** [two]", "**one** **[two]**"],
    ["a word touching bold words", "**one**[two]", "**one[two]**"],
    ["bold words with the space after", "**[Wow** ]", "[Wow ]"],
    ["a list line", "- **one [two]**", "- **one** [two]"],
  ])("B leaves no stray asterisks on %s", (_, before, after) => {
    expect(press("B", before)).toBe(after);
  });

  it("U adds and removes underline alone", () => {
    expect(press("U", "[Wow]")).toBe("__[Wow]__");
    expect(press("U", "***__[Wow]__***")).toBe("***[Wow]***");
  });

  it("changes only the pressed mark, in every mix a phone can store", () => {
    const words = ["one", ".", "\u00e9", "two"];
    const shown = (mask: number) =>
      (mask & 1 ? "b" : "") + (mask & 2 ? "i" : "") + (mask & 4 ? "u" : "");
    const buttons = [
      ["B", 1],
      ["I", 2],
      ["U", 4],
    ] as const;
    for (let n = 0; n < 4096; n += 1) {
      const masks = words.map((_, i) => (n >> (3 * i)) & 7);
      const text = stored(words.map((word, i) => [word, masks[i]]));
      for (let from = 0; from < words.length; from += 1) {
        for (let to = from; to < words.length; to += 1) {
          const start = text.indexOf(words[from]);
          const end = text.indexOf(words[to]) + words[to].length;
          for (const [button, bit] of buttons) {
            const off = masks.slice(from, to + 1).every((m) => m & bit);
            const next = BUTTONS[button](text, start, end);
            const expected = words.map((word, i): [string, string] => {
              const inside = i >= from && i <= to;
              const mask = off ? masks[i] & ~bit : masks[i] | bit;
              return [word, shown(inside ? mask : masks[i])];
            });
            expect(
              spansOf(pieces(parseInline(next.value))),
              `${button} on ${words.slice(from, to + 1).join("")} of ${text}`,
            ).toEqual(spansOf(expected));
          }
        }
      }
    }
  }, 60_000);

  it.each([
    [["B", "Wow"], "**Wow|**"],
    [["B", "Wow", "B", " and more"], "**Wow** and more|"],
    [["B", "one", " ", "two"], "**one two|**"],
    [["B", "one", " ", "B", "two"], "**one** two|"],
    // A word and its space arriving together leave the space outside.
    [["B", "one ", "two"], "**one** **two|**"],
    [["B", " ", "two"], " **two|**"],
    [["B", "B", "x"], "x|"],
    [["I", "a", "B", "b", "B", "c"], "*a****b****c|*"],
    [["B", "I", "U", "x"], "***__x|__***"],
    [["B", "Title", "\n", "text"], "**Title**\ntext|"],
    [["B", "\n", "x"], "\nx|"],
    [["plain", "\n", "x"], "plain\nx|"],
    [["I", " ", "x"], " *x|*"],
  ])("typing %j", (steps, after) => {
    expect(write("|", steps)).toBe(after);
  });

  it.each([
    ["stops bold at the end of bold words", "**Wow|**", "**Wow**x|"],
    ["carries on after bold words", "**Wow**|", "**Wowx|**"],
    ["types plain inside bold words", "**Wo|w**", "**Wo**x|**w**"],
    ["starts bold inside plain words", "Wo|w", "Wo**x|**w"],
    ["works on a list line", "- |item", "- **x|**item"],
  ])("B %s", (_, start, after) => {
    expect(write(start, ["B", "x"])).toBe(after);
  });

  it("changes nothing until something is typed", () => {
    for (const text of ["", "abc", "**Wow**"]) {
      for (const at of [0, text.length]) {
        expect(applyBold(text, at, at).value).toBe(text);
        expect(waitForTyping(text, at, "bold", null)?.text ?? text).toBe(text);
      }
    }
    expect(write("Wow|", ["B", "B"])).toBe("Wow|");
  });

  it("forgets a waiting style when something else is done to the text", () => {
    const waiting = waitForTyping("abc", 3, "bold", null)!;
    // A letter deleted, and words put in somewhere else.
    expect(typedWith(waiting, "ab")).toEqual({ edit: null, waiting: null });
    expect(typedWith(waiting, "xabc")).toEqual({ edit: null, waiting: null });
  });

  it("keeps bold on both halves when Enter splits bold words", () => {
    expect(write("**Wo|w**", ["\n"])).toBe("**Wo**\n|**w**");
  });

  it("never leaves stray marks, however the buttons and keys are mixed", () => {
    let seed = 7;
    const random = (n: number) => (seed = (seed * 48271) % 2147483647) % n;
    for (let run = 0; run < 2000; run += 1) {
      // A word ends every session, so no style is left waiting.
      const steps = Array.from({ length: 10 }, (_, i) =>
        random(2) ? "BIU"[random(3)] : [`w${i}`, " ", "\n"][random(3)],
      ).concat("end");
      const value = write("|", steps).replace("|", "");
      const seen = parseMarkdown(value)
        .flatMap((b) => (b.type === "list" ? b.items : b.lines))
        .map((line) => pieces(line).map(([text]) => text))
        .join("");
      expect(seen, `${JSON.stringify(steps)} wrote ${value}`).not.toMatch(
        /[*_]/,
      );
    }
  });

  it("says which buttons are on", () => {
    const off = { bold: false, italic: false, underline: false };
    expect(activeMarks("**Wow**", 5, 5)).toEqual({ ...off, bold: true });
    expect(activeMarks("**Wow**", 7, 7)).toEqual(off);
    expect(activeMarks("***Wow***", 3, 6)).toEqual({
      ...off,
      bold: true,
      italic: true,
    });
    expect(activeMarks("**one** two", 2, 11)).toEqual(off);
    expect(activeMarks("__one__ __two__", 2, 13)).toEqual({
      ...off,
      underline: true,
    });
    const waiting = waitForTyping("abc", 3, "italic", null);
    expect(activeMarks("abc", 3, 3, waiting)).toEqual({ ...off, italic: true });
  });
});

describe("composer toolbar helpers", () => {
  it("applies and unwraps bold and italic while preserving cursor", () => {
    expect(applyBold("hello world", 6, 11)).toEqual({
      value: "hello **world**",
      selectionStart: 8,
      selectionEnd: 13,
    });
    expect(applyBold("hello **world**", 8, 13)).toEqual({
      value: "hello world",
      selectionStart: 6,
      selectionEnd: 11,
    });
    expect(applyItalic("hello", 0, 5)).toEqual({
      value: "*hello*",
      selectionStart: 1,
      selectionEnd: 6,
    });
    // With nothing selected the text stays as it is (see `waitForTyping`).
    expect(applyBold("abc", 3, 3)).toEqual({
      value: "abc",
      selectionStart: 3,
      selectionEnd: 3,
    });
  });

  it("toggles bullet prefixes on selected lines", () => {
    expect(applyBullet("first\nsecond", 0, 12)).toEqual({
      value: "- first\n- second",
      selectionStart: 2,
      selectionEnd: 16,
    });
    expect(applyBullet("- first\n- second", 2, 16)).toEqual({
      value: "first\nsecond",
      selectionStart: 0,
      selectionEnd: 12,
    });
  });

  it("inserts # with a leading space only when needed", () => {
    expect(insertHashTag("", 0, 0)).toEqual({
      value: "#",
      selectionStart: 1,
      selectionEnd: 1,
    });
    expect(insertHashTag("Ran 5k", 6, 6)).toEqual({
      value: "Ran 5k #",
      selectionStart: 8,
      selectionEnd: 8,
    });
    expect(insertHashTag("Ran 5k ", 7, 7)).toEqual({
      value: "Ran 5k #",
      selectionStart: 8,
      selectionEnd: 8,
    });
  });
});

describe("inline #tag extraction and rendering", () => {
  it("extracts lowercase unique #tags up to 10 while ignoring URLs and invalid shapes", () => {
    const body = [
      "Morning #Run, **#Work** and #run again.",
      "Ignore foo#bar and https://habitspen.com/a#section.",
      "Ignore #this_tag_is_far_too_long_to_be_accepted_here.",
      "#t1 #t2 #t3 #t4 #t5 #t6 #t7 #t8 #t9 #t10",
    ].join(" ");
    expect(extractInlineTags(body)).toEqual([
      "run",
      "work",
      "t1",
      "t2",
      "t3",
      "t4",
      "t5",
      "t6",
      "t7",
      "t8",
    ]);
  });

  it("preserves legacy tags not in original body while dropping removed inline tags", () => {
    expect(
      mergeEntryTags("Updated #focus", ["legacy", "old"], "Old #old"),
    ).toEqual(["focus", "legacy"]);
  });

  it("renders #tags as spans without onTagClick and buttons with onTagClick", () => {
    const spanHtml = renderToStaticMarkup(
      createElement(MarkdownBody, { text: "Good #run today" }),
    );
    expect(spanHtml).toContain('<span class="hp-md__tag">#run</span>');
    expect(spanHtml).not.toContain("<button");

    const btnHtml = renderToStaticMarkup(
      createElement(MarkdownBody, {
        text: "Good #run today",
        onTagClick: vi.fn(),
      }),
    );
    expect(btnHtml).toContain(
      '<button type="button" class="hp-md__tag hp-md__tag--btn">#run</button>',
    );
  });
});
