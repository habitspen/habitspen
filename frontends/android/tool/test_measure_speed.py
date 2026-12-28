"""Tests of measure_speed.py, without a phone:  python -m unittest discover -s frontends/android/tool"""

from __future__ import annotations

import base64
import json
import pathlib
import sys
import unittest
from unittest.mock import Mock, patch

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import measure_speed as speed  # noqa: E402

REFRESH = 16_666_667


def pictures(*gaps_in_refreshes: float) -> list[int]:
    """Moments that lie the given numbers of refreshes apart."""
    moments = [1_000_000_000]
    for gap in gaps_in_refreshes:
        moments.append(moments[-1] + round(gap * REFRESH))
    return moments


def saved(app: str) -> bytes:
    """The trace of one scroll on the A15, cut down to its frame events."""
    return base64.b64decode((HERE / "testdata" / f"trace-{app}.b64").read_bytes())


def number(value: int) -> bytes:
    out = bytearray()
    while True:
        out.append((value & 0x7F) | (0x80 if value > 0x7F else 0))
        value >>= 7
        if not value:
            return bytes(out)


def message(**parts: tuple[int, int | bytes | str]) -> bytes:
    """A protobuf message from (field number, value) pairs, in the order given."""
    out = b""
    for field, value in parts.values():
        if isinstance(value, int):
            out += number(field << 3) + number(value)
        else:
            raw = value.encode() if isinstance(value, str) else value
            out += number(field << 3 | 2) + number(len(raw)) + raw
    return out


def event(at: int, kind: int, **values: tuple) -> bytes:
    body = message(event=(kind, message(**values)))
    return message(packet=(1, message(time=(8, at), frame=(76, body))))


def shown(cookie: int, at: int, window: str | None = None) -> bytes:
    """One picture of the screen, shown at [at], with [window] in it if Android follows that one."""
    trace = event(1, 2, cookie=(1, cookie), token=(2, 1000 + cookie)) + event(at, 5, cookie=(1, cookie))
    if window:
        trace += event(1, 4, cookie=(1, 500 + cookie), screen=(3, 1000 + cookie), layer=(5, window))
    return trace


class SavedTraces(unittest.TestCase):
    def test_a_scroll_of_each_app_is_a_row_of_pictures(self) -> None:
        for app, (package, _) in speed.APPS.items():
            times = speed.screen_pictures(saved(app), package)
            self.assertGreater(len(times), 30, app)
            self.assertEqual(times, sorted(times), app)

    def test_fapps_pictures_are_counted_though_android_doesnt_name_its_layer(self) -> None:
        self.assertEqual(speed.screen_pictures(shown(1, 70), "com.habitspen.app"), [70])

    def test_a_picture_that_only_another_window_changed_is_left_out(self) -> None:
        trace = (
            shown(1, 10, "TX - VRI-com.habitspen.app.next/com.habitspen.app.MainActivity#1")
            + shown(2, 20, "TX - VRI-StatusBar#75")
            + shown(3, 30, "TX - VRI-com.habitspen.app.next/com.habitspen.app.MainActivity#1")
        )
        self.assertEqual(speed.screen_pictures(trace, "com.habitspen.app.next"), [10, 30])
        # Kapp's window counts for Kapp only.
        self.assertEqual(speed.screen_pictures(trace, "com.habitspen.app"), [])

    def test_a_picture_nothing_was_drawn_for_is_left_out_where_android_names_the_window(self) -> None:
        kapp = "TX - VRI-com.habitspen.app.next/com.habitspen.app.MainActivity#1"
        trace = shown(1, 10, kapp) + shown(2, 20) + shown(3, 30, kapp) + shown(4, 90)
        self.assertEqual(speed.screen_pictures(trace, "com.habitspen.app.next"), [10, 30])

    def test_a_picture_that_never_reached_the_screen_is_left_out(self) -> None:
        self.assertEqual(speed.screen_pictures(event(1, 2, cookie=(1, 4), token=(2, 9)), "a"), [])


