"""What the API accepts and returns.

Everything a client sends is checked here, with a range for every number,
date and list, so nonsense gets a clean 422 (or, in a sync upload, a rejected
row) and never reaches the database. Business rules that depend on stored data
(no future days, a habit's kind, values per kind) live in services/store.py,
which the web routes and sync share.

Replies are deliberately not held to these ranges: a reply must never fail
because of a row stored before a rule existed.
"""

import re
import time
import unicodedata
from datetime import date
from typing import Annotated, Any, Literal
from urllib.parse import urlsplit

from pydantic import (
    AfterValidator,
    BaseModel,
    BeforeValidator,
    ConfigDict,
    Field,
    StringConstraints,
    ValidationError,
    field_validator,
    model_validator,
)

UUID_PATTERN = r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"
_UUID = re.compile(UUID_PATTERN)


def is_uuid(value: str) -> bool:
    """True for an id in the form the API uses: a lowercase UUID with dashes.

    Ids in a URL are checked with this before they reach the database (whose
    UUID column would reject anything else with an error). Anything else is
    simply not found, as an unknown id is.
    """
    return _UUID.fullmatch(value) is not None


def _storable(value: str) -> str:
    # PostgreSQL text cannot hold the NUL character.
    if "\x00" in value:
        raise ValueError("Text must not contain the NUL character")
    return value


# Every Unicode line-break character Python's str.splitlines() treats as a line break.
_LINE_BREAKS = frozenset("\r\n\v\f\x1c\x1d\x1e\x85\u2028\u2029")
_LINE_BREAKS_STR = "\r\n\v\f\x1c\x1d\x1e\x85\u2028\u2029"
# Invisible / blank / default-ignorable characters outside Unicode C* / Z* categories
# (combining grapheme joiner, Hangul/Khmer/Braille blank fillers).
_EXTRA_INVISIBLE = frozenset("\u034f\u115f\u1160\u17b4\u17b5\u2800\u3164\uffa0")


def has_line_break(value: str) -> bool:
    """True if ``value`` contains any ASCII or Unicode line-break character."""
    return not _LINE_BREAKS.isdisjoint(value)


def one_line(value: str) -> str:
    """``value`` with every line break, and the spaces around it, as one space."""
    if not has_line_break(value):
        return value
    return " ".join(part.strip() for part in value.splitlines() if part.strip())


def with_names_on_one_line(row: Any) -> Any:
    """An uploaded or imported row whose name or title is put on one line.

    Typed into the website or sent by an AI app, a name with a line break is
    refused and its writer told. A phone would remove the refused row instead,
    and a habit's log with it (SyncRules.kt), and an import would refuse the
    whole file, so there the line break becomes a space."""
    if not isinstance(row, dict):
        return row
    broken = {
        field: one_line(row[field])
        for field in ("name", "title", "source_label")
        if isinstance(row.get(field), str) and has_line_break(row[field])
    }
    return {**row, **broken} if broken else row


def has_invisible_char(value: str) -> bool:
    """True if ``value`` contains control, format, line-break, non-ASCII space,
    zero-width, or other invisible characters (plain ASCII space is excluded)."""
    for ch in value:
        cat = unicodedata.category(ch)
        if cat[0] == "C" or cat in ("Zl", "Zp") or (cat == "Zs" and ch != " ") or not ch.isprintable():
            return True
        if ch in _EXTRA_INVISIBLE:
            return True
        cp = ord(ch)
        if 0xFE00 <= cp <= 0xFE0F or 0xE0100 <= cp <= 0xE01EF:
            return True
    return False


def _single_line(value: Any) -> Any:
    if isinstance(value, str) and has_line_break(value):
        raise ValueError("Must not contain line breaks")
    return value


def _no_edge_line_breaks(value: Any) -> Any:
    """Reject leading/trailing line breaks before Pydantic strips whitespace.
    Internal line breaks on existing rows are checked against the stored value
    in services/store.py so names stored before this rule keep working."""
    if isinstance(value, str) and value != value.strip(_LINE_BREAKS_STR):
        raise ValueError("Must not contain line breaks")
    return value


def _strip_ascii_spaces(value: Any) -> Any:
    return value.strip(" ") if isinstance(value, str) else value


def _no_invisible(value: str) -> str:
    if has_invisible_char(value):
        raise ValueError("Must not contain invisible characters")
    return value


# Free text that is stored. Patterned fields (ids, colours, times) can't hold NUL anyway.
Storable = AfterValidator(_storable)
# These two look at the text as it was sent, yet stand BEHIND StringConstraints:
# in front of it, Pydantic would measure the length before it cuts off the outer
# spaces, and a name of nothing but spaces would get past min_length.
SingleLine = BeforeValidator(_single_line)
NoEdgeLineBreaks = BeforeValidator(_no_edge_line_breaks)
StripAsciiSpaces = BeforeValidator(_strip_ascii_spaces)
NoInvisible = AfterValidator(_no_invisible)


def describe(error: ValidationError) -> str:
    """The first problem in a validation error, as one readable line."""
    first = error.errors()[0]
    field = ".".join(str(part) for part in first["loc"])
    message = first["msg"].removeprefix("Value error, ")
    return f"{field}: {message}" if field else message

# ---------------------------------------------------------------- ranges

