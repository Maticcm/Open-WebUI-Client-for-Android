"""All VM, network and host-control operations are replaced with mocks."""
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import vphone


class VphoneTest(unittest.TestCase):
    def setUp(self):
        for name in ("daemon", "socket", "subprocess", "time"):
            obj = patch.object(vphone, name)
            setattr(self, name, obj.start())
            self.addCleanup(obj.stop)
        self.stdout = patch("sys.stdout", new_callable=io.StringIO)
        self.out = self.stdout.start()
        self.addCleanup(self.stdout.stop)

    def test_install_newest_valid_archive(self):
        with tempfile.TemporaryDirectory() as folder:
            older = Path(folder) / "older.ipa"
            newer = Path(folder) / "newer.ipa"
            older.write_bytes(b"ok")
            newer.write_bytes(b"broken")
            vphone.os.utime(older, (1, 1))

            def check(path):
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
