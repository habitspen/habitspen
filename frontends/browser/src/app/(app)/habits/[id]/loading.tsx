export default function Loading() {
  return (
    <div className="hp-apage hp-hdetail" role="status" aria-label="Loading">
      <div
        style={{
          height: 44,
          width: 110,
          borderRadius: 22,
          background: "var(--hp-surface)",
        }}
      />
      <div
        style={{
          height: 56,
          width: 260,
          borderRadius: 18,
          background: "var(--hp-surface)",
        }}
      />
      <div className="hp-tiles">
        {[0, 1, 2, 3].map((k) => (
          <div
            key={k}
            style={{
              minHeight: 132,
              borderRadius: 26,
              background: "var(--hp-surface)",
            }}
          />
        ))}
      </div>
    </div>
  );
}
