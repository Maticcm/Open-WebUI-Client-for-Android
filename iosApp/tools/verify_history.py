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
    per_turn = not isinstance(model, str)
    models = list(model) if per_turn else [model] * len(prompts)
    if not prompts or len(models) != len(prompts) or not all(models):
        raise ValueError("Provide one nonempty model ID per turn")
    if per_turn and record["chat"].get("models") != [models[-1]]:
        raise ValueError("Saved chat does not select the final model")
    for prompt, expected in zip(reversed(prompts), reversed(models)):
        for role in ("assistant", "user"):
            if not cursor or cursor in seen:
                raise ValueError("Missing or repeated message ID")
            seen.add(cursor)
            node = graph["messages"][cursor]
            if node["id"] != cursor or node["role"] != role:
                raise ValueError("Inconsistent branch identity or role")
            if role == "assistant":
                if not node["content"].strip() or node.get("model") != expected or node.get("done") is False:
                    raise ValueError("Assistant response is incomplete or used a different model")
            elif node["content"] != prompt:
                raise ValueError("User text differs from the submitted fixture")
            elif per_turn and node.get("models") != [expected]:
                raise ValueError("Prompt was submitted with a different model")
            cursor = node.get("parentId")
    if cursor is not None or len(graph["messages"]) != len(seen):
        raise ValueError("Unexpected additional turns or branches in disposable chat")
    return len(seen)


def lab_client():
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    headers = {"Content-Type": "application/json"}

    def fetch(path, payload=None, *, binary=False):
        data = json.dumps(payload).encode() if payload is not None else None
        req = urllib.request.Request("http://127.0.0.1:18080/api/v1/" + path, data=data, headers=headers)
        with client.open(req, timeout=15) as response:
            if binary:
                data = response.read(16 * 1024 * 1024 + 1)
                if len(data) > 16 * 1024 * 1024:
                    raise ValueError("Unexpectedly large photo")
                return data
            return json.load(response)

    login = fetch("auths/signin", {"email": os.environ["OWUI_LAB_EMAIL"],
                                   "password": os.environ.get("OWUI_LAB_PASSWORD") or getpass.getpass()})
    headers["Authorization"] = "Bearer " + login["token"]
    return fetch


def verify_fork(fetch, original, fork_id, branch_id):
    """Prove that a server-created copy contains only the original path to the chosen message."""
    source_id = original["id"]
    if fork_id == source_id or not re.fullmatch(r"[a-zA-Z0-9_-]+", fork_id):
        raise ValueError("Expected a distinct fork identifier")
    fork = fetch("chats/" + fork_id)
    if fork["id"] != fork_id:
        raise ValueError("Fork ID mismatch")
    chat = fork["chat"]
    if chat.get("originalChatId") != source_id or chat.get("branchPointMessageId") != branch_id:
        raise ValueError("Fork provenance mismatch")
    source = original["chat"]["history"]
    result = chat["history"]
    if result["currentId"] != branch_id:
        raise ValueError("Wrong fork leaf")

    expected = []
    cursor = branch_id
    while cursor is not None:
        if cursor in expected or cursor not in source["messages"]:
            raise ValueError("Invalid source branch")
        expected.append(cursor)
        cursor = source["messages"][cursor].get("parentId")
    if set(result["messages"]) != set(expected):
        raise ValueError("Fork contains the wrong messages")
    for node_id in expected:
        fresh = result["messages"][node_id]
        old = source["messages"][node_id]
        if any(fresh.get(key) != old.get(key) for key in ("parentId", "role", "content", "files")):
            raise ValueError("A forked message changed")
    if fetch("chats/" + source_id)["chat"]["history"] != source:
        raise ValueError("Original history changed during fork")
    return len(expected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("first")
    parser.add_argument("second")
    parser.add_argument("later", nargs="*")
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument("--model", default="fixture-model")
    selection.add_argument("--turn-model", action="append", help="Repeat in prompt order for a model switch")
    parser.add_argument("--title", help="Current title if the test chat has been renamed")
    parser.add_argument("--collection", choices=("recent", "pinned", "archived"), default="recent")
    args = parser.parse_args()
    fetch = lab_client()
    try:
        verify_remote(args, fetch)
    finally:
        fetch("auths/signout", {})


def verify_remote(args, fetch):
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
    count = verify(record, [args.first, args.second, *args.later], args.turn_model or args.model)
    print(f"Verified {count} linked messages through an independent Open WebUI session")


if __name__ == "__main__":
    main()