class Movement(unittest.TestCase):
    def test_a_gap_of_more_than_one_and_a_half_refreshes_is_late(self) -> None:
        result = speed.movement(pictures(1, 1.4, 2, 1, 3), REFRESH, pauses=False)
        self.assertEqual((result["pictures"], result["gaps"], result["late"]), (6, 5, 2))
        self.assertEqual(result["longest_ms"], 50.0)

    def test_nothing_moving_for_a_while_ends_a_movement_only_where_the_action_says_so(self) -> None:
        times = pictures(1, 30, 1)  # 500 ms in which nothing moved
        with_pause = speed.movement(times, REFRESH, pauses=True)
        without = speed.movement(times, REFRESH, pauses=False)
        self.assertEqual((with_pause["gaps"], with_pause["late"], with_pause["longest_ms"]), (2, 0, 16.7))
        self.assertEqual((without["gaps"], without["late"], without["longest_ms"]), (3, 1, 500.0))

    def test_a_short_answer_counts_like_any_other(self) -> None:
        short = speed.movement(pictures(1, 6, 1), REFRESH, pauses=False)  # four pictures, one stall
        self.assertEqual((short["pictures"], short["late"]), (4, 1))

    def test_an_action_with_fewer_than_ten_gaps_is_not_measured(self) -> None:
        nearly_still = [speed.movement(pictures(1), REFRESH, pauses=False)] * 9
        self.assertIn("not_measured", speed.add_up(nearly_still))

    def test_the_share_is_of_all_gaps_of_all_touches(self) -> None:
        smooth = speed.movement(pictures(*[1] * 9), REFRESH, pauses=False)
        one_late = speed.movement(pictures(2), REFRESH, pauses=False)
        self.assertEqual(speed.add_up([smooth, one_late])["share"], 10.0)


class Runs(unittest.TestCase):
    def test_one_run_is_a_diagnostic_not_a_pass(self) -> None:
        row = {"kapp": [self.run_with(1)], "fapp": [self.run_with(1)] * 3}
        self.assertIn("incomplete", speed.report({"actions": {"tab_change": row}}))

    def run_with(self, share: float) -> dict:
        return {"share": share, "longest_ms": share * 10, "pictures": 100}

    def test_the_middle_of_three_runs_counts(self) -> None:
        result = speed.middle([self.run_with(9.0), self.run_with(1.0), self.run_with(2.0)])
        self.assertEqual((result["share"], result["longest_ms"], result["runs"]), (2.0, 20.0, 3))

    def test_a_run_that_was_not_measured_is_no_zero(self) -> None:
        result = speed.middle([{"not_measured": "the screen didn't change"}, self.run_with(3.0)])
        self.assertEqual((result["share"], result["runs"]), (3.0, 1))
        self.assertIn("not_measured", speed.middle([{"not_measured": "no"}]))

    def test_what_passes(self) -> None:
        def run(share: float, longest: float) -> dict:
            return {"share": share, "longest_ms": longest}

        self.assertEqual(speed.passes(run(3.0, 40), run(2.0, 40), True), "yes")
        self.assertEqual(speed.passes(run(3.1, 40), run(2.0, 40), True), "late")
        # Above 5 % on the A15 being close to Fapp isn't enough; on the A01 it is.
        self.assertEqual(speed.passes(run(7.0, 40), run(7.0, 40), True), "late")
        self.assertEqual(speed.passes(run(7.0, 40), run(7.0, 40), False), "yes")
        self.assertEqual(speed.passes(run(5.0, 40), run(4.0, 40), True), "late")
        self.assertEqual(speed.passes(run(1.0, 130), run(1.0, 40), True), "pause")
        self.assertEqual(speed.passes(run(1.0, 130), run(1.0, 130), True), "yes")


def android_12_trace(*moments: int) -> bytes:
    """Pictures as the A01 notes them: on the clock that stands still while the phone sleeps."""
    asleep = 100_000_000_000

    def clock(number: int, time: int) -> bytes:
        return message(clock=(1, number), time=(2, time))

    clocks = message(uptime=(1, clock(6, asleep + 1)), awake=(1, clock(3, 1)))
    trace = message(packet=(1, message(clocks=(6, clocks))))
    for cookie, at in enumerate(moments, start=1):
        for kind, values in ((2, {"cookie": (1, cookie), "token": (2, cookie)}), (5, {"cookie": (1, cookie)})):
            body = message(event=(kind, message(**values)))
            trace += message(packet=(1, message(time=(8, at), frame=(76, body), clock=(58, 3))))
    return trace


