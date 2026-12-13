# Apple targets and remaining iOS work

## Ownership and synchronization

Make shared changes on main, including tests. Keep iOS-specific configuration, Swift, Darwin and Compose host code inside iosApp on ios. Never edit synchronized files there. The Gradle catalog, wrapper, root build configuration, shared build script and common source sets (including resources and tests) are owned by main. See the [exact allowlist](../../tools/sync_core.py). Update the workflow triggers when extending it.

The [sync workflow](../../.github/workflows/sync-core.yml) starts from the ios tip. It checks the previous .core-revision (initially the branch point 421b30d), rejects divergent edits and stale source revisions, then restores only tracked paths from the triggering main commit. The staged diff against main must be empty for these paths. Android runs JVM tests, unit tests and debug assembly. Apple runners build the device framework and run simulator tests against the candidate, including the iPhone module once present.

An isolated write job reproduces the tested Git tree, checks the original ios tip, and pushes a fast-forward commit recording the source and run URL. No builds run with write permissions. A moving target, failed check or divergent path stops integration. Inspect the failed job, preserve conflicting work on a separate branch, submit common edits through main and rerun **Sync shared core** from main after resolving the difference. Never force-push. Check .core-revision and the job summary for the last integrated source. Legacy is excluded.

The experiment below predates the dedicated iPhone host. See [platform evidence](../PLATFORMS.md) for current status.

## What is shared

The Android conversation screen uses `BranchSelector` from the shared Compose source set. It draws its arrows using the layout direction, announces the current branch and exposes previous and next actions. Its caller supplies the text style, color and persistence callback. An unavailable callback disables both actions while keeping the selection visible.

The shared module also owns conversation models, branch traversal, Markdown parsing, typography preferences and service contracts. It declares static `OpenWebUIShared` frameworks for `iosArm64` and `iosSimulatorArm64`. Android builds still use AndroidX Compose and require no Apple SDK.

## Cross-compilation experiment · 12 December 2026

The test ran under Ubuntu in WSL using xcross 2.2.2, Temurin 21, Kotlin/Native 2.3.21, Swift 6.4.1 and LLD 21.1. The isolated project contained the Gradle wrapper, build scripts, version catalog and shared sources. The wrapper script used Unix line endings. The probe used a private Gradle home, Kotlin/Native directory and copy of the Swift Darwin SDK. No signing identity was configured.

The default SDK lookup missed the installed Swift bundle. Pointing `XCROSS_CONFIG` at a local configuration with `roots.darwinSdk`, `roots.javaHome`, `roots.konanData` and `tools.ld64.lld` resolved SDK and linker discovery. Making the private SDK stubs writable resolved the doctor's 29 stub warnings. The Gradle configuration also required OpenJDK 17, supplied through `org.gradle.java.installations.paths` in the isolated Gradle home.

| Check | Observed result | Evidence |
|---|---|---|
| Android and JVM | Both shared compilations and Android debug assembly succeeded in the Windows build. | `android-build-excerpt.log` |
| `xcross compose doctor` | Toolchain checks passed. Direct deployment still lacks `pymobiledevice3`. | `doctor-final.txt` |
| Kotlin/Native | Gradle ran `:shared:compileKotlinIosArm64` successfully. The Kotlin library manifest identifies `ios_arm64`. The first framework attempt then failed because the linker package lacked `llvm-libtool-darwin`. | `missing-libtool.log`, `klib-manifest.txt` |
| `xcross compose build --framework --verbose` | Adding Ubuntu's `llvm-21` package beside LLD in the private toolchain enabled a successful debug static framework build. LLVM inspection found ARM64 Mach-O objects, iOS build metadata and shared branch selector symbols. | `compile.log`, `framework-inspection.txt` |
| `xcross compose build --framework --target-platform simulator` | xcross rejected the Linux host and requires macOS for this target. | `simulator.log` |
| Release IPA with Kotlin entry | xcross rejected the missing `ComposeUIViewController` entry in `shared/src/iosMain`. There is no Swift host either. No IPA was produced. | `ipa-probe.log` |

Local evidence is in `D:\Tools\Android-Codex\evidence\ios-20261212`. The source digest list in `commonMain.sha256` identifies the exact probe inputs while other Android and search work continued in parallel.

The archived `OpenWebUIShared.framework/OpenWebUIShared` matched the WSL build byte for byte. Its SHA-256 is `4d69ad4f50e0c9f942a240718eaa2433edfc457acc615afc7e009a19b711a35e`. This verifies compilation and archive generation only. Application linking, launch, signing and hardware behavior remain unverified.

## What an iPhone client still needs

1. Move the screen state and actions behind a common presenter. Keep Android lifecycle and permission handling in the Android host. Render shared screens from an iOS `ComposeUIViewController` entry point.
2. Extend the Darwin gateway from authenticated temporary streams and local cancellation to persistent chats, uploads and downloads. Keep credentials in Keychain, scope cached content by server and account, and invalidate pending work on session changes.
3. Implement native audio capture, speech, routing, interruption and recovery with iOS audio services. Integrate document and photo selection, camera consent, sharing, keyboard insets and navigation gestures.
4. Supply app metadata, permission descriptions, fonts and notices, app icons and the required entitlements. Check that release packaging includes every resource and excludes test credentials.

## Device acceptance

Build and test the simulator and device architectures independently. Once a launchable entry exists, run `xcross compose build --target-platform iphone --configuration release --entry kotlin --ipa` for the Kotlin runner. Inspect the archive for a Payload app bundle, its plist, linked arm64 executable and resources. Verify signature state and provisioning requirements before handing an unsigned build to Feather for external signing.

After signing, record the actual iPhone model, OS version, app revision, archive digest and server version. On physical hardware verify:

- Cold launch, upgrade, relaunch, session restoration, account switching and logout with no cross-account data.
- Sign-in to the test server, streamed responses, cancellation, branch persistence, uploads and history after a connectivity change.
- Keyboard, safe areas, right-to-left layout, VoiceOver reading order, large accessibility sizes, light and dark themes.
- Microphone and camera consent, denial and recovery, Bluetooth and speaker routing, audio interruptions, lock and foreground transitions.

Record failures and evidence per capability. A linked framework alone cannot establish that the iOS app launches or works on hardware.
