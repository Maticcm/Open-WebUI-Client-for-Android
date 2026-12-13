"""Prepare a tested, fast-forward-only core update in a clean CI checkout."""
from pathlib import Path
import subprocess
import sys

BASE = "421b30d10bdaf2ab7a579e5f5da51d603f537876"
MARKER = ".core-revision"
PATHS = (
    "shared/src/commonMain", "shared/src/commonTest",
    "shared/build.gradle.kts", "gradle/libs.versions.toml",
    "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties",
    "gradlew", "gradlew.bat", "gradle.properties", "build.gradle.kts", "settings.gradle.kts",
)


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def prepare(source, target):
    if git("status", "--porcelain"):
        raise SystemExit("Require a clean checkout")
    source = git("rev-parse", "--verify", source + "^{commit}")
    target = git("rev-parse", "--verify", target + "^{commit}")
    git("merge-base", "--is-ancestor", BASE, target)
    git("switch", "--detach", target)
    marker = Path(MARKER)
    if marker.is_symlink():
        raise SystemExit("Invalid core revision file")
    previous = marker.read_text().strip() if marker.exists() else BASE
    if len(previous) != 40 or any(c not in "0123456789abcdef" for c in previous):
        raise SystemExit("Invalid core revision")
    git("merge-base", "--is-ancestor", BASE, previous)
    git("merge-base", "--is-ancestor", previous, source)
    conflicts = git("diff", "--name-status", previous, target, "--", *PATHS)
    if conflicts:
        raise SystemExit("Shared files changed on ios. Resolve on main first:\n" + conflicts)
    # Restore tracked additions, edits and deletions only within owned paths.
    paths = [p for p in PATHS if git("ls-tree", source, "--", p) or git("ls-tree", target, "--", p)]
    git("restore", "--source=" + source, "--staged", "--worktree", "--", *paths)
    git("diff", "--cached", "--exit-code", source, "--", *PATHS)
    marker.write_text(source + "\n")
    git("add", "--", MARKER)
    print(git("write-tree"))


if __name__ == "__main__":
    prepare(*sys.argv[1:])
