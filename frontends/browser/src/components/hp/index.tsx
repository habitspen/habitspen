"use client";

import {
  type ButtonHTMLAttributes,
  type ReactNode,
  useEffect,
  useRef,
  useState,
} from "react";
import { createPortal } from "react-dom";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { useHydrated } from "@/lib/browser";
import {
  clockOf,
  clockToMins,
  DAY_LONG,
  DAY_SHORT,
  daysText,
  minsToClock,
} from "@/lib/hp-days";
import {
  dismissHpToast,
  pauseHpToast,
  registerHpToaster,
  resumeHpToast,
  showHpToast,
  useHpToast,
} from "@/lib/hp-toast";
import { HpIcon, Icon, type IconName } from "@/lib/icons";
import { getFocusable, makeOthersInert, trapTab } from "@/lib/modal";
import { radioKeyHandler } from "@/lib/roving";

/*
 * Shared Habits Pen controls (SPEC-components-and-motion.md §2).
 * Every control uses semantic theme tokens (--srf, --raise, --card, --rev, etc.)
 * and scales cleanly across Light, Dark, Black, and Liquid Glass.
 */

/* ───────────── Shared Buttons ───────────── */

export interface ActionButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  icon?: IconName;
  iconSize?: number;
  active?: boolean;
  /** Runs the icon tilt + check-draw micro-animation. */
  tilt?: boolean;
  /** Uses --bacc accent stroke on .ko (e.g., Edit layout -> Done). */
  accentCheck?: boolean;
  destructive?: boolean;
}

/** Secondary control on the frosted bar surface (--srf + --hair). */
export function SurfaceButton({
  icon,
  iconSize = 20,
  active = false,
  tilt = false,
  destructive = false,
  className,
  children,
  type = "button",
  ...rest
}: ActionButtonProps) {
  const cls = [
    "hp-surf",
    "hp-press-btn",
    "hp-hit",
    active ? "is-on" : "",
    tilt ? "hp-tlt" : "",
    destructive ? "hp-del" : "",
    className ?? "",
  ]
    .filter(Boolean)
    .join(" ");
  return (
    <button type={type} className={cls} {...rest}>
      {icon && <HpIcon name={icon} size={iconSize} />}
      {children}
    </button>
  );
}

/** Raised pressable control (--raise + --raisesh). */
export function RaisedButton({
  icon,
  iconSize = 20,
  active = false,
  tilt = false,
  accentCheck = false,
  destructive = false,
  className,
  children,
  type = "button",
  ...rest
}: ActionButtonProps) {
  const cls = [
    "hp-raised",
    "hp-press-btn",
    "hp-hit",
    active ? "is-on" : "",
    tilt ? "hp-tlt" : "",
    accentCheck ? "hp-eon" : "",
    destructive ? "hp-del" : "",
    className ?? "",
  ]
    .filter(Boolean)
    .join(" ");
  return (
    <button type={type} className={cls} {...rest}>
      {icon && <HpIcon name={icon} size={iconSize} />}
      {children}
    </button>
  );
}

export interface CircleButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  size?: 40 | 44;
  variant?: "raised" | "surface" | "ghost";
  icon?: IconName;
  iconSize?: number;
  active?: boolean;
  tilt?: boolean;
  destructive?: boolean;
  /** Optional ±3px chevron nudge on click (for Prev/Next steppers). */
  nudge?: "left" | "right";
}

/** Circular 40px or 44px icon button (40px keeps a 44×44 touch target via .hp-hit). */
export function CircleButton({
  size = 44,
  variant = "raised",
  icon,
  iconSize,
  active = false,
  tilt = false,
  destructive = false,
  nudge,
  className,
  children,
  onClick,
  type = "button",
  ...rest
}: CircleButtonProps) {
  const [nudgeSeq, setNudgeSeq] = useState(0);
  const [nudging, setNudging] = useState(false);

  useEffect(() => {
    if (!nudging) return;
    const timer = window.setTimeout(() => setNudging(false), 320);
    return () => window.clearTimeout(timer);
  }, [nudging, nudgeSeq]);

  const base =
    variant === "raised"
      ? "hp-raised"
      : variant === "surface"
        ? "hp-surf"
        : "hp-ghost-btn";

  const cls = [
    base,
    "hp-press-btn",
    size === 40 ? "hp-circ hp-hit" : "hp-circ44",
    active ? "is-on" : "",
    tilt ? "hp-tlt" : "",
    destructive ? "hp-del" : "",
    nudging && nudge === "left" ? "hp-nud-l" : "",
    nudging && nudge === "right" ? "hp-nud-r" : "",
    className ?? "",
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <button
      type={type}
      className={cls}
      onClick={(event) => {
        if (nudge) {
          setNudging(true);
          setNudgeSeq((n) => n + 1);
        }
        onClick?.(event);
      }}
      {...rest}
    >
      {icon && (
        <HpIcon
          key={nudging ? `n-${nudgeSeq}` : "n"}
          name={icon}
          size={iconSize ?? (size === 44 ? 22 : 20)}
        />
      )}
      {children}
    </button>
  );
}

