export default function Loading() {
  return (
    <div className="hp-apage hp-stats" role="status" aria-label="Loading">
      <div
        style={{
          height: 52,
          width: 180,
          borderRadius: 16,
          background: "var(--card)",
        }}
      />
      <div className="hp-tiles">
        {[0, 1, 2, 3].map((k) => (
          <div
            key={k}
            style={{
              minHeight: 118,
              borderRadius: 22,
              background: "var(--card)",
            }}
          />
        ))}
      </div>
      <div
        style={{
          height: 280,
          borderRadius: 24,
          background: "var(--card)",
        }}
      />
    </div>
  );
}
