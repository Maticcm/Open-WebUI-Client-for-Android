import csv
import json
from pathlib import Path
import unittest
from unittest.mock import Mock

import android_startup as bench


AVD = "OpenWebUI_Pixel10_API37_2"
SERIAL = "emulator-5554"
LAUNCH = f"""Starting: Intent {{ cmp={bench.ACTIVITY} }}
Status: ok
LaunchState: COLD
Activity: {bench.ACTIVITY}
TotalTime: 450
WaitTime: 533
Complete"""
MEMORY = f"""** MEMINFO in pid 1996 [{bench.PACKAGE}] **
     TOTAL PSS:    75823            TOTAL RSS:   197752      TOTAL SWAP (KB):        0"""


class StartupTest(unittest.TestCase):
    def fake_adb(self, final_digest=None):
        digest = "f" * 64
        return Mock(side_effect=[
            AVD + "\r\nOK", "package:/data/app/~~abc==/pkg-X_2==/base.apk",
            digest + "  /data/app/private/base.apk", "build", "123",
            "flags=[ DEBUGGABLE HAS_CODE ]", "8.96 6.46 3.75 2/2627 20507",
            LAUNCH, MEMORY, LAUNCH.replace("COLD", "WARM"), MEMORY, final_digest or digest,
        ])

    def test_recorded_baselines(self):
        data = Path(__file__).resolve().parents[1] / "docs" / "performance"
        for name in ("rebooted-baseline", "lazy-network"):
            report = json.loads((data / (name + ".json")).read_text(encoding="utf-8"))
            self.assertEqual(len(report["pairs"]), 5)
            self.assertEqual(report["summary"], bench.summarize(report["pairs"]))
        for phase in ("pre", "post"):
            with (data / ("burst-" + phase + ".csv")).open(encoding="utf-8", newline="") as file:
                rows = list(csv.DictReader(file))
            self.assertEqual(len(rows), 10)
            for row in rows:
                self.assertEqual(int(row["events"]), 2000)
                self.assertGreater(int(row["producer_cpu_ns"]), 0)
                self.assertTrue(1 <= int(row["inline_changes"]) <= 2000)

    def test_paired_report(self):
        adb = self.fake_adb()
        sleep = Mock()
        report = bench.collect(SERIAL, AVD, "debug", 1, adb, sleep)
        self.assertEqual(report["pairs"][0]["cold"], {
            "pid": 1996, "initial_display_ms": 450, "wait_ms": 533,
            "pss_kib": 75823, "rss_kib": 197752,
        })
        self.assertEqual(report["summary"]["warm"]["pss_kib"]["median"], 75823)
        self.assertEqual(report["apk_sha256"], "f" * 64)
        self.assertTrue(report["debuggable"])
        self.assertEqual(report["initial_guest_load_1m"], 8.96)
        self.assertEqual(sleep.call_count, 2)
        adb.assert_any_call("shell", "am", "start", "-W", "-S", "-n", bench.ACTIVITY)
        adb.assert_any_call("shell", "am", "start", "-W", "-f", "0x10008000", "-n", bench.ACTIVITY)

    def test_cannot_mix_builds(self):
        with self.assertRaisesRegex(ValueError, "APK changed"):
            bench.collect(SERIAL, AVD, "debug", 1, self.fake_adb("d" * 64), Mock())

    def test_robust_summary_retains_outlier(self):
        pairs = []
        for value in (450, 470, 9999):
            sample = {"pid": value, "initial_display_ms": value, "pss_kib": 12, "rss_kib": 20}
            pairs.append({"cold": sample, "warm": sample})
        self.assertEqual(bench.summarize(pairs)["cold"]["initial_display_ms"], {
            "median": 470, "median_absolute_deviation": 20, "min": 450, "max": 9999,
        })

    def test_rejects_mismatched_target_before_launch(self):
        adb = Mock(return_value="Other_AVD")
        for serial, avd in (("usb-device", AVD), (SERIAL, "Other_AVD"), (SERIAL, AVD)):
            with self.assertRaises(ValueError):
                bench.collect(serial, avd, "debug", 1, adb)
        adb.assert_called_once_with("emu", "avd", "name")

    def test_rejects_failed_or_wrong_activity_and_missing_memory(self):
        log = LAUNCH + "\n" + MEMORY
        for invalid in (LAUNCH, log.replace("ok", "timeout"), log.replace("COLD", "HOT"),
                        log.replace("MainActivity", "Other"), log.replace("TOTAL PSS", "OTHER")):
            with self.assertRaises(ValueError):
                bench.parse_sample("cold", invalid)

    def test_warm_requires_same_process(self):
        with self.assertRaises(ValueError):
            bench.summarize([{"cold": {"pid": 1}, "warm": {"pid": 2}}])


if __name__ == "__main__":
    unittest.main()
