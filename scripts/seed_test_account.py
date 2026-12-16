"""Fill an existing, verified Habits Pen test account with realistic sample data.

Uses the app's normal ``POST /api/sync`` endpoint (Python standard library only,
no extra packages required). Intended for local and staging/live manual test
accounts without touching the database directly.

Presets (one set of features for every account; no paid tiers):
    fresh    Verify sign-in and confirm the account is empty (writes nothing).
    starter  14 days: 2 routines, 6 active habits, ~10 journal entries.
    year     365 days: 6 routines, 24 active + 2 archived habits, 4 journals,
             ~250 journal entries (mirrors mobile integration_test/sample_data).
    heavy    540 days: 12 routines, 40 active + 10 archived habits, 8 journals,
             ~420 journal entries (incl. two >10,000-char entries to exercise
             the 50,000-char limit and multi-year Stats heatmaps).
    sync     14 days: 2 routines, 5 active habits, 2 journals, 5 journal entries
             (small, clean baseline for phone + web sync and guest-merge tests).

Safety guards:
    - Defaults to ``http://127.0.0.1:8000``. Non-local hosts require both
      ``https://`` and ``--allow-remote``.
    - Refuses to write into an account that already has habits, routines,
      extra journals, or journal entries unless ``--force`` is passed.
    - Reads the password interactively (or from ``--password-env VAR``); never
      hardcodes addresses, passwords, or tokens, and never prints them.
    - Always calls ``POST /api/auth/logout`` on exit so no session is left open.
    - Stops immediately on any row rejected by the server.

Examples:
    backend/.venv/Scripts/python scripts/seed_test_account.py --dry-run --preset year
    backend/.venv/Scripts/python scripts/seed_test_account.py \\
        --email test@example.com --preset year
    backend/.venv/Scripts/python scripts/seed_test_account.py \\
        --url https://web.habitspen.com --allow-remote \\
        --email test@example.com --preset year --name "Test · Year"
"""

from __future__ import annotations

import argparse
import getpass
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from dataclasses import dataclass
from datetime import UTC, date, datetime, timedelta
from typing import Any

# Deterministic namespace for sample row UUIDs (combined with preset + seed).
NAMESPACE = uuid.UUID("7f3b5f8e-3c6a-4c93-9b8a-9c5d1e2b7a40")

# Stay below server's MAX_UPLOAD_ROWS (500) and nginx's 1 MB body cap.
MAX_CHUNK_ROWS = 400
MAX_CHUNK_BYTES = 512 * 1024

LOCAL_HOSTS = frozenset({"127.0.0.1", "localhost", "::1"})

TABLE_ORDER = (
    "categories",
    "habits",
    "journals",
    "journal_prompts",
    "entries",
    "day_notes",
    "journal_entries",
)

# Valid values mirrored from backend/app/models.py.
COLORS = ("orange", "blue", "aqua", "green", "violet", "magenta", "yellow", "red", "gray")
MOODS = ("great", "good", "okay", "low", "rough")
HABIT_ICONS = (
    "run",
    "water",
    "calm",
    "book",
    "shield",
    "phone",
    "moon",
    "pencil",
    "heart",
    "sun",
    "coffee",
    "music",
    "leaf",
    "bed",
    "dumbbell",
    "utensils",
    "prayer",
    "laptop",
    "wallet",
    "pill",
    "broom",
    "walk",
    "graduation",
    "flame",
)
ROUTINE_ICONS = ("sunrise", "sun", "moon", "clock")
ROUTINE_SOUNDS = ("sunrise", "chime", "soft_bell", "marimba", "silent")
ROUTINE_VIBRATIONS = ("pulse", "heartbeat", "long_wave", "rapid", "none")

