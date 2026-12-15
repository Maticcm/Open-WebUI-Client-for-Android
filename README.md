<p align="center">
  <img src="design/icons/openwebui-client-icon.svg" width="88" alt="Open WebUI Client icon">
</p>
<h1 align="center">Open WebUI Mobile</h1>
<p align="center">Your Open WebUI conversations, at home on Android.</p>
<p align="center">
  <a href="https://github.com/Maticcm/OpenWebUI-Mobile/releases/tag/v2.0.0-beta.2"><img src="https://img.shields.io/badge/version-2.0.0--beta.2-555555?style=flat" alt="Version 2.0.0 beta 2"></a>
  <a href="https://github.com/Maticcm/Open-WebUI-Client-for-Android/releases"><img src="https://img.shields.io/github/downloads/Maticcm/Open-WebUI-Client-for-Android/total?color=555555&amp;style=flat" alt="Total GitHub release downloads"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-555555?style=flat" alt="GPL version 3 license"></a>
  <a href="https://github.com/Maticcm/Open-WebUI-Client-for-Android/actions/workflows/android.yml"><img src="https://github.com/Maticcm/Open-WebUI-Client-for-Android/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
</p>
<p align="center">
  <a href="https://github.com/Maticcm/OpenWebUI-Mobile/releases/tag/v2.0.0-beta.2"><img src="https://img.shields.io/badge/Download-Beta%202-222222?style=for-the-badge" alt="Download Beta 2"></a>
</p>
<p align="center">
  <a href="#quick-start">Quick start</a> · <a href="#development-status">Status</a> · <a href="ROADMAP.md">Roadmap</a> · <a href="#build-and-contribute">Contribute</a>
</p>

<p align="center">
  <img src="docs/images/welcome.png" width="220" alt="Welcome screen in light mode with appearance settings">
  <img src="docs/images/welcome-dark.png" width="220" alt="Welcome screen in dark mode with appearance settings">
  <img src="docs/images/chat-final.png" width="220" alt="A saved conversation with a walking itinerary for Ljubljana">
</p>

