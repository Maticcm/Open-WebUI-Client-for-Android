# Supporter builds

OpenWebUI Mobile is free. If you’d like to help maintain it, visit [Ko-fi](https://ko-fi.com/maticcukimikeln). Monthly Supporter costs **€2.99 per month**. A **one-time contribution of €10 or more** qualifies for Lifetime Supporter. Voluntary gifts of any amount are welcome.

Supporters get eligible builds about **3–7 days early** and a short thank-you on first opening. Critical security and stability fixes go to everyone immediately. The same features ship in both editions. Anyone can build either from source.

**Continue** dismisses the thank-you immediately, including offline. A local preference remembers the acknowledgement across updates. A fresh installation without that preference can show it again. The regular edition always bypasses the screen. No payment check, Ko-fi connection, account or license key is required to run either build. The support link opens Ko-fi only on request.

## Build both editions

Use the same clean source revision, version and signing identity within each platform pair. Record the Android commit on `main`, the iOS commit on `ios` and its synced `.core-revision`. Confirm that the shared paths match the intended Android revision. Keep both worktrees unchanged until the pair finishes.

### Android

`supporterBuild` defaults to `false`. Use the project Gradle wrapper. A second build writes to the same output path, so keep the first APK before starting the second. Run the following in a fresh checkout with a new output directory.

```sh
set -eu
out="$(mktemp -d)"
echo "$out"
for edition in supporter regular; do
  enabled=false
  if [ "$edition" = supporter ]; then enabled=true; fi
  ./gradlew :shared:jvmTest :app:testDebugUnitTest :app:testReleaseUnitTest \
    :app:lintRelease :app:assembleRelease -PsupporterBuild="$enabled"
  cp app/build/outputs/apk/release/app-release-unsigned.apk "$out/$edition-unsigned.apk"
done
```

For just one APK, use `./gradlew :app:assembleRelease` or `./gradlew :app:assembleRelease -PsupporterBuild=true`. On Windows use `.\gradlew.bat` from the Android development shell.

In GitHub Actions run [Android release pair](../.github/workflows/android-pair.yml) on `main`. Both jobs pin the dispatch SHA, run JVM tests and release lint, build unsigned release candidates and run focused Compose tests on disposable debug emulators. Require **both** jobs to pass. The unsigned artifacts include separate SHA-256 files for transport checks. The workflow has read-only repository access. It never signs or publishes.

### iPhone

Use the [iOS branch](https://github.com/Maticcm/OpenWebUI-Mobile/tree/ios/iosApp) and its existing xcross setup. From the repository root in PowerShell, run these separately and keep the output archives and their adjacent `.ipa.sha256` files.

```powershell
./iosApp/tools/build-phone.ps1 -BuildOnly -SupporterBuild
./iosApp/tools/build-phone.ps1 -BuildOnly
```

The Windows output folder is `%LOCALAPPDATA%\OpenWebUI-testing`. In a configured WSL shell, use `python3 -B iosApp/tools/build_device.py "$out" --supporter-build` and repeat without `--supporter-build`. Supply a new output directory. Verify the unsigned device archives individually.

```sh
python3 iosApp/verify_ipa.py "$out/OpenWebUI-Supporter.ipa"
python3 iosApp/verify_ipa.py "$out/OpenWebUI.ipa"
```

For Xcode, run `sh prepare.sh` inside `iosApp`, open `apple/OpenWebUI.xcodeproj` and select `OpenWebUIHost`. Pass `SUPPORTER_BUILD=true` or `SUPPORTER_BUILD=false` as an Xcode build setting. For separate Gradle tests in that directory use `./gradlew :composeApp:iosSimulatorArm64Test -PsupporterBuild=true` and repeat with `false`. Check [iPhone CI](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/.github/workflows/iphone.yml) for both editions. A simulator or framework check alone cannot establish that the device IPA works.

## Before distribution

1. **Verify identity.** Keep the package or bundle identifier, application version and permissions identical across editions. Use the existing V2 signing process on each aligned Android APK. Keep keys local. Verify each final signed APK with [verify_release.py](../tools/verify_release.py). Supply the approved version, version code and Android build tools directory. For example, run `python3 tools/verify_release.py "$apk" --build-tools "$ANDROID_HOME/build-tools/36.0.0" --version "$version" --code "$code"`. The verifier checks the V2 signer and writes the final `.apk.sha256`. Signing changes the digest. Never reuse an unsigned checksum for a signed APK.
2. **Test upgrades.** On a disposable target install the compatible regular build, sign in with a test account, save a server chat, leave an unsent draft and select a theme. Install the supporter build in place without clearing data. On Android use `adb -s "$serial" install -r "$apk"`. On iPhone keep signing team, bundle ID and Keychain access consistent. Use a saved HTTPS session for persistence tests. Independently signed IPAs can have different entitlements.
3. **Observe first use.** Record the reveal, dismiss immediately and check the same account, chat, draft and appearance. Relaunch the supporter build, update to regular and return to supporter. The acknowledged screen must stay dismissed. Also check fresh regular and supporter installs, offline Continue, light and dark mode, large text, screen readers and reduced motion. Verify the support link by inspecting its destination without making a payment.
4. **Record evidence.** Keep screenshots, recordings, OS versions, source revisions, test results, signer details and checksums with the release record. Separate Android emulator, vphone, Xcode simulator and physical-device results. Compare startup after acknowledgement, chat, model selection, streaming and settings in both editions. Stop on any unexpected difference or data loss. Exclude all debug, isolated HTTP lab and local-test builds from distribution.
5. **Publish only after release approval.** Use distinct filenames such as `OpenWebUI-Mobile-<version>-supporter.apk` and `OpenWebUI-Mobile-<version>-regular.apk`. Keep iPhone archives in version-specific directories. Verify each sidecar against its final filename and bytes. Distribute eligible supporter builds, corresponding source revision and checksums through [Ko-fi](https://ko-fi.com/maticcukimikeln). Record the date and scheduled public release. Publish the tested regular artifacts and their checksums on GitHub about 3–7 days later, with immediate public availability for critical security or stability fixes. If code changes, rebuild and retest the pair under a fresh version. Never replace published assets.

The iPhone client remains experimental. Its separate release gates and device testing requirements still apply. The presence of two compiled builds grants no publication approval.

## Verification log

**14 December 2026 · Android debug** — Pixel 10 API 37.2 disposable emulator, same package and debug signer. Both flag values passed debug unit tests and four device checks in `AppreciationTest` and `SupportButtonTest`. A regular install opened the existing chat workspace. An in-place supporter update displayed the animated acknowledgement. After Continue, a force-stop, a regular update and a second supporter update all reopened the same signed-in workspace with the original unsent text, model and dark palette. No uninstall or data reset was used. Frame review caught the system light palette briefly appearing inside the first reveal. The revised recording showed the saved dark palette from the first visible thank-you frame. Android's system launch splash still follows the OS theme.

This checks the named data and journeys only. Repeat with signed release builds and the final versions before distributing either artifact.
