// Starts the web app for development, choosing which backend it talks to.
//
//   pnpm dev        local: starts the local PostgreSQL (in Docker, through
//                      ../../backend/devdb.py) and the FastAPI backend from
//                      ../../backend (Python) on 127.0.0.1:8000, waits for it,
//                      then starts the web app pointed at it. If a backend is
//                      already answering on :8000 it is reused. Docker Desktop
//                      must be running and uv installed. The backend's Python
//                      packages are installed exactly as backend/uv.lock lists them.
//   pnpm dev:live   live: the web app talks to the production server.
//                      Every change you make is made to your REAL data, and a
//                      "Live data" badge stays on screen to remind you.
//
// Anything after the mode is passed to `next dev`, e.g.
//   pnpm dev --port 3005
//
// The browser never talks to the backend directly: next.config.ts forwards
// /api/* to API_URL, so the sign-in cookie stays on one site in both modes.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const LIVE_URL = "https://web.habitspen.com";
const LOCAL_URL = "http://127.0.0.1:8000";

const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const backend = path.resolve(web, "../../backend");
const python = path.join(
  backend,
  ".venv",
  process.platform === "win32" ? "Scripts/python.exe" : "bin/python",
);
const nextBin = path.join(web, "node_modules/next/dist/bin/next");

const [mode = "local", ...nextArgs] = process.argv.slice(2);
if (mode !== "local" && mode !== "live") {
  console.error(`Unknown mode "${mode}". Use "local" or "live".`);
  process.exit(1);
}

const children = [];

/** Pipes a child's output to ours with a short label, so the two logs are told apart. */
function label(stream, tag, out) {
  let rest = "";
  stream.on("data", (chunk) => {
    const lines = (rest + chunk.toString()).split(/\r?\n/);
    rest = lines.pop();
    for (const line of lines) out.write(`${tag} ${line}\n`);
  });
}

function stopAll() {
  for (const child of children) {
    if (child.exitCode !== null) continue;
    // uvicorn --reload and next both start their own children: stop the whole tree.
    if (process.platform === "win32")
      spawnSync("taskkill", ["/PID", String(child.pid), "/T", "/F"], {
        stdio: "ignore",
      });
    else child.kill("SIGTERM");
  }
}
for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, () => {
    stopAll();
    process.exit(0);
  });
}

async function healthy(url, timeoutMs = 2000) {
  try {
    const response = await fetch(`${url}/api/health`, {
      signal: AbortSignal.timeout(timeoutMs),
    });
    return response.ok;
  } catch {
    return false;
  }
}

/** Runs the backend's Python in our terminal, so its messages show as they are. */
function runPython(args) {
  return spawnSync(python, args, { cwd: backend, stdio: "inherit" }).status;
}

/**
 * Makes ../../backend/.venv hold exactly the packages in uv.lock, creating it
 * the first time. When nothing changed this takes a few milliseconds.
 * --locked: if pyproject.toml and uv.lock disagree, stop rather than pick new
 * versions.
 */
function syncPythonPackages() {
  const result = spawnSync("uv", ["sync", "--locked", "--quiet"], {
    cwd: backend,
    stdio: "inherit",
  });
  if (result.error?.code === "ENOENT") {
    console.error(
      [
        "[dev] uv (the backend's package manager) is not installed. Once:",
        "        winget install --id astral-sh.uv -e",
        "      Then open a new terminal and run pnpm dev again.",
        "      Or use the live server instead: pnpm dev:live",
      ].join("\n"),
    );
    process.exit(1);
  }
  if (result.status !== 0) {
    console.error(
      "[dev] Installing the backend's Python packages failed (see above). From the backend folder: uv sync --locked",
    );
    process.exit(1);
  }
}

async function startLocalBackend() {
  if (await healthy(LOCAL_URL)) {
    console.log(`[dev] Using the backend already running at ${LOCAL_URL}.`);
    return;
  }
  // A backend update can bring new or newer Python packages.
  syncPythonPackages();
  if (!fs.existsSync(python)) {
    console.error(`[dev] uv did not create ${python}.`);
    process.exit(1);
  }
  // The local PostgreSQL in Docker (backend/compose.dev.yml). It explains
  // itself if Docker Desktop is missing or stopped, brings the tables up to
  // date (the backend never does that itself), and says how to create your
  // account while the database has none.
  if (runPython(["devdb.py", "start"]) !== 0) process.exit(1);
  console.log(
    "[dev] Starting the backend (Python, reloads when its code changes)...",
  );
  const api = spawn(
    python,
    [
      "-m",
      "uvicorn",
      "app.main:app",
      "--host",
      "127.0.0.1",
      "--port",
      "8000",
      "--reload",
    ],
    {
      cwd: backend,
      stdio: ["ignore", "pipe", "pipe"],
    },
  );
  children.push(api);
  label(api.stdout, "[api]", process.stdout);
  label(api.stderr, "[api]", process.stderr);
  api.on("exit", (code) => {
    console.error(`[dev] The backend stopped (exit code ${code}).`);
    stopAll();
    process.exit(code ?? 1);
  });
  for (let waited = 0; waited < 60_000; waited += 500) {
    if (await healthy(LOCAL_URL)) return;
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  console.error("[dev] The backend did not answer within a minute.");
  stopAll();
  process.exit(1);
}

let apiUrl = LOCAL_URL;
if (mode === "local") {
  await startLocalBackend();
  console.log(
    `[dev] Backend ready at ${LOCAL_URL} (data: the local PostgreSQL in Docker).`,
  );
} else {
  apiUrl = LIVE_URL;
  if (!(await healthy(LIVE_URL, 8000)))
    console.warn(`[dev] Warning: ${LIVE_URL} is not answering right now.`);
  console.log(
    [
      "",
      "[dev] ============================================================",
      `[dev]  LIVE DATA: the web app talks to ${LIVE_URL}.`,
      "[dev]  Ticking, editing and deleting change your real history.",
      "[dev] ============================================================",
      "",
    ].join("\n"),
  );
}

const nextDev = spawn(process.execPath, [nextBin, "dev", ...nextArgs], {
  cwd: web,
  stdio: "inherit",
  env: { ...process.env, API_URL: apiUrl, NEXT_PUBLIC_DATA_SOURCE: mode },
});
children.push(nextDev);
nextDev.on("exit", (code) => {
  stopAll();
  process.exit(code ?? 0);
});
