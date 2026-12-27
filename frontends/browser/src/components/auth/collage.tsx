import type { CSSProperties, ReactNode } from "react";
import { Logo } from "@/components/brand/logo";

/**
 * Floating pieces of the app beside the form on wide screens. Decorative
 * only; each piece moves on its own rhythm (.hp-f1…7 in habits-pen.css).
 * Positions are the approved canvas's, in a 470 × 540 box that the page
 * scales per screen size (--hp-art-scale).
 */
export function Collage() {
  return (
    <div className="hp-art" aria-hidden="true">
      <div className="hp-art__box">
        {/* 1 · routine card (front) */}
        <Card
          className="hp-f1"
          style={{
            left: 170,
            top: 30,
            width: 236,
            height: 330,
            borderRadius: 32,
            background: "var(--hp-teal)",
            padding: 18,
            boxShadow: "0 30px 60px -24px rgb(14 116 144 / 0.55)",
          }}
        >
          <div style={{ display: "flex", gap: 5 }}>
            {[1, 0.35, 0.35].map((o, i) => (
              <span
                key={i}
                style={{
                  flex: 1,
                  height: 4,
                  borderRadius: 2,
                  background: `rgb(255 255 255 / ${o})`,
                }}
              />
            ))}
          </div>
          <Chip>
            <BellIcon />
            Next · in 1 h 10 m
          </Chip>
          <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
            <span
              className="hp-display"
              style={{
                fontSize: 58,
                fontWeight: 600,
                letterSpacing: -2.4,
                lineHeight: 0.95,
              }}
            >
              1:00
              <span style={{ fontSize: 22, letterSpacing: 0, marginLeft: 4 }}>
                PM
              </span>
            </span>
            <span
              className="hp-display"
              style={{ fontSize: 21, fontWeight: 500 }}
            >
              Midday reset
            </span>
            <span style={{ fontSize: 14, fontWeight: 500 }}>Every day</span>
          </div>
          <div style={{ display: "flex", gap: 6 }}>
            <IconDot d="M9.59 4.59A2 2 0 1 1 11 8H2m10.59 11.41A2 2 0 1 0 14 16H2m15.73-8.27A2.5 2.5 0 1 1 19.5 12H2" />
            <IconDot d="M12 2.69l5.66 5.66a8 8 0 1 1-11.31 0z" />
          </div>
        </Card>

        {/* 2 · habit tile */}
        <Card
          className="hp-f2"
          style={{
            left: 10,
            top: 140,
            width: 190,
            height: 150,
            borderRadius: 28,
            background: "var(--hp-orange)",
            padding: 16,
            boxShadow: "0 22px 44px -22px rgb(194 65 12 / 0.6)",
          }}
        >
          <div style={{ display: "flex", justifyContent: "space-between" }}>
            <IconDot d="M22 12h-4l-3 9L9 3l-3 9H2" size={40} />
            <span
              style={{
                width: 32,
                height: 32,
                borderRadius: 16,
                background: "#fff",
                display: "grid",
                placeItems: "center",
              }}
            >
              <Svg
                d="M20 6L9 17l-5-5"
                stroke="var(--hp-orange)"
                width={3.2}
                size={18}
              />
            </span>
          </div>
          <div style={{ display: "flex", flexDirection: "column", gap: 2 }}>
            <span style={{ fontSize: 18, fontWeight: 700 }}>Morning run</span>
            <span style={{ fontSize: 14, fontWeight: 500 }}>12-day streak</span>
          </div>
        </Card>

        {/* 3 · this week */}
        <Card
          className="hp-f3"
          style={{
            left: 60,
            top: 330,
            width: 220,
            height: 170,
            borderRadius: 26,
            background: "var(--panel)",
            color: "var(--hp-ink)",
            border: "1px solid var(--hp-line)",
            padding: "16px 18px",
            boxShadow: "var(--hair), 0 24px 50px -24px rgb(0 0 0 / 0.35)",
          }}
        >
          <div
            style={{
              display: "flex",
              justifyContent: "space-between",
              alignItems: "baseline",
            }}
          >
            <span style={{ fontSize: 14, fontWeight: 700 }}>This week</span>
            <span
              style={{
                fontSize: 14,
                fontWeight: 600,
                color: "var(--hp-muted)",
              }}
            >
              6 of 7 days
            </span>
          </div>
          <div
            style={{
              display: "flex",
              alignItems: "flex-end",
              gap: 8,
              height: 84,
            }}
          >
            {[70, 90, 45, 100, 80, 95, 60].map((h, i) => (
              <span
                key={i}
                style={{
                  flex: 1,
                  height: `${h}%`,
                  borderRadius: 6,
                  background:
                    i === 2
                      ? "var(--hp-line)"
                      : i === 6
                        ? "var(--hp-accent)"
                        : "var(--hp-ink)",
                }}
              />
            ))}
          </div>
        </Card>

        {/* 4 · time chip */}
        <div
          className="hp-f4"
          style={{
            left: 350,
            top: 64,
            height: 40,
            padding: "0 14px",
            borderRadius: 20,
            background: "var(--hp-violet)",
            color: "#fff",
            display: "flex",
            alignItems: "center",
            gap: 7,
            fontSize: 16,
            fontWeight: 700,
            whiteSpace: "nowrap",
            boxShadow: "0 14px 30px -14px rgb(109 40 217 / 0.7)",
          }}
        >
          <Svg
            d="M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2"
            size={17}
            width={2.4}
          />
          10:30 PM
        </div>

        {/* 5 · streak flame */}
        <div
          className="hp-f5"
          style={{
            left: 30,
            top: 40,
            width: 66,
            height: 66,
            borderRadius: 33,
            background: "var(--hp-amber)",
            display: "grid",
            placeItems: "center",
            boxShadow: "0 14px 30px -12px rgb(245 158 11 / 0.7)",
          }}
        >
          <svg width="32" height="32" viewBox="0 0 24 24" fill="#fff">
            <path d="M12 2c1.5 3 4.5 5 4.5 9.2A4.5 4.5 0 0 1 12 15.7a4.5 4.5 0 0 1-4.5-4.5c0-2 1-3.3 2-4.4.2 1.6 1 2.4 2 2.6-.4-2.3-.3-4.6.5-7.4zM6 14.5a6 6 0 0 0 12 0c0 3.6-2.7 7.5-6 7.5s-6-3.9-6-7.5z" />
          </svg>
        </div>

        {/* 6 · tick bubble */}
        <div
          className="hp-f6"
          style={{
            left: 380,
            top: 300,
            width: 76,
            height: 76,
            borderRadius: 38,
            background: "var(--hp-accent)",
            display: "grid",
            placeItems: "center",
            boxShadow:
              "0 16px 34px -12px color-mix(in srgb, var(--hp-accent) 75%, transparent)",
          }}
        >
          <Svg d="M20 6L9 17l-5-5" size={36} width={3.2} />
        </div>

        {/* 7 · app icon */}
        <div
          className="hp-f7"
          style={{
            left: 262,
            top: 386,
            filter: "drop-shadow(0 18px 22px rgb(10 10 10 / 0.28))",
          }}
        >
          <Logo size={112} title={null} />
        </div>
      </div>
    </div>
  );
}

