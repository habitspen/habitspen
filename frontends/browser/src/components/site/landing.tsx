"use client";

import Link from "next/link";
import { useState, type ReactNode } from "react";
import { Logo } from "@/components/brand/logo";
import { useHydrated } from "@/lib/browser";
import { HpIcon as Icon, type IconName } from "@/lib/icons";
import { BETA_MAILTO, SITE_FAQ, type SiteFaqItem } from "@/lib/site-faq";
import { LANDING_COLORS } from "@/lib/site-colors";
import { getSupportLinks } from "@/lib/support-links";
import { useCoverFlow } from "@/lib/use-cover-flow";

const LOGIN = "/login";
const SIGNUP = "/signup";
const BETA = BETA_MAILTO;

const Dot = () => <span style={{ color: "var(--hp-accent)" }}>.</span>;
const Wordmark = ({ size = 23 }: { size?: number }) => (
  <span
    className="hp-display"
    style={{ fontSize: size, fontWeight: 600, letterSpacing: -0.4 }}
  >
    Habits
    <span style={{ fontWeight: 300, color: "var(--hp-accent-text)" }}>
      {" "}
      Pen
    </span>
  </span>
);
const Arrow = ({ color = "var(--hp-accent)" }: { color?: string }) => (
  <Icon name="arrow" size={20} width={2.6} color={color} />
);

const SHOWCASE_ROUTINES = [
  {
    name: "Morning kickstart",
    time: "6:30",
    ampm: "AM",
    color: "#C2410C",
    status: "Done · 2 of 2",
    sound: "Sunrise",
    vibe: "Heartbeat",
  },
  {
    name: "Midday reset",
    time: "1:00",
    ampm: "PM",
    color: "#0E7490",
    status: "Next · in 1 h 10 m",
    sound: "Chime",
    vibe: "Pulse",
  },
  {
    name: "Wind down",
    time: "10:30",
    ampm: "PM",
    color: "#6D28D9",
    status: "Later today",
    sound: "Soft bell",
    vibe: "Long wave",
  },
] as const;

export function Landing() {
  return (
    <div className="hp-page hp-site">
      <a href="#content" className="hp-skip">
        Skip to content
      </a>
      <SiteNav />
      <main id="content" tabIndex={-1} style={{ outline: "none" }}>
        <Hero />
        <PlatformStrip />
        <Features />
        <RoutinesShowcase />
        <HowItWorks />
        <Support />
        <Faq />
        <CtaBand />
      </main>
      <SiteFooter />
    </div>
  );
}

function SiteNav() {
  return (
    <header style={{ borderBottom: "1px solid #F0F0F1" }}>
      <div
        className="hp-wrap hp-srow"
        style={{
          minHeight: 84,
          alignItems: "center",
          justifyContent: "space-between",
          gap: "12px 24px",
          paddingBlock: 12,
        }}
      >
        {/* Plain anchor: "/" is the site on habitspen.com and the app on web.habitspen.com. */}
        {/* eslint-disable-next-line @next/next/no-html-link-for-pages */}
        <a
          href="/"
          style={{
            display: "flex",
            alignItems: "center",
            gap: 12,
            textDecoration: "none",
            color: "var(--hp-ink)",
          }}
        >
          <Logo size={48} title={null} />
          <Wordmark />
        </a>
        <nav
          aria-label="Main"
          className="hp-srow"
          style={{ alignItems: "center", gap: 4 }}
        >
          {[
            ["Features", "#features"],
            ["Routines", "#routines"],
            ["Support", "#support"],
            ["Questions", "#faq"],
          ].map(([t, h]) => (
            <a key={h} href={h} className="hp-navlink">
              {t}
            </a>
          ))}
        </nav>
        <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
          <a
            href={LOGIN}
            className="hp-navlink"
            style={{ color: "var(--hp-ink)", padding: "0 16px" }}
          >
            Log in
          </a>
          <a
            href={SIGNUP}
            className="hp-press"
            style={{
              height: 44,
              padding: "0 20px",
              borderRadius: 22,
              background: "var(--hp-ink)",
              color: "#fff",
              display: "inline-flex",
              alignItems: "center",
              gap: 8,
              fontSize: 16,
              fontWeight: 600,
              textDecoration: "none",
            }}
          >
            Start free
            <Icon name="right" size={16} width={2.8} color="var(--hp-accent)" />
          </a>
        </div>
      </div>
    </header>
  );
}

