#!/usr/bin/env python3
"""Writes a sample backup in the Flutter app's format (04b §3.1, stage-b.md §7.2).

The same options always give the same file, so today's app (Settings > Data & sync) and the new one
(the same page) can show the same habits side by side. Sizes: `small` (a month), `heavy` (60
habits), `year` (a year of use with three journals), `journal` (5,000 journal entries) and
`reminders` (65 habits that ring every day: five more alarms than the app may set).

    python tool/make_sample_backup.py --size small --today 2026-12-23
    adb push build/sample/sample-small.json /sdcard/Download/

then restore it in each app. A restore replaces everything, so save a backup first where it matters.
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
YEAR_HABITS = SMALL_HABITS[:7] + [
    ("Meditate", "percent", 2, EVERY_DAY, "purple", "", "compact", "Mind", ["Morning"], "07:00"),
    ("Practise guitar", "check", 1, WEEKENDS, "amber", "", "wide", "Mind", ["Weekend"], None),
    ("No snooze", "avoid", 3, WEEKDAYS, "teal", "", "compact", "Health", ["Morning"], None),
    ("Vitamins", "check", 1, EVERY_DAY, "lime", "", "compact", "Health", ["Morning"], None),
    ("Walk the dog", "check", 2, EVERY_DAY, "sky", "", "compact", None, ["Evening"], None),
    ("Plan the week", "check", 2, 0x40, "slate", "", "compact", "Work", ["Weekend"], None),
    ("Cold shower", "check", 1, EVERY_DAY, "cyan", "", "compact", "Health", [], None),
]
YEAR_ROUTINES = SMALL_ROUTINES + [("Weekend", "green", "10:00", "12:00", "", WEEKENDS)]
YEAR_GROUPS = ["Health", "Work", "Mind"]

REMINDER_HABITS = [
    (f"Ring {index + 1}", "check", 2, EVERY_DAY, "blue", "", "compact", None, [], f"{6 + index // 4:02d}:{index % 4 * 15:02d}")
    for index in range(65)
]

# habits, routines, groups, days, archived at the end of the list
SIZES = {
    "small": (SMALL_HABITS, SMALL_ROUTINES, SMALL_GROUPS, 30, 1),
    "year": (YEAR_HABITS, YEAR_ROUTINES, YEAR_GROUPS, 365, 2),
    "journal": (SMALL_HABITS[:5], SMALL_ROUTINES, SMALL_GROUPS, 30, 0),
    "reminders": (REMINDER_HABITS, [], [], 3, 0),
}

MOODS = ["great", "good", "okay", "low", "rough", None]
TAGS = ["work", "health", "family", "idea", "gratitude", "travel"]
PROMPTS = ["What went well?", "What would you do again?", "Who made today better?"]
SENTENCES = [
    "Woke early and felt **rested** for once.",
    "The walk after lunch was *quiet* and long.",
    "Finished the thing I had been __putting off__.",
    "Rain all afternoon 🌧️, so I stayed in.",
    "Called home; everyone is well.",
    "- bread, eggs and coffee",
    "- read before bed",
    "I want to remember how this felt.",
    "Too much screen, not enough sleep.",
    'She said "next week, then", and meant it.',
]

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


def body_of(roll: random.Random, length: int, tags: list[str]) -> str:
    lines: list[str] = []
    size = 0
    while size < length:
        line = roll.choice(SENTENCES)
        lines.append(line)
        size += len(line) + 1
    text = "\n".join(lines)[:length].rstrip()
    return " ".join([text] + [f"#{tag}" for tag in tags])


def journal_entry(
    roll: random.Random,
    number: int,
    day: datetime.date,
    length: int,
    journal: str,
    habits: list[str],
    routines: list[str],
    stamp: int,
) -> dict:
    tags = roll.sample(TAGS, roll.choice([0, 0, 1, 2]))
    link = roll.random()
    at = datetime.datetime.combine(day, datetime.time(), datetime.timezone.utc)
    return {
        "id": ident("entry", str(number)),
        "journal_id": journal,
        "day": day.isoformat(),
        "entry_at": int(at.timestamp() * 1000) + number % 80_000 * 1000,
        "title": roll.choice(["", "", "A good day", "Notes", "Before I forget"]),
        "body": body_of(roll, length, tags),
        "mood": roll.choice(MOODS),
        "tags": tags,
        "habit_id": roll.choice(habits) if link < 0.15 else None,
        "category_id": roll.choice(routines) if 0.15 <= link < 0.2 else None,
        "prompt_text": roll.choice(PROMPTS) if roll.random() < 0.1 else "",
        "source_label": "",
        "updated_at": stamp,
        "deleted": False,
    }


def journals_of(
    size: str, today: datetime.date, habits: list[str], routines: list[str], stamp: int
) -> tuple[list[dict], list[dict], list[dict]]:
    if size not in ("year", "journal"):
        return [], [], []
    roll = random.Random(f"journal:{size}:{today.isoformat()}")
    journals = [
        {
            "id": ident("journal", name),
            "name": name,
            "color": color,
            "is_main": position == 0,
            "position": position,
            "updated_at": stamp,
            "deleted": False,
        }
        for position, (name, color) in enumerate([("Journal", "orange"), ("Work", "violet"), ("Dreams", "aqua")])
    ]
    prompts = [
        {"id": ident("prompt", text), "text": text, "position": position, "updated_at": stamp, "deleted": False}
        for position, text in enumerate(PROMPTS)
    ]
    count, span = (300, 365) if size == "year" else (5_000, 6 * 365)
    days = [today - datetime.timedelta(days=roll.randrange(1, span)) for _ in range(count)]
    lengths = [roll.randrange(20, 600 if size == "year" else 4_000) for _ in range(count)]
    if size == "journal":
        # One day filled to the limit, and one entry as long as an entry may be.
        days[:128] = [today - datetime.timedelta(days=1)] * 128
        days[128:] = [day if day != days[0] else day - datetime.timedelta(days=1) for day in days[128:]]
        lengths[0] = 49_900
    entries = [
        journal_entry(
            roll,
            number,
            days[number],
            lengths[number],
            journals[roll.choice([0, 0, 0, 1, 2])]["id"],
            habits,
            routines,
            stamp,
        )
        for number in range(count)
    ]
    if size == "journal":
        entries[0]["body"] = body_of(roll, 50_000, [])[:50_000].ljust(50_000, ".")
        entries[0]["tags"] = []
    return journals, entries, prompts


def build(size: str, today: datetime.date) -> dict:
    roll = random.Random(f"{size}:{today.isoformat()}")
    midnight = datetime.datetime.combine(today, datetime.time(), datetime.timezone.utc)
    stamp = int(midnight.timestamp() * 1000)
    if size == "heavy":
        habits_in, routines_in, groups_in, days, archived = heavy_habits(), heavy_routines(), HEAVY_GROUPS, 60, 10
    else:
        habits_in, routines_in, groups_in, days, archived = SIZES[size]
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
                "schedule": [{"start": start.isoformat(), "weekdays": weekdays}]
                # In the year's file one habit changes its days half-way.
                + (
                    [{"start": (start + datetime.timedelta(days=days // 2)).isoformat(), "weekdays": WEEKDAYS}]
                    if size == "year" and position == 0
                    else []
                ),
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
            changed = size == "year" and position == 0 and offset >= days // 2
            due = (WEEKDAYS if changed else weekdays) & (1 << day.weekday())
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
    journals, journal_entries, prompts = journals_of(
        size, today, [habit["id"] for habit in habits], [routine["id"] for routine in categories], stamp
    )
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
        "journals": journals,
        "journal_entries": journal_entries,
        "journal_prompts": prompts,
        "devices": [],
        "emailed_links": [],
        "activity": [],
        "mcp_connections": [],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--size", choices=["small", "heavy", "year", "journal", "reminders"], required=True)
    parser.add_argument("--today", type=datetime.date.fromisoformat, required=True, help="YYYY-MM-DD")
    parser.add_argument("--out", type=pathlib.Path, help="default: build/sample/sample-<size>.json")
    args = parser.parse_args()
    out = args.out or pathlib.Path(__file__).resolve().parent.parent / "build" / "sample" / f"sample-{args.size}.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    backup = build(args.size, args.today)
    out.write_bytes(json.dumps(backup, indent=2, ensure_ascii=False).encode("utf-8"))
    print(
        f"{out}: {len(backup['habits'])} habits, {len(backup['entries'])} logged days, "
        f"{len(backup['journals'])} journals, {len(backup['journal_entries'])} journal entries"
    )


if __name__ == "__main__":
    main()
