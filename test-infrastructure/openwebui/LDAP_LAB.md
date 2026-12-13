# Disposable LDAP verification lab

This local-only fixture runs OpenLDAP, a deterministic model provider, and separate Open WebUI v0.14.0 and v0.13.5 instances. All names, passwords and signing keys in `ldap.compose.yaml` and `ldap-fixture.ldif` are public test data. LDAP is unencrypted inside an isolated Docker network. Never use this configuration for real accounts or expose it to a network.

From the repository root, initialize the Android shell and build and install the debug app and test APK on the **disposable** primary AVD. Verify its serial and name first; use the actual serial in place of `emulator-5554` below. An existing installation must have the same debug signer. Do not uninstall or clear another profile to make installation succeed.

```powershell
. 'D:/Tools/Android-Codex/Enter-Android.ps1'
adb -s emulator-5554 emu avd name
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5554 install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
docker compose -f test-infrastructure/openwebui/ldap.compose.yaml up -d --wait --wait-timeout 180
```

Run the opt-in test once per server. It verifies the advertised LDAP-only configuration, rejects a bad password, signs in with the directory fixture, and loads the authenticated model list. On an empty server, the successful bind initializes the first account.

```powershell
adb -s emulator-5554 shell am instrument -w -r -e ldapLab true -e ldapPort 18082 -e ldapVersion 0.14.0 -e ldapUser mobile-test -e ldapPassword lab-user-password -e class com.maticcm.openwebuiclient.LdapLiveLabTest com.maticcm.openwebuiclient.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 shell am instrument -w -r -e ldapLab true -e ldapPort 18083 -e ldapVersion 0.13.5 -e ldapUser mobile-test -e ldapPassword lab-user-password -e class com.maticcm.openwebuiclient.LdapLiveLabTest com.maticcm.openwebuiclient.test/androidx.test.runner.AndroidJUnitRunner
```

Inspect the instrumentation output for `OK (1 test)`; the adb exit code alone does not establish a passing JUnit result. Run `LdapSignInUiTest` separately for the Compose method selector. These tests do not establish compatibility with every enterprise directory or MFA configuration.

The following removes only the `openwebui-ldap-lab` Compose project and its disposable anonymous data volumes. It does not target the separate `openwebui-android-lab` instance. Run it only when the LDAP fixture data can be discarded.

```powershell
docker compose -f test-infrastructure/openwebui/ldap.compose.yaml down --volumes
```