FIRST_DAY = date(2000, 1, 1)
LAST_DAY = date(2100, 12, 31)
MAX_POSITION = 100_000
# Change times (updated_at, milliseconds) must lie between 2020 and a year from
# now. Times a little ahead of the server's clock are pulled back by the store.
EARLIEST_CHANGE_MS = 1_577_836_800_000  # 2020-01-01T00:00:00Z
MAX_CHANGE_AHEAD_MS = 366 * 24 * 60 * 60 * 1000
# The largest whole number JavaScript (the web app) handles exactly.
MAX_SAFE_INTEGER = 2**53 - 1
# Rows in one sync upload, all tables together. The phone splits larger uploads.
MAX_UPLOAD_ROWS = 500


def _day_in_range(value: date) -> date:
    if not FIRST_DAY <= value <= LAST_DAY:
        raise ValueError(f"Dates must be between {FIRST_DAY} and {LAST_DAY}")
    return value


def _change_time(value: int) -> int:
    if value > time.time() * 1000 + MAX_CHANGE_AHEAD_MS:
        raise ValueError("The change time is more than a year ahead of the server's clock")
    return value


Day = Annotated[date, AfterValidator(_day_in_range)]
Position = Annotated[int, Field(ge=0, le=MAX_POSITION)]
UpdatedAt = Annotated[int, Field(ge=EARLIEST_CHANGE_MS, le=MAX_SAFE_INTEGER), AfterValidator(_change_time)]
Cursor = Annotated[int, Field(ge=0, le=MAX_SAFE_INTEGER)]

Uuid = Annotated[str, StringConstraints(pattern=UUID_PATTERN)]
COLORS = (
    # 9 Habits Pen palette keys
    "blue",
    "orange",
    "aqua",
    "yellow",
    "magenta",
    "green",
    "violet",
    "red",
    "gray",
    # 15 legacy aliases
    "sky",
    "teal",
    "cyan",
    "purple",
    "indigo",
    "pink",
    "rose",
    "amber",
    "gold",
    "emerald",
    "lime",
    "grey",
    "slate",
    "zinc",
    "neutral",
)
Color = Literal[
    "blue",
    "orange",
    "aqua",
    "yellow",
    "magenta",
    "green",
    "violet",
    "red",
    "gray",
    "sky",
    "teal",
    "cyan",
    "purple",
    "indigo",
    "pink",
    "rose",
    "amber",
    "gold",
    "emerald",
    "lime",
    "grey",
    "slate",
    "zinc",
    "neutral",
]
ReminderTime = Annotated[str, StringConstraints(pattern=r"^([01]\d|2[0-3]):[0-5]\d$")]
# A time of day, "HH:MM": a collection's start on Today's timeline.
ClockTime = ReminderTime
CategoryName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), SingleLine, Storable]
SyncCategoryName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), NoEdgeLineBreaks, Storable]
HabitName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100), SingleLine, Storable]
SyncHabitName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100), NoEdgeLineBreaks, Storable]
Description = Annotated[str, StringConstraints(max_length=2000), Storable]
Note = Annotated[str, StringConstraints(max_length=5000), Storable]
Kind = Literal["check", "percent", "avoid"]
TileSize = Literal["compact", "wide"]
HabitIcon = Literal[
    "",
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
    "alarm",
    "tooth",
    "eye",
    "scale",
    "bath",
    "bike",
    "swim",
    "stretch",
    "ball",
    "hike",
    "timer",
    "smile",
    "journal",
    "target",
    "hourglass",
    "star",
    "fruit",
    "veggies",
    "salad",
    "drink",
    "cooking",
    "briefcase",
    "lightbulb",
    "code",
    "checklist",
    "calendar",
    "mail",
    "house",
    "laundry",
    "dishes",
    "plant",
    "trash",
    "groceries",
    "savings",
    "card",
    "budget",
    "investing",
    "shopping",
    "friends",
    "chat",
    "gift",
    "pet",
    "headphones",
    "mic",
    "camera",
    "art",
    "games",
    "movies",
    "sunrise",
    "tree",
    "globe",
    "car",
    "ban",
    "smoking",
    "alcohol",
    "sweets",
    "tv",
]
# As many as an account may have (config.py max_categories, max_habits).
CategoryIds = Annotated[list[Uuid], Field(max_length=128)]
HabitIds = Annotated[list[Uuid], Field(max_length=1024)]
Weight = Annotated[int, Field(ge=1, le=3)]
Weekdays = Annotated[int, Field(ge=1, le=127)]
RoutineWeekdays = Annotated[int, Field(ge=0, le=127)]
RoutineSound = Literal["sunrise", "chime", "soft_bell", "marimba", "silent"]
RoutineVibration = Literal["none", "heartbeat", "pulse", "long_wave", "rapid"]
RoutineIcon = Literal[
    "",
    "sunrise",
    "sun",
    "moon",
    "clock",
    "coffee",
    "utensils",
    "briefcase",
    "book",
    "dumbbell",
    "run",
    "calm",
    "prayer",
    "house",
    "broom",
    "friends",
    "car",
    "pill",
    "bed",
    "leaf",
    "heart",
]
Percent = Annotated[int, Field(ge=0, le=100)]

