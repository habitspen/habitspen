#!/usr/bin/env python3
"""Writes a sample backup in the Flutter app's format (04b §3.1, stage-b.md §7.2).

The same options always give the same file, so today's app (Settings > Data & sync) and the new one
(Load sample data) can show the same habits side by side.

    python tool/make_sample_backup.py --size small --today 2026-12-23
    adb push build/sample/sample-small.json /sdcard/Android/data/com.habitspen.app.next/files/sample-backup.json
"""

from __future__ import annotations

import argparse
import datetime
import json
import pathlib
import random
import uuid

NAMESPACE = uuid.UUID("6f1c1f3e-8a0e-4f39-9d5c-2b6f4b1a7c10")
WEEKDAYS = 0x1F
WEEKENDS = 0x60
EVERY_DAY = 0x7F

# name, kind, importance, weekdays, colour, icon, tile size, group, routines, reminder
SMALL_HABITS = [
    ("Morning run", "check", 3, EVERY_DAY, "orange", "run", "wide", "Health", ["Morning"], None),
    ("Read 20 pages", "percent", 2, EVERY_DAY, "blue", "book", "wide", None, ["Evening"], None),
    ("No phone in bed", "avoid", 1, EVERY_DAY, "magenta", "", "compact", None, ["Evening"], None),
    ("Water 💧", "percent", 2, EVERY_DAY, "aqua", "water", "compact", "Health", [], "10:00"),
    ("Deep work", "check", 3, WEEKDAYS, "violet", "", "compact", "Work", ["Morning"], None),
    ("Stretch for ten minutes before going to bed", "check", 1, EVERY_DAY, "green", "", "wide", "Health", ["Evening"], None),
    ("No sugar", "avoid", 2, EVERY_DAY, "red", "", "compact", "Health", [], None),
    ("Plan tomorrow", "check", 2, WEEKDAYS, "yellow", "", "compact", "Work", ["Any time"], None),
    ("Call family", "check", 2, WEEKENDS, "gray", "", "compact", None, [], "18:30"),
]

# name, colour, start, end, icon, ring days
SMALL_ROUTINES = [
    ("Morning", "yellow", "06:30", "08:00", "", EVERY_DAY),
    ("Evening", "violet", "21:00", None, "", EVERY_DAY),
    ("Any time", "gray", None, None, "", EVERY_DAY),
]

SMALL_GROUPS = ["Health", "Work"]

HEAVY_NAMES = [
    "Walk", "Read", "Water", "Meditate", "Journal", "Stretch", "Vitamins", "Floss", "Tidy desk",
    "Practice guitar",
]
HEAVY_ROUTINES = [
    "Wake up", "Breakfast", "Commute", "Focus block", "Lunch", "Afternoon", "Workout", "Dinner",
    "Wind down", "Bedtime", "Weekend reset", "Any time",
]
HEAVY_GROUPS = ["Health", "Work", "Home", "Learning"]
COLORS = ["blue", "orange", "aqua", "yellow", "magenta", "green", "violet", "red", "gray"]
KINDS = ["check", "check", "percent", "avoid"]


def ident(kind: str, name: str) -> str:
    return str(uuid.uuid5(NAMESPACE, f"{kind}:{name}"))


def heavy_habits() -> list[tuple]:
    habits = []
    for index in range(60):
        name = f"{HEAVY_NAMES[index % len(HEAVY_NAMES)]} {index // len(HEAVY_NAMES) + 1}"
        habits.append(
            (
                name,
                KINDS[index % len(KINDS)],
                index % 3 + 1,
                [EVERY_DAY, EVERY_DAY, WEEKDAYS, WEEKENDS][index % 4],
                COLORS[index % len(COLORS)],
                "",
                "wide" if index % 5 == 0 else "compact",
                HEAVY_GROUPS[index % 5] if index % 5 < len(HEAVY_GROUPS) else None,
                [HEAVY_ROUTINES[index % len(HEAVY_ROUTINES)]],
                "09:00" if index % 9 == 0 else None,
            )
        )
    return habits


def heavy_routines() -> list[tuple]:
    routines = []
    for index, name in enumerate(HEAVY_ROUTINES):
        start = None if name == "Any time" else f"{6 + index:02d}:{(index * 15) % 60:02d}"
        end = None if start is None or index % 2 else f"{7 + index:02d}:00"
        routines.append((name, COLORS[index % len(COLORS)], start, end, "", EVERY_DAY))
    return routines


