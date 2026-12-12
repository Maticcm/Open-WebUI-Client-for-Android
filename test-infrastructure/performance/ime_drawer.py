"""Reproduce the empty chat, IME, drawer and search journey on disposable Pixel AVDs."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


PACKAGE = "com.maticcm.openwebuiclient"
AVDS = {"OpenWebUI_Pixel7_API34": "1080x2400", "OpenWebUI_Pixel10_API37_2": "1080x2424"}
STEPS = (
    "tap 540 1000", "keyevent 4", "tap 60 196", "tap 250 328", "text bicycle",
    "keyevent 4", "keyevent 4", "tap 955 790", "tap 60 196", "tap 955 790",
)


def summary(report):
    # A process-wide histogram is followed by per-window histograms on Android 14.
    if report.count("** Graphics info for pid ") > 1:
        raise ValueError("Expected gfxinfo from one process")
    report = report.partition("\nWindow:")[0]

    def metric(name):
        matches = re.findall(r"^" + re.escape(name) + r":[ \t]*(\d+)(?:ms)?(?=\s|$)", report, re.MULTILINE)
        if len(matches) != 1:
            raise ValueError(f"Missing or ambiguous gfxinfo field {name}")
        return int(matches[0])

    frames = metric("Total frames rendered")
    janky = metric("Janky frames")
    if frames < 10 or janky > frames:
        raise ValueError("Insufficient or invalid frame statistics")
    percentiles = [metric(f"{p}th percentile") for p in (50, 90, 95, 99)]
    if sorted(percentiles) != percentiles or not percentiles[0]:
        raise ValueError("Invalid frame percentiles")
    return {
        "frames": frames, "janky": janky, "miss_percent": round(100 * janky / frames, 2),
        **dict(zip(("p50_ms", "p90_ms", "p95_ms", "p99_ms"), percentiles)),
        "within_60hz_budget": 100 * janky <= 5 * frames and percentiles[2] <= 32,
    }


def capture(serial, directory, helper):
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("A local emulator serial is required")
    if directory.resolve().is_relative_to(Path(__file__).resolve().parents[2]):
        raise ValueError("Keep performance evidence outside the repository")

    def adb(*args):
        return subprocess.check_output(["adb", "-s", serial, *args], timeout=20).decode("utf-8")

    def shell(*args):
        return adb("shell", *args)

    avd = adb("emu", "avd", "name").splitlines()[0]
    if avd not in AVDS or shell("getprop", "ro.kernel.qemu").strip() != "1":
        raise ValueError("Use a calibrated disposable Pixel 7 or Pixel 10 AVD")
    if shell("wm", "size").strip() != f"Physical size: {AVDS[avd]}" or \
            shell("wm", "density").strip() != "Physical density: 420":
        raise ValueError(f"Restore the standard {avd} size and density")
    if shell("settings", "get", "system", "font_scale").strip() not in ("null", "1.0", "1"):
        raise ValueError("Use the default system font scale")
    package_info = shell("dumpsys", "package", PACKAGE)
    if "DEBUGGABLE" in package_info or "versionCode=" not in package_info:
        raise ValueError("Install a release build before measuring")
    for scale in ("animator_duration_scale", "transition_animation_scale", "window_animation_scale"):
        value = shell("settings", "get", "global", scale).strip()
        if value != "null" and float(value) != 1:
            raise ValueError(f"Non-default {scale}")

    def require_empty_chat():
        # Never save the hierarchy. It contains account names and history.
        xml = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        root = ET.fromstring(xml[xml.index("<?xml"):xml.index("</hierarchy>") + len("</hierarchy>")])
        for node in root.iter("node"):
            if node.get("package") != PACKAGE or node.get("content-desc") != "Message":
                continue
            x0, y0, x1, y1 = map(int, re.findall(r"\d+", node.get("bounds")))
            if x0 <= 540 <= x1 and y0 <= 1000 <= y1 and not node.get("text"):
                return
        raise RuntimeError("The blank new-chat editor was not found at its expected position")

    require_empty_chat()
    directory.mkdir(parents=True, exist_ok=False)
    metadata = {
        "avd": avd, "size": AVDS[avd], "density": 420,
        "fingerprint": shell("getprop", "ro.build.fingerprint").strip(),
        "package": PACKAGE,
        "version": [line.strip() for line in package_info.splitlines()
                    if line.strip().startswith(("versionCode=", "versionName="))],
        "trace": bool(helper),
    }
    (directory / "device.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    shell("dumpsys", "gfxinfo", PACKAGE, "reset")
    process = None
    if helper:
        config = Path(__file__).with_name("ime_drawer.pbtxt")
        config_copy = directory / "trace.pbtxt"
        config_copy.write_bytes(config.read_text(encoding="ascii").encode("ascii"))
        process = subprocess.Popen([
            sys.executable, str(helper.resolve()), "--serial", serial, "-n", "-u",
            "-c", str(config_copy), "-o", str(directory / "journey.pftrace"),
        ])
    try:
        time.sleep(1.4)
        with (directory / "steps.tsv").open("w", encoding="ascii") as steps:
            for action in STEPS:
                if process and process.poll() is not None:
                    raise RuntimeError("Perfetto stopped before the end of the journey")
                steps.write(shell("cat", "/proc/uptime").split()[0] + "\t" + action + "\n")
                shell("input", *action.split())
                time.sleep(.85)
        if process and process.poll() is not None:
            raise RuntimeError("Perfetto stopped during the last action")
        report = shell("dumpsys", "gfxinfo", PACKAGE, "framestats")
        (directory / "gfxinfo.txt").write_text(report, encoding="utf-8")
    finally:
        if process and process.wait(timeout=45) != 0:
            raise RuntimeError("Perfetto helper failed")
    require_empty_chat()
    return summary(report)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial")
    parser.add_argument("--output", type=Path, help="New evidence directory outside the repository")
    parser.add_argument("--helper", type=Path, help="Optional official record_android_trace helper")
    parser.add_argument("--report", type=Path, help="Analyze a saved gfxinfo report without using ADB")
    parser.add_argument("--gate", action="store_true", help="Fail if the proposed 60 Hz budget is missed")
    args = parser.parse_args()
    if args.report:
        metrics = summary(args.report.read_text(encoding="utf-8"))
    else:
        if not args.serial or not args.output:
            parser.error("Capture requires --serial and --output")
        metrics = capture(args.serial, args.output.resolve(), args.helper)
    print(json.dumps(metrics, indent=2))
    if args.gate and not metrics["within_60hz_budget"]:
        sys.exit("Failed 60 Hz journey budget")