export interface PillButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  active?: boolean;
  icon?: IconName;
  iconSize?: number;
}

/** Pill chip/button (.hp-pill / .hp-pill.is-on with --rev / --revi when active). */
export function PillButton({
  active = false,
  icon,
  iconSize = 16,
  className,
  children,
  type = "button",
  ...rest
}: PillButtonProps) {
  const cls = [
    "hp-pill",
    "hp-press-btn",
    "hp-hit",
    active ? "is-on" : "",
    className ?? "",
  ]
    .filter(Boolean)
    .join(" ");
  return (
    <button type={type} className={cls} {...rest}>
      {icon && <HpIcon name={icon} size={iconSize} />}
      {children}
    </button>
  );
}

/* ───────────── Score Ring ─────────────
   56px default, stroke 5px, round cap, --line track, --acc progress, centred
   tabular Outfit 600 17px number (no %), 700ms ease-out cubic count-up and
   stroke glide; instant under reduced motion. */
export function ScoreRing({
  score,
  size = 56,
  label,
}: {
  score: number;
  size?: number;
  label?: string;
}) {
  const clamped = Math.max(0, Math.min(100, Math.round(score)));
  const motionPref = useMotionChoice();
  const [animated, setAnimated] = useState(clamped);
  const prevRef = useRef(clamped);

  useEffect(() => {
    const from = prevRef.current;
    prevRef.current = clamped;
    if (from === clamped) return;
    if (motionPref === "reduce" || motionReduced()) {
      const id = window.requestAnimationFrame(() => setAnimated(clamped));
      return () => window.cancelAnimationFrame(id);
    }
    let raf = 0;
    const start = performance.now();
    const tick = (now: number) => {
      const k = Math.min(1, (now - start) / 700);
      const eased = 1 - (1 - k) ** 3;
      setAnimated(Math.round(from + (clamped - from) * eased));
      if (k < 1) raf = window.requestAnimationFrame(tick);
    };
    raf = window.requestAnimationFrame(tick);
    return () => window.cancelAnimationFrame(raf);
  }, [clamped, motionPref]);

  const instant =
    motionPref === "reduce" ||
    (typeof document !== "undefined" && motionReduced());
  const display = instant ? clamped : animated;
  const stroke = size < 60 ? 5 : 6;
  const radius = size / 2 - stroke;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = circumference * (1 - clamped / 100);

  return (
    <div
      className="hp-ring"
      role="img"
      aria-label={label ?? `Daily score ${clamped} out of 100`}
      style={{ width: size, height: size }}
    >
      <svg
        width={size}
        height={size}
        viewBox={`0 0 ${size} ${size}`}
        aria-hidden="true"
        style={{ transform: "rotate(-90deg)" }}
      >
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="var(--line)"
          strokeWidth={stroke}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="var(--acc)"
          strokeWidth={stroke}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          className="hp-ring__arc"
          style={instant ? { transition: "none" } : undefined}
        />
      </svg>
      <b className="hp-ring__num">{display}</b>
    </div>
  );
}

/* ───────────── Toast (snackbar) ─────────────
   #0A0A0A pill (radius 16px), 170px bottom phone / 28px desktop, Undo pill
   #27272A / #FDBA74. The message itself lives in lib/hp-toast.ts. */

type ToastFn = (text: string, undo?: () => void) => void;

/** Shows a message in the design's toast, with Undo when [undo] is given. */
export function useToast(): ToastFn {
  return (text, undo) => showHpToast(text, { undo });
}

