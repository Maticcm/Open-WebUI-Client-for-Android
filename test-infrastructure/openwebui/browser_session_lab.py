"""Exercise native-session protocol against a disposable local Open WebUI lab.

Set OWUI_LAB_ADMIN_EMAIL and OWUI_LAB_ADMIN_SECRET in the parent environment.
The temporary test user and its session are removed after the test. This does
not implement browser authentication or modify the app's saved session.
"""

import argparse
import http.client
import json
import os
import re
import secrets
import subprocess
import uuid

APP = "com.maticcm.openwebuiclient"
RUNNER = APP + ".test/androidx.test.runner.AndroidJUnitRunner"
TEST = "com.maticcm.openwebuiclient.data.network.BrowserSessionLiveLabTest"


def request(port, method, path, token=None, body=None):
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=30)
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    try:
        connection.request(method, "/api/" + path, json.dumps(body) if body is not None else None, headers)
        response = connection.getresponse()
        payload = response.read()
        if not 200 <= response.status < 300:
            raise RuntimeError(f"Local lab {method} {path} returned {response.status}")
        return json.loads(payload) if payload else None
    finally:
        connection.close()


def run(serial, port, signout=False):
    admin_email = os.environ.pop("OWUI_LAB_ADMIN_EMAIL")
    admin_secret = os.environ.pop("OWUI_LAB_ADMIN_SECRET")

    def adb(*args, stdin=None):
        result = subprocess.run(["adb", "-s", serial, *args], input=stdin, capture_output=True,
                                check=True, timeout=120, encoding="utf-8", errors="replace")
        return result.stdout.strip()

    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("An emulator serial is required")
    if adb("emu", "avd", "name").splitlines()[0] != "OpenWebUI_Pixel10_API37_2":
        raise RuntimeError("The disposable primary AVD is required")
    if f"instrumentation:{RUNNER} (target={APP})" not in adb("shell", "pm", "list", "instrumentation"):
        raise RuntimeError("Install the matching debug app and test APKs first")
    expected = {18080: "0.14.0", 18081: "0.13.5"}[port]
    if request(port, "GET", "version").get("version") != expected:
        raise RuntimeError("Unexpected local Open WebUI version")
    admin = request(port, "POST", "v1/auths/signin", body={"email": admin_email, "password": admin_secret})["token"]
    user_id = None
    try:
        fixture = {"email": f"session-{uuid.uuid4().hex}@example.com", "password": secrets.token_hex(18) + "Ax7!"}
        user = request(port, "POST", "v1/auths/add", token=admin, body={**fixture, "name": "Session Lab", "role": "user"})
        user_id = str(uuid.UUID(user["id"]))
        if user.get("email") != fixture["email"] or user.get("role") != "user":
            raise RuntimeError("Unexpected temporary user identity")
        # The fixture goes over stdin to the debug app's private directory, not into adb arguments.
        adb("shell", "-T", f"run-as {APP} sh -c 'cat > browser-session-lab.json'", stdin=json.dumps(fixture))
        result = adb("shell", "am", "instrument", "-w", "-r", "-e", "browserSessionLab", "true",
                     "-e", "sessionPort", str(port), "-e", "class",
                     "com.maticcm.openwebuiclient.data.network.SignOutLiveLabTest" if signout else TEST, RUNNER)
        if "OK (1 test)" not in result:
            raise RuntimeError("Local authentication protocol test failed")
        print(f"{'Sign-out' if signout else 'Browser-session protocol'} passed on local port {port}")
    finally:
        try:
            adb("shell", "run-as", APP, "rm", "-f", "browser-session-lab.json")
        finally:
            if user_id:
                request(port, "DELETE", "v1/users/" + user_id, token=admin)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial", required=True)
    parser.add_argument("--port", required=True, type=int, choices=(18080, 18081))
    parser.add_argument("--signout", action="store_true", help="Test temporary-user bearer sign-out instead")
    arguments = parser.parse_args()
    run(arguments.serial, arguments.port, arguments.signout)
