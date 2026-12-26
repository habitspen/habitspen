"""The load test: a realistic mix of visits against a copy of the production stack.

    backend/.venv/Scripts/python scripts/test_load.py [--skip-build] [--keep] [--no-start]
                                                      [--levels 1,2,4] [--seconds 60]

Never against the live site: scripts/launch_stack.py makes the copy on this
PC (the production compose file and nginx files on a throwaway server held to
two CPU cores and 8 GB, like the VPS, with 1,000 seeded accounts), and k6
(scripts/load/visits.js, a pinned image from scripts/images/Dockerfile) visits
it from 500 addresses, outside the server's cores. On a PC with fewer than 12
CPUs the visitors have fewer cores (launch_stack.py), so compare figures only
with runs on the same PC.

The mix (one visit = one person opening an app): phone syncs 55%, web app
opened with two habits logged 35%, the phone's Settings 6%, a new phone's
first sync 2%, sign-in and sign-out 2%. Each level runs a fixed number of
visits per second for --seconds, more at each level, until the server
degrades: the slowest 5% of requests take over a second, more than 1% of
requests fail (server errors, refusals, timeouts), or k6 can't start 2% of
the visits on time. Then a series of sign-ins alone (each is a full password
check, the costliest request) finds how many a second the server takes.

Prints a table per level (requests a second, the median and the slowest 5%,
per kind of request, errors, the server's CPU and the containers' memory)
and saves it all to habits-launch/load-report.json in the temp folder. Takes
about 30 minutes, most of it the levels. --keep leaves the stack running
(remove it with: launch_stack.py down); --no-start uses a stack left running.
"""

import argparse
import json
import statistics
import sys
import threading
import time
from pathlib import Path

import launch_stack as stack
from tool_images import tool_image

ROOT = Path(__file__).resolve().parent.parent
LEVELS = [1, 2, 4, 6, 8, 10, 13, 16, 20, 25, 30, 36]
SIGN_IN_LEVELS = [2, 4, 6, 8, 10, 13, 16]
KINDS = ["sync", "page", "log", "refetch", "settings", "first_sync", "sign_in"]
SLOW_P95_MS, MAX_FAILED, MAX_DROPPED = 1000, 0.01, 0.02


class ServerStats:
    """Samples the server (the whole of its two cores) and each container's
    memory while a level runs; keeps the averages and the highest values."""

    def __init__(self) -> None:
        self.cpu: list[float] = []
        self.memory: dict[str, float] = {}
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def _run(self) -> None:
        while not self._stop.is_set():
            whole = stack.run("docker", "stats", "--no-stream", "--format", "{{.CPUPerc}}", stack.SERVER,
                              check=False).stdout.strip().rstrip("%")
            if whole:
                self.cpu.append(float(whole))
            inside = stack.as_root("docker stats --no-stream --format '{{.Name}} {{.MemUsage}}'", check=False).stdout
            for line in inside.splitlines():
                name, used = line.split(" ", 1)
                amount = used.split("/")[0].strip()
                mb = float(amount[:-3]) * {"KiB": 1 / 1024, "MiB": 1, "GiB": 1024}.get(amount[-3:], 1)
                short = name.removeprefix("habit-tracker-").removesuffix("-1").removesuffix("-blue").removesuffix("-green")
                self.memory[short] = max(self.memory.get(short, 0), round(mb))
            self._stop.wait(3)

    def __enter__(self):
        self._thread.start()
        return self

    def __exit__(self, *_):
        self._stop.set()
        self._thread.join()

    def report(self) -> dict:
        return {"server_cpu_percent_of_200": {"average": round(statistics.mean(self.cpu)) if self.cpu else None,
                                              "highest": round(max(self.cpu)) if self.cpu else None},
                "memory_highest_mb": dict(sorted(self.memory.items()))}


def k6(rate: float, seconds: int, mode: str) -> dict:
    """One level: k6 at ``rate`` visits a second; its summary, condensed."""
    name = f"k6-{mode}-{rate}.json"
    ranges = ",".join(f"10.77.{block}.1-10.77.{block}.250" for block in (1, 2))
    result = stack.run(
        "docker", "run", "--rm", "--network", f"container:{stack.LOADGEN}", "--cpuset-cpus", stack.client_cpus(),
        "-v", f"{stack.SCRATCH}:/load", "-v", f"{ROOT / 'scripts' / 'load'}:/k6:ro",
        "-e", f"RATE={rate}", "-e", f"DURATION={seconds}s", "-e", f"SERVER={stack.SERVER_IP}", "-e", f"MODE={mode}",
        "-e", f"PHONE_VERSION={stack.PHONE_VERSION}", "-e", f"WEB_VERSION={stack.WEB_VERSION}",
        tool_image("k6"), "run", "--quiet", "--no-color", "--local-ips", ranges,
        "--summary-export", f"/load/{name}", "/k6/visits.js", check=False)
    path = stack.SCRATCH / name
    if not path.exists():
        print(result.stdout[-3000:], result.stderr[-3000:])
        raise SystemExit("k6 wrote no summary")
    metrics = json.loads(path.read_text(encoding="utf-8"))["metrics"]

    def value(metric: str, key: str, default=0):
        return metrics.get(metric, {}).get(key, default)

    requests = value("http_reqs", "count")
    failed = value("server_errors_5xx", "count") + value("refused_429", "count") + value("other_errors", "count")
    visits = value("iterations", "count")
    dropped = value("dropped_iterations", "count")
    per_kind = {}
    for kind in KINDS:
        trend = metrics.get(f"http_req_duration{{kind:{kind}}}", {})
        if trend.get("max"):
            per_kind[kind] = {"median_ms": round(trend["med"]), "p95_ms": round(trend["p(95)"])}
    duration = metrics.get("http_req_duration", {})
    return {
        "visits_per_second_asked": rate,
        "visits_done": visits,
        "visits_dropped": dropped,
        "requests": requests,
        "requests_per_second": round(value("http_reqs", "rate"), 1),
        "median_ms": round(duration.get("med", 0)),
        "p95_ms": round(duration.get("p(95)", 0)),
        "p99_ms": round(duration.get("p(99)", 0)),
        "max_ms": round(duration.get("max", 0)),
        "errors": {"5xx": value("server_errors_5xx", "count"), "429": value("refused_429", "count"),
                   "other": value("other_errors", "count")},
        "failed_share": round(failed / requests, 4) if requests else 0,
        "per_kind": per_kind,
    }