EARLIEST_ENTRY_AT_MS = 946_684_800_000  # 2000-01-01T00:00:00Z
EntryAt = Annotated[int, Field(ge=EARLIEST_ENTRY_AT_MS, le=MAX_SAFE_INTEGER), AfterValidator(_change_time)]
JournalMood = Literal["great", "good", "okay", "low", "rough"]
_JOURNAL_TAG = re.compile(r"^[a-z0-9][a-z0-9_-]{0,29}$")


def _normalize_tags(value: list[str]) -> list[str]:
    out: list[str] = []
    seen: set[str] = set()
    for raw in value:
        tag = raw.strip().removeprefix("#").lower()
        if not _JOURNAL_TAG.fullmatch(tag):
            raise ValueError("Tags must be 1-30 characters of a-z, 0-9, _ or -")
        if tag not in seen:
            seen.add(tag)
            out.append(tag)
    if len(out) > 10:
        raise ValueError("At most 10 tags per journal entry")
    return out


_INLINE_TAG = re.compile(r"(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])")


def extract_inline_tags(body: str) -> list[str]:
    """Extract up to 10 unique lowercase #tags from a journal body, preserving order."""
    out: list[str] = []
    seen: set[str] = set()
    for match in _INLINE_TAG.finditer(body):
        tag = match.group(1).lower()
        if tag not in seen:
            seen.add(tag)
            out.append(tag)
            if len(out) >= 10:
                break
    return out


def _non_empty_body(value: str) -> str:
    if not value.strip():
        raise ValueError("Journal entry body must not be empty")
    return value


JournalTags = Annotated[list[str], Field(max_length=50), AfterValidator(_normalize_tags)]
JournalTitle = Annotated[str, StringConstraints(strip_whitespace=True, max_length=120), SingleLine, Storable]
SyncJournalTitle = Annotated[str, StringConstraints(strip_whitespace=True, max_length=120), NoEdgeLineBreaks, Storable]
JournalBody = Annotated[str, StringConstraints(max_length=50_000), Storable, AfterValidator(_non_empty_body)]
JournalPromptText = Annotated[str, StringConstraints(max_length=300), Storable]
JournalCustomPromptText = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=300), Storable]
SourceLabel = Annotated[str, StringConstraints(max_length=60), SingleLine, Storable]
SyncSourceLabel = Annotated[str, StringConstraints(max_length=60), NoEdgeLineBreaks, Storable]
JournalName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40), SingleLine, Storable]
SyncJournalName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40), NoEdgeLineBreaks, Storable]
# A group's name as typed in the apps (REST create and rename): 40 characters.
# Sync takes up to the column's 60, so a name typed on a phone (which counts
# an emoji as one character) is never refused.
GroupName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40), SingleLine, Storable]
ExistingGroupName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40), NoEdgeLineBreaks, Storable]
SyncGroupName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), NoEdgeLineBreaks, Storable]
JOURNAL_COLORS = ("blue", "orange", "aqua", "yellow", "magenta", "green", "violet", "red", "gray")
JournalColor = Literal["blue", "orange", "aqua", "yellow", "magenta", "green", "violet", "red", "gray"]


# ---------------------------------------------------------------- data rows
# Full representation of each record: the reply shape of sync and of the REST
# endpoints.


class ScheduleSegment(BaseModel):
    """From ``start`` onwards the habit is due on ``weekdays`` (bit 0 = Monday)."""

    start: date
    weekdays: int


class CategoryRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    name: str
    color: str = "gray"
    position: int = 0
    start_time: str | None = None
    end_time: str | None = None
    icon: str = ""
    weekdays: int = 127
    sound: str = "chime"
    vibration: str = "pulse"
    updated_at: int
    deleted: bool = False


class GroupRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    name: str
    position: int = 0
    updated_at: int
    deleted: bool = False


class HabitRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    category_id: str | None = None
    category_ids: list[str] = Field(default_factory=list)
    # The habit's group (migration 0024), or none.
    group_id: str | None = None
    name: str
    description: str = ""
    kind: str
    weight: int = 2
    schedule: list[ScheduleSegment]
    reminder_time: str | None = None
    color: str = "blue"
    icon: str = ""
    tile_size: str = "compact"
    position: int = 0
    start_date: date
    archived_on: date | None = None
    updated_at: int
    deleted: bool = False

    @model_validator(mode="after")
    def _backfill_category_ids(self) -> "HabitRow":
        # Rows imported from SQLite or written by the previous release during a
        # deploy may have category_id set while category_ids is still empty.
        if not self.deleted and not self.category_ids and self.category_id is not None:
            self.category_ids = [self.category_id]
        return self


class EntryRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    habit_id: str
    day: date
    value: int
    note: str = ""
    updated_at: int
    deleted: bool = False


class DayNoteRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    day: date
    note: str = ""
    updated_at: int
    deleted: bool = False


class JournalRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    name: str
    color: str = "orange"
    is_main: bool = False
    position: int = 0
    updated_at: int
    deleted: bool = False


class JournalDetailOut(JournalRow):
    entry_count: int = 0


class JournalDeleteOut(BaseModel):
    deleted_entries: int


class JournalEntryRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    journal_id: str | None = None
    day: date
    entry_at: int
    title: str = ""
    body: str = ""
    mood: str | None = None
    tags: list[str] = Field(default_factory=list)
    habit_id: str | None = None
    category_id: str | None = None
    prompt_text: str = ""
    source_label: str = ""
    updated_at: int
    deleted: bool = False


