import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * A stand-in for the browser's Web Audio: starts "suspended" (as browsers do
 * until a tap) and wakes up only when the test says so.
 */
function installAudio() {
  const oscillators: { stopped: number; started: number }[] = [];
  let wake: () => void = () => {};
  class FakeAudioContext {
    state: "suspended" | "running" = "suspended";
    currentTime = 0;
    destination = {};
    resume = vi.fn(
      () =>
        new Promise<void>((resolve) => {
          wake = () => {
            this.state = "running";
            resolve();
          };
        }),
    );
    createOscillator() {
      const o = {
        type: "",
        frequency: { value: 0 },
        started: 0,
        stopped: 0,
        connect() {},
        start() {
          o.started++;
        },
        // stop(when) schedules the note's end; stop() cuts it off now.
        stop(when?: number) {
          if (when === undefined) o.stopped++;
        },
      };
      oscillators.push(o);
      return o;
    }
    createGain() {
      return {
        gain: {
          setValueAtTime() {},
          exponentialRampToValueAtTime() {},
        },
        connect() {},
      };
    }
  }
  vi.stubGlobal("window", { AudioContext: FakeAudioContext });
  return { oscillators, wake: () => wake() };
}

describe("routine sound preview (Prompt 08)", () => {
  beforeEach(() => {
    vi.resetModules();
  });
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("waits for a suspended audio engine to resume before scheduling any note", async () => {
    const audio = installAudio();
    const { previewSound, previewLength } = await import("./sound");
    const result = previewSound("chime");
    await Promise.resolve();
    // Nothing scheduled against a clock that isn't running yet.
    expect(audio.oscillators).toHaveLength(0);
    audio.wake();
    expect(await result).toBe(previewLength("chime"));
    expect(audio.oscillators).toHaveLength(2); // Chime: two notes
    expect(audio.oscillators.every((o) => o.started === 1)).toBe(true);
  });

  it("plays nothing when stopped while the engine is still waking up", async () => {
    const audio = installAudio();
    const { previewSound, stopSoundPreview } = await import("./sound");
    const result = previewSound("sunrise");
    stopSoundPreview(); // e.g. the phone sheet closed
    audio.wake();
    expect(await result).toBe(0);
    expect(audio.oscillators).toHaveLength(0);
  });

  it("stops the notes already playing", async () => {
    const audio = installAudio();
    const { previewSound, stopSoundPreview } = await import("./sound");
    const result = previewSound("marimba");
    audio.wake();
    await result;
    expect(audio.oscillators).toHaveLength(5);
    expect(audio.oscillators.every((o) => o.stopped === 0)).toBe(true);
    stopSoundPreview();
    expect(audio.oscillators.every((o) => o.stopped >= 1)).toBe(true);
  });
});
