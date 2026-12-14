import type { Viewport } from "next";
import { AuthFrame } from "@/components/auth/auth-frame";

// The signed-out account pages: log in, sign up, forgot password, and the
// pages emailed links open. They share one frame (components/auth/
// auth-frame.tsx) that stays in place while moving between them, in the
// Habits Pen design (white, ink and one orange; app/habits-pen.css). The
// signed-in app keeps its own look.

// Account pages follow the browser's saved theme (U4); bootScript and
// ThemeSync update theme-color to match.
export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

export default function AccountLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  // The frame has its own <main> (and its card's CSS addresses the page as
  // its direct child, so no wrapper): the skip link lands on an empty anchor
  // just before the page inside the card.
  return (
    <>
      <a href="#content" className="hp-skip">
        Skip to content
      </a>
      <AuthFrame>
        <span
          id="content"
          tabIndex={-1}
          style={{ display: "block", height: 0, outline: "none" }}
        />
        {children}
      </AuthFrame>
    </>
  );
}
