# Native client goal

Deliver all applicable upstream workflows in a production-quality native Compose Multiplatform client. Keep Android data and identity intact. Develop on main after the Beta 1 migration. Preserve V1 on legacy at d0e53659fd7dea4c246d61f8c13634ca6144aa07. V2 uses a new signing key and requires a fresh installation. The objective remains active until the independent final audit proves every gate.

## Paired development phases

The [phase plan](DEVELOPMENT_PHASES.md) assigns all 632 existing requirements. Phase 1 covers connection and account access. Android c0bb3d8 passed shared JVM and Android unit tests, debug and instrumentation builds, three LDAP UI checks and the native loopback device test. Pixel10_API37_2 restored the existing draft and showed server information and release notes on v0.14. [Live grant and model access changes](PLATFORMS.md#live-permission-changes) passed on both platforms with the isolated v0.14 server. Shared and Android tests passed (301) at bedc7a7. Signed session renewal, MFA and account management still need paired testing.

[iPhone chat actions and upload recovery](PLATFORMS.md#iphone-chat-actions-and-upload-recovery) preserve the earlier evidence. The system Read Aloud work remains in the iOS checkout for the voice phase.

## Android Beta 2

Published [v2.0.0-beta.2](https://github.com/Maticcm/OpenWebUI-Mobile/releases/tag/v2.0.0-beta.2) from f6c3884 on 15 December 2026. Standard APK, version code 3, V2 signing certificate, SHA-256 `51d27c4df747953f67a041393d054c9434c61080894d5a8e280e5c92f4dd6437`. Both files downloaded anonymously matched the local artifacts. Release build and all 283 tests passed from a clean Git archive. Debug lint reported 28 warnings, one hint and no errors.

On a disposable API 34 phone, install the published Beta 1, select dark mode, sign in and send a message. Upgrade in place. The install timestamp, theme, session and history survived. Open the saved chat, send a second message and attach a text document to the third. The Open WebUI 0.14.0 graph contained all three turns with fixture-model replies. Independent download matched the original document. Checked Read Aloud controls and standard call permission, listening, mute, unmute and hang-up with host microphone off. No client crashes. Local captures under beta2-android include before, upgrade, document-reply, voice and muted. Physical audio, transcription and Bluetooth remain open.

## iPhone file export · 15 December 2026

[Preview and export](PLATFORMS.md#iphone-attachment-export) landed in c2b9ead. The native share sheet saved an exact copy to Files. Next verify live provider output and recovery after transfer failures.

## iPhone photo selection · 15 December 2026

[Photos](PLATFORMS.md#iphone-photos) landed in 9da4605. Selected PNG bytes, saved file identity and image transport to the lab provider passed in vphone. No physical device or inference accuracy claim. The latest unsigned test-only build and evidence are recorded above the Files results in PLATFORMS.md. Next add thumbnail previews and camera capture, then verify permission denial and upload recovery.

## iPhone Files import handoff · 15 December 2026

[Device imports](PLATFORMS.md#iphone-files-import) landed in df93a8f with the 60504e5 core. Vphone confirmed two local files reached one saved prompt, and cancellation at 74 percent left no partial file. All 38 tooling tests passed. Next address the photo library, external file providers, retry and signed-device recovery. Keep provider-assisted understanding and performance checks separate.

## iPhone attachment handoff · 15 December 2026

[Server file reuse](PLATFORMS.md#iphone-document-reuse) landed in cc1c59f after a successful 60504e5 sync. Verified two turns, saved references, removal, draft isolation on switching and deleted-file handling against Open WebUI 0.14.0. Next complete device imports, multiple files and cancellation. Keep signed-device restoration separate from the disposable HTTP tests.

## Composer attachment handoff · 15 December 2026

Shared revision 60504e5 centralizes effective chat permissions and completion payloads. Newly submitted user documents also populate the web retrieval list. Assistant outputs stay out of subsequent document inputs. All 153 shared and 130 Android unit tests passed. ServerFilesLabTest passed both tests on API 37.2, including a separate client read of the message and chat file IDs.

Android 32bf096 adds the system photo picker. Debug and instrumentation APKs built. All four CameraRecoveryUiTest cases passed on API 24 and API 37.2, including the image-only request contract. The legacy system document chooser opened separately. A single selection and a pair of synthetic PNGs reached Open WebUI 0.14.0 with identical SHA-256 hashes on download. Removing the attachments preserved the pre-existing draft and server copies. Only the test files were cleaned up. See the [visual findings](UI_UX_AUDIT.md#system-photo-picker-review--15-december-2026). Next check legacy picker returns, thumbnails and actual vision inference. Release blockers remain open.

## File library handoff · 15 December 2026

Android commits b9b968b, 5ccdd81 and d1174c7 added account files, transfers and sampled image previews. Android CI passed and the sync workflow delivered d1174c7 to ios as 04e2841. The iPhone work in 65a3fc8, a14b888 and 7c528f4 adds the account browser, text preview and native actions. [Three vphone runs](PLATFORMS.md#iphone-account-files) exercised the live Open WebUI 0.14.0 server. The final unsigned local-test IPA ran with the latest synchronized core. All 36 iOS tooling tests passed. No public release was produced.

Next, bring attachment submission to the iPhone composer with the shared permission and model checks. Test transfer of a provider-generated file on Android. Continue tracking the [release blockers](DEFECT_BACKLOG.md) separately, including draft isolation, voice interruptions and frame pacing.

## Image previews · 15 December 2026

Run `ServerFilesLabTest#previewServerImage` with the same lab arguments as the file transfer suite. The test uploads a 2048 × 1024 PNG of the bundled app mark to Open WebUI 0.14.0. It opens a synthetic assistant image reference and the account search result, checks the preview semantics and verifies temporary file removal. Inspected both paths on the disposable Pixel 10 API 37.2 in light and dark. Server-local media references retain their type and ID. The client never follows a model-provided image URL to fetch the preview. Preview downloads are capped at 16 MiB and decoded off the main thread with sampling. External URLs, older Android decoders, video playback and actual provider generation remain unverified. Debug and instrumentation builds, 150 shared tests and 130 Android unit tests passed.

## Android file transfers · 15 December 2026

The composer library and saved assistant replies with Open WebUI file IDs now offer Save to device and Share file. The reply sheet fetches the current filename and size using the signed-in account. Transfers use the server content route with attachment=true, check the byte count if known and stage the result in private cache. The Android chooser receives a read grant for one URI. On activity creation the app removes shared copies older than 24 hours.

On the disposable Pixel 10 API 37.2 with Open WebUI 0.14.0, run `ServerFilesLabTest#listPreviewRenameReuseDelete` with `chatBetaLab=true` and `inspectFiles=true`. The dark run checked picker cancellation, saved MediaStore bytes, chooser intent, read-only grant and shared bytes for both entry points. The test stores a synthetic assistant attachment in a real server chat and opens it after rename. Repeat with `fileTheme=light` and `systemTransfers=true` to open and dismiss DocumentsUI and the Android chooser for both paths. No recipient was selected. Inspected both themes. Four consecutive runs passed after moving preview loading into the sheet. The final pair also showed the revised type and size. Debug and test APKs built. All 148 shared and 130 Android unit tests passed.

MEDIA-04.03 and .05 still need a live provider-generated attachment. External URLs, sandbox links, image/video-specific results and receiving applications are outside this evidence. No iOS transfer UI verification.

## My files · 15 December 2026

On the disposable Pixel 10 API 37.2, sign into the Open WebUI 0.14.0 fixture at port 18080 with an upload-capable model. Run `ServerFilesLabTest#listPreviewRenameReuseDelete` with `chatBetaLab=true` and `inspectFiles=true`. Use `fileTheme=light` to override the lab's dark appearance. Both runs passed. The test uploads a uniquely named text file and searches only the current account. It checks extracted text against the source after trimming and checks the exact server string in Compose, renames the file, attaches its original ID, removes it from the composer, cancels deletion, then confirms deletion and checks the server again. The test restores the original profile. Reviewed search, preview and destructive confirmation in both themes and the light keyboard during rename. Verified the launcher build's attachment menu and populated sheet separately through emulator MCP.

Debug and test APKs built. All 147 shared and 130 Android unit tests passed. The common repository and preview splitting tests cover page parameters, same-name files, unavailable attachments, invalid names and Unicode boundaries. Large live catalogs, other server versions, binary previews, download, share, motion and iOS UI still need verification.

## Retry individual documents · 15 December 2026

The Android composer now checks the selected receipt even if another document is waiting ahead of it. Removing an accepted file detaches it from the draft. The server may continue processing it. Shared tests distinguish same-name files by ID and check permission, busy and uncertain-save guards.

On the disposable Pixel 10 API 37.2, run `DocumentRetryLabTest` with `chatBetaLab=true` against the signed-in Open WebUI 0.14.0 lab. Optional `inspectRetry=true` pauses for visual inspection. After two real uploads the fixture injected a disconnect at each receipt. Retry on b.txt checked b first. The app resumed a.txt and the fixture held its result until removal. The encrypted draft retained the text and ready b.txt alone. Send became enabled. The reviewed dark screenshot showed separate retry and remove controls and the failure identified b.txt. Server logs showed two POSTs, two status GETs and two cleanup DELETEs, all HTTP 200. No repeated upload. All 12 NativeChatUiTest cases, 144 shared and 130 Android unit tests passed. Saved-chat recovery and process loss before the receipt write remain open.

## Document receipt recovery · 15 December 2026

The Android client stores a processing file ID in the encrypted editor for its signed-in session. Send, background queueing and voice submission require ready attachments. Opening the editor resumes a status GET. A transient failure leaves the file available for rechecking or removal. Completed files retain their original ID. The client does not persist raw upload bytes in this recovery record.

On the disposable Pixel 10 API 37.2 with a synthetic login on Open WebUI 0.14.0, run `ChatProcessKillLabTest#documentReceiptAcrossProcesses` with `chatBetaLab=true` and `receiptStage=upload`. The test pauses the client after the real upload receipt. Wait for the private marker `files/document-receipt.json` to contain a receipt, force-stop the app and run the same test with `receiptStage=restore` before using the profile again. The restore stage verifies a fresh PID, one ready attachment with the same ID, the matching text and the updated encrypted draft. It removes the synthetic profile and uploaded file.

Three trials passed. The final test also read the receipt from encrypted storage before the processing callback returned. Server logs showed one upload POST, one status GET and one cleanup DELETE per trial, all successful. The restored screen showed one receipt.txt chip and the original draft with Send enabled. The original signed-in profile retained its separate draft. Debug and instrumentation APKs built. All 143 shared JVM and 130 Android unit tests passed. CHAT-02.07 remains partial for process loss before receipt storage. The new status retry control, pending-file cancellation, saved chat and multi-file failure paths still need separate device evidence.

## Document processing · 15 December 2026

The Android upload gateway now delegates status polling to the shared core. The 0.14.0 files router returns status from the upload data and from the authenticated file processing endpoint. The old loop discarded its final GET result. Four virtual-time tests in `AttachmentProcessingTest` cover receipt completion, last-poll completion, failure versus timeout and cancellation. The existing multipart network test also passed. All 142 shared JVM and 130 Android debug unit tests passed, with debug and instrumentation builds successful. The 60th-poll boundary was exercised with deterministic responses only. Recovery across an interrupted upload remains open.

## Edits during session restoration · 15 December 2026

The Android composer accepts input while the sidebar and permissions load. Checkpoint the merged editor once recovery is ready, including an alternate draft when new text would otherwise displace it. The checkpoint skips unreadable snapshots and temporary sessions. Debug and instrumentation APKs built and debug unit tests passed. On the disposable Pixel 10 API 37.2 against Open WebUI 0.14.0, `ChatBetaLabTest.earlyTypingSurvivesRestoreWithoutAnotherEdit` paused permissions, typed in the new chat, resumed and verified both encrypted editors using a new controller. After removing the test profile the original draft and model were visible again.

CHAT-02.07 stays partial. This run recreated a controller, not an OS process. Next test killing the process after the server returns a file ID but before processing completes.

## Standard voice calls

CallUiLabTest exercises the Compose editor, read-aloud controls, call and transcript on API 37.2 with generated 16 kHz PCM and the signed-in 0.14.0 lab. The Android speech engine played a saved response, paused, resumed and stopped. Whisper transcribed a recording into an existing draft. Editing the noun phrase retained the draft. A standard call detected two separate turns and played both replies. The transcript contained both questions and a fresh server read confirmed six distinct IDs including the original two messages. The test delayed a further Whisper result across a chat switch with auto-send enabled, counted zero send attempts and compared both histories.

The first call test missed a short reply. VoiceLabTest.completedBetweenFramesIsReadOnceAfterTheSpokenTurn covers the case where streaming begins and ends between observations. Playback matches the preceding user turn and prior leaf, reads the final answer once and stays stopped after further observations. The voice controller suite also covers queued turns, interruption and draft changes. Two older opt-in server tests were omitted from the default controller run.

Use callUi=true and callTheme=light or dark with the generated test16.wav fixture on the disposable lab. Evidence includes call-ui.log, call-ui-light.log, voice-controller.log, call-1214.mp4 and voice-*.png under live-socket-1214. The test host mirrors the real activity's edge-to-edge and resize behavior. The permission was already granted. Microphone hardware, acoustic quality, Bluetooth, server synthesis and Realtime require separate verification.

## Lost submission receipts

BackgroundTurnLabTest.lostReceiptRestoresTheRunBeforeUnlockingSend deliberately discarded a live 0.14 receipt. In the API 37.2 lab, the app kept its encrypted pending record, rejected both send actions and recovered the original chat and run IDs through server reads. It observed one completed assistant response, one user message and one write. Both ChatBetaLabTest lost-user-save cases also passed with isolated sessions, including an offline lookup and an external edit to the committed node. The first isolation attempt used the wrong ciphertext fingerprint and timed out. Reloading the isolated session fixed the harness. Evidence is in lost-receipt.log.

OpenWebUiApiTest.recoveryNeedsOnlyOnePageEvenWhenTheServerIgnoresLimit bounds the discovery request to one page and at most 40 unique candidate IDs including pinned and folder chats. Individual message reads still cost up to 40 requests. The ordinary history loader retains its full paging behavior. A missing result remains inconclusive.

## Server background turns

On API 37.2 and Open WebUI 0.14.0, BackgroundTurnLabTest started a fixture-model response through the composer menu. The test switched to a new chat, verified that a run was still active and exited. After a force-stop and a 13-second wait, another process loaded the complete 20-section answer. Both message IDs matched the original receipt-stage conversation. A follow-up in that chat ran concurrently with a new chat. Both showed activity in the drawer. Reopening the unselected row while generating retained a newly typed draft until completion. Fresh reads confirmed both paths with no extra messages. The first parallel test mistakenly tapped the selected row when titles matched. Selecting by accessibility state fixed the test.

Run the class twice with backgroundStage set to start then restore, with parallelRuns=true on restore. Use the signed-in disposable emulator and local 18080 fixture only. Local evidence includes bg-start.log, bg-restore.log, bg-1214.mp4 and background-*.png. The recording covers initial submission and switching. The concurrent case has a separate screenshot. Legacy servers, outages during submission, voice, file prompts, custom tools, direct stream replay and physical-device battery behavior remain outside this result.

## Android theme persistence

On API 37, ThemePaletteUiTest covered 28 light and dark chat captures, doubled text size, malformed HEX input and contrast. White on a raised light surface initially measured 4.37 to 1. Custom accents now meet 4.5 to 1 across the three tested surfaces. ThemeRestartLabTest ran with paletteStage write and restore in separate processes. It checked the saved selection for each palette, retained the chat and draft, restored dark #6945BB with tint off and reset appearance without changing other reading preferences. The lab restored the original settings. Startup frame skips in instrumentation remain outside this functional result.

## Current ledger

<!-- metrics:start -->
| Measure | Checks | Share |
|---|---:|---:|
| Functional implementation | 215/632 | 34.02% |
| Verified feature parity | 122/632 | 19.30% |
| UI completion | 108/632 | 17.09% |
| UX and animation verification | 7/632 | 1.11% |
| Automated test coverage | 149/632 | 23.58% |
| Multiplatform portability | 100/632 | 15.82% |

122 VERIFIED · 93 IMPLEMENTED · 26 PARTIAL · 389 MISSING · 2 BLOCKED · 0 NOT APPLICABLE
<!-- metrics:end -->

Run `python docs/check_parity.py --write` after reviewing evidence. The denominator includes blocked checks. Test mappings measure requirements with assertions. Shared logic credit does not imply iOS compilation. See [contracts](NATIVE_FEATURE_PARITY.md), [individual requirements](NATIVE_REQUIREMENTS.md), [defects](DEFECT_BACKLOG.md), [UI evidence](UI_UX_AUDIT.md), [performance](PERFORMANCE_AUDIT.md) and [platform investigation](architecture/FUTURE_IOS_SUPPORT.md).

## Android snapshot links

ChatBetaLabTest.manageSnapshotFromChatMenu runs with shareLab=true on the disposable API 37 emulator against Open WebUI 0.14.0. Use historyTheme=light for the light pass. It creates a synthetic chat, publishes a restricted snapshot, checks the clipboard, opens the snapshot in the native reader, cancels and then confirms member access, restores restricted access, updates and revokes the link. It checks the original conversation before cleanup. Local evidence is in live-socket-1214/share-ui.log, share-light.log and share-*.png.

The app marks copied URLs sensitive. The emulator replaced that metadata during host clipboard mirroring, so clipboard preview protection still needs a physical-device check. The test verifies both the outgoing flag and the exact returned URL.

ChatSharingTest covers server URL prefixes, owner checks, malformed IDs, explicit anonymous access and changed group grants. The sharing API has no conditional update. The client checks current grants before writing and reads them again afterwards. Named users, group editing, invitation links and incoming URL handling remain open.

## Android stream controls

On API 37, ChatBetaLabTest.stopOllamaFromComposer stopped an actual Qwen3 8B reply on Open WebUI 0.14.0 during reasoning. A fresh server read matched the message ID, content and reasoning. Ollama recorded cancellation. Run with chatBetaLab=true and ollamaLab=true on the disposable fixture. The empty composer returned to Voice and typing a follow-up enabled Send.

reloadTruncatedReplyFromComposer verified early EOF with the fixture provider. The local reply survived until explicit reload and the original question appeared once. NativeChatUiTest.incompleteReplyOffersReadOnlyRecovery covers cancelling the confirmation. Local evidence includes composer-final.log, truncated-reply.png, truncated-reload.png, ollama-stream.png and ollama-stopped.png under live-socket-1214.

The compatibility lab used browser_session_lab.py --stop-task on port 18081 with a temporary non-admin account. The first attempt missed the running task on open. Subsequent runs passed the Stop dialog, empty task list, original answer ID and draft checks. See task13-final.log and legacy-stop-live-confirm.png. Concurrent tasks remain unverified.

## Android chat options

On 2026-12-14 the disposable Pixel API 37 ran against Open WebUI 0.14.0 with the fixture provider. TemporaryChatLabTest sent two turns, stopped another, checked history and recovery storage and restored the existing unsent draft. ChatOptionsLabTest created, read, edited and deleted a synthetic memory. For retrieval, upload a text file containing the marker `marmalade-orbit-624` to an isolated collection and pass `-e chatBetaLab true -e collectionId <id>` to the test. The prompt omits the marker. The fixture returns it only when the document reaches the provider.

ChatExtensionsUiTest covers search consent and combined tool and collection choices. GenerationParametersUiTest covers valid, invalid and cleared overrides. ConversationExportUiTest uses a controlled Android document picker and a real file write. MemorySettingsUiTest uses a controlled repository. Local evidence is under `live-socket-1214`. No live web search provider, provider-specific parameter behavior, interactive tool approval, temporary stream recovery or iPhone UI is verified here.

## Android draft recovery

On 2026-12-14, ChatProcessKillLabTest.unsentTextAcrossProcesses passed on OpenWebUI_Pixel10_API37_2 with Open WebUI 0.14.0. Run the same instrumented method twice with chatBetaLab=true, first with unsentStage=write and then unsentStage=restore. Force-stop the disposable app between runs. The second stage checks a new PID, restores the original profile and deletes the temporary chats and upload.

The new-chat draft retained Unicode text. The first saved chat retained separate text and the uploaded PNG, including its server file ID. Two other chats reopened with deliberately selected replacements, one for an available model and one for a retired model. Returning to the original model cleared the local override. Local logs are receipt-20261214/model-write.log and model-restore.log. These checks cover state after a completed encrypted checkpoint. They do not measure screen layout, scrolling or motion.

## Android socket completion

On 2026-12-14 the disposable Pixel 10 API 37.2 ran four ChatBetaLabTest cases against Open WebUI 0.14.0 with the slow scroll fixture. The initiating socket stayed connected. Both isolation cases forced two transcript reads to fail during generation. The app retained the draft and received the complete 20-section answer with the server message ID and exact persisted text.

- terminalSocketEventInterruptsReadBackoff admitted only the matching terminal signal after opening the chat. The final state arrived 26 ms after that signal.
- reconnectFindsCompletionMissedWhileOffline closed the observer, waited for the server to finish and resubscribed. The final state arrived 23 ms after the connection signal.
- followsRealBackgroundRunToCompletion and stopsRealBackgroundRunAcrossDevices passed without the isolation harness.

Run with chatBetaLab=true on the disposable lab. Evidence is in live-socket-1214/live.log and timings.log. Times measure one local run from signal to application state. They exclude disconnection time and rendering. Direct SSE resumption and replay of missed events remain separate work.

## Active work

- [iPhone storage test](PLATFORMS.md#iphone-draft-storage) passed across two guest processes. Next run the complete saved HTTPS session journey on signed hardware. Keep the existing functional counts until that evidence is available.
- CHAT-03.05 pairs matching response deltas across the user and shared rooms on one socket. All six ChatChangesTest and six ChatReadSocketTest cases passed. Terminal signals remain independent. Check a real shared generation and a disconnect before counting replay coverage.

- [Chat editor switching](PLATFORMS.md#iphone-editor-switching) now uses the same Kotlin code on Android and iPhone. The Android two-process lab passed again after extraction. DraftRecoveryTest covers opening the oldest editor at capacity, temporary isolation and model selection. See the separate storage test above for progress on relaunch.

- Shared direct append now checks the active branch after a lost response on an existing chat. ChatBetaLabTest.directAppendReadsBackLostReceiptsWithoutReposting passed on the disposable Pixel 10 API 37.2 against Open WebUI 0.14.0. Three real writes lost their responses in the test transport. A fresh read returned the four expected IDs and texts in order. Evidence is in receipt-20261214/direct.log. This does not establish iOS runtime recovery, recovery after relaunch or recovery for an unknown new chat ID.

- [iOS CHAT-02.06](PLATFORMS.md#iphone-conflict-review) passed on vphone in both appearances against an independent Windows edit. Next test an interrupted save and recovery across relaunch.

- Android cc098a0 verified draft recovery on Open WebUI 0.14.0 across three processes. Run ChatProcessKillLabTest.stage1CommitThenKillBeforeAcknowledgement, checkpointAnotherDraftWhileSaveIsUncertain, force-stop the disposable target, then run stage2RestoreWithoutReplayAndCleanUp with chatBetaLab=true. The first process terminates deliberately after server commit. The final process recovered the unrelated draft and confirmed the original message once without replay. PendingUserSaveRaceTest and four live tests passed in receipt-20261214/receipt.log. Unflushed changes and interrupted attachment transfers remain open.
- Android 38173f5 verified RENDER-02.02 and RENDER-02.06. Five instrumentation tests passed in receipt-20261214/feedback.log. Reviewed LIGHT.png, DARK.png and feedback.mp4. Use MarkdownUiTest with captureFence=true for the synthetic screenshots. Shared JVM and Android unit tests and both debug APK builds passed.

- Android CHAT-02.06 passed on the disposable Pixel 10 API 37.2 with Open WebUI 0.14.0. Run [concurrent_edit_lab.py](../test-infrastructure/openwebui/concurrent_edit_lab.py) for an independent Windows login or run ChatBetaLabTest.concurrentReplyRequiresDraftReviewBeforeSending and concurrentEditWithSameIdsRequiresDraftReview with chatBetaLab=true and captureConflict=true. Local evidence under conflict-20261214 includes both.log, DARK.png, LIGHT.png, final.log and final.mp4. The client preserves drafts when the preflight read detects a changed branch. A change between that read and the write is still possible. A mismatched acknowledgement keeps the recovery record.

- Android CONNECT-01.02, .03 and .06 passed the [server profile test](../test-infrastructure/openwebui/PREFIX_LAB.md) in both themes on the disposable Pixel 10. Local evidence in prefix-20261214 includes dark2.mp4, light2.mp4 and corresponding logs. Reviewing the first run exposed a premature sign-in indicator. The second run checked the corrected flow. These signed-out profiles share one server behind a proxy. No claim for switching authenticated accounts or testing TLS.

- Android bb80ab6 verified CHAT-02.01 and CHAT-02.02 on the Pixel 10 API 37.2 with Open WebUI 0.14.0. Run ChatBetaLabTest.refreshOpensSecondPageAndPreservesDraft and sidebarFlagsPreserveSavedConversation with chatBetaLab=true on the disposable signed-in lab. Use captureHistory=true for a menu capture and historyTheme=light for light mode. Local evidence under history-20261214 includes light.log, dark.log, both recordings, menuLight.png, menuDark.png and ui.log (seven history/search UI tests). Shared JVM tests, Android debug unit tests and debug APKs passed in build3.log. Older rows still load eagerly in pages. Interrupted loads and cross-account revocation remain open.

- iPhone 3185787 and shared 7806a2f passed [private HTTP consent, password sign-in and proxy prefix checks](PLATFORMS.md#private-network-sign-in) on vphone. See the [independent iOS counts](PLATFORMS.md#comparable-ios-coverage). Next, check redirect refusal, local network denial and signed-device Keychain behavior. No Android credit transfers.

- CHAT-14.01–02 and CHAT-15.01–05 passed twice on the disposable Pixel 10 against 0.14.0. See queue-20261214/flags.log and flags-video.log. The recording flags.mp4 covers the context menu, archive search and rename, ending before deletion. Server assertions cover the full flows. No motion credit assigned.

- CHAT-06.02 passed with the slow queue fixture. The draft test initially timed out closing the sheet after screenshot capture. Entering the draft immediately after reorder and rerunning without capture verified that the server received only the original turn. See [iPhone audit](IOS_AUDIT.md) for separate iOS gates.

- CHAT-06.01 and CHAT-06.04 passed on the disposable Pixel 10 API 37.2 with Open WebUI 0.14.0. Local evidence in `queue-20261214` includes `live.log`, `final-light.log`, and the light and dark sheet and confirmation screenshots. The earlier dark run captured UI but exceeded its deadline. Immediate generation, files and lost acknowledgements still need live checks.
- To reproduce, enable `chatBetaLab` for ChatBetaLabTest with a signed-in owner. The provider should answer “Show the slow queue demo” with the scroll demo’s 20 sections in 36-character chunks at 800 ms intervals. Use `captureQueue=true` to capture the controls and `queueTheme=light` to override a dark device preference.
- CHAT-06 local text queue needs live checks for ordering, cancellation, save failure, a competing draft and an exactly-once combined follow-up. Test promotion during confirmation separately. Removal cannot be made atomic with the current upstream endpoint.

- CHAT-05.03 needs a live reopen during generation, an interrupted reply with no active run, and a finished assistant message with title work still running. Check partial text and confirm no automatic resend.

- CHAT-05.01 needs device checks for the live run list in both API versions and ChatBetaLabTest.activeServerRunPreservesDraftAndRefreshes with a reply completed during manual refresh.

- CHAT-02.06 needs live two-device checks for in-place edits, changed branches, and a 409 during save. Confirm no write is retried automatically and both versions remain accessible.

- MEDIA-07.09 added recording attachments in 9fc9024. Android CI 49177864378 passed shared and mock upload tests and compiled the device test. Verify the recording menu, attachment chip, server processing and draft removal on a disposable device. Failed uploads now offer manual retry or discard while the original chat and session remain active. Exercise both actions on device before marking verified.

- AUTH-03.02 passed the Dex path. Pixel 10 API 37 dark-mode inspection found the initial browser action hard to distinguish from text. Added a thin outline, then launched Chrome and returned to cancel via emulator MCP. OnboardingLabTest.browserCancellation passed. BrowserSessionLiveLabTest exercised the app action through chat entry on 0.13.5 and 0.14.0 with simulated approval. OnboardingLabTest.dexBrowserRoundTrip then passed in Chrome against Dex 2.42.0 using a mock identity connector on both versions. Both servers recorded OIDC login 302, callback 307, session authorization 200 and exchange 200. The test foregrounded the app and checked the native editor.


- CHAT-02.07 on Pixel 10 API 37 and 0.14.0 passed ChatProcessKillLabTest.unsentTextAcrossProcesses with chatBetaLab true and unsentStage write, force-stop, then unsentStage restore. Separate new-chat and saved-chat text survived a PID change and both cleared after deletion. PendingUserSaveRaceTest checked the atomic send handoff. DraftIsolationLabTest passed both backend versions. The expanded test checked an attachment-only checkpoint, then recovered a saved-chat draft with its original PNG ID and confirmed access on the server. First edits, attachment changes, clears and activity stop trigger asynchronous writes. Continued typing checkpoints at roughly 300 ms intervals. Termination before commit can lose recent changes. Recovery does not resume incomplete uploads.


- Android foreground synchronization passed ten checks on the Pixel 10 API 37 lab. ChatBetaLabTest.followsRealBackgroundRunToCompletion started a real Open WebUI 0.14.0 run from a separate Socket.IO connection using the slow fixture. The app observed one active run, then zero, and matched section 20 and the full answer to server history with the draft intact. foregroundPicksUpRemoteReplyWithoutLosingDraft verified a second client write during ActivityScenario backgrounding. A controlled status failure and a suspended request tested backoff and navigation cancellation. The subsequent ten-test run also verified a delayed message edit on the idle foreground chat with no navigation. ChatChangesTest checks terminal event filtering and mismatched chat IDs. ChatReadSocketTest covers reconnect and cancellation. The app reloads server history instead of appending socket deltas. A further 15-test run passed after adding sidebar updates. The second client created a background run while Android showed the welcome screen. History gained exactly one matching conversation without opening it or changing the unsent draft. Search, folders and archive checks passed separately. The 18-test follow-up verified remote deletion in the foreground, on resume and immediately before Send. All three scenarios used a disposable v0.14 chat. The two UI cases switched between the welcome draft and the recovered draft. The Send case checked the pending record and confirmed the server chat IDs did not change after rejection. ChatReadSocketTest also verifies room transitions and rejoin after disconnect. Another account revoking a sharing grant remains untested.

- Shared streaming decoder (150028a) now handles text, reasoning, source metadata, JSON fallback and interrupted event streams. Android debug and test packages built. JVM and Android unit tests passed. On the disposable Pixel 10 with Open WebUI 0.14.0, ChatBetaLabTest.stopActualStreamingResponseAndReloadPartial stopped a live fixture stream and reloaded the partial text. CHAT-04.02 and CHAT-04.03 now use a separate confirmed Stop action for server replies across devices. The Pixel 10 API 37 lab passed both server adapters and the 0.14.0 confirmation flow with a slow fixture. The server can still start a new run between the ID check and chat-wide cancellation. The [iPhone lab](PLATFORMS.md) also passed streaming, Stop, draft recovery and retry. On Android the interrupted demo now ends after one text delta without a finish marker. Five Pixel 10 API 37 checks passed against the local lab and Compose, including recovery without duplicate writes or generation. A separate force-stop and new PID verified encrypted recovery in the same saved session. See [reproduction steps](INTERRUPTED_REPLY.md). A deliberate kill during a live stream also recovered a matching prefix in a new PID. Live-run resumption and the time before the first checkpoint remain open.

- Verified CHAT-12.03 and CHAT-12.04 on the v0.14 Pixel 10 lab. CHAT-15 read and unread and WORK-04 owner list, CRUD, search and tags passed device checks. Continue clone verification, startup, conflict recovery, prompt variables and remaining Workspace controls. Streaming recovery, queued text, generation parameters and every unfinished row in NATIVE_REQUIREMENTS.md remain in scope.
- Pixel 10 passes one matched Perfetto run per build. Repeat after further changes and resolve the Pixel 7 renderer issue. Trace scripts and analysis in 698bbc8, e2adda8 and 2ac19fa.
- Branch selection runs through common Compose (7d79e97 and 35f55db). Windows xcross now builds unsigned iPhone apps. See [platform evidence](PLATFORMS.md) for vphone sign-in and temporary chat, simulator screenshots and outstanding physical tests.

## Verification checkpoint

The prompts-final run before the last startup adjustment passed debug, release, 96 JVM tests, 24 Android tests including voiceLab, lint 23 warnings and zero errors. See prompts-final-tests.txt, prompt-created.json, prompt-edited.json, prompt-deleted.json, read-confirm.mp4 and expedition-read.json. Commits include eb05eaf for queued voice recovery, ac6b091 for read status, 97388bc and 21e762c for Workspace. Read and prompt device tests use the disposable v0.14 lab.

At d6c5c23 the native server search and voice isolation builds passed debug, release, 70 JVM cases and 20 Android checks (opt-in Whisper excluded), lint 23 warnings, no errors. The search exit refinement 9ec09d6 passed debug and device replay. See UI_UX_AUDIT.md and D:/Tools/Android-Codex/evidence/upstream-reference/search-refined.mp4, search-api-labs.json and search-retry.mp4. Network changes 66e64c2, session guard 45f6ff7. The 83a780c voice queue now has six passing common tests. The opt-in controller run passed live Whisper and lost-acknowledgment testing. Process death and actual realtime disconnect remain open.

## Known blockers and recovery

The v0.14 lab has realtime disabled. Interactive MCP apps need safe native alternatives. Real Bluetooth, camera, physical frame pacing and iOS need separate validation. The cursor API lacks conditional writes. None prevents work on other requirements. Recheck Git status, Android tooling, running serial, lab health and measured results before resuming. Keep synthetic evidence and credentials outside Git. Never clear a profile to make tests pass.

## Beta 1 checkpoint

Android source 4f73837 passed the release build and the lost-acknowledgement regression. A signed V2 update retained the session and reopened the saved Qwen3 conversation. Next, reproduce community reports against native Android, expand device and accessibility coverage, and verify voice interruptions. Keep historical audit findings separate from current results.

## Current development checkpoint

After Beta 1, prompt export and photo capture are in development. Admin prompt export produced a one-element JSON file on the v0.14 lab, and PromptUiTest passed 2/2. The admin import flow also created a synthetic prompt after confirmation. Restricted-role and interrupted-import recovery remain open. The disposable API 37 emulator captured a photo and uploaded it to the v0.14 lab, leaving no camera cache file. CameraSourceTest covers bounded reads, empty files and cleanup. Photo return after background process eviction passed on the disposable emulator, recorded in camera-restored.png. Unsent text was restored after process eviction and a simulated session-change test passed. Real account switching, existing draft attachments and physical-device tests remain open. Stop-generation changes preserve the streamed prefix, with four stop tests passing on the v0.14 lab including actual HTTP streaming. Visual stop interaction and other providers remain pending. Initial user-message lost-acknowledgement recovery passed two v0.14 lab tests with no replay, recorded in c2-chat-tests.txt. The pending record now survives fresh ViewModel creation using Android Keystore and DataStore, with two v0.14 tests in c2-persistent-tests.txt. Actual process kill during a write and other server versions remain open. Debug and release builds, JVM tests and lint passed in `combined-next-build.log`.

The recovery-final-build run passed debug, release, 120 JVM tests and lint. The current batch adds guarded recovery for an uncertain initial message save, process-eviction camera recovery and prompt JSON import. C2 tests passed 2/2 on the v0.14 lab. The import fixture was verified and removed from the disposable server. Complete restricted-role tests, actual mid-write process-kill tests and interrupted-import recovery before promoting these rows.

The durable-final-build run passed debug, release, 121 JVM tests and lint. Camera text and photo restoration after background eviction passed, as did a simulated session-change check. Pending-send records use Keystore-backed AES-GCM and survived ViewModel recreation in v0.14 lost-ack tests. A restricted lab user was denied prompt import and export. A seeded import journal survived process restart. Mid-write process death, existing draft attachments, physical camera and additional server versions remain open.

The clone-camera-build run passed debug, test APK, 122 JVM tests and lint. VoiceLabTest changingEditorDuringVoiceRequiresReview passed with the pending-save guard. A forced process kill after a committed v0.14 user-message write recovered the exact draft without replay and cleaned the synthetic chat. A camera eviction run restored an existing image, new photo and text. Admin prompt cloning succeeded and the synthetic clone was removed. Live shared-grant clone, physical camera and other server versions remain open.

Prompt clone command generation now applies NFD normalization using MIT-licensed doistx-normalize. Composed and decomposed accented inputs passed the shared JVM tests in normalize-build.log. Android debug and release builds passed, and the dark-theme clone editor test passed in normalize-accent-ui.txt. Gradle resolves the iOS ARM64 dependency (ios-resolution.log). The iOS framework must still be rebuilt with this dependency before claiming compatibility.

Manual title suggestion now calls the v0.14 system-model endpoint from Rename. A disposable provider fixture exercised invalid output, a suggestion, Cancel and Save; the synthetic chat was removed and the original mock restored. See title-suggestion-success.png and title-suggestion-build2.log. Real provider output, v0.13 compatibility, light-theme and motion remain open. Dark status-bar icons on dark dialog backgrounds are tracked as I9.

I9 status icon contrast was corrected for shared dialogs. Rename was checked on API 37 in both app themes and with the keyboard open. See dialog-dark-fixed.png, dialog-light-fixed.png and dialog-dark-ime.png under verify-current. OverlaySystemBarsTest passed on API 37 for live theme changes. Other overlay types and Android versions remain to be tested.

Pre-API 31 voice calls now restore the previous speakerphone setting after audio focus is released. LegacyAudioRouteTest passed on a disposable Android 7 emulator for both initial states (verify-current/legacy-route-confirmed.txt). Bluetooth and physical-device routing remain open.

Individual message deletion follows upstream role-specific permissions and sibling rules. Compose and v0.14 branch-repair tests passed (message-delete-final-ui.txt and message-delete-final-lab.txt), and a light confirmation was inspected. Other versions, real restricted/shared accounts, concurrent edits and dark-mode motion remain open. Latest unit run passed 125 tests (message-delete-final-unit.log).

The handoff rendering and active-run changes passed debug and release builds, 142 shared and Android JVM tests, and Android lint. Thirteen targeted API 37 emulator tests passed, including Mermaid stale callbacks and voice draft protection. Light and dark rendering captures were inspected; a Gantt label overlap remains open as I10. The active-run check is a point-in-time safeguard, not complete synchronization. Its unknown state and multi-device races still need work. Evidence is under `D:/Tools/Android-Codex/evidence/verify-current/handoff-*`; the lint log is `ci-lint-typed-helper.log`. The Android-only Mermaid renderer and native alternative investigation are documented in [the renderer assessment](architecture/MERMAID_RENDERER_AUDIT.md).

Upstream v0.14's chat run lookup filters runs by user and returns an empty list for an inaccessible chat. An empty response therefore does not prove that no other user is generating. The current completion request also does not attach a chat ID or socket session, so it cannot yet participate in upstream background-run reconnection. Designing a version-aware socket and run lifecycle with durable message IDs and multi-user reconciliation remains necessary for CHAT-05; the refresh guard is not a substitute.

Indented fenced code now removes the opening fence indentation for display while preserving the original source for copy and save. Shared and Android unit tests, debug and test APK builds, and lint passed in `fenced-indent-resumed.log`; the API 37 copy/display regression passed in `fenced-indent-device.txt` under `D:/Tools/Android-Codex/evidence/verify-current`. Broader CommonMark edge cases still need verification.

Standard voice capture buffers a bounded number of detected turns when transcription or chat work is busy. The initial six API 37 controller checks and two v0.14 lab tests passed after renewing the lab session: Whisper transcription, playback and history, plus text-turn lost-acknowledgment recovery. These do not prove overlapping real audio or exactly-once capture. Evidence is in `verify-current/voice-buffer-final-device.txt` and `voice-buffer-live-lab-retry.txt`.

A buffered turn retains the model and language from speech detection. A model change before transcription completes moves the result to the composer for review rather than sending it under the new model. All nine controller and live lab cases passed in `verify-current/voice-model-guard-device.txt`. The Whisper test now removes its own synthetic chat. Backgrounding and disconnect still discard buffered audio; see I6.

Native LDAP sign-in now reads the server's advertised methods, supports LDAP-only and mixed-method servers, and preserves the entered username. A v0.14 LDAP-only native sign-in and session restore passed on API 37; isolated v0.13.5 and v0.14 servers backed by OpenLDAP accepted valid and rejected invalid credentials (`verify-current/ldap-negative-v13.txt` and `ldap-negative-v14.txt`). The v0.13.5 run initialized its first LDAP account. Fixture tests cover the method switch in both themes. Enterprise directory variants, MFA, full light-theme activity and broader accessibility remain unverified.

The [disposable LDAP lab](../test-infrastructure/openwebui/LDAP_LAB.md) reproduces the directory setup for both server versions without modifying the existing Open WebUI lab. Its startup and repeated startup passed, and both opt-in device tests passed against the Compose fixture (`verify-current/ldap-compose-repeat-v13.txt` and `ldap-compose-repeat-v14.txt`).

At the standard voice buffer limit, microphone capture now pauses instead of discarding earlier accepted turns and resumes after the queue drains. A deterministic API 37 fixture checked three distinct turns in order and resumed capture; the full nine-case controller and v0.14 lab suite passed (`verify-current/voice-backpressure-device.txt`). A separate Compose check captured the paused state in both themes. Disconnect, backgrounding and process death still clear buffered audio; real overlapping speech and exactly-once delivery remain open.

The pause now retains call audio focus and shows a separate microphone-resuming state until a frame arrives. The API 37 suite passed twelve checks, including call-mode retention, a failed-resume timeout and an old timeout after a new call (`verify-current/voice-watchdog-device.txt`). The timeout does not prove that a platform recorder stuck in `read()` has released the microphone. Physical routing, Bluetooth, overlapping real speech and process recovery remain open.

Microphone reads now use Android's non-blocking mode, check cancellation between reads, and fail if a frame receives no data for five seconds. Recorder cleanup continues if an effect release fails. The API 37 emulator captured, cancelled and restarted at 16 kHz, then captured at 24 kHz; thirteen capture, controller and v0.14 lab checks passed (`verify-current/audio-nonblocking-device.txt`). OEM drivers, physical-device cadence, power and routing remain unverified.

The PCM frame reader now has deterministic unit coverage for partial reads, temporary and persistent silence, invalid read results and cancellation. The shared and Android JVM suites, release build and lint passed (`verify-current/pcm-reader-final-build.log`), followed by thirteen device and lab cases (`verify-current/pcm-reader-final-device.txt`). These injected cases test the frame reader rather than an OEM recorder; physical cadence, power and hardware failures remain open.

The upstream browser-based [native session investigation](architecture/NATIVE_SESSION_AUTH.md) documents a possible path to OIDC and the refresh-token, pending-send and process-lifecycle work needed before a user-facing implementation. This is not yet a supported sign-in method.

Native browser-session request, exchange and refresh network contracts now have deterministic unit tests and passed opt-in API 37 protocol checks on v0.13.5 and v0.14.0. The test authorizes directly through the lab server, rejects replay and verifies refresh retry before revoking its synthetic session. Browser UI, durable token rotation and actual OIDC remain unimplemented; these checks do not establish OAuth parity.

An isolated encrypted browser-session record and an IPv4 loopback callback listener now have unit tests. The listener also received real server-issued callbacks in API 37 socket tests against both local server versions. ClientStore now persists encrypted rotation revisions. BrowserSessionLiveLabTest passed competing proposals, lost-response retry, another rotation and sign-out on both servers. The Android startup path restored chat and the correct welcome draft after rotation. Pending-send recovery survived a change of access token and both servers denied refresh after app sign-out. Foreground renewal passed both labs with an injected clock and real rotations while chat was idle. Process death during rotation and renewal mid-stream remain open.