class JournalListOut(BaseModel):
    items: list[JournalEntryRow]
    total: int
    has_more: bool
    tags: list[str]


class JournalPromptRow(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    text: str
    position: int = 0
    updated_at: int
    deleted: bool = False


class MoodBucketOut(BaseModel):
    mood: JournalMood
    entry_count: int
    days_count: int
    average_score: float | None


class MoodStatsOut(BaseModel):
    days: int
    total_entries: int
    mood_counts: dict[str, int]
    by_mood: list[MoodBucketOut]


# ---------------------------------------------------------------- rows coming in
# What a device uploads, and what the store checks every change against (the
# web routes' changes too). Only the key and ``updated_at`` are required: a
# field left out keeps the server's value when the record exists, and gets the
# default when it is new (services/store.py). So an older app that doesn't know
# a newer setting can never wipe it. A field typed without "| None" but
# defaulting to None may be left out, but null is not an accepted value.
#
# ``known`` (phones from 1.3.0): the server has had this record before. If it
# hasn't any more, the record was deleted and its marker purged, so the row is
# refused ("purged") instead of creating the record again (routers/sync.py).
# A deletion may come with a blank name: deletion markers keep no text.


def _blank_text_on_deletion(data: Any, field: str) -> Any:
    if isinstance(data, dict) and data.get("deleted") is True and data.get(field) == "":
        return {key: value for key, value in data.items() if key != field}
    return data


def _blank_name_on_deletion(data: Any) -> Any:
    return _blank_text_on_deletion(data, "name")


class SegmentIn(BaseModel):
    start: Day
    weekdays: Weekdays


class CategoryIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    name: SyncCategoryName = None  # type: ignore[assignment]
    color: Color = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    # Phones before 1.6.0 don't send it: an existing collection keeps its time.
    start_time: ClockTime | None = None
    # Phones before 3.1.0 don't send these: an existing routine keeps its values.
    end_time: ClockTime | None = None
    icon: RoutineIcon = None  # type: ignore[assignment]
    # Phones before 2.0.0 don't send these: an existing routine keeps its values.
    weekdays: RoutineWeekdays = None  # type: ignore[assignment]
    sound: RoutineSound = None  # type: ignore[assignment]
    vibration: RoutineVibration = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_name(cls, data: Any) -> Any:
        return _blank_name_on_deletion(data)


class GroupIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    name: SyncGroupName = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_name(cls, data: Any) -> Any:
        return _blank_name_on_deletion(data)


class HabitIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    category_id: Uuid | None = None
    # Apps before 4.1.0 don't send it: the habit keeps its group (services/store.py).
    group_id: Uuid | None = None
    # Phones up to 1.8.0 don't send category_ids or icon: the store preserves
    # existing values (services/store.py).
    category_ids: CategoryIds = None  # type: ignore[assignment]
    name: SyncHabitName = None  # type: ignore[assignment]
    description: Description = None  # type: ignore[assignment]
    kind: Kind = None  # type: ignore[assignment]
    weight: Weight = None  # type: ignore[assignment]
    schedule: Annotated[list[SegmentIn], Field(min_length=1, max_length=60)] = None  # type: ignore[assignment]
    reminder_time: ReminderTime | None = None
    color: Color = None  # type: ignore[assignment]
    icon: HabitIcon = None  # type: ignore[assignment]
    tile_size: TileSize = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    start_date: Day = None  # type: ignore[assignment]
    archived_on: Day | None = None
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_name(cls, data: Any) -> Any:
        return _blank_name_on_deletion(data)

    @field_validator("schedule")
    @classmethod
    def _sorted(cls, value: list[SegmentIn]) -> list[SegmentIn]:
        # In date order, and never two parts starting on the same day: the one
        # listed last is kept. Neither app makes such a schedule, and the three
        # copies of the scoring rules read one differently (the server would
        # keep the wider part, the phone and the web the one listed last), so
        # it is never stored (the owner's choice, prompt 10;
        # tests/test_scoring_cases.py).
        last = {segment.start: segment for segment in value}
        return sorted(last.values(), key=lambda s: s.start)


class EntryIn(BaseModel):
    habit_id: Uuid
    day: Day
    updated_at: UpdatedAt
    value: Percent = None  # type: ignore[assignment]
    note: Note = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]


class DayNoteIn(BaseModel):
    day: Day
    updated_at: UpdatedAt
    note: Note = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]


class JournalIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    name: SyncJournalName = None  # type: ignore[assignment]
    color: JournalColor = None  # type: ignore[assignment]
    is_main: bool = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_name(cls, data: Any) -> Any:
        return _blank_name_on_deletion(data)


class JournalEntryIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    journal_id: Uuid | None = None
    day: Day = None  # type: ignore[assignment]
    entry_at: EntryAt = None  # type: ignore[assignment]
    title: SyncJournalTitle = None  # type: ignore[assignment]
    body: JournalBody = None  # type: ignore[assignment]
    mood: JournalMood | None = None
    tags: JournalTags = None  # type: ignore[assignment]
    habit_id: Uuid | None = None
    category_id: Uuid | None = None
    prompt_text: JournalPromptText = None  # type: ignore[assignment]
    source_label: SyncSourceLabel = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_body(cls, data: Any) -> Any:
        return _blank_text_on_deletion(data, "body")

    @model_validator(mode="after")
    def _single_link(self) -> "JournalEntryIn":
        if self.habit_id is not None and self.category_id is not None:
            raise ValueError("Link either a habit or a routine, not both")
        return self


