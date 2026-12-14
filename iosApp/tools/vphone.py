"""Install and inspect the native client in an already running local vphone VM."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import time
import zipfile

APP = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(APP))
from verify_ipa import BUNDLE, TEST_BUNDLE, TEST_NAME, inspect_ipa

LOCAL = Path(os.environ.get("LOCALAPPDATA", Path.home()))
TOOLS = Path(os.environ.get("VPHONE_HOME", LOCAL / "Programs/vphone-windows"))
VM = Path(os.environ.get("VPHONE_VM", LOCAL / "vphone-windows/phone"))
CRASH_DIR = "/var/mobile/Library/Logs/CrashReporter"


def daemon(*args):
    return subprocess.check_output(
        [sys.executable, TOOLS / "vphoned.py", *args], text=True, encoding="utf-8", timeout=750
    ).strip()


def rpc(method, **params):
    return json.loads(daemon("rpc", method, json.dumps(params)))


def archives():
    if "OWUI_IPA_DIR" in os.environ:
        return Path(os.environ["OWUI_IPA_DIR"]).glob("*.ipa")
    evidence = Path("D:/Tools/Android-Codex/evidence")
    return [
        *(APP / "build/xcross-ios").glob("*.ipa"),
        *(LOCAL / "OpenWebUI-testing").glob("*.ipa"),
        *evidence.glob("ios-*/OpenWebUI.ipa"),
    ]


def verified_copy(folder, explicit=None, *, local_test=False):
    candidates = [explicit] if explicit else sorted(archives(), key=lambda p: p.stat().st_mtime_ns, reverse=True)
    target = folder / "OpenWebUI.ipa"
    for path in candidates:
        # A newer supporter build must never silently replace the normal test target.
        if explicit is None and path.stem.lower().endswith("-supporter"):
            continue
        try:
            shutil.copyfile(path, target)
            inspect_ipa(target, local_test=local_test)
        except (ValueError, KeyError, OSError, struct.error, zipfile.BadZipFile) as error:
            print(f"Skipped {path}: {error}", file=sys.stderr)
            continue
        print(f"Selected {path}", flush=True)
        return target
    raise ValueError("No verified Open WebUI IPA. Pass an archive explicitly or set OWUI_IPA_DIR.")


def processes(bundle):
    params = {"limit": 500}
    seen = set()
    while True:
        page = rpc("processes.list", **params)
        for item in page["processes"]:
            if item.get("bundle_id"):
                match = item["bundle_id"] == bundle
            else:
                match = item.get("name") in ({"Runner", TEST_NAME} if bundle == TEST_BUNDLE else
                                              {"Runner", "Open WebUI Client", "OpenWebUIHost"})
            if match:
                yield item
        cursor = page.get("next_cursor") or page.get("cursor")
        if not cursor:
            return
        if cursor in seen:
            raise RuntimeError("Repeated process cursor")
        seen.add(cursor)
        params["cursor"] = cursor


def report(bundle, seconds=0, samples=1):
    before = {item["pid"]: item for item in processes(bundle)}
    if not before:
        raise RuntimeError("No client process found. Run crashes and logs to investigate.")
    for index in range(samples if seconds else 0):
        start = time.monotonic()
        time.sleep(seconds)
        after = {item["pid"]: item for item in processes(bundle)}
        elapsed = time.monotonic() - start
        if before.keys() != after.keys():
            raise RuntimeError("Process changed during sample")
        for pid, row in after.items():
            delta = row["cpu_seconds"] - before[pid]["cpu_seconds"]
            if delta < 0 or elapsed <= 0:
                raise RuntimeError("Invalid process counters during sample")
            row["cpu_percent_one_core"] = round(delta * 100 / elapsed, 2)
            row["sample"] = index + 1
            row["elapsed_seconds"] = round(elapsed, 4)
        before = after
        print_samples(before)
    if not seconds:
        print_samples(before)


def print_samples(rows):
    for row in rows.values():
        print(json.dumps({k: row[k] for k in (
            "pid", "name", "bundle_id", "cpu_seconds", "cpu_percent_one_core", "resident_bytes",
            "sample", "elapsed_seconds"
        ) if k in row}), flush=True)


def crashes():
    result = rpc("files.list", path=CRASH_DIR)
    reports = sorted(e["name"] for e in result["entries"]
                     if e["name"].startswith(("Runner-", "Open WebUI Client-", "OpenWebUIHost-")))
    print(json.dumps(reports))


def logs():
    for name in ("serial.log", "qemu.err.log"):
        with (VM / name).open("rb") as stream:
            stream.seek(max(0, stream.seek(0, 2) - 1024 * 1024))
            rows = stream.read().decode(errors="replace").splitlines()
        print(name)
        for row in [r for r in rows if re.search(r"\bRunner\b|openwebui|open webui|vphone: crash:", r, re.I)][-40:]:
            print(row[:500])


def command(stream, name, **args):
    request = {"execute": name}
    if args:
        request["arguments"] = args
    stream.write(json.dumps(request).encode() + b"\n")
    stream.flush()
    while True:
        msg = json.loads(stream.readline())
        if "error" in msg:
            raise RuntimeError(msg["error"])
        if "return" in msg:
            return msg["return"]


def position(x, y):
    return [{"type": "abs", "data": {"axis": axis, "value": int(coord * 32767)}}
            for axis, coord in (("x", x), ("y", y))]


SHORTCUTS = {"paste": ["meta_l", "v"], "select-all": ["meta_l", "a"], "backspace": ["backspace"]}


def type_line(text):
    """Send one US keyboard line to the currently focused guest input."""
    codes = {" ": "spc", ".": "dot", "-": "minus", ",": "comma", "/": "slash",
             ":": "semicolon", "@": "2", "_": "minus", "?": "slash", "!": "1"}
    if not text or len(text) > 512 or any(not (c.isascii() and c.isalnum()) and c not in codes for c in text):
        raise ValueError("Expected 1 to 512 characters from the supported US keyboard subset")
    send_chords([(["shift"] if char.isupper() or char in "@_:?!" else []) +
                 [codes.get(char, char.lower())] for char in text])


def send_chords(chords):
    with socket.create_connection(("127.0.0.1", 4455), timeout=5) as conn, conn.makefile("rwb") as stream:
        if "QMP" not in json.loads(stream.readline()):
            raise RuntimeError("Missing QMP greeting")
        command(stream, "qmp_capabilities")
        for names in chords:
            command(stream, "send-key", keys=[{"type": "qcode", "data": key} for key in names],
                    **{"hold-time": 65})
            time.sleep(.19)


def gesture(x, y, end=None, ms=300):
    if not all(0 <= n <= 1 for n in (x, y, *(end or ()))) or not 1 <= ms <= 5000:
        raise ValueError("Use coordinates 0..1 and durations 1..5000 ms")
    with socket.create_connection(("127.0.0.1", 4455), timeout=5) as conn, conn.makefile("rwb") as stream:
        if "QMP" not in json.loads(stream.readline()):
            raise RuntimeError("Missing QMP greeting")
        command(stream, "qmp_capabilities")

        def button(down):
            command(stream, "input-send-event", events=[{"type": "btn", "data": {"button": "left", "down": down}}])

        command(stream, "input-send-event", events=position(x, y))
        time.sleep(.05)
        try:
            button(True)
            if end is None:
                time.sleep(.12)
            else:
                steps = max(2, round(ms * .06))
                start = time.monotonic()
                for step in range(1, steps + 1):
                    t = step / steps
                    time.sleep(max(0, start + t * ms / 1000 - time.monotonic()))
                    command(stream, "input-send-event", events=position(
                        x + (end[0] - x) * t, y + (end[1] - y) * t))
        finally:
            button(False)


def record_guest(output, seconds):
    """Sample the guest display with measured timestamps. Never capture the Windows desktop."""
    if not .5 <= seconds <= 30 or output.suffix.lower() != ".mp4":
        raise ValueError("Choose an MP4 destination and a duration between 0.5 and 30 seconds")
    if output.exists():
        raise ValueError("Choose a new recording path")
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("Recording needs FFmpeg on PATH")
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as work:
        timeline = []
        start = time.monotonic()
        while time.monotonic() - start < seconds and len(timeline) < 300:
            frame = Path(work) / f"capture-{len(timeline)}.jpg"
            daemon("screenshot", frame)
            timeline.append((time.monotonic(), frame.name))
        if len(timeline) < 2:
            raise RuntimeError("Insufficient frames. Increase the sample duration")
        with (Path(work) / "frames.txt").open("w", encoding="ascii") as manifest:
            for (at, name), (following, _) in zip(timeline, timeline[1:]):
                print(f"file {name}", f"duration {following - at:.6f}", sep=chr(10), file=manifest)
            print(f"file {timeline[-1][1]}", file=manifest)
        subprocess.run([ffmpeg, "-nostdin", "-v", "error", "-n", "-f", "concat", "-i", "frames.txt",
                        "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-fps_mode", "vfr", "-pix_fmt", "yuv420p",
                        "-c:v", "libx264", "-threads", "2", str(output.resolve())], cwd=work, check=True, timeout=90)
        print(json.dumps({"samples": len(timeline), "span_seconds": timeline[-1][0] - timeline[0][0]}))


def cli(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local-test", action="store_true", help="Target only the isolated HTTP test app")
    sub = parser.add_subparsers(dest="op", required=True)
    for op in ("launch", "status", "logs", "crashes", "health"):
        sub.add_parser(op)
    for op in ("install", "verify"):
        sub.add_parser(op).add_argument("ipa", type=Path, nargs="?")
    sub.add_parser("restart-test", help="Terminate and relaunch only the isolated test app")
    sub.add_parser("type", help="Read one US keyboard line from stdin without pressing Return")
    sub.add_parser("shortcut", help="Edit the focused field using the guest keyboard").add_argument(
        "key", choices=SHORTCUTS)
    record = sub.add_parser("record", help="Sample only the virtual iPhone display into a new MP4")
    record.add_argument("output", type=Path)
    record.add_argument("seconds", type=float)
    sub.add_parser("shot").add_argument("output", type=Path)
    perf = sub.add_parser("perf")
    perf.add_argument("seconds", type=float, nargs="?", default=3)
    perf.add_argument("--samples", type=int, default=1)
    for op in ("tap", "swipe", "hold"):
        cmd = sub.add_parser(op)
        cmd.add_argument("x", type=float)
        cmd.add_argument("y", type=float)
        if op == "swipe":
            cmd.add_argument("end", nargs=2, type=float)
            cmd.add_argument("ms", type=int, nargs="?", default=300)
    args = parser.parse_args(argv)
    bundle = TEST_BUNDLE if args.local_test else BUNDLE
    if args.op in ("install", "verify"):
        with tempfile.TemporaryDirectory() as folder:
            ipa = verified_copy(Path(folder), args.ipa, local_test=args.local_test)
            if args.op == "install":
                print(daemon("install", ipa, "--launch", bundle))
    elif args.op == "restart-test":
        if not args.local_test:
            raise ValueError("Only the disposable --local-test app may be restarted")
        before = {item["pid"] for item in processes(TEST_BUNDLE) if item.get("bundle_id") == TEST_BUNDLE}
        if not before:
            raise RuntimeError("Start the disposable app before testing restart")
        result = rpc("apps.terminate", bundle_id=TEST_BUNDLE)
        if result.get("killed") != TEST_BUNDLE or not before.intersection(result.get("pids", [])):
            raise RuntimeError("Could not verify test process termination")
        time.sleep(2)
        launched = rpc("apps.launch", bundle_id=TEST_BUNDLE)
        if not launched.get("frontmost_verified") or not launched.get("pid") or launched["pid"] in before:
            raise RuntimeError("Test app did not return in a fresh foreground process")
        print(json.dumps({"previous": sorted(before), "current": launched["pid"]}))
    elif args.op == "launch":
        print(rpc("apps.launch", bundle_id=bundle))
    elif args.op == "health":
        print(daemon("health"))
    elif args.op == "record":
        record_guest(args.output, args.seconds)
    elif args.op == "shot":
        output = args.output.resolve()
        output.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["powershell.exe", "-NoProfile", "-File", TOOLS / "vphone-ctl.ps1",
                        "-Screenshot", output], check=True, timeout=60)
    elif args.op == "type":
        type_line(sys.stdin.readline(515).rstrip("\r\n"))
    elif args.op == "shortcut":
        send_chords([SHORTCUTS[args.key]])
    elif args.op == "tap":
        gesture(args.x, args.y)
    elif args.op == "hold":
        gesture(args.x, args.y, (args.x, args.y), 900)
    elif args.op == "swipe":
        gesture(args.x, args.y, args.end, args.ms)
    elif args.op == "logs":
        logs()
    elif args.op == "crashes":
        crashes()
    elif args.op == "status":
        report(bundle)
    elif args.op == "perf":
        if not .1 <= args.seconds <= 300:
            parser.error("Use a sample duration between 0.1 and 300 seconds")
        if not 1 <= args.samples <= 100 or args.samples * args.seconds > 300:
            parser.error("Use 1 to 100 intervals totaling at most 300 seconds")
        report(bundle, args.seconds, args.samples)


if __name__ == "__main__":
    try:
        cli()
    except (OSError, RuntimeError, ValueError, KeyError, subprocess.SubprocessError) as error:
        sys.exit(f"vphone: {error}")
