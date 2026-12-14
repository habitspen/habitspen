"""Database tables (PostgreSQL).

Everything a client can edit (categories, habits, entries, day notes) carries
three sync columns:

- ``updated_at``: when the change was made, in milliseconds. Newest wins.
- ``rev``: a per-user counter stamped by the server on every accepted change.
  Clients ask for "everything with rev greater than what I last saw".
- ``deleted``: a deletion is kept as a marker, so it reaches every device.
  The marker is blank (services/store.py, "Deleting"): its text and settings
  are wiped at once, and only the key, ``deleted``, ``updated_at`` and ``rev``
  mean anything. The housekeeping job (app/housekeeping.py) removes markers
  after ``deleted_retention_days`` and records the newest revision it removed
  in ``users.purged_rev``; a device whose cursor is older starts fresh
  (routers/sync.py).

Column types follow what the API sends and receives:

- Ids are native UUIDs, read and written as lowercase strings.
- Times stay millisecond integers (BIGINT): the apps compare them.
- Names sort by their bytes (collation "C"), so lists come back in the same
  order on every server, whatever its language settings.
"""

from datetime import date

from sqlalchemy import (
    BigInteger,
    Boolean,
    CheckConstraint,
    Date,
    FetchedValue,
    ForeignKey,
    Identity,
    Index,
    Integer,
    String,
    Text,
    Uuid,
    text,
)
from sqlalchemy import text as sa_text
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .db import Base

KIND_CHECK = "check"  # done / not done
KIND_PERCENT = "percent"  # 0-100 entered by the user
KIND_AVOID = "avoid"  # 100 = stayed clean, 0 = slipped; must be confirmed daily
KINDS = (KIND_CHECK, KIND_PERCENT, KIND_AVOID)

TILE_COMPACT = "compact"
TILE_WIDE = "wide"
TILE_SIZES = (TILE_COMPACT, TILE_WIDE)

# The 24 icons offered in the Habits Pen habit editor (migration 0014). An
# empty string means "pick one automatically" (the web's Today/Habits default).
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

# Routine reminder sounds and vibration patterns (migrations 0013, 0014).
ROUTINE_SOUNDS = ("sunrise", "chime", "soft_bell", "marimba", "silent")
ROUTINE_VIBRATIONS = ("none", "heartbeat", "pulse", "long_wave", "rapid")
ROUTINE_ICONS = ("sunrise", "sun", "moon", "clock")
DEFAULT_ROUTINE_WEEKDAYS = 127
DEFAULT_ROUTINE_SOUND = "chime"
DEFAULT_ROUTINE_VIBRATION = "pulse"

JOURNAL_MOODS = ("great", "good", "okay", "low", "rough")
JOURNAL_COLORS = ("blue", "orange", "aqua", "yellow", "magenta", "green", "violet", "red", "gray")

# The CHECK constraints repeat the basic rules of app/schemas.py as a last line
# of defence (migration 0002). Keep the two in step. Positions have no CHECK:
# the old SQLite data may hold any 64-bit number there, and the one-time copy
# (app/sqlite_import.py) must take it as it is.
DAYS = "'2000-01-01' AND '2100-12-31'"