/* ---------- hero ---------- */
function Hero() {
  return (
    <section
      aria-label="Introduction"
      className="hp-wrap"
      style={{ paddingTop: 56, paddingBottom: 80 }}
    >
      <div className="hp-srow" style={{ alignItems: "center", gap: 56 }}>
        <div
          style={{
            flex: "1 1 480px",
            minWidth: 0,
            display: "flex",
            flexDirection: "column",
            gap: 28,
          }}
        >
          <span
            style={{
              alignSelf: "flex-start",
              height: 36,
              padding: "0 14px 0 8px",
              borderRadius: 18,
              background: "#FFEDD5",
              color: "#9A3412",
              display: "inline-flex",
              alignItems: "center",
              gap: 8,
              fontSize: 14,
              fontWeight: 700,
            }}
          >
            <span
              style={{
                height: 26,
                padding: "0 9px",
                borderRadius: 13,
                background: LANDING_COLORS.ctaBg,
                color: "#fff",
                display: "inline-flex",
                alignItems: "center",
                fontSize: 14,
              }}
            >
              New
            </span>
            A journal, and AI connections included
          </span>
          <h1
            className="hp-display"
            style={{
              margin: 0,
              fontSize: "clamp(56px, 7.4vw, 96px)",
              fontWeight: 600,
              letterSpacing: "-0.04em",
              lineHeight: 0.95,
            }}
          >
            Build the habits{" "}
            <span style={{ color: "var(--hp-accent)" }}>you keep</span>.
          </h1>
          <p
            style={{
              margin: 0,
              maxWidth: 520,
              fontSize: 20,
              lineHeight: 1.5,
              color: "var(--hp-muted)",
            }}
          >
            Habits Pen is a simple habit tracker for your phone and the web.
            Tick off habits, plan your day in routines, and watch your streaks
            grow.
          </p>
          <div className="hp-srow" style={{ gap: 12 }}>
            <a href={SIGNUP} className="hp-btn hp-btn--ink hp-press">
              Start free
              <Arrow />
            </a>
            <a href={BETA} className="hp-btn hp-btn--line hp-press">
              <Icon name="phone" size={20} color="var(--hp-accent-text)" />
              Join the Android beta
            </a>
          </div>
          <p
            style={{
              margin: 0,
              fontSize: 15,
              fontWeight: 500,
              color: "var(--hp-muted)",
            }}
          >
            Free forever — no card required.
          </p>
        </div>
        <div
          style={{
            flex: "1 1 420px",
            minWidth: 0,
            display: "flex",
            justifyContent: "center",
          }}
        >
          <div
            style={{
              position: "relative",
              width: 440,
              maxWidth: "100%",
              height: 660,
            }}
          >
            <div
              style={{
                position: "absolute",
                left: "50%",
                top: 20,
                marginLeft: -150,
              }}
            >
              <PhoneMock />
            </div>
            <div
              className="hp-f4"
              aria-hidden="true"
              style={{
                position: "absolute",
                left: -20,
                top: 430,
                height: 44,
                padding: "0 16px",
                borderRadius: 22,
                background: "var(--hp-violet)",
                color: "#fff",
                display: "flex",
                alignItems: "center",
                gap: 8,
                fontSize: 16,
                fontWeight: 700,
                whiteSpace: "nowrap",
                boxShadow: "0 14px 30px -14px rgb(109 40 217 / 0.7)",
              }}
            >
              <Icon name="clock" size={18} width={2.4} color="#fff" />
              10:30 PM · Wind down
            </div>
            <div
              className="hp-f6"
              aria-hidden="true"
              style={{
                position: "absolute",
                right: -6,
                top: 150,
                width: 80,
                height: 80,
                borderRadius: 40,
                background: "var(--hp-accent)",
                display: "grid",
                placeItems: "center",
                boxShadow: "0 16px 34px -12px rgb(234 88 12 / 0.75)",
              }}
            >
              <Icon name="check" size={38} width={3.2} color="#fff" />
            </div>
            <div
              className="hp-f3"
              aria-hidden="true"
              style={{
                position: "absolute",
                right: -16,
                bottom: 50,
                width: 176,
                borderRadius: 24,
                background: "#fff",
                border: "1px solid var(--hp-line)",
                padding: "14px 16px",
                boxShadow: "0 24px 50px -24px rgb(10 10 10 / 0.35)",
                display: "flex",
                alignItems: "center",
                gap: 12,
              }}
            >
              <span
                style={{
                  flex: "0 0 44px",
                  width: 44,
                  height: 44,
                  borderRadius: 22,
                  background: "#B45309",
                  display: "grid",
                  placeItems: "center",
                }}
              >
                <Icon name="streak" size={22} width={2} color="#fff" />
              </span>
              <span style={{ display: "flex", flexDirection: "column" }}>
                <span
                  className="hp-display"
                  style={{ fontSize: 24, fontWeight: 600, lineHeight: 1 }}
                >
                  21 days
                </span>
                <span
                  style={{
                    fontSize: 14,
                    fontWeight: 600,
                    color: "var(--hp-muted)",
                  }}
                >
                  No sugar streak
                </span>
              </span>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}

function PhoneMock() {
  const days: [string, number, boolean, boolean][] = [
    ["M", 9, true, false],
    ["T", 10, false, false],
    ["W", 11, false, false],
    ["T", 12, true, false],
    ["F", 13, false, false],
    ["S", 14, false, false],
    ["S", 15, false, true],
  ];
  const segs: [string, string, string][] = [
    ["#C2410C", "#F4DDD3", "100%"],
    ["#0E7490", "#D4E6EB", "100%"],
    ["#6D28D9", "#E5D8F8", "0%"],
    ["#1D4ED8", "#D6DFF8", "60%"],
    ["#15803D", "#D5E8DC", "100%"],
    ["#BE185D", "#F3D5E2", "0%"],
  ];
  const tile = (
    name: string,
    meta: string,
    color: string,
    tint: string,
    icon: IconName,
    filled: boolean,
  ) => (
    <div
      style={{
        height: 104,
        borderRadius: 22,
        background: filled ? color : tint,
        padding: 12,
        display: "flex",
        flexDirection: "column",
        justifyContent: "space-between",
      }}
    >
      <div
        style={{
          display: "flex",
          justifyContent: "space-between",
          alignItems: "flex-start",
        }}
      >
        <span
          style={{
            width: 30,
            height: 30,
            borderRadius: 15,
            background: filled ? "rgb(255 255 255 / 0.22)" : "#fff",
            display: "grid",
            placeItems: "center",
          }}
        >
          <Icon name={icon} size={15} color={filled ? "#fff" : color} />
        </span>
        {filled ? (
          <span
            style={{
              width: 22,
              height: 22,
              borderRadius: 11,
              background: "#fff",
              display: "grid",
              placeItems: "center",
            }}
          >
            <Icon name="check" size={13} width={3.4} color={color} />
          </span>
        ) : (
          <span
            style={{
              width: 22,
              height: 22,
              borderRadius: 11,
              boxShadow: "inset 0 0 0 2px #525252",
            }}
          />
        )}
      </div>
      <div style={{ display: "flex", flexDirection: "column", gap: 2 }}>
        <span
          style={{
            fontSize: 13,
            fontWeight: 700,
            color: filled ? "#fff" : "var(--hp-ink)",
            lineHeight: 1.15,
          }}
        >
          {name}
        </span>
        <span
          style={{
            fontSize: 11,
            fontWeight: 500,
            color: filled ? "#fff" : "#404040",
          }}
        >
          {meta}
        </span>
      </div>
    </div>
  );
  return (
    <div
      aria-hidden="true"
      style={{
        position: "relative",
        width: 300,
        height: 620,
        borderRadius: 48,
        background: "var(--hp-ink)",
        padding: 10,
        boxShadow: "0 50px 90px -40px rgb(10 10 10 / 0.55)",
      }}
    >
      <div
        style={{
          width: "100%",
          height: "100%",
          borderRadius: 40,
          background: "#fff",
          overflow: "hidden",
          padding: "26px 14px 0",
          display: "flex",
          flexDirection: "column",
          gap: 12,
          color: "var(--hp-ink)",
        }}
      >
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
          }}
        >
          <div style={{ display: "flex", flexDirection: "column" }}>
            <span
              style={{
                fontSize: 11,
                fontWeight: 600,
                color: "var(--hp-muted)",
              }}
            >
              Sunday, November 15
            </span>
            <span
              className="hp-display"
              style={{
                fontSize: 30,
                fontWeight: 600,
                letterSpacing: -1,
                lineHeight: 1.05,
              }}
            >
              Today
            </span>
          </div>
          <span
            style={{
              width: 38,
              height: 38,
              borderRadius: 19,
              background: "var(--hp-ink)",
              display: "grid",
              placeItems: "center",
            }}
          >
            <Icon name="plus" size={18} width={2.6} color="#fff" />
          </span>
        </div>
        <div style={{ display: "flex", justifyContent: "space-between" }}>
          {days.map(([w, n, full, today]) => (
            <span
              key={n}
              style={{
                width: 32,
                height: 42,
                borderRadius: 13,
                background: full
                  ? "var(--hp-ink)"
                  : today
                    ? "#fff"
                    : "var(--hp-surface)",
                boxShadow: today ? "inset 0 0 0 2px var(--hp-ink)" : "none",
                color: full ? "#fff" : "var(--hp-ink)",
                display: "flex",
                flexDirection: "column",
                alignItems: "center",
                justifyContent: "center",
                fontSize: 13,
                fontWeight: 700,
              }}
            >
              <span
                style={{
                  fontSize: 9,
                  fontWeight: 700,
                  color: full ? "#D4D4D4" : "var(--hp-muted)",
                }}
              >
                {w}
              </span>
              {n}
            </span>
          ))}
        </div>
        <div
          style={{
            borderRadius: 22,
            background: "var(--hp-teal)",
            color: "#fff",
            padding: "12px 14px",
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
          }}
        >
          <div style={{ display: "flex", flexDirection: "column", gap: 2 }}>
            <span style={{ fontSize: 10, fontWeight: 700, opacity: 0.9 }}>
              NEXT · IN 1 H 10 M
            </span>
            <span
              className="hp-display"
              style={{
                fontSize: 26,
                fontWeight: 600,
                letterSpacing: -1,
                lineHeight: 1,
              }}
            >
              1:00<span style={{ fontSize: 12, marginLeft: 3 }}>PM</span>
            </span>
            <span style={{ fontSize: 12, fontWeight: 600 }}>Midday reset</span>
          </div>
          <span
            style={{
              width: 34,
              height: 34,
              borderRadius: 17,
              background: "rgb(255 255 255 / 0.22)",
              display: "grid",
              placeItems: "center",
            }}
          >
            <Icon name="bell" size={16} color="#fff" />
          </span>
        </div>
        <div
          style={{
            display: "flex",
            alignItems: "flex-end",
            justifyContent: "space-between",
          }}
        >
          <span
            className="hp-display"
            style={{
              fontSize: 46,
              fontWeight: 600,
              letterSpacing: -2,
              lineHeight: 0.85,
            }}
          >
            60<span style={{ fontSize: 22 }}>%</span>
          </span>
          <span style={{ fontSize: 12, fontWeight: 700 }}>4 of 6 done</span>
        </div>
        <div style={{ display: "flex", gap: 4 }}>
          {segs.map(([c, t, w], i) => (
            <span
              key={i}
              style={{
                flex: 1,
                height: 7,
                borderRadius: 4,
                background: t,
                overflow: "hidden",
              }}
            >
              <span
                style={{
                  display: "block",
                  height: 7,
                  width: w,
                  background: c,
                  borderRadius: 4,
                }}
              />
            </span>
          ))}
        </div>
        <div
          style={{
            display: "grid",
            gridTemplateColumns: "repeat(2, minmax(0, 1fr))",
            gap: 8,
          }}
        >
          {tile(
            "Morning run",
            "12-day streak",
            "#C2410C",
            "#F4DDD3",
            "run",
            true,
          )}
          {tile(
            "Drink water",
            "5-day streak",
            "#0E7490",
            "#D4E6EB",
            "water",
            true,
          )}
          {tile("Meditate", "Every day", "#6D28D9", "#E5D8F8", "calm", false)}
          {tile("Read 20 pages", "60%", "#1D4ED8", "#D6DFF8", "book", false)}
        </div>
      </div>
    </div>
  );
}