class Recording(unittest.TestCase):
    def test_a_setup_step_stops_if_the_app_has_lost_focus(self) -> None:
        phone = Mock()
        phone.shell.return_value = "mCurrentFocus=Window{123 u0 com.example/.Other}"
        run = speed.Run(phone, {}, (720, 1520), "kapp", {})
        with self.assertRaisesRegex(RuntimeError, "another window"):
            run.steps([["back"]])
        self.assertFalse(any("input " in call.args[0] for call in phone.shell.call_args_list))

    def test_an_existing_dnd_mode_is_left_alone(self) -> None:
        phone = Mock(serial="test")
        phone.setting.side_effect = lambda table, key: "2" if key == "zen_mode" else "0"
        with speed.Steady(phone):
            pass
        self.assertFalse(any("set_dnd" in call.args[0] for call in phone.shell.call_args_list))

    def test_the_other_app_is_not_a_hit_even_when_the_package_is_a_prefix(self) -> None:
        phone = Mock()
        phone.refresh_ns.return_value = REFRESH
        phone.shell.side_effect = [
            "mCurrentFocus=Window{123 u0 " + speed.APPS["fapp"][1] + "}",
            "== proof old new 123\nmCurrentFocus=Window{123 u0 " + speed.APPS["kapp"][1] + "}",
        ]
        phone.read_trace.return_value = b""
        run = speed.Run(phone, {}, (720, 1520), "fapp", {})
        _, problem = run.touch({"do": ["back"]})
        self.assertIn("another window", problem)

    def test_no_more_input_after_losing_the_window(self) -> None:
        phone = Mock()
        run = speed.Run(phone, {}, (720, 1520), "kapp", {})
        action = {"touches": [{"do": ["back"], "after": [["back"]]}]}
        with patch.object(run, "start"), patch.object(run, "touch", return_value=({}, "another window was in front")):
            run.measure(action)
        self.assertFalse(any("input " in call.args[0] for call in phone.shell.call_args_list))

    def test_a_picture_from_before_the_touch_is_no_part_of_the_movement(self) -> None:
        # Android redraws something as the recording starts. It looked like a pause of 1.5 s.
        trace = android_12_trace(10_000_000_000, 11_500_000_000, 11_516_000_000)
        touched = 111_000_000_000  # as the phone's uptime counts, sleep included
        shown = speed.screen_pictures(trace, "com.habitspen.app", since=touched)
        self.assertEqual(shown, [111_500_000_000, 111_516_000_000])
        self.assertEqual(len(speed.screen_pictures(trace, "com.habitspen.app")), 3)

    def test_a_recorder_that_can_say_when_it_is_ready_is_asked_to(self) -> None:
        self.assertIn("--background-wait", speed.start_recording(can_wait=True))

    def test_an_older_recorder_is_given_time_to_start(self) -> None:
        # Android 12 (the A01) doesn't know the option: asked for it, it never starts.
        script = speed.start_recording(can_wait=False)
        self.assertNotIn("--background-wait", script)
        self.assertIn("--background ", script)
        self.assertIn("sleep", script)

    def test_no_touch_is_made_where_the_recording_did_not_start(self) -> None:
        # Without this the script waited forever for a recorder that wasn't there.
        for can_wait in (True, False):
            self.assertIn('[ -n "$pid" ] || {', speed.start_recording(can_wait))


class Plan(unittest.TestCase):
    def test_every_action_has_its_places_for_both_apps_on_every_phone(self) -> None:
        plan = json.loads(speed.ACTIONS.read_text(encoding="utf-8"))

        def places_of(steps: list) -> set[str]:
            names: set[str] = set()
            for step in steps:
                if isinstance(step, dict):
                    names |= places_of([step["do"], *step.get("before", []), *step.get("after", [])])
                elif step[0] == "use":
                    names |= places_of(plan["macros"][step[1]])
                elif step[0] == "tap":
                    names.add(step[1])
                elif step[0] == "swipe":
                    names |= {step[1], step[2]}
            return names

        needed = {"page_low", "page_high"} | places_of(plan["memory_walk"])
        for action in plan["actions"]:
            needed |= places_of(action.get("start", []) + action["touches"])
        for serial, places in plan["places"].items():
            for app in speed.APPS:
                known = {**places["both"], **places.get(app, {})}
                self.assertEqual(needed - set(known), set(), f"{serial} {app}")
                self.assertTrue(all(0 <= part <= 1 for point in known.values() for part in point))

    def test_the_action_names_are_those_of_the_plan(self) -> None:
        names = [action["name"] for action in json.loads(speed.ACTIONS.read_text(encoding="utf-8"))["actions"]]
        self.assertEqual(len(names), len(set(names)))
        self.assertIn("tab_change", names)


if __name__ == "__main__":
    unittest.main()
