"""Build on the Linux filesystem in WSL and hand a verified snapshot to Windows."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "iosApp"))
from stage_local_test import stage
from verify_ipa import inspect_ipa


def build(destination, local):
    with tempfile.TemporaryDirectory(prefix="owui-") as work:
        project = Path(work) / "project"
        if local:
            stage(ROOT, project)
        else:
            for path in ("gradlew", "gradle/libs.versions.toml", "gradle/wrapper",
                         "shared/src/commonMain", "shared/src/commonTest", "iosApp"):
                source = ROOT / path
                target = project / path
                target.parent.mkdir(parents=True, exist_ok=True)
                if source.is_dir():
                    shutil.copytree(source, target, ignore=shutil.ignore_patterns(
                        "build", ".gradle", ".kotlin", "__pycache__", "local.properties", "*.ipa"))
                else:
                    shutil.copyfile(source, target)
        app = project / "iosApp"
        subprocess.run(["sh", "prepare.sh"], cwd=app, check=True)
        subprocess.run(["xcross", "compose", "build", "--configuration", "release", "--ipa"],
                       cwd=app, check=True)
        archive, = (app / "build/xcross-ios").glob("*.ipa")
        inspect_ipa(archive, local_test=local)
        destination.mkdir(parents=True, exist_ok=True)
        output = destination / ("OWUI-Local-Test.ipa" if local else "OpenWebUI.ipa")
        with tempfile.TemporaryDirectory(dir=destination) as transfer:
            copy = Path(transfer) / output.name
            shutil.copyfile(archive, copy)
            os.replace(copy, output)
        print(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--local-test", action="store_true")
    args = parser.parse_args()
    build(args.destination.resolve(), args.local_test)
