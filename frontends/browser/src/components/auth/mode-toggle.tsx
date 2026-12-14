import type { Mode } from "@/lib/motion";

type Props = { mode: Mode; onChange: (m: Mode) => void; switches: number };

/** Grey track with a black pill that springs across and stretches as it travels. */
export function ModeToggle({ mode, onChange, switches }: Props) {
  const isLogin = mode === "login";
  return (
    <div
      className="hp-toggle"
      role="group"
      aria-label="Choose log in or sign up"
    >
      <span
        className="hp-toggle__pill"
        aria-hidden="true"
        style={{ transform: `translateX(${isLogin ? "0%" : "100%"})` }}
      >
        {/* key remounts the pill each switch so the stretch keyframe replays; skipped on first paint */}
        <span
          key={switches}
          data-stretch={switches > 0}
          style={{ transformOrigin: isLogin ? "right center" : "left center" }}
        />
      </span>
      <button
        type="button"
        className="hp-press"
        aria-pressed={isLogin}
        onClick={() => onChange("login")}
        style={{ color: isLogin ? "var(--revi)" : "var(--mute)" }}
      >
        Log in
      </button>
      <button
        type="button"
        className="hp-press"
        aria-pressed={!isLogin}
        onClick={() => onChange("signup")}
        style={{ color: isLogin ? "var(--mute)" : "var(--revi)" }}
      >
        Sign up
      </button>
    </div>
  );
}
