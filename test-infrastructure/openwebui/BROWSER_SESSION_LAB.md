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
