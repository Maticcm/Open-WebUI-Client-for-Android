"""Validate the public APK and generate its checksum only after all checks pass."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import zipfile

PACKAGE = "com.maticcm.openwebuiclient"
SIGNER = "4f33c16f380ca32b753d0fe5039279327b631b48ef65a1ba84958cc80ae20fa7"


def check(ok, message):
    if not ok:
        raise SystemExit(message)


def verify(apk: Path, build_tools: Path, version: str, code: int):
    def run(name, *args):
        tool = next((build_tools / (name + suffix) for suffix in ("", ".exe", ".bat")
                     if (build_tools / (name + suffix)).is_file()), None)
        check(tool, f"Missing Android build tool {name}")
        return subprocess.check_output([str(tool), *args, str(apk)], text=True, encoding="utf-8", errors="replace")

    check(code > 1, "Version code must exceed every V1 release")
    manifest = run("aapt", "dump", "badging")
    check(f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'" in manifest,
          "Unexpected package or version")
    check("application-debuggable" not in manifest and "testOnly" not in manifest, "Debug/test APK")
    check("launchable-activity: name='" + PACKAGE + ".MainActivity'" in manifest, "Unexpected launcher")
    check("application-label:'Open WebUI Client'" in manifest, "Unexpected app label")
    certs = run("apksigner", "verify", "--print-certs")
    check(re.findall(r"certificate sha-256 digest: ([0-9a-f]+)", certs.lower()) == [SIGNER],
          "Unexpected signing certificate. Do not distribute this file.")
    run("zipalign", "-c", "-P", "16", "4")
    with zipfile.ZipFile(apk) as archive:
        check(archive.testzip() is None, "Damaged APK")
        for entry in archive.namelist():
            check(not entry.endswith((".keystore", ".jks", ".p12", ".pem", ".env")), "Unexpected bundled key file")
            if entry.endswith((".dex", ".arsc")):
                data = archive.read(entry)
                for marker in (b"fixture-model", b"10.0.2.2:18080", b"OWUI_REFERENCE_SECRET", b"onboardinglab"):
                    check(marker not in data, "Lab reference found in release")
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    apk.with_suffix(".apk.sha256").write_text(f"{digest}  {apk.name}\n", encoding="ascii", newline="\n")
    print(f"Verified {PACKAGE} {version} ({code}) with V2 signer. SHA-256 {digest}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--build-tools", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--code", type=int, required=True)
    args = parser.parse_args()
    verify(args.apk, args.build_tools, args.version, args.code)
