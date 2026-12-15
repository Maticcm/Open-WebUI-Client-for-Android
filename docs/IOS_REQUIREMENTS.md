# iPhone evidence ledger

Use the IDs in [Native requirements](NATIVE_REQUIREMENTS.md). Missing rows are unassessed and receive zero credit. I means implemented, P partial, V verified and a dash indicates no evidence. UI, motion, automation and matched Android comparisons require separate proof. Compilation alone earns no credit.

| ID | Function | UI | Motion | Automation | Matched | Evidence |
|---|---|---|---|---|---|---|
| CONNECT-01.05 | V | P | - | - | - | [Run 20261214-154226](PLATFORMS.md#private-network-sign-in). Cancel left the server request count at zero, approval sent one sign-in. Non-private HTTP was rejected. |
| CONNECT-01.06 | V | P | - | - | - | [Run 20261214-154226](PLATFORMS.md#private-network-sign-in). The access-controlled LAN proxy required the URL prefix. Signed in, fetched models and reopened all three turns through it. |
| AUTH-01.01 | V | P | - | - | - | [Run 20261214-154226](PLATFORMS.md#private-network-sign-in). Password sign-in from the regular ARM64 application to Open WebUI 0.14.0 succeeded on both the guest alias and prefixed LAN endpoint. |
| AUTH-01.02 | P | P | - | - | - | SessionStore and restore. Keychain access unavailable on vphone. |
| MODEL-01.01 | I | P | - | - | - | DarwinChat.open, 13 December fixture catalog. |
| MODEL-01.02 | V | P | - | - | - | Run 20261214-090300 models.jpg, temp-reply.jpg and back.jpg. Selected fixture-notes, sent a turn and reopened a saved chat with fixture-model. |
| CHAT-03.01 | I | P | - | - | - | DarwinChat.readReplies. Incremental delivery needs device evidence. |
| CHAT-01.01 | V | P | - | V | - | [Run 20261214-090300](PLATFORMS.md), second.jpg and verify_history.py with a fresh server session. Four unique linked nodes. |
| CHAT-01.02 | V | P | - | - | - | Run 20261214-090300 restart.jpg and reopened.jpg after process termination and fresh sign-in. |
| CHAT-01.03 | V | P | - | - | - | [iPhone editor switching](PLATFORMS.md#iphone-editor-switching) preserved separate welcome and saved drafts and discarded temporary text. [File recovery](PLATFORMS.md#iphone-draft-storage) passed separately with synthetic data. Signed-session restoration remains open. |
| CHAT-01.05 | V | P | - | V | - | [iPhone editor switching](PLATFORMS.md#iphone-editor-switching) retained an unsent selection in-session and restored the last submitted model after relaunch. verify_history.py checked both model IDs on each turn. |
| CHAT-02.02 | I | P | - | - | - | DarwinChat.history and Load more use incremental pages. Large histories still need a device run. |
| CHAT-02.06 | V | P | - | V | - | [iPhone conflict review](PLATFORMS.md#iphone-conflict-review) on vphone with independent Windows edits. First Send preserved the draft and showed the updated same-ID reply. Reviewed Send produced exactly four linked nodes. |
| CHAT-09.05 | V | P | - | V | - | [iPhone chat actions](PLATFORMS.md#iphone-chat-actions-and-upload-recovery) verified forks through both roles, original graph and preserved draft. |
| CHAT-12.01 | I | P | - | - | - | Transcript filters the loaded catalog while waiting for the server. |
| CHAT-12.03 | V | P | - | - | - | 20261214-143352 fulltext.jpg and menu.jpg. A body-only query returned the matching conversation. |
| CHAT-13.01 | I | P | - | P | - | [iPhone chat actions](PLATFORMS.md#iphone-chat-actions-and-upload-recovery) verified task-model suggestion and explicit save on 0.14.0 with a deterministic provider. Older-server fallback remains open. |
| CHAT-14.01 | V | P | - | V | - | 20261214-143352 rename.jpg and renamed.jpg. verify_history.py confirmed the new server title and four linked messages. |
| CHAT-15.01 | V | P | - | V | - | 20261214-143352 pinned.jpg and verify_history.py --collection pinned confirmed the server flag and membership. |
| CHAT-15.02 | V | P | - | - | - | 20261214-143352 unpinned.jpg. The refreshed server list moved the conversation back to Recent. |
| CHAT-15.03 | V | P | - | V | - | 20261214-143352 archive.jpg and verify_history.py --collection archived confirmed archive membership and retained messages. |
| CHAT-15.04 | V | P | - | V | - | 20261214-143352 restore-menu.jpg, active.jpg and verify_history.py confirmed the conversation returned to normal history. |
| CHAT-15.05 | I | P | - | - | - | 20261214-143352 restore-menu.jpg shows a matching filter. Still needs a non-match check. |
| CHAT-23.04 | I | P | - | - | - | [iPhone chat actions](PLATFORMS.md#iphone-chat-actions-and-upload-recovery) handed raw Markdown to Apple's share sheet and pasted its Copy result. External destinations remain open. |
| RENDER-02.01 | V | P | - | - | - | [Code review](PLATFORMS.md#iphone-code-blocks) reopened a saved fenced Kotlin block in both appearances. |
| RENDER-02.02 | V | P | - | - | - | [Code review](PLATFORMS.md#iphone-code-blocks) pasted the block alone and retained the final line break. |
| RENDER-02.03 | V | P | - | - | - | [Code review](PLATFORMS.md#iphone-code-blocks) shows the Kotlin label above the code with its own copy control. |
| RENDER-02.04 | I | P | - | - | - | PhoneCode.kt uses the shared tokenizer. Verified Kotlin keywords visually. Other languages and large streaming blocks still need runtime checks. |
| MEDIA-01.01 | V | P | - | - | - | [Files import](PLATFORMS.md#iphone-files-import) selected two local documents using the system picker. |
| MEDIA-01.02 | V | P | - | V | - | [Files import](PLATFORMS.md#iphone-files-import) verified both distinct file IDs on the prompt and saved chat. |
| MEDIA-01.03 | V | P | - | V | - | [Files import](PLATFORMS.md#iphone-files-import) verified the original text of each document on Open WebUI. |
| MEDIA-01.04 | V | P | - | - | - | [Files import](PLATFORMS.md#iphone-files-import) shows upload percentage and per-file processing stage on the guest display. |
| MEDIA-01.05 | V | P | - | - | - | [Files import](PLATFORMS.md#iphone-files-import) cancelled at 74 percent. No attachment appeared locally or on the server. |
| MEDIA-01.06 | V | P | - | - | - | [Document reuse](PLATFORMS.md#iphone-document-reuse) removed the chip without clearing text, then added the same ID again. |
| MEDIA-01.07 | I | - | - | P | - | [Document reuse](PLATFORMS.md#iphone-document-reuse) reads the effective session at sign-in and before submission. Denied user live check pending. |
| MEDIA-02.02 | V | P | - | P | - | [iPhone Photos](PLATFORMS.md#iphone-photos) selected a PNG through the system picker, verified the downloaded bytes and cancelled a second selection. |
| MEDIA-02.03 | P | P | - | - | - | [Camera launch](PLATFORMS.md#iphone-chat-actions-and-upload-recovery) opened and cancelled in vphone. Physical capture and upload remain open. |
| MEDIA-02.04 | P | P | - | P | - | [iPhone Photos](PLATFORMS.md#iphone-photos) verified the saved user attachment and image input reaching a deterministic provider. Actual vision inference remains untested. |
| MEDIA-04.01 | V | P | - | V | - | [My files](PLATFORMS.md#iphone-account-files). Listed account files, narrowed by tag and compared the single result against a separate authenticated search. |
| MEDIA-04.02 | V | P | - | P | - | [My files](PLATFORMS.md#iphone-account-files). Compared the displayed text to the source fixture and server extraction. No binary preview credit. |
| MEDIA-04.03 | I | P | - | P | - | [Attachment export](PLATFORMS.md#iphone-attachment-export) matched the original bytes. Live generation remains open. |
| MEDIA-04.04 | V | P | - | V | - | [My files](PLATFORMS.md#iphone-account-files). The renamed file retained the same ID and extracted text on refresh. |
| MEDIA-04.05 | I | P | - | P | - | [Attachment export](PLATFORMS.md#iphone-attachment-export) handed a synthetic assistant image to Files via the system share sheet. Third-party recipients remain untested. |
| MEDIA-04.06 | V | P | - | V | - | [My files](PLATFORMS.md#iphone-account-files). Cancellation preserved the file. Confirmation removed the search result and the file by ID. |
