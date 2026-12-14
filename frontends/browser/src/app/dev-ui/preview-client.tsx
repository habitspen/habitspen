"use client";

import { useSearchParams } from "next/navigation";
import { type CSSProperties, useEffect, useState } from "react";
import { HpFrame } from "@/components/hp-frame";
import {
  CircleButton,
  HpMessage,
  PillButton,
  RaisedButton,
  ScoreRing,
  Segmented,
  Sheet,
  SurfaceButton,
  Switch,
  useToast,
} from "@/components/hp";
import {
  ALL_THEMES,
  parseTheme,
  setPreviewTheme,
  type ThemeId,
  useActiveTheme,
} from "@/lib/appearance";
import {
  HABIT_ICON_CHOICES,
  HP_PALETTE,
  ROUTINE_ICON_CHOICES,
} from "@/lib/hp-days";
import { HpIcon, type IconName } from "@/lib/icons";
import { DESTINATIONS } from "@/lib/nav";

const TOKEN_SWATCHES: readonly { name: string; token: string }[] = [
  { name: "--bg", token: "var(--bg)" },
  { name: "--panel", token: "var(--panel)" },
  { name: "--card", token: "var(--card)" },
  { name: "--srf", token: "var(--srf)" },
  { name: "--hsrf", token: "var(--hsrf)" },
  { name: "--raise", token: "var(--raise)" },
  { name: "--rev", token: "var(--rev)" },
  { name: "--acc", token: "var(--acc)" },
  { name: "--acct", token: "var(--acct)" },
  { name: "--del", token: "var(--del)" },
  { name: "--cor", token: "var(--cor)" },
  { name: "--line", token: "var(--line)" },
];

const UI_ICONS: readonly IconName[] = [
  "calendarMonth",
  "layout",
  "grow",
  "shrink",
  "pen",
  "trash",
  "check",
  "cl",
  "cr",
  "diamond",
  "slip",
  "crown",
];

const BAR_ICONS: readonly { name: IconName; label: string }[] = [
  { name: "today", label: "Today" },
  { name: "tiles", label: "Tiles" },
  { name: "journal", label: "Journal" },
  { name: "stats", label: "Stats" },
  { name: "settings", label: "Settings" },
];

