# Open WebUI Client 2.0 interaction audit

## System photo picker review · 15 December 2026

On the disposable API 37.2 Pixel 10, **Choose images** opened the system photo grid. The selection count changed to two. The dark composer displayed both returned filenames and separate removal buttons above the existing text. Removing one kept the other in place and the final removal restored the original draft. Android supplied numeric filenames, which make similar photos hard to distinguish. Add thumbnail previews and check the light composer, older fallback and larger fonts before UI sign-off. The sampled recording did not cover the whole transition. Local captures in owui-early include picker-selected.png, picker-return.png, picker-multi.png and picker-remove.png.

## File browser review · 15 December 2026

On the disposable Pixel 10 API 37.2, the composer menu opened My files. Both appearances showed the filename and size below search, selectable extracted text on the detail sheet, a filename field above the keyboard and a destructive confirmation naming the affected file. During repeated testing the text preview sometimes stayed on the loading label after HTTP 200. Keeping its loading state in the sheet fixed the observed case across four consecutive runs. The assistant action sheet now shows a readable file type and size. PNG previews in chat and the library preserved a 2:1 test image in both themes.

The first [iPhone file review](PLATFORMS.md#iphone-account-files) found that Rename and Delete competed with the preview. The follow-up design moves them behind a native action sheet, keeps a separate destructive confirmation and retains the current search on return. Large text, iPad popover placement, screen reader behavior and physical-device frame pacing remain open.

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


### Voice and chat follow-up through 054469c

Pixel 10 API 37.2 disposable emulator, 1080 × 2424 at 420 dpi, system font scale 1.0, gesture navigation. All captures below are local in `D:/Tools/Android-Codex/evidence/upstream-reference/`. The initial matrix above remains the baseline.

- **I1**. Confirm and observe now check the original chat. A 60-second limit holds the recording for explicit confirmation. VoiceLabTest injected 3,000 frames, changed chats and verified no transcription or send. Android permission rejection, grant, recording and cancellation were inspected separately in `native-permission.png`, `native-denied.png` and `native-dark-record.png`.
- **I2**. Streaming playback now has a stop control and chat changes stop playback. The opt-in device test verified Android MediaPlayer start, pause, resume and stop and reloaded a saved voice conversation. The emulator test used generated audio and a deterministic chat provider with the local Open WebUI transcription service. A physical output device, Bluetooth, acoustic feedback and barge-in remain open.
- **I3**. Active-chat deletion restores the saved new-chat editor. In-process per-chat scroll state now survives page changes and avoids unconditional scrolling on return. Cross-profile draft retention, process recreation and destructive-flow testing remain open.
- **I4**. Menu text and label columns now use start alignment. The recaptured `native-light-conversation.png` and `native-light-settings.png` show the correct pages. Earlier capture labels should be disregarded.
- **I5**. The first debug recording `voice-light.mp4` covered model and attachment menus, call entry, mute, audio settings and call exit. Reset with `dumpsys gfxinfo com.maticcm.openwebuiclient reset` immediately before recording. The matching framestats file reports 61/340 janky frames (17.94%), p50 19 ms, p90 36 ms, p95 48 ms and p99 150 ms. Review showed outgoing text under the incoming orb. Revision 6032914 staggers fades. The composer now animates the weight below the editor. These are diagnostic results under screen capture, not release-device benchmarks.
- **I6**. Transcript saves now wait for pending writes. Live Realtime remains unverified because the local server advertises it as disabled. Provider interruption, multiple outstanding transcriptions, recovery and agent calls are open.
- **I7–I8**. See the [parity inventory](NATIVE_FEATURE_PARITY.md). Settings was inspected in portrait, at larger text and in landscape. The first display-override set was asynchronous. The actual enlarged portrait screenshot is `native-light-landscape.png`, the enlarged landscape is `native-light-tablet.png`, and the wider landscape is `native-light-three.png`. These do not establish three-button or physical tablet support. The AVD was restored to 420 dpi, automatic rotation, 1.0 text and gesture navigation. System-wide slowdown prompted a cold boot with data retained.

### Native overlays at 63b2c7e

The menu implementation now uses Compose Popup with an anchor position provider. Dialog and sheet content use a shared native window with safe-area handling. The Android emulator lab used the same Pixel 10, reset method and capture directory as above. Reference captures include `web-{light,dark}-{models,history-menu,account,attachments}.png`. The app uses larger touch areas than the browser and exposes only implemented actions.

| Interaction | Inspection | Result |
|---|---|---|
| Model and attachment menus | `overlay-pass1.mp4`, `overlay-pass1-frames.png`, `overlay-light.mp4` | Checked leading icon and label columns, selected model check, disabled states in code, Back and outside taps. First popup was hard to distinguish from the dark drawer. Changed the drawer to #090909. |
| History and dialogs | `overlay-actions.mp4`, `native-dark-history-final.png`, `native-light-history-final.png` | Pin, Rename, Archive and Delete share a left text edge. Opened and canceled Rename and Delete. No deletion performed. |
| Account | `native-light-account-final.png`, `native-dark-account-v2.png` | Checked the single-server menu and Settings navigation. Multiple saved profiles and server filtering still need a device test. |
| Read-aloud and response actions | `overlay-response-font.mp4`, `native-light-response-actions.png` | Regenerate and Share aligned. Sharing externally was not tested. |
| Audio and device selection | `voice-final.mp4`, `native-dark-audio-final.png`, `native-dark-output-final.png` | Changed model, entered call, opened output picker, dismissed with Back and swiped Audio down using its handle. Only Speaker was available. Sheet now fills beneath the gesture area. |
| Language, fonts, model defaults | `overlay-sheets.mp4`, `overlay-response-font.mp4`, `native-light-font-search.png`, `native-dark-default-final.png` | Keyboard left font search and matching options accessible. Selected Roboto Flex and restored Inter. Language and voice options require broader device and provider coverage. |
| Call transition | `voice-final-frames.png` sampled at 24 fps | The greeting disappears before the orb becomes prominent. No remaining text overlap in the inspected frames. |

Each row below represents a separate debug capture. Each timed interval covers only the named recording, with a matching `.txt` framestats file. The journeys vary and should not be used to calculate a single improvement percentage.

| Recording | Janky / total | p50 | p90 | p95 | p99 |
|---|---:|---:|---:|---:|---:|
| overlay-pass1 | 40 / 323 | 18 ms | 29 ms | 34 ms | 89 ms |
| overlay-sheets | 38 / 238 | 17 ms | 31 ms | 42 ms | 150 ms |
| voice-final | 69 / 646 | 20 ms | 34 ms | 44 ms | 77 ms |
| overlay-actions | 25 / 223 | 17 ms | 29 ms | 34 ms | 89 ms |
| overlay-light | 52 / 387 | 17 ms | 26 ms | 34 ms | 77 ms |
| overlay-response-font | 41 / 297 | 17 ms | 32 ms | 48 ms | 113 ms |
| overlay-selection | 23 / 169 | 17 ms | 23 ms | 32 ms | 81 ms |
| overlay-search | 42 / 160 | 26 ms | 46 ms | 61 ms | 73 ms |

Exclude the unrelated system activity visible at the end of the last two recordings. Their timings include system transitions. Keyboard and popup movement still require profiling on physical devices. History, model, font and voice tests passed. Navigation under TalkBack, real Bluetooth devices, interrupted provider speech, browser-only tools, Workspace and administration remain open.

### Model filter retest at 87a50dc

The initial keyboard check showed the upward-opening model popup shrinking from the top as results changed. The new implementation records its unfiltered height and constrains it to the available viewport. In `model-filter-final.mp4`, `native-model-before.png` and `native-model-after.png`, the search field stays at the same vertical position as the list narrows to three matches. Tapping outside closed both the popup and keyboard. The same debug emulator with gfxinfo reset before this recording reported 36/123 janky frames, p50 17 ms, p90 48 ms, p95 81 ms and p99 200 ms. The position defect is resolved. Keyboard smoothness is still an open performance gate.

Debug and unsigned release assembled. The JVM reports contained 32 tests and no failures. Android lint reported 0 errors and 23 warnings. All six instrumented tests passed with the lab flag on the preceding overlay build. The final rerun used the normal suite without the opt-in live upload. Inter, dark mode and fixture-model were restored after interaction tests.

### Sidebar, keyboard and branding retest · 12 December

Use the local `upstream-reference` evidence folder. The reference remains Open WebUI v0.14.0. The release comparison used the API 37.2 Pixel emulator at density 420, a locally signed release APK, dark appearance and the same empty-chat keyboard, dismissal, drawer and bicycle search sequence. Each row represents one recording with gfxinfo reset before capture. The after sample used 6bdff28, before the large-list and icon follow-ups. Timing includes screen recording overhead.

| Journey | Janky / frames | p50 | p90 | p95 | p99 | Cold start | PSS / RSS in KB |
|---|---|---|---|---|---|---|---|
| before.mp4 | 26 / 202 | 20 ms | 30 ms | 36 ms | 61 ms | 738 ms | 30950 / 158168 |
| after.mp4 | 20 / 167 | 18 ms | 31 ms | 34 ms | 65 ms | 468 ms | 23423 / 153928 |
| folder-release.mp4 | 11 / 274 | 9 ms | 18 ms | 18 ms | 31 ms | — | — |

The keyboard opening no longer visibly swings up and then down in the sampled frames. A later frame-by-frame trace corrected the initial impression of rebound on dismissal. See the compact sidebar retest below. The p99 regression and different frame counts preclude a general performance claim. Repeat on physical 60, 90 and 120 Hz devices. A warm launch that returned zero was excluded. The cold launch used force-stop and a separate launch command.

The baseline register covers 25 journeys. This pass changed six areas directly (drawer, composer, saved conversations, offline recovery, dictation and history actions). No journey has cleared all four release gates. The 115 upstream workflow rows include 3 marked Verified, 1 Verified locally, 6 with verified and partial scope, 15 partial, 8 partial with missing pieces, 1 implemented, 80 unstarted and 1 blocked with missing pieces. See NATIVE_FEATURE_PARITY.md for scope.

| Follow-up | Severity | Reproduction and outcome | Evidence |
|---|---|---|---|
| S1 · Resolved | P0 | Change editor contents or shared attachments while dictating with auto-send. The result requires review. | VoiceLabTest changingEditorDuringVoiceRequiresReview |
| S2 · Resolved | P1 | Move a lab chat into Voice tests, cold launch and reopen the folder. The chat is filed once. | folder-flow.mp4, native-reloaded.png, folder-release.mp4 |
| S3 · Resolved | P1 | Open a chat, start a new one, disable emulator connectivity and reopen the first. A saved copy appears. Restore connectivity and tap Retry to return online. | native-offline.png, native-retried.png |
| S4 · Open | P1 | Open the composer and dismiss the keyboard. Inspect slow frames and compare composer coordinates across repeated runs. | after.mp4, after.txt |
| S5 · Open | P2 | Leave history open across local midnight and check date boundaries. Recompute on a day or timezone change while visible. | HistoryPanel source review, pending clock test |

These follow-ups contain one resolved P0, two resolved P1s, one open P1 and one open P2. The broader I1–I8 gates remain separately tracked. The offline fallback is memory-only, limited to six conversations, a 750,000 character content budget and 15 minutes from insertion. It does not survive process death. The saved-state test covers search and expansion through Compose restoration, not full process recreation.

The release comparison was followed by light and dark sidebar checks, 2.0 font scale, a wide landscape configuration and a return to the original density. Inspect native-lightfolder.png, native-lightsort.png, native-scaled.png and native-widepanel.png. The supplied SVG artwork was checked in native-launcherdrawer.png and native-icon-{light,dark}.png. Legacy and themed launcher variants still need visual checks.

JVM reports show 44 passes. The Android runner reported OK for 11 cases including one assumption-gated live Whisper test, giving 10 executed passes, zero failures, zero blocked automated tests and one unexecuted upload. This includes a 10,000-chat rapid search, a 1,000-model selection and folder/search restoration. The initial search assertion matched both the query and the result. The revised test uses a numeric substring to distinguish the two.

### Compact sidebar retest · 670179f

On the disposable Pixel the phone panel now occupies 328 dp at standard text scale. New Chat sits in the header. History options beside search contains folder creation, archived chats and two sort orders. The account opens the server sheet directly. Compact conversation spacing selects 40 dp rows at font scales through 1.15, with 48 dp rows otherwise. The smaller touch area is a tradeoff for compact mode. Compare native-release-brand.png, native-slim2.png, native-slim2menu.png, native-slim-light.png and native-slim-large2.png in upstream-reference. The first large-type pass truncated the header. The second pass fits it on two lines.

The UI now reads new local day boundaries on resume, date, time and time zone broadcasts. The instrumented calendar test covered 23 and 25 hour days in Budapest. S5 still needs a live midnight transition. The release and debug builds passed, lint had zero errors and 22 warnings, and 44 JVM tests passed. Twelve Android tests ran successfully and the opt-in upload remained skipped. Tests cover new chat, creation dialog submission, archive access and restoration.

For S4, tracking the top edge of the editor at x=1000 in the 1080px recordings shows the baseline moving from y=1283 to 2103 and back to 966 on dismissal. In both after.mp4 and slim-confirm.mp4 it moved monotonically from 1283 to 966. The latest release recording with search showed 62/131 janky frames, p50 27 ms, p90 53 ms, p95 65 ms, p99 81 ms and 57 slow issue draw commands. This is worse than the earlier sample. The emulator was also being used interactively, so repeat under controlled conditions before attributing the difference to the changes. The first slim-release-flow recording did not follow the expected sequence and is excluded.

### Core chat parity retest · 12 December 2026

All artifacts below live under the external upstream-reference evidence folder. The Android 14 Pixel 7 (1080 × 2400, 420 dpi) was used for the native tests while the primary emulator was in use. The official v0.14.0 frontend ran at 411 × 923 CSS pixels. Its captures are web-{light,dark}-notes.png and web-{light,dark}-history-menu.png. Native controls use the client's monochrome palette, Android insets and system font scaling. They are intentionally larger than desktop menu targets.

**Conversation actions**. The official [chat menu](https://github.com/open-webui/open-webui/blob/v0.14.0/src/lib/components/layout/Sidebar/ChatMenu.svelte), [message editing](https://github.com/open-webui/open-webui/blob/v0.14.0/src/lib/components/chat/Messages.svelte), [fork handler](https://github.com/open-webui/open-webui/blob/v0.14.0/src/lib/components/chat/Chat.svelte) and [router](https://github.com/open-webui/open-webui/blob/v0.14.0/backend/open_webui/routers/chats.py) establish the behavior. Copy requires chat import rights. Revision requires chat edit rights and an explicitly writable stored tree. Native text revision is limited to 12,000 characters, no attached files and a selected model. Editing creates a separate sibling, with no overwrite mode. A revised answer drops old generated reasoning and citations. Old servers lacking matching current_message_id and history.currentId cannot use the new branch selector.

| Check | Reproduction and observation | Files |
|---|---|---|
| Clone and fork | Open a four-turn synthetic conversation. Type an unsent draft. Fork from turn two, reopen the original, clone it and fork the clone at turn three. Server node counts were 2, 4 and 3. Source remained 4. The draft returned only on the source and appeared in no server payload on readback. | fork-native.mp4, clone-native.mp4, fork-user-native.mp4, native-notes-draft.png, native-branch-checks.json |
| Cursor and restoration | Start with two alternate answers, one with a child question and answer. Move right, relaunch, reopen and move left. Confirm the leaf by GET. Server retained five nodes. | branch-route.mp4, native-branch-restart.png, select-api-labs.json |
| Text revisions | Edit the last answer as a copy. Edit its parent prompt and send to the lab fixture. Reopen after process restart and switch both prompt and answer independently. Server now contains eight nodes. | edit-prompt.mp4, native-edit-user-saved.png, native-edit-assistant-saved.png, native-edits-reopen.png, native-original-check.png, native-copy-check.png |
| Rich text and export | Inspect tasks, strike, heading, left and right columns, literal escaped pipe, fenced Python and bold prose. Save through the system picker. The output read back as the literal print statement. No code ran. | native-notes-{dark,light}-final.png, native-code-picker.png, MarkdownUiTest |
| Compatibility | Direct authenticated HTTP on isolated v0.13.5 and v0.14.0. Clone, fork, missing pivot and forward/reverse cursor checks. Restricted role denials and malformed histories used automated fixtures. | copy-api-labs.json, select-api-labs.json, OpenWebUiApiTest |

Created and removed five synthetic Android chats and the backend test fixtures. The compatibility container was stopped after testing. Its initial disposable administrator uses an encrypted local Windows credential outside this repository. No production service was involved.

**Defects and retest**. The first fork action collapsed the popup while it was closing. Action rows now stay mounted while a write is pending. Reopening after a rejected cursor change can fetch fresh state. The original narrow table header ended short of the body and now spans the viewport. The first edit recording showed two layers of text over one another. The final build removes the outgoing layer before the incoming 95 ms fade. In branch-final.mp4 the text no longer overlaps. This is a visual fix only.

| Recording or trace | Janky / frames | p50 | p95 | Scope |
|---|---|---|---|---|
| fork-native.mp4 | 11 / 64 | 25 ms | 36 ms | Release, fork and sidebar |
| clone-native.mp4 | 18 / 162 | 18 ms | 29 ms | Release, clone and theme change |
| branch-route.mp4 | 47 / 221 | 20 ms | 46 ms | Release, cursor and theme change |
| edit-prompt.mp4 | 16 / 20 | 57 ms | 200 ms | Debug, prompt revision and keyboard |
| branch-final.mp4 | 56 / 60 | 57 ms | 150 ms | Release, editor dismissal, sibling changes, drawer |
| branch-plain.txt | 39 / 51 | 38 ms | 61 ms | Release, four answer changes without recording |

These journeys have different workloads. Frame pacing fails the motion gate, including without video capture. The last cold launch took 1127 ms. Conditional server updates are unavailable for the cursor. A concurrent change between reading and writing can still win. The client only sends the chosen leaf or a single new node. Test restricted accounts end to end, repeat on physical hardware and profile render-thread stalls before closing these gaps.

Debug and release assembled. Lint reported 0 errors and 22 warnings. JVM suites passed 60 checks. The Android runner reported OK (18 tests) with 17 executed passes and one opt-in Whisper assumption skipped. A final fade-only change was built and verified interactively on the release APK after the instrumentation run.

## CHAT-12 · Body search and excerpt review

On the disposable Pixel 10 API 37 at 1080 × 2424, search for the word `cairn` in the v0.14.0 signed-in lab. Only the body of Expedition checklist 843 contains that word. Compare the returned row, highlighted excerpt and opened assistant response. The upstream Chats.svelte picker defers remote search for 200 ms and requests excerpts as needed. Native keeps loaded title and folder matches available and labels extra matches “In messages”. Both server versions returned a null excerpt for a title-only hit. Independent temporary-user API probes verified 60 + 1 result paging, anonymous 401 and account isolation.

First pass in search-native.mp4 and search-open.mp4 exposed a false empty state during drawer exit. The two-line clip also cut the second sentence. Retaining results through exit and allowing three lines fixed both in search-refined.mp4. The 15 fps samples from 5 s show the row moving offscreen intact. Search-rotation and portrait PNGs show a retained query across the two-pane change. Search-empty, offline and retry captures show the no-match and disconnected states and successful retry after restoring networking. Back dismisses the keyboard then clears the query. Evidence is under D:/Tools/Android-Codex/evidence/upstream-reference with native-search-*.png, search-*.mp4 and search-api-labs.json. Test coverage includes HistorySearchUiTest, ChatSearchApiTest, ChatSearchPageTest and ConversationMatchesTest. Remaining checks include native multi-page scrolling on a large account, TalkBack and v0.13.5 device interaction.

## CHAT-15 · Read state

The v0.14.0 lab on Pixel 10 API 37 retained a new unread marker on Expedition checklist 843 across a cold launch. Light mode read-actions.mp4 shows the menu, title weight and dot. Dark mode read-confirm.mp4 shows reopening it, navigating back to history and preserving neighboring markers. The independent expedition-read.json projection returned last_read_at 1797099993 after updated_at 1797091931. API tests in evidence/read-20261212/summary.txt exercised the confirmation event, mark-all exclusion of archived chats and denial for another owner on both versions. Mark all was not applied to the existing emulator account. The startup recording also exposed a premature sign-in screen before session restoration. Retest the restoration state in 21e762c.

## WORK-04 · Workspace prompts

Compare upstream Prompts.svelte, PromptEditor.svelte, the prompts router and the native Pixel 10 API 37 interaction under evidence/upstream-reference. The compact history menu entry leaves the sidebar clear. workspace-first.mp4 shows prompt list, query, result and a template with literal braces. Filtering the hike query by Writing showed no matches. Clearing the query retained the tag and returned only the project brief. native-prompts-dark.png, native-prompt-detail.png and native-new-prompt.png capture layout. The first sort sheet indented the direction label and left its action ambiguous. The revised sheet aligns it with the other labels and names the new direction.

The v0.14 owner created Morning notes with Writing and changed its content. A separate login read back both revisions, with distinct version IDs and the same tag. Deletion required confirmation and the second login returned zero matching rows. See create-prompt.mp4, edit-delete-prompt.mp4 and prompt-{created,edited,deleted}.json. MockWebServer checks refusal on changed content and revoked write grants. PromptUiTest checks disabled editing for read-only results. The server has no conditional update in this workflow, so there remains a race between checking and writing. Saved drafts stay in memory and do not survive process loss. Motion coverage remains partial.

## Beta 1 release checks

The recorded onboarding run against Open WebUI 0.14.0 covered address validation, HTTP consent, password errors, appearance, session restoration and recovery from revocation. Landscape, 200% font scale and disabled animation checks supplemented the normal portrait flow. ChatBetaLabTest covered streaming and recovery without replay. On the disposable API 37 emulator the final signed APK cold-started in 617 ms and reopened a saved conversation. This single launch is not a frame pacing benchmark. V1.2 rejected the update because its signer differs.

## Post-beta camera and streaming checks

On the disposable API 37 emulator, the system camera returned a photo that uploaded to the v0.14 lab and appeared in the composer. `D:/Tools/Android-Codex/evidence/camera-test.png` records the resulting state. The cache file was removed after upload. The light composer is readable, but the camera action still needs dark mode, cancellation and process-death review. Four `ChatBetaLabTest` stop tests passed on the same lab, including an actual streamed reply and partial-response reload. See `chat-stop-tests.txt` in the upstream-reference evidence directory. These tests do not establish provider-side cancellation or visual interaction quality.

Prompt export was exercised from the admin detail sheet on the disposable emulator. The Android document picker saved a one-element JSON array with the expected content, recorded as `prompt-export-live.json`. The reviewed light-mode sheet aligns icons and labels on a common baseline (`prompt-export-review.png`). Dark mode, motion and a real restricted account still require verification.

The camera restored its pending result after background process eviction, reopened the original chat and uploaded the photo (camera-restored.png). Two C2 lab tests checked exact-message recovery and protected an unrelated draft after lost user-save acknowledgements. The C2 warning and camera recovery dialogs still need motion, dark-theme and accessibility review.

The admin prompt import flow was tested on v0.14 using Android Documents and a confirmation dialog. The created prompt appeared in the Workspace list (prompt-import-result.png) and the server record was independently checked, then the synthetic record was removed. The import action uses an attachment glyph that could be clearer. Dark mode, interruption and restricted-role checks remain open.

A follow-up camera capture restored synthetic unsent text after background process eviction, with the photo in the same composer (camera-draft-restored.png). A Compose test simulated a session change and confirmed the result waited for the original session. Existing draft attachments, real account switching and cancellation after process death remain open.

Two additional C2 tests recreated the ViewModel after a lost acknowledgement and recovered the encrypted session-bound message record, retaining the exact draft whitespace. Evidence is c2-persistent-tests.txt. A real process kill during the write and the visual recovery flow remain open.

A restricted v0.14 lab account was denied prompt import and export and then removed. A seeded partial-import journal survived app restart and displayed its status. The initial dialog showed redundant Cancel and OK buttons. The notice now uses only OK, verified after a fresh process restart in prompt-recovery-final.png. The import action now has a dedicated arrow icon (prompt-import-icon.png). This does not yet test a dropped import write.

Camera cancellation after background process eviction restored the synthetic text draft and left no camera cache file (camera-canceled-restore.png). This run did not cover existing attachments or physical devices.

The disposable emulator restored an existing image attachment, a new photo and unsent text after process eviction (verify-current/camera-attachment-restored.png). The v0.14 admin clone flow created the expected prompt with its tag, then the synthetic clone was removed (verify-current/prompt-clone.png). The light editor is readable. Live shared grants and multi-version checks remain open. Accented commands now normalize in shared tests and a dark-theme Android editor assertion. A two-stage process-kill test confirmed pending message recovery without replay (verify-current/c2-kill-clean-stage2.txt).

The clone editor was reviewed in both themes. The dark form retains readable labels, input contrast and left-aligned text (verify-current/clone-dark.png). Sharing controls with a live shared prompt and animation remain unverified.

The title suggestion dialog was checked in dark mode on v0.14 using a deterministic provider response (title-suggestion-success.png). Cancel preserved the title and explicit Save changed it. The status bar has dark icons on a dark background, tracked as I9. Light mode, motion and real provider output remain open.

The shared dialog window now selects status icon contrast using the application appearance. API 37 rename screenshots show white icons in dark mode and dark icons in light mode (verify-current/dialog-dark-fixed.png and dialog-light-fixed.png). The rename field remained visible with the keyboard open (dialog-dark-ime.png). A light delete dialog was also checked and canceled. OverlaySystemBarsTest passed on API 37 for theme changes. More overlay types and Android versions remain open under I9.

Message deletion now explains that direct replies are also removed. The confirmation was inspected in light mode on a disposable v0.14 chat (verify-current/message-delete-light.png), canceled, and the synthetic chat removed. A server test verified branch repair. Dark mode, real restricted accounts, concurrent edits and animations remain open.

API 37 fixture captures in `verify-current/handoff-parity-dark.png` and `handoff-parity-light.png` show math, reasoning, links, highlighted code and tables in both themes. The code block no longer displays a spare line for its copied terminal newline. Mermaid captures show legible flow and sequence examples in dark mode, but a light Gantt chart has overlapping dates (`handoff-mermaid-light.png`, I10). These fixed examples do not establish parity for arbitrary diagrams or accessibility and animation behavior.

After the standard voice buffering change, the API 37 dark listening screen was inspected with the lab model and the call was ended normally (`verify-current/voice-buffer-listening.png`). The microphone privacy indicator belongs to Android. Overflow, light theme, motion, and physical audio routing still need visual and interaction verification.

LDAP-only sign-in was inspected and used against the v0.14 directory lab in dark mode (`verify-current/ldap-dark.png`). Fixture screens for both themes and the method switch were inspected (`ldap-ui-dark.png`, `ldap-ui-light.png`); those standalone fixture captures do not verify system-bar insets. Large text, TalkBack, motion and a real light-theme activity remain open.

The voice queue limit now shows a paused-microphone explanation while accepted turns are processed. The standalone Compose fixture was inspected in both themes (`verify-current/voice-buffer-paused-dark.png`, `voice-buffer-paused-light.png`). Its host does not exercise activity system insets; motion, TalkBack and physical-device behavior remain open.