# A UUID column that the code reads and writes as a string.
UUID = Uuid(as_uuid=False)


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, Identity(), primary_key=True)
    email: Mapped[str] = mapped_column(String(254), unique=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    display_name: Mapped[str] = mapped_column(String(100), default="")
    created_at: Mapped[int] = mapped_column(BigInteger)
    # Sync revision counter for this user's data. Its row is also the lock that
    # keeps changes to one account in order (services/store.py).
    rev: Mapped[int] = mapped_column(BigInteger, default=0)
    # False from sign-up until the address is confirmed through the emailed
    # link (routers/account.py); such an account can't sign in. Accounts made
    # with the command line, and all accounts from before sign-up existed,
    # count as confirmed (the column's default).
    email_verified: Mapped[bool] = mapped_column(Boolean, default=True, server_default=text("true"))
    # The highest revision among this account's deletion markers that the
    # housekeeping job removed. A device whose sync cursor is below it may have
    # missed a deletion, so it starts fresh (routers/sync.py). 0: none removed.
    purged_rev: Mapped[int] = mapped_column(BigInteger, default=0, server_default=text("0"))
    # Whether a sign-in from a new device sends the "New sign-in" security
    # email (app/activity.py). Off unless switched on in Settings (the owner's
    # choice, 24 November 2026); the sign-in is in Recent activity either way.
    sign_in_emails: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    # Pro given by hand (app/cli.py grant-pro, migration 0018): for life, or
    # until a time (ms). app/plans.py turns them into the account's plan.
    # The API may read them but never write them: they have no Python-side
    # default, so the API's inserts leave them out (the database's defaults
    # apply), and only the owner's login may set them.
    pro_lifetime: Mapped[bool] = mapped_column(Boolean, server_default=text("false"))
    # FetchedValue: no default of its own (null), and never named in an insert.
    pro_granted_until: Mapped[int | None] = mapped_column(BigInteger, nullable=True, server_default=FetchedValue())
    # An admin label for the grant, such as "owner" or "beta tester".
    pro_note: Mapped[str] = mapped_column(String(60), server_default="")
    # Google Play purchases (migration 0019), which app/plans.py reads with the
    # two columns above. Loaded the first time they are asked for, through the
    # same database session (so under the request's account); never written
    # through here.
    play_purchases: Mapped[list["PlayPurchase"]] = relationship(
        viewonly=True, lazy="select", order_by="PlayPurchase.created_at"
    )


# What each kind of emailed link does (routers/account.py).
LINK_VERIFY = "verify"  # confirms the address of a new account
LINK_RESET = "reset"  # sets a new password
LINK_EMAIL_CHANGE = "email_change"  # moves the account to new_email
LINK_DELETE = "delete"  # deletes the account (the public deletion page)
# "This wasn't me" in a security email (app/activity.py): signs out every
# device and sends a reset code; for an email change, new_email is the old
# address it puts back.
LINK_NOT_ME = "not_me"
# A 6-digit password reset code (routers/account.py). Its "token_hash" is a
# SHA-256 of the account, the time it was made and the code, so two accounts
# (or two codes of one account) never share a key; it is found by account,
# never by hash, and the right code is swapped for a LINK_RESET.
LINK_RESET_CODE = "reset_code"
LINK_PURPOSES = (LINK_VERIFY, LINK_RESET, LINK_EMAIL_CHANGE, LINK_DELETE, LINK_NOT_ME, LINK_RESET_CODE)


class EmailLink(Base):
    """A link sent by email. Only the hash of its secret is stored.

    A link works once, until ``expires_at``. Using one uses up every other
    open link of the same account and purpose; resetting the password or
    changing the email uses up all of them.
    """

    __tablename__ = "email_links"

    token_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    purpose: Mapped[str] = mapped_column(String(20))
    # The address an email change moves the account to.
    new_email: Mapped[str | None] = mapped_column(String(254), nullable=True)
    created_at: Mapped[int] = mapped_column(BigInteger)
    expires_at: Mapped[int] = mapped_column(BigInteger)
    used_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    # A confirmation link: a fingerprint (SHA-256) of the internet address that
    # asked for it, for "I didn't sign up" (app/email_guard.py). Goes with the link.
    requested_from: Mapped[str | None] = mapped_column(String(64), nullable=True)

    __table_args__ = (
        CheckConstraint(
            "purpose IN ('verify', 'reset', 'email_change', 'delete', 'not_me', 'reset_code')",
            name="ck_email_links_purpose",
        ),
    )


class DeletedAccountSession(Base):
    """A signed-in device of an account that was deleted: the hash of its token.

    The account and its sessions are gone, but a phone that was signed in still
    holds the token. When it next asks, the server recognises the hash and says
    "this account was deleted", so the phone removes its copy of the data
    instead of keeping it for a later sign-in. Nothing else about the account
    is kept. Rows go after ``deleted_at`` + 90 days (routers/account.py).
    """

    __tablename__ = "deleted_account_sessions"

    token_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    deleted_at: Mapped[int] = mapped_column(BigInteger, index=True)


class AuthSession(Base):
    """One signed-in device."""

    __tablename__ = "sessions"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    device_name: Mapped[str] = mapped_column(String(100))
    platform: Mapped[str] = mapped_column(String(20))
    user_agent: Mapped[str] = mapped_column(String(300), default="")
    ip: Mapped[str] = mapped_column(String(64), default="")
    created_at: Mapped[int] = mapped_column(BigInteger)
    last_used_at: Mapped[int] = mapped_column(BigInteger)
    expires_at: Mapped[int] = mapped_column(BigInteger)
    revoked_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)


