"""Repeat cold/warm starts on a disposable Android emulator without clearing storage.

Run in the Android shell, for example:
python tools/android_startup.py --serial emulator-5554 --avd OpenWebUI_Pixel10_API37_2 \
    --scenario signed-in-lab-debug --output startup.json

The scenario should identify build variant, fixture, login and load conditions.
TotalTime measures initial display, not chat readiness. Memory is one snapshot
three seconds after am start returns. The script ends and recreates app tasks.
"""

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import re
import statistics
import subprocess
import time


PACKAGE = "com.maticcm.openwebuiclient"
ACTIVITY = PACKAGE + "/.MainActivity"
SETTLE_SECONDS = 3
# API 24 lacks launch-state and RSS fields.
AVDS = {
    "OpenWebUI_Pixel10_API37_2", "OpenWebUI_Pixel7_API34",
    "OpenWebUI_PixelTablet_API37_2", "OpenWebUI_Pixel10Fold_API37_2",
}


def parse_sample(mode, log):
    fields = dict(re.findall(r"^(\w+):[ \t]*(.*?)\s*$", log, re.M))
    if (fields.get("Status") != "ok" or fields.get("Activity") != ACTIVITY
            or fields.get("LaunchState") != mode.upper()):
        raise ValueError(f"Incorrect {mode} launch, check status, activity and LaunchState")
    pid = re.search(r"MEMINFO in pid (\d+) \[" + re.escape(PACKAGE) + r"\]", log)
    memory = re.search(r"TOTAL PSS:\s*(\d+)\s+TOTAL RSS:\s*(\d+)", log)
    if not pid or not memory:
        raise ValueError("Missing package memory metrics")
    return {
        "pid": int(pid[1]),
        "initial_display_ms": int(fields["TotalTime"]),
        "wait_ms": int(fields["WaitTime"]),
        "pss_kib": int(memory[1]),
        "rss_kib": int(memory[2]),
    }


def summarize(pairs):
    if not pairs:
        raise ValueError("No complete pairs")
    for pair in pairs:
        if pair["cold"]["pid"] != pair["warm"]["pid"]:
            raise ValueError("Process restarted between cold and warm starts")
    result = {}
    for mode in ("cold", "warm"):
        result[mode] = {}
        for key in ("initial_display_ms", "pss_kib", "rss_kib"):
            values = [pair[mode][key] for pair in pairs]
            median = statistics.median(values)
            result[mode][key] = {
                "median": median,
                "median_absolute_deviation": statistics.median(abs(v - median) for v in values),
                "min": min(values),
                "max": max(values),
            }
    return result


def collect(serial, avd, scenario, iterations, adb, sleep=time.sleep):
    if not re.fullmatch(r"emulator-\d+", serial) or avd not in AVDS:
        raise ValueError("Select a disposable OpenWebUI AVD")
    if adb("emu", "avd", "name").splitlines()[0] != avd:
        raise ValueError("AVD mismatch")

    def shell(*args):
        return adb("shell", *args).strip()

    paths = shell("pm", "path", PACKAGE).splitlines()
    if len(paths) != 1 or not re.fullmatch(r"package:/data/app/[\w./=~+-]+/base\.apk", paths[0]):
        raise ValueError("Install a single APK for this benchmark")
    apk = paths[0].removeprefix("package:")
    digest = shell("sha256sum", apk).split()[0]
    if not re.fullmatch(r"[a-f0-9]{64}", digest):
        raise ValueError("Invalid APK digest")
    result = {
        "schema": 1,
        "started_utc": datetime.now(timezone.utc).isoformat(),
        "scenario": scenario,
        "avd": avd,
        "fingerprint": shell("getprop", "ro.build.fingerprint"),
        "apk_sha256": digest,
        "apk_bytes": int(shell("stat", "-c", "%s", apk)),
        "debuggable": "DEBUGGABLE" in shell("dumpsys", "package", PACKAGE).split(),
        "initial_guest_load_1m": float(shell("cat", "/proc/loadavg").split()[0]),
        "settle_seconds": SETTLE_SECONDS,
        "pairs": [],
    }
    for _ in range(iterations):
        pair = {}
        # NEW_TASK | CLEAR_TASK recreates the activity in the same process.
        for mode, flags in (("cold", ["-S"]), ("warm", ["-f", "0x10008000"])):
            launch = shell("am", "start", "-W", *flags, "-n", ACTIVITY)
            sleep(SETTLE_SECONDS)
            pair[mode] = parse_sample(mode, launch + "\n" + shell("dumpsys", "meminfo", PACKAGE))
        result["pairs"].append(pair)
    if shell("sha256sum", apk).split()[0] != digest:
        raise ValueError("APK changed during benchmark")
    result["summary"] = summarize(result["pairs"])
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    parser.add_argument("--scenario", required=True)
    parser.add_argument("--iterations", type=int, default=10)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.iterations < 1 or args.output.exists():
        parser.error("Choose at least one pair and a new output file")

    def adb(*command):
        return subprocess.check_output(
            ["adb", "-s", args.serial, *command], text=True, timeout=90
        )

    result = collect(args.serial, args.avd, args.scenario, args.iterations, adb)
    with args.output.open("x", encoding="utf-8") as file:
        json.dump(result, file, indent=2)
        file.write("\n")
    print(json.dumps(result["summary"], indent=2))


if __name__ == "__main__":
    main()
