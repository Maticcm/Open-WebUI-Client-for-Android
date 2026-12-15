"""Independently verify one synthetic file in the local Open WebUI lab."""
import argparse
import re
from urllib.error import HTTPError
from urllib.parse import urlencode

from verify_history import lab_client, verify as verify_history


def verify(fetch, tag, file_id, stage):
    if not re.fullmatch(r"[a-f0-9]{8}", tag) or not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", file_id):
        raise ValueError("Invalid fixture identifier")
    if stage not in ("initial", "renamed", "deleted"):
        raise ValueError("Unknown verification stage")
    query = urlencode({"filename": f"*{tag}*", "content": "false", "skip": 0, "limit": 50})
    rows = fetch("files/user/search?" + query)
    if stage == "deleted":
        if rows != []:
            raise ValueError("Search still contains the fixture")
        try:
            fetch("files/" + file_id)
        except HTTPError as error:
            if error.code == 404:
                return
            raise
        raise ValueError("File still accessible by ID")
    prefix = "Workshop" if stage == "initial" else "Revised"
    if len(rows) != 1 or rows[0]["id"] != file_id or rows[0]["filename"] != f"{prefix}-{tag}.txt":
        raise ValueError("File identity or filename differs")
    text = fetch(f"files/{file_id}/data/content")["content"]
    if text.strip() != f"Workshop notes for the mobile team. Bring a notebook. Reference {tag}.":
        raise ValueError("The original extracted text was not retained")


def verify_attachment(fetch, prompt, file_id, followup=None):
    rows = fetch("chats/?include_folders=true&page=1")
    matches = [r["id"] for r in rows if r["title"] == prompt]
    if len(matches) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]+", matches[0]):
        raise ValueError("Expected one unique test chat")
    record = fetch("chats/" + matches[0])
    if record["id"] != matches[0]:
        raise ValueError("Unexpected chat identity")
    verify_history(record, [prompt] + ([followup] if followup else []), "fixture-model")
    chat = record["chat"]
    if [f["id"] for f in chat.get("files", [])] != [file_id]:
        raise ValueError("Missing or repeated document in web retrieval context")
    for node in chat["history"]["messages"].values():
        expected = [file_id] if node["role"] == "user" and node.get("parentId") is None else []
        if [f["id"] for f in node.get("files", [])] != expected:
            raise ValueError("Attachment belongs to the wrong turn")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    parser.add_argument("file_id")
    parser.add_argument("stage", choices=("initial", "renamed", "deleted"))
    parser.add_argument("--prompt", help="Unique first prompt and chat title for a document test")
    parser.add_argument("--followup", help="Second prompt sent without another attachment")
    args = parser.parse_args()
    if args.followup and not args.prompt:
        parser.error("--followup requires --prompt")
    client = lab_client()
    try:
        verify(client, args.tag, args.file_id, args.stage)
        if args.prompt:
            verify_attachment(client, args.prompt, args.file_id, args.followup)
            print("Verified message attachment and web retrieval context")
        print("Verified", args.stage)
    finally:
        client("auths/signout", {})
