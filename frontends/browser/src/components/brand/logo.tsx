// The Habits Pen "Ink" mark (the owner's design, 25 November 2026): a tilted
// black notebook with an orange ribbon and a white tick, drawn on a 160 grid.
// Its size can also be set in CSS (width/height on the svg win over the
// attributes), which is how the account pages size it per screen.

export function Logo({
  size = 56,
  title = "Habits Pen",
  className,
}: {
  size?: number;
  /** Read out by screen readers; null when the name is written beside it. */
  title?: string | null;
  className?: string;
}) {
  const rings = [44, 68, 92, 116];
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 160 160"
      className={className}
      role={title ? "img" : undefined}
      aria-label={title ?? undefined}
      aria-hidden={title ? undefined : true}
    >
      <rect width="160" height="160" rx="36" fill="#F4F4F5" />
      <g transform="translate(76 80) scale(0.92) rotate(-6) translate(-85.5 -83)">
        <rect
          x="44"
          y="32"
          width="100"
          height="110"
          rx="16"
          fill="#000"
          fillOpacity="0.22"
        />
        <rect
          x="48"
          y="30"
          width="94"
          height="108"
          rx="14"
          fill="#fff"
          fillOpacity="0.6"
        />
        <rect x="44" y="27" width="94" height="109" rx="15" fill="#fff" />
        <path
          d="M131 40V124"
          stroke="#000"
          strokeOpacity="0.12"
          strokeWidth="1.5"
        />
        <rect x="38" y="24" width="90" height="112" rx="16" fill="#0A0A0A" />
        <path
          d="M54 24H60V136H54A16 16 0 0 1 38 120V40A16 16 0 0 1 54 24Z"
          fill="#262626"
        />
        <path d="M102 24H114V46L108 41L102 46Z" fill="#EA580C" />
        {rings.map((y) => (
          <g key={y}>
            <circle cx="45" cy={y} r="4.5" fill="#0A0A0A" />
            <rect
              x="27"
              y={y - 4.5}
              width="18"
              height="9"
              rx="4.5"
              fill="#404040"
            />
          </g>
        ))}
        <polyline
          points="71.8,82.9 85.8,97 112.2,67"
          fill="none"
          stroke="#fff"
          strokeWidth="12"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </g>
    </svg>
  );
}

/** "Habits" at 600 and " Pen" at 300 in the accent orange. */
export function Wordmark({ className = "" }: { className?: string }) {
  return (
    <span className={`hp-wordmark ${className}`}>
      Habits<span> Pen</span>
    </span>
  );
}