function Card({
  className,
  style,
  children,
}: {
  className: string;
  style: CSSProperties;
  children: ReactNode;
}) {
  return (
    <div
      className={className}
      style={{
        color: "#fff",
        display: "flex",
        flexDirection: "column",
        justifyContent: "space-between",
        ...style,
      }}
    >
      {children}
    </div>
  );
}

function Chip({ children }: { children: ReactNode }) {
  return (
    <span
      style={{
        alignSelf: "flex-start",
        height: 30,
        padding: "0 12px",
        borderRadius: 15,
        background: "rgb(255 255 255 / 0.22)",
        display: "flex",
        alignItems: "center",
        gap: 6,
        fontSize: 14,
        fontWeight: 700,
      }}
    >
      {children}
    </span>
  );
}

function IconDot({ d, size = 38 }: { d: string; size?: number }) {
  return (
    <span
      style={{
        width: size,
        height: size,
        borderRadius: size / 2,
        background: "rgb(255 255 255 / 0.22)",
        display: "grid",
        placeItems: "center",
      }}
    >
      <Svg d={d} size={Math.round(size * 0.48)} width={2.4} />
    </span>
  );
}

function BellIcon() {
  return (
    <Svg
      d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9M13.73 21a2 2 0 0 1-3.46 0"
      size={13}
      width={2.8}
    />
  );
}

function Svg({
  d,
  size = 20,
  width = 2.2,
  stroke = "#fff",
}: {
  d: string;
  size?: number;
  width?: number;
  stroke?: string;
}) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke={stroke}
      strokeWidth={width}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d={d} />
    </svg>
  );
}
