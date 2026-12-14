# Platform verification

Android uses the [core milestone and full ledger](../ROADMAP.md). iPhone uses the same feature definitions, with a smaller first-device milestone below. No Android result transfers automatically to iOS. A dash means no measurements yet.

| Platform | Implementation | Runtime verification | UI and UX | Motion |
|---|---|---|---|---|
| Android | [Tracked core](../ROADMAP.md#core-beta-priorities) | [Acceptance evidence](NATIVE_REQUIREMENTS.md) | Emulator evidence only for tested flows | Device frame pacing still open |
| iOS | Password sign-in, model selection, saved and temporary chat, Keychain in source | Apple simulator launch and vphone chat passed, 0/6 physical-device journeys | Simulator onboarding reviewed, 0/2 physical layout checks | 0/1 motion checks |

## Saved conversations on 14 December 2026

The isolated vphone run 20261214-090300 used iOS 27.0.1, Open WebUI 0.14.0 and the deterministic fixture model. Local-test IPA SHA-256 `654e432453bea6452382f314b19081d7ee244ed5c40a1b5c6e8f7661a03a1a69` used the canonical graph codec from main 1bcacc7 in an external staging directory. [Automatic sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49238933708) passed both platforms. A Git diff confirmed identical shared sources, tests and Gradle catalog before the [iPhone implementation](https://github.com/Maticcm/OpenWebUI-Mobile/commit/c135877) landed. The final partial-reply label was revised after the device run.

- Signed in and sent two turns. An independent API session verified four unique linked nodes, roles, model IDs and completed replies. See `first.jpg` and `second.jpg`.
- Terminated PID 385, launched PID 529 and signed in again. Reopening the title in Chats restored both turns. See `restart.jpg` and `reopened.jpg`. The test variant deliberately has no saved session.
- A different API session renamed the chat. Opening Chats picked up the title. The draft survived switching to a new chat, a different model and a temporary chat. Reopening the saved chat restored the original model and draft. See `remote.jpg`, `draft.jpg`, `models.jpg`, `temp-reply.jpg`, `search.jpg` and `back.jpg`.
- The official web search preview displayed both prompts and both replies. The Android Pixel 10 API 37.2 opened the renamed chat from Recent and displayed the full transcript. See `android.png`. Android used dark mode and iOS light. The iPhone still needs matching response actions, chat title and composer controls.
- No application crash reports were returned. The guest sampled 111,869,952 resident bytes and 0.38% of one guest CPU core over three idle seconds. No physical performance inference is possible.

This checks a remote rename, not concurrent text edits, live socket events or interrupted-generation recovery. The web preview and Android checks were performed after the remote rename. The full ordered acceptance journey remains open.

## Evidence from 13 December 2026

- [Core sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49128590537) brought the shared sign-in request and model decoder from main to ios. The resulting shared files matched main.
- [Apple simulator](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49130006987) at ios revision 96657ea built the ARM64 framework, ran simulator tests, built the SwiftUI host and launched the app. Both onboarding screenshots showed the server, email, password and sign-in controls inside the safe area. No server interaction was exercised by this run.
- [Windows lab](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/iosApp/tools/WINDOWS.md) at ios revision e4b9005 used vphone 0.5.37, iOS 27.0.1 and RTX 3080 Vulkan rendering. The signed-out production build launched and accepted a server address. The guest lacked Keychain access, so the app offered an in-memory session. Neither real Keychain persistence nor Feather installation has been verified.
- A separate, disposable HTTP build connected to Open WebUI 0.14.0 on the host. Touch and hardware keyboard input, sign-in, model list, two temporary turns using a deterministic fixture, model selection, New chat and sign-out passed. The fixture returns a fixed response. No model quality or history persistence is inferred.
- The production and local-test unsigned ARM64 IPA digests were `df53eec55b11bc877168fafe5b22f81e5dddf5d72a8d548af3407902263a258b` and `d7f3a25a6046d2a05b81763d9574c76a59e9b2a6180495c780536d913ee612c7` respectively.
- While Android tests ran, a four-second iOS sample showed 79 MB resident and 0.19% of one guest CPU core at rest. The first scripted input did not appear after a one-second focus delay. Repeating with four seconds succeeded. No app crash report or Vulkan device loss was observed. Software keyboard, input latency, animation frame pacing and sustained load remain open.
- Android's Pixel 10 API 37 emulator passed eight history and palette checks, including selecting colors and resetting appearance at 200% font scale.

### Streaming and recovery

The Windows lab built iOS source `62474fc` with shared core `150028a` in an isolated checkout. The disposable HTTP IPA (SHA-256 `1bab76d3e219c8ebd9542d6e69f907fad4837fa036d00652ee9243c1640d3543`) ran against Open WebUI 0.14.0 with the repository's [model fixture](../test-infrastructure/openwebui/mock.py).

1. Send “Show the scroll demo”. Stop appeared during generation. Stopping in section 12 kept the partial response and restored the original draft.
2. Resend the draft. The response reached section 20, Stop disappeared and the composer cleared.
3. Start a new chat and send “Show the reading demo”. Expanding reasoning revealed its text. The source appeared beneath the answer. Headings and tables still showed raw Markdown in this build.

The guest reported no app crashes. These checks cover local cancellation in a temporary chat. They do not establish server-side cancellation or reconnect behavior.

### Native answer layout

Repeated the reading demo on vphone with iOS revision `054da4c`. Visual review confirmed a formatted heading, bold text, bullet alignment, Kotlin code panel, two-column table and source label. Sign-out returned to empty fields. No guest crash was reported. Math and Mermaid still display source on iOS. The virtual GPU reported sRGB translation differences, so physical color accuracy remains unverified.

- Tested local IPA SHA-256 `68f1d1cae28115086c3e2e3b13d86a86aed5dca2c4e6cd3cd87fc04a4887f5c7`
- Unsigned production IPA SHA-256 `5b194566af32de6d4b31cb87bfde6eed83bfd08580145aefb4e296ff374dba72` (build only)

## First iPhone acceptance

- [ ] Cold launch after signing and installation, then relaunch.
- [ ] Connect to a real HTTPS Open WebUI server and recover from failed sign-in.
- [ ] Select an available model and receive two related replies.
- [ ] Recover the correct account on restart and clear it on sign-out.
- [ ] Confirm cancellation, reconnect and history on another device.
- [ ] Confirm no transcript or session crosses accounts.

## iPhone presentation

- [ ] Light and dark screenshots with keyboard visible, safe areas and long messages.
- [ ] Large type, VoiceOver order, accessible labels and touch targets.
- [ ] Record scrolling and navigation with normal and reduced motion.

Record device, OS, source revision, archive digest and server version before checking a journey. [Build and synchronization notes](architecture/FUTURE_IOS_SUPPORT.md) · [Sync history](https://github.com/Maticcm/OpenWebUI-Mobile/actions/workflows/sync-core.yml)

## Comparable iOS coverage

<!-- ios-coverage:start -->
| iPhone measure | Checks | Share |
|---|---:|---:|
| Implementation | 7/632 | 1.11% |
| Runtime verified | 4/632 | 0.63% |
| UI verified | 0/632 | 0.00% |
| UX and motion verified | 0/632 | 0.00% |
| Automated coverage | 1/632 | 0.16% |
| Verified against implemented Android features | 4/171 | 2.34% |
| Matched cross-platform comparisons | 0/171 | 0.00% |
<!-- ios-coverage:end -->

These figures are lower bounds from the [iPhone evidence ledger](IOS_REQUIREMENTS.md). The last two rows compare the same requirement IDs against implemented Android functionality. Missing iOS evidence never inherits Android or shared test credit. See the [audit](IOS_AUDIT.md) for reproduction steps.
