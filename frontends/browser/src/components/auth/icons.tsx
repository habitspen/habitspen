// The account pages' icons: plain 24-grid strokes, in the ink or the accent
// orange (#EA580C is for decoration only: arrows, info marks).

type IconProps = { size?: number; className?: string };

function Stroke({
  d,
  size = 20,
  width = 2.2,
  stroke = "var(--hp-accent)",
  className,
}: IconProps & { d: string; width?: number; stroke?: string }) {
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
      className={className}
    >
      <path d={d} />
    </svg>
  );
}

/** The main button's arrow. */
export function ArrowIcon(props: IconProps) {
  return <Stroke d="M5 12h14M13 6l6 6-6 6" width={2.6} {...props} />;
}

/** The small "i" beside hints. */
export function InfoIcon({ size = 15, ...props }: IconProps) {
  return (
    <Stroke
      d="M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 16v-4M12 8h.01"
      size={size}
      {...props}
    />
  );
}

/** A tick, for things that worked. */
export function CheckIcon({ size = 18, ...props }: IconProps) {
  return <Stroke d="M20 6L9 17l-5-5" size={size} width={2.6} {...props} />;
}

/** The password box's eye: diagonal slash draws cleanly across while hidden. */
export function EyeIcon({ off }: { off: boolean }) {
  return (
    <svg
      width={20}
      height={20}
      viewBox="0 0 24 24"
      fill="none"
      stroke="var(--hp-ink)"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
      <circle
        cx="12"
        cy="12"
        r="3"
        className="hp-eye__pupil"
        data-off={off || undefined}
      />
      <line
        x1="3"
        y1="3"
        x2="21"
        y2="21"
        stroke="var(--hp-eye-bg, var(--raise))"
        strokeWidth={4}
        className="hp-eye__slash"
        data-off={off || undefined}
      />
      <line
        x1="3"
        y1="3"
        x2="21"
        y2="21"
        className="hp-eye__slash"
        data-off={off || undefined}
      />
    </svg>
  );
}

/** "Get the Android app". */
export function PhoneIcon(props: IconProps) {
  return (
    <Stroke
      d="M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zM12 18h.01"
      size={18}
      {...props}
    />
  );
}

/** Small ring that turns while the main button waits for the server. */
export function Spinner() {
  return <span className="hp-spinner" aria-hidden="true" />;
}
