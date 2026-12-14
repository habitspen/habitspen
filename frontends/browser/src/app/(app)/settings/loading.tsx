/** Grey card block while a Settings group loads inside SettingsLayout. */
export default function Loading() {
  return (
    <div className="hp-settings__group" role="status" aria-label="Loading">
      <div
        style={{
          height: 420,
          maxWidth: "100%",
          borderRadius: 32,
          background: "var(--hp-surface)",
        }}
      />
    </div>
  );
}
