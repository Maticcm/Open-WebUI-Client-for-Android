"""Generate and independently validate disposable iPhone Files imports."""
from argparse import ArgumentParser
from pathlib import Path
from hashlib import sha256
import re
from urllib.parse import urlencode

from verify_history import lab_client, verify


def fixtures(tag):
    if not re.fullmatch(r"[a-f0-9]{8}", tag):
        raise ValueError("Provide eight lowercase hex digits")
    return {f"{kind}-{tag}.txt": f"{kind} for the mobile team. Reference {tag}."
            for kind in ("Workshop", "Agenda")}


def check(fetch, tag, prompt=None):
    expected = fixtures(tag)
    query = urlencode({"filename": f"*{tag}*", "content": "false", "skip": 0, "limit": 50})
    rows = fetch("files/user/search?" + query)
    if len(rows) != len(expected) or {r["filename"] for r in rows} != set(expected):
        raise ValueError("Unexpected, missing or duplicate upload")
    ids = set()
    for row in rows:
        key = row["id"]
        if not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", key) or key in ids:
            raise ValueError("Duplicate or invalid file identity")
        ids.add(key)
        text = fetch(f"files/{key}/data/content")["content"]
        if text.strip() != expected[row["filename"]]:
            raise ValueError("Unexpected extracted text")
    if prompt:
        chats = fetch("chats/?include_folders=true&page=1")
        matches = [r["id"] for r in chats if r["title"] == prompt]
        if len(matches) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]+", matches[0]):
            raise ValueError("Expected one unique test chat")
        record = fetch("chats/" + matches[0])
        if record["id"] != matches[0]:
            raise ValueError("Unexpected chat")
        verify(record, [prompt], "fixture-model")
        chat = record["chat"]
        user = next(n for n in chat["history"]["messages"].values() if n["role"] == "user")
        for item in (chat, user):
            if sorted(f["id"] for f in item.get("files", [])) != sorted(ids):
                raise ValueError("Uploaded IDs differ from message or web context")


def check_photo(fetch, filename, local, prompt=None, expected_id=None):
    """Match the actual picker representation to a known unmodified PNG fixture."""
    if not re.fullmatch(r"Photo-[a-fA-F0-9]{8}\.png", filename):
        raise ValueError("Expected a single generated PNG name")
    query = urlencode({"filename": filename, "content": "false", "skip": 0, "limit": 2})
    rows = fetch("files/user/search?" + query)
    if len(rows) != 1 or rows[0]["filename"] != filename:
        raise ValueError("Expected one uploaded photo")
    key = rows[0]["id"]
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", key):
        raise ValueError("Invalid photo ID")
    if expected_id is not None and key != expected_id:
        raise ValueError("Retry changed the saved file ID")
    remote = fetch(f"files/{key}/content", binary=True)
    if not remote.startswith(b"\x89PNG\r\n\x1a\n") or sha256(remote).digest() != sha256(local).digest():
        raise ValueError("Unexpected photo content")
    if prompt:
        rows = fetch("chats/?include_folders=true&page=1")
        matches = [r["id"] for r in rows if r["title"] == prompt]
        if len(matches) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]+", matches[0]):
            raise ValueError("Expected one unique photo chat")
        record = fetch("chats/" + matches[0])
        verify(record, [prompt], "fixture-model")
        graph = record["chat"]["history"]
        answer = graph["messages"][graph["currentId"]]
        user = graph["messages"][answer["parentId"]]
        if [f["id"] for f in user.get("files", [])] != [key]:
            raise ValueError("Saved prompt has the wrong attachment")
        if answer["content"].strip() != "Open WebUI resolved the attached image and sent its pixels to the provider.":
            raise ValueError("The deterministic provider did not acknowledge image input")


def check_export(fetch, title, saved):
    """Compare a Save to Files export against an authenticated assistant attachment."""
    chats = fetch("chats/?include_folders=true&page=1")
    ids = [row["id"] for row in chats if row["title"] == title]
    if len(ids) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]+", ids[0]):
        raise ValueError("Expected one unique test chat")
    record = fetch("chats/" + ids[0])
    graph = record["chat"]["history"]
    reply = graph["messages"][graph["currentId"]]
    if record["id"] != ids[0] or reply["role"] != "assistant" or reply.get("done") is False:
        raise ValueError("Expected a complete assistant reply")
    refs = [file for file in reply.get("files", []) if file.get("name") == saved.name]
    if len(refs) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", refs[0]["id"]):
        raise ValueError("Missing or ambiguous reply attachment")
    remote = fetch("files/" + refs[0]["id"] + "/content", binary=True)
    if not remote or remote != saved.read_bytes():
        raise ValueError("Exported attachment bytes differ")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--create", type=Path)
    action.add_argument("--prompt")
    action.add_argument("--export", type=Path, help="Pass the unique chat title instead of a tag and supply the exported file")
    parser.add_argument("--photo", type=Path, help="Pass the generated photo name instead of a tag and supply the original PNG")
    parser.add_argument("--receipt", help="Require the same server photo ID observed before retry")
    args = parser.parse_args()
    if args.receipt is not None and not args.photo:
        parser.error("--receipt requires --photo")
    if (args.create or args.export) and args.photo:
        parser.error("--photo cannot be combined with --create or --export")
    if args.create:
        args.create.mkdir(parents=True, exist_ok=False)
        for name, body in fixtures(args.tag).items():
            (args.create / name).write_text(body, encoding="utf-8")
    else:
        fetch = lab_client()
        try:
            if args.export:
                check_export(fetch, args.tag, args.export)
                print("Verified exported assistant attachment")
            elif args.photo:
                check_photo(fetch, args.tag, args.photo.read_bytes(), args.prompt, args.receipt)
                print("Verified exact photo bytes")
            else:
                check(fetch, args.tag, args.prompt)
                print("Verified both uploads" + (" and saved references" if args.prompt else ""))
        finally:
            fetch("auths/signout", {})
