"""Tests of check_release.py: one good pair of made-up files, and one small fault at a time.

    python -m unittest discover -s frontends/android/tool
"""

import random
import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

import check_release as check

VERSION, CODE = "5.0.0", 5_000_000
MAPPING = "com.habitspen.app.MainActivity -> com.habitspen.app.MainActivity:\ncom.habitspen.core.data.HabitStore -> a.b:\n"
WAV = b"RIFF" + bytes(400)
BIG = {chip: 10_000_000 for chip in check.CHIPS}


def element(tag, attributes=(), *children):
    return tag, dict(attributes), list(children)


def manifest_tree(application=(), extra=(), package=check.APP_ID, version=VERSION):
    launcher = element(
        "intent-filter", (), element("category", {"android:name": "android.intent.category.LAUNCHER"})
    )
    return element(
        "manifest",
        {"package": package, "android:versionName": version, "android:versionCode": str(CODE)},
        element("uses-sdk", {"android:minSdkVersion": "26", "android:targetSdkVersion": "36"}),
        element(
            "application",
            {"android:allowBackup": "false", **dict(application)},
            element("activity", {"android:name": check.LAUNCHER}, launcher),
            *extra,
        ),
    )


def field(number, content):
    def varint(value):
        out = bytearray()
        while value > 0x7F:
            out.append(value & 0x7F | 0x80)
            value >>= 7
        return bytes(out + bytes([value]))

    return varint(number << 3 | 2) + varint(len(content)) + content


def as_bundle(tree):
    """The bytes a bundle keeps for this manifest."""
    tag, attributes, children = tree
    body = field(3, tag.encode())
    for name, value in attributes.items():
        space = field(1, check.ANDROID.encode()) if name.startswith("android:") else b""
        body += field(4, space + field(2, name.removeprefix("android:").encode()) + field(3, value.encode()))
    return field(1, body + b"".join(field(5, as_bundle(child)) for child in children))


def as_xmltree(tree, depth=0):
    """The lines aapt2 prints for it."""
    tag, attributes, children = tree
    lines = [f"{' ' * depth}E: {tag} (line=2)"]
    for name, value in attributes.items():
        space = f"{check.ANDROID}:" if name.startswith("android:") else ""
        lines.append(f"{' ' * depth}  A: {space}{name.removeprefix('android:')}(0x01010003)=\"{value}\" (Raw: \"{value}\")")
    return "\n".join(lines + [as_xmltree(child, depth + 4) for child in children])


def library(bits=64, alignment=check.PAGE):
    head = bytearray(b"\x7fELF" + bytes([2 if bits == 64 else 1]) + bytes(59))
    struct.pack_into("<Q", head, 32, 64)
    struct.pack_into("<HH", head, 54, 56, 1)
    part = bytearray(56)
    struct.pack_into("<I", part, 0, 1)
    struct.pack_into("<Q", part, 48, alignment)
    return bytes(head + part)


def write_apk(path, files, page=check.PAGE):
    """Libraries uncompressed at a multiple of [page], as Android's build tools place them."""
    with zipfile.ZipFile(path, "w") as archive:
        for name, content in files.items():
            info = zipfile.ZipInfo(name)
            info.compress_type = zipfile.ZIP_STORED if name.endswith(".so") else zipfile.ZIP_DEFLATED
            if name.endswith(".so"):
                room = -(archive.fp.tell() + 30 + len(name)) % page
                info.extra = bytes(room)
            archive.writestr(info, content)


class CheckReleaseTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.tree = manifest_tree()
        self.mapping = MAPPING
        self.budget = dict(BIG)
        self.version = VERSION
        self.page = check.PAGE
        self.apk_files = {
            "AndroidManifest.xml": b"binary",
            "classes.dex": b"dex" * 100,
            "assets/dexopt/baseline.prof": b"pro",
            "res/n1.xml": bytes(500),
            "res/f1.ttf": bytes(500),
            "res/f2.ttf": bytes(500),
            **{f"res/{sound}.wav": WAV for sound in check.SOUNDS},
            **{f"lib/{chip}/libsqliteJni.so": library(64 if "64" in chip else 32) for chip in check.CHIPS},
        }
        self.resources = {
            "drawable/ic_stat_habit": ["res/n1.xml"],
            "font/outfit_regular": ["res/f1.ttf"],
            "font/urbanist_bold": ["res/f2.ttf"],
            **{f"raw/{sound}": [f"res/{sound}.wav"] for sound in check.SOUNDS},
        }
        self.aab_files = {
            check.MAPPING_IN_BUNDLE: MAPPING.encode(),
            check.PROFILE_IN_BUNDLE: b"pro",
            "base/dex/classes.dex": b"dex" * 100,
            "base/res/drawable/ic_stat_habit.xml": bytes(500),
            "base/res/font/outfit_regular.ttf": bytes(500),
            "base/res/font/urbanist_bold.ttf": bytes(500),
            **{f"base/res/raw/{sound}.wav": WAV for sound in check.SOUNDS},
            **{f"base/lib/{chip}/libsqliteJni.so": library(64 if "64" in chip else 32) for chip in check.CHIPS},
        }

    def findings(self, label="Habits Pen"):
        apk, aab = self.folder / "app.apk", self.folder / "app.aab"
        write_apk(apk, self.apk_files, self.page)
        with zipfile.ZipFile(aab, "w", zipfile.ZIP_DEFLATED) as archive:
            for name, content in self.aab_files.items():
                archive.writestr(name, content)
            archive.writestr("base/manifest/AndroidManifest.xml", as_bundle(self.tree))
        manifest = check.read_manifest(check.apk_element(as_xmltree(self.tree)))
        app = check.AppFile(apk, manifest, label, self.resources)
        return check.check_release(app, aab, self.mapping, self.version, CODE, self.budget)

    def assert_found(self, *words, times=1, **arguments):
        """Exactly [times] findings, each with one of [words]: a fault must not hide or cause others."""
        found = self.findings(**arguments)
        self.assertEqual(times, len(found), found)
        for word in words:
            self.assertTrue(any(word in finding for finding in found), f"{word!r} in {found}")

    def test_a_good_release_has_no_findings(self):
        self.assertEqual([], self.findings())

    def test_a_debuggable_build(self):
        self.tree = manifest_tree(application={"android:debuggable": "true"})
        self.assert_found("apk: the build is debuggable", "aab: the build is debuggable", times=2)

    def test_a_test_only_build(self):
        self.tree = manifest_tree(application={"android:testOnly": "true"})
        self.assert_found("apk: the build is testOnly", "aab: the build is testOnly", times=2)

    def test_a_build_that_may_be_measured(self):
        self.tree = manifest_tree(extra=[element("profileable", {"android:shell": "true"})])
        self.assert_found("apk: other programs may measure it", "aab: other programs", times=2)

    def test_no_version(self):
        self.tree = manifest_tree(version="")
        self.assert_found("apk: version is 'missing'", "aab: version is 'missing'", times=2)

    def test_the_test_builds_name(self):
        self.tree = manifest_tree(package="com.habitspen.app.next")
        self.assert_found("'com.habitspen.app.next'", "the name is", times=3, label="Habits Pen (new)")

    def test_the_cloud_backup_switched_on(self):
        self.tree = manifest_tree(application={"android:allowBackup": "true"})
        self.assert_found("apk: allowBackup is 'true'", "aab: allowBackup is 'true'", times=2)

    def test_a_second_launcher(self):
        category = element("category", {"android:name": "android.intent.category.LAUNCHER"})
        second = element("activity", {"android:name": "x.Leak"}, element("intent-filter", (), category))
        self.tree = manifest_tree(extra=[second])
        self.assert_found("launcher is 'com.habitspen.app.MainActivity, x.Leak'", times=2)

    def test_a_process_of_its_own(self):
        self.tree = manifest_tree(extra=[element("service", {"android:name": "x.S", "android:process": ":far"})])
        self.assert_found("apk: x.S runs in a process of its own", "aab: x.S", times=2)

    def test_a_missing_chip(self):
        del self.apk_files["lib/x86_64/libsqliteJni.so"]
        self.assert_found("apk: chip types are arm64-v8a, armeabi-v7a, must be")

    def test_a_chip_too_many(self):
        self.apk_files["lib/x86/libsqliteJni.so"] = library(32)
        self.assert_found("apk: chip types are arm64-v8a, armeabi-v7a, x86, x86_64")

    def test_a_library_missing_for_one_chip(self):
        self.aab_files["base/lib/arm64-v8a/libmore.so"] = library()
        self.aab_files["base/lib/x86_64/libmore.so"] = library()
        self.assert_found("aab: libmore.so is missing for armeabi-v7a")

    def test_a_library_made_for_4_kb(self):
        self.apk_files["lib/arm64-v8a/libsqliteJni.so"] = library(alignment=4096)
        self.assert_found("apk: lib/arm64-v8a/libsqliteJni.so is not aligned to 16 KB")

    def test_a_32_bit_library_made_for_4_kb_is_fine(self):
        self.apk_files["lib/armeabi-v7a/libsqliteJni.so"] = library(32, alignment=4096)
        self.assertEqual([], self.findings())

    def test_libraries_placed_for_4_kb(self):
        self.page = 4
        self.assert_found("apk: lib/arm64-v8a/", "apk: lib/x86_64/", "at a multiple of 16 KB", times=2)

    def test_a_forbidden_class(self):
        self.mapping += "com.habitspen.core.data.MemorySessionStore -> c.d:\n"
        self.aab_files[check.MAPPING_IN_BUNDLE] = self.mapping.encode()
        self.assert_found("mapping: MemorySessionStore is in the app")

    def test_a_forbidden_text(self):
        self.apk_files["classes.dex"] = b"...http://10.0.2.2:8000..."
        self.assert_found("apk: classes.dex holds the text '10.0.2.2'")

    def test_a_forbidden_text_stored_as_android_stores_some(self):
        self.apk_files["resources.arsc"] = "Comes in a later stage of the new app.".encode("utf-16-le")
        self.assert_found("apk: resources.arsc holds the text 'Comes in a later stage")

    def test_forbidden_files(self):
        self.apk_files["assets/habits.db"] = b"SQLite"
        self.apk_files["assets/flutter_assets/a.txt"] = b"x"
        self.aab_files["base/assets/upload.jks"] = b"key"
        self.assert_found("assets/habits.db", "flutter_assets", "upload.jks", times=3)

    def test_a_password_in_a_settings_file(self):
        self.aab_files["base/root/key.properties"] = b"storePassword=x"
        self.assert_found("aab: base/root/key.properties holds a password")

    def test_a_file_of_no_use_on_a_phone(self):
        self.apk_files["META-INF/androidx.core_core.version"] = b"1"
        self.apk_files["kotlin-tooling-metadata.json"] = b"{}"
        self.apk_files["DebugProbesKt.bin"] = b"x"
        self.assert_found("androidx.core_core.version", "kotlin-tooling", "DebugProbesKt", times=3)

    def test_a_sound_and_the_icon_shrunk_away(self):
        self.apk_files["res/hp_chime.wav"] = b""
        del self.resources["drawable/ic_stat_habit"]
        del self.aab_files["base/res/raw/hp_marimba.wav"]
        self.assert_found("apk: raw/hp_chime", "apk: drawable/ic_stat_habit", "aab: raw/hp_marimba", times=3)

    def test_a_missing_font_and_profile(self):
        del self.resources["font/outfit_regular"]
        del self.apk_files["assets/dexopt/baseline.prof"]
        self.assert_found("the font outfit is missing", "baseline.prof is missing", times=2)

    def test_too_big(self):
        self.apk_files["res/picture.png"] = random.Random(1).randbytes(100_000)
        self.assertEqual([], self.findings())
        with zipfile.ZipFile(self.folder / "app.apk") as archive:
            sizes = check.download_sizes(archive)
        self.budget = {chip: int(size / 1.019) for chip, size in sizes.items()}
        self.assertEqual([], self.findings(), "1.9 % more is allowed")
        self.budget["arm64-v8a"] = int(sizes["arm64-v8a"] / 1.03)
        self.assert_found("size: arm64-v8a")

    def test_no_budget(self):
        self.budget = {}
        self.assert_found("no line for arm64-v8a", times=3)

    def test_no_mapping_in_the_bundle(self):
        del self.aab_files[check.MAPPING_IN_BUNDLE]
        self.assert_found("aab: the mapping is missing")

    def test_a_mapping_of_another_build(self):
        self.aab_files[check.MAPPING_IN_BUNDLE] = b"other -> x:\n"
        self.assert_found("aab: its mapping is not the one of this build")

    def test_an_apk_font_name_without_the_actual_file_is_not_enough(self):
        del self.apk_files["res/f1.ttf"]
        self.assertIn("apk: the font outfit is missing", self.findings())

    def test_the_play_bundle_needs_the_fonts_too(self):
        del self.aab_files["base/res/font/urbanist_bold.ttf"]
        self.assertIn("aab: the font urbanist is missing", self.findings())

    def test_who_signed_it(self):
        self.assertEqual([], list(check.check_signers(check.SIGNER, check.SIGNER, signed=True)))
        self.assertEqual([], list(check.check_signers("", "", signed=False)))
        for signer, who in {
            "CN=Habits Pen phone test build": "the phone-test key",
            "CN=Android Debug, O=Android, C=US": "Android's debug key",
            "": "nobody",
        }.items():
            found = list(check.check_signers(signer, check.SIGNER, signed=True))
            self.assertEqual(1, len(found))
            self.assertIn(who, found[0])
        self.assertEqual(2, len(list(check.check_signers(check.SIGNER, check.SIGNER, signed=False))))

    def test_the_version_code_is_computed_as_gradle_does(self):
        self.assertEqual(5_000_000, check.version_code_of("5.0.0"))
        self.assertEqual(5_010_200, check.version_code_of("5.1.2"))


if __name__ == "__main__":
    unittest.main()
