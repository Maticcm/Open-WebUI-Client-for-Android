"""Edit a unique one-turn vphone fixture and verify a deliberate second send on loopback."""
import argparse
import re
import uuid

from verify_history import lab_client, verify


MODEL = "fixture-model"
DRAFT = "Can we move it to Friday?"
INITIAL = "This is the deterministic Android test response."
EDIT = "The meeting was cancelled."


def validated_id(value):
    # Open WebUI graph IDs are case sensitive. NSUUID uses uppercase letters.
    if str(uuid.UUID(value)) != value.lower():
        raise ValueError("Unexpected UUID format")
    return value


def check(fetch, marker, step):
    if not re.fullmatch(r"[a-f0-9]{12}", marker) or step not in ("edit", "review", "sent"):
        raise ValueError("Invalid fixture marker or step")
    first = "Meeting check " + marker
    title = first if step == "edit" else "Schedule update " + marker
    rows = fetch("chats/?page=1")
    matches = [row for row in rows if row["title"] == title]
    if len(matches) != 1:
        raise ValueError("Expected one uniquely titled lab conversation")
    chat_id = validated_id(matches[0]["id"])
    path = "chats/" + chat_id
    record = fetch(path)
    if record["id"] != chat_id or record["title"] != title:
        raise ValueError("Conversation identity changed")
    count = verify(record, [first, DRAFT] if step == "sent" else [first], MODEL)
    history = record["chat"]["history"]
    nodes = history["messages"]
    leaf = history["currentId"]
    if step == "sent":
        if nodes[leaf]["content"] != INITIAL:
            raise ValueError("Unexpected response to reviewed prompt")
        leaf = nodes[nodes[leaf]["parentId"]]["parentId"]
    if nodes[leaf]["content"] != (INITIAL if step == "edit" else EDIT):
        raise ValueError("Unexpected original reply")
    if step == "edit":
        message = validated_id(leaf)
        fetch(path, {"chat": {"title": "Schedule update " + marker}})
        fetch(path + "/messages/" + message, {"content": EDIT})
        updated = fetch(path)
        if updated["chat"]["history"]["currentId"] != leaf:
            raise ValueError("Edit unexpectedly switched branches")
        return check(fetch, marker, "review")
    return count


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("step", choices=("edit", "review", "sent"))
    parser.add_argument("marker")
    args = parser.parse_args()
    client = lab_client()
    try:
        print(f"Verified {check(client, args.marker, args.step)} linked nodes after {args.step}")
    finally:
        client("auths/signout", {})
