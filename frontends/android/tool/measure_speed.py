#!/usr/bin/env python3
"""Does the same touches in Kapp and Fapp and counts the late pictures (stage-f-compare.md §2).

Run from frontends/android with the phone unlocked and both apps holding the same data:

    python tool/measure_speed.py --serial RF8WC04AAZY --apps kapp,fapp --runs 3
    python tool/measure_speed.py --serial RF8WC04AAZY --apps kapp --only tab_change --runs 1
    python tool/measure_speed.py --serial RF8WC04AAZY --data journal
    python tool/measure_speed.py --report build/speed/RF8WC04AAZY-light.json

What is measured is what both apps have in common, the screen: Android's trace (`perfetto`,
"frametimeline") notes when each picture was shown. The actions and the places the finger goes are in
`speed-actions.json`. The results are added to one file per phone and theme, so single actions can
be measured again after a repair.

Restore the data first: `--data heavy` needs the `heavy` sample in both apps, `--data journal` the
`journal` one (make_sample_backup.py). The tool never changes what is stored beyond what its actions
do (ticks are taken back, a dragged percentage stays).
"""

from __future__ import annotations

import argparse
import json
import pathlib
import re
import statistics
import subprocess
import sys
import time

HERE = pathlib.Path(__file__).resolve().parent
ACTIONS = HERE / "speed-actions.json"
OUT = HERE.parent / "build" / "speed"

APPS = {
    "kapp": ("com.habitspen.app.next", "com.habitspen.app.next/com.habitspen.app.MainActivity"),
    "fapp": ("com.habitspen.app", "com.habitspen.app/.MainActivity"),
}
TOUCHES = 10
LATE_AFTER = 1.5  # refreshes
PAUSE_MS = 250
STATUS_BAR_ROWS = 110  # left out of the before-and-after picture: the clock changes by itself
LAUNCH_WAIT_S = 3.0
STEP_WAIT_S = 0.9
TRACE = "/data/misc/perfetto-traces/hpspeed.pftrace"
CONFIG = "/data/local/tmp/hpspeed.cfg"
# Stopped after each touch; the duration only ends a recording the tool lost.
TRACE_CONFIG = (
    'buffers { size_kb: 8192 } '
    'data_sources { config { name: "android.surfaceflinger.frametimeline" } } '
    "duration_ms: 20000"
)
WARM_DEGREES = 38.0
# Nothing on the phone takes this long but compiling an app on the slow one.
ADB_WAIT_S = 600


# -- reading Android's trace ---------------------------------------------------------------------
#
# Fapp draws into a surface of its own that Android doesn't follow by name, so the pictures counted
# are the screen's, for both apps. A picture that only another window changed (the status bar) is
# left out. `dumpsys SurfaceFlinger --latency`, which earlier stages used, no longer serves: on the
# A15's Android 17 a movement's pictures turn up there only after the next one has begun.


def varint(data: bytes, at: int) -> tuple[int, int]:
    value = shift = 0
    while True:
        byte = data[at]
        value |= (byte & 0x7F) << shift
        at, shift = at + 1, shift + 7
        if byte < 0x80:
            return value, at


def fields(data: bytes):
    """The (number, value) pairs of one protobuf message: whole numbers as int, the rest as bytes."""
    at = 0
    while at < len(data):
        key, at = varint(data, at)
        number, kind = key >> 3, key & 7
        if kind == 0:
            value, at = varint(data, at)
        elif kind == 2:
            length, at = varint(data, at)
            value, at = data[at : at + length], at + length
        elif kind in (1, 5):
            width = 8 if kind == 1 else 4
            value, at = data[at : at + width], at + width
        else:
            raise ValueError(f"not a trace: wire type {kind}")
        yield number, value


# TracePacket.timestamp and .frame_timeline_event, and the parts of a FrameTimelineEvent.
PACKET, TIMESTAMP, FRAME_EVENT = 1, 8, 76
SCREEN_PICTURE, WINDOW_PICTURE, PICTURE_END = 2, 4, 5
COOKIE, TOKEN, SCREEN_TOKEN, LAYER = 1, 2, 3, 5
# TracePacket.clock_snapshot and .timestamp_clock_id, and Android's two clocks in them.
CLOCKS, TIMESTAMP_CLOCK = 6, 58
CLOCK_ID, CLOCK_TIME = 1, 2
AWAKE_CLOCK, UPTIME_CLOCK = 3, 6


