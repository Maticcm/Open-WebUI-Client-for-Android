# Contributing to OpenWebUI Mobile

Small, reproducible reports are as helpful as patches. [Find an open issue](https://github.com/Maticcm/OpenWebUI-Mobile/issues) and comment with the task you want to try. Check for an existing report before filing another.

## iOS development

The [ios branch](https://github.com/Maticcm/OpenWebUI-Mobile/tree/ios) contains the experimental iPhone client. We welcome volunteer testers, designers and developers. You can help without writing code. If you have an iPhone but no build environment, tell us your device and iOS version in the [iOS discussion](https://github.com/Maticcm/OpenWebUI-Mobile/discussions/22). Coordinate a test build with a maintainer. Never share signing credentials or a device identifier publicly.

### Run the app on a Mac

Use an Apple Silicon Mac with Xcode, an installed iOS simulator runtime, Git, Python 3 and JDK 17. Launch Xcode once to finish setup. Make sure Xcode can find your JDK. Fork the repository, including the `ios` branch, then replace YOUR-USERNAME below.

```sh
git clone --branch ios https://github.com/YOUR-USERNAME/OpenWebUI-Mobile.git
cd OpenWebUI-Mobile
git switch -c iphone/my-change
cd iosApp
sh prepare.sh
./gradlew :composeApp:iosSimulatorArm64Test
open apple/OpenWebUI.xcodeproj
```

Choose **OpenWebUIHost**, select an ARM64 iPhone simulator and press **Run**. The build phase prepares the wrapper and embeds the Kotlin framework. For a physical phone, choose your connected device, select your local signing team in Signing & Capabilities and follow Xcode's device prompts. Keep signing and provisioning changes local.

Use a disposable account on an HTTPS Open WebUI server reachable from the phone. On the phone, localhost points to the phone itself. For the first test, sign in, select a model, send two messages, relaunch and reopen the saved chat. Check the same messages in the web client. Report whether you had to sign in again.

### Choose the right branch

- Target `ios` for SwiftUI, UIKit, Darwin, Keychain, iPhone UI and simulator work. Start in [iosApp](https://github.com/Maticcm/OpenWebUI-Mobile/tree/ios/iosApp). Run `python3 -B -m unittest discover -s iosApp/tools -p 'test_*.py'` from the repository root for tooling changes.
- Target `main` for Android and shared Kotlin behavior, models, backend contracts and tests. Follow the [Android build instructions](README.md#build-and-contribute). Add common tests for shared changes.
- The [sync workflow](.github/workflows/sync-core.yml) validates allowlisted shared files and tests the platforms before updating `ios`. Wait for it to finish, fetch the upstream iOS branch and update your topic branch before using a new shared API. Check [the synchronized revision](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/.core-revision). Leave synchronized paths and that marker to automation. Report conflicts with a workflow link.

### Report a bug or share test results

[Open an issue](https://github.com/Maticcm/OpenWebUI-Mobile/issues/new) or reply to the matching test issue. Include the following details.

- Device model, physical phone or simulator, iOS and Xcode versions, commit or build, and server version.
- Minimal steps, expected and actual behavior, frequency and whether a fresh launch changes the result.
- Relevant appearance, text size, keyboard and accessibility settings. Use matching light and dark screenshots for layout issues and short recordings for gestures.
- Redacted errors or a short Instruments trace summary for crashes or performance issues. Keep device and simulator measurements separate.

Use synthetic conversations. Crop or mask email addresses, server URLs, notifications, tokens and personal content. Never post credentials, raw diagnostic archives, provisioning profiles or private keys.

### Submit a pull request

Keep each change focused. Select the appropriate base branch above, link the issue, explain the user-visible change and list commands, devices and results. Include before-and-after evidence for UI changes. Say which checks you could not run. Leave generated builds, local configuration and test data out of Git.
