#!/usr/bin/env python3
"""Looks into the finished release files and says what doesn't belong there (gate G9).

    python tool/check_release.py --signed         the owner's files for Google Play
    python tool/check_release.py --unsigned       GitHub's, and a laptop without the key
    ... --update-budget                           writes config/size-budget.properties anew

Build them first: gradlew :app:bundleRelease :app:assembleRelease
What each check is for: docs/plans/kotlin-android-rebuild/stage-f-release.md, 3.
No extra packages. Needs aapt2 and apksigner of the Android SDK, and Java's keytool.
"""

import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP_ID = "com.habitspen.app"
APP_NAME = "Habits Pen"
LAUNCHER = "com.habitspen.app.MainActivity"
SIGNER = "CN=Habits Pen"
CHIPS = ("arm64-v8a", "armeabi-v7a", "x86_64")
CHIPS_64 = ("arm64-v8a", "x86_64")
PAGE = 16_384
MIN_SDK, TARGET_SDK = "26", "36"
ANDROID = "http://schemas.android.com/apk/res/android"
SOUNDS = ("hp_sunrise", "hp_chime", "hp_soft_bell", "hp_marimba")
FONTS = ("outfit", "urbanist")
NOTICE_ICON = "ic_stat_habit"
# What a shrunk-away resource leaves behind is smaller than this.
SMALLEST_RESOURCE = 200
BUDGET_ROOM = 1.02

# Kotlin names, looked for in R8's mapping because the app file has new names for them.
FORBIDDEN_CODE = ("TestLogInActivity", "MemorySessionStore", "com.habitspen.core.testing")
FORBIDDEN_TEXT = ("10.0.2.2", "Comes in a later stage of the new app.", f"{APP_NAME} (new)")
FORBIDDEN_FILES = re.compile(r"libflutter\.so$|(^|/)flutter_assets/|\.(db|jks|keystore)$")
LEFT_OUT = re.compile(r"(^|/)(kotlin-tooling-metadata\.json|DebugProbesKt\.bin)$|(^|/)META-INF/[^/]+\.version$")
MAPPING_IN_BUNDLE = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"
PROFILE_IN_BUNDLE = "BUNDLE-METADATA/com.android.tools.build.profiles/baseline.prof"


@dataclass
class Manifest:
    """What both files' manifests say, whichever form they are stored in."""

    package: str = ""
    version_name: str = ""
    version_code: str = ""
    min_sdk: str = ""
    target_sdk: str = ""
    application: dict = field(default_factory=dict)
    launchers: list = field(default_factory=list)
    processes: list = field(default_factory=list)
    profileable: bool = False


@dataclass
class AppFile:
    """The .apk, with what aapt2 says about it."""

    path: Path
    manifest: Manifest
    label: str
    resources: dict  # "raw/hp_chime" -> the files in the .apk


# --- the two forms of a manifest -------------------------------------------------------------


def protobuf_fields(data):
    """Yields (number, value) of one protobuf message; the .aab keeps its manifest as one."""
    at = 0

    def varint():
        nonlocal at
        value = shift = 0
        while True:
            byte = data[at]
            at += 1
            value |= (byte & 0x7F) << shift
            if byte < 0x80:
                return value
            shift += 7

    while at < len(data):
        key = varint()
        kind = key & 7
        if kind == 0:
            value = varint()
        else:
            size = {1: 8, 2: None, 5: 4}[kind]
            if size is None:
                size = varint()
            value = data[at : at + size]
            at += size
        yield key >> 3, value


def bundle_element(node):
    """(tag, {attribute: value}, [children]) of an XmlNode of the bundle; None for text."""
    for number, value in protobuf_fields(node):
        if number != 1:
            continue
        tag, attributes, children = "", {}, []
        for part, content in protobuf_fields(value):
            if part == 3:
                tag = content.decode()
            elif part == 4:
                found = dict(protobuf_fields(content))
                space = "android:" if found.get(1, b"").decode() == ANDROID else ""
                attributes[space + found[2].decode()] = found.get(3, b"").decode()
            elif part == 5:
                child = bundle_element(content)
                if child:
                    children.append(child)
        return tag, attributes, children
    return None