class Category(Base):
    __tablename__ = "categories"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(60, collation="C"))
    color: Mapped[str] = mapped_column(String(20), default="gray")
    position: Mapped[int] = mapped_column(BigInteger, default=0)
    # When the collection starts in the day ("HH:MM", the device's local
    # time), or none: Today's timeline (migration 0009).
    start_time: Mapped[str | None] = mapped_column(String(5), nullable=True)
    # Optional end time ("HH:MM", may be earlier than start_time for overnight
    # routines) and optional icon (migration 0020).
    end_time: Mapped[str | None] = mapped_column(String(5), nullable=True)
    icon: Mapped[str] = mapped_column(String(20), default="", server_default="")
    # Which weekdays the routine rings (bit 0 = Monday .. bit 6 = Sunday;
    # 127 = every day, 0 = muted), its notification sound and vibration pattern
    # (migration 0013).
    weekdays: Mapped[int] = mapped_column(
        Integer, default=DEFAULT_ROUTINE_WEEKDAYS, server_default=text("127")
    )
    sound: Mapped[str] = mapped_column(
        String(20), default=DEFAULT_ROUTINE_SOUND, server_default=DEFAULT_ROUTINE_SOUND
    )
    vibration: Mapped[str] = mapped_column(
        String(20), default=DEFAULT_ROUTINE_VIBRATION, server_default=DEFAULT_ROUTINE_VIBRATION
    )
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False)

    __table_args__ = (
        Index("ix_categories_user_rev", "user_id", "rev"),
        Index("ix_categories_deleted_at", "updated_at", postgresql_where=text("deleted")),
        # A deletion marker's name is blank (migration 0005).
        CheckConstraint("deleted OR char_length(name) >= 1", name="ck_categories_name"),
        CheckConstraint(
            "start_time IS NULL OR start_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
            name="ck_categories_start_time",
        ),
        CheckConstraint(
            "end_time IS NULL OR end_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
            name="ck_categories_end_time",
        ),
        CheckConstraint(
            "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in ROUTINE_ICONS) + ")",
            name="ck_categories_icon",
        ),
        CheckConstraint("weekdays BETWEEN 0 AND 127", name="ck_categories_weekdays"),
        CheckConstraint(
            "sound IN (" + ", ".join(f"'{s}'" for s in ROUTINE_SOUNDS) + ")",
            name="ck_categories_sound",
        ),
        CheckConstraint(
            "vibration IN (" + ", ".join(f"'{v}'" for v in ROUTINE_VIBRATIONS) + ")",
            name="ck_categories_vibration",
        ),
    )


class Habit(Base):
    __tablename__ = "habits"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    # No foreign key: a phone may still file habits under a category another
    # device deleted. Such a habit reads as uncategorised. Always mirrors the
    # first entry of ``category_ids`` (or None) so phones up to 1.8.0 still
    # file the habit under one routine.
    category_id: Mapped[str | None] = mapped_column(UUID, nullable=True)
    # Ordered list of routine (category) UUIDs this habit belongs to
    # (migration 0012). Empty when the habit belongs to no routine.
    category_ids: Mapped[list[str]] = mapped_column(JSONB, default=list, server_default=text("'[]'::jsonb"))
    name: Mapped[str] = mapped_column(String(100, collation="C"))
    description: Mapped[str] = mapped_column(Text, default="")
    kind: Mapped[str] = mapped_column(String(10))
    # Importance for the daily score: 1 low, 2 medium, 3 high.
    weight: Mapped[int] = mapped_column(Integer, default=2)
    # List of {"start": "YYYY-MM-DD", "weekdays": bitmask} segments, oldest first.
    # Bit 0 = Monday ... bit 6 = Sunday, 127 = every day. A new segment is added
    # whenever the weekdays change, so earlier days keep the schedule they had.
    schedule: Mapped[list] = mapped_column(JSONB)
    # "HH:MM" in the device's local time, or null for no reminder.
    reminder_time: Mapped[str | None] = mapped_column(String(5), nullable=True)
    color: Mapped[str] = mapped_column(String(20), default="blue")
    # One of HABIT_ICONS, or "" to pick one automatically (migration 0012).
    icon: Mapped[str] = mapped_column(String(20), default="", server_default="")
    # Tile size on the Today grid: "compact" (half width) or "wide" (full width) (migration 0011).
    tile_size: Mapped[str] = mapped_column(String(10), default=TILE_COMPACT, server_default=TILE_COMPACT)
    position: Mapped[int] = mapped_column(BigInteger, default=0)
    start_date: Mapped[date] = mapped_column(Date)
    # First day the habit is no longer due. History before it is kept.
    archived_on: Mapped[date | None] = mapped_column(Date, nullable=True)
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False)

    __table_args__ = (
        Index("ix_habits_user_rev", "user_id", "rev"),
        Index("ix_habits_deleted_at", "updated_at", postgresql_where=text("deleted")),
        CheckConstraint("kind IN ('check', 'percent', 'avoid')", name="ck_habits_kind"),
        CheckConstraint("tile_size IN ('compact', 'wide')", name="ck_habits_tile_size"),
        CheckConstraint(
            "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in HABIT_ICONS) + ")",
            name="ck_habits_icon",
        ),
        CheckConstraint(
            "jsonb_typeof(category_ids) = 'array' AND jsonb_array_length(category_ids) <= 100",
            name="ck_habits_category_ids",
        ),
        CheckConstraint("weight BETWEEN 1 AND 3", name="ck_habits_weight"),
        # A deletion marker's name is blank (migration 0005).
        CheckConstraint("deleted OR char_length(name) >= 1", name="ck_habits_name"),
        CheckConstraint(f"start_date BETWEEN {DAYS}", name="ck_habits_start_date"),
        CheckConstraint(f"archived_on IS NULL OR archived_on BETWEEN {DAYS}", name="ck_habits_archived_on"),
        CheckConstraint(
            "reminder_time IS NULL OR reminder_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
            name="ck_habits_reminder_time",
        ),
        CheckConstraint(
            "jsonb_typeof(schedule) = 'array' AND jsonb_array_length(schedule) BETWEEN 1 AND 60",
            name="ck_habits_schedule",
        ),
    )


