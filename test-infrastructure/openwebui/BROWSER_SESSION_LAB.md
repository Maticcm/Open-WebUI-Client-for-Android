# Disposable browser-session protocol check

`browser_session_lab.py` verifies the native-session network protocol against the existing local Open WebUI lab. It creates a temporary regular user, requests and authorizes a session, delivers the server-issued callback to the Android loopback listener, rejects code replay, checks refresh retry and revocation, then removes the temporary user. Authorization is performed directly through the test server API and callback delivery is simulated with a socket: this is **not** an Android browser, Custom Tab or OIDC end-to-end test.

Start the v0.14.0 lab on `127.0.0.1:18080` or the v0.13.5 compatibility lab on `127.0.0.1:18081`. Build and install the matching debug and Android test APKs on the disposable `OpenWebUI_Pixel10_API37_2` AVD, without uninstalling an existing app or clearing its data. Set `OWUI_LAB_ADMIN_EMAIL` and `OWUI_LAB_ADMIN_SECRET` in the local shell to that lab's administrator credentials. Do not put credentials in the repository or command history.

```powershell
. 'D:/Tools/Android-Codex/Enter-Android.ps1'
adb -s emulator-5554 emu avd name
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5554 install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python test-infrastructure/openwebui/browser_session_lab.py --serial emulator-5554 --port 18080
```

Use port `18081` with the compatibility lab's administrator credentials for v0.13.5. The script validates the AVD and server version, transfers its one-use user credentials to the app's private directory over stdin, and removes that fixture and user in `finally`. It only connects to loopback. If cleanup reports an error, inspect the disposable lab before retrying.

Add `--signout` to exercise bearer sign-out with a separate temporary user. Both current labs lack Redis: their password bearer token remains accepted after the server returns success. A successful response therefore does not establish token revocation. Test session-bound credentials and a Redis-enabled deployment separately.

## Cross-account drafts

With the same lab environment and matching debug and instrumentation APKs installed, run
`python -B test-infrastructure/openwebui/browser_session_lab.py --serial emulator-5554 --port 18080 --drafts`.
Repeat with port 18081 for 0.13.5. Use the verified disposable emulator serial.

The harness creates two temporary ordinary users with identical display names. The Android test uses a temporary profile, signs in as A, B and A again, and checks typed and shared text before and after each sign-out. It restores the prior profile. The harness removes both users. This checks explicit sign-out, not process death or token expiry.

## Chrome and Dex

This isolated Docker project binds two loopback ports. Dex uses an in-memory mock identity connector. The fixture accepts anyone who can reach it. Never expose it publicly or reuse its client configuration. The first user is the administrator of this disposable instance. No model is configured.

From the project Android shell, install matching debug and test APKs on the disposable Pixel 10 with Chrome. Verify the serial and ensure both reverse ports are unused. Run the following in PowerShell.

```powershell
$serial = "emulator-5554"
adb -s $serial emu avd name
adb -s $serial reverse --list
$lab = "test-infrastructure/openwebui/oidc.compose.yaml"
$env:OIDC_LAB_VERSION = "v0.14.0"
$env:OIDC_LAB_HOST = "127.0.0.1"
docker compose -f $lab up -d
adb -s $serial reverse tcp:15556 tcp:15556
adb -s $serial reverse tcp:18084 tcp:18084
# Wait for startup. The following must return Dex.
(Invoke-RestMethod http://127.0.0.1:18084/api/config).oauth.providers.oidc
adb -s $serial shell am instrument -w -e dexLab true -e compat false -e class com.maticcm.openwebuiclient.OnboardingLabTest#dexBrowserRoundTrip com.maticcm.openwebuiclient.test/androidx.test.runner.AndroidJUnitRunner
```

In Chrome tap **Get started**, then **Continue with Dex** within 115 seconds. The test waits for encrypted session storage, brings Android to the foreground, checks the chat editor, signs out and restores the previous profile. A fresh browser origin is required to exercise the provider redirect. Confirm the server recorded both OIDC login and callback without copying callback parameters.

Clean up this disposable project after each run.

```powershell
docker compose -f $lab down -v
adb -s $serial reverse --remove tcp:15556
adb -s $serial reverse --remove tcp:18084
```

For the compatibility run change the version to `v0.13.5`, the host to `localhost` and the instrumentation argument to `-e compat true`. The app uses that second browser origin to avoid the previous server cookie.

## Account controls on Open WebUI 0.14

Run from the repository root with the same disposable AVD and matching debug APKs as above. These two optional services use temporary data directories and loopback ports. Stopping either service loses its test accounts. They share the mock provider with the main lab.

For session listing, remote revocation and password change, start the access lab and create its first administrator. Supply that lab’s credentials through the environment variables above. The script creates and removes its own regular user.

```powershell
docker compose -f test-infrastructure/openwebui/compose.yaml --profile access up -d access-lab
# After administrator setup and environment configuration
python test-infrastructure/openwebui/browser_session_lab.py --serial emulator-5554 --port 18082
```

For enrollment, factor replacement, one-time recovery and API key lifecycle, start a fresh security lab. Leave first-run setup untouched. The test creates a random administrator and uses its newly issued setup key. Stop only that service after testing.

```powershell
docker compose -f test-infrastructure/openwebui/compose.yaml --profile security up -d --wait account-security
adb -s emulator-5554 shell am instrument -w -e freshAccountLab true -e class com.maticcm.openwebuiclient.data.network.AccountSecurityLabTest com.maticcm.openwebuiclient.test/androidx.test.runner.AndroidJUnitRunner
docker compose -f test-infrastructure/openwebui/compose.yaml --profile security stop account-security
```

These protocol tests exercise the production transport and repositories using local HTTP with disposable data. They do not validate the HTTPS-only settings UI, Safari authorization or iPhone Keychain.
