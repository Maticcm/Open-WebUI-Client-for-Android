"""Check an xcross unsigned device archive before handing it to a signer."""
import argparse
import hashlib
from pathlib import Path
import plistlib
import re
import struct
import zipfile


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def inspect_ipa(path):
    with zipfile.ZipFile(path) as archive:
        files = archive.namelist()
        plists = [p for p in files if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", p)]
        require(len(plists) == 1, "Expected exactly one application")
        directory = plists[0].removesuffix("Info.plist")
        info = plistlib.loads(archive.read(plists[0]))
        require(info["CFBundleIdentifier"] == "com.maticcm.openwebuiclient", "Wrong app ID")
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
    inspect_ipa(parser.parse_args().archive)
