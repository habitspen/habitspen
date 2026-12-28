"""Generates the four Habits Pen routine reminder WAV files from the design's
exact note table (SOUNDS in habits-pen-web-handoff/lib/habits-data.ts):

  - hp_sunrise.wav:   [(523, 0.28), (659, 0.28), (784, 0.28), (1047, 0.5)]
  - hp_chime.wav:     [(880, 0.35), (1319, 0.6)]
  - hp_soft_bell.wav: [(660, 1.2)]
  - hp_marimba.wav:   [(587, 0.14), (740, 0.14), (880, 0.14), (740, 0.14), (988, 0.3)]

Run from the repo root:
  backend/.venv/Scripts/python frontends/android/tool/generate_sounds.py
"""

from __future__ import annotations

import math
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 44100
OUT_DIR = Path(__file__).resolve().parent.parent / "core" / "reminders" / "src" / "main" / "res" / "raw"

SOUNDS: dict[str, dict] = {
    "hp_sunrise": {
        "notes": [(523.25, 0.28), (659.25, 0.28), (783.99, 0.28), (1046.50, 0.50)],
        "attack": 0.018,
        "harmonics": [(1.0, 1.0), (2.0, 0.18), (3.0, 0.05)],
    },
    "hp_chime": {
        "notes": [(880.0, 0.35), (1318.51, 0.60)],
        "attack": 0.012,
        "harmonics": [(1.0, 1.0), (2.0, 0.14), (3.0, 0.04)],
    },
    "hp_soft_bell": {
        "notes": [(659.25, 1.20)],
        "attack": 0.020,
        "harmonics": [(1.0, 1.0), (2.0, 0.20), (3.0, 0.06)],
    },
    "hp_marimba": {
        "notes": [(587.33, 0.14), (739.99, 0.14), (880.0, 0.14), (739.99, 0.14), (987.77, 0.30)],
        "attack": 0.006,
        "harmonics": [(1.0, 1.0), (4.0, 0.15)],
    },
}


def synthesize(notes: list[tuple[float, float]], attack: float, harmonics: list[tuple[float, float]]) -> list[int]:
    # Notes overlap at 0.85 * dur, matching the web's lib/sound.ts.
    starts: list[float] = []
    t = 0.02
    total_dur = 0.0
    for _freq, dur in notes:
        starts.append(t)
        total_dur = max(total_dur, t + dur + 0.08)
        t += dur * 0.85

    n_samples = int(math.ceil(total_dur * SAMPLE_RATE))
    buf = [0.0] * n_samples

    for (freq, dur), start_s in zip(notes, starts):
        i0 = int(start_s * SAMPLE_RATE)
        length = int((dur + 0.05) * SAMPLE_RATE)
        for k in range(length):
            idx = i0 + k
            if idx >= n_samples:
                break
            local_t = k / SAMPLE_RATE
            if local_t < attack:
                env = local_t / attack
            else:
                # Smooth exponential decay down to ~0.002 over the note length.
                decay_t = (local_t - attack) / max(dur - attack, 0.01)
                env = math.exp(-5.2 * decay_t)
            # Final 15 ms cosine fade-out prevents clicks.
            tail = (dur + 0.05) - local_t
            if tail < 0.015:
                env *= max(0.0, tail / 0.015)

            sample = 0.0
            for mult, amp in harmonics:
                # Higher harmonics decay faster for a natural acoustic bell/marimba feel.
                h_env = env if mult == 1.0 else env * math.exp(-3.0 * (mult - 1.0) * local_t)
                sample += amp * h_env * math.sin(2.0 * math.pi * freq * mult * local_t)
            buf[idx] += sample

    peak = max((abs(x) for x in buf), default=1.0)
    scale = 0.82 / max(peak, 1e-6)
    return [max(-32767, min(32767, int(round(x * scale * 32767)))) for x in buf]


def write_wav(path: Path, samples: list[int]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(struct.pack(f"<{len(samples)}h", *samples))


def main() -> None:
    for name, spec in SOUNDS.items():
        samples = synthesize(spec["notes"], spec["attack"], spec["harmonics"])
        target = OUT_DIR / f"{name}.wav"
        write_wav(target, samples)
        print(f"Wrote {target} ({len(samples) / SAMPLE_RATE:.2f}s, {target.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
