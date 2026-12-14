import type { RoutineSound, RoutineVibration } from "./api";
import { routineSoundEntry, routineVibeEntry } from "./hp-days";

let ctx: AudioContext | null = null;
let activeNodes: OscillatorNode[] = [];
/** Bumped by every play and stop: a preview still waiting for the audio
 * engine to wake up plays nothing once a newer call has come in. */
let generation = 0;

/** Stop any currently playing preview sound (and one still starting up). */
export function stopSoundPreview(): void {
  generation++;
  for (const osc of activeNodes) {
    try {
      osc.stop();
    } catch {
      /* already stopped */
    }
  }
  activeNodes = [];
}

/** Approximate length in milliseconds of [sound]'s preview (0 for silent). */
export function previewLength(sound: RoutineSound): number {
  const entry = routineSoundEntry(sound);
  if (entry.notes.length === 0) return 0;
  let t = 0;
  let total = 0;
  for (const [, dur] of entry.notes) {
    total = Math.max(total, t + dur + 0.05);
    t += dur * 0.85;
  }
  return Math.max(600, Math.round(total * 1000));
}

/**
 * In-app preview of a routine reminder sound (simple sine tones matching the
 * design's note table). Resolves with the duration in milliseconds, or 0 for
 * silent or when stopped meanwhile. The phone app plays the bundled audio
 * files.
 *
 * A browser starts an AudioContext "suspended" until a tap; notes scheduled
 * before `resume()` finishes are timed against a clock that isn't running, so
 * the first preview used to come out clipped or silent. It now waits.
 */
export async function previewSound(sound: RoutineSound): Promise<number> {
  stopSoundPreview();
  const mine = generation;
  const entry = routineSoundEntry(sound);
  if (entry.notes.length === 0) return 0;
  const length = previewLength(sound);
  try {
    const AudioCtx =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext: typeof AudioContext })
        .webkitAudioContext;
    ctx = ctx || new AudioCtx();
    if (ctx.state === "suspended") {
      await ctx.resume();
    }
    if (mine !== generation) return 0;
    let t = ctx.currentTime + 0.03;
    for (const [freq, dur] of entry.notes) {
      const o = ctx.createOscillator();
      const g = ctx.createGain();
      o.type = "sine";
      o.frequency.value = freq;
      g.gain.setValueAtTime(0.0001, t);
      g.gain.exponentialRampToValueAtTime(0.16, t + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
      o.connect(g);
      g.connect(ctx.destination);
      o.start(t);
      o.stop(t + dur + 0.05);
      activeNodes.push(o);
      t += dur * 0.85;
    }
  } catch {
    /* audio unavailable: still animate the equaliser briefly */
    return mine === generation ? 1400 : 0;
  }
  return length;
}

/** Buzz the pattern where the browser supports it (Android Chrome). "None"
 * buzzes nothing. */
export function previewVibe(vibe: RoutineVibration): void {
  try {
    const entry = routineVibeEntry(vibe);
    if (entry.pattern.length === 0) return;
    navigator.vibrate?.([...entry.pattern]);
  } catch {
    /* ignore */
  }
}
