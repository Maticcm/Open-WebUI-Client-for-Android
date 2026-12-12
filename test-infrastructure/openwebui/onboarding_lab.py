"""Run OnboardingLabTest against the local v0.14 lab with a one-use regular user.

Build the current source in a disposable copy with applicationId set to
com.maticcm.openwebuiclient.onboardinglab and install both debug APKs on the
primary AVD. Set OWUI_REFERENCE_LOGIN and OWUI_REFERENCE_SECRET to the local
lab admin credentials in the parent shell. Run with --serial emulator-5554.
Only the dedicated onboardinglab app is reset before and after the test.
"""

import argparse
import http.client
import json
import os
import re
import secrets
import subprocess
import uuid

APP = "com.maticcm.openwebuiclient.onboardinglab"
TEST = "com.maticcm.openwebuiclient.OnboardingLabTest"
RUNNER = APP + ".test/androidx.test.runner.AndroidJUnitRunner"


def request(method, path, token=None, body=None):
    """Direct loopback only. No inherited proxy, redirects or error-body logging."""
    conn = http.client.HTTPConnection("127.0.0.1", 18080, timeout=30)
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    try:
        conn.request(method, "/api/" + path, json.dumps(body) if body else None, headers)
        response = conn.getresponse()
        if response.status not in range(200, 300):
            raise RuntimeError(f"Local lab {method} {path} returned {response.status}")
        return json.load(response)
    finally:
        conn.close()


def run(serial):
    login = os.environ.pop("OWUI_REFERENCE_LOGIN")
    secret = os.environ.pop("OWUI_REFERENCE_SECRET")

    def adb(*args, stdin=None):
        proc = subprocess.run(
            ["adb", "-s", serial, *args], input=stdin, capture_output=True,
            check=True, timeout=240, encoding="utf-8", errors="replace",
        )
        return proc.stdout.strip()

    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("An emulator serial is required")
    if adb("emu", "avd", "name").splitlines()[0] != "OpenWebUI_Pixel10_API37_2":
        raise RuntimeError("The primary disposable AVD is required")
    if adb("shell", "am", "get-current-user") != "0":
        raise RuntimeError("Use the disposable emulator owner profile")
    if f"instrumentation:{RUNNER} (target={APP})" not in adb("shell", "pm", "list", "instrumentation"):
        raise RuntimeError("Install the isolated onboardinglab debug and androidTest APKs")
    if request("GET", "version").get("version") != "0.14.0":
        raise RuntimeError("Expected the local Open WebUI v0.14.0 lab")

    def reset():
        if adb("shell", "pm", "clear", "--user", "0", APP) != "Success":
            raise RuntimeError("Could not reset the isolated onboardinglab package")

    reset()
    admin = request("POST", "v1/auths/signin", body={"email": login, "password": secret})["token"]
    try:
        fixture = {
            "email": f"onboarding-{uuid.uuid4().hex}@example.com",
            "password": secrets.token_hex(18) + "Ax7!",
        }
        created = request("POST", "v1/auths/add", admin, dict(fixture, name="Robin Lab", role="user"))
        if created["role"] != "user" or created["email"] != fixture["email"]:
            raise RuntimeError("Unexpected temporary user identity")
        user_id = str(uuid.UUID(created["id"]))
        try:
            # stdin goes to the isolated app directory. No password in adb arguments or shared storage.
            adb("shell", "-T", f"run-as {APP} sh -c 'cat > onboarding.json'", stdin=json.dumps(fixture))
            result = adb("shell", "am", "instrument", "-w", "-e", "class", TEST,
                         "-e", "onboardingLab", "true", RUNNER)
            print(result.replace(fixture["password"], "[redacted]").replace(fixture["email"], "[redacted]"))
            if "OK (1 test)" not in result:
                raise RuntimeError("Onboarding instrumentation failed")
        finally:
            try:
                reset()
            finally:
                if not request("DELETE", "v1/users/" + user_id, admin):
                    raise RuntimeError("Could not remove the temporary lab user")
                print("Temporary onboarding user removed.")
    finally:
        request("POST", "v1/auths/signout", admin, {})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    run(parser.parse_args().serial)