def apk_element(xmltree):
    """The same from the lines of `aapt2 dump xmltree`, where depth is the space before E: and A:."""
    top = ("", {}, [])
    stack = [(-1, top)]
    for line in xmltree.splitlines():
        depth = len(line) - len(line.lstrip())
        text = line.strip()
        if text.startswith("E: "):
            while stack[-1][0] >= depth:
                stack.pop()
            element = (text[3:].split(" (line=")[0], {}, [])
            stack[-1][1][2].append(element)
            stack.append((depth, element))
        elif text.startswith("A: "):
            match = re.match(r'A: (?:(\S+?):)?([\w.]+)(?:\(0x[0-9a-f]+\))?=(?:"(.*?)"|(\S+))', text)
            if match:
                space = "android:" if match[1] == ANDROID else ""
                stack[-1][1][1][space + match[2]] = match[3] if match[3] is not None else match[4]
    return top[2][0]


def everything(element):
    yield element
    for child in element[2]:
        yield from everything(child)


def read_manifest(root):
    manifest = Manifest(
        package=root[1].get("package", ""),
        version_name=root[1].get("android:versionName", ""),
        version_code=root[1].get("android:versionCode", ""),
    )
    for tag, attributes, children in everything(root):
        if tag == "uses-sdk":
            manifest.min_sdk = attributes.get("android:minSdkVersion", "")
            manifest.target_sdk = attributes.get("android:targetSdkVersion", "")
        if tag == "application":
            manifest.application = attributes
        if tag == "profileable":
            manifest.profileable = True
        if "android:process" in attributes:
            manifest.processes.append(attributes.get("android:name", tag))
        if tag in ("activity", "activity-alias"):
            inside = [a.get("android:name") for child in children for _, a, _ in everything(child)]
            if "android.intent.category.LAUNCHER" in inside:
                manifest.launchers.append(attributes.get("android:name", ""))
    return manifest


# --- the checks ------------------------------------------------------------------------------


def check_manifest(manifest, version_name, version_code, where):
    wanted = {
        "app ID": (manifest.package, APP_ID),
        "version": (manifest.version_name, version_name),
        "version code": (manifest.version_code, str(version_code)),
        "least Android": (manifest.min_sdk, MIN_SDK),
        "target Android": (manifest.target_sdk, TARGET_SDK),
        "allowBackup": (manifest.application.get("android:allowBackup"), "false"),
        "launcher": (", ".join(manifest.launchers), LAUNCHER),
    }
    for name, (is_, should) in wanted.items():
        if is_ != should:
            yield f"{where}: {name} is {is_ or 'missing'!r}, must be {should!r}"
    for flag in ("debuggable", "testOnly"):
        if manifest.application.get(f"android:{flag}", "false") != "false":
            yield f"{where}: the build is {flag}"
    if manifest.profileable:
        yield f"{where}: other programs may measure it (profileable)"
    for name in manifest.processes:
        yield f"{where}: {name} runs in a process of its own (android:process)"


def libraries(names, folder):
    """{chip: {library names}} of the entries under lib/."""
    found = {}
    for name in names:
        match = re.fullmatch(re.escape(folder) + r"lib/([^/]+)/(.+)", name)
        if match:
            found.setdefault(match[1], set()).add(match[2])
    return found


def check_chips(found, where):
    if set(found) != set(CHIPS):
        yield f"{where}: chip types are {', '.join(sorted(found)) or 'none'}, must be {', '.join(CHIPS)}"
    every = set().union(*found.values()) if found else set()
    for chip, names in sorted(found.items()):
        for name in sorted(every - names):
            yield f"{where}: {name} is missing for {chip}"


def load_alignments(library):
    """The alignment of every LOAD part of a 64-bit library; None if it isn't one."""
    if library[:5] != b"\x7fELF\x02":
        return None
    offset = struct.unpack_from("<Q", library, 32)[0]
    size, count = struct.unpack_from("<HH", library, 54)
    starts = [offset + size * number for number in range(count)]
    return [struct.unpack_from("<Q", library, at + 48)[0] for at in starts if struct.unpack_from("<I", library, at)[0] == 1]