class Entry(Base):
    """What was logged for one habit on one day."""

    __tablename__ = "entries"

    habit_id: Mapped[str] = mapped_column(
        UUID, ForeignKey("habits.id", ondelete="CASCADE"), primary_key=True
    )
    day: Mapped[date] = mapped_column(Date, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    value: Mapped[int] = mapped_column(Integer)  # 0-100
    note: Mapped[str] = mapped_column(Text, default="")
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False)

    __table_args__ = (
        Index("ix_entries_user_rev", "user_id", "rev"),
        Index("ix_entries_user_day", "user_id", "day"),
        Index("ix_entries_deleted_at", "updated_at", postgresql_where=text("deleted")),
        CheckConstraint("value BETWEEN 0 AND 100", name="ck_entries_value"),
        CheckConstraint(f"day BETWEEN {DAYS}", name="ck_entries_day"),
    )


class DayNote(Base):
    __tablename__ = "day_notes"

    user_id: Mapped[int] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    day: Mapped[date] = mapped_column(Date, primary_key=True)
    note: Mapped[str] = mapped_column(Text, default="")
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False)

    __table_args__ = (
        Index("ix_day_notes_user_rev", "user_id", "rev"),
        Index("ix_day_notes_deleted_at", "updated_at", postgresql_where=text("deleted")),
        CheckConstraint(f"day BETWEEN {DAYS}", name="ck_day_notes_day"),
    )


class Journal(Base):
    """One named, coloured journal belonging to an account."""

    __tablename__ = "journals"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(40, collation="C"))
    color: Mapped[str] = mapped_column(String(20), default="orange", server_default="orange")
    is_main: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    position: Mapped[int] = mapped_column(BigInteger, default=0, server_default=text("0"))
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))

    __table_args__ = (
        Index(
            "uq_journals_user_main",
            "user_id",
            unique=True,
            postgresql_where=text("is_main AND NOT deleted"),
        ),
        Index("ix_journals_user_rev", "user_id", "rev"),
        Index("ix_journals_deleted_at", "updated_at", postgresql_where=text("deleted")),
        CheckConstraint("deleted OR char_length(name) >= 1", name="ck_journals_name"),
        CheckConstraint(
            "color IN (" + ", ".join(f"'{c}'" for c in JOURNAL_COLORS) + ")",
            name="ck_journals_color",
        ),
    )


