# Open WebUI Client for iPhone

This experimental client uses the canonical Kotlin sources in `../shared`. Make shared changes on `main` and let the synchronization workflow bring them here. The standalone build keeps the Android plugin out of the iOS toolchain.

## Unsigned ARM64 build on Windows with WSL

Install [xcross](https://xcross.sh/docs/compose/) with its Darwin SDK, a supported JDK and LLVM linker. Run these commands in Ubuntu from this directory. Use a Linux filesystem checkout for faster builds. For a private installation, set `XCROSS_CONFIG`, `GRADLE_USER_HOME`, `KONAN_DATA_DIR`, `JAVA_HOME` and `PATH` for that installation first.

```sh
sh prepare.sh
xcross compose setup
xcross compose doctor
xcross compose build --configuration release --ipa
```

Preparation stages the repository wrapper and dependency catalog in ignored paths. Repeat it after syncing. Check the project and toolchain sections of doctor. Direct device deployment requires a connected phone and Apple credentials. Neither is used by this unsigned build.

Pass the generated IPA path to `python3 verify_ipa.py <file.ipa>` to check the application identity, ARM64 executable, iOS device target, entry point and absence of signing material. The xcross runner starts the Kotlin Compose controller. Sign the archive separately before installation. Verify sign-in, model selection, chat, disconnection and relaunch on an iPhone before treating the build as tested.

## Xcode on Apple Silicon

Open `apple/OpenWebUI.xcodeproj` and select the OpenWebUIHost scheme. The SwiftUI host uses the same Kotlin view controller. Its build phase runs the Gradle wrapper, so Xcode must have access to a compatible JDK. For a simulator build, use an ARM64 simulator. To run the shared tests from this directory on a Mac:

```sh
sh prepare.sh
./gradlew :composeApp:iosSimulatorArm64Test
```

Windows cross-compilation does not exercise Xcode or the simulator. Keep physical-device, simulator and archive checks separate in the project status.

## Connect to a server

Enter your Open WebUI base address, including any reverse-proxy prefix. An omitted scheme uses HTTPS. Use the final server address because the client does not follow sign-in redirects.

For a trusted local network, an explicit HTTP address must use a private IPv4 address in `10.0.0.0/8`, `172.16.0.0/12` or `192.168.0.0/16`. Confirm the host and port before signing in. HTTP exposes passwords, session tokens and chat content to network interception. Use HTTPS whenever possible. HTTP sessions remain in memory and require a new sign-in after the process ends. A saved conversation still lives on your Open WebUI server.

The [Apple transport exceptions](https://developer.apple.com/documentation/bundleresources/information-property-list/nsapptransportsecurity/nsexceptiondomains) cover only those ranges. The client also checks each address and binds the confirmation to the full server path. A private address alone does not establish trust.

## Conversation persistence

Normal conversations use server history. Tap the sidebar symbol to browse Chats or search the server. Touch and hold a title to rename, pin or archive it. Archived chats support title filtering and restore. Choose Temporary chat for an unsaved conversation.

Tap the model name above the conversation to search or refresh models. Both sheets support swipe-down dismissal and a close button. Tap the copy symbol under an answer to copy its source.

Saved HTTPS sessions checkpoint draft text and model choices in Application Support. Each login has a random storage identifier in its device-only Keychain record. The app requests complete file protection, excludes the draft folder from backups and removes the current file at logout. Files contain no login credentials. Restoration requires a successful authenticated model request. The last edits can be lost if the process dies before the write completes. The serialized snapshot has a 2 MB limit.

Temporary conversations never enter the snapshot. HTTP and session-only sign-ins keep drafts in memory. A missing Keychain entitlement means signing in again after relaunch. Check [draft recovery](tools/README.md#draft-storage) separately on signed hardware.

The server receives the prompt before generation and the final reply after streaming. The client checks the selected branch before each write. This check is not an atomic lock. If a request is interrupted, check the server before resubmitting. Automatic recovery, remote cancellation and simultaneous edits still need testing. See the [two-turn test](tools/README.md#two-turn-persistence-check).
