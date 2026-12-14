export default function Loading() {
  return (
    <div className="hp-apage" role="status" aria-label="Loading">
      <div
        style={{
          height: 52,
          width: 180,
          borderRadius: 16,
          background: "var(--hp-surface)",
        }}
      />
      <div
        style={{
          height: 52,
          borderRadius: 26,
          background: "var(--hp-surface)",
        }}
      />
      {[0, 1, 2, 3].map((k) => (
        <div
          key={k}
          style={{
            height: 76,
            borderRadius: 24,
            background: "var(--hp-surface)",
          }}
        />
      ))}
    </div>
  );
}