class JournalEntry(Base):
    """One timestamped journal entry (optionally linked to one habit or routine)."""

    __tablename__ = "journal_entries"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    # No FK: deleting a journal blanks its entries in the same transaction,
    # and sync may receive rows out of order.
    journal_id: Mapped[str | None] = mapped_column(UUID, nullable=True)
    day: Mapped[date] = mapped_column(Date)
    entry_at: Mapped[int] = mapped_column(BigInteger)
    title: Mapped[str] = mapped_column(String(120), default="", server_default="")
    body: Mapped[str] = mapped_column(Text, default="", server_default="")
    mood: Mapped[str | None] = mapped_column(String(10), nullable=True)
    tags: Mapped[list[str]] = mapped_column(JSONB, default=list, server_default=text("'[]'::jsonb"))
    # No FK: deleting a habit or routine clears the link cleanly without
    # removing the journal entry (J1), and sync may receive them out of order.
    habit_id: Mapped[str | None] = mapped_column(UUID, nullable=True)
    category_id: Mapped[str | None] = mapped_column(UUID, nullable=True)
    prompt_text: Mapped[str] = mapped_column(String(300), default="", server_default="")
    source_label: Mapped[str] = mapped_column(String(60), default="", server_default="")
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))

    __table_args__ = (
        Index("ix_journal_entries_user_rev", "user_id", "rev"),
        Index("ix_journal_entries_user_day", "user_id", "day", "entry_at"),
        Index("ix_journal_entries_user_journal_day", "user_id", "journal_id", "day"),
        Index(
            "ix_journal_entries_user_habit",
            "user_id",
            "habit_id",
            postgresql_where=text("habit_id IS NOT NULL"),
        ),
        Index("ix_journal_entries_deleted_at", "updated_at", postgresql_where=text("deleted")),
        CheckConstraint(f"day BETWEEN {DAYS}", name="ck_journal_entries_day"),
        CheckConstraint("deleted OR char_length(body) >= 1", name="ck_journal_entries_body"),
        CheckConstraint(
            "mood IS NULL OR mood IN (" + ", ".join(f"'{m}'" for m in JOURNAL_MOODS) + ")",
            name="ck_journal_entries_mood",
        ),
        CheckConstraint(
            "jsonb_typeof(tags) = 'array' AND jsonb_array_length(tags) <= 10",
            name="ck_journal_entries_tags",
        ),
        CheckConstraint(
            "NOT (habit_id IS NOT NULL AND category_id IS NOT NULL)",
            name="ck_journal_entries_single_link",
        ),
    )


class JournalPrompt(Base):
    """One custom reflection prompt created by the user."""

    __tablename__ = "journal_prompts"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    text: Mapped[str] = mapped_column(String(300, collation="C"))
    position: Mapped[int] = mapped_column(BigInteger, default=0, server_default=sa_text("0"))
    updated_at: Mapped[int] = mapped_column(BigInteger)
    rev: Mapped[int] = mapped_column(BigInteger)
    deleted: Mapped[bool] = mapped_column(Boolean, default=False, server_default=sa_text("false"))

    __table_args__ = (
        Index("ix_journal_prompts_user_rev", "user_id", "rev"),
        Index("ix_journal_prompts_deleted_at", "updated_at", postgresql_where=sa_text("deleted")),
        CheckConstraint("deleted OR char_length(text) >= 1", name="ck_journal_prompts_text"),
    )


class RateLimit(Base):
    """One counter of the rate limits (app/limits.py), shared by every API process.

    ``key`` is a hash of what is counted ("failed sign-ins from this address",
    "requests of this account"), so no email address an attacker tried is
    stored. The table is UNLOGGED: no WAL, so the counting every request does
    costs little and never reaches the backups. Its rows survive restarts and
    deploys, but PostgreSQL empties it after a crash, which only resets the
    counters. Rows past ``expires_at`` are removed (limits.clean_up).
    """

    __tablename__ = "rate_limits"

    key: Mapped[str] = mapped_column(String(64), primary_key=True)
    count: Mapped[int] = mapped_column(Integer)
    # Start of the counting window (ceilings) or of the run of failures.
    window_start: Mapped[int] = mapped_column(BigInteger)
    # Until when the next attempt must wait (failure limits), in ms.
    blocked_until: Mapped[int] = mapped_column(BigInteger)
    # When the row is forgotten.
    expires_at: Mapped[int] = mapped_column(BigInteger)

    __table_args__ = (
        Index("ix_rate_limits_expires_at", "expires_at"),
        {"prefixes": ["UNLOGGED"]},
    )