/* ---------- platform strip ---------- */
function PlatformStrip() {
  const chips: [IconName, string][] = [
    ["phone", "Android app"],
    ["globe", "Web app"],
    ["offline", "Works offline"],
    ["sync", "Phone and web in sync"],
    ["finger", "Fingerprint lock"],
  ];
  return (
    <section
      aria-label="Platforms"
      style={{
        background: "var(--hp-page-wide)",
        borderBlock: "1px solid #ECECEE",
      }}
    >
      <div
        className="hp-wrap hp-srow"
        style={{ paddingBlock: 24, justifyContent: "center", gap: 12 }}
      >
        {chips.map(([i, t]) => (
          <span key={t} className="hp-chip">
            <Icon name={i} size={18} color="var(--hp-accent)" />
            {t}
          </span>
        ))}
      </div>
    </section>
  );
}

/* ---------- features ---------- */
function Feature({
  color,
  icon,
  title,
  text,
  children,
}: {
  color: string;
  icon: IconName;
  title: string;
  text: string;
  children: ReactNode;
}) {
  return (
    <article className="hp-feat" style={{ background: color }}>
      <span
        className="hp-glass"
        style={{
          width: 56,
          height: 56,
          borderRadius: 28,
          display: "grid",
          placeItems: "center",
        }}
      >
        <Icon name={icon} size={26} color="#fff" />
      </span>
      {children}
      <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        <h3>{title}</h3>
        <p>{text}</p>
      </div>
    </article>
  );
}