export function HpToaster({ barHidden = false }: { barHidden?: boolean }) {
  const toast = useHpToast();
  const holds = useRef({ hover: false, focus: false });
  useEffect(() => registerHpToaster(), []);
  const toastId = toast?.id;
  useEffect(() => {
    holds.current = { hover: false, focus: false };
  }, [toastId]);

  const hold = (key: "hover" | "focus", on: boolean) => {
    holds.current[key] = on;
    if (holds.current.hover || holds.current.focus) pauseHpToast();
    else resumeHpToast();
  };

  const problem = toast?.tone === "problem";
  const card = toast && (
    <div
      key={toast.id}
      className="hp-toast"
      data-bar-hidden={barHidden || undefined}
      onMouseEnter={() => hold("hover", true)}
      onMouseLeave={() => hold("hover", false)}
      onFocus={() => hold("focus", true)}
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
          hold("focus", false);
        }
      }}
    >
      <span style={{ display: "flex", alignItems: "center", gap: 10 }}>
        <Icon
          name={toast.tone === "problem" ? "info" : "check"}
          size={18}
          width={2.4}
          color="var(--accent-dk)"
          style={{ flex: "0 0 auto" }}
        />
        <span style={{ display: "flex", flexDirection: "column" }}>
          {toast.text}
          {toast.detail && (
            <span style={{ fontSize: 14, fontWeight: 500, color: "#D4D4D8" }}>
              {toast.detail}
            </span>
          )}
        </span>
      </span>
      <span className="hp-toast__actions">
        {toast.undo && (
          <button
            type="button"
            className="hp-toast__undo"
            onClick={() => {
              toast.undo?.();
              dismissHpToast(toast.id, "undo");
            }}
          >
            Undo
          </button>
        )}
        <button
          type="button"
          aria-label="Dismiss"
          className="hp-toast__x"
          onClick={() => dismissHpToast(toast.id, "dismiss")}
        >
          <Icon name="close" size={18} width={2.2} />
        </button>
      </span>
    </div>
  );
  return (
    <>
      <div role="status" className="hp-live">
        {problem ? null : card}
      </div>
      <div role="alert" className="hp-live">
        {problem ? card : null}
      </div>
    </>
  );
}

/* ───────────── Sheet / dialog ─────────────
   variant "auto": bottom sheet below 640px (top radius 28px, 40px slide-up
   220ms), centred 600px modal (radius 24px) from 640px. Preserves focus trap,
   inert siblings, and Escape handling. */
export function Sheet({
  open,
  onClose,
  label,
  children,
  variant = "auto",
  tall = false,
  flush = false,
}: {
  open: boolean;
  onClose: () => void;
  label: string;
  children: ReactNode;
  variant?: "auto" | "sheet";
  tall?: boolean;
  flush?: boolean;
}) {
  const modalRef = useRef<HTMLDivElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  const onCloseRef = useRef(onClose);
  useEffect(() => {
    onCloseRef.current = onClose;
  });
  // Portalled to <body>, so only once the page is in the browser.
  const hydrated = useHydrated();
  useEffect(() => {
    if (!open || !hydrated) return;
    const prev = document.activeElement as HTMLElement | null;
    const restoreInert = makeOthersInert(modalRef.current);
    const t = setTimeout(() => {
      if (!panel.current || panel.current.contains(document.activeElement)) {
        return;
      }
      (
        panel.current.querySelector<HTMLElement>(
          'input:not([disabled]):not([type="hidden"])',
        ) ?? panel.current
      ).focus({ preventScroll: true });
    }, 60);
    const onKey = (e: KeyboardEvent) => {
      if (panel.current?.querySelector('[role="alertdialog"]')) return;
      if (e.key === "Escape") {
        if (!e.defaultPrevented) {
          e.preventDefault();
          onCloseRef.current();
        }
        return;
      }
      if (panel.current) trapTab(e, panel.current);
    };
    document.addEventListener("keydown", onKey);
    return () => {
      clearTimeout(t);
      document.removeEventListener("keydown", onKey);
      restoreInert();
      if (prev?.isConnected) prev.focus?.();
    };
  }, [open, hydrated]);
  if (!hydrated) return null;
  return createPortal(
    <div
      ref={modalRef}
      className={`hp-modal hp-modal--${variant}${open ? " is-open" : ""}`}
      aria-hidden={!open}
      inert={!open}
    >
      <div
        className="hp-modal__backdrop"
        onClick={() => onCloseRef.current()}
      />
      <div
        ref={panel}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-label={label}
        className={`hp-modal__panel${tall ? " is-tall" : ""}${flush ? " is-flush" : ""}`}
      >
        {!flush && <span className="hp-modal__handle" aria-hidden="true" />}
        {children}
      </div>
    </div>,
    document.body,
  );
}

