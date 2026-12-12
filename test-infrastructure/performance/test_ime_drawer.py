"""Offline regression checks for the frame budget and capture guardrails."""
from pathlib import Path
import unittest
from unittest.mock import patch

from ime_drawer import capture, summary


REPORT = """Total frames rendered: 100
Janky frames: 5 (5.00%)
Janky frames (legacy): 99 (99.00%)
50th percentile: 12ms
90th percentile: 24ms
95th percentile: 32ms
99th percentile: 64ms
"""


class BudgetTest(unittest.TestCase):
    def test_use_process_stats_even_when_windows_have_different_counts(self):
        metrics = summary(REPORT + "Window: activity\n" + REPORT.replace(": 100", ": 10"))
        self.assertEqual(100, metrics["frames"])

    def test_inclusive_limits_ignore_legacy_count(self):
        metrics = summary(REPORT)
        self.assertEqual(5, metrics["janky"])
        self.assertTrue(metrics["within_60hz_budget"])
        self.assertFalse(summary(REPORT.replace("32ms", "33ms"))["within_60hz_budget"])

    def test_gate_uses_unrounded_fraction(self):
        metrics = summary(REPORT.replace(": 100", ": 1999").replace(": 5 ", ": 100 "))
        self.assertEqual(5, metrics["miss_percent"])
        self.assertFalse(metrics["within_60hz_budget"])

    def test_reject_incomplete_or_inconsistent_sample(self):
        for report in ("", REPORT * 2, REPORT.replace(": 100", ": 9"),
                       REPORT.replace(": 5 ", ": 101 "), REPORT.replace("32ms", "10ms"),
                       REPORT.replace("24ms", "-1ms"), REPORT.replace("12ms", "0ms")):
            with self.subTest(report=report), self.assertRaises(ValueError):
                summary(report)

    @patch("ime_drawer.subprocess.check_output")
    def test_reject_device_or_in_tree_output_before_adb(self, adb):
        script = Path(__file__).resolve()
        with self.assertRaises(ValueError):
            capture("physical", script.parents[3], None)
        with self.assertRaises(ValueError):
            capture("emulator-5554", script.parent, None)
        adb.assert_not_called()


if __name__ == "__main__":
    unittest.main()