def screen_pictures(trace: bytes, package: str, since: int = 0) -> list[int]:
    """When each picture of the screen was shown, in nanoseconds, without those of other windows.

    [since] leaves out what was drawn before the touch, on the clock of the phone's uptime.
    """
    screens: dict[int, int] = {}  # cookie -> token of a picture of the screen
    windows: dict[int, list[str]] = {}  # that token -> the windows Android knows were in it
    ends: dict[int, int] = {}
    asleep = 0  # how far the clock that stands still in sleep lags behind the uptime
    for number, packet in fields(trace):
        if number != PACKET:
            continue
        parts = dict(fields(packet))
        if CLOCKS in parts:
            clocks = [dict(fields(clock)) for kind, clock in fields(parts[CLOCKS]) if kind == 1]
            times = {clock[CLOCK_ID]: clock[CLOCK_TIME] for clock in clocks}
            asleep = times.get(UPTIME_CLOCK, 0) - times.get(AWAKE_CLOCK, 0)
        if FRAME_EVENT not in parts:
            continue
        for kind, event in fields(parts[FRAME_EVENT]):
            values = dict(fields(event))
            if kind == SCREEN_PICTURE:
                screens[values[COOKIE]] = values[TOKEN]
            elif kind == WINDOW_PICTURE:
                name = values.get(LAYER, b"").decode("utf-8", "replace")
                windows.setdefault(values.get(SCREEN_TOKEN, 0), []).append(name)
            elif kind == PICTURE_END:
                # Android 12 (the A01) times pictures on the awake clock, newer ones on the uptime.
                lag = asleep if parts.get(TIMESTAMP_CLOCK) == AWAKE_CLOCK else 0
                ends[values[COOKIE]] = parts[TIMESTAMP] + lag

    # A picture that names no window had nothing newly drawn in it. Where Android names the app's
    # window (Kapp), such a picture is no movement of the app. It never names Fapp's, so there
    # every unnamed one counts.
    named = {token for token, names in windows.items() if any(f"{package}/" in name for name in names)}
    mine = named or {token for token in screens.values() if not windows.get(token)}
    shown = (ends[cookie] for cookie, token in screens.items() if cookie in ends and token in mine)
    return sorted(moment for moment in shown if moment >= since)


def movement(times: list[int], period: int, pauses: bool) -> dict:
    """The gaps of one touch. With [pauses], nothing moving for 250 ms ends a movement."""
    gaps = [after - before for before, after in zip(times, times[1:])]
    if pauses:
        gaps = [gap for gap in gaps if gap <= PAUSE_MS * 1_000_000]
    return {
        "pictures": len(times),
        "gaps": len(gaps),
        "late": sum(1 for gap in gaps if gap > LATE_AFTER * period),
        "longest_ms": round(max(gaps, default=0) / 1_000_000, 1),
    }


def add_up(touches: list[dict]) -> dict:
    """One run of one action: the share is late gaps over all gaps of its touches."""
    gaps = sum(t["gaps"] for t in touches)
    if gaps < 10:
        return {"not_measured": f"only {gaps} gaps in {len(touches)} touches"}
    late = sum(t["late"] for t in touches)
    return {
        "share": round(100 * late / gaps, 2),
        "late": late,
        "gaps": gaps,
        "pictures": sum(t["pictures"] for t in touches),
        "longest_ms": max(t["longest_ms"] for t in touches),
    }


def middle(runs: list[dict]) -> dict:
    """The middle of the runs that were measured (the plan asks for three)."""
    measured = [run for run in runs if "share" in run]
    if not measured:
        return {"not_measured": runs[-1]["not_measured"] if runs else "not run"}
    return {
        "share": round(statistics.median(r["share"] for r in measured), 2),
        "longest_ms": round(statistics.median(r["longest_ms"] for r in measured), 1),
        "pictures": round(statistics.median(r["pictures"] for r in measured)),
        "runs": len(measured),
    }


def passes(kapp: dict, fapp: dict, serial_is_a15: bool) -> str:
    """§2.4 for one action: at most Fapp + 1 point (and under 5 % on the A15), no new long pause."""
    if "share" not in kapp or "share" not in fapp:
        return "not measured"
    if any(result.get("runs", 3) < 3 for result in (kapp, fapp)):
        return "incomplete"
    problems = []
    if kapp["share"] > fapp["share"] + 1.0 or (serial_is_a15 and kapp["share"] >= 5.0):
        problems.append("late")
    if kapp["longest_ms"] > 100 and fapp["longest_ms"] <= 100:
        problems.append("pause")
    return "+".join(problems) or "yes"


