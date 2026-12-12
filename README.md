<img src="design/icons/openwebui-client-icon.svg" width="80" alt="Open WebUI Client icon">

# Open WebUI Client for Android

An independent native Android client for [Open WebUI](https://github.com/open-webui/open-webui). Connect to your own server, choose a model and continue a conversation across devices. The Android interface is built in Jetpack Compose.

**Public Beta 1** · [Download APK](https://github.com/Maticcm/Open-WebUI-Client-for-Android/releases/download/v2.0.0-beta.1/Open-WebUI-Client-2.0.0-beta.1.apk) · [SHA-256](https://github.com/Maticcm/Open-WebUI-Client-for-Android/releases/download/v2.0.0-beta.1/Open-WebUI-Client-2.0.0-beta.1.apk.sha256) · [Release notes](https://github.com/Maticcm/Open-WebUI-Client-for-Android/releases/tag/v2.0.0-beta.1)

> **Installing over V1 will fail.** V2 keeps the package name but uses a new signing key. Before uninstalling V1, save drafts and your server address, then confirm that you can sign in and see your chats on the server. Uninstalling erases local app data. Chats saved on the server stay there.

<img src="docs/images/welcome.png" width="280" alt="Welcome screen with appearance choices and setup"> <img src="docs/images/chat-final.png" width="280" alt="A saved Qwen3 conversation with a walking itinerary for Ljubljana">

## Connect your server

1. Use Android 7.0 or later and a reachable Open WebUI server with password login and an available model. Beta testing used Open WebUI 0.14.0.
2. Download the APK, compare its SHA-256 with the checksum and open it. Allow installation from the download source if prompted.
3. Enter the server base URL, including any proxy prefix, such as `https://chat.example.org`. Use HTTPS. Plain HTTP requires consent and exposes traffic on the network.
4. Sign in, choose an appearance and select a model. If the server is on another computer, use its reachable hostname instead of localhost.

## What to try

- Stream a reply, switch models and reopen saved conversations from history.
- Search chats, follow conversation branches and read formatted answers with code blocks.
- Customize text size, spacing and separate chat and code fonts. Inter and JetBrains Mono ship with the app.
- Try dictation and read-aloud with a compatible audio setup. Voice calls are experimental.

OIDC-only login, realtime voice, advanced collaboration and full administration are outside the verified beta scope. Keep the web interface available for those workflows.

## Development status

<!-- metrics:start -->
| Measure | Checks | Share |
|---|---:|---:|
| Functional implementation | 153/629 | 24.32% |
| Verified feature parity | 65/629 | 10.33% |
| UI completion | 65/629 | 10.33% |
| UX and animation verification | 7/629 | 1.11% |
| Automated test coverage | 71/629 | 11.29% |
| Multiplatform portability | 28/629 | 4.45% |

65 VERIFIED · 88 IMPLEMENTED · 13 PARTIAL · 461 MISSING · 2 BLOCKED · 0 NOT APPLICABLE
<!-- metrics:end -->

Counts cover applicable acceptance checks. Test coverage counts checks linked to automated tests, not lines of code. Portability counts shared Kotlin implementations. Interactive MCP content and realtime voice verification remain blocked by the need for a native renderer and a realtime-enabled test server respectively.

See the [roadmap](ROADMAP.md), [technical matrix](docs/NATIVE_FEATURE_PARITY.md) and [changelog](CHANGELOG.md).

## Build and contribute

Use JDK 17, Android SDK 36, Build Tools 36.0.0 and Python 3.10 or later. From a checkout of `main`, set `ANDROID_HOME` or configure the SDK in Android Studio.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :shared:jvmTest :app:lintDebug
python3 docs/check_parity.py
```

On Windows use `gradlew.bat` and `python`. The debug APK is under `app/build/outputs/apk/debug/`.

[app](app) owns Android screens, networking and device services. [shared](shared) holds portable Kotlin logic and selected Compose Multiplatform UI. iOS is planned. There is no verified iOS app.

Open pull requests against `main` with regression tests and screenshots for UI changes. Update the [acceptance checks](docs/NATIVE_REQUIREMENTS.md) with evidence and run `python3 docs/check_parity.py --write`. [Report a bug](https://github.com/Maticcm/Open-WebUI-Client-for-Android/issues/new) with Android, app and server versions, steps, and expected and actual results. Remove tokens, private URLs and chat content.

## License and credits

[GPL v3](LICENSE) · [Font licenses](app/src/main/assets/font-licenses) · [V1 source](https://github.com/Maticcm/Open-WebUI-Client-for-Android/tree/legacy)

This independent project is unaffiliated with the Open WebUI team. [Open WebUI](https://openwebui.com/) provides the server and the reference interface and retains its own branding and license. [Support development on Ko-fi](https://ko-fi.com/maticcukimikeln).