class Housekeeping(Base):
    """One row: the housekeeping job's last run (app/housekeeping.py).

    Every API process looks at it to decide whether a run is due, so the job
    runs once per interval in all, not once per process. ``removed`` holds the
    counts of the last run (numbers only).
    """

    __tablename__ = "housekeeping"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    last_started_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    last_finished_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    removed: Mapped[dict | None] = mapped_column(JSONB, nullable=True)

    __table_args__ = (CheckConstraint("id = 1", name="ck_housekeeping_one_row"),)


class DatabaseIdentity(Base):
    """One row: which database this is, for the sync (routers/sync.py).

    ``id`` is new whenever the database is restored from a backup
    (deploy/postgres/habits-backup.sh, restore_into), so phones notice that the
    server went back in time. ``after_restore`` tells them what to do then:
    "resend" (restored to the latest moment, e.g. after losing the server: send
    everything) or "discard" (restored to an earlier time on purpose: drop what
    the restore undid, keep only changes never sent).
    """

    __tablename__ = "database_identity"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    after_restore: Mapped[str] = mapped_column(String(10), server_default="resend")

    __table_args__ = (
        CheckConstraint("after_restore IN ('resend', 'discard')", name="ck_database_identity_after_restore"),
    )


# ---------------------------------------------------------------- recent activity

# What an account's activity row records (app/activity.py says how each one
# reads in Settings, "Recent activity").
ACTIVITY_KINDS = (
    "sign_in",  # detail "new": from a device this account never used before
    "sign_in_failed",  # a wrong password for this account; count: how many from that address
    "password_changed",  # detail "settings" or "reset" (an emailed link)
    "reset_requested",  # a password-reset code (once a link) was asked for
    "email_change_requested",  # (the notice email to the current address names the new one)
    "email_changed",  # detail: the new address
    "signed_out",  # detail: the device that was signed out
    "signed_out_others",  # every other device
    "signed_out_everywhere",  # "This wasn't me": every device
    "export",  # detail "json" or "csv"
    "import",  # detail "merge" or "replace"
    "deletion_requested",  # a link from the public deletion page was asked for
    "mcp_connected",  # an OAuth 2.1 AI app connected
    "mcp_key_created",  # a personal access key was created
    "mcp_permissions_changed",  # an AI connection's permissions or name changed
    "mcp_revoked",  # an AI connection or personal access key was revoked
    "plan_changed",  # Pro given or taken away by hand (app/cli.py grant-pro); detail: what it is now
    # A Google Play purchase that started Pro (app/billing/service.py); detail:
    # "pro_monthly", "pro_yearly" (with "_trial" when it starts with the free
    # trial) or "lifetime".
    "purchase",
)


MCP_KINDS = ("oauth", "key")


