"""Recompute the acceptance ledger. No network, Android SDK or Python packages required."""
from collections import Counter
from pathlib import Path
import argparse
import re

base = Path(__file__).resolve().parent
matrix = base / "NATIVE_FEATURE_PARITY.md"
ledger = base / "NATIVE_REQUIREMENTS.md"
source = matrix.read_text(encoding="utf-8")
families = set(re.findall(r"^\| ([A-Z]+-\d+) \|", source, re.M))
labels = {}
tests = {
    "Onboard": "OnboardingLabTest", "ChatBeta": "ChatBetaLabTest", "Camera": "CameraSourceTest",
    "API": "OpenWebUiApiTest", "Voice": "VoiceTest", "Security": "ClientSecurityTest",
    "History": "HistoryUiTest", "Type": "TypographyUiTest", "Sidebar": "SidebarUiTest",
    "Index": "HistoryIndexTest", "VoiceLab": "VoiceLabTest", "Branch": "ConversationBranchTest",
    "SearchApi": "ChatSearchApiTest", "SearchUi": "HistorySearchUiTest",
    "Matches": "ConversationMatchesTest", "SearchPage": "ChatSearchPageTest",
    "Read": "ChatReadSocketTest", "Unread": "ChatReadApiTest",
    "Prompts": "ServerPromptLibraryTest", "PromptUi": "PromptUiTest", "PromptDraft": "PromptLibraryTest",
    "Chat": "NativeChatUiTest", "Markdown": "MarkdownBlocksTest",
}
rows = {}
for line in ledger.read_text(encoding="utf-8").splitlines():
    if not line.startswith("| ") or line.startswith("| ID "):
        continue
    key, label, status, ui, motion, test, shared, proof = [cell.strip() for cell in line.strip("|").split("|")]
    if (key in rows or not re.fullmatch(r"[A-Z]+-\d{2}\.\d{2}", key)
            or status not in set("VIPMBN") or ui not in set("VIPMBN-")
            or motion not in {"V", "P", "-"} or test not in {*tests, "-"}
            or shared not in {"K", "-"} or not label or not proof):
        raise ValueError(f"Bad row or duplicate ID {key}")
    if (status in {"V", "B", "N"} or motion == "V") and proof in {"See family", "No native flow"}:
        raise ValueError(f"Evidence or explicit reason required for {key}")
    labels[key] = label
    rows[key] = (status, ui, motion, test, shared)
if {key.split(".")[0] for key in rows} != families:
    raise ValueError("Missing or orphan contract reference")
for name in tests.values():
    if not any((base.parent / mod / "src").rglob(name + ".kt") for mod in ("shared", "app")):
        raise ValueError(f"Test file not found for {name}")

counts = Counter(x[0] for x in rows.values())
active = [r for r in rows.values() if r[0] != "N"]
metrics = [
    ("Functional implementation", 0, {"I", "V"}),
    ("Verified feature parity", 0, {"V"}),
    ("UI completion", 1, {"V"}),
    ("UX and animation verification", 2, {"V"}),
    ("Automated test coverage", 3, set(tests)),
    ("Multiplatform portability", 4, {"K"}),
]
summary = ["| Measure | Checks | Share |", "|---|---:|---:|"]
for name, column, accepted in metrics:
    n = sum(r[column] in accepted for r in active)
    summary.append(f"| {name} | {n}/{len(active)} | {100 * n / len(active):.2f}% |")
summary.extend(["", " · ".join(f"{counts[c]} {s}" for c, s in zip("VIPMBN", (
    "VERIFIED", "IMPLEMENTED", "PARTIAL", "MISSING", "BLOCKED", "NOT APPLICABLE"
)))])
result = "\n".join(summary)
print(result)
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--write", action="store_true", help="Update the table in NATIVE_FEATURE_PARITY.md")
begin, end = "<!-- coverage:start -->", "<!-- coverage:end -->"
before, rest = source.split(begin)
current, after = rest.split(end)
write = parser.parse_args().write
if write:
    matrix.write_text(before + begin + "\n" + result + "\n" + end + after, encoding="utf-8")
elif result != current.strip():
    raise SystemExit("Stale coverage table. Review changes and run with --write.")

def sync(path, marker, value):
    start, stop = f"<!-- {marker}:start -->", f"<!-- {marker}:end -->"
    head, rest = path.read_text(encoding="utf-8").split(start)
    previous, tail = rest.split(stop)
    if write:
        path.write_text(head + start + "\n" + value + "\n" + stop + tail, encoding="utf-8")
    elif value != previous.strip():
        raise SystemExit(f"Stale {marker} in {path.name}. Review and run with --write.")


for path in (base / "GOAL_PROGRESS.md", base.parent / "README.md", base.parent / "ROADMAP.md"):
    sync(path, "metrics", result)

groups = {
    "CONNECT": "Server connections", "AUTH": "Authentication",
    "CHAT": "Core chat and conversation management", "MODEL": "Models and inference controls",
    "WORK": "Workspace, knowledge management, tools and functions",
    "RENDER": "Message rendering and citations", "MEDIA": "Attachments, multimodal input, voice and audio",
    "EXT": "Web search, RAG, MCP and tool execution", "ORG": "Productivity and collaboration",
    "ACCT": "Accounts, memory and personalization", "NATIVE": "Native integrations", "ADMIN": "Administration",
}
states = dict(zip("VIPMBN", ["verified", "implemented", "partial", "missing", "blocked", "excluded"]))
checklist = []
for prefix, title in groups.items():
    keys = [k for k in rows if k.startswith(prefix + "-") and rows[k][0] != "N"]
    verified = sum(rows[k][0] == "V" for k in keys)
    checklist.extend([f"<details><summary>{title} ({verified}/{len(keys)} verified)</summary>", ""])
    for k in keys:
        state = rows[k][0]
        mark = "x" if state == "V" else " "
        checklist.append(f"- [{mark}] {labels[k]} · {k} · {states[state]}")
    checklist.extend(["", "</details>", ""])
sync(base.parent / "ROADMAP.md", "checks", "\n".join(checklist).strip())
