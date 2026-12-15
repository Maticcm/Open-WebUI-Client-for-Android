# iPhone parity audit · 14 December 2026

Baseline iOS c1c2e85, Android cbd1be6. The earlier device build 48efa12 shares the iOS host implementation. See [platform evidence](PLATFORMS.md) for the disposable server and simulator runs. These are source findings unless a runtime observation is named. Recheck each gate on the replacement build.

Paths below refer to iosApp/composeApp/src/iosMain/kotlin. Android references are ClientViewModel, OpenWebUiApi, ChatScreen and the reading and voice settings screens.

Attachment retest in [c2b9ead](PLATFORMS.md#iphone-attachment-export) covers thumbnails, image detail and share to Files for a seeded assistant message.

| Severity | Reproduce | Expected | Baseline result | Source | Acceptance test |
|---|---|---|---|---|---|
| Critical | Send two turns, restart and open history | Same server graph on all clients | Only an in-memory temporary transcript with positional IDs | DarwinChat.kt, MainViewController.kt | Reopen on iOS, web and Android, change on Android and reload on iOS. Check branch IDs and content |
| Critical | Disconnect during a partial reply, then retry | Keep partial text and avoid duplicate saves | Retry drops two local messages and lacks remote reconciliation | DarwinChat.kt | Interrupt each save and generation independently, recover without duplicates |
| High | Connect to a private IPv4 HTTP server | Warn and require explicit consent | Production rejects HTTP unconditionally | DarwinChat.kt, host/Info.plist | Exercise refusal and acceptance and reject public HTTP and redirects |
| High | Connect to LDAP or browser-only deployment | Show available sign-in options | Password endpoint only | DarwinChat.kt, MainViewController.kt | Complete sign-in, cancellation, expiry and recovery with a configured server |
| High | Sign in without model access | History available, generation disabled | Empty catalog fails sign-in | DarwinChat.kt | Open existing history and refresh after access granted |
| High | Switch servers or relaunch on a resigned build | Isolated restorable sessions | Single Keychain record and [session-scoped draft file](PLATFORMS.md#iphone-draft-storage). Guest offers temporary session | SessionStore.kt | Check Feather entitlements, logout and account isolation without plaintext fallback |
| High | Open history and long-press a chat | Search, manage and navigate chats | No history entry point | MainViewController.kt, DarwinChat.kt | Exercise pinned, archived, folders, paging, rename, delete and search on both server versions |
| High | Type during a response, switch conversations and return | Keep per-chat draft and reading position | Disabled blank input during stream, New chat clears draft | MainViewController.kt | Verify keyboard, draft recovery and long scroll position after navigation |
| High | Open a response with code, formulas, diagrams and sources | Native rich rendering matching Android | Incomplete rendering and source panels | MainViewController.kt | Compare light and dark screenshots for each block, exact copy and malformed input |
| High | Add a file or start a voice conversation | Permission-aware native controls | [My files](PLATFORMS.md#iphone-account-files) manages existing uploads. [Existing documents](PLATFORMS.md#iphone-document-reuse) can be attached, removed and sent. [Local multi-file import](PLATFORMS.md#iphone-files-import) and cancellation passed in vphone. External providers, upload recovery and calls remain open. | MainViewController.kt, PhoneFiles.kt, DarwinChat.kt | Verify upload and recovery, transcription, read-aloud, audio routing and interruption |
| High | Open settings, workspace or admin as eligible user | Role-aware screens | Model list and sign-out only | MainViewController.kt | Verify allowed operations and hidden restricted actions on real accounts |
| Medium | Change theme, fonts, text scale or Reduce Motion | Consistent adaptive typography and motion | System appearance, fixed sizes, no preference screen | MainViewController.kt | Compare against Android on small and large devices, iPad and VoiceOver |
| Medium | Inspect model selection and generation controls | Search, selected state and accessible icons | Flat list and text actions | MainViewController.kt | Verify large catalog, unavailable models, keyboard and safe-area behavior |
| Medium | Run simulator CI | Workflow assertions and recordings | Launch captures alone cannot verify interactions | .github/workflows/iphone.yml | Include sign-in and persistent chat assertions, inspect screen recordings and measure frame times |

Physical iPhone, software keyboard, animation timing, VoiceOver and cross-device reconciliation remain open. No parity credit is assigned by this audit.

## Baseline replay

Windows vphone iOS 27.0.1, run 20261214-085119, production 48efa12. The update retained the bundle ID and launched in front. Reviewed launch.jpg at the sign-in form. The heading and fields fit the safe area, but three gray inputs rely on disappearing hints. The Keychain warning was visible. The guest process reported 75,841,536 resident bytes at the sample and no matching crash reports. This does not verify physical-device persistence. Android API 37 evidence queue-20261214/local-order-queue-local.png and the streaming chat inspection show the compact icon header, bubble, composer and follow-up sheet that the iOS transcript lacks. The screens are different workflows and still need paired captures.

## Chat navigation follow-up

The UIKit history and model sheets now support swipe dismissal. The action popover points to the selected chat in run 20261214-150143 (anchored.jpg). The lighter transcript removes repeated model metadata when all responses match the active model. The composer grows with the draft and the navigation controls use native buttons. See [platform evidence](PLATFORMS.md#native-iphone-controls-on-14-december-2026).

| Severity | Reproduce | Expected | Current evidence | Source | Acceptance test |
|---|---|---|---|---|---|
| High | Start a long reply and scroll up with the software keyboard visible | Read earlier text without losing the draft or focus unexpectedly | Multiline hardware input verified. Keyboard avoidance and jump-to-latest still need device tests | MainViewController.kt | Check small and large devices during streaming and rotation |
| Medium | Select Rename and clear the title | Save stays disabled until the title is valid | Source accepts Save then ignores empty text | PhoneControls.kt | [Test empty, unchanged and valid titles](https://github.com/Maticcm/OpenWebUI-Mobile/issues/28) |
| High | Open history with VoiceOver and dismiss it | Focus returns to the history button | Native accessibility enabled in the host, focus unverified | PhoneControls.kt, MainViewController.kt | [Verify focus order and Dynamic Type](https://github.com/Maticcm/OpenWebUI-Mobile/issues/27) |