class JournalPromptIn(BaseModel):
    id: Uuid
    updated_at: UpdatedAt
    text: JournalCustomPromptText = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    deleted: bool = None  # type: ignore[assignment]
    known: bool = None  # type: ignore[assignment]

    @model_validator(mode="before")
    @classmethod
    def _blank_text(cls, data: Any) -> Any:
        return _blank_text_on_deletion(data, "text")


# ---------------------------------------------------------------- REST input
# In the *Update models a field typed without "| None" but defaulting to None
# means "leave unchanged when omitted, and null is not an accepted value".


class CategoryCreate(BaseModel):
    id: Uuid | None = None
    name: CategoryName
    color: Color = "gray"
    start_time: ClockTime | None = None
    end_time: ClockTime | None = None
    icon: RoutineIcon = ""
    weekdays: RoutineWeekdays = 127
    sound: RoutineSound = "chime"
    vibration: RoutineVibration = "pulse"
    # Optional list of habits to include in this routine (applied atomically).
    habit_ids: HabitIds = None  # type: ignore[assignment]


class CategoryUpdate(BaseModel):
    name: SyncCategoryName = None  # type: ignore[assignment]
    color: Color = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    start_time: ClockTime | None = None
    end_time: ClockTime | None = None
    icon: RoutineIcon = None  # type: ignore[assignment]
    weekdays: RoutineWeekdays = None  # type: ignore[assignment]
    sound: RoutineSound = None  # type: ignore[assignment]
    vibration: RoutineVibration = None  # type: ignore[assignment]
    # When supplied, sets exact membership of habits in this routine (atomically).
    habit_ids: HabitIds = None  # type: ignore[assignment]


class HabitCreate(BaseModel):
    id: Uuid | None = None
    name: HabitName
    description: Description = ""
    kind: Kind
    weight: Weight = 2
    weekdays: Weekdays = 127
    reminder_time: ReminderTime | None = None
    color: Color = "blue"
    icon: HabitIcon = ""
    tile_size: TileSize = "compact"
    category_id: Uuid | None = None
    category_ids: CategoryIds = None  # type: ignore[assignment]
    group_id: Uuid | None = None
    # The device's local "today"; the server does not know the user's timezone.
    start_date: Day

    @model_validator(mode="after")
    def _check_categories(self) -> "HabitCreate":
        if "category_id" in self.model_fields_set and "category_ids" in self.model_fields_set:
            expected_first = self.category_ids[0] if self.category_ids else None
            if self.category_id != expected_first:
                raise ValueError("category_id conflicts with category_ids")
        return self


class HabitUpdate(BaseModel):
    name: SyncHabitName = None  # type: ignore[assignment]
    description: Description = None  # type: ignore[assignment]
    weight: Weight = None  # type: ignore[assignment]
    color: Color = None  # type: ignore[assignment]
    icon: HabitIcon = None  # type: ignore[assignment]
    tile_size: TileSize = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]
    start_date: Day = None  # type: ignore[assignment]
    reminder_time: ReminderTime | None = None
    category_id: Uuid | None = None
    category_ids: CategoryIds = None  # type: ignore[assignment]
    group_id: Uuid | None = None
    archived_on: Day | None = None
    # Changing the weekdays only affects days from ``effective_from`` onwards,
    # so past scores and streaks stay as they were.
    weekdays: Weekdays = None  # type: ignore[assignment]
    effective_from: Day = None  # type: ignore[assignment]

    @model_validator(mode="after")
    def _check_update(self) -> "HabitUpdate":
        if "category_id" in self.model_fields_set and "category_ids" in self.model_fields_set:
            expected_first = self.category_ids[0] if self.category_ids else None
            if self.category_id != expected_first:
                raise ValueError("category_id conflicts with category_ids")
        if "effective_from" in self.model_fields_set and (
            "weekdays" not in self.model_fields_set or self.weekdays is None
        ):
            raise ValueError("weekdays is required when effective_from is set")
        return self


class ReorderIn(BaseModel):
    ids: HabitIds

    @field_validator("ids")
    @classmethod
    def _unique(cls, value: list[str]) -> list[str]:
        if len(value) != len(set(value)):
            raise ValueError("Duplicate habit IDs are not allowed")
        return value


class GroupCreate(BaseModel):
    id: Uuid | None = None
    name: GroupName
    # Habits to move into the new group (Group mode on Tiles), at once.
    habit_ids: HabitIds = None  # type: ignore[assignment]


class GroupUpdate(BaseModel):
    name: ExistingGroupName = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]


class GroupReorderIn(BaseModel):
    ids: Annotated[list[Uuid], Field(max_length=128)]

    @field_validator("ids")
    @classmethod
    def _unique(cls, value: list[str]) -> list[str]:
        if len(value) != len(set(value)):
            raise ValueError("Duplicate group IDs are not allowed")
        return value


class GroupMoveIn(BaseModel):
    """Put these habits in a group, or in none (``group_id`` null)."""

    habit_ids: Annotated[list[Uuid], Field(min_length=1, max_length=1024)]
    group_id: Uuid | None


