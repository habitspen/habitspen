import { readFileSync } from "node:fs";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { MarkdownBody } from "@/components/journal/markdown-body";
import {
  applyBold,
  applyBullet,
  applyItalic,
  extractInlineTags,
  type InlineToken,
  insertHashTag,
  mergeEntryTags,
  parseInline,
  parseMarkdown,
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
    expect(applyBold("abc", 3, 3)).toEqual({
      value: "abc****",
      selectionStart: 5,
      selectionEnd: 5,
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