function Mini({
  icon,
  title,
  text,
}: {
  icon: IconName;
  title: string;
  text: string;
}) {
  return (
    <div className="hp-mini">
      <span
        style={{
          flex: "0 0 48px",
          height: 48,
          borderRadius: 24,
          background: "#fff",
          display: "grid",
          placeItems: "center",
        }}
      >
        <Icon name={icon} size={22} color="var(--hp-accent)" />
      </span>
      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        <h3>{title}</h3>
        <p>{text}</p>
      </div>
    </div>
  );
}

function Features() {
  const pill = {
    height: 36,
    padding: "0 12px",
    borderRadius: 18,
    display: "inline-flex",
    alignItems: "center",
    gap: 6,
    fontSize: 14,
    fontWeight: 600,
  } as const;
  return (
    <section
      id="features"
      aria-label="Features"
      className="hp-wrap"
      style={{
        paddingTop: 112,
        paddingBottom: 48,
        display: "flex",
        flexDirection: "column",
        gap: 48,
      }}
    >
      <div
        style={{
          display: "flex",
          flexDirection: "column",
          gap: 14,
          maxWidth: 720,
        }}
      >
        <span className="hp-eyebrow">Features</span>
        <h2 className="hp-sh2">
          Everything a habit needs. Nothing it doesn&apos;t
          <Dot />
        </h2>
      </div>
      <div className="hp-srow" style={{ gap: 20 }}>
        <Feature
          color="#C2410C"
          icon="check"
          title="Three kinds of habits"
          text="Tick off the daily ones, track the ones you do partly, and count the days you avoid the ones you're quitting."
        >
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {[
              ["Check-off", "Meditate"],
              ["Percentage", "Read 20 pages · 60%"],
              ["Avoid", "No sugar · 21 days clean"],
            ].map(([a, b]) => (
              <span
                key={a}
                className="hp-glass"
                style={{
                  height: 40,
                  padding: "0 14px",
                  borderRadius: 20,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "space-between",
                  fontSize: 15,
                  fontWeight: 600,
                }}
              >
                {a}
                <span style={{ fontSize: 14, fontWeight: 500 }}>{b}</span>
              </span>
            ))}
          </div>
        </Feature>
        <Feature
          color="#0E7490"
          icon="bell"
          title="Routines that remind you"
          text="Group habits into timed routines. Each one can wake you with its own sound and vibration pattern."
        >
          <div className="hp-srow" style={{ gap: 8 }}>
            {(
              [
                ["sound", "Your sound"],
                ["vibe", "Your vibration"],
                ["phone", "Offline on Android"],
              ] as [IconName, string][]
            ).map(([i, t]) => (
              <span key={t} className="hp-glass" style={pill}>
                <Icon name={i} size={15} color="#fff" />
                {t}
              </span>
            ))}
          </div>
        </Feature>
        <Feature
          color="#6D28D9"
          icon="star"
          title="A score that's fair"
          text="Every day gets a score weighted by the habits that matter most to you, so one hard day doesn't undo a good week."
        >
          <div style={{ display: "flex", alignItems: "flex-end", gap: 14 }}>
            <span
              className="hp-display"
              style={{
                fontSize: 72,
                fontWeight: 600,
                letterSpacing: -3,
                lineHeight: 0.85,
              }}
            >
              84<span style={{ fontSize: 32 }}>%</span>
            </span>
            <span style={{ fontSize: 14, fontWeight: 600, paddingBottom: 6 }}>
              today&apos;s score
            </span>
          </div>
        </Feature>
      </div>
      <div className="hp-srow" style={{ gap: 20 }}>
        <Feature
          color="#BE185D"
          icon="journal"
          title="A journal beside your habits"
          text="Write a few lines a day with an optional mood and tags, or answer a reflection prompt (24 built in, or your own). Stats show how your mood lines up with your habit score."
        >
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {[
              ["Mood", "Good"],
              ["Prompt", "What made today easier?"],
              ["Great days", "92% average score"],
            ].map(([a, b]) => (
              <span
                key={a}
                className="hp-glass"
                style={{
                  minHeight: 40,
                  padding: "8px 14px",
                  borderRadius: 20,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "space-between",
                  gap: 12,
                  fontSize: 15,
                  fontWeight: 600,
                }}
              >
                {a}
                <span style={{ fontSize: 14, fontWeight: 500 }}>{b}</span>
              </span>
            ))}
          </div>
        </Feature>
        <Feature
          color="#1D4ED8"
          icon="ai"
          title="Connect your AI assistant"
          text="Connect Claude, ChatGPT, Cursor or another MCP app. You choose what each connection may do, journal access starts switched off, and it can never delete anything."
        >
          <div className="hp-srow" style={{ gap: 8 }}>
            {["Claude", "ChatGPT", "Cursor", "You choose", "Never deletes"].map(
              (t) => (
                <span key={t} className="hp-glass" style={pill}>
                  {t}
                </span>
              ),
            )}
          </div>
        </Feature>
      </div>
      <div className="hp-srow" style={{ gap: 20 }}>
        <Mini
          icon="offline"
          title="Works offline"
          text="The phone app keeps working without signal and syncs when you're back online. On Android you can even start without an account."
        />
        <Mini
          icon="finger"
          title="Fingerprint lock"
          text="Keep your habits private on your phone with a fingerprint."
        />
        <Mini
          icon="sync"
          title="Phone and web"
          text="Use it on your Android phone and in any browser. Same habits, same streaks."
        />
      </div>
    </section>
  );
}

