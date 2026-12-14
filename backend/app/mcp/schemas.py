"""Strict Pydantic v2 input schemas for MCP tools with hard batch caps."""

from typing import Annotated, Any

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, model_validator

from ..schemas import (
    CategoryIds,
    CategoryName,
    ClockTime,
    Color,
    Day,
    Description,
    EntryAt,
    HabitIcon,
    HabitIds,
    HabitName,
    JournalBody,
    JournalMood,
    JournalPromptText,
    JournalTags,
    JournalTitle,
    Kind,
    Note,
    Percent,
    ReminderTime,
    RoutineIcon,
    RoutineSound,
    RoutineVibration,
    RoutineWeekdays,
    Storable,
    TileSize,
    Uuid,
    Weekdays,
    Weight,
)

MAX_HABIT_BATCH = 32
MAX_ROUTINE_BATCH = 8
MAX_ENTRY_BATCH = 32
MAX_ARCHIVE_BATCH = 32
MAX_JOURNAL_ADD_BATCH = 3


class _StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class EmptyIn(_StrictModel):
    pass


class GetTodayIn(_StrictModel):
    day: Day | None = None


class ListHabitsIn(_StrictModel):
    include_archived: bool = False


class GetStatsIn(_StrictModel):
    days: Annotated[int, Field(ge=1, le=365)] = 30
    today: Day | None = None


class ListJournalEntriesIn(_StrictModel):
    journal_id: Uuid | None = None
    q: Annotated[str, StringConstraints(max_length=200), Storable] | None = None
    mood: JournalMood | None = None
    tag: Annotated[str, StringConstraints(max_length=50), Storable] | None = None
    habit_id: Uuid | None = None
    category_id: Uuid | None = None
    start: Day | None = None
    end: Day | None = None
    limit: Annotated[int, Field(ge=1, le=100)] = 30


class GetMoodStatsIn(_StrictModel):
    days: Annotated[int, Field(ge=7, le=365)] = 30
    today: Day | None = None


class LogEntryItem(_StrictModel):
    habit_id: Uuid
    day: Day
    value: Percent | None = None
    note: Note | None = None
    clear: bool = False

    @model_validator(mode="after")
    def _check_value(self) -> "LogEntryItem":
        if self.clear:
            if self.value is not None:
                raise ValueError("Do not pass value when clear is true")
        elif self.value is None:
            raise ValueError("value is required unless clear is true")
        return self


class LogHabitEntriesIn(_StrictModel):
    entries: Annotated[list[LogEntryItem], Field(min_length=1, max_length=MAX_ENTRY_BATCH)]


class CreateHabitItem(_StrictModel):
    name: HabitName
    kind: Kind
    description: Description = ""
    weight: Weight = 2
    weekdays: Weekdays = 127
    reminder_time: ReminderTime | None = None
    color: Color = "blue"
    icon: HabitIcon = ""
    tile_size: TileSize = "compact"
    category_ids: CategoryIds = Field(default_factory=list)
    start_date: Day | None = None


class CreateHabitsIn(_StrictModel):
    habits: Annotated[list[CreateHabitItem], Field(min_length=1, max_length=MAX_HABIT_BATCH)]


class UpdateHabitItem(_StrictModel):
    habit_id: Uuid
    name: HabitName = None  # type: ignore[assignment]
    description: Description = None  # type: ignore[assignment]
    weight: Weight = None  # type: ignore[assignment]
    weekdays: Weekdays = None  # type: ignore[assignment]
    effective_from: Day | None = None
    reminder_time: ReminderTime | None = None
    color: Color = None  # type: ignore[assignment]
    icon: HabitIcon = None  # type: ignore[assignment]
    tile_size: TileSize = None  # type: ignore[assignment]
    category_ids: CategoryIds = None  # type: ignore[assignment]

    @model_validator(mode="after")
    def _check_schedule(self) -> "UpdateHabitItem":
        if "effective_from" in self.model_fields_set and self.effective_from is not None and self.weekdays is None:
            raise ValueError("weekdays is required when effective_from is set")
        return self


class UpdateHabitsIn(_StrictModel):
    habits: Annotated[list[UpdateHabitItem], Field(min_length=1, max_length=MAX_HABIT_BATCH)]


class CreateRoutineItem(_StrictModel):
    name: CategoryName
    color: Color = "gray"
    start_time: ClockTime | None = None
    end_time: ClockTime | None = None
    icon: RoutineIcon = ""
    weekdays: RoutineWeekdays = 127
    sound: RoutineSound = "chime"
    vibration: RoutineVibration = "pulse"
    habit_ids: HabitIds | None = None


class CreateRoutinesIn(_StrictModel):
    routines: Annotated[list[CreateRoutineItem], Field(min_length=1, max_length=MAX_ROUTINE_BATCH)]


class UpdateRoutineItem(_StrictModel):
    routine_id: Uuid
    name: CategoryName = None  # type: ignore[assignment]
    color: Color = None  # type: ignore[assignment]
    start_time: ClockTime | None = None
    end_time: ClockTime | None = None
    icon: RoutineIcon = None  # type: ignore[assignment]
    weekdays: RoutineWeekdays = None  # type: ignore[assignment]
    sound: RoutineSound = None  # type: ignore[assignment]
    vibration: RoutineVibration = None  # type: ignore[assignment]
    habit_ids: HabitIds | None = None


class UpdateRoutinesIn(_StrictModel):
    routines: Annotated[list[UpdateRoutineItem], Field(min_length=1, max_length=MAX_ROUTINE_BATCH)]


class ArchiveHabitItem(_StrictModel):
    habit_id: Uuid
    archive: bool
    archived_on: Day | None = None


class ArchiveHabitsIn(_StrictModel):
    items: Annotated[list[ArchiveHabitItem], Field(min_length=1, max_length=MAX_ARCHIVE_BATCH)]


class AddJournalEntryItem(_StrictModel):
    journal_id: Uuid | None = None
    title: JournalTitle = ""
    body: JournalBody
    day: Day | None = None
    entry_at: EntryAt | None = None
    mood: JournalMood | None = None
    tags: JournalTags | None = None
    habit_id: Uuid | None = None
    category_id: Uuid | None = None
    prompt_text: JournalPromptText = ""

    @model_validator(mode="before")
    @classmethod
    def _ignore_caller_source(cls, data: Any) -> Any:
        if isinstance(data, dict) and "source_label" in data:
            return {k: v for k, v in data.items() if k != "source_label"}
        return data

    @model_validator(mode="after")
    def _single_link(self) -> "AddJournalEntryItem":
        if self.habit_id is not None and self.category_id is not None:
            raise ValueError("Link either a habit or a routine, not both")
        return self


class AddJournalEntriesIn(_StrictModel):
    entries: Annotated[list[AddJournalEntryItem], Field(min_length=1, max_length=MAX_JOURNAL_ADD_BATCH)]