export function DevUiPreview() {
  const params = useSearchParams();
  const activeTheme = useActiveTheme();
  const toast = useToast();

  const initialTab = Number(params.get("tab") ?? "0");
  const [selected, setSelected] = useState(
    Number.isInteger(initialTab) && initialTab >= 0 && initialTab < 5
      ? initialTab
      : 0,
  );
  const [calOpen, setCalOpen] = useState(false);
  const [editing, setEditing] = useState(false);
  const [score, setScore] = useState(68);
  const [swOn, setSwOn] = useState(true);
  const [seg2, setSeg2] = useState<"habits" | "routines">("habits");
  const [sheetOpen, setSheetOpen] = useState(false);
  const [iconsActive, setIconsActive] = useState(true);

  useEffect(() => {
    document.documentElement.setAttribute("data-signed-in", "1");
    const qTheme = params.get("theme");
    if (qTheme) {
      setPreviewTheme(parseTheme(qTheme));
    }
  }, [params]);

  const sectionTitle: CSSProperties = {
    fontFamily: "var(--hp-font-display)",
    fontSize: 22,
    fontWeight: 600,
    lineHeight: 1.2,
    margin: "8px 0 0",
    color: "var(--ink)",
  };

  const cardStyle: CSSProperties = {
    background: "var(--card)",
    boxShadow: "var(--hair)",
    borderRadius: 22,
    padding: 16,
    display: "flex",
    flexDirection: "column",
    gap: 14,
  };

  return (
    <HpFrame
      signedIn
      selected={selected}
      onPress={(href) => {
        const idx = DESTINATIONS.findIndex((d) => d.href === href);
        if (idx >= 0) setSelected(idx);
      }}
    >
      <div
        className="hp-apage"
        style={{ paddingTop: 28, paddingBottom: 132, gap: 20 }}
      >
        {/* Header mirroring Today */}
        <header
          style={{
            display: "flex",
            alignItems: "center",
            gap: 10,
            flexWrap: "wrap",
          }}
        >
          <h1
            className="hp-display"
            style={{
              fontSize: 40,
              fontWeight: 600,
              lineHeight: 1,
              letterSpacing: "-0.02em",
              margin: 0,
              flex: 1,
              minWidth: 120,
            }}
          >
            Dec<span style={{ color: "var(--acc)" }}>.</span>
          </h1>
          <PillButton active onClick={() => setScore(68)}>
            Today
          </PillButton>
          <CircleButton
            icon="calendarMonth"
            active={calOpen}
            tilt={calOpen}
            aria-label="Toggle calendar"
            aria-expanded={calOpen}
            onClick={() => setCalOpen((v) => !v)}
          />
          <ScoreRing score={score} />
        </header>

        {/* 4-Theme Switcher */}
        <section style={cardStyle}>
          <div
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              gap: 10,
              flexWrap: "wrap",
            }}
          >
            <span style={{ fontSize: 16, fontWeight: 700 }}>
              Theme: {activeTheme}
            </span>
            <span style={{ fontSize: 14, color: "var(--mute)" }}>
              Outfit + Urbanist · ≥14 px
            </span>
          </div>
          <Segmented<ThemeId>
            label="Theme preview"
            variant="slide"
            value={activeTheme}
            onChange={(t) => setPreviewTheme(t)}
            options={ALL_THEMES.map((t) => ({
              value: t,
              label: t === "glass" ? "Glass" : t[0].toUpperCase() + t.slice(1),
            }))}
          />
          <div
            style={{
              display: "grid",
              gridTemplateColumns: "repeat(auto-fill, minmax(96px, 1fr))",
              gap: 8,
            }}
          >
            {TOKEN_SWATCHES.map((s) => (
              <div
                key={s.name}
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 8,
                  padding: "6px 8px",
                  borderRadius: 12,
                  background: "var(--bg)",
                  boxShadow: "var(--hair)",
                }}
              >
                <span
                  style={{
                    width: 22,
                    height: 22,
                    borderRadius: 7,
                    background: s.token,
                    boxShadow: "inset 0 0 0 1px var(--line2)",
                    flex: "none",
                  }}
                />
                <span style={{ fontSize: 14, fontWeight: 600 }}>{s.name}</span>
              </div>
            ))}
          </div>
        </section>

        {/* Controls */}
        <h2 style={sectionTitle}>Controls</h2>
        <section style={cardStyle}>
          <div
            style={{
              display: "flex",
              flexWrap: "wrap",
              gap: 10,
              alignItems: "center",
            }}
          >
            {editing ? (
              <RaisedButton
                icon="check"
                active
                tilt
                accentCheck
                aria-pressed={true}
                onClick={() => setEditing(false)}
              >
                Done
              </RaisedButton>
            ) : (
              <SurfaceButton
                icon="layout"
                aria-pressed={false}
                onClick={() => setEditing(true)}
              >
                Edit layout
              </SurfaceButton>
            )}
            <SurfaceButton
              icon="pen"
              onClick={() =>
                setScore((s) => (s >= 100 ? 35 : Math.min(100, s + 16)))
              }
            >
              Score +16
            </SurfaceButton>
            <PillButton onClick={() => setSheetOpen(true)}>
              Open sheet
            </PillButton>
            <PillButton
              active
              onClick={() =>
                toast("Entry deleted", () => toast("Restored entry"))
              }
            >
              Show Undo toast
            </PillButton>
            <CircleButton
              size={40}
              icon="cl"
              nudge="left"
              aria-label="Previous"
            />
            <CircleButton size={40} icon="cr" nudge="right" aria-label="Next" />
            <CircleButton
              size={44}
              variant="surface"
              icon="trash"
              destructive
              aria-label="Delete"
            />
            <Switch
              on={swOn}
              onChange={setSwOn}
              label="Celebrate perfect days"
            />
          </div>
          <Segmented
            label="Tiles view"
            variant="slide"
            role="tablist"
            value={seg2}
            onChange={setSeg2}
            options={[
              { value: "habits", label: "Habits" },
              { value: "routines", label: "Routines" },
            ]}
          />
        </section>

        {/* 9-Colour Dual Palette */}
        <h2 style={sectionTitle}>9-colour dual palette</h2>
        <section style={cardStyle}>
          <div
            style={{
              display: "grid",
              gridTemplateColumns: "repeat(auto-fill, minmax(112px, 1fr))",
              gap: 8,
            }}
          >
            {HP_PALETTE.map((p) => (
              <div
                key={p.key}
                className="hp-tinted"
                style={
                  {
                    "--hcl": p.light,
                    "--hcd": p.dark,
                    borderRadius: 16,
                    padding: "10px 12px",
                    background: "color-mix(in srgb, var(--c) 14%, var(--hsrf))",
                    boxShadow: "var(--hair)",
                    display: "flex",
                    alignItems: "center",
                    gap: 8,
                  } as CSSProperties
                }
              >
                <span
                  style={{
                    width: 18,
                    height: 18,
                    borderRadius: 9,
                    background: "var(--c)",
                    flex: "none",
                  }}
                />
                <span style={{ fontSize: 14, fontWeight: 700 }}>{p.name}</span>
              </div>
            ))}
          </div>
        </section>

        {/* Role Icons: Bar, Routines, UI & 24 Habits */}
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 10,
          }}
        >
          <h2 style={sectionTitle}>Role icons (24 habits + UI)</h2>
          <PillButton
            active={iconsActive}
            onClick={() => setIconsActive((v) => !v)}
          >
            {iconsActive ? "Active state" : "Resting state"}
          </PillButton>
        </div>
        <section style={cardStyle}>
          <div style={{ display: "flex", flexWrap: "wrap", gap: 10 }}>
            {BAR_ICONS.map((b) => (
              <div
                key={b.name}
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  gap: 6,
                  padding: "6px 10px",
                  borderRadius: 14,
                  background: "var(--raise)",
                  boxShadow: "var(--raisesh)",
                  fontSize: 14,
                  fontWeight: 600,
                }}
              >
                <HpIcon name={b.name} size={22} active={iconsActive} />
                <span>{b.label}</span>
              </div>
            ))}
          </div>

          <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
            {ROUTINE_ICON_CHOICES.map((r, i) => {
              const p = HP_PALETTE[i % HP_PALETTE.length];
              return (
                <div
                  key={r.name}
                  className="hp-tinted"
                  style={
                    {
                      "--hcl": p.light,
                      "--hcd": p.dark,
                      display: "inline-flex",
                      alignItems: "center",
                      gap: 8,
                      padding: "6px 12px 6px 6px",
                      borderRadius: 16,
                      background: "var(--hsrf)",
                      boxShadow: "var(--hair)",
                      fontSize: 14,
                      fontWeight: 600,
                    } as CSSProperties
                  }
                >
                  <span
                    style={{
                      width: 34,
                      height: 34,
                      borderRadius: 11,
                      display: "grid",
                      placeItems: "center",
                      background:
                        "color-mix(in srgb, var(--c) 16%, transparent)",
                      color: "var(--c)",
                    }}
                  >
                    <HpIcon name={r.name} size={20} active={iconsActive} />
                  </span>
                  <span>{r.label}</span>
                </div>
              );
            })}
            {UI_ICONS.map((name) => (
              <span
                key={name}
                title={name}
                style={{
                  width: 40,
                  height: 40,
                  borderRadius: 13,
                  display: "grid",
                  placeItems: "center",
                  background: "var(--raise)",
                  boxShadow: "var(--raisesh)",
                  color: "var(--on2)",
                }}
              >
                <HpIcon name={name} size={20} active={iconsActive} />
              </span>
            ))}
          </div>

          <div
            style={{
              display: "grid",
              gridTemplateColumns: "repeat(auto-fill, minmax(56px, 1fr))",
              gap: 8,
            }}
          >
            {HABIT_ICON_CHOICES.map((h, i) => {
              const p = HP_PALETTE[i % HP_PALETTE.length];
              return (
                <div
                  key={h.name}
                  title={h.label}
                  className="hp-tinted"
                  style={
                    {
                      "--hcl": p.light,
                      "--hcd": p.dark,
                      height: 48,
                      borderRadius: 14,
                      display: "grid",
                      placeItems: "center",
                      background:
                        "color-mix(in srgb, var(--c) 14%, transparent)",
                      color: "var(--c)",
                    } as CSSProperties
                  }
                >
                  <HpIcon name={h.name} size={22} active={iconsActive} />
                </div>
              );
            })}
          </div>
        </section>
      </div>

      <Sheet
        open={sheetOpen}
        onClose={() => setSheetOpen(false)}
        label="Foundation preview sheet"
      >
        <HpMessage
          icon="diamond"
          level={2}
          title="Habits Pen sheet"
          text="Semantic tokens, glass blur, focus trap, and Escape handling work across all 4 themes."
        >
          <PillButton active onClick={() => setSheetOpen(false)}>
            Done
          </PillButton>
        </HpMessage>
      </Sheet>
    </HpFrame>
  );
}
