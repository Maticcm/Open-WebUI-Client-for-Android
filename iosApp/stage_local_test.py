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
    shutil.copyfile(source / "iosApp/tools/DraftProbe.kt", kotlin / "DraftProbe.kt")
    replace(kotlin / "MainViewController.kt", [
        ('Label("Connect to your server", 32, strong = true)', '''Label("Local test only", 32, strong = true)
        var probe by remember { mutableStateOf("Test draft storage") }
        Action(probe, full, enabled = idle && probe == "Test draft storage") {
            probe = "Checking drafts..."
            scope.launch {
                probe = try { probeDraftStorage() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { "Draft check failed" }
            }
        }'''),
        ("remember { DarwinChat() }", '''remember {
            var interruptReceipt = true
            DarwinChat(persist = false, onUploadReceipt = { draft ->
                if (interruptReceipt && draft == "retry probe") {
                    interruptReceipt = false
                    throw ApiException(503, "local-test-receipt-failure")
                }
            })
        }'''),
        ("Sign in for this session only. Keychain is unavailable, so reopening the app will require sign-in.",
         f"HTTP to {ENDPOINT} is unencrypted. Use a disposable account only. The HTTP session is never saved."),
        ('Entry(address, "https://your.server", KeyboardType.Uri, idle, full) {\n'
         '                        address = it\n'
         '                        checkError = null\n'
         '                    }',
         f'Action("Use HTTP test server", full, enabled = idle && address.isEmpty()) {{ address = "{ENDPOINT}" }}'),
        ('Action(if (idle) "Sign in"', 'Action(if (idle) "Sign in over HTTP"'),
    ])
    print(f"Test-only build staged in {app}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--allow-local-http", action="store_true", required=True)
    stage(Path(__file__).resolve().parents[1], parser.parse_args().destination.resolve())