class Activity(Base):
    """One security event of an account: Settings > "Recent activity".

    Kept ``activity_days`` (90), then removed by the housekeeping job. Part of
    the JSON export. ``device_key`` is a hash of the device's own id (a cookie
    in browsers, an id kept by the phone app) on sign-ins only: it tells a new
    device from a known one (app/activity.py) and is never shown or exported.
    """

    __tablename__ = "activity"

    id: Mapped[int] = mapped_column(BigInteger, Identity(), primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    at: Mapped[int] = mapped_column(BigInteger)
    kind: Mapped[str] = mapped_column(String(30))
    # The device that did it, and its network address.
    device: Mapped[str] = mapped_column(String(100), default="", server_default="")
    platform: Mapped[str] = mapped_column(String(20), default="", server_default="")
    ip: Mapped[str] = mapped_column(String(64), default="", server_default="")
    # Its session, when it was signed in (shown as "this device").
    session_id: Mapped[str | None] = mapped_column(UUID, nullable=True)
    count: Mapped[int] = mapped_column(Integer, default=1, server_default=text("1"))
    detail: Mapped[str] = mapped_column(String(254), default="", server_default="")
    device_key: Mapped[str | None] = mapped_column(String(64), nullable=True)

    __table_args__ = (
        Index("ix_activity_user_at", "user_id", "at"),
        Index("ix_activity_at", "at"),
        CheckConstraint(
            "kind IN (" + ", ".join(f"'{kind}'" for kind in ACTIVITY_KINDS) + ")", name="ck_activity_kind"
        ),
    )


# ---------------------------------------------------------------- monitoring (app/monitor.py, app/watchdog.py)


class MonitorCount(Base):
    """What the API processes counted, per minute: requests, server errors,
    "busy" replies, failed and slowed-down sign-ins (app/monitor.py). The
    watchdog reads the last minutes. UNLOGGED like rate_limits: cheap to
    write, never in the backups, emptied after a crash. No account in it.
    The housekeeping job removes rows older than two days."""

    __tablename__ = "monitor_counts"

    minute: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    name: Mapped[str] = mapped_column(String(30), primary_key=True)
    n: Mapped[int] = mapped_column(Integer)

    __table_args__ = ({"prefixes": ["UNLOGGED"]},)


class ProcessStart(Base):
    """When a part of the server started: each API process, the watchdog,
    PostgreSQL and the backup container (the watchdog records the last two).
    Many starts in a short time mean a part keeps restarting.

    ``instance`` says which start a row belongs to: the API's processes of
    one start share it (app/monitor.py, ``start_instance``), every restart
    has a new one. The watchdog counts instances, not rows."""

    __tablename__ = "process_starts"

    id: Mapped[int] = mapped_column(BigInteger, Identity(), primary_key=True)
    part: Mapped[str] = mapped_column(String(20))
    at: Mapped[int] = mapped_column(BigInteger)
    instance: Mapped[str] = mapped_column(String(64), default="", server_default="")

    __table_args__ = (Index("ix_process_starts_part_at", "part", "at"),)


class Alert(Base):
    """One problem the watchdog watches (app/watchdog.py), by its key ("disk",
    "backup", ...). Open while ``resolved_at`` is null; the owner is told once
    when it opens (``notified_at``) and once when it is fixed."""

    __tablename__ = "alerts"

    key: Mapped[str] = mapped_column(String(40), primary_key=True)
    opened_at: Mapped[int] = mapped_column(BigInteger)
    notified_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    resolved_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    summary: Mapped[str] = mapped_column(Text, default="", server_default="")


class WatchdogRun(Base):
    """One row: the watchdog's last check, for the detailed health check."""

    __tablename__ = "watchdog"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    last_check_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)

    __table_args__ = (CheckConstraint("id = 1", name="ck_watchdog_one_row"),)


class McpConnection(Base):
    """An OAuth 2.1 AI app connection or a revocable Personal Access Key."""

    __tablename__ = "mcp_connections"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    kind: Mapped[str] = mapped_column(String(10))
    name: Mapped[str] = mapped_column(String(60))
    client_id: Mapped[str | None] = mapped_column(String(120), nullable=True)
    token_prefix: Mapped[str] = mapped_column(String(16))
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    refresh_token_hash: Mapped[str | None] = mapped_column(String(64), unique=True, nullable=True)
    expires_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    refresh_expires_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    can_log_habits: Mapped[bool] = mapped_column(Boolean, default=True, server_default=text("true"))
    can_write_habits: Mapped[bool] = mapped_column(Boolean, default=True, server_default=text("true"))
    can_read_journal: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    can_write_journal: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    can_archive_habits: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    created_at: Mapped[int] = mapped_column(BigInteger)
    last_used_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    last_ip: Mapped[str] = mapped_column(String(64), default="", server_default="")
    revoked_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)

    __table_args__ = (
        Index("ix_mcp_connections_user", "user_id", "created_at"),
        Index(
            "ix_mcp_connections_revoked_at",
            "revoked_at",
            postgresql_where=text("revoked_at IS NOT NULL"),
        ),
        CheckConstraint("kind IN ('oauth', 'key')", name="ck_mcp_connections_kind"),
        CheckConstraint("char_length(name) >= 1", name="ck_mcp_connections_name"),
    )


class OAuthClient(Base):
    """RFC 7591 Dynamic Client Registration client stored in PostgreSQL."""

    __tablename__ = "oauth_clients"

    client_id: Mapped[str] = mapped_column(String(120), primary_key=True)
    client_name: Mapped[str] = mapped_column(String(100))
    redirect_uris: Mapped[list[str]] = mapped_column(JSONB)
    created_at: Mapped[int] = mapped_column(BigInteger)
    last_used_at: Mapped[int] = mapped_column(BigInteger)
    created_ip: Mapped[str] = mapped_column(String(64), default="", server_default="")