/* ───────────── Switch ─────────────
   50×30px track (--line -> --acc), 24px white knob sliding 20px (300ms spring),
   inside a >=44px touch target button. */
export function Switch({
  on,
  onChange,
  labelledBy,
  label,
}: {
  on: boolean;
  onChange: (v: boolean) => void;
  labelledBy?: string;
  label?: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={on}
      aria-labelledby={labelledBy}
      aria-label={label}
      className={`hp-switch${on ? " is-on" : ""}`}
      onClick={() => onChange(!on)}
    >
      <span className="hp-switch__track">
        <span className="hp-switch__knob" />
      </span>
    </button>
  );
}

/* ───────────── Segmented controls ─────────────
   Sliding --raise knob (380ms ease-slide), keyboard arrows & roving tabIndex,
   instant under reduced motion. */
export function Segmented<T extends string | number>({
  options,
  value,
  onChange,
  label,
  variant = "raised",
  tone = "light",
  role = "radiogroup",
  height = 44,
  disabled = false,
}: {
  options: { value: T; label: ReactNode; aria?: string }[];
  value: T;
  onChange: (v: T) => void;
  label: string;
  variant?: "raised" | "slide";
  tone?: "light" | "dark";
  role?: "radiogroup" | "tablist";
  height?: number;
  disabled?: boolean;
}) {
  const idx = Math.max(
    0,
    options.findIndex((o) => o.value === value),
  );
  const item = role === "tablist" ? "tab" : "radio";
  return (
    <div
      role={role}
      aria-label={label}
      aria-disabled={disabled || undefined}
      onKeyDown={radioKeyHandler()}
      className={`hp-seg hp-seg--${variant}${tone === "dark" ? " hp-seg--dark" : ""}${disabled ? " is-disabled" : ""}`}
    >
      {variant === "slide" && (
        <span
          aria-hidden="true"
          className="hp-seg__pill"
          style={{
            width: `calc((100% - 8px) / ${options.length})`,
            transform: `translateX(${idx * 100}%)`,
          }}
        />
      )}
      {options.map((o, i) => {
        const on = i === idx;
        const sel =
          role === "tablist" ? { "aria-selected": on } : { "aria-checked": on };
        return (
          <button
            key={String(o.value)}
            type="button"
            role={item}
            {...sel}
            aria-label={o.aria}
            disabled={disabled}
            tabIndex={i === idx ? 0 : -1}
            onClick={() => {
              if (!disabled) onChange(o.value);
            }}
            className={on ? "is-on" : undefined}
            style={{ height }}
          >
            {o.label}
          </button>
        );
      })}
    </div>
  );
}

