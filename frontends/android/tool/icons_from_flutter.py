#!/usr/bin/env python3
"""Generate Kotlin icon data files for :core:designsystem from Flutter's hp_icons.dart
and shared/habit-icons.json.

Run from repo root:
    backend/.venv/Scripts/python.exe frontends/android/tool/icons_from_flutter.py
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
DART_ICONS_FILE = REPO_ROOT / "frontends" / "mobile" / "lib" / "ui" / "hp_icons.dart"
SHARED_ICONS_JSON = REPO_ROOT / "shared" / "habit-icons.json"
OUT_ICONS_DIR = (
    REPO_ROOT
    / "frontends"
    / "android"
    / "core"
    / "designsystem"
    / "src"
    / "main"
    / "kotlin"
    / "com"
    / "habitspen"
    / "core"
    / "designsystem"
    / "icons"
)
OUT_DATA_DIR = OUT_ICONS_DIR / "data"

ROLE_MAP = {
    "HpIconRole.stroke": "HpIconRole.STROKE",
    "HpIconRole.f": "HpIconRole.F",
    "HpIconRole.fFillOnly": "HpIconRole.F_FILL_ONLY",
    "HpIconRole.o": "HpIconRole.O",
    "HpIconRole.os": "HpIconRole.OS",
    "HpIconRole.ko": "HpIconRole.KO",
}

MOTION_MAP = {
    "HpIconMotion.none": "HpIconMotion.NONE",
    "HpIconMotion.dp": "HpIconMotion.DP",
    "HpIconMotion.rb": "HpIconMotion.RB",
    "HpIconMotion.br": "HpIconMotion.BR",
    "HpIconMotion.k1": "HpIconMotion.K1",
    "HpIconMotion.k2": "HpIconMotion.K2",
}

SET_FILE_MAP = {
    "Health": ("HealthIconsData.kt", "healthIconsData", "IconSet.HEALTH"),
    "Fitness": ("FitnessIconsData.kt", "fitnessIconsData", "IconSet.FITNESS"),
    "Mind": ("MindIconsData.kt", "mindIconsData", "IconSet.MIND"),
    "Food & drink": ("FoodAndDrinkIconsData.kt", "foodAndDrinkIconsData", "IconSet.FOOD_AND_DRINK"),
    "Learning & work": (
        "LearningAndWorkIconsData.kt",
        "learningAndWorkIconsData",
        "IconSet.LEARNING_AND_WORK",
    ),
    "Home": ("HomeIconsData.kt", "homeIconsData", "IconSet.HOME"),
    "Money": ("MoneyIconsData.kt", "moneyIconsData", "IconSet.MONEY"),
    "People": ("PeopleIconsData.kt", "peopleIconsData", "IconSet.PEOPLE"),
    "Hobbies": ("HobbiesIconsData.kt", "hobbiesIconsData", "IconSet.HOBBIES"),
    "Outdoors": ("OutdoorsIconsData.kt", "outdoorsIconsData", "IconSet.OUTDOORS"),
    "Cut back": ("CutBackIconsData.kt", "cutBackIconsData", "IconSet.CUT_BACK"),
}

BAR_ICONS = ["today", "tiles", "journal", "stats", "settings"]


@dataclass(frozen=True)
class Part:
    kind: str  # "path", "rect", "circle"
    d: str = ""
    nums: tuple[str, ...] = ()
    role: str = "HpIconRole.STROKE"
    motion: str = "HpIconMotion.NONE"
    motion_index: int = 0


def camel_to_upper_snake(name: str) -> str:
    return re.sub(r"([a-z0-9])([A-Z])", r"\1_\2", name).upper()


def extract_balanced(text: str, start_idx: int, open_ch: str, close_ch: str) -> tuple[str, int]:
    depth = 0
    in_single = False
    in_double = False
    i = start_idx
    while i < len(text):
        ch = text[i]
        if in_single:
            if ch == "\\" and i + 1 < len(text):
                i += 2
                continue
            if ch == "'":
                in_single = False
        elif in_double:
            if ch == "\\" and i + 1 < len(text):
                i += 2
                continue
            if ch == '"':
                in_double = False
        else:
            if ch == "/" and i + 1 < len(text) and text[i + 1] == "/":
                nl = text.find("\n", i)
                i = len(text) if nl == -1 else nl + 1
                continue
            if ch == "'":
                in_single = True
            elif ch == '"':
                in_double = True
            elif ch == open_ch:
                depth += 1
            elif ch == close_ch:
                depth -= 1
                if depth == 0:
                    return text[start_idx + 1 : i], i + 1
        i += 1
    raise ValueError(f"Unbalanced {open_ch}{close_ch} starting at {start_idx}")


def strip_line_comments(text: str) -> str:
    out: list[str] = []
    in_single = False
    in_double = False
    i = 0
    while i < len(text):
        ch = text[i]
        if in_single:
            out.append(ch)
            if ch == "\\" and i + 1 < len(text):
                out.append(text[i + 1])
                i += 2
                continue
            if ch == "'":
                in_single = False
        elif in_double:
            out.append(ch)
            if ch == "\\" and i + 1 < len(text):
                out.append(text[i + 1])
                i += 2
                continue
            if ch == '"':
                in_double = False
        else:
            if ch == "/" and i + 1 < len(text) and text[i + 1] == "/":
                nl = text.find("\n", i)
                if nl == -1:
                    break
                out.append("\n")
                i = nl + 1
                continue
            if ch == "'":
                in_single = True
            elif ch == '"':
                in_double = True
            out.append(ch)
        i += 1
    return "".join(out)


def parse_dart_string_expr(expr: str) -> str:
    parts: list[str] = []
    i = 0
    while i < len(expr):
        ch = expr[i]
        if ch in ("'", '"'):
            quote = ch
            i += 1
            buf: list[str] = []
            while i < len(expr) and expr[i] != quote:
                if expr[i] == "\\" and i + 1 < len(expr):
                    buf.append(expr[i + 1])
                    i += 2
                else:
                    buf.append(expr[i])
                    i += 1
            parts.append("".join(buf))
            i += 1
        else:
            i += 1
    return "".join(parts)


def parse_part_list(block: str) -> list[Part]:
    cleaned = strip_line_comments(block)
    parts: list[Part] = []
    idx = 0
    pattern = re.compile(r"_PartSpec\.(path|rect|circle)\(")
    while True:
        match = pattern.search(cleaned, idx)
        if not match:
            break
        kind = match.group(1)
        args_str, next_idx = extract_balanced(cleaned, match.end() - 1, "(", ")")
        idx = next_idx

        role_m = re.search(r"\brole:\s*(HpIconRole\.\w+)", args_str)
        motion_m = re.search(r"\bmotion:\s*(HpIconMotion\.\w+)", args_str)
        mi_m = re.search(r"\bmotionIndex:\s*(\d+)", args_str)
        role = ROLE_MAP[role_m.group(1)] if role_m else "HpIconRole.STROKE"
        motion = MOTION_MAP[motion_m.group(1)] if motion_m else "HpIconMotion.NONE"
        motion_index = int(mi_m.group(1)) if mi_m else 0

        if kind == "path":
            # Positional string argument before any named argument.
            pos_str = re.split(r",\s*(?:role|motion|motionIndex)\s*:", args_str, maxsplit=1)[0]
            d = parse_dart_string_expr(pos_str)
            if not d:
                raise ValueError(f"Empty path in _PartSpec.path({args_str!r})")
            parts.append(Part(kind="path", d=d, role=role, motion=motion, motion_index=motion_index))
        elif kind == "rect":
            pos_str = re.split(r",\s*(?:role|motion|motionIndex)\s*:", args_str, maxsplit=1)[0]
            nums = tuple(n.strip() for n in pos_str.split(",") if n.strip())
            if len(nums) != 5:
                raise ValueError(f"Expected 5 rect numbers, got {nums} in {args_str!r}")
            parts.append(Part(kind="rect", nums=nums, role=role, motion=motion, motion_index=motion_index))
        elif kind == "circle":
            pos_str = re.split(r",\s*(?:role|motion|motionIndex)\s*:", args_str, maxsplit=1)[0]
            nums = tuple(n.strip() for n in pos_str.split(",") if n.strip())
            if len(nums) != 3:
                raise ValueError(f"Expected 3 circle numbers, got {nums} in {args_str!r}")
            parts.append(Part(kind="circle", nums=nums, role=role, motion=motion, motion_index=motion_index))
    return parts


def parse_flutter_icons(dart_source: str) -> tuple[list[str], dict[str, list[Part]]]:
    # 1. Enum values
    enum_m = re.search(r"enum\s+HpIconName\s*\{", dart_source)
    if not enum_m:
        raise ValueError("Could not find enum HpIconName")
    enum_body, _ = extract_balanced(dart_source, enum_m.end() - 1, "{", "}")
    enum_clean = strip_line_comments(enum_body)
    enum_names = [tok.strip() for tok in enum_clean.split(",") if tok.strip()]

    # 2. Named reusable part lists like `const _calendarMonthParts = <_PartSpec>[...];`
    named_lists: dict[str, list[Part]] = {}
    for m in re.finditer(r"const\s+(_\w+)\s*=\s*<_PartSpec>\[", dart_source):
        list_body, _ = extract_balanced(dart_source, m.end() - 1, "[", "]")
        named_lists[m.group(1)] = parse_part_list(list_body)

    # 3. _svgPaths map
    svg_m = re.search(r"const\s+_svgPaths\s*=\s*<HpIconName,\s*String>\{", dart_source)
    if not svg_m:
        raise ValueError("Could not find _svgPaths")
    svg_body, _ = extract_balanced(dart_source, svg_m.end() - 1, "{", "}")
    svg_clean = strip_line_comments(svg_body)
    svg_paths: dict[str, str] = {}
    entry_re = re.compile(r"HpIconName\.(\w+)\s*:")
    matches = list(entry_re.finditer(svg_clean))
    for i, m in enumerate(matches):
        name = m.group(1)
        val_start = m.end()
        val_end = matches[i + 1].start() if i + 1 < len(matches) else len(svg_clean)
        d = parse_dart_string_expr(svg_clean[val_start:val_end])
        if not d:
            raise ValueError(f"Empty _svgPaths entry for {name}")
        svg_paths[name] = d

    # 4. _roleIcons map
    role_m = re.search(r"const\s+_roleIcons\s*=\s*<HpIconName,\s*List<_PartSpec>>\{", dart_source)
    if not role_m:
        raise ValueError("Could not find _roleIcons")
    role_body, _ = extract_balanced(dart_source, role_m.end() - 1, "{", "}")
    role_clean = strip_line_comments(role_body)
    role_icons: dict[str, list[Part]] = {}
    pos = 0
    while True:
        m = entry_re.search(role_clean, pos)
        if not m:
            break
        name = m.group(1)
        cur = m.end()
        while cur < len(role_clean) and role_clean[cur].isspace():
            cur += 1
        if role_clean[cur] == "[":
            list_body, next_pos = extract_balanced(role_clean, cur, "[", "]")
            role_icons[name] = parse_part_list(list_body)
            pos = next_pos
        else:
            ref_m = re.match(r"(_\w+)", role_clean[cur:])
            if not ref_m:
                raise ValueError(f"Unexpected _roleIcons value for {name}: {role_clean[cur:cur+30]!r}")
            ref_name = ref_m.group(1)
            role_icons[name] = named_lists[ref_name]
            pos = cur + len(ref_name)

    # Combine with exact precedence of Flutter's _cachedParts (_roleIcons before _svgPaths).
    combined: dict[str, list[Part]] = {}
    for name in enum_names:
        if name in role_icons:
            combined[name] = role_icons[name]
        elif name in svg_paths:
            combined[name] = [Part(kind="path", d=svg_paths[name])]
        else:
            raise ValueError(f"Icon HpIconName.{name} missing from both _roleIcons and _svgPaths")

    return enum_names, combined


def fmt_float(raw: str) -> str:
    if "." in raw:
        val = raw.rstrip("0").rstrip(".") if raw != "0.0" else "0"
        return f"{val}f"
    return f"{raw}f"


def format_kotlin_string(d: str, indent: str, prefix: str, suffix: str) -> list[str]:
    escaped = d.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")
    single = f'{indent}{prefix}"{escaped}"{suffix}'
    if len(single) <= 118:
        return [single]
    # Split cleanly into chunks that stay well under 120 chars.
    lines: list[str] = []
    chunk_max = 84
    chunks = [escaped[i : i + chunk_max] for i in range(0, len(escaped), chunk_max)]
    lines.append(f'{indent}{prefix}"{chunks[0]}" +')
    cont_indent = indent + "    "
    for chunk in chunks[1:-1]:
        lines.append(f'{cont_indent}"{chunk}" +')
    lines.append(f'{cont_indent}"{chunks[-1]}"{suffix}')
    return lines


def format_part(part: Part, indent: str) -> list[str]:
    extras: list[str] = []
    if part.role != "HpIconRole.STROKE":
        extras.append(f"role = {part.role}")
    if part.motion != "HpIconMotion.NONE":
        extras.append(f"motion = {part.motion}")
    if part.motion_index != 0:
        extras.append(f"motionIndex = {part.motion_index}")

    if part.kind == "path":
        if not extras:
            escaped = part.d.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")
            one_line = f'{indent}HpIconPart.Path(d = "{escaped}"),'
            if len(one_line) <= 118:
                return [one_line]
            lines = [f"{indent}HpIconPart.Path("]
            lines.extend(format_kotlin_string(part.d, indent + "    ", "d = ", ","))
            lines.append(f"{indent}),")
            return lines
        extra_str = ", ".join(extras)
        one_line = f'{indent}HpIconPart.Path(d = "{part.d}", {extra_str}),'
        if len(one_line) <= 118:
            return [one_line]
        lines = [f"{indent}HpIconPart.Path("]
        lines.extend(format_kotlin_string(part.d, indent + "    ", "d = ", ","))
        for ex in extras:
            lines.append(f"{indent}    {ex},")
        lines.append(f"{indent}),")
        return lines

    if part.kind == "rect":
        x, y, w, h, r = (fmt_float(n) for n in part.nums)
        base = f"x = {x}, y = {y}, width = {w}, height = {h}, radius = {r}"
        all_args = f"{base}, {', '.join(extras)}" if extras else base
        one_line = f"{indent}HpIconPart.Rect({all_args}),"
        if len(one_line) <= 118:
            return [one_line]
        lines = [
            f"{indent}HpIconPart.Rect(",
            f"{indent}    x = {x},",
            f"{indent}    y = {y},",
            f"{indent}    width = {w},",
            f"{indent}    height = {h},",
            f"{indent}    radius = {r},",
        ]
        for ex in extras:
            lines.append(f"{indent}    {ex},")
        lines.append(f"{indent}),")
        return lines

    if part.kind == "circle":
        cx, cy, r = (fmt_float(n) for n in part.nums)
        base = f"cx = {cx}, cy = {cy}, radius = {r}"
        all_args = f"{base}, {', '.join(extras)}" if extras else base
        one_line = f"{indent}HpIconPart.Circle({all_args}),"
        if len(one_line) <= 118:
            return [one_line]
        lines = [
            f"{indent}HpIconPart.Circle(",
            f"{indent}    cx = {cx},",
            f"{indent}    cy = {cy},",
            f"{indent}    radius = {r},",
        ]
        for ex in extras:
            lines.append(f"{indent}    {ex},")
        lines.append(f"{indent}),")
        return lines

    raise ValueError(f"Unknown part kind: {part.kind}")


def write_icon_map_file(
    filename: str,
    val_name: str,
    icon_names: list[str],
    specs: dict[str, list[Part]],
    extra_tail: list[str] | None = None,
    extra_imports: list[str] | None = None,
) -> None:
    imports = {
        "com.habitspen.core.designsystem.icons.HpIconName",
        "com.habitspen.core.designsystem.icons.HpIconPart",
    }
    for name in icon_names:
        for p in specs[name]:
            if p.role != "HpIconRole.STROKE":
                imports.add("com.habitspen.core.designsystem.icons.HpIconRole")
            if p.motion != "HpIconMotion.NONE":
                imports.add("com.habitspen.core.designsystem.icons.HpIconMotion")
    if extra_imports:
        imports.update(extra_imports)

    lines = [
        "// Generated by frontends/android/tool/icons_from_flutter.py from hp_icons.dart.",
        "package com.habitspen.core.designsystem.icons.data",
        "",
    ]
    for imp in sorted(imports):
        lines.append(f"import {imp}")
    lines.append("")
    lines.append(f"internal val {val_name}: Map<HpIconName, List<HpIconPart>> = mapOf(")
    for name in icon_names:
        lines.append(f'    HpIconName("{name}") to listOf(')
        for p in specs[name]:
            lines.extend(format_part(p, "        "))
        lines.append("    ),")
    lines.append(")")
    if extra_tail:
        lines.append("")
        lines.extend(extra_tail)
    lines.append("")

    target = OUT_DATA_DIR / filename
    content = "\n".join(lines)
    line_count = len(lines)
    if line_count > 395:
        raise RuntimeError(f"Generated file {filename} has {line_count} lines (limit 400)")
    target.write_text(content, encoding="utf-8", newline="\n")
    print(f"Wrote {target.relative_to(REPO_ROOT)} ({len(icon_names)} icons, {line_count} lines)")


def write_enum_file(enum_names: list[str], habit_icon_set: set[str]) -> None:
    habit_names = [n for n in enum_names if n in habit_icon_set]
    ui_names = [n for n in enum_names if n not in habit_icon_set]

    # 1. HpIconName value class (~35 lines)
    name_lines = [
        "// Generated by frontends/android/tool/icons_from_flutter.py from hp_icons.dart.",
        "package com.habitspen.core.designsystem.icons",
        "",
        "import com.habitspen.core.designsystem.icons.data.iconSpecsByName",
        "",
        "/**",
        " * Wire identifier for a 24×24 vector icon drawn by [HpIcon], matching `HpIconName` in `hp_icons.dart`.",
        " */",
        "@JvmInline",
        "public value class HpIconName(",
        "    /** Exact wire / Dart identifier (e.g. `\"shieldAlert\"`, `\"heart\"`). */",
        "    public val wire: String,",
        ") {",
        "    /** Lookup helpers for [HpIconName]. */",
        "    public companion object {",
        "        /** Every built-in vector icon in Dart `HpIconName` order. */",
        "        public val entries: List<HpIconName> by lazy { iconSpecsByName.keys.toList() }",
        "",
        "        private val byWire: Map<String, HpIconName> by lazy { entries.associateBy { it.wire } }",
        "",
        "        /** Returns the built-in [HpIconName] matching [wire], or `null` when absent or unknown. */",
        "        public fun fromWire(wire: String?): HpIconName? =",
        "            if (wire.isNullOrEmpty()) null else byWire[wire]",
        "    }",
        "}",
        "",
    ]
    target = OUT_ICONS_DIR / "HpIconName.kt"
    target.write_text("\n".join(name_lines), encoding="utf-8", newline="\n")
    print(f"Wrote {target.relative_to(REPO_ROOT)} ({len(name_lines)} lines)")

    # 2. HpHabitIcons (81 habit icons, ~255 lines)
    write_icon_constants_object(
        filename="HpHabitIcons.kt",
        object_name="HpHabitIcons",
        kdoc="The 81 habit vector icon identifiers matching `shared/habit-icons.json`.",
        names=habit_names,
    )

    # 3. HpUiIcons (63 bar, routine-only, and UI/control icons, ~200 lines)
    write_icon_constants_object(
        filename="HpUiIcons.kt",
        object_name="HpUiIcons",
        kdoc="Bottom-bar, routine-only, and UI control vector icon identifiers from `hp_icons.dart`.",
        names=ui_names,
    )


def write_icon_constants_object(
    filename: str,
    object_name: str,
    kdoc: str,
    names: list[str],
) -> None:
    lines = [
        "// Generated by frontends/android/tool/icons_from_flutter.py from hp_icons.dart.",
        "package com.habitspen.core.designsystem.icons",
        "",
        "/**",
        f" * {kdoc}",
        " */",
        f"public object {object_name} {{",
    ]
    for idx, name in enumerate(names):
        if idx > 0:
            lines.append("")
        entry = camel_to_upper_snake(name)
        lines.append(f"    /** Icon `{name}`. */")
        lines.append(f'    public val {entry}: HpIconName = HpIconName("{name}")')
    lines.extend(["}", ""])
    target = OUT_ICONS_DIR / filename
    target.write_text("\n".join(lines), encoding="utf-8", newline="\n")
    print(f"Wrote {target.relative_to(REPO_ROOT)} ({len(names)} constants, {len(lines)} lines)")


def main() -> None:
    dart_source = DART_ICONS_FILE.read_text(encoding="utf-8")
    shared_catalog = json.loads(SHARED_ICONS_JSON.read_text(encoding="utf-8"))

    enum_names, specs = parse_flutter_icons(dart_source)
    OUT_DATA_DIR.mkdir(parents=True, exist_ok=True)
    habit_icon_set = {item["name"] for g in shared_catalog["habit_groups"] for item in g["icons"]}
    write_enum_file(enum_names, habit_icon_set)

    claimed: set[str] = set()
    map_vals: list[str] = []

    # 1. One file per habit IconSet (11 files)
    for group in shared_catalog["habit_groups"]:
        gname = group["name"]
        filename, val_name, _ = SET_FILE_MAP[gname]
        icons = [item["name"] for item in group["icons"]]
        for n in icons:
            if n in claimed:
                raise ValueError(f"Duplicate habit icon across sets: {n}")
            claimed.add(n)
        write_icon_map_file(filename, val_name, icons, specs)
        map_vals.append(val_name)

    # 2. Bar icons (some like `journal` may already be in Mind; include all 5 in BarIconsData or only unclaimed)
    bar_only = [n for n in BAR_ICONS if n not in claimed]
    claimed.update(bar_only)
    write_icon_map_file("BarIconsData.kt", "barIconsData", bar_only, specs)
    map_vals.append("barIconsData")

    # 3. Routine-only icons (e.g. `clock`) + routine catalog entries
    routine_items = shared_catalog["routine_icons"]
    routine_only = [item["name"] for item in routine_items if item["name"] not in claimed]
    claimed.update(routine_only)
    routine_catalog_lines = [
        "/** The 20 routine icon entries in picker order, matching `shared/habit-icons.json`. */",
        "public val routineIconEntries: List<HpIconCatalogEntry> = listOf(",
    ]
    for item in routine_items:
        routine_catalog_lines.append(
            f'    HpIconCatalogEntry(key = IconKey("{item["name"]}"), icon = HpIconName("{item["name"]}"), '
            f'displayName = "{item["label"]}"),'
        )
    routine_catalog_lines.append(")")
    write_icon_map_file(
        "RoutineIconsData.kt",
        "routineOnlyIconsData",
        routine_only,
        specs,
        extra_tail=routine_catalog_lines,
        extra_imports=[
            "com.habitspen.core.designsystem.icons.HpIconCatalogEntry",
            "com.habitspen.core.model.IconKey",
        ],
    )
    map_vals.append("routineOnlyIconsData")

    # 4. Remaining control / UI icons (split in two if > 350 lines)
    controls = [n for n in enum_names if n not in claimed]
    claimed.update(controls)
    write_icon_map_file("ControlIconsData.kt", "controlIconsData", controls, specs)
    map_vals.append("controlIconsData")

    # 5. Registry + habitIconGroups catalog
    reg_lines = [
        "// Generated by frontends/android/tool/icons_from_flutter.py from hp_icons.dart and shared/habit-icons.json.",
        "package com.habitspen.core.designsystem.icons.data",
        "",
        "import com.habitspen.core.designsystem.icons.HpIconCatalogEntry",
        "import com.habitspen.core.designsystem.icons.HpIconName",
        "import com.habitspen.core.designsystem.icons.HpIconPart",
        "import com.habitspen.core.designsystem.icons.HpIconSetSpec",
        "import com.habitspen.core.model.IconKey",
        "import com.habitspen.core.model.IconSet",
        "",
        "internal val iconSpecsByName: Map<HpIconName, List<HpIconPart>> = buildMap {",
    ]
    for mv in map_vals:
        reg_lines.append(f"    putAll({mv})")
    reg_lines.extend(
        [
            "}",
            "",
            "/** All 11 habit icon sets and 81 icons in picker order, matching `shared/habit-icons.json`. */",
            "public val habitIconSets: List<HpIconSetSpec> = listOf(",
        ]
    )
    for group in shared_catalog["habit_groups"]:
        gname = group["name"]
        _, _, set_enum = SET_FILE_MAP[gname]
        reg_lines.append("    HpIconSetSpec(")
        reg_lines.append(f"        set = {set_enum},")
        reg_lines.append(f'        name = "{gname}",')
        reg_lines.append("        entries = listOf(")
        for item in group["icons"]:
            entry_line = (
                f'            HpIconCatalogEntry(key = IconKey("{item["name"]}"), '
                f'icon = HpIconName("{item["name"]}"), displayName = "{item["label"]}"),'
            )
            if len(entry_line) <= 118:
                reg_lines.append(entry_line)
            else:
                reg_lines.append("            HpIconCatalogEntry(")
                reg_lines.append(f'                key = IconKey("{item["name"]}"),')
                reg_lines.append(f'                icon = HpIconName("{item["name"]}"),')
                reg_lines.append(f'                displayName = "{item["label"]}",')
                reg_lines.append("            ),")
        reg_lines.append("        ),")
        reg_lines.append("    ),")
    reg_lines.extend([")", ""])

    reg_path = OUT_DATA_DIR / "IconRegistryData.kt"
    reg_path.write_text("\n".join(reg_lines), encoding="utf-8", newline="\n")
    print(f"Wrote {reg_path.relative_to(REPO_ROOT)} ({len(reg_lines)} lines)")

    assert len(claimed) == len(enum_names), f"Missed icons: {set(enum_names) - claimed}"
    print(f"Done: generated {len(enum_names)} icons across {len(map_vals)} data files.")


if __name__ == "__main__":
    main()
