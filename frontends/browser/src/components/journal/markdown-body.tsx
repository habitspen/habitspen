"use client";

import { Fragment, type ReactNode } from "react";
import { type InlineToken, parseMarkdown } from "@/lib/markdown";

function renderInline(
  tokens: readonly InlineToken[],
  keyPrefix: string,
  onTagClick?: (tag: string) => void,
): ReactNode[] {
  return tokens.map((token, index) => {
    const key = `${keyPrefix}-${index}`;
    if (token.type === "text") {
      return <Fragment key={key}>{token.text}</Fragment>;
    }
    if (token.type === "tag") {
      if (onTagClick) {
        return (
          <button
            key={key}
            type="button"
            className="hp-md__tag hp-md__tag--btn"
            onClick={(event) => {
              event.stopPropagation();
              onTagClick(token.tag);
            }}
          >
            {token.raw}
          </button>
        );
      }
      return (
        <span key={key} className="hp-md__tag">
          {token.raw}
        </span>
      );
    }
    if (token.type === "bold") {
      return (
        <strong key={key}>
          {renderInline(token.children, key, onTagClick)}
        </strong>
      );
    }
    if (token.type === "underline") {
      return <u key={key}>{renderInline(token.children, key, onTagClick)}</u>;
    }
    return <em key={key}>{renderInline(token.children, key, onTagClick)}</em>;
  });
}

export function MarkdownBody({
  text,
  className,
  onTagClick,
}: {
  text: string;
  className?: string;
  onTagClick?: (tag: string) => void;
}) {
  const blocks = parseMarkdown(text);
  return (
    <div className={className ? `hp-md ${className}` : "hp-md"}>
      {blocks.map((block, bIdx) => {
        if (block.type === "list") {
          return (
            <ul key={`b-${bIdx}`}>
              {block.items.map((item, iIdx) => (
                <li key={`i-${bIdx}-${iIdx}`}>
                  {renderInline(item, `l-${bIdx}-${iIdx}`, onTagClick)}
                </li>
              ))}
            </ul>
          );
        }
        return (
          <p key={`b-${bIdx}`}>
            {block.lines.map((line, lIdx) => (
              <Fragment key={`p-${bIdx}-${lIdx}`}>
                {lIdx > 0 && <br />}
                {renderInline(line, `p-${bIdx}-${lIdx}`, onTagClick)}
              </Fragment>
            ))}
          </p>
        );
      })}
    </div>
  );
}