def report(results: dict) -> str:
    """The table of a results file, in Markdown."""
    a15 = results.get("serial") == "RF8WC04AAZY"
    lines = [
        "| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |",
        "|---|---|---|---|---|---|",
    ]
    for name, apps in results.get("actions", {}).items():
        kapp, fapp = (middle(apps.get(app, [])) for app in ("kapp", "fapp"))

        def cell(value: dict, key: str, unit: str) -> str:
            return f"{value[key]}{unit}" if key in value else "–"

        lines.append(
            f"| `{name}` | {cell(kapp, 'share', ' %')} | {cell(fapp, 'share', ' %')} "
            f"| {cell(kapp, 'longest_ms', ' ms')} | {cell(fapp, 'longest_ms', ' ms')} | {passes(kapp, fapp, a15)} |"
        )
    for name in ("start", "memory"):
        for app, value in results.get(name, {}).items():
            lines.append(f"{name} {app}: {value}")
    return "\n".join(lines)


# -- the phone -----------------------------------------------------------------------------------


def start_recording(can_wait: bool) -> str:
    """The phone's shell commands that start a recording and leave its process number in `$pid`.

    Android 13's recorder says when it is ready. Android 12's (the A01) doesn't know how, so it
    is given a moment instead.
    """
    option = "--background-wait" if can_wait else "--background"
    pause = "" if can_wait else "sleep 0.5; "
    return (
        f"pid=$(cat {CONFIG} | perfetto --txt -c - {option} -o {TRACE}); "
        '[ -n "$pid" ] || { echo "the recording did not start" >&2; exit 1; }; '
        f"{pause}"
    )


class Phone:
    def __init__(self, serial: str) -> None:
        self.serial = serial

    def adb(self, *args: str) -> str:
        command = ["adb", "-s", self.serial, *args]
        done = subprocess.run(command, capture_output=True, check=False, timeout=ADB_WAIT_S)
        if done.returncode != 0:
            raise RuntimeError(done.stderr.decode("utf-8", "replace").strip() or f"adb {args} failed")
        return done.stdout.decode("utf-8", "replace")

    def shell(self, script: str) -> str:
        return self.adb("shell", script)

    def read_trace(self) -> bytes:
        done = subprocess.run(["adb", "-s", self.serial, "exec-out", "cat", TRACE], capture_output=True, check=True)
        return done.stdout

    def refresh_ns(self) -> int:
        return int(self.shell("dumpsys SurfaceFlinger --latency").split()[0])

    def recorder_can_wait(self) -> bool:
        return "--background-wait" in self.shell("perfetto --help 2>&1 || true")

    def size(self) -> tuple[int, int]:
        width, height = re.findall(r"(\d+)x(\d+)", self.shell("wm size"))[-1]
        return int(width), int(height)

    def setting(self, table: str, key: str) -> str:
        return self.shell(f"settings get {table} {key}").strip()

    def degrees(self) -> float:
        return int(re.search(r"^\s*temperature: (\d+)", self.shell("dumpsys battery"), re.M).group(1)) / 10

    def cool_down(self) -> None:
        while (now := self.degrees()) >= WARM_DEGREES:
            print(f"  battery at {now} °C, waiting")
            time.sleep(60)


class Steady:
    """Screen on and upright, one brightness, no pop-ups over the apps; everything is put back afterwards.

    The values from before are kept in a file until then, so that a run that was killed doesn't
    leave the changed ones behind: the next run puts the right ones back.
    """

    KEPT = (
        ("system", "screen_brightness_mode"),
        ("global", "stay_on_while_plugged_in"),
        ("global", "zen_mode"),
        ("system", "accelerometer_rotation"),
        ("system", "user_rotation"),
    )

    def __init__(self, phone: Phone) -> None:
        self.phone = phone
        self.file = OUT / f"{phone.serial}-phone-settings.json"

    def __enter__(self) -> None:
        phone = self.phone
        if phone.setting("global", "low_power") != "0":
            raise RuntimeError("battery saver is on; switch it off with the phone's quick settings")
        if self.file.exists():
            self.before = json.loads(self.file.read_text(encoding="utf-8"))
        else:
            self.before = [phone.setting(table, key) for table, key in self.KEPT]
            self.file.parent.mkdir(parents=True, exist_ok=True)
            self.file.write_text(json.dumps(self.before), encoding="utf-8")
        phone.shell("settings put system screen_brightness_mode 0; svc power stayon usb")
        # A phone that is picked up must not turn the screen away from the places the taps go to.
        phone.shell("settings put system accelerometer_rotation 0; settings put system user_rotation 0")
        if self.before[2] == "0":
            phone.shell("cmd notification set_dnd priority")
        phone.shell("am kill-all")
        phone.shell(f"echo '{TRACE_CONFIG}' > {CONFIG}")

    def __exit__(self, *_: object) -> None:
        brightness_mode, stay_on, zen, auto_rotate, rotation = self.before
        self.phone.shell(f"settings put system user_rotation {rotation}")
        self.phone.shell(f"settings put system accelerometer_rotation {auto_rotate}")
        self.phone.shell(f"settings put system screen_brightness_mode {brightness_mode}")
        self.phone.shell(f"settings put global stay_on_while_plugged_in {stay_on}")
        if zen == "0":
            self.phone.shell("cmd notification set_dnd off")
        self.phone.shell(f"rm -f {CONFIG} {TRACE}")
        self.file.unlink()


