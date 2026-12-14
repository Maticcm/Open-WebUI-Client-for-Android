"""Pin appearance in a copy of the isolated vphone fixture without changing iOS settings."""
import argparse
from pathlib import Path
import plistlib
import re
import shutil
import tempfile
import zipfile

from vphone import inspect_ipa, verified_copy


def make_fixture(source, output, appearance):
    if appearance not in ("Light", "Dark") or output.suffix.lower() != ".ipa":
        raise ValueError("Choose Light or Dark and a new IPA path")
    with tempfile.TemporaryDirectory() as work:
        snapshot = verified_copy(Path(work), source, local_test=True)
        result = Path(work) / "fixture.ipa"
        with zipfile.ZipFile(snapshot) as original, zipfile.ZipFile(result, "w") as fixture:
            for entry in original.infolist():
                data = original.read(entry)
                if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", entry.filename):
                    metadata = plistlib.loads(data)
                    metadata["UIUserInterfaceStyle"] = appearance
                    data = plistlib.dumps(metadata)
                fixture.writestr(entry, data)
        inspect_ipa(result, local_test=True)
        with result.open("rb") as src, output.open("xb") as dest:
            shutil.copyfileobj(src, dest)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("appearance", choices=("Light", "Dark"))
    args = parser.parse_args()
    make_fixture(args.source, args.output, args.appearance)
