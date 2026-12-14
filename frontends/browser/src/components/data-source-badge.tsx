/**
 * A permanent reminder, in `pnpm dev:live`, that this local copy of the
 * web app is working on the real data on the production server. Shows
 * nothing otherwise (NEXT_PUBLIC_DATA_SOURCE is set only by scripts/dev.mjs).
 * Styles: app/app.css (.hp-live-badge).
 */
export function DataSourceBadge() {
  if (process.env.NEXT_PUBLIC_DATA_SOURCE !== "live") return null;
  return (
    <div role="status" className="hp-live-badge">
      <span aria-hidden="true" />
      Live data
    </div>
  );
}