class OAuthCode(Base):
    """5-minute single-use PKCE S256 authorization code."""

    __tablename__ = "oauth_codes"

    code_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    client_id: Mapped[str] = mapped_column(String(120))
    redirect_uri: Mapped[str] = mapped_column(String(500))
    code_challenge: Mapped[str] = mapped_column(String(128))
    code_challenge_method: Mapped[str] = mapped_column(String(10))
    connection_name: Mapped[str] = mapped_column(String(60))
    permissions: Mapped[dict] = mapped_column(JSONB)
    created_at: Mapped[int] = mapped_column(BigInteger)
    expires_at: Mapped[int] = mapped_column(BigInteger)
    used_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)

    __table_args__ = (
        Index("ix_oauth_codes_user", "user_id"),
        Index("ix_oauth_codes_expires", "expires_at"),
        CheckConstraint("code_challenge_method = 'S256'", name="ck_oauth_codes_method"),
    )


# ---------------------------------------------------------------- Google Play purchases (app/billing/)

# The products sold (docs/plans/pricing-and-guest/DECISIONS.md, T2): a
# subscription with two base plans, and a one-time purchase.
PLAY_PRO = "habitspen_pro"
PLAY_LIFETIME = "habitspen_lifetime"
PLAY_BASE_PLANS = ("monthly", "yearly")
# What a purchase is now, from what Google Play says (app/billing/play.py):
# - active: paid (or in its free trial) and renewing; a Lifetime purchase that
#   is paid for.
# - in_grace: a renewal payment failed, Google retries, and the buyer keeps Pro.
# - on_hold, paused: no Pro until the payment is fixed or the pause ends.
# - canceled_active: won't renew, Pro lasts until ``expires_at``.
# - expired, refunded, revoked: over (refunded / revoked: Google gave the money
#   back or took the purchase away).
# - pending: waiting for the payment (cash at a shop, for one); no Pro yet.
PLAY_STATES = (
    "active",
    "in_grace",
    "on_hold",
    "paused",
    "canceled_active",
    "expired",
    "refunded",
    "revoked",
    "pending",
)


class PlayPurchase(Base):
    """One Google Play purchase, bound to exactly one account.

    The purchase token is kept so the server can ask Google again (renewals,
    cancellations, refunds); it is never logged, exported or returned. It is
    found by its SHA-256 (``token_hash``), unique across all accounts: a token
    belongs to one account only. ``expires_at`` is when the paid (or trial)
    period ends, in ms; null for Lifetime.
    """

    __tablename__ = "play_purchases"

    id: Mapped[str] = mapped_column(UUID, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    product_id: Mapped[str] = mapped_column(String(40))
    base_plan: Mapped[str] = mapped_column(String(20), default="", server_default="")
    kind: Mapped[str] = mapped_column(String(20))
    purchase_token: Mapped[str] = mapped_column(Text)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    order_id: Mapped[str] = mapped_column(String(100), default="", server_default="")
    state: Mapped[str] = mapped_column(String(20))
    expires_at: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    auto_renewing: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    in_trial: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    # Google refunds a purchase nobody acknowledged within 3 days.
    acknowledged: Mapped[bool] = mapped_column(Boolean, default=False, server_default=text("false"))
    # When the server last asked Google about it and saved what it said.
    last_checked_at: Mapped[int] = mapped_column(BigInteger)
    created_at: Mapped[int] = mapped_column(BigInteger)

    __table_args__ = (
        Index("ix_play_purchases_user", "user_id", "created_at"),
        CheckConstraint(
            f"(product_id = '{PLAY_PRO}' AND kind = 'subscription' AND base_plan IN ('monthly', 'yearly'))"
            f" OR (product_id = '{PLAY_LIFETIME}' AND kind = 'one_time' AND base_plan = '')",
            name="ck_play_purchases_product",
        ),
        CheckConstraint(
            "state IN (" + ", ".join(f"'{s}'" for s in PLAY_STATES) + ")", name="ck_play_purchases_state"
        ),
        CheckConstraint("char_length(token_hash) = 64", name="ck_play_purchases_token_hash"),
    )


class BillingSecret(Base):
    """One row: the server's own secret for the Google Play account tag
    (app/billing/service.py, ``account_tag``), made once by migration 0019.

    The app passes the tag to Google Play when someone buys, and the server
    accepts a purchase only for the account whose tag it carries. Every
    purchase keeps the tag made with this secret, so it never changes; it
    lives in the database so it travels with the accounts it belongs to
    (backups, restores) and needs no setting of its own.
    """

    __tablename__ = "billing_secret"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    account_tag_key: Mapped[str] = mapped_column(String(64))

    __table_args__ = (
        CheckConstraint("id = 1", name="ck_billing_secret_one_row"),
        CheckConstraint("account_tag_key ~ '^[0-9a-f]{64}$'", name="ck_billing_secret_key"),
    )
