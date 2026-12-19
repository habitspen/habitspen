from functools import lru_cache
from pathlib import Path
from typing import Literal

from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    """Runtime settings. Override any of them with HABITS_<NAME> env vars or backend/.env."""

    model_config = SettingsConfigDict(
        env_file=str(BACKEND_DIR / ".env"), env_prefix="HABITS_", extra="ignore"
    )

    # The PostgreSQL database (SQLAlchemy URLs, psycopg driver), one login per
    # job (app/db_roles.py). The defaults are the local development server
    # from compose.dev.yml, whose passwords are the role names; production
    # sets its own from the server's .env (deploy/docker-compose.yml).
    # - The API: habits_app, which sees only the signed-in account's rows.
    database_url: str = "postgresql+psycopg://habits_app:habits_app@127.0.0.1:23174/habits"
    # - The housekeeping job (app/housekeeping.py): habits_housekeeping.
    housekeeping_database_url: str = (
        "postgresql+psycopg://habits_housekeeping:habits_housekeeping@127.0.0.1:23174/habits"
    )
    # - Migrations and the one-time SQLite copy: habits_owner. Only the
    #   deploy's one-off containers have it, never the API.
    owner_database_url: str = "postgresql+psycopg://habits_owner:habits_owner@127.0.0.1:23174/habits"

    # A device stays signed in this many days after it was last used.
    session_days: int = 14
    # Maximum number of simultaneously signed-in devices per account.
    max_devices: int = 16
    # Must be true in production so the browser only sends the cookie over HTTPS.
    cookie_secure: bool = False
    # The interactive API docs (/api/docs) and the API description
    # (/api/openapi.json). On for development; the production image switches
    # them off (HABITS_API_DOCS=false in backend/Dockerfile), so the list of
    # every route isn't public. The tests build the description in-process.
    api_docs: bool = True

    # Per-account limits (app/services/store.py), the same for every account:
    # Habits Pen has no paid tiers. The apps check the same numbers before
    # saving (frontends/mobile/lib/data/repository.dart). Self-hosted instances
    # can adjust any of these via HABITS_<NAME> env vars.
    # Active habits exclude archived/deleted habits; max_habits includes
    # archived ones (512 active + 512 archived).
    max_active_habits: int = 512
    max_habits: int = 1024
    max_categories: int = 128
    # Groups: named parts of the habit list (migration 0024).
    max_groups: int = 128
    # Habit-days logged in total. Sized for the server's memory: a full
    # account's JSON export is held in memory while it is made (owner, 16 Dec
    # 2026: 2,000,000 made a 373 MB export, more than the API's 768 MB).
    max_entries: int = 365_000
    max_journals: int = 32
    max_journal_entries_per_day: int = 128
    max_journal_entries: int = 50_000
    max_journal_prompts: int = 100

    # Hosted MCP & OAuth 2.1 (M2). Set HABITS_MCP_ENABLED=false to disable AI/MCP.
    mcp_enabled: bool = True
    max_mcp_connections: int = 20
    mcp_access_token_minutes: int = 60
    mcp_refresh_token_days: int = 30
    oauth_code_minutes: int = 5
    oauth_registers_per_address_per_day: int = 20
    max_oauth_clients: int = 5_000

    # The general per-account ceiling (app/limits.py): requests per minute, and
    # how many of them may be statistics or exports. About twice what the web
    # app's browser test asks for while it clicks through every screen in a
    # minute (deploy/README.md, "Rate limits").
    account_requests_per_minute: int = 1200
    account_heavy_requests_per_minute: int = 300
    imports_per_account_per_minute: int = 6
    max_import_bytes: int = 16 * 1024 * 1024
    # Seconds of computing statistics and exports per account per minute (answers from the
    # cache are free). A normal account uses a small fraction of this.
    account_stats_seconds_per_minute: int = 20

    # Every database statement of the API is cancelled after this long; the
    # caller gets 503 "busy". Migrations and the one-time copy have no limit.
    statement_timeout_ms: int = 10_000
    # A transaction left open and idle this long is ended by PostgreSQL.
    idle_in_transaction_timeout_ms: int = 30_000

    # ------------------------------------------------------------ housekeeping (app/housekeeping.py)
    # Deleted things keep a blank deletion marker (ids, dates, times) so other
    # devices learn of the deletion; markers older than this are removed. A
    # phone that hasn't synced for longer starts fresh at its next sync.
    deleted_retention_days: int = 90
    # How often the housekeeping job runs (one run at a time across every API
    # process). 0 = never by itself; `python -m app.cli housekeeping` runs it once.
    housekeeping_every_minutes: int = 60

    # The oldest app versions the server still serves ("4.0.0" for Android,
    # "2.0.0" for web: the open-source release with unified import/export and
    # no paid tiers). Older apps get 426 "Update required" (app/versions.py).
    # Raise the one in code together with a change older apps can't handle;
    # override with HABITS_MIN_ANDROID_VERSION / HABITS_MIN_WEB_VERSION if ever needed.
    min_android_version: str = "4.0.0"
    min_web_version: str = "2.0.0"

    # ------------------------------------------------------------ accounts
    # Anyone may create an account (routers/account.py). Set to false to close
    # sign-up without a new release; existing accounts keep working.
    signup_open: bool = True
    # The web app's address. Every link in an email starts with it.
    public_url: str = "http://localhost:3000"
    # How long a link in an email works.
    verify_link_hours: int = 24
    # A password reset: "Forgot password?" emails a 6-digit code (the owner's
    # choice, 24 November 2026), which works for reset_code_minutes and stops
    # working after reset_code_tries wrong ones. The right code is swapped for
    # a reset link's secret, kept by the app, which works for reset_link_minutes.
    reset_code_minutes: int = 15
    reset_code_tries: int = 5
    reset_link_minutes: int = 30
    email_change_link_hours: int = 24
    delete_link_minutes: int = 60
    # An account whose address was never confirmed is removed this many days
    # after its sign-up.
    unverified_account_days: int = 7

    # ------------------------------------------------------------ keeping email from misuse (app/email_guard.py)
    # The provider's daily allowance, shared out (the owner's choice for
    # Resend's free plan: 100 a day). Days run from 00:00 UTC, as Resend's do.
    # - Emails a stranger can make the server send: sign-up confirmations,
    #   "send the confirmation again", and email-change confirmations.
    signup_emails_per_day: int = 60
    # - Every email together. What sign-ups can't use (40) stays for people who
    #   already have an account: password resets, deletion links, security
    #   emails. Security emails about something already done are never held back.
    emails_per_day: int = 100
    # Per internet address (an IPv6 /64), per day: sign-ups (8, the owner's
    # choice on 25 November 2026; 20 before), and requests for the confirmation
    # email again.
    signups_per_address_per_day: int = 8
    resends_per_address_per_day: int = 20
    # Emails one address can be sent per day, whoever asks (the security
    # emails about something already done aren't counted).
    emails_to_address_per_day: int = 8
    # Email-address changes per account.
    email_changes_per_day: int = 8
    email_changes_per_month: int = 32
    # "I didn't sign up" (from a confirmation email): the address gets no
    # sign-up or email-change emails for this many days.
    refused_signup_block_days: int = 30

    # ------------------------------------------------------------ email (app/mail.py)
    # "folder": every email is written as a file to mail_folder (development
    # and tests). "smtp": sent through the provider below (production).
    # "off": nothing can be sent, so sign-up, password reset, email change and
    # the deletion page say email isn't set up yet; the production image starts
    # with this until the server's .env names a provider.
    mail_provider: Literal["off", "folder", "smtp"] = "folder"
    mail_folder: str = str(BACKEND_DIR / "mail")
    mail_from: str = "Habits Pen <noreply@habitspen.com>"
    smtp_host: str = ""
    # 465: TLS from the start ("ssl"); 587: STARTTLS ("starttls").
    smtp_port: int = 465
    smtp_security: Literal["ssl", "starttls"] = "ssl"
    smtp_username: str = ""
    smtp_password: str = ""

    # ------------------------------------------------------------ recent activity (app/activity.py)
    # Each account's security activity (sign-ins, failed sign-ins, password
    # and email changes, sign-outs, exports, deletion requests) is kept this
    # long, then removed by the housekeeping job (the owner's choice: 90 days).
    activity_days: int = 90
    # A "This wasn't me" link from a security email works this long. It can
    # only sign every device out and send a reset code, never set a password.
    not_me_link_days: int = 7

    # ------------------------------------------------------------ monitoring
    # Log lines (app/logs.py): "json", one JSON object per line (production,
    # set in backend/Dockerfile), or "text", readable lines (development).
    log_format: Literal["json", "text"] = "text"
    # Error tracking with Sentry (app/errortracking.py). Empty: off. Reports
    # are scrubbed before they leave the server.
    sentry_dsn: str = ""
    sentry_environment: str = "production"
    # The running version (the image tag, a commit id), for Sentry.
    release: str = ""
    # How often each API process writes what it counted (requests, errors,
    # failed sign-ins) to PostgreSQL for the watchdog. 0 = never by itself
    # (the tests call app.monitor.flush()).
    monitor_flush_seconds: int = 10
    # The folder where the backup container writes backup.json and
    # restore-check.json (~/habit-tracker/backup/status on the server, mounted
    # read-only). Its disk is the one the database lives on, so free space is
    # measured there. Empty: not available (development).
    status_dir: str = ""

    # ------------------------------------------------------------ the watchdog (app/watchdog.py)
    # Its own login: it reads what the API counted and the job's last run,
    # and keeps the alerts' state. Nothing of any account.
    watchdog_database_url: str = "postgresql+psycopg://habits_watchdog:habits_watchdog@127.0.0.1:23174/habits"
    watchdog_every_seconds: int = 60
    # The parts it asks directly each minute ("" = don't).
    watchdog_api_url: str = ""
    watchdog_web_url: str = ""
    # Where alerts go (the owner's choice: a Discord channel and email). Each
    # is off while empty. The webhook's address is its secret: anyone who has
    # it can post in that channel (Discord: channel settings > Integrations >
    # Webhooks).
    alert_email: str = ""
    discord_webhook_url: str = ""
    # When to alert. Server errors: at least alert_errors in 10 minutes, and
    # at least alert_error_percent of the requests.
    alert_errors: int = 10
    alert_error_percent: float = 5.0
    alert_disk_percent: float = 80.0
    alert_backup_hours: float = 26.0
    # Failed and slowed-down sign-ins, all accounts together, in 10 minutes.
    alert_failed_sign_ins: int = 30
    # Starts of one part (a container, or an API process) within
    # alert_restart_minutes.
    alert_restarts: int = 3
    alert_restart_minutes: int = 15
    # The clean-up job hasn't finished a run for this long (it runs hourly).
    alert_housekeeping_hours: float = 3.0


@lru_cache
def get_settings() -> Settings:
    return Settings()