/* ---------- routines showcase (dark, cover-flow) ---------- */
function RoutinesShowcase() {
  const flow = useCoverFlow({
    count: SHOWCASE_ROUTINES.length,
    initial: 1,
    spacing: 230,
    haze: "#0A0A0A",
    hazeMax: 0.45,
    shadow: (near) =>
      `0 ${Math.round(26 - near * 14)}px ${Math.round(56 - near * 24)}px -20px rgb(0 0 0 / ${(0.7 - near * 0.4).toFixed(2)})`,
  });
  const tick = (t: string) => (
    <li
      key={t}
      style={{
        display: "flex",
        alignItems: "center",
        gap: 12,
        fontSize: 17,
        fontWeight: 600,
      }}
    >
      <span
        style={{
          width: 32,
          height: 32,
          borderRadius: 16,
          background: "var(--hp-accent)",
          display: "grid",
          placeItems: "center",
        }}
      >
        <Icon name="check" size={16} width={3} color="#fff" />
      </span>
      {t}
    </li>
  );
  const round = {
    width: 48,
    height: 48,
    borderRadius: 24,
    border: "1px solid #404040",
    background: "transparent",
    display: "grid",
    placeItems: "center",
    cursor: "pointer",
    padding: 0,
  } as const;
  return (
    <section
      id="routines"
      aria-label="Routines"
      className="hp-on-dark"
      style={{ padding: "48px 0" }}
    >
      <div className="hp-wrap">
        <div
          className="hp-srow"
          style={{
            borderRadius: 40,
            background: "var(--hp-ink)",
            color: "#fff",
            padding: "clamp(32px, 5vw, 72px)",
            alignItems: "center",
            gap: 48,
            overflow: "hidden",
          }}
        >
          <div
            style={{
              flex: "1 1 380px",
              minWidth: 0,
              display: "flex",
              flexDirection: "column",
              gap: 22,
            }}
          >
            <span className="hp-eyebrow" style={{ color: "#FDBA74" }}>
              Routines
            </span>
            <h2 className="hp-sh2" style={{ color: "#fff" }}>
              Plan your day in routines
              <Dot />
            </h2>
            <p className="hp-lead" style={{ color: "#D4D4D4" }}>
              Morning, midday, wind down. Swipe between your routines, see
              what&apos;s next, and get reminded at the right time in a way
              you&apos;ll actually notice.
            </p>
            <ul
              style={{
                margin: 0,
                padding: 0,
                listStyle: "none",
                display: "flex",
                flexDirection: "column",
                gap: 12,
              }}
            >
              {[
                "A time, days and habits for each routine",
                "Pick a sound and a vibration pattern",
                "Scheduled on your Android phone, even offline",
              ].map(tick)}
            </ul>
          </div>
          <div
            style={{
              flex: "1 1 440px",
              minWidth: 0,
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              gap: 18,
            }}
          >
            <div
              {...flow.handlers}
              tabIndex={0}
              role="region"
              aria-roledescription="carousel"
              aria-label="Example routines"
              onKeyDown={(e) => {
                if (e.key === "ArrowLeft") {
                  e.preventDefault();
                  flow.go(flow.idx - 1);
                } else if (e.key === "ArrowRight") {
                  e.preventDefault();
                  flow.go(flow.idx + 1);
                }
              }}
              style={{
                position: "relative",
                width: "100%",
                maxWidth: 520,
                height: 300,
                overflow: "hidden",
                perspective: 1100,
                touchAction: "pan-y",
                cursor: "grab",
              }}
            >
              <div
                style={{
                  position: "absolute",
                  inset: 0,
                  transformStyle: "preserve-3d",
                }}
              >
                {SHOWCASE_ROUTINES.map((r, i) => {
                  const c = flow.card(i);
                  return (
                    <article
                      key={r.name}
                      aria-hidden={!c.front}
                      aria-label={`${r.name}, ${r.time} ${r.ampm}`}
                      style={{
                        position: "absolute",
                        left: "50%",
                        top: 18,
                        width: 290,
                        height: 250,
                        marginLeft: -145,
                        borderRadius: 32,
                        background: r.color,
                        color: "#fff",
                        padding: "20px 20px 22px 22px",
                        display: "flex",
                        flexDirection: "column",
                        justifyContent: "space-between",
                        userSelect: "none",
                        overflow: "hidden",
                        ...c.style,
                      }}
                    >
                      <span
                        style={{
                          position: "absolute",
                          inset: 0,
                          pointerEvents: "none",
                          ...c.hazeStyle,
                        }}
                        aria-hidden="true"
                      />
                      <span
                        style={{
                          position: "relative",
                          alignSelf: "flex-start",
                          height: 32,
                          padding: "0 12px",
                          borderRadius: 16,
                          background: "#fff",
                          color: r.color,
                          display: "inline-flex",
                          alignItems: "center",
                          gap: 6,
                          fontSize: 14,
                          fontWeight: 700,
                        }}
                      >
                        <Icon
                          name="bell"
                          size={14}
                          width={2.6}
                          color={r.color}
                        />
                        {r.status}
                      </span>
                      <div
                        style={{
                          position: "relative",
                          display: "flex",
                          flexDirection: "column",
                          gap: 4,
                        }}
                      >
                        <span
                          className="hp-display"
                          style={{
                            fontSize: 64,
                            fontWeight: 600,
                            letterSpacing: -2.6,
                            lineHeight: 0.9,
                          }}
                        >
                          {r.time}
                          <span
                            style={{
                              fontSize: 24,
                              letterSpacing: 0,
                              marginLeft: 5,
                            }}
                          >
                            {r.ampm}
                          </span>
                        </span>
                        <span
                          className="hp-display"
                          style={{ fontSize: 22, fontWeight: 500 }}
                        >
                          {r.name}
                        </span>
                      </div>
                      <div
                        style={{
                          position: "relative",
                          display: "flex",
                          alignItems: "center",
                          gap: 12,
                          fontSize: 14,
                          fontWeight: 600,
                        }}
                      >
                        <span
                          style={{
                            display: "flex",
                            alignItems: "center",
                            gap: 5,
                          }}
                        >
                          <Icon name="sound" size={15} color="#fff" />
                          {r.sound}
                        </span>
                        <span
                          style={{
                            display: "flex",
                            alignItems: "center",
                            gap: 5,
                          }}
                        >
                          <Icon name="vibe" size={15} color="#fff" />
                          {r.vibe}
                        </span>
                      </div>
                    </article>
                  );
                })}
              </div>
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
              <button
                type="button"
                aria-label="Previous routine"
                className="hp-press"
                onClick={() => flow.go(flow.idx - 1)}
                style={round}
              >
                <Icon name="left" size={20} width={2.4} color="#fff" />
              </button>
              <div style={{ display: "flex", gap: 0 }}>
                {SHOWCASE_ROUTINES.map((r, i) => (
                  <button
                    key={r.name}
                    type="button"
                    aria-label={`Show ${r.name}`}
                    aria-current={i === flow.idx ? "true" : undefined}
                    onClick={() => flow.go(i)}
                    style={{
                      width: 44,
                      height: 44,
                      border: 0,
                      background: "transparent",
                      padding: 0,
                      cursor: "pointer",
                      display: "grid",
                      placeItems: "center",
                    }}
                  >
                    <span
                      style={{
                        width: i === flow.idx ? 22 : 8,
                        height: 8,
                        borderRadius: 4,
                        background:
                          i === flow.idx ? "#fff" : LANDING_COLORS.dotOff,
                        transition: "width 0.25s ease",
                      }}
                    />
                  </button>
                ))}
              </div>
              <button
                type="button"
                aria-label="Next routine"
                className="hp-press"
                onClick={() => flow.go(flow.idx + 1)}
                style={round}
              >
                <Icon name="right" size={20} width={2.4} color="#fff" />
              </button>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}

/* ---------- how it works ---------- */
function HowItWorks() {
  const steps = [
    [
      "Add your habits",
      "Start with one or two. Choose a type, how often, and how much it matters to you.",
    ],
    [
      "Build a routine",
      "Group habits by time of day and choose how you want to be reminded.",
    ],
    [
      "Tick and keep going",
      "Check things off as you go. Your score and streaks update straight away.",
    ],
  ];
  return (
    <section
      aria-label="How it works"
      className="hp-wrap"
      style={{
        paddingTop: 96,
        paddingBottom: 48,
        display: "flex",
        flexDirection: "column",
        gap: 40,
      }}
    >
      <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
        <span className="hp-eyebrow">How it works</span>
        <h2 className="hp-sh2">
          Three steps to a streak
          <Dot />
        </h2>
      </div>
      <ol
        className="hp-srow"
        style={{ margin: 0, padding: 0, listStyle: "none", gap: 20 }}
      >
        {steps.map(([t, p], i) => (
          <li key={t} className="hp-step">
            <span
              className="hp-display"
              style={{
                width: 48,
                height: 48,
                borderRadius: 24,
                background: "var(--hp-ink)",
                color: "#fff",
                display: "grid",
                placeItems: "center",
                fontSize: 22,
                fontWeight: 600,
              }}
            >
              {i + 1}
            </span>
            <h3>{t}</h3>
            <p>{p}</p>
          </li>
        ))}
      </ol>
    </section>
  );
}

/* ---------- open source & voluntary support ---------- */
function Support() {
  const links = getSupportLinks();
  return (
    <section
      id="support"
      aria-label="Open source and support"
      className="hp-wrap"
      style={{
        paddingTop: 96,
        paddingBottom: 48,
        display: "flex",
        flexDirection: "column",
        gap: 32,
      }}
    >
      <div
        style={{
          display: "flex",
          flexDirection: "column",
          gap: 16,
          maxWidth: 660,
        }}
      >
        <span className="hp-eyebrow">Open source &amp; support</span>
        <h2 className="hp-sh2">
          100% free &amp; ad-free. Supported by you
          <Dot />
        </h2>
        <p className="hp-lead">
          Every feature—all 4 themes, AI &amp; MCP connections, journals,
          routines, full JSON/CSV/Loop import &amp; export, and self-hosting—is
          free forever under AGPL-3.0. If Habits Pen helps your routine, you can
          support its creator directly:
        </p>
      </div>
      <div className="hp-srow" style={{ gap: 16, alignItems: "stretch" }}>
        {links.map((item) => (
          <a
            key={item.id}
            href={item.href}
            target="_blank"
            rel="noopener noreferrer"
            className="hp-scard hp-press"
            style={{
              flex: "1 1 220px",
              display: "flex",
              flexDirection: "column",
              justifyContent: "space-between",
              gap: 12,
              padding: 24,
              borderRadius: 24,
              border: "1px solid var(--hp-line)",
              background: "var(--hp-card)",
              textDecoration: "none",
              color: "var(--hp-ink)",
            }}
          >
            <div>
              <h3
                className="hp-display"
                style={{ margin: 0, fontSize: 20, fontWeight: 700 }}
              >
                {item.label}
              </h3>
              <p
                style={{
                  margin: "8px 0 0",
                  fontSize: 15,
                  lineHeight: 1.5,
                  color: "var(--hp-muted)",
                }}
              >
                {item.description}
              </p>
            </div>
            <span
              style={{
                display: "inline-flex",
                alignItems: "center",
                gap: 6,
                fontSize: 14,
                fontWeight: 700,
                color: "var(--hp-accent-text)",
              }}
            >
              Support on {item.label}
              <Arrow />
            </span>
          </a>
        ))}
      </div>
    </section>
  );
}

/* ---------- FAQ ---------- */
/** An answer, with its one linked phrase (if any) as a link. */
function FaqAnswer({ item }: { item: SiteFaqItem }) {
  const style = { fontWeight: 700, color: "var(--hp-accent-text)" } as const;
  if (!item.link) return <>{item.a}</>;
  const [before, after] = item.a.split(item.link.text);
  return (
    <>
      {before}
      {item.link.href.startsWith("/") ? (
        <Link href={item.link.href} style={style}>
          {item.link.text}
        </Link>
      ) : (
        <a href={item.link.href} style={style}>
          {item.link.text}
        </a>
      )}
      {after}
    </>
  );
}

function Faq() {
  const [open, setOpen] = useState(0);
  return (
    <section
      id="faq"
      aria-label="Questions"
      className="hp-wrap hp-srow"
      style={{ paddingTop: 96, paddingBottom: 48, gap: 48 }}
    >
      <div
        style={{
          flex: "1 1 300px",
          minWidth: 0,
          display: "flex",
          flexDirection: "column",
          gap: 14,
        }}
      >
        <span className="hp-eyebrow">Questions</span>
        <h2 className="hp-sh2">
          Good to know
          <Dot />
        </h2>
        <p
          style={{
            margin: 0,
            fontSize: 17,
            lineHeight: 1.55,
            color: "var(--hp-muted)",
          }}
        >
          Something else? Write to{" "}
          <a
            href="mailto:support@habitspen.com"
            style={{ fontWeight: 700, color: "var(--hp-accent-text)" }}
          >
            support@habitspen.com
          </a>
          .
        </p>
      </div>
      <div
        style={{
          flex: "2 1 520px",
          minWidth: 0,
          borderTop: "1px solid var(--hp-line)",
        }}
      >
        {SITE_FAQ.map((item, i) => {
          const { q } = item;
          const on = open === i;
          return (
            <div key={q} style={{ borderBottom: "1px solid var(--hp-line)" }}>
              <h3 style={{ margin: 0 }}>
                <button
                  type="button"
                  className="hp-faq-q"
                  aria-expanded={on}
                  aria-controls={`faq-${i}`}
                  onClick={() => setOpen(on ? -1 : i)}
                >
                  {q}
                  <span
                    className="hp-faq-plus"
                    style={{
                      background: on ? "var(--hp-ink)" : "var(--hp-surface)",
                      transform: `rotate(${on ? 45 : 0}deg)`,
                    }}
                  >
                    <Icon
                      name="plus"
                      size={18}
                      width={2.6}
                      color={on ? "#fff" : "var(--hp-ink)"}
                    />
                  </span>
                </button>
              </h3>
              <div
                id={`faq-${i}`}
                style={{
                  display: "grid",
                  gridTemplateRows: on ? "1fr" : "0fr",
                  transition: "grid-template-rows 0.45s var(--hp-ease-out)",
                }}
              >
                <div style={{ overflow: "hidden", minHeight: 0 }}>
                  <p
                    style={{
                      margin: 0,
                      padding: "0 56px 22px 0",
                      fontSize: 17,
                      lineHeight: 1.55,
                      color: "var(--hp-muted)",
                      opacity: on ? 1 : 0,
                      transition: "opacity 0.35s ease",
                    }}
                  >
                    <FaqAnswer item={item} />
                  </p>
                </div>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}

/* ---------- final CTA + footer ---------- */
function CtaBand() {
  return (
    <section
      id="android"
      aria-label="Get started"
      className="hp-wrap hp-on-dark"
      style={{ paddingTop: 72, paddingBottom: 96 }}
    >
      <div
        className="hp-srow"
        style={{
          position: "relative",
          overflow: "hidden",
          borderRadius: 40,
          background: LANDING_COLORS.ctaBg,
          color: "#fff",
          padding: "clamp(36px, 6vw, 80px)",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 32,
        }}
      >
        <span
          aria-hidden="true"
          className="hp-f7"
          style={{
            position: "absolute",
            right: -40,
            top: -60,
            width: 260,
            height: 260,
            borderRadius: 130,
            background: `rgb(255 255 255 / ${LANDING_COLORS.ctaBubbleAlphas[0]})`,
          }}
        />
        <span
          aria-hidden="true"
          className="hp-f4"
          style={{
            position: "absolute",
            right: 180,
            bottom: -80,
            width: 180,
            height: 180,
            borderRadius: 90,
            background: `rgb(255 255 255 / ${LANDING_COLORS.ctaBubbleAlphas[1]})`,
          }}
        />
        <div
          style={{
            position: "relative",
            display: "flex",
            flexDirection: "column",
            gap: 14,
            maxWidth: 640,
          }}
        >
          <h2
            className="hp-display"
            style={{
              margin: 0,
              fontSize: "clamp(36px, 4.6vw, 60px)",
              fontWeight: 600,
              letterSpacing: -1.8,
              lineHeight: 1,
            }}
          >
            Start your first streak today.
          </h2>
          <p style={{ margin: 0, fontSize: 19, lineHeight: 1.5 }}>
            100% free, ad-free, and open source under AGPL-3.0. Use it on the
            web, grab the Android app, or self-host your own server.
          </p>
        </div>
        <div className="hp-srow" style={{ position: "relative", gap: 12 }}>
          <a href={SIGNUP} className="hp-btn hp-btn--ink hp-press">
            Start free
            <Arrow color="#FDBA74" />
          </a>
          <a
            href={BETA}
            className="hp-btn hp-press"
            style={{
              padding: "0 26px",
              background: "#fff",
              color: "#9A3412",
              fontSize: 17,
              fontWeight: 700,
            }}
          >
            <Icon name="phone" size={20} color="#9A3412" />
            Join the Android beta
          </a>
        </div>
      </div>
    </section>
  );
}

function SiteFooter() {
  const hydrated = useHydrated();
  const year = hydrated ? new Date().getFullYear() : 2026;
  return (
    <footer
      style={{
        background: "var(--hp-page-wide)",
        borderTop: "1px solid #ECECEE",
      }}
    >
      <div
        className="hp-wrap hp-srow"
        style={{
          paddingTop: 48,
          paddingBottom: 40,
          justifyContent: "space-between",
          gap: 32,
        }}
      >
        <div
          style={{
            display: "flex",
            flexDirection: "column",
            gap: 14,
            maxWidth: 320,
          }}
        >
          {/* eslint-disable-next-line @next/next/no-html-link-for-pages */}
          <a
            href="/"
            style={{
              display: "flex",
              alignItems: "center",
              gap: 12,
              textDecoration: "none",
              color: "var(--hp-ink)",
            }}
          >
            <Logo size={44} title={null} />
            <Wordmark size={22} />
          </a>
          <p
            style={{
              margin: 0,
              fontSize: 15,
              lineHeight: 1.5,
              color: "var(--hp-muted)",
            }}
          >
            A simple habit tracker for your phone and the web.
          </p>
        </div>
        <div className="hp-srow" style={{ gap: 48 }}>
          <div className="hp-foot-col">
            <span style={{ fontSize: 14, fontWeight: 700 }}>Product</span>
            <a href="#features">Features</a>
            <a href="#routines">Routines</a>
            <a href="#support">Support</a>
            <Link href="/android">Android app</Link>
          </div>
          <div className="hp-foot-col">
            <span style={{ fontSize: 14, fontWeight: 700 }}>Help</span>
            <a href="#faq">Questions</a>
            <Link href="/help">Help</Link>
            <a href="mailto:support@habitspen.com">support@habitspen.com</a>
          </div>
          <div className="hp-foot-col">
            <span style={{ fontSize: 14, fontWeight: 700 }}>Legal</span>
            <Link href="/privacy">Privacy policy</Link>
            <Link href="/terms">Terms</Link>
          </div>
        </div>
      </div>
      <div
        className="hp-wrap"
        style={{ paddingBottom: 32, fontSize: 14, color: "var(--hp-muted)" }}
      >
        © {year} Habits Pen
      </div>
    </footer>
  );
}
