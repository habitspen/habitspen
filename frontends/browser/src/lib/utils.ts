// Small helpers shared across the app.

/**
 * Runs [callback] on the next animation frame, never synchronously, so an
 * entrance animation starts from its first state after the page has painted.
 * Returns a function that cancels it (an effect's clean-up).
 */
export function nextFrame(callback: () => void): () => void {
  const frame = requestAnimationFrame(() => callback());
  return () => cancelAnimationFrame(frame);
}