Open WebUI Client is an independent Android app for connecting to your [Open WebUI](https://github.com/open-webui/open-webui) server. V2 rebuilds the interface in native Jetpack Compose and keeps your conversations available across devices through your server.

> [!IMPORTANT]
> **Help bring OpenWebUI Mobile to iPhone**
>
> Have a Mac and a physical iPhone? We’re looking for volunteers to test the app, refine interactions and help with SwiftUI, UIKit, Kotlin Multiplatform or Compose Multiplatform. Testers need no coding experience.
>
> [Join the discussion](https://github.com/Maticcm/OpenWebUI-Mobile/discussions/22) · [Read the iOS guide](CONTRIBUTING.md#ios-development) · [Explore the iOS branch](https://github.com/Maticcm/OpenWebUI-Mobile/tree/ios)

## Features

- Connect to a server, sign in with a password and select a model.
- Stream responses and reopen, search and branch conversations.
- Read formatted messages and code blocks.
- Choose light or dark mode and customize fonts, conversation text size and spacing.
- Try dictation and read-aloud with a compatible server. Voice calls are experimental.

In Android development builds, use **+ → Search & tools** to choose a knowledge collection, server tool, web search or generation settings for the next message. Availability depends on your server and account. You can also start a temporary chat, create or revoke a server-hosted sharing link, export a saved branch as Markdown or text, and manage individual memories in Settings.

In Android development builds, tap **+ → Choose images** to pick photos or **+ → My files** to reuse a server file. Removing a draft attachment leaves the server copy intact.

On Open WebUI 0.14, development builds can keep a text response running while you switch chats or close the app. Type your message, tap **+** and choose **Send in background**. The conversation list shows active replies.

Beta 2 offers 14 color options including custom HEX accents and Android dynamic colors. You can reset colors and appearance without changing your reading preferences. **Continue in browser** supports server-managed sign-in. We tested Chrome with Dex OIDC on Open WebUI 0.13.5 and 0.14.0. Return to the app after the browser confirms sign-in.

## Quick start

You need Android 7.0 or later and a reachable Open WebUI server with password login and an available model. Beta testing used Open WebUI 0.14.0. If you have Beta 1, install Beta 2 directly over it to keep your data.

1. Download the [beta APK](https://github.com/Maticcm/OpenWebUI-Mobile/releases/tag/v2.0.0-beta.2) and verify its SHA-256 checksum. Open the APK and allow installation from your download source if prompted.
2. Enter your server URL, including any reverse-proxy prefix. Use HTTPS when possible. HTTP requires explicit consent and exposes traffic on the network.
3. Sign in, choose your appearance and select a model. Use a reachable hostname for a server on another computer.

> **Moving from V1** requires uninstalling V1 because V2 uses a different signing key. Save local drafts and your server address first, and confirm that you can sign in to the server. Uninstalling removes local app data. Server-saved chats remain on the server.

## Development status

The counts below cover Android. Track [iPhone progress](docs/PLATFORMS.md) separately or check the [latest core sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/workflows/sync-core.yml).

<!-- core-metrics:start -->
**Core beta: 37/37 implemented; 36/37 verified.** This priority subset is distinct from the full parity inventory below.
<!-- core-metrics:end -->

Beta 2 adds encrypted drafts, background replies on compatible servers and multiple photo selection. Advanced Open WebUI workflows are still in development. The counts below are generated from the [acceptance ledger](docs/NATIVE_REQUIREMENTS.md).

<!-- metrics:start -->
| Measure | Checks | Share |
|---|---:|---:|
| Functional implementation | 215/632 | 34.02% |
| Verified feature parity | 122/632 | 19.30% |
| UI completion | 108/632 | 17.09% |
| UX and animation verification | 7/632 | 1.11% |
| Automated test coverage | 160/632 | 25.32% |
| Multiplatform portability | 100/632 | 15.82% |

122 VERIFIED · 93 IMPLEMENTED · 26 PARTIAL · 389 MISSING · 2 BLOCKED · 0 NOT APPLICABLE
<!-- metrics:end -->

Automated test coverage counts requirements linked to tests. Portability counts requirements with shared Kotlin implementations. [See the technical matrix](docs/NATIVE_FEATURE_PARITY.md) for definitions and evidence.

## Roadmap

Upcoming work includes broader authentication, attachments, audio, workspace and accessibility coverage. See the [roadmap and complete feature checklist](ROADMAP.md) and the [changelog](CHANGELOG.md).

## Build and contribute

Install JDK 17, Android SDK 36, Build Tools 36.0.0 and Python 3.10 or later. Set `ANDROID_HOME` or configure the SDK in Android Studio, then run:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :shared:jvmTest :app:lintDebug
python3 docs/check_parity.py
```

On Windows use `gradlew.bat` and `python`. The debug APK is in `app/build/outputs/apk/debug/`.

Open pull requests against `main`. Include tests and screenshots when relevant. Update the [acceptance checks](docs/NATIVE_REQUIREMENTS.md) and run `python3 docs/check_parity.py --write` to synchronize progress. [Report an issue](https://github.com/Maticcm/Open-WebUI-Client-for-Android/issues/new) with reproduction steps and app, Android and server versions. Remove private data and credentials.

## Known limitations

OIDC-only login, realtime voice, advanced collaboration and full administration are outside the verified beta scope. See the [roadmap](ROADMAP.md) for current gaps.

The [experimental iPhone client](https://github.com/Maticcm/OpenWebUI-Mobile/tree/ios/iosApp) created and reopened a saved chat on Open WebUI 0.14.0. Android and the web interface displayed both turns. Virtual iPhone tests also cover search, [switching models](docs/PLATFORMS.md#iphone-editor-switching), [uploading documents](docs/PLATFORMS.md#iphone-files-import), [selecting photos](docs/PLATFORMS.md#iphone-photos), [managing server files](docs/PLATFORMS.md#iphone-account-files) and [copying code](docs/PLATFORMS.md#iphone-code-blocks). [Draft storage](docs/PLATFORMS.md#iphone-draft-storage) passed an isolated restart test. Physical iPhone verification is pending.

## License and attribution

Released under the [GNU GPL v3](LICENSE). Bundled fonts have their own [license notices](app/src/main/assets/font-licenses). Unicode normalization uses [doistx-normalize](https://github.com/Doist/doistx-normalize), distributed under its [MIT license](app/src/main/assets/normalize-license.txt). [V1 remains available](https://github.com/Maticcm/Open-WebUI-Client-for-Android/tree/legacy).

This independent project is unaffiliated with the Open WebUI team. [Open WebUI](https://openwebui.com/) provides the server and reference interface and retains its own branding and license.

## Support the project

Support development on [Ko-fi](https://ko-fi.com/maticcukimikeln) with a gift of any amount. Monthly supporters (€2.99/month) and lifetime supporters (€10 or more once) can get [early builds](docs/SUPPORTER_PROGRAM.md) about 3–7 days before eligible public releases, with a one-time thank-you when the app opens.

Every feature stays free. Critical security and stability fixes go to everyone immediately.

<a href="https://ko-fi.com/maticcukimikeln"><img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_red.png" width="210" alt="Support me on Ko-fi"></a>