/* ───────────── Time stepper (−15 / time / +15, tap time for exact minute) ───────────── */
export function TimeStepper({
  mins,
  onChange,
  size = "lg",
}: {
  mins: number;
  onChange: (m: number) => void;
  size?: "lg" | "sm";
}) {
  const [picking, setPicking] = useState(false);
  const c = clockOf(mins);
  const lg = size === "lg";
  const btn = lg ? 52 : 44;
  return (
    <div className="hp-time-stepper">
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 8,
        }}
      >
        <button
          type="button"
          aria-label="15 minutes earlier"
          onClick={() => {
            setPicking(false);
            onChange((mins + 1425) % 1440);
          }}
          className="hp-round hp-raised hp-press-btn"
          style={{
            width: btn,
            height: btn,
            borderRadius: btn / 2,
          }}
        >
          <Icon name="minus" size={20} width={2.2} />
        </button>
        {picking ? (
          <input
            type="time"
            aria-label="Exact time"
            className="hp-time-exact"
            autoFocus
            value={minsToClock(mins)}
            onChange={(e) => {
              const parsed = clockToMins(e.target.value);
              if (parsed !== null) onChange(parsed);
            }}
            onBlur={() => setPicking(false)}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.key === "Escape") {
                e.stopPropagation();
                setPicking(false);
              }
            }}
            style={{
              fontSize: lg ? 28 : 20,
              height: lg ? 52 : 44,
            }}
          />
        ) : (
          <button
            type="button"
            onClick={() => setPicking(true)}
            aria-label={`Set exact time, currently ${c.clock} ${c.ampm}`}
            title="Tap time for exact minute"
            data-time-readout
            className="hp-time-readout hp-display"
            style={{
              fontSize: lg ? 52 : 30,
              fontWeight: 600,
              letterSpacing: lg ? -2.2 : -1,
              lineHeight: 1,
            }}
          >
            <span aria-live="polite">
              {c.clock}
              <span
                style={{
                  fontSize: lg ? 20 : 15,
                  letterSpacing: 0,
                  marginLeft: lg ? 5 : 4,
                }}
              >
                {c.ampm}
              </span>
            </span>
            <Icon
              name="pen"
              size={lg ? 16 : 14}
              width={2}
              color="var(--mute)"
              style={{ flex: "0 0 auto" }}
            />
          </button>
        )}
        <button
          type="button"
          aria-label="15 minutes later"
          onClick={() => {
            setPicking(false);
            onChange((mins + 15) % 1440);
          }}
          className="hp-round hp-raised hp-press-btn"
          style={{
            width: btn,
            height: btn,
            borderRadius: btn / 2,
          }}
        >
          <Icon name="plus" size={20} width={2.2} />
        </button>
      </div>
      <p className="hp-time-cue">
        {picking
          ? "Type the exact time, then press Enter"
          : "Tap time for exact minute"}
      </p>
    </div>
  );
}

/* ───────────── Days picker (Monday first) with quick picks ───────────── */
const PRESETS: [string, number[]][] = [
  ["Every day", [1, 1, 1, 1, 1, 1, 1]],
  ["Weekdays", [1, 1, 1, 1, 1, 0, 0]],
  ["Weekends", [0, 0, 0, 0, 0, 1, 1]],
];
export function DaysPicker({
  days,
  onChange,
  color,
  label,
}: {
  days: number[];
  onChange: (d: number[]) => void;
  color: string;
  label: string;
}) {
  return (
    <div className="hp-afield">
      <div className="hp-afield__head">
        <span className="hp-afield__label">{label}</span>
        <span style={{ fontSize: 14, fontWeight: 700 }}>{daysText(days)}</span>
      </div>
      <div
        role="group"
        aria-label="Quick picks"
        style={{ display: "flex", gap: 8, flexWrap: "wrap" }}
      >
        {PRESETS.map(([l, d]) => {
          const on = d.join() === days.join();
          return (
            <button
              key={l}
              type="button"
              aria-pressed={on}
              onClick={() => onChange(d.slice())}
              className="hp-achip"
              style={{
                background: on ? "var(--rev)" : "var(--card)",
                color: on ? "var(--revi)" : "var(--ink)",
              }}
            >
              {l}
            </button>
          );
        })}
      </div>
      <div
        role="group"
        aria-label="Days"
        style={{ display: "flex", justifyContent: "space-between" }}
      >
        {DAY_SHORT.map((w, i) => (
          <button
            key={i}
            type="button"
            aria-label={DAY_LONG[i]}
            aria-pressed={!!days[i]}
            className="hp-round hp-press-btn"
            onClick={() => {
              const x = days.slice();
              x[i] = x[i] ? 0 : 1;
              onChange(x);
            }}
            style={{
              width: 44,
              height: 44,
              borderRadius: 22,
              background: days[i] ? color : "var(--card)",
              color: days[i] ? "var(--sxk)" : "var(--mute)",
              boxShadow: days[i] ? "none" : "var(--hair)",
              fontSize: 15,
              fontWeight: 700,
              transition: "background 0.2s ease, color 0.2s ease",
            }}
          >
            {w}
          </button>
        ))}
      </div>
    </div>
  );
}

