"""Generate and independently validate disposable iPhone Files imports."""
from argparse import ArgumentParser
from pathlib import Path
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


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--create", type=Path)
    action.add_argument("--prompt")
    args = parser.parse_args()
    if args.create:
        args.create.mkdir(parents=True, exist_ok=False)
        for name, body in fixtures(args.tag).items():
            (args.create / name).write_text(body, encoding="utf-8")
    else:
        fetch = lab_client()
        try:
            check(fetch, args.tag, args.prompt)
            print("Verified both uploads" + (" and saved references" if args.prompt else ""))
        finally:
            fetch("auths/signout", {})