def data_offset(archive_file, info):
    archive_file.seek(info.header_offset + 26)
    name_length, extra_length = struct.unpack("<HH", archive_file.read(4))
    return info.header_offset + 30 + name_length + extra_length


def check_pages(archive, path, folder, where, stored):
    """Google Play asks apps for Android 15 and newer for 16 KB pages; 32-bit libraries are exempt."""
    with open(path, "rb") as archive_file:
        for info in archive.infolist():
            if not any(info.filename.startswith(f"{folder}lib/{chip}/") for chip in CHIPS_64):
                continue
            parts = load_alignments(archive.read(info))
            if not parts:
                yield f"{where}: {info.filename} is no 64-bit library"
            elif any(part == 0 or part % PAGE for part in parts):
                yield f"{where}: {info.filename} is not aligned to 16 KB"
            if stored and (info.compress_type != zipfile.ZIP_STORED or data_offset(archive_file, info) % PAGE):
                yield f"{where}: {info.filename} is not stored uncompressed at a multiple of 16 KB"


def check_contents(archive, where):
    for info in archive.infolist():
        name = info.filename
        if FORBIDDEN_FILES.search(name):
            yield f"{where}: {name} doesn't belong in the app"
        if LEFT_OUT.search(name):
            yield f"{where}: {name} is of no use on a phone and must be left out"
        if name == MAPPING_IN_BUNDLE:
            continue
        content = archive.read(info)
        if name.endswith(".properties") and b"password" in content.lower():
            yield f"{where}: {name} holds a password"
        for text in FORBIDDEN_TEXT:
            if text.encode() in content or text.encode("utf-16-le") in content:
                yield f"{where}: {name} holds the text {text!r}"


def check_mapping(mapping):
    if not mapping.strip():
        yield "mapping: it is empty, so nobody could read a crash report"
    for word in FORBIDDEN_CODE:
        line = next((line for line in mapping.splitlines() if word in line), None)
        if line:
            yield f"mapping: {word} is in the app: {line.strip()[:120]}"


def check_resources(app, archive):
    """What is found by its name at run time, so that shrinking could drop it without a word."""
    wanted = [f"raw/{sound}" for sound in SOUNDS] + [f"drawable/{NOTICE_ICON}"]
    for name in wanted:
        files = [file for file in app.resources.get(name, []) if file in archive.namelist()]
        if not files or any(archive.getinfo(file).file_size < SMALLEST_RESOURCE for file in files):
            yield f"apk: {name} was shrunk away"
        elif name.startswith("raw/") and any(archive.read(file)[:4] != b"RIFF" for file in files):
            yield f"apk: {name} is no sound any more"
    for font in FONTS:
        if not any(
            file in archive.namelist() and archive.getinfo(file).file_size >= SMALLEST_RESOURCE
            for name, files in app.resources.items() if name.startswith(f"font/{font}_")
            for file in files
        ):
            yield f"apk: the font {font} is missing"
    if "assets/dexopt/baseline.prof" not in archive.namelist():
        yield "apk: the start-up profile assets/dexopt/baseline.prof is missing"


def check_bundle_contents(archive, mapping):
    names = archive.namelist()
    if MAPPING_IN_BUNDLE not in names:
        yield "aab: the mapping is missing, so Play Console couldn't show readable crash reports"
    elif archive.read(MAPPING_IN_BUNDLE).decode().splitlines() != mapping.splitlines():
        yield "aab: its mapping is not the one of this build"
    if PROFILE_IN_BUNDLE not in names:
        yield "aab: the start-up profile is missing"
    for font in FONTS:
        if not any(
            name.startswith(f"base/res/font/{font}_") and archive.getinfo(name).file_size >= SMALLEST_RESOURCE
            for name in names
        ):
            yield f"aab: the font {font} is missing"
    for sound in SOUNDS:
        if not any(re.fullmatch(rf"base/res/raw(-[^/]+)?/{sound}\.\w+", name) for name in names):
            yield f"aab: raw/{sound} was shrunk away"
    if not any(re.fullmatch(rf"base/res/drawable(-[^/]+)?/{NOTICE_ICON}\.\w+", name) for name in names):
        yield f"aab: drawable/{NOTICE_ICON} was shrunk away"


