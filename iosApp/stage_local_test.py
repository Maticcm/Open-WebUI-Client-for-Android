"""Generate an isolated xcross project for disposable VM tests. Never ship this variant."""
from pathlib import Path
import argparse
import plistlib
import shutil


TEST_HOST = "10.0.2.2"
ENDPOINT = f"http://{TEST_HOST}:18080"
APP_ID = "com.maticcm.openwebuiclient.localtest"
NAME = "OWUI Local Test"
ATS = {"NSExceptionDomains": {TEST_HOST: {"NSExceptionAllowsInsecureHTTPLoads": True}}}


def replace(path, changes):
    text = path.read_text(encoding="utf-8")
    for before, after in changes:
        if text.count(before) != 1:
            raise ValueError(f"{path.name} changed. Review the local test variant before building.")
        text = text.replace(before, after)
    path.write_text(text, encoding="utf-8")


def stage(source, destination):
    if destination.is_relative_to(source):
        raise ValueError("Choose a new directory outside the repository")
    destination.mkdir(parents=True, exist_ok=False)
    for name in ("gradlew", "gradle/libs.versions.toml", "gradle/wrapper/gradle-wrapper.jar",
                 "gradle/wrapper/gradle-wrapper.properties", "iosApp/prepare.sh",
                 "iosApp/settings.gradle.kts", "iosApp/gradle.properties",
                 "iosApp/xcross_project.yaml", "iosApp/composeApp/build.gradle.kts"):
        target = destination / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source / name, target)
    for name in ("shared/src/commonMain", "iosApp/composeApp/src/iosMain", "iosApp/host"):
        shutil.copytree(source / name, destination / name)

    app = destination / "iosApp"
    info = app / "host/Info.plist"
    metadata = plistlib.loads(info.read_bytes())
    metadata["NSAppTransportSecurity"] = ATS
    metadata["CFBundleDisplayName"] = NAME
    info.write_bytes(plistlib.dumps(metadata))
    replace(app / "host/Configuration/Config.xcconfig", [
        ("PRODUCT_BUNDLE_IDENTIFIER = com.maticcm.openwebuiclient", f"PRODUCT_BUNDLE_IDENTIFIER = {APP_ID}"),
        ("PRODUCT_NAME = Open WebUI Client", f"PRODUCT_NAME = {NAME}"),
    ])

    kotlin = app / "composeApp/src/iosMain/kotlin"
    replace(kotlin / "DarwinChat.kt", [
        ("    val raw = input.trim().trimEnd('/')",
         f'    if (input == "{ENDPOINT}") return ServerEndpoint(input, allowInsecure = true)\n'
         "    val raw = input.trim().trimEnd('/')"),
        ("open(server, user, remember = true)", "open(server, user, remember = !server.allowInsecure)"),
    ])
    replace(kotlin / "MainViewController.kt", [
        ('Label("Connect to your server", 32, strong = true)', 'Label("Local test only", 32, strong = true)'),
        ("Use your Open WebUI email and password. Your session is stored in this iPhone’s Keychain.",
         f"HTTP to {ENDPOINT} is unencrypted. Use a disposable account only. The HTTP session is never saved."),
        ('Entry(address, "https://your.server", KeyboardType.Uri, idle, full) { address = it }',
         f'Action("Use HTTP test server", full, enabled = idle && address.isEmpty()) {{ address = "{ENDPOINT}" }}'),
        ('Action(if (idle) "Sign in"', 'Action(if (idle) "Sign in over HTTP"'),
    ])
    print(f"Test-only build staged in {app}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--allow-local-http", action="store_true", required=True)
    stage(Path(__file__).resolve().parents[1], parser.parse_args().destination.resolve())