class Run:
    """One action in one app, from a fresh start of that app."""

    def __init__(self, phone: Phone, places: dict, size: tuple[int, int], app: str, macros: dict) -> None:
        self.phone, self.app, self.macros = phone, app, macros
        self.package, self.component = APPS[app]
        self.width, self.height = size
        self.refresh = phone.refresh_ns()
        self.places = {**places.get("both", {}), **places.get(app, {})}
        self.can_wait = phone.recorder_can_wait()

    def point(self, name: str) -> str:
        x, y = self.places[name]
        return f"{round(x * self.width)} {round(y * self.height)}"

    def command(self, step: list) -> str:
        kind = step[0]
        if kind == "tap":
            return f"input tap {self.point(step[1])}"
        if kind == "swipe":
            return f"input swipe {self.point(step[1])} {self.point(step[2])} {step[3]}"
        if kind == "back":
            return "input keyevent 4"
        if kind == "wait":
            return f"sleep {step[1] / 1000}"
        raise ValueError(f"unknown step {step}")

    def has_focus(self, focus: str) -> bool:
        return f" {self.package}/" in focus

    def require_focus(self) -> None:
        if not self.has_focus(self.phone.shell("dumpsys window | grep mCurrentFocus")):
            raise RuntimeError("another window was in front, stopping before the next touch")

    def steps(self, steps: list) -> None:
        for step in steps:
            if step[0] == "use":
                self.steps(self.macros[step[1]])
            else:
                self.require_focus()
                self.phone.shell(f"{self.command(step)}; sleep {STEP_WAIT_S}")

    def start(self) -> None:
        self.phone.shell(f"am start -S -W -n {self.component} >/dev/null")
        time.sleep(LAUNCH_WAIT_S)

    def touch(self, touch: dict) -> tuple[dict, str]:
        """The touch, its pictures and the proof that it hit, all in one call: no cable pauses."""
        self.require_focus()
        skip = 16 + self.width * STATUS_BAR_ROWS * 4 + 1
        picture = f"$(screencap | tail -c +{skip} | md5sum | cut -c1-32)"
        settle = touch.get("settle_ms", 1300) / 1000
        script = (
            f"b={picture}; sleep 0.6; "
            f"{start_recording(self.can_wait)}"
            f"read at rest </proc/uptime; {self.command(touch['do'])}; sleep {settle}; "
            "kill -TERM $pid; while [ -d /proc/$pid ]; do sleep 0.05; done; "
            f"echo \"== proof $b {picture} $at\"; dumpsys window | grep mCurrentFocus"
        )
        first, *focus = self.phone.shell(script).split("== proof ", 1)[1].splitlines()
        before, after, touched = first.split()
        if not any(self.has_focus(line) for line in focus):
            return {}, f"another window was in front: {' '.join(focus).strip()}"
        if before == after:
            return {}, "the screen didn't change"
        times = screen_pictures(self.phone.read_trace(), self.package, since=round(float(touched) * 1e9))
        return movement(times, self.refresh, touch.get("pauses", False)), ""

    def measure(self, action: dict) -> dict:
        self.start()
        self.steps(action.get("start", []))
        cycle = action["touches"]
        touches = []
        for number in range(TOUCHES):
            touch = cycle[number % len(cycle)]
            touch = touch if isinstance(touch, dict) else {"do": touch}
            self.steps(touch.get("before", []))
            result, problem = self.touch(touch)
            if problem.startswith("another window"):
                return {"not_measured": problem}
            self.steps(touch.get("after", []))  # also after a miss: it takes a tick back
            if problem:
                return {"not_measured": f"touch {number + 1}: {problem}"}
            touches.append(result)
        return add_up(touches)