def deflated(content):
    squeeze = zlib.compressobj(9, zlib.DEFLATED, -15)
    return len(squeeze.compress(content)) + len(squeeze.flush())


def download_sizes(archive):
    """{chip: bytes}: everything but the other chips' libraries, squeezed as Google Play sends it.

    Not Play's own number, but the same rule every time, and growth is what counts.
    """
    shared, own = 0, dict.fromkeys(CHIPS, 0)
    for info in archive.infolist():
        size = deflated(archive.read(info))
        match = re.match(r"lib/([^/]+)/", info.filename)
        if match and match[1] in own:
            own[match[1]] += size
        elif not match:
            shared += size
    return {chip: shared + size for chip, size in own.items()}


def check_sizes(sizes, budget):
    for chip, size in sizes.items():
        if chip not in budget:
            yield f"size: config/size-budget.properties has no line for {chip}"
        elif size > budget[chip] * BUDGET_ROOM:
            grown = 100 * size / budget[chip] - 100
            yield f"size: {chip} is {size:,} bytes, {grown:.1f} % above the budget of {budget[chip]:,} (2 % allowed)"


def check_signers(apk_signer, aab_signer, signed):
    for where, signer in (("apk", apk_signer), ("aab", aab_signer)):
        if signed and signer != SIGNER:
            known = {
                "CN=Habits Pen phone test build": "the phone-test key",
                "CN=Android Debug": "Android's debug key",
            }
            who = next((name for start, name in known.items() if signer.startswith(start)), signer or "nobody")
            yield f"{where}: signed by {who}, must be the upload key ({SIGNER})"
        if not signed and signer:
            yield f"{where}: it is signed ({signer}), but --unsigned was asked for"


def check_release(app, bundle, mapping, version_name, version_code, budget):
    """Every finding, as one sentence each. [bundle] is the path of the .aab."""
    findings = []
    with zipfile.ZipFile(app.path) as apk:
        findings += check_manifest(app.manifest, version_name, version_code, "apk")
        if app.label != APP_NAME:
            findings.append(f"apk: the name is {app.label!r}, must be {APP_NAME!r}")
        findings += check_chips(libraries(apk.namelist(), ""), "apk")
        findings += check_pages(apk, app.path, "", "apk", stored=True)
        findings += check_contents(apk, "apk")
        findings += check_resources(app, apk)
        findings += check_sizes(download_sizes(apk), budget)
    with zipfile.ZipFile(bundle) as aab:
        manifest = read_manifest(bundle_element(aab.read("base/manifest/AndroidManifest.xml")))
        findings += check_manifest(manifest, version_name, version_code, "aab")
        findings += check_chips(libraries(aab.namelist(), "base/"), "aab")
        findings += check_pages(aab, bundle, "base/", "aab", stored=False)
        findings += check_contents(aab, "aab")
        findings += check_bundle_contents(aab, mapping)
    return findings + list(check_mapping(mapping))


# --- the tools around it ---------------------------------------------------------------------


def properties(path):
    lines = (line.strip() for line in path.read_text(encoding="utf-8").splitlines()) if path.exists() else ()
    return dict(line.split("=", 1) for line in lines if line and not line.startswith("#"))


def version_code_of(name):
    """As VersionCode.kt computes it (ADR 0001 rule 3)."""
    major, minor, patch = (int(part) for part in name.split("."))
    return major * 1_000_000 + minor * 10_000 + patch * 100


def build_tool(name):
    sdk = properties(ROOT / "local.properties").get("sdk.dir", "").replace("\\:", ":").replace("\\\\", "\\")
    sdk = sdk or os.environ.get("ANDROID_HOME", "")
    folders = [folder for folder in (Path(sdk) / "build-tools").glob("*") if re.fullmatch(r"[\d.]+", folder.name)]
    for folder in sorted(folders, key=lambda it: [int(part) for part in it.name.split(".")], reverse=True):
        for ending in (".exe", ".bat", ""):
            if (folder / (name + ending)).is_file():
                return str(folder / (name + ending))
    sys.exit(f"Could not find {name} in the Android SDK's build-tools. Set ANDROID_HOME.")