ROUTINE_SPECS: tuple[tuple[str, str, str | None, str | None, str, str, str], ...] = (
    ("Morning", "orange", "06:30", "08:00", "sunrise", "sunrise", "pulse"),
    ("Work start", "blue", "09:00", "10:00", "sun", "chime", "pulse"),
    ("Midday reset", "aqua", "13:00", "14:00", "sun", "soft_bell", "heartbeat"),
    ("Workout", "green", "17:30", "18:30", "sun", "marimba", "rapid"),
    ("Evening", "violet", "20:00", "21:00", "moon", "soft_bell", "long_wave"),
    ("Wind down", "magenta", "22:00", "23:00", "moon", "silent", "none"),
    ("Early prep", "yellow", "06:00", "06:30", "sunrise", "silent", "none"),
    ("Deep focus", "blue", "10:30", "12:30", "clock", "chime", "pulse"),
    ("Afternoon check", "aqua", "15:30", "16:00", "sun", "silent", "none"),
    ("Study block", "violet", "19:00", "20:00", "clock", "soft_bell", "heartbeat"),
    ("Home tidy", "green", "21:00", "21:30", "moon", "silent", "none"),
    ("Anytime", "gray", None, None, "clock", "silent", "none"),
)

# (name, kind, color, icon, tile_size)
HABIT_SPECS: tuple[tuple[str, str, str, str, str], ...] = (
    ("Morning run", "check", "orange", "run", "wide"),
    ("Drink water", "percent", "aqua", "water", "compact"),
    ("Meditate", "check", "violet", "calm", "compact"),
    ("Read 20 pages", "percent", "blue", "book", "compact"),
    ("No sugar", "avoid", "green", "shield", "compact"),
    ("No phone after 11", "avoid", "magenta", "phone", "wide"),
    ("Journal", "check", "yellow", "pencil", "compact"),
    ("Stretch", "check", "green", "calm", "compact"),
    ("Vitamins", "check", "orange", "pill", "compact"),
    ("Deep work 2h", "percent", "blue", "laptop", "wide"),
    ("Inbox zero", "check", "gray", "pencil", "compact"),
    ("Walk 8k steps", "percent", "green", "walk", "compact"),
    ("No snacking", "avoid", "red", "shield", "compact"),
    ("Gym", "check", "red", "dumbbell", "wide"),
    ("Cook dinner", "check", "yellow", "utensils", "compact"),
    ("Language lesson", "check", "violet", "graduation", "compact"),
    ("Practise guitar", "percent", "magenta", "music", "compact"),
    ("Tidy 10 minutes", "check", "aqua", "broom", "compact"),
    ("Plan tomorrow", "check", "blue", "pencil", "compact"),
    ("No screens in bed", "avoid", "violet", "moon", "compact"),
    ("Floss", "check", "aqua", "heart", "compact"),
    ("Call family", "check", "orange", "phone", "compact"),
    ("Gratitude", "check", "yellow", "sun", "compact"),
    ("Sleep by 11", "check", "violet", "bed", "wide"),
)

EXTRA_JOURNALS: tuple[tuple[str, str], ...] = (
    ("Work", "blue"),
    ("Fitness", "green"),
    ("Reading", "violet"),
    ("Notes", "aqua"),
    ("Ideas", "yellow"),
    ("Family", "magenta"),
    ("Travel", "red"),
)

CUSTOM_PROMPTS: tuple[str, ...] = (
    "What gave me the most energy today?",
    "Which small habit kept the day on track?",
    "What would make tomorrow 10% calmer?",
    "One thing I learned or noticed this week.",
    "What distracted me most, and how can I simplify it?",
    "Who am I grateful for today?",
    "Which routine felt effortless lately?",
    "What is one thing I can drop this month?",
)

JOURNAL_TITLES: tuple[str, ...] = (
    "",
    "River run",
    "Reset",
    "",
    "Small wins",
    "",
    "Notes",
    "Quiet evening",
)

