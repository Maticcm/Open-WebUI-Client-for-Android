# Platform verification

Android uses the [core milestone and full ledger](../ROADMAP.md). iPhone uses the same feature definitions, with a smaller first-device milestone below. No Android result transfers automatically to iOS. A dash means no measurements yet.

| Platform | Implementation | Runtime verification | UI and UX | Motion |
|---|---|---|---|---|
| Android | [Tracked core](../ROADMAP.md#core-beta-priorities) | [Acceptance evidence](NATIVE_REQUIREMENTS.md) | Emulator evidence only for tested flows | Device frame pacing still open |
| iOS | Password sign-in, model list, temporary chat and Keychain in source | Simulator launch passed, 0/6 physical-device journeys | Simulator onboarding reviewed, 0/2 physical layout checks | 0/1 motion checks |

## Evidence from 13 December 2026

- [Core sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49128590537) brought the shared sign-in request and model decoder from main to ios. The resulting shared files matched main.
- [Apple simulator](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49130006987) at ios revision 96657ea built the ARM64 framework, ran simulator tests, built the SwiftUI host and launched the app. Both onboarding screenshots showed the server, email, password and sign-in controls inside the safe area. No server interaction was exercised by this run.
- Windows xcross produced an unsigned ARM64 application archive. Its SHA-256 was `fb77c7a269c373c7c2d880bf8b2e19ea2ca021e303e47d48ebd5ac0aae3df3bc`. [Windows lab instructions](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/iosApp/tools/WINDOWS.md) cover the separate HTTP test build. Neither signing nor installation on a physical iPhone has been verified.
- Android's Pixel 10 API 37 emulator passed eight history and palette checks, including selecting colors and resetting appearance at 200% font scale.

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
