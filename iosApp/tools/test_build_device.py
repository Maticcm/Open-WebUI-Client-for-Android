"""Exercise edition selection without requiring xcross or a signing identity."""
import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import build_device


class RunnerTest(unittest.TestCase):
    def test_xcross_has_one_controller_source(self):
        # xcross infers the Objective-C entry class from ComposeUIViewController usage.
        root = Path(__file__).resolve().parents[1] / "composeApp/src/iosMain/kotlin"
        candidates = [p for p in root.rglob("*.kt") if "ComposeUIViewController" in p.read_text(encoding="utf-8")]
        self.assertEqual(candidates, [root / "MainViewController.kt"])
        self.assertIn("fun MainViewController()", candidates[0].read_text(encoding="utf-8"))


class EditionBuildTest(unittest.TestCase):
    def stage(self, source, project):
        (project / "iosApp").mkdir(parents=True)

    def simulate(self, command, *, cwd, check, env=None):
        self.assertTrue(check)
        if command[0] == "sh":
            return
        self.assertEqual(command, ["xcross", "compose", "build", "--configuration", "release", "--ipa"])
        enabled = env["ORG_GRADLE_PROJECT_supporterBuild"]
        self.assertEqual(enabled, self.expected)
        self.assertEqual(env["ORG_GRADLE_PROJECT_independentDistribution"], "true")
        path = cwd / "composeApp/build/generated/supporter/kotlin/SupporterBuild.kt"
        path.parent.mkdir(parents=True)
        path.write_text(f"const val enabled = {self.override or enabled}\nconst val allowSupportLink = true")
        archive = cwd / "build/xcross-ios/OpenWebUI.ipa"
        archive.parent.mkdir(parents=True)
        archive.write_bytes(enabled.encode())

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.output = Path(temporary.name)
        self.override = None
        for obj in (patch.object(build_device, "stage", self.stage),
                    patch.object(build_device.subprocess, "run", self.simulate),
                    patch.object(build_device, "inspect_ipa")):
            self.inspect = obj.start()
            self.addCleanup(obj.stop)

    def test_supporter_then_default_have_separate_archives_and_matching_checksums(self):
        self.expected = "true"
        build_device.build(self.output, True, supporter=True)
        self.expected = "false"
        build_device.build(self.output, True)
        for suffix, data in [("-Supporter", b"true"), ("", b"false")]:
            archive = self.output / f"OWUI-Local-Test{suffix}.ipa"
            self.assertEqual(archive.read_bytes(), data)
            self.assertEqual(archive.with_suffix(".ipa.sha256").read_text(),
                             f"{hashlib.sha256(data).hexdigest()}  {archive.name}\n")
        self.assertEqual(self.inspect.call_count, 2)

    def test_wrong_edition_cannot_replace_previous_archive(self):
        self.expected = "false"
        self.override = "true"
        previous = self.output / "OWUI-Local-Test.ipa"
        previous.write_bytes(b"existing")
        with self.assertRaisesRegex(ValueError, "Unexpected edition"):
            build_device.build(self.output, True)
        self.assertEqual(previous.read_bytes(), b"existing")
        self.inspect.assert_not_called()