class EntryPut(BaseModel):
    value: Percent
    note: Note | None = None  # None keeps the existing note


class NotePut(BaseModel):
    note: Note


class JournalCreate(BaseModel):
    id: Uuid | None = None
    name: JournalName
    color: JournalColor = "orange"
    is_main: bool = False
    position: Position | None = None


class JournalUpdate(BaseModel):
    name: SyncJournalName = None  # type: ignore[assignment]
    color: JournalColor = None  # type: ignore[assignment]
    is_main: bool = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]


class JournalEntryCreate(BaseModel):
    id: Uuid | None = None
    journal_id: Uuid | None = None
    day: Day
    entry_at: EntryAt | None = None
    title: JournalTitle = ""
    body: JournalBody
    mood: JournalMood | None = None
    tags: JournalTags | None = None
    habit_id: Uuid | None = None
    category_id: Uuid | None = None
    prompt_text: JournalPromptText = ""

    @model_validator(mode="after")
    def _single_link(self) -> "JournalEntryCreate":
        if self.habit_id is not None and self.category_id is not None:
            raise ValueError("Link either a habit or a routine, not both")
        return self


class JournalEntryPatch(BaseModel):
    journal_id: Uuid | None = None
    day: Day = None  # type: ignore[assignment]
    entry_at: EntryAt = None  # type: ignore[assignment]
    title: SyncJournalTitle = None  # type: ignore[assignment]
    body: JournalBody = None  # type: ignore[assignment]
    mood: JournalMood | None = None
    tags: JournalTags | None = None
    habit_id: Uuid | None = None
    category_id: Uuid | None = None
    prompt_text: JournalPromptText = None  # type: ignore[assignment]

    @model_validator(mode="after")
    def _single_link(self) -> "JournalEntryPatch":
        if self.habit_id is not None and self.category_id is not None:
            raise ValueError("Link either a habit or a routine, not both")
        return self


class JournalPromptCreate(BaseModel):
    id: Uuid | None = None
    text: JournalCustomPromptText
    position: Position | None = None


class JournalPromptPatch(BaseModel):
    text: JournalCustomPromptText = None  # type: ignore[assignment]
    position: Position = None  # type: ignore[assignment]


# ---------------------------------------------------------------- auth


DisplayName = Annotated[str, StringConstraints(strip_whitespace=True, max_length=100), SingleLine, Storable]
DeviceName = Annotated[str, StringConstraints(strip_whitespace=True, max_length=100), SingleLine, Storable]


class LoginIn(BaseModel):
    email: Annotated[str, StripAsciiSpaces, StringConstraints(min_length=3, max_length=254), Storable, NoInvisible]
    password: Annotated[str, StringConstraints(min_length=1, max_length=200)]
    device_name: DeviceName = ""
    platform: Literal["web", "android", "other"] = "web"
    # The phone app's own random id (from 1.4.0), the same at every sign-in,
    # so a new device can be told from a known one (app/activity.py).
    device_id: Annotated[str, StringConstraints(max_length=100, pattern=r"^[A-Za-z0-9_-]*$")] = ""


class UserOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: int
    email: str
    display_name: str
    # Whether a sign-in from a new device sends an email (Settings, both apps).
    sign_in_emails: bool = False


class LoginOut(BaseModel):
    user: UserOut
    session_id: str
    # Only returned to non-browser clients. Browsers get an httpOnly cookie instead.
    token: str | None = None


class ProfileUpdate(BaseModel):
    """Settings' account fields. A field left out keeps its value (apps
    before the switch for sign-in emails send only the name)."""

    display_name: DisplayName | None = None
    sign_in_emails: bool | None = None


class PasswordChangeIn(BaseModel):
    current_password: Annotated[str, StringConstraints(min_length=1, max_length=200)]
    # Length and the common-password list are checked by the route
    # (app/passwords.py), which answers with one readable sentence.
    new_password: Annotated[str, StringConstraints(min_length=1, max_length=200)]


# An email address as typed. Only surrounding ASCII spaces are trimmed here so
# invisible characters and line breaks reach the route's email check
# (routers/account.py), which answers with one readable sentence.
EmailText = Annotated[str, StripAsciiSpaces, StringConstraints(min_length=1, max_length=254), Storable]
PasswordText = Annotated[str, StringConstraints(min_length=1, max_length=200)]
# A link's secret: 43 URL-safe characters (security.new_session_token). Up to
# 100 accepted, so a pasted link with something extra is "expired or used",
# not a 422.
TokenText = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]


class SignUpIn(BaseModel):
    email: EmailText
    password: PasswordText
    display_name: DisplayName = ""
    # A guest phone signing up (DECISIONS.md T8) sends its own main journal's
    # id, so the new account's main journal is that same journal and the
    # guest's entries upload into it unchanged. Taken by another row: the
    # account gets a new id, as without it.
    main_journal_id: Uuid | None = None


class EmailIn(BaseModel):
    email: EmailText


class TokenIn(BaseModel):
    token: TokenText


class VerifyIn(TokenIn):
    # Needed when the address was signed up more than once (users.choose_password).
    new_password: PasswordText | None = None


class ResetIn(BaseModel):
    token: TokenText
    new_password: PasswordText


# A password reset code: six digits (routers/account.py). Spaces typed or
# pasted with it are dropped; anything else is a 422.
ResetCodeText = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=6, max_length=6, pattern=r"^[0-9]{6}$")
]


