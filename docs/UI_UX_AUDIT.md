# Open WebUI Client 2.0 interaction audit

**Independent baseline review · 12 December 2026 · Android · local `v2.0`**

**Release decision — fail.** A user can reach password sign-in, choose a model, send a document, read a real Ollama response and open voice controls. The baseline needs stronger isolation between chats during recording and deletion. Several required upstream workflows still have no native entry point. Keep development and device testing open. Reassess after the fixes and recordings below.

## What was reviewed

The starting point is commit `8c0c124` plus the first local voice implementation. The review describes the captured build before the menu, motion and voice corrections. Record later builds separately to preserve the distinction between an observed defect, a proposed fix and a verified fix.

The local evidence root is `D:/Tools/Android-Codex/evidence/`. The captures stay outside version control because they contain local account and conversation details.

| ID | Source | Scope and limitation |
|---|---|---|
| W | `upstream-reference/web-{light,dark}-{empty,models,attachments,history,conversation}.png` and matching computed-style JSON | [Open WebUI v0.14.0](https://github.com/open-webui/open-webui/tree/v0.14.0), mobile web at 411 × 923 CSS pixels and 2.625 device pixel ratio. No Android system bars. |
| N | `upstream-reference/native-dark-*.png`, `native-permission.png`, `native-denied.png` | Disposable Pixel 10 API 37.2, 1080 × 2424 px at 420 dpi, portrait, English labels. Baseline font scaling was not independently established. The first light files named conversation and settings actually showed Settings and Typography. Exclude these from matched chat comparisons. |
| P | `native-parity/03-*` through `10-*` | Earlier upload failure, keyboard, Ollama inference and document retrieval captures. They demonstrate earlier behavior, with an older composer design. |
| L | `native-v2/11-*` through `35-*` | Earlier font pickers, previews, scale 1.3 and 2.0, license notices, profile and API 24 sign-in. Repeat on the current design. |
| S | `ClientModels.kt`, `ClientViewModel.kt`, `OpenWebUiApp.kt`, `ChatScreen.kt`, `WorkspaceScreens.kt`, `VoiceUi.kt`, `VoiceController.kt`, `AndroidAudio.kt`, `RealtimeBridge.kt` | Source review. Route and state coverage can be checked here. Actual focus behavior, audio quality and frame delivery require separate tests. See [workflow inventory](NATIVE_FEATURE_PARITY.md) and [voice interaction plan](design/VOICE.md). |

## Screen and journey register

Each screen has four independent gates. **Seen** means direct evidence for the narrow state named in the row. **Partial** means only part of the task or a prior build was covered. **Open** means further verification is needed. **Issue** means the baseline has a specific defect or risk. **Absent** means the native workflow is missing. A static image cannot close a motion gate.

| Screen or journey | Function | UI | UX | Motion | Evidence, improvement and acceptance check |
|---|---|---|---|---|---|
| First server and HTTP consent | Partial | Open | Partial | Open | S, L34. Keep address first and show the unencrypted connection warning before credentials. Retry an unreachable host without retyping the URL. |
| Sign-in and expired session | Partial | Partial | Partial | Open | L35, S. Test keyboard Next and Done, rejected credentials, expired token and return to server selection. Enrollment, OIDC and second-factor completion remain outside the password flow. |
| Server switch, removal and sign-out | Partial | Partial | Issue | Open | L34, S. Server changes clear in-memory drafts. Show the selected endpoint on return, distinguish forgetting a profile from deleting server data and test two accounts in isolation. I3, I7. |
| Empty chat and suggestions | Seen | Seen | Partial | Open | W/N empty, N first. The revised greeting and editor sit closer to the reference center. The native list is recent chats, while upstream shows activity. Check a fresh account with no history, long name and no permitted model. |
| Composer and keyboard | Partial | Seen | Issue | Issue | N empty, P05. Voice replaces the empty send action. A draft or the first nonzero IME inset changes the layout weights in one step. Record focus, IME hide and rapid editing with a five-line draft. I5. |
| Attachment menu, processing and removal | Partial | Issue | Partial | Open | W/N attachments, P03, P08–10. The dark menu visually merges into content. Retain the upload disclosure and test cancellation, partial failure, removal, large files and an image-capable model. I4. |
| Model picker and default model | Partial | Issue | Partial | Open | W/N models. Search, model labels and Set as default start in different columns. Align them, reserve trailing check space and test a long name, no matches and keyboard dismissal. I4. |
| Saved conversation and generation | Seen | Seen | Partial | Open | W/N conversation, P07–10. Assistant identity and citations survived reopening. Check streaming while scrolled up, stop, regeneration, failure and return to the same reading position. I3, I5. |
| Markdown, code, tables, reasoning and sources | Partial | Partial | Partial | Open | L23, N conversation. Recheck wide code and tables, copy, expanded sources and reasoning. Expansion must hold the reader’s place and keep links reachable at large text. |
| Drawer, history and search | Partial | Seen | Partial | Open | W/N history, L22, S. The active row and archive entry are visible. Filtering covers loaded titles. Verify search clear, zero matches, keyboard, swipe dismissal and search restoration. Content search and folders remain missing. |
| Pin, archive, restore, rename and delete | Partial | Open | Issue | Open | S, HistoryUiTest. Test dismissal, rename validation and repeated taps on an authenticated disposable chat. Deletion must restore the correct editor. I3. |
| Settings, appearance and theme switch | Partial | Issue | Partial | Open | N settings. Section labels, selectors and summary rows use inconsistent insets. Keep theme changes immediate, retain scroll position and check system bars during switching. I4, I5. |
| Typography, preview and licenses | Partial | Partial | Partial | Open | L11–16, L26–31. Recheck every typeface, independent conversation font, reset, two-times font scale and persistence. Back from a license should return to the same list position. |
| Microphone permission and denial | Seen | Seen | Partial | Open | N permission and denied. The notice explains the denial. Exercise repeated denial and return from Android settings without losing the draft or silently beginning capture. |
| Dictation, cancellation and editing | Partial | Seen | Issue | Open | N record, S. Recording replaces the toolbar at the same height. Validate cancel and confirm with an existing draft, a chat switch, backgrounding and the duration limit. I1. |
| Read aloud, automatic playback and stop | Partial | Seen | Issue | Open | N playback and played both show active controls. Verify actual output, pause, continuation from the paused position and stop while still streaming and after navigation. I2. |
| Standard call, mute and end | Partial | Seen | Issue | Open | N call, muted, S. The bottom controls stay in place and the label changes. Verify audible turn-taking, speech interruption, no upload during mute and clean termination under focus loss. I2, I6. |
| Audio settings, language, voice and routing | Partial | Issue | Partial | Open | N audio and output. The emulator shows only Speaker. Keep row labels consistent, expose the active route, test headset attach and removal and confirm new silence settings affect the next turn. I4, I6. |
| Realtime call, transcript and recovery | Open | Open | Issue | Open | S. The lab has Realtime disabled. Verify on a compatible enabled endpoint with two rapid turns, interruption, disconnect, manual retry and cross-device reload. I6. |
| Menus, dialogs and bottom sheets | Partial | Issue | Partial | Open | N models, attachments, audio and output. Align every action at the leading text edge. Back should dismiss only the topmost surface. Test swipe cancellation and opening again immediately. I4, I5. |
| Loading, offline, failure and recovery | Partial | Partial | Partial | Open | P03, N denied, S. Verify slow upload, invalid session, server unavailable, and connectivity loss during generation. The notice must identify the failed action while leaving a safe retry and the draft intact. |
| Workspace, knowledge, prompts and tools | Absent | Absent | Absent | Absent | W history and attachments, S. Build permission-aware list, detail, search, edit and recovery flows. Verify restricted accounts cannot see unavailable commands. I7. |
| Account management and administration | Absent | Absent | Absent | Absent | S. Local session controls cover only a subset. Add profile and role-gated administrative journeys with server-confirmed changes, validation and cancellation. I7. |
| Media previews, downloads and sharing | Absent | Absent | Absent | Absent | S. File labels do not provide a media viewer. Verify authenticated preview, safe export, progress, denial and retry before exposing actions. I7. |
| Camera and screen sharing in calls | Absent | Absent | Absent | Absent | S. Require compatible backend support, explicit Android consent, visible sharing state and immediate stop on user request or call termination. I7. |

## Findings and retest criteria

The following are baseline findings. Evidence from code identifies possible failures without claiming they were reproduced on a device.

| ID | Severity and evidence | Owner and affected task | Impact and correction | Retest |
|---|---|---|---|---|
| I1 | P0 risk | Voice · `VoiceController.begin/process/transcribe` | A person dictating in one chat could switch chats before confirmation. The baseline binds the target only on confirmation and auto-confirms after 3,000 frames. Capture the original chat identity at start, cancel on context change and require confirmation at timeout. | Dictate in A, open B, wait through the duration limit and check both drafts and server requests with auto-send on and off. |
| I2 | P1 derived | Playback · `AssistantReply`, `VoiceController.observe` | A listener can lose access to stop while streaming or after changing chats. Provide an accessible stop wherever playback remains active, stop on leaving the source and distinguish preparing from audible speech. | Start a long reply, pause after sentence one, resume, navigate away and verify audio focus is released. |
| I3 | P1 derived | Chat state · `ClientViewModel.delete/editorFor/activate` | The active chat can be deleted while its draft and files remain in the editor. Navigation also drops server-specific drafts. Restore the correct new-chat draft and isolate state by profile, account and conversation. | Start distinct drafts in New Chat and A, attach a file to A, delete A, and verify only the original New Chat draft is visible. Repeat across profiles and after rotation. |
| I4 | P2 observed | Design system · N models, attachments, audio and settings | Unequal text starts, inconsistent row typography and nearly invisible popup edges make scanning difficult. Use one leading text column, independent icons, trailing checks and a neutral contrasting popup surface. | Compare text bounds in long and short menu rows, both themes, large text and RTL. Include the currently selected item and destructive actions. |
| I5 | P1 untested | Navigation and performance · `OpenWebUiApp`, `ChatScreen` | Static frames cannot establish continuous keyboard, back, sheet or drawer motion. Abrupt weight changes risk moving the focused control. Coordinate layout with insets and restore each screen’s position. | Record and inspect interrupted forward and back gestures, IME, menu, attachment and sheet motion. Measure frame timings and repeat with animations disabled. |
| I6 | P1 risk | Voice services · `VoiceController.handle`, `ClientViewModel.saveVoiceTurn` | Realtime uses one pending question and the shared operation guard can decline work while a previous save runs. Rapid turns risk losing transcripts. Preserve turn identity, serialize saves and show retry when persistence fails. | Delay the first save, speak twice, disconnect during the second response and compare the transcript with reloaded history. Check routing on a real headset separately. |
| I7 | P1 derived | Product coverage · `Destination` and workflow inventory | Users relying on required upstream workflows cannot complete them through the current routes. Implement the absent journeys with capabilities, permission gates and recovery before claiming parity. | Walk each applicable workflow as an admin and a restricted user. Record real server effects and denial states for each. |
| I8 | P1 untested | Accessibility · all screens | Large text, TalkBack order, reduced motion and keyboard reachability are not established across the redesigned app. Ensure every action remains reachable and independent of color. | Inspect semantics, 48 dp targets, contrast and focus order on phone, landscape and tablet at default and 2.0 scaling. Include gesture and three-button navigation. |

### Baseline review score

The score represents an independent design assessment. It is separate from measured device performance. I1 blocks release pending resolution and verification.

| Dimension | Score | Deductions |
|---|---:|---|
| Product and task fit | 12 / 20 | I6, I7 |
| Information architecture and UX | 13 / 20 | I2, I3, I7 |
| Visual consistency | 15 / 20 | I4, I5 |
| Native behavior | 11 / 15 | I5, I8 |
| State coverage | 5 / 10 | I2, I3, I6 |
| Accessibility and privacy | 5 / 10 | I1, I8 |
| Independent identity | 5 / 5 | Client name and independent attribution appear in the drawer and Settings. |
| **Total** | **66 / 100** | **Hold release.** |

## Verification log

Append each follow-up below with the tested revision, AVD and display settings, theme, exact journey, relevant finding IDs, evidence filenames, results and remaining gaps. For frame data include the build type, measured interval, reset method, frame count and timing distribution. Keep emulator and physical-device results separate.