def value_of(kind: str, roll: random.Random) -> int:
    if kind == "percent":
        return roll.choice([0, 30, 50, 70, 100, 100, 100])
    if kind == "avoid":
        return 100 if roll.random() < 0.85 else 0
    return 100 if roll.random() < 0.75 else 0


def build(size: str, today: datetime.date) -> dict:
    roll = random.Random(f"{size}:{today.isoformat()}")
    midnight = datetime.datetime.combine(today, datetime.time(), datetime.timezone.utc)
    stamp = int(midnight.timestamp() * 1000)
    small = size == "small"
    habits_in = SMALL_HABITS if small else heavy_habits()
    routines_in = SMALL_ROUTINES if small else heavy_routines()
    groups_in = SMALL_GROUPS if small else HEAVY_GROUPS
    days = 30 if small else 60
    archived = 1 if small else 10
    start = today - datetime.timedelta(days=days - 1)

    categories = [
        {
            "id": ident("routine", name),
            "name": name,
            "color": color,
            "position": position,
            "start_time": begin,
            "end_time": end,
            "icon": icon,
            "weekdays": ring,
            "sound": "chime",
            "vibration": "pulse",
            "updated_at": stamp,
            "deleted": False,
        }
        for position, (name, color, begin, end, icon, ring) in enumerate(routines_in)
    ]
    groups = [
        {"id": ident("group", name), "name": name, "position": position, "updated_at": stamp, "deleted": False}
        for position, name in enumerate(groups_in)
    ]

    habits = []
    entries = []
    for position, row in enumerate(habits_in):
        name, kind, weight, weekdays, color, icon, tile, group, routines, reminder = row
        habit_id = ident("habit", name)
        routine_ids = [ident("routine", routine) for routine in routines]
        # The last habits of the list are the archived ones.
        is_archived = position >= len(habits_in) - archived
        habits.append(
            {
                "id": habit_id,
                "category_id": routine_ids[0] if routine_ids else None,
                "category_ids": routine_ids,
                "group_id": ident("group", group) if group else None,
                "name": name,
                "description": "",
                "kind": kind,
                "weight": weight,
                "schedule": [{"start": start.isoformat(), "weekdays": weekdays}],
                "reminder_time": reminder,
                "color": color,
                "icon": icon,
                "tile_size": tile,
                "position": position,
                "start_date": start.isoformat(),
                "archived_on": (today - datetime.timedelta(days=3)).isoformat() if is_archived else None,
                "updated_at": stamp,
                "deleted": False,
            }
        )
        for offset in range(days - 1):
            day = start + datetime.timedelta(days=offset)
            due = weekdays & (1 << day.weekday())
            if not due or (is_archived and offset >= days - 4) or roll.random() < 0.08:
                continue
            entries.append(
                {
                    "habit_id": habit_id,
                    "day": day.isoformat(),
                    "value": value_of(kind, roll),
                    "note": "Felt good." if roll.random() < 0.03 else "",
                    "updated_at": stamp,
                    "deleted": False,
                }
            )

    entries.sort(key=lambda entry: (entry["day"], entry["habit_id"]))
    return {
        "format": "habits-pen-backup",
        "version": 2,
        "exported_at": f"{today.isoformat()}T00:00:00+00:00",
        "user": {
            "email": None,
            "display_name": "",
            "created_at": None,
            "email_confirmed": False,
            "new_sign_in_emails": False,
        },
        "categories": categories,
        "groups": groups,
        "habits": habits,
        "entries": entries,
        "day_notes": [],
        "journals": [],
        "journal_entries": [],
        "journal_prompts": [],
        "devices": [],
        "emailed_links": [],
        "activity": [],
        "mcp_connections": [],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--size", choices=["small", "heavy"], required=True)
    parser.add_argument("--today", type=datetime.date.fromisoformat, required=True, help="YYYY-MM-DD")
    parser.add_argument("--out", type=pathlib.Path, help="default: build/sample/sample-<size>.json")
    args = parser.parse_args()
    out = args.out or pathlib.Path(__file__).resolve().parent.parent / "build" / "sample" / f"sample-{args.size}.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    backup = build(args.size, args.today)
    out.write_bytes(json.dumps(backup, indent=2, ensure_ascii=False).encode("utf-8"))
    print(f"{out}: {len(backup['habits'])} habits, {len(backup['entries'])} logged days")


if __name__ == "__main__":
    main()