def degraded(level: dict) -> str | None:
    asked = level["visits_done"] + level["visits_dropped"]
    if level["p95_ms"] > SLOW_P95_MS:
        return f"the slowest 5% took over {SLOW_P95_MS} ms ({level['p95_ms']} ms)"
    if level["failed_share"] > MAX_FAILED:
        return f"{level['failed_share']:.1%} of the requests failed"
    if asked and level["visits_dropped"] / asked > MAX_DROPPED:
        return f"{level['visits_dropped']} of {asked} visits couldn't start on time"
    return None


def series(levels: list[float], seconds: int, mode: str) -> tuple[list[dict], str | None]:
    done: list[dict] = []
    for rate in levels:
        stack.say(f"{mode}: {rate} visits a second for {seconds} s")
        stack.psql("DELETE FROM rate_limits")  # each level on its own, not after the previous one
        with ServerStats() as stats:
            level = k6(rate, seconds, mode)
        level.update(stats.report())
        reason = degraded(level)
        level["degraded"] = reason
        done.append(level)
        print(json.dumps(level, indent=1))
        if reason:
            return done, f"{rate} visits a second: {reason}"
        time.sleep(15)  # let the server settle
    return done, None


def table(levels: list[dict]) -> str:
    lines = ["visits/s  requests/s  median  p95     p99     errors(5xx/429/other)  server CPU avg/max  api MB  db MB"]
    for level in levels:
        cpu = level["server_cpu_percent_of_200"]
        memory = level["memory_highest_mb"]
        errors = level["errors"]
        lines.append(
            f"{level['visits_per_second_asked']:<9} {level['requests_per_second']:<11} {level['median_ms']:<7} "
            f"{level['p95_ms']:<7} {level['p99_ms']:<7} {errors['5xx']}/{errors['429']}/{errors['other']:<18} "
            f"{cpu['average']}/{cpu['highest']:<16} {memory.get('api', '?'):<7} {memory.get('postgres', '?')}")
    return "\n".join(lines)


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--skip-build", action="store_true", help="reuse the images of an earlier run")
    parser.add_argument("--keep", action="store_true", help="leave the stack running afterwards")
    parser.add_argument("--no-start", action="store_true", help="use the stack left running by --keep")
    parser.add_argument("--levels", help="visits a second, comma-separated (default: " + ",".join(map(str, LEVELS)) + ")")
    parser.add_argument("--sign-in-levels", help="sign-ins a second (default: " + ",".join(map(str, SIGN_IN_LEVELS)) + ")")
    parser.add_argument("--seconds", type=int, default=60)
    options = parser.parse_args()
    levels = [float(x) for x in options.levels.split(",")] if options.levels else LEVELS
    sign_in_levels = ([float(x) for x in options.sign_in_levels.split(",")] if options.sign_in_levels
                      else SIGN_IN_LEVELS)
    started = time.time()
    stack.run("docker", "pull", "-q", tool_image("k6"))
    try:
        if not options.no_start:
            stack.up(options.skip_build)
            stack.say("Letting the new stack settle (first base backup, first clean-up) for 2 minutes")
            time.sleep(120)
        mix, mix_end = series(levels, options.seconds, "mix")
        sign_ins, sign_in_end = series(sign_in_levels, max(30, options.seconds // 2), "signin")
        stack.say("Afterwards")
        restarts = stack.as_root("docker ps -a --format '{{.Names}} {{.Status}}'").stdout
        kills = stack.as_root("for c in $(docker ps -q); do docker inspect -f '{{.Name}} {{.State.OOMKilled}}"
                              " {{.RestartCount}}' $c; done").stdout
        print(restarts)
        print(kills)
        api_errors = stack.compose("logs --no-log-prefix api-blue 2>&1 | grep -c '\"level\": \"error\"' || true",
                                   check=False).stdout.strip()
    finally:
        if not options.keep:
            stack.down()
    report = {"mix": mix, "mix_degraded_at": mix_end, "sign_ins": sign_ins, "sign_ins_degraded_at": sign_in_end,
              "containers": restarts, "killed_or_restarted": kills, "api_error_lines": api_errors}
    path = stack.SCRATCH / "load-report.json"
    path.write_text(json.dumps(report, indent=2), encoding="utf-8")
    stack.say(f"The mix (degraded at: {mix_end or 'never, within these levels'})")
    print(table(mix))
    stack.say(f"Sign-ins alone (degraded at: {sign_in_end or 'never, within these levels'})")
    print(table(sign_ins))
    stack.say(f"done in {(time.time() - started) / 60:.1f} min; everything in {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
