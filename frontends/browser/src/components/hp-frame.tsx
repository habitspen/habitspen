"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { type CSSProperties, type ReactNode, useEffect, useState } from "react";
import { HpToaster } from "@/components/hp";
import { HpIcon, type IconName } from "@/lib/icons";
import { initialsOf } from "@/lib/initials";
import { DESTINATIONS } from "@/lib/nav";
import { useMe } from "@/lib/queries";

const ICON: Record<string, IconName> = {
  "/": "today",
  "/habits": "tiles",
  "/journal": "journal",
  "/stats": "stats",
  "/settings": "settings",
};

/** A plain click: not one that opens a new tab or window. */
function isPlainClick(event: React.MouseEvent): boolean {
  return (
    event.button === 0 &&
    !event.metaKey &&
    !event.ctrlKey &&
    !event.shiftKey &&
    !event.altKey
  );
}

/**
 * The signed-in frame of Habits Pen:
 * - Below 1024px: floating frosted bottom bar (12px inset, 26px radius, 52×30
 *   sliding pill behind the active icon only, 120px blur strip behind it,
 *   per-tab micro-animations on tab change, slid away on /settings/<group>).
 * - From 1024px: 88px sticky desktop left rail (48×48 logo tile, five 56×56
 *   rounded-18 buttons with role-filled icons, 44px initials avatar at bottom).
 *
 * One React tree across every breakpoint (CSS switches bar vs rail), so open
 * sheets and dialogs never unmount on resize.
 */
export function HpFrame({
  children,
  signedIn,
  selected,
  onPress,
}: {
  children: ReactNode;
  signedIn: boolean;
  /** The selected destination's index (lib/nav.ts activeIndex), -1 for none. */
  selected: number;
  /** A destination was pressed: shown as selected before its page arrives. */
  onPress: (href: string) => void;
}) {
  const pathname = usePathname();
  const me = useMe();
  const initials = initialsOf(me.data?.display_name, me.data?.email) || "HP";
  // Settings groups have their own back arrow; the bar slides away there.
  const inGroup = /^\/settings\/.+/.test(pathname);
  const hasSelected = selected >= 0 && selected < DESTINATIONS.length;
  const clamped = hasSelected ? selected : 0;

  // Trigger per-tab .is-pop micro-animation ONLY on tab change (never on mount).
  const [pop, setPop] = useState<{
    prev: number;
    active: number | null;
    seq: number;
  }>({
    prev: selected,
    active: null,
    seq: 0,
  });
  if (pop.prev !== selected) {
    setPop({
      prev: selected,
      active: selected >= 0 ? selected : null,
      seq: pop.seq + 1,
    });
  }
  useEffect(() => {
    if (pop.active === null) return;
    const seq = pop.seq;
    const timer = window.setTimeout(() => {
      setPop((curr) => (curr.seq === seq ? { ...curr, active: null } : curr));
    }, 640);
    return () => window.clearTimeout(timer);
  }, [pop.active, pop.seq]);

  const destination = (index: number, rail: boolean) => {
    const { href, label } = DESTINATIONS[index];
    const on = index === selected;
    const isPop = on && pop.active === index;
    const cls = rail
      ? `hp-rail__btn${on ? " is-on" : ""}${isPop ? " is-pop" : ""}`
      : `hp-bnav__tab${on ? " is-on" : ""}${isPop ? " is-pop" : ""}`;
    return (
      <Link
        key={href}
        href={href}
        transitionTypes={["tab"]}
        aria-label={label}
        title={rail ? label : undefined}
        aria-current={on ? "page" : undefined}
        onClick={(event) => {
          if (isPlainClick(event)) onPress(href);
        }}
        className={cls}
      >
        {rail ? (
          <HpIcon
            key={isPop ? `${href}-${pop.seq}` : href}
            name={ICON[href]}
            size={24}
            width={1.8}
          />
        ) : (
          <>
            <span className="hp-bnav__pi">
              <HpIcon
                key={isPop ? `${href}-${pop.seq}` : href}
                name={ICON[href]}
                size={23}
                width={1.8}
              />
            </span>
            <span className="hp-bnav__label">{label}</span>
          </>
        )}
      </Link>
    );
  };

  return (
    <div inert={!signedIn} className="signin-hidden hp-page hp-shell">
      <a href="#content" className="hp-skip">
        Skip to content
      </a>
      <nav aria-label="Main" className="hp-rail">
        <Link
          href="/"
          transitionTypes={["tab"]}
          aria-label="Habits Pen home"
          className="hp-rail__logo"
          onClick={(event) => {
            if (isPlainClick(event)) onPress("/");
          }}
        >
          <HpIcon name="check" size={24} width={2.4} />
        </Link>
        <div className="hp-rail__nav">
          {DESTINATIONS.map((_, index) => destination(index, true))}
        </div>
        <Link
          href="/settings/account"
          transitionTypes={["tab"]}
          aria-label="Your account"
          title="Account"
          onClick={(event) => {
            if (isPlainClick(event)) onPress("/settings");
          }}
          className="hp-display hp-rail__me"
        >
          {initials}
        </Link>
      </nav>
      <main id="content" tabIndex={-1} className="hp-shell__main">
        {children}
      </main>
      <div
        aria-hidden="true"
        className={`hp-navblur${inGroup ? " is-hidden" : ""}`}
      />
      {/* Slid away on a Settings group's page: out of reach of the keyboard
          and screen readers too. */}
      <nav
        aria-label="Main"
        aria-hidden={inGroup || undefined}
        inert={inGroup}
        className={`hp-bnav${inGroup ? " is-hidden" : ""}`}
      >
        <span
          className="hp-bnav__ind"
          aria-hidden="true"
          style={
            {
              opacity: hasSelected ? 1 : 0,
              "--i": clamped,
            } as CSSProperties
          }
        />
        {DESTINATIONS.map((_, index) => destination(index, false))}
      </nav>
      <HpToaster barHidden={inGroup} />
    </div>
  );
}