/* ───────────── Confirm (destructive) ───────────── */
export function Confirm({
  title,
  body,
  cta,
  keep,
  busy = false,
  onConfirm,
  onCancel,
}: {
  title: string;
  body: string;
  cta: string;
  keep: string;
  busy?: boolean;
  onConfirm: () => void | Promise<unknown>;
  onCancel: () => void;
}) {
  const cardRef = useRef<HTMLDivElement>(null);
  const keepRef = useRef<HTMLButtonElement>(null);
  const onCancelRef = useRef(onCancel);
  const [pending, setPending] = useState(false);
  const inFlightRef = useRef(false);
  const mountedRef = useRef(true);
  const isBusy = busy || pending;
  const busyRef = useRef(isBusy);

  useEffect(() => {
    onCancelRef.current = onCancel;
    busyRef.current = isBusy;
  });

  useEffect(() => {
    mountedRef.current = true;
    const prev = document.activeElement as HTMLElement | null;
    keepRef.current?.focus({ preventScroll: true });
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        if (!busyRef.current) onCancelRef.current();
        return;
      }
      if (e.key === "Tab" && cardRef.current) {
        const focusables = getFocusable(cardRef.current);
        if (focusables.length === 0) return;
        const first = focusables[0];
        const last = focusables[focusables.length - 1];
        const active = document.activeElement as HTMLElement | null;
        if (e.shiftKey) {
          if (active === first || !cardRef.current.contains(active)) {
            e.preventDefault();
            last.focus();
          }
        } else if (active === last || !cardRef.current.contains(active)) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener("keydown", onKey, true);
    return () => {
      mountedRef.current = false;
      document.removeEventListener("keydown", onKey, true);
      if (prev?.isConnected) prev.focus?.();
    };
  }, []);

  const handleConfirm = () => {
    if (busy || inFlightRef.current) return;
    const result = onConfirm();
    if (result && typeof (result as Promise<unknown>).then === "function") {
      inFlightRef.current = true;
      setPending(true);
      Promise.resolve(result).finally(() => {
        inFlightRef.current = false;
        if (mountedRef.current) setPending(false);
      });
    }
  };

  return (
    <div className="hp-confirm">
      <div
        ref={cardRef}
        role="alertdialog"
        aria-modal="true"
        aria-label={title}
        className="hp-confirm__card"
      >
        <h3
          className="hp-display"
          style={{
            margin: 0,
            fontSize: 22,
            fontWeight: 600,
            letterSpacing: -0.4,
          }}
        >
          {title}
        </h3>
        <p
          style={{
            margin: "0 0 8px",
            fontSize: 15,
            fontWeight: 500,
            lineHeight: 1.45,
          }}
          className="hp-muted"
        >
          {body}
        </p>
        <button
          type="button"
          className="hp-abtn hp-abtn--redfill hp-press"
          disabled={isBusy}
          aria-busy={isBusy || undefined}
          onClick={handleConfirm}
        >
          {isBusy && <span className="hp-aspinner" aria-hidden="true" />}
          {cta}
        </button>
        <button
          ref={keepRef}
          type="button"
          className="hp-abtn hp-abtn--ghost"
          disabled={isBusy}
          onClick={onCancel}
        >
          {keep}
        </button>
      </div>
    </div>
  );
}

/** Weight bars: 1–3 small bars, the first `w` filled. */
export function WeightBars({
  w,
  on = "var(--ink)",
  off = "var(--line2)",
  bar = 4,
}: {
  w: number;
  on?: string;
  off?: string;
  bar?: number;
}) {
  return (
    <span
      aria-hidden="true"
      style={{ display: "flex", alignItems: "flex-end", gap: 2, height: 16 }}
    >
      {[1, 2, 3].map((k) => (
        <span
          key={k}
          style={{
            width: bar,
            height: 4 + k * 4,
            borderRadius: 2,
            background: k <= w ? on : off,
          }}
        />
      ))}
    </span>
  );
}

/* ───────────── Message screen ─────────────
   Page not found, error screen, "Update required" across all 4 themes. */
export function HpMessage({
  icon,
  title,
  text,
  level = 1,
  titleId,
  children,
}: {
  icon: IconName;
  title: string;
  text: ReactNode;
  /** 2 when the message covers a page that has its own heading. */
  level?: 1 | 2;
  titleId?: string;
  children?: ReactNode;
}) {
  const Heading = level === 1 ? "h1" : "h2";
  return (
    <div className="hp-msg">
      <span className="hp-msg__ico" aria-hidden="true">
        <HpIcon name={icon} size={28} width={2} color="var(--acc)" />
      </span>
      <Heading id={titleId} className="hp-display hp-msg__title">
        {title}
        <span className="hp-dot">.</span>
      </Heading>
      <p className="hp-msg__text">{text}</p>
      {children && <div className="hp-msg__actions">{children}</div>}
    </div>
  );
}
