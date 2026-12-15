# Platform verification

Android uses the [core milestone and full ledger](../ROADMAP.md). iPhone uses the same feature definitions, with a smaller first-device milestone below. No Android result transfers automatically to iOS. A dash means no measurements yet.

| Platform | Implementation | Runtime verification | UI and UX | Motion |
|---|---|---|---|---|
| Android | [Tracked core](../ROADMAP.md#core-beta-priorities) | [Acceptance evidence](NATIVE_REQUIREMENTS.md) | Emulator evidence only for tested flows | Device frame pacing still open |
| iOS | Password sign-in, model selection, saved and temporary chat, Keychain in source | Apple simulator launch and vphone chat passed, 0/6 physical-device journeys | Simulator onboarding reviewed, 0/2 physical layout checks | 0/1 motion checks |

## Live permission changes

On 15 December 2026 two regular test accounts connected to an isolated Open WebUI 0.14.0 server. After signing in with an empty catalog on Android, the tester granted the fixture model to both users. The administrator disabled and restored file uploads through the default permissions API. Both clients fetched identity and model data on the access event without a manual refresh. The Android menu changed while open. The iPhone composer kept its draft and cursor while the attachment control disappeared and returned.

Local evidence for shared revision 13488b0 includes Android API 37 folder `owui-13488b0-access` (toggle.mp4, menu-revoked.png and menu-restored.png) and vphone run `20261215-225840` (before.jpg, revoked.jpg and restored.jpg). The Android and iPhone interactions verify the same permission change. A separate model-loss test found stale notices and inconsistent selection after access returned. Shared revision bedc7a7 corrected both. The tester removed and restored the only model grant and emitted an access update after each change. Both apps retained the unsent draft and kept Send disabled until explicit selection. The warning then cleared and the attachment control returned. Android folder `owui-bedc7a7-access` and vphone run `20261215-230951` contain the draft-before, draft-revoked, draft-restored and draft-selected captures. The unsigned iPhone test archive has SHA-256 `0e772769c7f014d0ef9cd0619a398e246e2b9e3d84d8626382512823fc34e41b`.

## Account access on vphone

On 15 December 2026 the isolated ARM64 build in run 20261215-223059 reached Open WebUI 0.14.0 after explicit HTTP consent. A new synthetic account received pending approval, and a subsequent sign-in correctly stayed outside chat. Evidence includes http-consent.jpg, discovered.jpg, registered.jpg and signin-pending.jpg. The regular unsigned build in run 20261215-224102 identified the server and rendered the revised grouped registration fields (regular-discovery.jpg and regular-register.jpg). These are local captures. Both builds used the allowlisted shared source from c0bb3d8.

The regular build used iOS source be528a4. Its IPA SHA-256 is `31b83d741acef348684f768d9d3699e18c1ccb1ddea7597284a64c0f758bfe14`. Neither HTTP nor the isolated test app exercises Keychain restoration. HTTPS, signed-device storage, provider sign-in, MFA, permission changes and session controls still require paired verification.

## iPhone chat actions and upload recovery

Run 20261215-215036 used [af821df](https://github.com/Maticcm/OpenWebUI-Mobile/commit/af821df) app sources and core 60504e5. Unsigned local-test IPA SHA-256 `a2c8e256c9f92280dc9712be7f483e55422923e5d933e4614da0d04bf6718ea9`. All 43 tooling tests passed.

In the Open WebUI 0.14.0 lab, forked a four-node chat from its first user message and from its first assistant reply. An independent API session verified two distinct chats with one and two nodes, exact branch IDs and unchanged source history. The unsent draft returned when the original reopened. Apple’s share sheet copied a response with raw Markdown table syntax intact. The rename editor disabled Save for blank and unchanged text. The model suggestion left the server title unchanged until Save, which retained the same chat ID and graph. Captures include parity-fork-user, parity-fork-assistant, parity-original-restored, parity-share-copy and parity-title-saved. No app crash reports.

An earlier local-test build injected a failed lookup after an accepted Photos upload. The retry attached the original file ID, which appeared exactly once in the saved prompt. The downloaded PNG matched the fixture. The consolidated build retains the remaining batch items when paused. Multi-file recovery and repeated failure still need device review. The camera opened and cancelled on vphone, whose black viewfinder returned no photo. Capture and permission denial require suitable hardware.

## iPhone attachment export

Run 20261215-141512 used [c2b9ead](https://github.com/Maticcm/OpenWebUI-Mobile/commit/c2b9ead) with core 60504e5. Unsigned local-test IPA SHA-256 `cbb1648141abf43ff16ee9f7b9d08a489af88439623f7a70bb352d43609d666c`.

On vphone, open a saved Open WebUI 0.14.0 assistant attachment, tap its thumbnail, choose Save or share, then Save to Files on the iPhone. Retrieve the image and run `python iosApp/tools/verify_import.py "Palette 86508128" --export Palette-86508128.png` before cleaning up the test data. The exported 800 × 600 PNG matched both the authenticated download and the original. My files also opened the image and allowed attaching and removing it from a new draft.

Reviewed local phone-files captures media-thread, media-preview, media-dark, media-library-detail and media-draft plus media-show.mp4. The preview preserved the aspect ratio in both themes. No crash reports. All 41 tooling tests passed. The assistant file was seeded. Live generation, third-party destinations and physical hardware remain open.

## iPhone Photos

Run 20261215-135553 used [9da4605](https://github.com/Maticcm/OpenWebUI-Mobile/commit/9da4605) app sources on 60504e5. Unsigned local-test IPA SHA-256 `3552600a93c23cfbb2ddfa34edaea5340827c50b5bbf9c13f216a476665c9e55`. The app uses PHPicker for selected images with the remaining attachment count as its limit. On vphone, save an 800 × 600 PNG to Photos, tap the paperclip, choose Upload from Photos, select the image and send a uniquely titled prompt to fixture-model on Open WebUI 0.14.0.

Run `python iosApp/tools/verify_import.py GENERATED_NAME.png --photo ORIGINAL.png --prompt "UNIQUE TITLE"` on ios with synthetic lab credentials. For Photo-2BDD2444.png the independent download matched the original SHA-256, the message contained its ID and the provider acknowledged a data image input. This checks transport only. Physical iPhones, HEIC conversion, large iCloud items and actual vision inference need more testing.

Inspected photo-menu.jpg, photo-picker-loaded.jpg, photo-send.mp4, photo-post.jpg, photo-dark.jpg, photo-dark-select.jpg and photo-dark-cancel.jpg in phone-files. Cancelling preserved the chat. The compact attachment row still uses a generic glyph and generated name. No guest crash or fatal marker appeared. All 39 tooling tests passed.

## iPhone Files import

Run 20261215-133919 exercised the implementation in [df93a8f](https://github.com/Maticcm/OpenWebUI-Mobile/commit/df93a8f), shared revision 60504e5. The xcross ARM64 local-test build had SHA-256 `4c3b4ebc56f7b045b9ed32b37664c5b4413db5d159d32f9373dad28024779f3a`. This isolated HTTP fixture build is unsuitable for distribution.

1. On ios run `python iosApp/tools/verify_import.py 9aef7b82 --create NEW_DIRECTORY`. Transfer both files to vphone with the daemon's put and files.save_to_files_app commands.
2. On the local Open WebUI 0.14 server choose the fixture model. Tap the paperclip, Upload from Files, Browse and vphone-drop. Select both documents and open them. Send `Meeting 9aef7b82`.
3. With the synthetic lab email in OWUI_LAB_EMAIL run `python iosApp/tools/verify_import.py 9aef7b82 --prompt "Meeting 9aef7b82"`. A fresh session confirmed both extracted texts and exactly the same two IDs in the message and chat. The assistant showed two sources. No model comprehension credit.
4. Start a new draft and import a 2048 by 2048 BMP tagged with the same suffix. Cancel mid-transfer. The verifier still found only the two original files. The composer had no pending attachment.

Reviewed light and dark screenshots and recordings in phone-files. import-run.mp4 shows both processing stages. import-stop3.mp4 shows progress from 8 to 74 percent before cancellation. import-sent.jpg and import-dark.jpg show the saved chat. No fatal log markers or guest crashes. All 38 tooling tests passed. The second chip extends offscreen in the horizontal list. Check long names, VoiceOver, iCloud, interrupted transfers and device storage on physical hardware. Test records were removed.

## iPhone document reuse

Run 20261215-124343 used xcross on the iOS sources published in cc1c59f and the 60504e5 shared sources. [Automatic sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49531022718) integrated the same core as 4fd3706. The isolated unsigned HTTP lab build had SHA-256 `1fde989d3898988fd28d257c96d1e77034c0a3f559536c93482987af9b1b37d4`. Do not distribute this variant.

In vphone on Open WebUI 0.14.0, select a workshop text file via the paperclip, remove it with a typed draft, reattach and send. Reopen through Chats and send a follow-up without selecting the file. Both replies had a source. The independent session check `python iosApp/tools/verify_files.py TAG ID initial --prompt "Notes TAG" --followup Again` found exactly four linked messages, one original user attachment and one chat-level reference. The lab provider returns deterministic text. This does not establish model comprehension. The 37 Python tool tests passed.

Light and dark screenshots in phone-files include attach-preview, attach-chip, attach-removed, attach-reopened, attach-followup, attach-dark-saved and attach-dark-restored. Reviewed samples from attach-flow.mp4. A new draft retained its own attachment across conversation switches. After external deletion the warning preserved the prompt, no new chat was created, and removing the missing attachment dismissed the warning. No guest crash or fatal log entry surfaced. Real iPhone checks, relaunch with protected storage, restricted accounts, multiple documents and motion review remain open.

## iPhone account files

The Chats sheet on `ios` opens My files through the folder icon. Run 20261215-120028 used the ARM64 local-test build from local revision `7135e13` with [synced core b9b968b](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49518564491), vphone on Windows and Open WebUI 0.14.0. SHA-256 `b59ceddc37fd751b6fb819f477f1204bdcccd59c4f2b690efbcb8683c4f56d56`. The app upgraded in place and ran as PID 392.

The light-theme run showed an account file list, a single matching workshop file after search, and the complete two-sentence preview. The [independent verifier](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/iosApp/tools/verify_files.py) checked the original ID, renamed file and text. Cancelling deletion retained the file. After confirmation the filtered list was empty and a fresh GET returned 404. Reviewed the local recording `phone-files/files-entry.mp4` and screenshots from search through deletion. No guest crash report appeared. The 123 captured samples over 26.67 s describe the recording only.

Run 20261215-121258 used the same core with local revision `9153986`. The [published iOS changes](https://github.com/Maticcm/OpenWebUI-Mobile/commit/a14b888) have the same iosApp tree after replaying both commits onto the next automatic sync. Both variants of the private executable passed search, text preview, native action menu, rename, refresh, cancelled deletion and confirmed deletion. Separate API sessions checked each synthetic ID. The dark recording `files-actions.mp4` captured 67 samples in 28.75 seconds. No crash reports or fatal log markers appeared.

| Private vphone archive | PID | SHA-256 |
|---|---:|---|
| Local test, light | 573 | `489c97b035d3771d6d6c6cdb9a7c3e2bb09c2d64f56cd588e64749b1bddaab43` |
| Dark appearance override | 356 | `8e4ef55a21eebc366059b36196799fadd5fd419b526d12fd3b68f124f1fe281f` |

Run 20261215-122552 retested the [revised menu](https://github.com/Maticcm/OpenWebUI-Mobile/commit/7c528f4) on [shared core d1174c7](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49523356045). Compared all allowlisted files with the canonical commit. The unsigned light lab IPA had SHA-256 `4278c4e0245d9b922e918d9daa34562cc1d89172fe1e4b5e576d2df53d3c70fa`. PID 369 loaded the account library. Search, rename and confirmed deletion passed with independent API checks. Removing the duplicate popover title eliminated the split filename extension. The confirmation still named the file. The guest reported no crashes.

This evidence covers account files and extracted text. It excludes device upload, sending attachments, binary preview, transfers, large collections, physical devices, VoiceOver and motion certification. The guest audio backend failed during boot. The file test did not require audio.

## iPhone draft storage

[ff11301](https://github.com/Maticcm/OpenWebUI-Mobile/commit/ff11301) uses shared core b224cb2. Saved HTTPS sessions associate one random file identifier with the device-only Keychain record. The iPhone client requests complete file protection and excludes the draft folder from backups. Temporary chats, HTTP sign-ins and sessions without Keychain access never persist editor text. The snapshot limit is 2 MB. Termination before a write finishes may lose recent edits.

The [isolated storage test](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ff11301/iosApp/tools/README.md#draft-storage) passed on vphone run 20261214-181120. PID 417 saved synthetic Unicode text and a model-only selection. PID 464 read the same values after relaunch, checked another storage scope was empty, then erased the file while a write was pending. The snapshot excluded temporary text. No guest crash report or fatal log marker appeared. Evidence in phone-drafts includes saved.jpg, relaunched.jpg, restored.jpg and logs.txt. Test-only IPA SHA-256 was 67f32ab2de0a00858458dc9f2e7d9fed4ae89f02f5e9b35a1d143a6a4d0b6061.

This test bypasses authentication with synthetic data. Verify signed-device Keychain migration, lock-state protection, backup exclusion, account switching and actual editor restoration on a trusted HTTPS server before claiming end-to-end recovery.

## iPhone editor switching

The [iPhone client](https://github.com/Maticcm/OpenWebUI-Mobile/commit/99c0e5b) and Android use ChatEditors from main b224cb2. The [sync workflow](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49334237997) produced the identical source tree used for the preview. On vphone run 20261214-172921 with Open WebUI 0.14.0, switching to a new chat and back kept the draft and the new model. A temporary chat discarded its text without changing the new-chat draft.

<img src="images/iphone-editor-restored.jpg" width="230" alt="The second model and unsent prompt restored after switching chats"> <img src="images/iphone-editor-reopened.jpg" width="230" alt="The reopened conversation shows both turns and the last submitted model">

The [per-turn check](https://github.com/Maticcm/OpenWebUI-Mobile/blob/99c0e5b/iosApp/tools/README.md#switch-models-with-an-unsent-draft) confirmed four linked nodes and the saved model in a separate login. Reversing the expected models failed. Selecting another model without typing survived navigation and left server history unchanged. After restart (PID 350 to 973) and fresh sign-in, the chat reopened with the last submitted model. This run used an HTTP session, which keeps unsent overrides and text in memory.

Local evidence in editor-1214 includes restored.jpg, modelonly.jpg, private.jpg, returned.jpg and reopened.jpg. The isolated test IPA SHA-256 was 4c14e7e75e36621924f42b3361109042d088c6d240f1d20074c957fbcb71d29c. All 28 offline tool tests passed. Physical iPhone and Keychain checks remain open.

## iPhone conflict review

On iOS [2820b93](https://github.com/Maticcm/OpenWebUI-Mobile/commit/2820b93), the [synchronized core](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49327273713) matched the test build at main c083c42. In both appearances a second session on Windows renamed the chat and changed the assistant reply without changing its ID. Send refreshed the title and reply, preserved the draft and left the server graph at two messages. Sending again after review produced exactly four linked messages.

<img src="images/iphone-draft-light.jpg" width="240" alt="Light appearance with the changed reply and Friday draft preserved"> <img src="images/iphone-draft-dark.jpg" width="240" alt="Dark appearance with the updated reply and draft ready to review">

Reproduce with [review_draft.py](https://github.com/Maticcm/OpenWebUI-Mobile/blob/2820b93/iosApp/tools/review_draft.py) against Open WebUI 0.14.0. Local evidence for vphone iOS 27.0.1 run 20261214-165817 is in draft-review-1214, including review.mp4 and before, review and sent captures. The 27 offline Python tests passed. The test-only ARM64 IPA SHA-256 was cc4afc7e68f176b229c26fd6d33e5ee2fdca8028dc1688ea8a1c1b3f96d50dce. The dark fixture used the same executable. This check covers changes visible at the final read. Later races, termination and physical devices still need testing.

## iPhone code blocks

The [iPhone renderer](https://github.com/Maticcm/OpenWebUI-Mobile/commit/bad3f84) uses the shared tokenizer. Run 20261214-163355 reopened **Show the reading demo** from Open WebUI 0.14.0 on vphone. In both appearances, tapping the code header's copy button and pasting into an empty composer yielded only `val verified = true` and the final newline. Both drafts were cleared without sending. The dark recording showed the checkmark returning to the copy icon. The guest reported no crashes.

<img src="images/iphone-code-light.jpg" width="240" alt="Light iPhone conversation with a highlighted Kotlin block and copy button"> <img src="images/iphone-code-dark.jpg" width="240" alt="The same saved Kotlin example in dark mode"> <img src="images/iphone-code-paste.jpg" width="240" alt="Only the copied Kotlin statement in the composer with the caret on the next line">

The [test procedure](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/iosApp/tools/README.md#code-and-clipboard-check) used the isolated test bundle with core `7806a2f`. The [subsequent sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49319230136) advanced the branch to core `c366719` before the renderer commit. The test IPA SHA-256 was `472535355cb11d19477d11b7dc799d668d0f39a11fa318975b2fc28f7fb9041f`. The dark appearance fixture used the same executable. Physical-device checks, other languages, malformed input and long streaming blocks remain open. Math and Mermaid still show source.

## Private network sign-in

Run 20261214-154226 used the regular [iOS 3185787](https://github.com/Maticcm/OpenWebUI-Mobile/commit/3185787) ARM64 app, [shared core 7806a2f](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49304893214), vphone iOS 27.0.1 and Open WebUI 0.14.0. Unsigned IPA SHA-256 `ee7dc0ff4c45e69f434be3682ced227d4305386938917903b226ff1efb0b8cca`. The first boot failed to allocate 8 GiB. Retried with 6 GiB and a 512 MiB translation cache.

1. Entered a private address and disposable credentials. The native confirmation showed host and port. Cancel preserved the form and produced zero sign-in requests. Confirming on the second attempt produced one request, loaded the catalog and opened a saved thread. Local evidence includes consent.jpg, cancelled.jpg, accepted.jpg and reopened.jpg. See the [request-count procedure](https://github.com/Maticcm/OpenWebUI-Mobile/blob/ios/iosApp/tools/WINDOWS.md).
2. Terminated PID 380 and launched PID 503. Cold start returned to sign-in without another request. A non-private IPv4 HTTP address was rejected (cold.jpg and public.jpg). This guest lacks a Keychain entitlement. Its behavior cannot prove credential persistence on a signed iPhone.
3. Relaunched as PID 560, entered the private reverse-proxy address with its required prefix and signed in again. The server recorded a second sign-in. History showed the same three-turn thread and the remote edit (proxyChat.jpg). No matching crash reports appeared. The proxy address and credentials are excluded from published evidence.

Physical-device network permissions, HTTPS trust failures, redirect refusal and signed-device Keychain behavior still need independent verification.

## Native iPhone controls on 14 December 2026

The first UIKit pass used shared core 2fbf3f2 and the isolated test server on Open WebUI 0.14.0. Local run 20261214-145207, SHA-256 `68ecc172e435688a987d43225edcf4897e01c61794564cb8b86ebf52064582ca`.

- Reviewed the grouped sign-in form, empty chat, history, long-press action sheet, native rename alert and model picker. Cancel left the title intact. Swipe-down dismissal kept the draft visible. Switching from fixture-model to fixture-notes preserved it. Reopening the saved chat restored fixture-model, all three turns and the remote edit.
- Evidence includes launch.jpg, history.jpg, menu2.jpg, rename.jpg, dismiss.mp4, changed.jpg and reopened.jpg. The clip contains 50 guest screenshots over 7.7 seconds. This checks the transition outcome only. The guest reported no matching crashes.
- Toolbar glyphs appeared small and the menu pointed at the sheet center. Follow-up changes enlarge the symbols and anchor the native popover to the pressed row. Physical-device checks, software keyboard, VoiceOver and motion measurements remain open.

The [Apple simulator run](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49304886049) passed on f902cf0. Both onboarding screenshots showed the sign-in form clear of the Dynamic Island and home indicator. The heading wraps after “your”. This run predates the UIKit toolbar changes.

In vphone run 20261214-151424 the native controls opened history and started a new chat. Returning to the saved chat restored the two-line draft (multiline.jpg and draftBack.jpg). The dark variant exposed black rectangular corners around the native controls. The revised UIKit container uses the conversation background behind those buttons.

In run 20261214-152353 the install helper initially failed. Explicit reinstall confirmed the foreground process. Reviewed lightEmpty.jpg, lightChat.jpg, empty.jpg, list.jpg and reopened.jpg. Both appearances showed round controls without black corners. The same saved three-turn thread opened in both. The dark history sheet grouped chats under Today and Earlier. No matching guest crash reports appeared. Local test SHA-256 values were `5bf275d847dd68448e6e57ae3264c245b33787d0876c2de141e4a0899f58d17d` (system light) and `2eccbe730738bab3191bb29d4ccbe0fc295d9d9b0adad28838a5851b44c23b78` (forced dark). The forced variant keeps the executable identical. It does not test live appearance changes.

## Conversation management on 14 December 2026

[Shared sync](https://github.com/Maticcm/OpenWebUI-Mobile/actions/runs/49242633339) verified main 2fbf3f2. Both shared source trees and Gradle files matched before [iOS 8ec60d8](https://github.com/Maticcm/OpenWebUI-Mobile/commit/8ec60d8) was pushed. Local-test SHA-256 `8fb791f52390ee36b17c40b9747ea770b6186ab90b1703ce88ebd068b8ae14a0` ran in vphone against Open WebUI 0.14.0. The evidence directory is 20261214-143352.

- Long-press actions changed the synthetic conversation on the server. A second session verified its message graph after pin, unpin, archive, restore and rename. Search found a phrase present only inside a message. The initial result was captured in fulltext.jpg and the context menu in menu.jpg.
- A third turn created six linked messages. A second session edited the last reply. The iPhone blocked a stale send and kept the draft. Reopening fetched the edit with the draft intact and the server still had six messages. See append.jpg, conflict.jpg and reconciled.jpg.
- After terminating PID 398 and launching PID 605, fresh sign-in and reopening restored the edited transcript. The unsent draft did not survive termination. See cold.jpg. The isolated test bundle has no saved credentials. Guest crash checks returned no matching reports.
- The active chat now shows the title and model. The action dialog still needs a closer visual match to Android, and a successful mutation currently clears the search query. No paired theme, gesture or motion credit is claimed.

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
| Implementation | 60/632 | 9.49% |
| Runtime verified | 34/632 | 5.38% |
| UI verified | 0/632 | 0.00% |
| UX and motion verified | 0/632 | 0.00% |
| Automated coverage | 13/632 | 2.06% |
| Verified against implemented Android features | 34/215 | 15.81% |
| Matched cross-platform comparisons | 3/215 | 1.40% |
<!-- ios-coverage:end -->

These figures are lower bounds from the [iPhone evidence ledger](IOS_REQUIREMENTS.md). The last two rows compare the same requirement IDs against implemented Android functionality. Missing iOS evidence never inherits Android or shared test credit. See the [audit](IOS_AUDIT.md) for reproduction steps.
