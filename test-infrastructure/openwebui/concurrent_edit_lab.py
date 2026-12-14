"""Race an independent host session against a draft on the disposable Pixel.

The emulator must already use the same local v0.14 account as OWUI_REFERENCE_LOGIN
and OWUI_REFERENCE_SECRET. Run with --serial emulator-5554 after installing debug
and androidTest. Android creates and removes the isolated conversation.
"""
import argparse
import os
import subprocess
import time
import uuid

from onboarding_lab import request


def change_fixture(token, title):
    deadline = time.monotonic() + 28
    while time.monotonic() < deadline:
        rows = request("GET", "v1/chats/?page=1", token)
        matches = [row for row in rows if row["title"] == title]
        if matches:
            row, = matches
            break
        time.sleep(.5)
    else:
        raise TimeoutError("Android did not publish the unique review fixture")
    path = "v1/chats/" + str(uuid.UUID(row["id"]))
    record = request("GET", path, token)
    graph = record["chat"]["history"]
    nodes = graph["messages"]
    leaf = str(uuid.UUID(graph["currentId"]))
    reply = nodes[leaf]
    question = nodes[reply["parentId"]]
    if not (record["title"] == title and len(nodes) == 2 and
            question["role"] == "user" and question["content"] == "What time is the meeting?" and
            reply["role"] == "assistant" and reply["content"] == "The meeting is on Monday."):
        raise ValueError("Unexpected conversation. No edit attempted.")
    request("POST", path, token, {"chat": {"title": "Schedule update"}})
    request("POST", path + "/messages/" + leaf, token, {"content": "The meeting was cancelled."})
    print("Host edited the original response and title in a separate session.")


def run(serial):
    login = os.environ.pop("OWUI_REFERENCE_LOGIN")
    secret = os.environ.pop("OWUI_REFERENCE_SECRET")
    adb = ["adb", "-s", serial]
    if not serial.startswith("emulator-") or subprocess.check_output(
            adb + ["emu", "avd", "name"], text=True).splitlines()[0] != "OpenWebUI_Pixel10_API37_2":
        raise ValueError("Expected the disposable Pixel 10")
    if request("GET", "version").get("version") != "0.14.0":
        raise ValueError("Expected the local Open WebUI v0.14.0 lab")
    token = request("POST", "v1/auths/signin", body={"email": login, "password": secret})["token"]
    marker = uuid.uuid4().hex
    package = "com.maticcm.openwebuiclient"
    command = adb + ["shell", "am", "instrument", "-w", "-e", "class",
                     package + ".ChatBetaLabTest#concurrentEditWithSameIdsRequiresDraftReview",
                     "-e", "chatBetaLab", "true", "-e", "externalReview", marker,
                     package + ".test/androidx.test.runner.AndroidJUnitRunner"]
    try:
        with subprocess.Popen(command, stdout=subprocess.PIPE, text=True, errors="replace") as test:
            try:
                change_fixture(token, "Review " + marker)
            finally:
                output, _ = test.communicate(timeout=110)
                print(output)
            if test.returncode or "OK (1 test)" not in output:
                raise RuntimeError("Android did not confirm the reviewed follow-up")
    finally:
        request("POST", "v1/auths/signout", token, {})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    run(parser.parse_args().serial)
