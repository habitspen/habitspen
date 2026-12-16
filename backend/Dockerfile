# The API server. Build from the backend folder:  docker build -t habits-api backend
#
# Base images are pinned by digest (the tag is for people; the digest is what
# is used), so a build always starts from exactly the same files. Dependabot
# proposes newer ones once a month (.github/dependabot.yml).

# uv, only to install the packages; it isn't in the final image.
FROM ghcr.io/astral-sh/uv:0.13.9@sha256:d3b601f0c7b118bc1753febf7c41cc80981df678445e0254284eecf84db79a7d AS uv

FROM python:3.14-slim@sha256:9aaa474097d094040649f2162a627c0049b408f52138d980916788d80f04802f

# MALLOC_ARENA_MAX: the server answers requests in many threads; without it
# the C allocator keeps a memory pool per thread after heavy requests.
# HABITS_API_DOCS: no /api/docs or /api/openapi.json in production.
# HABITS_MAIL_PROVIDER: no email until the server's .env names a provider
# (deploy/docker-compose.yml passes it on); until then sign-up and the
# emailed links say email isn't set up yet (app/mail.py).
# HABITS_LOG_FORMAT: one JSON object per log line, with the request id (app/logs.py).
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    MALLOC_ARENA_MAX=2 \
    HABITS_API_DOCS=false \
    HABITS_MAIL_PROVIDER=off \
    HABITS_LOG_FORMAT=json \
    PATH=/app/.venv/bin:$PATH

WORKDIR /app

# Security fixes Debian has published since the base image was built: the
# pinned base would otherwise keep them out until its next update, and the CI
# scan fails on any fixable high or critical issue. Packages come from
# Debian's signed archive. OS_UPDATES: CI passes the date, so this layer is
# redone once a day and reused from the cache otherwise.
# pip goes: nothing installs anything at run time (uv did it at build time),
# and its bundled copies of other packages are just more to patch.
ARG OS_UPDATES=
RUN echo "OS updates: ${OS_UPDATES:-cached}" \
    && apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && python -m pip uninstall --yes --quiet pip

# Exactly the packages in uv.lock, checked against their hashes, without the
# test tools. --locked fails the build if uv.lock doesn't match
# pyproject.toml. This layer is reused until one of the two files changes.
# The code itself isn't installed: it runs from /app.
COPY pyproject.toml uv.lock .python-version ./
RUN --mount=from=uv,source=/uv,target=/bin/uv \
    UV_PYTHON_DOWNLOADS=never UV_COMPILE_BYTECODE=1 UV_LINK_MODE=copy UV_NO_CACHE=1 \
    uv sync --locked --no-dev

COPY alembic.ini ./
COPY alembic ./alembic
COPY app ./app

# The database is PostgreSQL, reached through HABITS_DATABASE_URL; the
# container itself keeps no data.
RUN useradd --system --uid 10001 --no-create-home app
USER app

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --start-interval=1s --retries=3 \
    CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/api/health', timeout=4)"]

# --proxy-headers: behind nginx, take the visitor's address from X-Forwarded-For
# (used by the sign-in limits and the device list), but only when the request
# comes from an address in FORWARDED_ALLOW_IPS: nginx's, set in
# deploy/docker-compose.yml. Without it, only 127.0.0.1 is believed. The number
# of processes is WEB_CONCURRENCY (one if unset). Only publish this port to the
# local machine, never to the internet. --log-config: uvicorn's own lines
# (starting, a process replaced) as JSON too; requests are logged by the app
# (app/observe.py), so uvicorn's access log is off. The same image runs the
# watchdog (deploy/docker-compose.yml: python -m app.watchdog run).
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--proxy-headers", "--limit-concurrency", "120", "--timeout-keep-alive", "5", "--log-config", "app/uvicorn-log.json"]