JOURNAL_BODIES: tuple[str, ...] = (
    "**Good run** by the river. Legs felt fresh.\n- 5 km easy\n- Stretched after #fitness",
    "Slow start, but the *morning routine* carried me. #morning",
    "Long day at work. Deep work block went well; inbox can wait. #work",
    "Cooked something new tonight. Felt calm and tidy. #home",
    "Slept badly. Kept it simple and did the essentials only. #sleep",
    "Called family. Short walk in the evening, then reading. #family #reading",
    "1. Plan tomorrow\n2. Lay out gym clothes\n3. Phone away by 11 #evening",
    "Guitar practice is getting easier. Chords switch faster now. #music",
)

DAY_NOTES: tuple[str, ...] = (
    "Busy day, kept the streak going.",
    "Travelled in the afternoon; shifted workout to the evening.",
    "Quiet weekend reset — caught up on reading and rest.",
    "Tough morning, glad I kept the core habits alive.",
)

TAG_RE = re.compile(r"(?<!\w)#([a-z0-9][a-z0-9_-]{0,29})\b")


@dataclass(frozen=True)
class Preset:
    name: str
    days: int
    routines: int
    active_habits: int
    archived_habits: int
    extra_journals: int
    journal_entries: int
    long_entries: int
    day_notes: int
    prompts: int
    open_today: tuple[str, ...]
    seed: int
    summary: str


PRESETS: dict[str, Preset] = {
    "fresh": Preset(
        name="fresh",
        days=0,
        routines=0,
        active_habits=0,
        archived_habits=0,
        extra_journals=0,
        journal_entries=0,
        long_entries=0,
        day_notes=0,
        prompts=0,
        open_today=(),
        seed=1,
        summary="Empty account for first-run checks (writes nothing)",
    ),
    "starter": Preset(
        name="starter",
        days=14,
        routines=2,
        active_habits=6,
        archived_habits=0,
        extra_journals=0,
        journal_entries=10,
        long_entries=0,
        day_notes=2,
        prompts=1,
        open_today=("Meditate",),
        seed=3,
        summary="Two weeks of history, 6 habits, 2 routines, ~10 journal entries",
    ),
    "year": Preset(
        name="year",
        days=365,
        routines=6,
        active_habits=24,
        archived_habits=2,
        extra_journals=3,
        journal_entries=250,
        long_entries=0,
        day_notes=6,
        prompts=4,
        open_today=("Stretch", "Floss"),
        seed=7,
        summary="Full year of history, 24 active + 2 archived habits, 6 routines, 4 journals, ~250 journal entries",
    ),
    "heavy": Preset(
        name="heavy",
        days=540,
        routines=12,
        active_habits=40,
        archived_habits=10,
        extra_journals=7,
        journal_entries=420,
        long_entries=2,
        day_notes=12,
        prompts=8,
        open_today=("Stretch", "Floss"),
        seed=19,
        summary="18 months across 2 years, 40 active + 10 archived habits, 12 routines, 8 journals, ~420 entries incl. 2 long entries",
    ),
    "sync": Preset(
        name="sync",
        days=14,
        routines=2,
        active_habits=5,
        archived_habits=0,
        extra_journals=1,
        journal_entries=5,
        long_entries=0,
        day_notes=1,
        prompts=1,
        open_today=("Meditate",),
        seed=11,
        summary="Small clean account for phone + web sync and guest-merge testing",
    ),
}


def make_id(key: str) -> str:
    return str(uuid.uuid5(NAMESPACE, key))


def extract_tags(body: str) -> list[str]:
    seen: list[str] = []
    for match in TAG_RE.finditer(body.lower()):
        tag = match.group(1)
        if tag not in seen:
            seen.append(tag)
        if len(seen) >= 10:
            break
    return seen