class ResetCodeIn(BaseModel):
    email: EmailText
    code: ResetCodeText


class ResetCodeOut(BaseModel):
    """The right code, swapped for a reset link's secret: the app keeps it
    and sends it with the new password (``POST /auth/password/reset``)."""

    token: str
    email: str


class EmailChangeIn(BaseModel):
    new_email: EmailText
    password: PasswordText


class PasswordIn(BaseModel):
    password: PasswordText


class LinkOut(BaseModel):
    """What an emailed link is for, so its page can say so before it's used."""

    purpose: str
    email: str
    new_email: str | None = None


class FeaturesOut(BaseModel):
    """What this server offers, for the sign-in screens."""

    signup: bool
    email: bool


class SessionOut(BaseModel):
    id: str
    device_name: str
    platform: str
    ip: str
    created_at: int
    last_used_at: int
    current: bool


class ActivityOut(BaseModel):
    """One event of Recent activity (app/activity.py). ``title`` is what the
    apps show; ``kind`` picks the icon."""

    id: int
    at: int
    kind: str
    title: str
    device: str
    platform: str
    ip: str
    count: int
    # Done by the device asking.
    current: bool


class ActivityPage(BaseModel):
    items: list[ActivityOut]
    # More, older ones: ask again with offset + len(items).
    more: bool


class RefusedSignUpOut(BaseModel):
    """After "I didn't sign up": the sign-up is gone, and until when (ms) the
    address gets no sign-up emails."""

    email: str
    blocked_until: int


class NotMeOut(BaseModel):
    """After "This wasn't me": where the reset code went."""

    email: str
    # The old address was put back (the email had been changed).
    restored_email: bool
    # False when the server can't send email (then no reset code went out).
    reset_sent: bool


# ---------------------------------------------------------------- sync

SyncTable = Literal["categories", "groups", "habits", "entries", "day_notes", "journals", "journal_prompts", "journal_entries"]
# Each uploaded row is checked on its own (routers/sync.py), so one bad row is
# rejected without failing the rest. Here a row is any JSON value.
UploadRows = Annotated[list[Any], Field(max_length=MAX_UPLOAD_ROWS)]


class SyncUpload(BaseModel):
    """Rows changed on the device. Each one is a CategoryIn, GroupIn, HabitIn, EntryIn,
    DayNoteIn, JournalIn, JournalPromptIn or JournalEntryIn; see those for which fields may be left out."""

    categories: UploadRows = []
    groups: UploadRows = []
    habits: UploadRows = []
    entries: UploadRows = []
    day_notes: UploadRows = []
    journals: UploadRows = []
    journal_prompts: UploadRows = []
    journal_entries: UploadRows = []

    @model_validator(mode="after")
    def _capped(self) -> "SyncUpload":
        total = (
            len(self.categories)
            + len(self.groups)
            + len(self.habits)
            + len(self.entries)
            + len(self.day_notes)
            + len(self.journals)
            + len(self.journal_prompts)
            + len(self.journal_entries)
        )
        if total > MAX_UPLOAD_ROWS:
            raise ValueError(f"At most {MAX_UPLOAD_ROWS} rows per upload; send the rest in another request")
        return self


class SyncIn(BaseModel):
    # The cursor returned by the previous sync; 0 on a device's first sync.
    cursor: Cursor = 0
    changes: SyncUpload = SyncUpload()
    # Optional client date (kept for compatibility with older clients).
    today: Day | None = None


class SyncChanges(BaseModel):
    categories: list[CategoryRow] = []
    # Apps before 4.1.0 ignore it (migration 0024).
    groups: list[GroupRow] = []
    habits: list[HabitRow] = []
    entries: list[EntryRow] = []
    day_notes: list[DayNoteRow] = []
    journals: list[JournalRow] = []
    journal_prompts: list[JournalPromptRow] = []
    journal_entries: list[JournalEntryRow] = []


class Rejection(BaseModel):
    """An uploaded row the server refused. The device must stop sending it:
    it takes ``server`` (the server's version) in its place, or drops the row
    when ``server`` is null (the server has no version of it)."""

    table: SyncTable
    # Position of the row in that table's list in the upload.
    index: int
    # Machine-readable: invalid, missing_fields, not_found, unknown_habit,
    # future_day, invalid_value, kind_changed, quota (an account limit,
    # app/config.py), purged (a ``known`` record that was deleted and whose
    # deletion marker is gone: the deletion wins).
    reason: str
    message: str
    server: dict[str, Any] | None = None


class DatabaseInfo(BaseModel):
    """Which database answered. ``id`` changes when it is restored from a
    backup; a device that sees a new id starts over (``after_restore``):
    "resend" uploads everything it holds, "discard" drops what the server had
    confirmed and keeps only changes it never sent. Either way it then
    downloads everything again."""

    id: str
    after_restore: Literal["resend", "discard"]


