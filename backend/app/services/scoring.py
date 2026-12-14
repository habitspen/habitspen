"""The rules behind scores, streaks and completion rates.

Pure functions with no database access. The mobile app implements the same
rules in Dart so that it can work offline; keep the two in step.

Rules
-----
- A habit counts on a day if it was scheduled that day, or if something was
  logged for it anyway.
- Success: check-off and avoid habits need a value of 100. Percentage habits
  succeed with any progress above 0.
- Daily score: importance-weighted average of the values of the habits that
  count that day. Nothing logged counts as 0.
- Streak: consecutive scheduled days with a success. Days the habit was not
  scheduled never break a streak. Today does not break it until it is over.
"""

from datetime import date, timedelta
from typing import NamedTuple

from ..models import KIND_PERCENT

ONE_DAY = timedelta(days=1)
# Streak calculations never look further back than this.
MAX_HISTORY_DAYS = 3660
MAX_SCHEDULE_SEGMENTS = 60


class Plan:
    """When a habit is scheduled, taking schedule changes over time into account."""

    def __init__(self, habit) -> None:
        self.kind: str = habit.kind
        self.weight: int = habit.weight
        self.start: date = habit.start_date
        self.archived_on: date | None = habit.archived_on
        segments = sorted(
            (date.fromisoformat(str(s["start"])), int(s["weekdays"])) for s in habit.schedule or []
        )
        self.segments: list[tuple[date, int]] = segments or [(self.start, 127)]

    def scheduled(self, day: date) -> bool:
        if day < self.start:
            return False
        if self.archived_on is not None and day >= self.archived_on:
            return False
        mask = self.segments[0][1]
        for seg_start, seg_mask in self.segments:
            if seg_start > day:
                break
            mask = seg_mask
        return bool((mask >> day.weekday()) & 1)


def one_decimal(numerator: int, denominator: int) -> float:
    """numerator / denominator rounded to one decimal, halves rounding up.

    Done in whole numbers so the server, the web app and the phone app (three
    languages with different rounding habits) always show the same figure.
    """
    return (20 * numerator + denominator) // (2 * denominator) / 10


def is_success(kind: str, value: int | None) -> bool:
    if value is None:
        return False
    if kind == KIND_PERCENT:
        return value > 0
    return value >= 100


def day_score(items: list[tuple[int, int | None]]) -> float | None:
    """``items`` is (weight, value or None) for every habit that counts that day."""
    total_weight = sum(weight for weight, _ in items)
    if total_weight == 0:
        return None
    earned = sum(weight * (value or 0) for weight, value in items)
    return one_decimal(earned, total_weight)


def counts_on(plan: Plan, day: date, value: int | None) -> bool:
    """Whether a habit counts on ``day``: it was scheduled, or something was logged anyway."""
    return value is not None or plan.scheduled(day)


class DayTotals(NamedTuple):
    score: float | None
    due: int
    done: int  # streak successes: any progress on a percentage habit
    complete: int  # fully done (a value of 100): the apps' "x of y done"
    logged: int

    @property
    def is_perfect(self) -> bool:
        """True iff at least one habit counted and every one reached 100."""
        return self.due > 0 and self.complete == self.due


def day_totals(items: list[tuple[str, int, int | None]]) -> DayTotals:
    """``items`` is (kind, weight, value or None) for every habit that counts that day."""
    return DayTotals(
        score=day_score([(weight, value) for _, weight, value in items]),
        due=len(items),
        done=sum(is_success(kind, value) for kind, _, value in items),
        complete=sum(value is not None and value >= 100 for _, _, value in items),
        logged=sum(value is not None for _, _, value in items),
    )


def streaks(plan: Plan, values: dict[date, int], today: date) -> tuple[int, int]:
    """Return (current streak, best streak) as of ``today``."""
    first = min([plan.start, *values.keys()])
    first = max(first, today - timedelta(days=MAX_HISTORY_DAYS))
    run = best = 0
    day = first
    while day <= today:
        value = values.get(day)
        if is_success(plan.kind, value):
            run += 1
        elif plan.scheduled(day) and not (day == today and value is None):
            run = 0
        best = max(best, run)
        day += ONE_DAY
    return run, best


def window_stats(
    plan: Plan, values: dict[date, int], today: date, window: int
) -> tuple[float | None, float | None]:
    """Return (success rate %, average value) over the last ``window`` days."""
    due = done = total = 0
    for offset in range(window):
        day = today - timedelta(days=offset)
        value = values.get(day)
        if value is None and (day == today or not plan.scheduled(day)):
            continue  # not due, or today and still pending
        due += 1
        done += is_success(plan.kind, value)
        total += value or 0
    if due == 0:
        return None, None
    return one_decimal(100 * done, due), one_decimal(total, due)


def change_weekdays(schedule: list[dict], weekdays: int, effective_from: date) -> list[dict]:
    """Return a new schedule where ``weekdays`` applies from ``effective_from`` on."""
    kept = [s for s in schedule if date.fromisoformat(str(s["start"])) < effective_from]
    if kept and int(kept[-1]["weekdays"]) == weekdays:
        return kept
    return [*kept, {"start": effective_from.isoformat(), "weekdays": weekdays}]


def _collapse_adjacent(segs: list[tuple[date, int]]) -> list[tuple[date, int]]:
    out: list[tuple[date, int]] = []
    for start, weekdays in segs:
        if out and out[-1][1] == weekdays:
            continue
        out.append((start, weekdays))
    return out


def _same_window_due(prev_mask: int, mask: int, window_start: date, window_end: date) -> bool:
    span = (window_end - window_start).days
    if span >= 7:
        return prev_mask == mask
    for offset in range(span):
        wd = (window_start + timedelta(days=offset)).weekday()
        if ((prev_mask >> wd) & 1) != ((mask >> wd) & 1):
            return False
    return True


def compact_schedule(
    schedule: list[dict],
    *,
    start_date: date | None = None,
    max_segments: int = MAX_SCHEDULE_SEGMENTS,
    today: date | None = None,
) -> list[dict]:
    """Compact a schedule only when it exceeds ``max_segments``."""
    if len(schedule) <= max_segments:
        return schedule

    by_start: dict[date, int] = {}
    for seg in schedule:
        by_start[date.fromisoformat(str(seg["start"]))] = int(seg["weekdays"])
    segs = sorted(by_start.items(), key=lambda item: item[0])

    if start_date is not None:
        before = [s for s in segs if s[0] <= start_date]
        after = [s for s in segs if s[0] > start_date]
        if before:
            segs = [before[-1], *after]

    segs = _collapse_adjacent(segs)

    if len(segs) > max_segments and today is not None:
        cutoff = today - timedelta(days=MAX_HISTORY_DAYS)
        old = [s for s in segs if s[0] <= cutoff]
        recent = [s for s in segs if s[0] > cutoff]
        if old:
            segs = _collapse_adjacent([old[-1], *recent])

    if len(segs) > max_segments:
        i = 1
        while i < len(segs) - 1 and len(segs) > max_segments:
            if _same_window_due(segs[i - 1][1], segs[i][1], segs[i][0], segs[i + 1][0]):
                segs.pop(i)
                segs = _collapse_adjacent(segs)
                i = max(1, i - 1)
            else:
                i += 1

    while len(segs) > max_segments:
        segs.pop(0)

    return [{"start": start.isoformat(), "weekdays": weekdays} for start, weekdays in segs]