def start_times(phone: Phone, app: str) -> dict:
    component = APPS[app][1]
    times = []
    for _ in range(TOUCHES):
        answer = phone.shell(f"am start -S -W -n {component}")
        times.append(int(re.search(r"TotalTime: (\d+)", answer).group(1)))
        time.sleep(2)
    return {"middle_ms": round(statistics.median(times)), "slowest_ms": max(times)}


def total_pss_kb(phone: Phone, package: str) -> int:
    return int(re.search(r"TOTAL PSS:\s+(\d+)", phone.shell(f"dumpsys meminfo {package}")).group(1))


def memory(run: Run, walk: list) -> dict:
    """(a) 30 s after the start, (b) after a walk through the app, (c) 30 s in the background."""
    run.start()
    time.sleep(30 - LAUNCH_WAIT_S)
    started = total_pss_kb(run.phone, run.package)
    run.steps(walk)
    time.sleep(30)
    walked = total_pss_kb(run.phone, run.package)
    run.phone.shell("input keyevent 3")
    time.sleep(30)
    hidden = total_pss_kb(run.phone, run.package)
    return {"start_mb": started // 1024, "walked_mb": walked // 1024, "hidden_mb": hidden // 1024}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--serial", help="the phone, as adb names it")
    parser.add_argument("--apps", default="kapp,fapp")
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--data", default="heavy", choices=["heavy", "journal"])
    parser.add_argument("--only", help="actions, separated by commas; also start and memory")
    parser.add_argument("--theme", default="light", help="names the results; `glass` takes the G actions only")
    parser.add_argument("--out", type=pathlib.Path, help="results file to add to")
    parser.add_argument("--report", type=pathlib.Path, help="only print the table of a results file")
    parser.add_argument("--compile", action="store_true", help="compile both apps as after a night, first")
    args = parser.parse_args()
    if args.report:
        print(report(json.loads(args.report.read_text(encoding="utf-8"))))
        return
    if not args.serial:
        parser.error("--serial is required")

    plan = json.loads(ACTIONS.read_text(encoding="utf-8"))
    phone = Phone(args.serial)
    apps = args.apps.split(",")
    only = args.only.split(",") if args.only else None
    actions = [
        action
        for action in plan["actions"]
        if (only is None and action.get("data", "heavy") == args.data or only and action["name"] in only)
        and (args.theme != "glass" or action.get("glass"))
    ]
    out = args.out or OUT / f"{args.serial}-{args.theme}.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    results = json.loads(out.read_text(encoding="utf-8")) if out.exists() else {"serial": args.serial, "actions": {}}

    def save() -> None:
        out.write_text(json.dumps(results, indent=1), encoding="utf-8")

    with Steady(phone):
        size = phone.size()
        runs = {app: Run(phone, plan["places"][args.serial], size, app, plan["macros"]) for app in apps}
        if args.compile:
            for app in apps:
                print(phone.shell(f"cmd package compile -m speed-profile -f {APPS[app][0]}").strip())
        for app, run in runs.items():
            print(f"{app}: one refresh is {run.refresh / 1e6:.2f} ms")
        for action in actions:
            name = action["name"]
            for app in apps:
                results["actions"].setdefault(name, {})[app] = []
            for number in range(args.runs):
                for app in apps:
                    phone.cool_down()
                    outcome = runs[app].measure(action)
                    if "share" not in outcome:
                        print(f"  {name} {app}: {outcome['not_measured']}; once more")
                        outcome = runs[app].measure(action)
                    results["actions"][name][app].append(outcome)
                    print(f"{name} {app} run {number + 1}: {outcome}", flush=True)
                    save()
        for app in apps:
            if only is None and args.data == "heavy" or only and "start" in only:
                results.setdefault("start", {})[app] = start_times(phone, app)
                print(f"start {app}: {results['start'][app]}", flush=True)
                save()
            if only is None and args.data == "heavy" or only and "memory" in only:
                results.setdefault("memory", {})[app] = memory(runs[app], plan["memory_walk"])
                print(f"memory {app}: {results['memory'][app]}", flush=True)
                save()
    print()
    print(report(results))
    print(f"\n{out}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
