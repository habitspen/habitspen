export default function TodayLoading() {
  return (
    <div className="hp-page hp-today">
      <div className="hp-today__col">
        <div
          data-slot="skeleton"
          role="status"
          aria-label="Loading"
          style={{ display: "flex", flexDirection: "column", gap: 18 }}
        >
          <div
            style={{
              height: 64,
              borderRadius: 20,
              background: "var(--hp-surface)",
            }}
          />
          <div
            style={{
              height: 120,
              borderRadius: 24,
              background: "var(--hp-surface)",
            }}
          />
          <div
            style={{
              height: 244,
              borderRadius: 32,
              background: "var(--hp-surface)",
            }}
          />
          <div
            style={{
              height: 120,
              borderRadius: 28,
              background: "var(--hp-surface)",
            }}
          />
        </div>
      </div>
    </div>
  );
}
