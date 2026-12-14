import type { CSSProperties, ReactNode } from "react";
import { type Mode, slotStyle } from "@/lib/motion";

type Props = {
  mode: Mode;
  login: ReactNode;
  signup: ReactNode;
  /** horizontal travel in px; log-in side uses -dx, sign-up side +dx */
  dx?: number;
  dy?: number;
  /** stagger for the arriving side, in ms */
  delay?: number;
  className?: string;
  style?: CSSProperties;
};

/** Two stacked states in one box; only the active one is visible, focusable and announced. */
export function Swap({
  mode,
  login,
  signup,
  dx = 16,
  dy = 0,
  delay = 0,
  className = "",
  style,
}: Props) {
  const isLogin = mode === "login";
  return (
    <div className={`hp-swap ${className}`} style={style}>
      <div
        style={slotStyle(isLogin, { dx: -dx, dy, delay })}
        aria-hidden={!isLogin}
        inert={!isLogin}
      >
        {login}
      </div>
      <div
        style={slotStyle(!isLogin, { dx, dy, delay })}
        aria-hidden={isLogin}
        inert={isLogin}
      >
        {signup}
      </div>
    </div>
  );
}
