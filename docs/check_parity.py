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
    "AccountSecurity": "AccountSecurityLabTest", "SessionLab": "BrowserSessionLiveLabTest",
    "AccessEvent": "ChatChangesTest", "ModelFailure": "CompletionFailureTest",
    "Picker": "CameraRecoveryUiTest", "FilesLab": "ServerFilesLabTest",
    "CallUi": "CallUiLabTest", "BackgroundLab": "BackgroundTurnLabTest",
    "TempLab": "TemporaryChatLabTest", "ExportUi": "ConversationExportUiTest",
    "OptionsLab": "ChatOptionsLabTest", "MemoryUi": "MemorySettingsUiTest",
    "OptionsUi": "ChatExtensionsUiTest", "GenerationUi": "GenerationParametersUiTest",
    "DraftLab": "DraftIsolationLabTest",
    "RestartLab": "ChatProcessKillLabTest",
    "Onboard": "OnboardingLabTest", "ChatBeta": "ChatBetaLabTest", "Camera": "CameraSourceTest",
    "API": "OpenWebUiApiTest", "Voice": "VoiceTest", "Security": "ClientSecurityTest",
    "History": "HistoryUiTest", "Type": "TypographyUiTest", "Sidebar": "SidebarUiTest",
    "Index": "HistoryIndexTest", "VoiceLab": "VoiceLabTest", "Branch": "ConversationBranchTest",
    "SearchApi": "ChatSearchApiTest", "SearchUi": "HistorySearchUiTest",
    "Matches": "ConversationMatchesTest", "SearchPage": "ChatSearchPageTest",
    "Read": "ChatReadSocketTest", "Unread": "ChatReadApiTest",
    "Prompts": "ServerPromptLibraryTest", "PromptUi": "PromptUiTest", "PromptDraft": "PromptLibraryTest",
    "Chat": "NativeChatUiTest", "Markdown": "MarkdownBlocksTest", "CodeUi": "MarkdownUiTest",
    "Themes": "ThemePaletteUiTest",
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
intro, replacements = re.subn(
    r"\[\d+ individual checks\]\(NATIVE_REQUIREMENTS\.md\) break down the \d+ contract families",
    f"[{len(rows)} individual checks](NATIVE_REQUIREMENTS.md) break down the {len(families)} contract families",
    before,
)
if replacements != 1:
    raise SystemExit("Missing or duplicate acceptance ledger summary.")
if write:
    matrix.write_text(intro + begin + "\n" + result + "\n" + end + after, encoding="utf-8")
elif before != intro or result != current.strip():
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

# The beta milestone is intentionally narrower than the full parity inventory.
core = {
    "Connection and sign-in": ["CONNECT-01.01", "CONNECT-01.04", "CONNECT-01.05", "CONNECT-01.08", "AUTH-01.01", "AUTH-01.02", "AUTH-01.03", "AUTH-03.02"],
    "Reliable conversations": ["MODEL-01.01", "MODEL-01.02", "CHAT-01.01", "CHAT-01.02", "CHAT-01.03", "CHAT-02.07", "CHAT-03.01", "CHAT-03.03", "CHAT-04.01", "CHAT-04.02", "CHAT-12.03", "CHAT-14.01", "CHAT-14.02"],
    "Messages and attachments": ["RENDER-01.01", "RENDER-01.02", "RENDER-02.01", "RENDER-02.02", "MEDIA-01.01", "MEDIA-01.03"],
    "Voice and appearance": ["MEDIA-07.01", "MEDIA-07.03", "MEDIA-07.10", "MEDIA-08.03", "MEDIA-08.11", "MEDIA-08.13", "NATIVE-01.01", "NATIVE-01.02", "NATIVE-01.27", "NATIVE-01.28"],
}
core_ids = [key for group in core.values() for key in group]
if len(core_ids) != len(set(core_ids)) or any(key not in rows for key in core_ids):
    raise ValueError("Invalid core beta checklist")
core_verified = sum(rows[key][0] == "V" for key in core_ids)
core_implemented = sum(rows[key][0] in {"V", "I"} for key in core_ids)
core_text = (f"**Core beta: {core_implemented}/{len(core_ids)} implemented; "
             f"{core_verified}/{len(core_ids)} verified.** "
             "This priority subset is distinct from the full parity inventory below.")
for path in (base.parent / "README.md", base.parent / "ROADMAP.md"):
    sync(path, "core-metrics", core_text)
states_for_core = dict(zip("VIPMBN", ["verified", "implemented", "partial", "missing", "blocked", "excluded"]))
core_checks = []
for title, keys in core.items():
    core_checks.append(f"**{title}**")
    core_checks.append("")
    for key in keys:
        state = rows[key][0]
        core_checks.append(f"- [{'x' if state == 'V' else ' '}] {labels[key]} · {key} · {states_for_core[state]}")
    core_checks.append("")
sync(base.parent / "ROADMAP.md", "core-checks", "\n".join(core_checks).strip())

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

# Sparse iPhone ledger. Unassessed requirements stay in both denominators.
ios = {}
for line in (base / "IOS_REQUIREMENTS.md").read_text(encoding="utf-8").splitlines():
    if not line.startswith("| ") or line.startswith("| ID "):
        continue
    key, function, ui, motion, automated, matched, evidence = [
        cell.strip() for cell in line.strip("|").split("|")
    ]
    if (key not in rows or key in ios or function not in {"P", "I", "V"}
            or ui not in {"P", "I", "V", "-"} or not evidence or evidence == "-"
            or any(value not in {"V", "P", "-"} for value in (motion, automated, matched))
            or (matched == "V" and (function != "V" or rows[key][0] != "V"))):
        raise ValueError(f"Invalid iPhone evidence row {key}")
    ios[key] = (function, ui, motion, automated, matched)
all_ids = {k for k, row in rows.items() if row[0] != "N"}
android_ids = {k for k, row in rows.items() if row[0] in {"I", "V"}}
platform = ["| iPhone measure | Checks | Share |", "|---|---:|---:|"]
for name, column, accepted, scope in [
    ("Implementation", 0, "IV", all_ids),
    ("Runtime verified", 0, "V", all_ids),
    ("UI verified", 1, "V", all_ids),
    ("UX and motion verified", 2, "V", all_ids),
    ("Automated coverage", 3, "V", all_ids),
    ("Verified against implemented Android features", 0, "V", android_ids),
    ("Matched cross-platform comparisons", 4, "V", android_ids),
]:
    n = sum(key in scope and values[column] in accepted for key, values in ios.items())
    platform.append(f"| {name} | {n}/{len(scope)} | {100 * n / len(scope):.2f}% |")
sync(base / "PLATFORMS.md", "ios-coverage", "\n".join(platform))