def keytool():
    home = os.environ.get("JAVA_HOME")
    inside = shutil.which("keytool", path=str(Path(home) / "bin")) if home else None
    return inside or shutil.which("keytool") or sys.exit("Could not find keytool. Set JAVA_HOME.")


def ask(*command, may_fail=False):
    done = subprocess.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if done.returncode and not may_fail:
        sys.exit(f"{Path(command[0]).name} failed:\n{done.stdout}{done.stderr}")
    return done.stdout + done.stderr


def read_app(path):
    aapt2 = build_tool("aapt2")
    label = re.search(r"^application-label:'(.*)'$", ask(aapt2, "dump", "badging", str(path)), re.M)
    resources, name = {}, None
    for line in ask(aapt2, "dump", "resources", str(path)).splitlines():
        entry = re.match(r"\s+resource 0x[0-9a-f]+ (\S+)", line)
        if entry:
            name = entry[1]
        file = re.search(r"\(file\) (\S+)", line)
        if name and file:
            resources.setdefault(name, []).append(file[1])
    tree = ask(aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", str(path))
    return AppFile(path, read_manifest(apk_element(tree)), label[1] if label else "", resources)


def signers(apk, aab):
    """(name in the .apk's certificate, name in the .aab's), "" where there is none."""
    printed = ask(build_tool("apksigner"), "verify", "--print-certs", str(apk), may_fail=True)
    of_apk = re.search(r"certificate DN: (.*)", printed)
    listed = ask(keytool(), "-J-Duser.language=en", "-printcert", "-jarfile", str(aab), may_fail=True)
    of_aab = re.search(r"Owner: (.*)", listed)
    for line in printed.splitlines() + listed.splitlines():
        if re.search(r"SHA-?256( digest)?:", line) and "public key" not in line:
            print(f"  {line.strip()}")
    return tuple(match[1].strip() if match else "" for match in (of_apk, of_aab))


def write_budget(path, sizes):
    lines = "".join(f"{chip}={size}\n" for chip, size in sizes.items())
    head = "# Bytes to download per phone type, computed by tool/check_release.py; 2 % more is allowed.\n"
    path.write_text(f"{head}# Raise it with --update-budget and say why in the work log.\n{lines}", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    who = parser.add_mutually_exclusive_group(required=True)
    who.add_argument("--signed", action="store_true", help="signed with the upload key")
    who.add_argument("--unsigned", action="store_true", help="built with -Phabitspen.unsignedRelease=true")
    parser.add_argument("--update-budget", action="store_true", help="write the sizes of this build as the new budget")
    asked = parser.parse_args()

    outputs = ROOT / "app" / "build" / "outputs"
    apk = outputs / "apk" / "release" / ("app-release.apk" if asked.signed else "app-release-unsigned.apk")
    aab = outputs / "bundle" / "release" / "app-release.aab"
    mapping = outputs / "mapping" / "release" / "mapping.txt"
    for path in (apk, aab, mapping):
        if not path.is_file():
            sys.exit(f"Missing {path}. Build :app:bundleRelease and :app:assembleRelease first.")

    budget_file = ROOT / "config" / "size-budget.properties"
    with zipfile.ZipFile(apk) as archive:
        sizes = download_sizes(archive)
    if asked.update_budget:
        write_budget(budget_file, sizes)
    budget = {chip: int(size) for chip, size in properties(budget_file).items()}

    version = properties(ROOT / "gradle.properties")["habitspen.versionName"]
    print(f"{APP_NAME} {version} ({version_code_of(version)})")
    print(f"  {aab.name}: {aab.stat().st_size:,} bytes; {apk.name}: {apk.stat().st_size:,} bytes")
    for chip, size in sizes.items():
        print(f"  to download on {chip}: {size:,} bytes, budget {budget.get(chip, 0):,}")
    findings = list(check_signers(*signers(apk, aab), signed=asked.signed))
    findings += check_release(read_app(apk), aab, mapping.read_text(encoding="utf-8"), version, version_code_of(version), budget)

    for finding in findings:
        print(f"FOUND {finding}")
    print(f"{len(findings)} finding(s)." if findings else "Nothing found that doesn't belong there.")
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
