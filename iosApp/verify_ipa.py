"""Check an xcross unsigned device archive before handing it to a signer."""
import argparse
import hashlib
from pathlib import Path
import plistlib
import re
import struct
import zipfile

from stage_local_test import APP_ID as TEST_BUNDLE, ATS as TEST_ATS, NAME as TEST_NAME

BUNDLE = "com.maticcm.openwebuiclient"


LAN_ATS = {"NSExceptionDomains": {
    network: {"NSExceptionAllowsInsecureHTTPLoads": True}
    for network in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")
}}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def inspect_ipa(path, *, local_test=False):
    with zipfile.ZipFile(path) as archive:
        files = archive.namelist()
        plists = [p for p in files if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", p)]
        require(len(plists) == 1, "Expected exactly one application")
        directory = plists[0].removesuffix("Info.plist")
        info = plistlib.loads(archive.read(plists[0]))
        require(info["CFBundleIdentifier"] == (TEST_BUNDLE if local_test else BUNDLE), "Wrong app ID")
        require(bool(info.get("NSCameraUsageDescription", "").strip()), "Missing camera purpose string")
        if local_test:
            require(info["CFBundleDisplayName"] == TEST_NAME, "Expected test-only display name")
            require(info.get("NSAppTransportSecurity") == TEST_ATS, "Unexpected test transport policy")
        else:
            require("NSAppTransportSecurity" not in info or info["NSAppTransportSecurity"] == LAN_ATS, "Unexpected production transport exception")
        require(info["CFBundlePackageType"] == "APPL", "Expected an application")
        require(info["CADisableMinimumFrameDurationOnPhone"], "Missing Compose frame rate support")
        require(not any("_CodeSignature/" in p or p.endswith("embedded.mobileprovision")
                        for p in files), "Unexpected profile or signature")
        binary = archive.read(directory + info["CFBundleExecutable"])
        magic, cpu, _, kind, count, size = struct.unpack_from("<6I", binary)
        require((magic, cpu, kind) == (0xfeedfacf, 0x0100000c, 2),
                "Expected a thin ARM64 Mach-O executable")
        offset = 32
        device = entry = False
        for _ in range(count):
            cmd, length = struct.unpack_from("<II", binary, offset)
            require(length >= 8 and offset + length <= len(binary), "Invalid load command")
            require(cmd != 0x1d, "Executable already contains a code signature")
            if cmd == 0x32:  # LC_BUILD_VERSION
                device = struct.unpack_from("<I", binary, offset + 8)[0] == 2  # PLATFORM_IOS
            if cmd == 0x80000028:  # LC_MAIN
                entry = True
            offset += length
        require(offset == 32 + size and device and entry, "Invalid iPhone entry point")
        print(info["CFBundleDisplayName"], info["CFBundleShortVersionString"],
              "build", info["CFBundleVersion"], "iOS", info["MinimumOSVersion"])
        print(f"Unsigned device executable: {len(binary):,} bytes")
        print("SHA256", hashlib.sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--local-test", action="store_true", help="Require the isolated HTTP test variant")
    args = parser.parse_args()
    inspect_ipa(args.archive, local_test=args.local_test)
