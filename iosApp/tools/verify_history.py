"""Read-only, independent server check for a multi-turn vphone test on the local lab."""
import argparse
import getpass
import json
import os
import re
import urllib.request


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def verify(record, prompts, model):
    graph = record["chat"]["history"]
    cursor = graph["currentId"]
    seen = set()
    for prompt in reversed(prompts):
        for role in ("assistant", "user"):
            if not cursor or cursor in seen:
                raise ValueError("Missing or repeated message ID")
            seen.add(cursor)
            node = graph["messages"][cursor]
            if node["id"] != cursor or node["role"] != role:
                raise ValueError("Inconsistent branch identity or role")
            if role == "assistant":
                if not node["content"].strip() or node.get("model") != model or node.get("done") is False:
                    raise ValueError("Assistant response is incomplete or used a different model")
            elif node["content"] != prompt:
                raise ValueError("User text differs from the submitted fixture")
            cursor = node.get("parentId")
    if cursor is not None or len(graph["messages"]) != len(seen):
        raise ValueError("Unexpected additional turns or branches in disposable chat")
    return len(seen)


def lab_client():
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    headers = {"Content-Type": "application/json"}

    def fetch(path, payload=None):
        data = json.dumps(payload).encode() if payload is not None else None
        req = urllib.request.Request("http://127.0.0.1:18080/api/v1/" + path, data=data, headers=headers)
        with client.open(req, timeout=15) as response:
            return json.load(response)

    login = fetch("auths/signin", {"email": os.environ["OWUI_LAB_EMAIL"],
                                   "password": os.environ.get("OWUI_LAB_PASSWORD") or getpass.getpass()})
    headers["Authorization"] = "Bearer " + login["token"]
    return fetch


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("first")
    parser.add_argument("second")
    parser.add_argument("later", nargs="*")
    parser.add_argument("--model", default="fixture-model")
    parser.add_argument("--title", help="Current title if the test chat has been renamed")
    parser.add_argument("--collection", choices=("recent", "pinned", "archived"), default="recent")
    args = parser.parse_args()
    fetch = lab_client()
    route = {"recent": "chats/?include_folders=true&page=1", "pinned": "chats/pinned",
             "archived": "chats/archived?page=1"}[args.collection]
    rows = fetch(route)
    matches = [r["id"] for r in rows if r["title"] == (args.title or args.first)]
    if len(matches) != 1 or not re.fullmatch(r"[a-zA-Z0-9_-]+", matches[0]):
        raise ValueError("Expected one unique fixture title on the first page")
    record = fetch("chats/" + matches[0])
    if record["id"] != matches[0]:
        raise ValueError("Chat ID mismatch")
    if record.get("title") != (args.title or args.first):
        raise ValueError("Title mismatch")
    if args.collection == "pinned" and record.get("pinned") is not True:
        raise ValueError("Chat was not pinned")
    if bool(record.get("archived")) != (args.collection == "archived"):
        raise ValueError("Archive status mismatch")
    count = verify(record, [args.first, args.second, *args.later], args.model)
    print(f"Verified {count} linked messages through an independent Open WebUI session")


if __name__ == "__main__":
    main()
