# Platform verification

Android uses the [core milestone and full ledger](../ROADMAP.md). iPhone uses the same feature definitions, with a smaller first-device milestone below. No Android result transfers automatically to iOS. A dash means no measurements yet.

| Platform | Implementation | Runtime verification | UI and UX | Motion |
|---|---|---|---|---|
| Android | [Tracked core](../ROADMAP.md#core-beta-priorities) | [Acceptance evidence](NATIVE_REQUIREMENTS.md) | Emulator evidence only for tested flows | Device frame pacing still open |
| iOS | Experimental host on ios | 0/6 first-device journeys | 0/2 layout checks | 0/1 motion checks |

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