def long_journal_body(index: int, target_chars: int) -> str:
    paragraph = (
        f"Section {index}: Monthly reflection on habits, routines, energy, and focus. "
        "Keeping daily steps modest made it easier to show up on busy weekdays, while "
        "reviewing the weekly trend helped spot which evening routines slipped first. "
        "Small adjustments — setting a realistic start time, dimming screens earlier, "
        "and writing a quick two-line note — added up over the month.\n\n"
    )
    repeats = max(1, (target_chars // len(paragraph)) + 1)
    header = f"# Long reflection {index}\n\n"
    footer = "\n#longform #reflection"
    body = (header + (paragraph * repeats))[: target_chars - len(footer)].rstrip() + footer
    return body


def is_due(day: date, weekdays_mask: int) -> bool:
    # Mon=0 -> bit 1 ... Sun=6 -> bit 64 (matches backend/app/services/scoring.py).
    return bool(weekdays_mask & (1 << day.weekday()))


def build_dataset(
    preset: Preset,
    today: date,
    now_ms: int,
    main_journal_id: str | None,
    account_key: str = "dry-run@example.com",
    seed_override: int | None = None,
) -> dict[str, list[dict[str, Any]]]:
    data: dict[str, list[dict[str, Any]]] = {table: [] for table in TABLE_ORDER}
    if preset.days == 0 and preset.active_habits == 0 and preset.routines == 0:
        return data

    seed = preset.seed if seed_override is None else seed_override
    rng = random.Random(seed)
    prefix = f"{account_key.strip().lower()}:{preset.name}:{seed}"
    first = today - timedelta(days=preset.days)
    first_str = first.isoformat()

    # 1. Routines (categories)
    routine_ids: list[str] = []
    for i in range(preset.routines):
        name, color, start_t, end_t, icon, sound, vibe = ROUTINE_SPECS[i % len(ROUTINE_SPECS)]
        if i >= len(ROUTINE_SPECS):
            name = f"{name} {i + 1}"
        rid = make_id(f"{prefix}:routine:{i}")
        routine_ids.append(rid)
        data["categories"].append(
            {
                "id": rid,
                "name": name,
                "color": color,
                "position": i,
                "start_time": start_t,
                "end_time": end_t,
                "icon": icon,
                "weekdays": 127,
                "sound": sound,
                "vibration": vibe,
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    # 2. Habits (active + archived)
    habit_rows: list[tuple[str, str, str, int, date | None]] = []
    total_habits = preset.active_habits + preset.archived_habits
    for i in range(total_habits):
        archived = i >= preset.active_habits
        if i < len(HABIT_SPECS):
            name, kind, color, icon, tile_size = HABIT_SPECS[i]
        elif not archived:
            kind = ("check", "percent", "avoid")[i % 3]
            color = COLORS[i % len(COLORS)]
            icon = HABIT_ICONS[i % len(HABIT_ICONS)]
            tile_size = "wide" if i % 6 == 0 else "compact"
            name = f"Focus habit {i - len(HABIT_SPECS) + 1}"
        else:
            idx = i - preset.active_habits + 1
            kind = ("check", "percent", "avoid")[idx % 3]
            color = COLORS[(idx + 2) % len(COLORS)]
            icon = HABIT_ICONS[(idx + 5) % len(HABIT_ICONS)]
            tile_size = "compact"
            name = f"Past goal {idx}"

        if archived:
            archive_offset = min(max(10, preset.days // 4 + (i % 60)), max(1, preset.days - 5))
            archived_date: date | None = today - timedelta(days=archive_offset)
        else:
            archived_date = None

        # A few habits run Mon-Fri or weekends only to exercise schedule masks.
        if i % 9 == 3:
            mask = 0x1F  # Mon-Fri
        elif i % 17 == 14:
            mask = 0x60  # Sat-Sun
        else:
            mask = 127

        cat_ids: list[str] = []
        if routine_ids:
            primary = routine_ids[i % len(routine_ids)]
            cat_ids.append(primary)
            # Assign a handful of active habits to a second routine.
            if not archived and len(routine_ids) >= 3 and i in (1, 7, 15, 29):
                secondary = routine_ids[(i + 2) % len(routine_ids)]
                if secondary != primary:
                    cat_ids.append(secondary)

        hid = make_id(f"{prefix}:habit:{i}")
        habit_rows.append((hid, name, kind, mask, archived_date))
        data["habits"].append(
            {
                "id": hid,
                "name": name,
                "description": "" if i % 2 == 0 else "A small step every day.",
                "kind": kind,
                "weight": 1 + (i % 3),
                "schedule": [{"start": first_str, "weekdays": mask}],
                "reminder_time": None,
                "color": color,
                "icon": icon,
                "tile_size": tile_size,
                "category_id": cat_ids[0] if cat_ids else None,
                "category_ids": cat_ids,
                "position": i,
                "start_date": first_str,
                "archived_on": archived_date.isoformat() if archived_date else None,
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    # 3. Journals (reuse existing main journal when present)
    journal_ids: list[str] = []
    if main_journal_id:
        journal_ids.append(main_journal_id)
    else:
        jid = make_id(f"{prefix}:journal:main")
        journal_ids.append(jid)
        data["journals"].append(
            {
                "id": jid,
                "name": "Journal",
                "color": "orange",
                "is_main": True,
                "position": 0,
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    for i in range(preset.extra_journals):
        name, color = EXTRA_JOURNALS[i % len(EXTRA_JOURNALS)]
        if i >= len(EXTRA_JOURNALS):
            name = f"{name} {i + 1}"
        jid = make_id(f"{prefix}:journal:{i + 1}")
        journal_ids.append(jid)
        data["journals"].append(
            {
                "id": jid,
                "name": name,
                "color": color,
                "is_main": False,
                "position": i + 1,
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    # 4. Custom journal prompts
    for i in range(preset.prompts):
        pid = make_id(f"{prefix}:prompt:{i}")
        data["journal_prompts"].append(
            {
                "id": pid,
                "text": CUSTOM_PROMPTS[i % len(CUSTOM_PROMPTS)],
                "position": i,
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    # 5. Entries (past days + today)
    open_today = set(preset.open_today)
    for ago in range(preset.days, 0, -1):
        day = today - timedelta(days=ago)
        day_str = day.isoformat()
        steadiness = 0.55 + 0.40 * (1.0 - ago / max(1, preset.days))
        for idx, (hid, _name, kind, mask, archived_date) in enumerate(habit_rows):
            if archived_date is not None and day >= archived_date:
                continue
            if not is_due(day, mask):
                continue
            if rng.random() > steadiness:
                if kind == "avoid" and rng.random() < 0.5:
                    data["entries"].append(
                        {
                            "habit_id": hid,
                            "day": day_str,
                            "value": 0,
                            "note": "Slipped slightly — back on track tomorrow." if ago <= 5 and idx < 6 else "",
                            "updated_at": now_ms,
                            "deleted": False,
                        }
                    )
                continue
            value = rng.choice((40, 60, 80, 100, 100)) if kind == "percent" else 100
            note = "Felt solid today." if ago in (1, 3) and idx < 3 else ""
            data["entries"].append(
                {
                    "habit_id": hid,
                    "day": day_str,
                    "value": value,
                    "note": note,
                    "updated_at": now_ms,
                    "deleted": False,
                }
            )

    today_str = today.isoformat()
    for hid, name, _kind, mask, archived_date in habit_rows:
        if archived_date is not None or name in open_today or not is_due(today, mask):
            continue
        data["entries"].append(
            {
                "habit_id": hid,
                "day": today_str,
                "value": 100,
                "note": "",
                "updated_at": now_ms,
                "deleted": False,
            }
        )

    # 6. Day notes
    if preset.day_notes > 0 and preset.days > 0:
        step = max(1, preset.days // preset.day_notes)
        seen_note_days: set[str] = set()
        for i in range(preset.day_notes):
            ago = min(preset.days, 1 + i * step)
            note_day = (today - timedelta(days=ago)).isoformat()
            if note_day in seen_note_days:
                continue
            seen_note_days.add(note_day)
            data["day_notes"].append(
                {
                    "day": note_day,
                    "note": DAY_NOTES[i % len(DAY_NOTES)],
                    "updated_at": now_ms,
                    "deleted": False,
                }
            )

    # 7. Journal entries
    active_ids = [hid for hid, *_rest, arch in habit_rows if arch is None]
    created = 0
    for ago in range(0, max(1, preset.days + 1)):
        if created >= preset.journal_entries:
            break
        if ago > 0 and preset.days > 30 and rng.random() < 0.25:
            continue
        day = today - timedelta(days=ago)
        day_str = day.isoformat()
        count = 2 if (created + 1 < preset.journal_entries and rng.random() < 0.18) else 1
        for k in range(count):
            if created >= preset.journal_entries:
                break
            entry_dt = datetime(
                day.year,
                day.month,
                day.day,
                7 + rng.randrange(14),
                rng.randrange(60),
                tzinfo=UTC,
            )
            entry_at_ms = min(now_ms, int(entry_dt.timestamp() * 1000))
            if created < preset.long_entries:
                target = 14_000 + created * 4_000
                title = f"Long reflection {created + 1}"
                body = long_journal_body(created + 1, target)
            else:
                title = rng.choice(JOURNAL_TITLES)
                body = rng.choice(JOURNAL_BODIES)
            mood = rng.choice(MOODS) if rng.random() < 0.85 else None
            # Link either a habit or a routine (never both).
            habit_id: str | None = None
            category_id: str | None = None
            link_roll = rng.random()
            if link_roll < 0.28 and active_ids:
                habit_id = rng.choice(active_ids)
            elif link_roll < 0.40 and routine_ids:
                category_id = rng.choice(routine_ids)
            jid = journal_ids[0] if rng.random() < 0.55 else rng.choice(journal_ids)
            data["journal_entries"].append(
                {
                    "id": make_id(f"{prefix}:je:{ago}:{k}:{created}"),
                    "journal_id": jid,
                    "day": day_str,
                    "entry_at": entry_at_ms,
                    "title": title,
                    "body": body,
                    "mood": mood,
                    "tags": extract_tags(body),
                    "habit_id": habit_id,
                    "category_id": category_id,
                    "prompt_text": "",
                    "updated_at": now_ms,
                    "deleted": False,
                }
            )
            created += 1

    return data


def split_chunks(data: dict[str, list[dict[str, Any]]]) -> list[dict[str, list[dict[str, Any]]]]:
    """Split rows into /api/sync upload chunks respecting table order and size caps."""
    chunks: list[dict[str, list[dict[str, Any]]]] = []
    current: dict[str, list[dict[str, Any]]] = {}
    row_count = 0
    byte_count = 128

    def flush() -> None:
        nonlocal current, row_count, byte_count
        if current:
            chunks.append(current)
            current = {}
            row_count = 0
            byte_count = 128

    for table in TABLE_ORDER:
        for row in data[table]:
            row_bytes = len(json.dumps(row, ensure_ascii=False).encode("utf-8")) + 2
            if row_count > 0 and (row_count >= MAX_CHUNK_ROWS or byte_count + row_bytes > MAX_CHUNK_BYTES):
                flush()
            current.setdefault(table, []).append(row)
            row_count += 1
            byte_count += row_bytes
    flush()
    return chunks


class ApiClient:
    def __init__(self, base_url: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.token: str | None = None

    def request(self, method: str, path: str, body: dict[str, Any] | None = None) -> tuple[int, Any]:
        headers = {"Accept": "application/json"}
        payload: bytes | None = None
        if body is not None:
            payload = json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"

        url = f"{self.base_url}{path}"
        for attempt in range(4):
            req = urllib.request.Request(url, data=payload, headers=headers, method=method)
            try:
                with urllib.request.urlopen(req, timeout=60) as resp:
                    raw = resp.read()
                    return resp.status, json.loads(raw.decode("utf-8")) if raw else None
            except urllib.error.HTTPError as exc:
                raw = exc.read().decode("utf-8", errors="replace")
                if exc.code in (429, 503) and attempt < 3:
                    retry_after = exc.headers.get("Retry-After") if exc.headers else None
                    wait = max(1.0, float(retry_after)) if retry_after and retry_after.isdigit() else 2.0 * (attempt + 1)
                    print(f"Server returned {exc.code}; waiting {wait:.0f}s before retry...", file=sys.stderr)
                    time.sleep(wait)
                    continue
                try:
                    detail = json.loads(raw)
                except json.JSONDecodeError:
                    detail = raw
                raise RuntimeError(f"{method} {path} failed with HTTP {exc.code}: {detail}") from None
            except urllib.error.URLError as exc:
                raise RuntimeError(f"Could not reach {self.base_url}: {exc.reason}") from None
        raise RuntimeError(f"{method} {path} failed after retries")


def pull_state(client: ApiClient) -> tuple[int, str | None, dict[str, int]]:
    cursor = 0
    main_journal_id: str | None = None
    live_counts: dict[str, int] = {table: 0 for table in TABLE_ORDER}
    while True:
        _, reply = client.request("POST", "/api/sync", {"cursor": cursor, "changes": {}})
        changes = reply.get("changes", {})
        for table in TABLE_ORDER:
            for row in changes.get(table, []):
                if row.get("deleted"):
                    continue
                if table == "journals" and row.get("is_main"):
                    main_journal_id = row["id"]
                    continue
                live_counts[table] += 1
        cursor = int(reply.get("cursor", cursor))
        if not reply.get("more"):
            break
    if main_journal_id is None:
        _, journals = client.request("GET", "/api/journals")
        for j in journals or []:
            if j.get("is_main"):
                main_journal_id = j["id"]
                break
    return cursor, main_journal_id, live_counts


def is_local_url(raw_url: str) -> bool:
    parsed = urllib.parse.urlparse(raw_url)
    return (parsed.hostname or "").lower() in LOCAL_HOSTS


def format_counts(data: dict[str, list[dict[str, Any]]]) -> str:
    parts = [f"{table}={len(data[table])}" for table in TABLE_ORDER]
    return ", ".join(parts)


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Seed an existing, verified Habits Pen test account via POST /api/sync.",
    )
    parser.add_argument("--url", default="http://127.0.0.1:8000", help="Server base URL (default: http://127.0.0.1:8000)")
    parser.add_argument("--email", help="Verified account email address (required unless --dry-run)")
    parser.add_argument("--password-env", help="Read account password from this environment variable instead of prompting")
    parser.add_argument("--preset", choices=sorted(PRESETS), default="year", help="Sample dataset preset (default: year)")
    parser.add_argument("--name", help="Optional display name to set via PATCH /api/auth/me")
    parser.add_argument("--seed", type=int, help="Override the random seed for reproducible data")
    parser.add_argument("--today", help="Anchor date YYYY-MM-DD (UTC; default: today UTC)")
    parser.add_argument("--delay", type=float, help="Seconds to pause between sync chunks (default: 0.1 remote, 0 local)")
    parser.add_argument("--allow-remote", action="store_true", help="Required when targeting a non-local HTTPS server")
    parser.add_argument("--force", action="store_true", help="Upload even if the account already holds data")
    parser.add_argument("--dry-run", action="store_true", help="Build the dataset and print row counts without calling the server")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    preset = PRESETS[args.preset]

    utc_today = datetime.now(UTC).date()
    if args.today:
        try:
            today = date.fromisoformat(args.today)
        except ValueError:
            sys.exit(f"Invalid --today date {args.today!r}; expected YYYY-MM-DD.")
        if today > utc_today:
            sys.exit(f"--today ({today}) cannot be after today's UTC date ({utc_today}).")
    else:
        today = utc_today

    now_ms = int(time.time() * 1000)

    if args.dry_run:
        sample = build_dataset(
            preset,
            today,
            now_ms,
            main_journal_id="00000000-0000-4000-8000-000000000000",
            account_key=args.email or "dry-run@example.com",
            seed_override=args.seed,
        )
        chunks = split_chunks(sample)
        print(f"Preset: {preset.name} — {preset.summary}")
        print(f"Anchor date (UTC): {today.isoformat()}")
        print(f"Rows: {format_counts(sample)} ({len(chunks)} sync chunk(s))")
        return 0

    if not args.email:
        sys.exit("--email is required unless --dry-run is set.")

    parsed = urllib.parse.urlparse(args.url)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        sys.exit(f"Invalid --url: {args.url!r}")
    local = is_local_url(args.url)
    if not local:
        if parsed.scheme != "https":
            sys.exit("Refusing plain http:// for a remote server; use https://.")
        if not args.allow_remote:
            sys.exit("Refusing to contact a remote server without --allow-remote.")

    if args.password_env:
        password = os.environ.get(args.password_env, "")
        if not password:
            sys.exit(f"Environment variable {args.password_env} is empty or unset.")
    else:
        password = getpass.getpass(f"Password for {args.email}: ")
        if not password:
            sys.exit("Password cannot be empty.")

    delay = args.delay if args.delay is not None else (0.0 if local else 0.1)
    client = ApiClient(args.url)

    try:
        _, login_reply = client.request(
            "POST",
            "/api/auth/login",
            {
                "email": args.email,
                "password": password,
                "device_name": "Test account seeder",
                "platform": "other",
                "device_id": "seed-test-account",
            },
        )
        client.token = login_reply["token"]

        if args.name is not None:
            client.request("PATCH", "/api/auth/me", {"display_name": args.name})

        cursor, main_journal_id, existing = pull_state(client)
        non_empty = {k: v for k, v in existing.items() if v > 0}
        if non_empty and not args.force:
            summary = ", ".join(f"{k}={v}" for k, v in non_empty.items())
            sys.exit(f"Refusing to seed non-empty account ({summary}). Re-run with --force to add anyway.")

        dataset = build_dataset(
            preset,
            today,
            now_ms,
            main_journal_id=main_journal_id,
            account_key=args.email,
            seed_override=args.seed,
        )
        chunks = split_chunks(dataset)
        if not chunks:
            print(f"Verified login for {args.email} ({preset.name}): account is ready, 0 rows written.")
            return 0

        for idx, chunk in enumerate(chunks, start=1):
            _, reply = client.request("POST", "/api/sync", {"cursor": cursor, "changes": chunk})
            rejected = reply.get("rejected") or []
            if rejected:
                first_rej = rejected[0]
                sys.exit(
                    f"Chunk {idx}/{len(chunks)} had {len(rejected)} rejected row(s): "
                    f"{first_rej.get('table')} ({first_rej.get('reason')}): {first_rej.get('message')}"
                )
            cursor = int(reply.get("cursor", cursor))
            if len(chunks) > 1 and (idx == 1 or idx % 5 == 0 or idx == len(chunks)):
                print(f"  uploaded chunk {idx}/{len(chunks)}", flush=True)
            if delay > 0 and idx < len(chunks):
                time.sleep(delay)

        print(f"Seeded {args.email} with preset '{preset.name}' in {len(chunks)} chunk(s): {format_counts(dataset)}")
        return 0
    finally:
        if client.token:
            try:
                client.request("POST", "/api/auth/logout")
            except RuntimeError as exc:
                print(f"Warning: could not log out cleanly: {exc}", file=sys.stderr)


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as err:
        print(f"Error: {err}", file=sys.stderr)
        raise SystemExit(1) from None
