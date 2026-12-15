"""All VM, network and host-control operations are replaced with mocks."""
import io
import json
import plistlib
import struct
import zipfile
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import vphone
from verify_ipa import LAN_ATS, TEST_ATS
from stage_local_test import ENDPOINT, stage


class VphoneTest(unittest.TestCase):
    def setUp(self):
        for name in ("daemon", "socket", "subprocess", "time"):
            obj = patch.object(vphone, name)
            setattr(self, name, obj.start())
            self.addCleanup(obj.stop)
        self.stdout = patch("sys.stdout", new_callable=io.StringIO)
        self.out = self.stdout.start()
        self.addCleanup(self.stdout.stop)

    def test_record_preserves_existing_clip(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "example.mp4"
            output.write_bytes(b"keep")
            with self.assertRaises(ValueError):
                vphone.cli(["record", str(output), "3"])
            self.assertEqual(output.read_bytes(), b"keep")
            self.daemon.assert_not_called()

    def test_record_uses_guest_frames_and_elapsed_time(self):
        self.time.monotonic.side_effect = [0, 0, .1, .2, .75, 1]
        with tempfile.TemporaryDirectory() as folder, patch("shutil.which", return_value="ffmpeg"):
            def inspect(command, cwd, **kwargs):
                self.assertIn("duration 0.650000", (Path(cwd) / "frames.txt").read_text())
                self.assertIn("-n", command)
            self.subprocess.run.side_effect = inspect
            vphone.cli(["record", str(Path(folder) / "guest.mp4"), "1"])
            self.assertEqual([call.args[0] for call in self.daemon.call_args_list], ["screenshot"] * 2)
            self.subprocess.run.assert_called_once()

    def test_hold_keeps_pointer_still(self):
        with patch.object(vphone, "gesture") as gesture:
            vphone.cli(["hold", ".25", ".45"])
            gesture.assert_called_once_with(.25, .45, (.25, .45), 900)

    def test_restart_rejects_production(self):
        with self.assertRaises(ValueError):
            vphone.cli(["restart-test"])
        self.daemon.assert_not_called()

    def test_restart_checks_process_identity(self):
        bundle = vphone.TEST_BUNDLE
        self.daemon.side_effect = [
            json.dumps({"processes": [{"pid": 10, "bundle_id": bundle}]}),
            json.dumps({"killed": bundle, "pids": [10]}),
            json.dumps({"frontmost_verified": True, "pid": 11}),
        ]
        vphone.cli(["--local-test", "restart-test"])
        self.assertEqual(json.loads(self.out.getvalue())["current"], 11)

    def test_keyboard_rejects_unsupported_text_before_contact(self):
        for text in ("", "a" * 513, "abc\ndef", "abc💬"):
            with self.assertRaises(ValueError):
                vphone.type_line(text)
        self.socket.create_connection.assert_not_called()

    def test_keyboard_uses_shift_without_submitting_input(self):
        conn = self.socket.create_connection.return_value.__enter__.return_value
        stream = conn.makefile.return_value.__enter__.return_value
        stream.readline.return_value = b'{"QMP":{}}'
        with patch.object(vphone, "command") as send:
            vphone.type_line("a@.")
        events = [c.kwargs["keys"] for c in send.call_args_list[1:]]
        self.assertEqual([[k["data"] for k in chord] for chord in events], [["a"], ["shift", "2"], ["dot"]])

    def test_guest_edit_shortcuts_never_send_return(self):
        with patch.object(vphone, "send_chords") as send:
            for name in ("paste", "select-all", "backspace"):
                vphone.cli(["shortcut", name])
        self.assertEqual([call.args[0] for call in send.call_args_list],
                         [[["meta_l", "v"]], [["meta_l", "a"]], [["backspace"]]])

    def test_supporter_archive_needs_explicit_selection(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(vphone, "inspect_ipa"):
            root = Path(folder)
            supporter = root / "OpenWebUI-Supporter.ipa"
            supporter.write_bytes(b"supporter")
            with patch.dict(vphone.os.environ, OWUI_IPA_DIR=folder), tempfile.TemporaryDirectory() as dest:
                with self.assertRaises(ValueError):
                    vphone.verified_copy(Path(dest))
                self.assertEqual(vphone.verified_copy(Path(dest), supporter).read_bytes(), b"supporter")
                regular = root / "OpenWebUI.ipa"
                regular.write_bytes(b"regular")
                vphone.os.utime(regular, (1, 1))
                self.assertEqual(vphone.verified_copy(Path(dest)).read_bytes(), b"regular")

    def test_install_newest_valid_archive(self):
        with tempfile.TemporaryDirectory() as folder:
            older = Path(folder) / "older.ipa"
            newer = Path(folder) / "newer.ipa"
            older.write_bytes(b"ok")
            newer.write_bytes(b"broken")
            vphone.os.utime(older, (1, 1))

            def check(path, *, local_test):
                self.assertFalse(local_test)
                if path.read_bytes() != b"ok":
                    raise ValueError("fixture")

            def install(op, path, launch, bundle):
                self.assertEqual((op, launch, bundle), ("install", "--launch", vphone.BUNDLE))
                self.assertEqual(path.read_bytes(), b"ok")
                self.assertNotEqual(path, older)

            self.daemon.side_effect = install
            with patch.dict(vphone.os.environ, OWUI_IPA_DIR=folder), patch.object(
                    vphone, "inspect_ipa", side_effect=check), patch("sys.stderr", io.StringIO()):
                vphone.cli(["install"])
                with self.assertRaises(ValueError):
                    vphone.cli(["install", str(newer)])
                self.daemon.assert_called_once()

    def test_staged_local_build_is_isolated_and_opt_in(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder) / "isolated"
            source = vphone.APP.parent
            stage(source, root)
            chat = Path("iosApp/composeApp/src/iosMain/kotlin/MainViewController.kt")
            self.assertNotIn("local-test-receipt-failure", (source / chat).read_text(encoding="utf-8"))
            self.assertEqual((root / chat).read_text(encoding="utf-8").count("local-test-receipt-failure"), 1)
            info = Path("iosApp/host/Info.plist")
            self.assertEqual(plistlib.loads((source / info).read_bytes())["NSAppTransportSecurity"], LAN_ATS)
            self.assertEqual(plistlib.loads((root / info).read_bytes())["NSAppTransportSecurity"], TEST_ATS)
            kotlin = Path("iosApp/composeApp/src/iosMain/kotlin")
            network = (root / kotlin / "DarwinChat.kt").read_text(encoding="utf-8")
            self.assertEqual(network, (source / kotlin / "DarwinChat.kt").read_text(encoding="utf-8"))
            self.assertIn("host.confirmLocalSignIn", (root / kotlin / "MainViewController.kt").read_text(encoding="utf-8"))
            self.assertNotIn(ENDPOINT, (source / kotlin / "DarwinChat.kt").read_text(encoding="utf-8"))
            ui = (root / kotlin / "MainViewController.kt").read_text(encoding="utf-8")
            self.assertIn("DarwinChat(persist = false, onUploadReceipt =", ui)
            self.assertIn('Action("Use HTTP test server"', ui)
            self.assertIn("Sign in over HTTP", ui)
            self.assertIn("probeDraftStorage()", ui)
            self.assertTrue((root / kotlin / "DraftProbe.kt").is_file())
            self.assertFalse((source / kotlin / "DraftProbe.kt").exists())
            with self.assertRaises(FileExistsError):
                stage(source, root)
            with self.assertRaises(ValueError):
                stage(source, source / "iosApp")

    def test_local_test_requires_separate_identity_and_scoped_transport_policy(self):
        info = {
            "CFBundleIdentifier": vphone.TEST_BUNDLE, "CFBundleDisplayName": vphone.TEST_NAME,
            "CFBundleExecutable": "Runner", "CFBundlePackageType": "APPL",
            "NSCameraUsageDescription": "Take photos for this chat.",
            "CADisableMinimumFrameDurationOnPhone": True, "NSAppTransportSecurity": TEST_ATS,
            "CFBundleVersion": "2", "CFBundleShortVersionString": "2.0", "MinimumOSVersion": "15.0",
        }
        binary = (struct.pack("<8I", 0xfeedfacf, 0x0100000c, 0, 2, 2, 48, 0, 0)
                  + struct.pack("<6I", 0x32, 24, 2, 0, 0, 0)
                  + struct.pack("<6I", 0x80000028, 24, 0, 0, 0, 0))
        with tempfile.TemporaryDirectory() as folder, patch("sys.stderr", io.StringIO()):
            path = Path(folder) / "test.ipa"

            def fixture():
                with zipfile.ZipFile(path, "w") as archive:
                    archive.writestr("Payload/Test.app/Info.plist", plistlib.dumps(info))
                    archive.writestr("Payload/Test.app/Runner", binary)

            fixture()
            from appearance_fixture import make_fixture
            dark = Path(folder) / "dark.ipa"
            make_fixture(path, dark, "Dark")
            with zipfile.ZipFile(dark) as archive:
                self.assertEqual(archive.read("Payload/Test.app/Runner"), binary)
                self.assertEqual(plistlib.loads(archive.read("Payload/Test.app/Info.plist"))["UIUserInterfaceStyle"], "Dark")
            with self.assertRaises(FileExistsError):
                make_fixture(path, dark, "Light")
            with self.assertRaises(ValueError):
                vphone.cli(["install", str(path)])
            self.daemon.assert_not_called()
            vphone.cli(["--local-test", "install", str(path)])
            self.assertEqual(self.daemon.call_args.args[-1], vphone.TEST_BUNDLE)
            self.daemon.reset_mock()
            purpose = info.pop("NSCameraUsageDescription")
            fixture()
            with self.assertRaisesRegex(ValueError, "Missing camera purpose"):
                vphone.inspect_ipa(path, local_test=True)
            with self.assertRaises(ValueError):
                vphone.cli(["--local-test", "install", str(path)])
            self.daemon.assert_not_called()
            info["NSCameraUsageDescription"] = purpose
            info["NSAppTransportSecurity"] = {"NSAllowsArbitraryLoads": True}
            fixture()
            with self.assertRaises(ValueError):
                vphone.cli(["--local-test", "install", str(path)])
            info["CFBundleIdentifier"] = vphone.BUNDLE
            fixture()
            with self.assertRaises(ValueError):
                vphone.cli(["install", str(path)])
            info["NSAppTransportSecurity"] = LAN_ATS
            fixture()
            vphone.cli(["verify", str(path)])
            for policy in (TEST_ATS, {"NSExceptionDomains": {"0.0.0.0/0": {"NSExceptionAllowsInsecureHTTPLoads": True}}},
                           {**LAN_ATS, "NSAllowsArbitraryLoads": True}):
                info["NSAppTransportSecurity"] = policy
                fixture()
                with self.assertRaises(ValueError):
                    vphone.cli(["verify", str(path)])
            info.pop("NSAppTransportSecurity")
            fixture()
            with self.assertRaises(ValueError):
                vphone.cli(["--local-test", "install", str(path)])
            self.daemon.assert_not_called()

    def test_local_test_launch_and_status(self):
        self.daemon.return_value = "{}"
        vphone.cli(["--local-test", "launch"])
        self.assertEqual(json.loads(self.daemon.call_args.args[-1]), {"bundle_id": vphone.TEST_BUNDLE})
        self.daemon.return_value = json.dumps({"processes": [
            {"pid": 1, "bundle_id": vphone.BUNDLE}, {"pid": 2, "bundle_id": vphone.TEST_BUNDLE}
        ]})
        self.out.truncate(0)
        self.out.seek(0)
        vphone.cli(["--local-test", "status"])
        self.assertEqual(json.loads(self.out.getvalue())["pid"], 2)

    def test_invalid_coordinates_never_contact_guest(self):
        for args in (["tap", "-0.1", "0"], ["swipe", "0", "1", "nan", "0"]):
            with self.assertRaises(ValueError):
                vphone.cli(args)
        self.socket.create_connection.assert_not_called()

    def qmp(self, *responses):
        stream = self.socket.create_connection.return_value.__enter__.return_value.makefile.return_value.__enter__.return_value
        stream.readline.side_effect = [b'{"QMP":{}}', b'{"event":"ignore"}', *responses]
        return stream

    def test_swipe_reaches_end_and_releases(self):
        stream = self.qmp(*[b'{"return":{}}'] * 6)
        self.time.monotonic.return_value = 0
        vphone.cli(["swipe", "0", "1", "0.5", "0", "20"])
        self.socket.create_connection.assert_called_once_with(("127.0.0.1", 4455), timeout=5)
        sent = [json.loads(c.args[0]) for c in stream.write.call_args_list]
        self.assertEqual(sent[0]["execute"], "qmp_capabilities")
        self.assertEqual(sent[-2]["arguments"]["events"], vphone.position(.5, 0))
        self.assertFalse(sent[-1]["arguments"]["events"][0]["data"]["down"])

    def test_release_even_if_drag_fails(self):
        ok = b'{"return":{}}'
        stream = self.qmp(ok, ok, ok, b'{"error":"failed"}', ok)
        self.time.monotonic.return_value = 0
        with self.assertRaises(RuntimeError):
            vphone.cli(["swipe", "0", "0", "1", "1"])
        release = json.loads(stream.write.call_args.args[0])
        self.assertFalse(release["arguments"]["events"][0]["data"]["down"])

    def test_process_paging_and_cpu(self):
        self.daemon.side_effect = [
            '{"processes":[{"pid":1,"name":"Runner","bundle_id":"other"}],"next_cursor":"b"}',
            '{"processes":[{"pid":2,"name":"Runner","cpu_seconds":1}]}',
            '{"processes":[{"pid":2,"name":"Runner","cpu_seconds":1.5}]}',
        ]
        self.time.monotonic.side_effect = [5, 7]
        vphone.cli(["perf", "2"])
        self.assertEqual(json.loads(self.out.getvalue())["cpu_percent_one_core"], 25)

    def test_cpu_intervals_use_previous_read_and_reject_counter_reset(self):
        self.daemon.side_effect = [
            json.dumps({"processes": [{"pid": 2, "bundle_id": vphone.TEST_BUNDLE, "cpu_seconds": cpu,
                                       "resident_bytes": 2048}]}) for cpu in [1, 1.5, 2.5, .5]
        ]
        self.time.monotonic.side_effect = [5, 7, 7, 9, 9, 11]
        with self.assertRaisesRegex(RuntimeError, "counters"):
            vphone.cli(["--local-test", "perf", "2", "--samples", "3"])
        rows = [json.loads(line) for line in self.out.getvalue().splitlines()]
        self.assertEqual([row["cpu_percent_one_core"] for row in rows], [25, 50])
        self.assertEqual([row["sample"] for row in rows], [1, 2])
        self.assertEqual(rows[1]["elapsed_seconds"], 2)

    def test_cpu_intervals_reject_new_process(self):
        self.daemon.side_effect = [
            json.dumps({"processes": [{"pid": pid, "bundle_id": vphone.TEST_BUNDLE, "cpu_seconds": 1}]})
            for pid in (1, 2)
        ]
        self.time.monotonic.side_effect = [0, 1]
        with self.assertRaisesRegex(RuntimeError, "Process changed"):
            vphone.cli(["--local-test", "perf", "1", "--samples", "2"])

    def test_missing_process_fails(self):
        self.daemon.return_value = '{"processes":[]}'
        with self.assertRaises(RuntimeError):
            vphone.cli(["status"])

    def test_screenshot_path_kept_as_one_argument(self):
        with tempfile.TemporaryDirectory() as folder:
            image = Path(folder) / "example shot.jpg"
            vphone.cli(["shot", str(image)])
            command = self.subprocess.run.call_args.args[0]
            self.assertEqual(command[-2:], ["-Screenshot", image.resolve()])

    def test_crashes_filtered(self):
        self.daemon.return_value = '{"entries":[{"name":"Runner-1.ips"},{"name":"Other-2.ips"}]}'
        vphone.cli(["crashes"])
        self.assertEqual(json.loads(self.out.getvalue()), ["Runner-1.ips"])


if __name__ == "__main__":
    unittest.main()
