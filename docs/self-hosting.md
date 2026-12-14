# Self-Hosting Habits Pen

You can run your own private Habits Pen instance on any Linux server or home lab with Docker Compose.

## 1. Configure Environment

Copy `.env.example` to `.env` and fill in strong random values for `POSTGRES_PASSWORD` and `HABITS_SECRET_KEY`:

```bash
cp .env.example .env
```

Set `HABITS_PUBLIC_URL` to the HTTPS URL where your instance will be reachable (for example, `https://habits.example.com`).

## 2. Start Services & Run Migrations

```bash
docker compose -f docker-compose.selfhost.yml up -d --build
docker compose -f docker-compose.selfhost.yml exec api uv run alembic upgrade head
```

Place an HTTPS reverse proxy (such as Caddy, Traefik, or nginx) in front of the `web` (`3000`) and `api` (`8000`, routing `/api/*`, `/mcp`, and `/.well-known/oauth-*`) containers.

## 3. Connect the Android App

1. Open the Habits Pen Android app and tap **Log in / Sign up**.
2. Expand **Self-hosted server** at the bottom of the form.
3. Enter your HTTPS server URL (for example, `https://habits.example.com`) and sign in or create an account.

Release builds of the Android app require `https://` for self-hosted servers to protect your credentials and habit data in transit.