class SyncOut(BaseModel):
    # Store it and send it next time. Never beyond the rows returned.
    cursor: int
    # More changes are waiting: sync again with the new cursor straight away.
    more: bool = False
    database: DatabaseInfo
    changes: SyncChanges
    rejected: list[Rejection] = []
    # "purged": the device's cursor is older than deletion markers the server
    # has since removed, so it may hold things deleted elsewhere. Nothing was
    # saved and ``changes`` is empty. The device marks every row it had from
    # the server as unconfirmed, sends its own changes with ``known`` set on
    # rows the server had, downloads everything from cursor 0, and then drops
    # the unconfirmed rows that didn't come back (SyncEngine in
    # frontends/android/core/data).
    restart: Literal["purged"] | None = None


# ---------------------------------------------------------------- views


class DayItem(BaseModel):
    habit: HabitRow
    entry: EntryRow | None


class DayOut(BaseModel):
    day: date
    # Importance-weighted score 0-100, or null when nothing was due.
    score: float | None
    due: int
    # Habits that count as a success for streaks (a percentage one: any progress).
    done: int
    # Habits fully completed: at 100%, or stayed clean. What "x of y done" shows.
    complete: int = 0
    is_perfect: bool = False
    logged: int
    note: str
    items: list[DayItem]


class ScorePoint(BaseModel):
    day: date
    score: float | None
    due: int
    done: int
    complete: int = 0
    is_perfect: bool = False


class HabitStats(BaseModel):
    habit_id: str
    current_streak: int
    best_streak: int
    # Percentage of due days that were successful, or null if none were due.
    rate_7: float | None
    rate_30: float | None
    rate_90: float | None
    # Mean logged value over the last 30 days' due days (unlogged counts as 0).
    average_30: float | None
    total_done: int


# ---------------------------------------------------------------- MCP & OAuth 2.1

McpConnectionName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), SingleLine, Storable]
OAuthClientName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100), SingleLine, Storable]
_LOOPBACK_HOSTS = {"127.0.0.1", "localhost", "::1"}


def _validate_redirect_uri(raw: str) -> str:
    if not raw or len(raw) > 500 or "\x00" in raw or any(ch.isspace() for ch in raw):
        raise ValueError("Invalid redirect_uri")
    if "*" in raw or "#" in raw:
        raise ValueError("redirect_uri must not contain wildcards or fragments")
    parts = urlsplit(raw)
    if parts.username is not None or parts.password is not None:
        raise ValueError("redirect_uri must not contain credentials")
    host = (parts.hostname or "").lower()
    if parts.scheme == "https":
        if not host:
            raise ValueError("https redirect_uri must include a host")
        return raw
    if parts.scheme == "http" and host in _LOOPBACK_HOSTS:
        return raw
    raise ValueError("redirect_uri must use https:// or loopback http:// (127.0.0.1, localhost, [::1])")


class McpPermissionsIn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    can_log_habits: bool = True
    can_write_habits: bool = True
    can_read_journal: bool = False
    can_write_journal: bool = False
    can_archive_habits: bool = False


class McpPermissionsOut(BaseModel):
    can_log_habits: bool
    can_write_habits: bool
    can_read_journal: bool
    can_write_journal: bool
    can_archive_habits: bool


class McpConnectionOut(BaseModel):
    id: str
    kind: Literal["oauth", "key"]
    name: str
    client_id: str | None = None
    token_prefix: str
    permissions: McpPermissionsOut
    created_at: int
    last_used_at: int | None = None
    last_ip: str = ""
    expires_at: int | None = None


class McpConnectionsListOut(BaseModel):
    server_url: str
    max_connections: int
    connections: list[McpConnectionOut]


class McpKeyCreateIn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: McpConnectionName
    permissions: McpPermissionsIn = Field(default_factory=McpPermissionsIn)


class McpKeyCreateOut(BaseModel):
    connection: McpConnectionOut
    secret: str


class McpConnectionPatchIn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: McpConnectionName = None  # type: ignore[assignment]
    can_log_habits: bool = None  # type: ignore[assignment]
    can_write_habits: bool = None  # type: ignore[assignment]
    can_read_journal: bool = None  # type: ignore[assignment]
    can_write_journal: bool = None  # type: ignore[assignment]
    can_archive_habits: bool = None  # type: ignore[assignment]


class OAuthClientRegisterIn(BaseModel):
    client_name: OAuthClientName
    redirect_uris: Annotated[list[str], Field(min_length=1, max_length=10)]

    @field_validator("redirect_uris")
    @classmethod
    def _check_uris(cls, uris: list[str]) -> list[str]:
        return [_validate_redirect_uri(u) for u in uris]


class OAuthClientRegisterOut(BaseModel):
    client_id: str
    client_name: str
    redirect_uris: list[str]
    token_endpoint_auth_method: Literal["none"] = "none"
    grant_types: list[str]
    response_types: list[str]
    client_id_issued_at: int


class OAuthClientLookupOut(BaseModel):
    client_id: str
    client_name: str
    redirect_uri_valid: bool


class OAuthAuthorizeIn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    client_id: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120), Storable]
    redirect_uri: Annotated[str, StringConstraints(min_length=1, max_length=500), Storable]
    code_challenge: Annotated[str, StringConstraints(pattern=r"^[A-Za-z0-9_-]{43,128}$")]
    code_challenge_method: Literal["S256"] = "S256"
    state: Annotated[str, StringConstraints(max_length=500), Storable] | None = None
    connection_name: McpConnectionName | None = None
    permissions: McpPermissionsIn = Field(default_factory=McpPermissionsIn)


class OAuthAuthorizeOut(BaseModel):
    redirect_to: str
