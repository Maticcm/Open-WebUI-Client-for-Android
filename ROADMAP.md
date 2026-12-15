# Road to V2

[Android Beta 2](https://github.com/Maticcm/OpenWebUI-Mobile/releases/tag/v2.0.0-beta.2) adds encrypted drafts, background replies, photo selection and voice controls. The [technical matrix](docs/NATIVE_FEATURE_PARITY.md) defines the acceptance criteria. The [ledger](docs/NATIVE_REQUIREMENTS.md) records the evidence for each check.

Development follows the [ten paired Android and iPhone phases](docs/DEVELOPMENT_PHASES.md). Connection and account access is the active phase.

## Parallel development

Android remains the release baseline. [Server background replies](docs/GOAL_PROGRESS.md#server-background-turns) passed a force-stop and two simultaneous chats on Open WebUI 0.14. See the [mobile feature inventory](docs/COMPETITIVE_INVENTORY.md) for additional goals outside the upstream counts. On iPhone, [reviewing concurrent edits](docs/PLATFORMS.md#iphone-conflict-review) now keeps the unsent draft in both themes. [Model choices and drafts](docs/PLATFORMS.md#iphone-editor-switching) survive chat switching within a session. The virtual iPhone can create, reopen, search, rename, pin, archive and restore conversations. [Code blocks and copying](docs/PLATFORMS.md#iphone-code-blocks) passed a Kotlin example in both themes. A [draft storage test](docs/PLATFORMS.md#iphone-draft-storage) passed across two virtual iPhone processes. Next verify HTTPS sign-in, Keychain and editor restoration on a signed device and protect interrupted saves. Attachments, appearance and voice remain open. See the [platform checklist](docs/PLATFORMS.md).

## Android chat options

Temporary conversations, [snapshot links](docs/GOAL_PROGRESS.md#android-snapshot-links), active-branch export, memory management and per-message options are in development builds. Next checks include search providers, interactive tool approvals and document-provider exports. See the [test record](docs/GOAL_PROGRESS.md#android-chat-options).

## Core beta priorities

The next milestone focuses on reliable sign-in, chat, attachments, voice and appearance. Advanced workspace, administration, collaboration and full upstream parity remain longer-term work. Counts distinguish implemented behavior from verified journeys.

<!-- core-metrics:start -->
**Core beta: 37/37 implemented; 36/37 verified.** This priority subset is distinct from the full parity inventory below.
<!-- core-metrics:end -->

<!-- core-checks:start -->
**Connection and sign-in**

- [x] Save server profile · CONNECT-01.01 · verified
- [x] Probe version · CONNECT-01.04 · verified
- [x] Explicit HTTP consent · CONNECT-01.05 · verified
- [x] Prevent cross-account draft reuse · CONNECT-01.08 · verified
- [x] Password sign-in · AUTH-01.01 · verified
- [x] Restore session · AUTH-01.02 · verified
- [x] Handle expired token · AUTH-01.03 · verified
- [x] OIDC sign-in · AUTH-03.02 · verified

**Reliable conversations**

- [x] Retrieve permitted catalog · MODEL-01.01 · verified
- [x] Select model · MODEL-01.02 · verified
- [x] Create saved conversation · CHAT-01.01 · verified
- [x] Reopen saved conversation · CHAT-01.02 · verified
- [x] Retain unsent text by chat · CHAT-01.03 · verified
- [ ] Recover after process death · CHAT-02.07 · implemented
- [x] Stream incremental text · CHAT-03.01 · verified
- [x] Detect truncated stream · CHAT-03.03 · verified
- [x] Cancel client stream · CHAT-04.01 · verified
- [x] Cancel backend task · CHAT-04.02 · verified
- [x] Full-text server search · CHAT-12.03 · verified
- [x] Rename conversation · CHAT-14.01 · verified
- [x] Delete conversation · CHAT-14.02 · verified

**Messages and attachments**

- [x] Paragraphs · RENDER-01.01 · verified
- [x] Headings · RENDER-01.02 · verified
- [x] Render fenced code · RENDER-02.01 · verified
- [x] Copy code · RENDER-02.02 · verified
- [x] Pick document · MEDIA-01.01 · verified
- [x] Upload document · MEDIA-01.03 · verified

**Voice and appearance**

- [x] Microphone capture · MEDIA-07.01 · verified
- [x] Submit transcription · MEDIA-07.03 · verified
- [x] Prevent cross-chat auto-send · MEDIA-07.10 · verified
- [x] Read aloud · MEDIA-08.03 · verified
- [x] Open standard call · MEDIA-08.11 · verified
- [x] Turn taking · MEDIA-08.13 · verified
- [x] Light theme · NATIVE-01.01 · verified
- [x] Dark theme · NATIVE-01.02 · verified
- [x] Select color palettes and preview · NATIVE-01.27 · verified
- [x] Customize accent and tint · NATIVE-01.28 · verified
<!-- core-checks:end -->

## Full parity inventory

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

Counts cover applicable acceptance checks. Test coverage counts checks linked to automated tests, not lines of code. Portability counts shared Kotlin implementations. Interactive MCP content and realtime voice verification remain blocked by the need for a native renderer and a realtime-enabled test server respectively.

## Milestones

- [x] Beta 1 readiness. Verify password onboarding, streaming, recovery and reopening server history on Android.
- [x] [Beta 2 upgrade](docs/GOAL_PROGRESS.md#android-beta-2). Preserve the Beta 1 session and chat history, send a follow-up, attach a document and check voice controls.
- [ ] Next betas. Expand authentication, attachment, voice and model coverage. Reproduce community reports on native Android.
- [ ] Feature-complete beta. Implement all applicable workflows and resolve blocked integrations.
- [ ] Release candidate. Verify every applicable check, audit accessibility and security, and rehearse signed updates.
- [ ] Stable V2. Resolve release blockers and independently verify the final build.

## Platform quality

- [ ] UI, UX and animations. Review light and dark states, interrupted transitions and reduced motion across all major screens.
- [ ] Performance. Measure cold launches, long-history scrolling and streaming frame times on physical devices.
- [ ] Accessibility. Exercise TalkBack, large fonts, keyboard navigation and switch access.
- [ ] Android support. Verify API 24 through current devices, tablets, rotation and audio routes.
- [ ] iOS and multiplatform support. Move reusable UI and state into shared code, build on macOS and verify on device before announcing support.

## Feature checklist

Checked items have verified functionality. The UI, motion, test and portability columns are assessed separately in the ledger. Expand a category to see individual checks.

<!-- checks:start -->
<details><summary>Server connections (7/11 verified)</summary>

- [x] Save server profile · CONNECT-01.01 · verified
- [x] Switch server · CONNECT-01.02 · verified
- [x] Remove server · CONNECT-01.03 · verified
- [x] Probe version · CONNECT-01.04 · verified
- [x] Explicit HTTP consent · CONNECT-01.05 · verified
- [x] Keep proxy prefix · CONNECT-01.06 · verified
- [ ] Bind encrypted tokens to server identity · CONNECT-01.07 · implemented
- [x] Prevent cross-account draft reuse · CONNECT-01.08 · verified
- [ ] Load authenticated config · CONNECT-02.01 · implemented
- [ ] Show instance branding · CONNECT-02.02 · partial
- [ ] Display server release notes · CONNECT-02.03 · implemented

</details>

<details><summary>Authentication (5/27 verified)</summary>

- [x] Password sign-in · AUTH-01.01 · verified
- [x] Restore session · AUTH-01.02 · verified
- [x] Handle expired token · AUTH-01.03 · verified
- [ ] Manual bearer token sign-in · AUTH-01.04 · implemented
- [ ] Authenticate using API key · AUTH-01.05 · partial
- [ ] Register · AUTH-02.01 · implemented
- [ ] Accept invitation · AUTH-02.02 · missing
- [ ] Show pending approval · AUTH-02.03 · implemented
- [ ] LDAP sign-in · AUTH-03.01 · implemented
- [x] OIDC sign-in · AUTH-03.02 · verified
- [ ] OAuth account sign-in · AUTH-03.03 · missing
- [ ] Trusted reverse-proxy identity · AUTH-03.04 · missing
- [ ] SAML federation · AUTH-03.05 · missing
- [ ] External gateway return to app · AUTH-03.06 · missing
- [ ] Recognize MFA challenge · AUTH-04.01 · implemented
- [ ] Complete challenge · AUTH-04.02 · implemented
- [ ] Enroll factor · AUTH-04.03 · implemented
- [ ] Recover account · AUTH-04.04 · implemented
- [ ] Replace factor · AUTH-04.05 · implemented
- [ ] Clear local login · AUTH-05.01 · implemented
- [ ] End remote session · AUTH-05.02 · partial
- [ ] List active sessions · AUTH-05.03 · implemented
- [ ] Revoke another session · AUTH-05.04 · implemented
- [ ] Approve new session · AUTH-05.05 · missing
- [ ] Refresh identity grants · AUTH-06.01 · partial
- [x] Handle access change event · AUTH-06.02 · verified
- [ ] Distinguish blocked model from unavailable provider · AUTH-06.03 · implemented

</details>

<details><summary>Core chat and conversation management (42/102 verified)</summary>

- [x] Create saved conversation · CHAT-01.01 · verified
- [x] Reopen saved conversation · CHAT-01.02 · verified
- [x] Retain unsent text by chat · CHAT-01.03 · verified
- [x] Retain attachments by chat · CHAT-01.04 · verified
- [x] Retain model selection by chat · CHAT-01.05 · verified
- [ ] Restore scroll position · CHAT-01.06 · partial
- [x] Manually refresh catalog · CHAT-02.01 · verified
- [x] Page through long histories · CHAT-02.02 · verified
- [x] Read offline copy · CHAT-02.03 · verified
- [x] Retry after reconnect · CHAT-02.04 · verified
- [ ] Cross-device invalidation · CHAT-02.05 · partial
- [x] Reconcile concurrent edits · CHAT-02.06 · verified
- [ ] Recover after process death · CHAT-02.07 · implemented
- [x] Stream incremental text · CHAT-03.01 · verified
- [ ] Handle nonstreamed reply · CHAT-03.02 · implemented
- [x] Detect truncated stream · CHAT-03.03 · verified
- [ ] Reconnect incomplete reply · CHAT-03.04 · partial
- [ ] Deduplicate socket events · CHAT-03.05 · partial
- [x] Handle socket completion · CHAT-03.06 · verified
- [x] Cancel client stream · CHAT-04.01 · verified
- [x] Cancel backend task · CHAT-04.02 · verified
- [ ] Cancel background run · CHAT-04.03 · implemented
- [ ] List unfinished tasks · CHAT-05.01 · implemented
- [ ] Rejoin active generation · CHAT-05.02 · implemented
- [ ] Restore unfinished messages · CHAT-05.03 · implemented
- [x] Queue turn · CHAT-06.01 · verified
- [x] Reorder queue · CHAT-06.02 · verified
- [ ] Retry pending turn · CHAT-06.03 · partial
- [x] Remove queued turn · CHAT-06.04 · verified
- [x] Edit user text · CHAT-07.01 · verified
- [x] Edit assistant text · CHAT-07.02 · verified
- [ ] Delete message · CHAT-07.03 · partial
- [ ] Regenerate response · CHAT-08.01 · implemented
- [ ] Retry failed turn · CHAT-08.02 · implemented
- [ ] Continue response · CHAT-08.03 · missing
- [x] Open active path · CHAT-09.01 · verified
- [ ] Preserve sibling nodes on save · CHAT-09.02 · partial
- [x] Navigate alternatives · CHAT-09.03 · verified
- [x] Persist alternative choice · CHAT-09.04 · verified
- [x] Fork through selected message · CHAT-09.05 · verified
- [ ] Parallel models · CHAT-10.01 · missing
- [ ] Repeat identical model in different slots · CHAT-10.02 · missing
- [ ] Compare responses · CHAT-10.03 · missing
- [ ] Merge responses · CHAT-10.04 · missing
- [x] Start temporary conversation · CHAT-11.01 · verified
- [ ] Recover temporary generation · CHAT-11.02 · missing
- [ ] Prevent temporary memory writes · CHAT-11.03 · implemented
- [ ] Prevent temporary memory retrieval · CHAT-11.04 · implemented
- [x] Filter loaded chat titles · CHAT-12.01 · verified
- [ ] Match by folder name · CHAT-12.02 · implemented
- [x] Full-text server search · CHAT-12.03 · verified
- [x] Matching snippets · CHAT-12.04 · verified
- [ ] Generate title using task model · CHAT-13.01 · implemented
- [ ] Generate tags · CHAT-13.02 · missing
- [x] Rename conversation · CHAT-14.01 · verified
- [x] Delete conversation · CHAT-14.02 · verified
- [x] Pin chat · CHAT-15.01 · verified
- [x] Unpin chat · CHAT-15.02 · verified
- [x] Archive chat · CHAT-15.03 · verified
- [x] Restore archived chat · CHAT-15.04 · verified
- [x] Search loaded archive · CHAT-15.05 · verified
- [x] Mark read · CHAT-15.06 · verified
- [x] Mark unread · CHAT-15.07 · verified
- [ ] Archive all · CHAT-15.08 · missing
- [ ] Unarchive all · CHAT-15.09 · missing
- [x] Duplicate conversation · CHAT-16.01 · verified
- [x] Publish snapshot · CHAT-16.02 · verified
- [x] Copy shared link · CHAT-16.03 · verified
- [ ] Open shared link · CHAT-16.04 · partial
- [x] Revoke snapshot · CHAT-16.05 · verified
- [ ] Update sharing ACL · CHAT-16.06 · partial
- [ ] Open comments · CHAT-17.01 · missing
- [ ] Add comment · CHAT-17.02 · missing
- [ ] Reply to comment · CHAT-17.03 · missing
- [ ] React to comment · CHAT-17.04 · missing
- [ ] Mention user · CHAT-17.05 · missing
- [ ] Import conversation history · CHAT-18.01 · missing
- [ ] Export history JSON · CHAT-18.02 · missing
- [ ] Export Markdown · CHAT-18.03 · implemented
- [ ] Export plain text · CHAT-18.04 · implemented
- [ ] Assign tag · CHAT-19.01 · missing
- [ ] Remove tag · CHAT-19.02 · missing
- [ ] Change tag color · CHAT-19.03 · missing
- [x] Move chat to folder · CHAT-19.04 · verified
- [ ] Remove chat from folder · CHAT-19.05 · implemented
- [ ] Insert local starter prompt · CHAT-20.01 · implemented
- [ ] Server suggestions · CHAT-20.02 · missing
- [ ] Follow-up chips · CHAT-20.03 · missing
- [ ] Prompt autocomplete · CHAT-20.04 · missing
- [ ] Slash commands · CHAT-20.05 · missing
- [ ] Rate response · CHAT-21.01 · missing
- [ ] Submit feedback · CHAT-21.02 · missing
- [ ] Read response metadata · CHAT-21.03 · missing
- [ ] Read token usage · CHAT-21.04 · missing
- [ ] Export chat statistics · CHAT-21.05 · missing
- [ ] Set chat parameters · CHAT-22.01 · missing
- [ ] Compact context · CHAT-22.02 · missing
- [ ] Edit structured output · CHAT-22.03 · missing
- [ ] Open chat deep link · CHAT-23.01 · missing
- [ ] Parse setup URL options · CHAT-23.02 · missing
- [ ] Receive shared text · CHAT-23.03 · implemented
- [ ] Share reply text · CHAT-23.04 · implemented

</details>

<details><summary>Models and inference controls (3/38 verified)</summary>

- [x] Retrieve permitted catalog · MODEL-01.01 · verified
- [x] Select model · MODEL-01.02 · verified
- [x] Search catalog · MODEL-01.03 · verified
- [ ] Show description · MODEL-02.01 · implemented
- [ ] Detect vision capability · MODEL-02.02 · implemented
- [ ] Detect document capability · MODEL-02.03 · implemented
- [ ] Show model icon · MODEL-02.04 · missing
- [ ] Filter model tags · MODEL-02.05 · missing
- [ ] Favorite model · MODEL-03.01 · missing
- [ ] List recent models · MODEL-03.02 · missing
- [ ] Choose local server default · MODEL-03.03 · implemented
- [ ] Sync web default · MODEL-03.04 · missing
- [ ] Create custom model · MODEL-04.01 · missing
- [ ] Edit custom model · MODEL-04.02 · missing
- [ ] Duplicate model · MODEL-04.03 · missing
- [ ] Delete model · MODEL-04.04 · missing
- [ ] Edit access · MODEL-04.05 · missing
- [ ] Save preset · MODEL-04.06 · missing
- [ ] System prompt · MODEL-05.01 · missing
- [ ] Temperature · MODEL-05.02 · implemented
- [ ] Top P · MODEL-05.03 · implemented
- [ ] Top K · MODEL-05.04 · missing
- [ ] Context window · MODEL-05.05 · missing
- [ ] Maximum tokens · MODEL-05.06 · implemented
- [ ] Reasoning effort · MODEL-05.07 · missing
- [ ] Router model selection · MODEL-05.08 · missing
- [ ] Variable precedence · MODEL-05.09 · missing
- [ ] Stop sequences · MODEL-05.10 · missing
- [ ] Seed · MODEL-05.11 · implemented
- [ ] Bind knowledge · MODEL-06.01 · missing
- [ ] Bind tools · MODEL-06.02 · missing
- [ ] Bind skills · MODEL-06.03 · missing
- [ ] Model-specific suggestions · MODEL-06.04 · missing
- [ ] Model-specific attachments · MODEL-06.05 · missing
- [ ] Import model · MODEL-07.01 · missing
- [ ] Export model · MODEL-07.02 · missing
- [ ] List versions · MODEL-07.03 · missing
- [ ] Restore version · MODEL-07.04 · missing

</details>

<details><summary>Workspace, knowledge management, tools and functions (6/60 verified)</summary>

- [ ] Workspace landing · WORK-01.01 · missing
- [ ] List visible resources · WORK-01.02 · missing
- [ ] Search resources · WORK-01.03 · missing
- [ ] Filter by owner · WORK-01.04 · missing
- [ ] Select access grants · WORK-01.05 · missing
- [ ] List knowledge bases · WORK-02.01 · missing
- [ ] Create knowledge base · WORK-02.02 · missing
- [ ] Edit knowledge base · WORK-02.03 · missing
- [ ] Delete knowledge base · WORK-02.04 · missing
- [ ] Add knowledge file · WORK-02.05 · missing
- [ ] Remove knowledge file · WORK-02.06 · missing
- [ ] Show indexing status · WORK-02.07 · missing
- [ ] Move knowledge file · WORK-02.08 · missing
- [ ] Manage directories · WORK-02.09 · missing
- [ ] Edit knowledge visibility · WORK-02.10 · missing
- [ ] Import knowledge · WORK-03.01 · missing
- [ ] Export knowledge · WORK-03.02 · missing
- [ ] Reindex knowledge · WORK-03.03 · missing
- [ ] External store lookup · WORK-03.04 · missing
- [x] List prompts · WORK-04.01 · verified
- [x] Create prompt · WORK-04.02 · verified
- [x] Edit prompt · WORK-04.03 · verified
- [x] Delete prompt · WORK-04.04 · verified
- [ ] Fill prompt variables · WORK-04.05 · missing
- [x] Search prompts · WORK-04.06 · verified
- [x] Tag prompt · WORK-04.07 · verified
- [ ] Share prompt · WORK-04.08 · missing
- [ ] Restore prompt version · WORK-04.09 · missing
- [ ] Import prompt · WORK-04.10 · partial
- [ ] Export prompt · WORK-04.11 · implemented
- [ ] Clone prompt · WORK-04.12 · partial
- [ ] List skills · WORK-05.01 · missing
- [ ] Create skill · WORK-05.02 · missing
- [ ] Edit skill · WORK-05.03 · missing
- [ ] Delete skill · WORK-05.04 · missing
- [ ] Attach skill files · WORK-05.05 · missing
- [ ] Clone skill · WORK-05.06 · missing
- [ ] Preview import · WORK-05.07 · missing
- [ ] Export skill · WORK-05.08 · missing
- [ ] Diff versions · WORK-05.09 · missing
- [ ] Restore skill · WORK-05.10 · missing
- [ ] Edit visibility · WORK-05.11 · missing
- [ ] List tools · WORK-06.01 · missing
- [ ] Create tool · WORK-06.02 · missing
- [ ] Edit tool · WORK-06.03 · missing
- [ ] Delete tool · WORK-06.04 · missing
- [ ] View revisions · WORK-06.05 · missing
- [ ] Edit tool valves · WORK-06.06 · missing
- [ ] Grant tool access · WORK-06.07 · missing
- [ ] Import tool · WORK-06.08 · missing
- [ ] Export tool · WORK-06.09 · missing
- [ ] List functions · WORK-07.01 · missing
- [ ] Create function · WORK-07.02 · missing
- [ ] Edit function · WORK-07.03 · missing
- [ ] Delete function · WORK-07.04 · missing
- [ ] Enable function · WORK-07.05 · missing
- [ ] Set global · WORK-07.06 · missing
- [ ] Import function · WORK-07.07 · missing
- [ ] Export function · WORK-07.08 · missing
- [ ] Edit function valves · WORK-07.09 · missing

</details>

<details><summary>Message rendering and citations (12/49 verified)</summary>

- [x] Paragraphs · RENDER-01.01 · verified
- [x] Headings · RENDER-01.02 · verified
- [ ] Lists · RENDER-01.03 · implemented
- [x] Bold text · RENDER-01.04 · verified
- [ ] Inline code · RENDER-01.05 · implemented
- [ ] Horizontal tables · RENDER-01.06 · implemented
- [ ] Streaming Markdown · RENDER-01.07 · partial
- [ ] Nested Markdown · RENDER-01.08 · missing
- [x] GFM checkboxes read-only · RENDER-01.09 · verified
- [x] Strikethrough · RENDER-01.10 · verified
- [x] Table alignment · RENDER-01.11 · verified
- [x] Escaped table pipes · RENDER-01.12 · verified
- [ ] Hard line breaks · RENDER-01.13 · implemented
- [ ] Long reply performance · RENDER-01.14 · missing
- [x] Render fenced code · RENDER-02.01 · verified
- [x] Copy code · RENDER-02.02 · verified
- [x] Show language · RENDER-02.03 · verified
- [ ] Syntax highlighting · RENDER-02.04 · partial
- [x] Save code file · RENDER-02.05 · verified
- [x] Variable length fences · RENDER-02.06 · verified
- [ ] LaTeX · RENDER-03.01 · missing
- [ ] Mermaid diagrams · RENDER-03.02 · missing
- [ ] Diff view · RENDER-03.03 · missing
- [ ] Display response image · RENDER-04.01 · missing
- [ ] Browse gallery · RENDER-04.02 · missing
- [ ] Lightbox zoom · RENDER-04.03 · missing
- [ ] Play audio · RENDER-04.04 · missing
- [ ] Play video · RENDER-04.05 · missing
- [ ] Show source excerpts · RENDER-05.01 · implemented
- [ ] Open safe web citation · RENDER-05.02 · implemented
- [ ] Preview source file · RENDER-05.03 · missing
- [ ] Inline citation references · RENDER-05.04 · missing
- [ ] Expand reasoning · RENDER-06.01 · implemented
- [ ] Stream reasoning · RENDER-06.02 · implemented
- [ ] Render nested typed output · RENDER-06.03 · missing
- [ ] Show tool invocation · RENDER-07.01 · missing
- [ ] Show tool result · RENDER-07.02 · missing
- [ ] Show execution errors · RENDER-07.03 · missing
- [ ] Render code result · RENDER-07.04 · missing
- [ ] Show compaction · RENDER-07.05 · missing
- [ ] Native chart · RENDER-08.01 · missing
- [ ] Interactive visualization · RENDER-08.02 · missing
- [ ] Inert artifact preview · RENDER-09.01 · missing
- [ ] Native artifact actions · RENDER-09.02 · missing
- [ ] MCP app interaction · RENDER-09.03 · blocked
- [ ] Render agent progress · RENDER-10.01 · missing
- [ ] Render subagent result · RENDER-10.02 · missing
- [ ] Show timer · RENDER-10.03 · missing
- [ ] Show structured checklist · RENDER-10.04 · missing

</details>

<details><summary>Attachments, multimodal input, voice and audio (25/66 verified)</summary>

- [x] Pick document · MEDIA-01.01 · verified
- [x] Attach multiple files · MEDIA-01.02 · verified
- [x] Upload document · MEDIA-01.03 · verified
- [ ] Show upload stage · MEDIA-01.04 · implemented
- [ ] Cancel upload · MEDIA-01.05 · implemented
- [x] Remove draft attachment · MEDIA-01.06 · verified
- [ ] Check effective upload permission · MEDIA-01.07 · implemented
- [ ] Choose raster from documents · MEDIA-02.01 · implemented
- [x] Dedicated photo picker · MEDIA-02.02 · verified
- [ ] Camera capture · MEDIA-02.03 · partial
- [ ] Submit vision input · MEDIA-02.04 · partial
- [ ] Audio understanding · MEDIA-02.05 · missing
- [x] Poll processing · MEDIA-03.01 · verified
- [x] Retrieve uploaded document context · MEDIA-03.02 · verified
- [ ] Ingest webpage · MEDIA-03.03 · missing
- [ ] External storage selection · MEDIA-03.04 · missing
- [x] List files · MEDIA-04.01 · verified
- [x] Preview document · MEDIA-04.02 · verified
- [ ] Download generated file · MEDIA-04.03 · implemented
- [x] Rename file · MEDIA-04.04 · verified
- [ ] Share generated file · MEDIA-04.05 · implemented
- [x] Delete server file · MEDIA-04.06 · verified
- [ ] Generate image · MEDIA-05.01 · missing
- [ ] Edit image · MEDIA-05.02 · missing
- [ ] Select image provider model · MEDIA-05.03 · missing
- [ ] Generate video · MEDIA-06.01 · missing
- [x] Microphone capture · MEDIA-07.01 · verified
- [x] Reactive input waveform · MEDIA-07.02 · verified
- [x] Submit transcription · MEDIA-07.03 · verified
- [x] Cancel dictation · MEDIA-07.04 · verified
- [x] Edit transcription · MEDIA-07.05 · verified
- [ ] Automatic language choice · MEDIA-07.06 · implemented
- [ ] Manual language choice · MEDIA-07.07 · implemented
- [ ] Auto-send voice · MEDIA-07.08 · implemented
- [ ] Attach recorded audio · MEDIA-07.09 · implemented
- [x] Prevent cross-chat auto-send · MEDIA-07.10 · verified
- [ ] Request server speech · MEDIA-08.01 · implemented
- [ ] Android speech synthesis · MEDIA-08.02 · implemented
- [x] Read aloud · MEDIA-08.03 · verified
- [x] Pause playback · MEDIA-08.04 · verified
- [x] Resume playback · MEDIA-08.05 · verified
- [x] Stop playback · MEDIA-08.06 · verified
- [ ] Automatic playback · MEDIA-08.07 · implemented
- [ ] Choose voice · MEDIA-08.08 · implemented
- [ ] Change speed · MEDIA-08.09 · implemented
- [ ] Play available sentences · MEDIA-08.10 · implemented
- [x] Open standard call · MEDIA-08.11 · verified
- [ ] Voice activity detection · MEDIA-08.12 · implemented
- [x] Turn taking · MEDIA-08.13 · verified
- [ ] Interrupt assistant · MEDIA-08.14 · partial
- [ ] Realtime bridge · MEDIA-08.15 · blocked
- [x] Call transcript · MEDIA-08.16 · verified
- [x] Mute microphone · MEDIA-08.17 · verified
- [ ] Select audio route · MEDIA-08.18 · implemented
- [ ] Bluetooth routing · MEDIA-08.19 · partial
- [ ] Echo cancellation · MEDIA-08.20 · partial
- [ ] Noise suppression · MEDIA-08.21 · partial
- [ ] Audio focus · MEDIA-08.22 · implemented
- [ ] Handle audio interruptions · MEDIA-08.23 · partial
- [ ] Share camera · MEDIA-08.24 · missing
- [ ] Share screen · MEDIA-08.25 · missing
- [ ] Save voice turn · MEDIA-08.26 · implemented
- [ ] Audio preferences · MEDIA-08.27 · implemented
- [ ] Silence threshold · MEDIA-08.28 · implemented
- [ ] Recover realtime session · MEDIA-08.29 · missing
- [ ] Delegate agent call · MEDIA-08.30 · missing

</details>

<details><summary>Web search, RAG, MCP and tool execution (1/39 verified)</summary>

- [ ] Select chat tools · EXT-01.01 · implemented
- [ ] Choose built-in categories · EXT-01.02 · missing
- [ ] Enable skills · EXT-01.03 · missing
- [ ] Request web search · EXT-02.01 · implemented
- [ ] Show search progress · EXT-02.02 · missing
- [ ] Render search results · EXT-02.03 · missing
- [ ] Open web search sources · EXT-02.04 · missing
- [x] Attach knowledge base · EXT-03.01 · verified
- [ ] Invoke memory tool · EXT-03.02 · missing
- [ ] Connect MCP · EXT-04.01 · missing
- [ ] Connect OpenAPI · EXT-04.02 · missing
- [ ] Discover tool schemas · EXT-04.03 · missing
- [ ] Handle tool credentials · EXT-04.04 · missing
- [ ] Invoke function · EXT-05.01 · missing
- [ ] Run pipe · EXT-05.02 · missing
- [ ] Apply filter · EXT-05.03 · missing
- [ ] Invoke action · EXT-05.04 · missing
- [ ] Show permission request · EXT-06.01 · missing
- [ ] Send approval · EXT-06.02 · missing
- [ ] Send denial · EXT-06.03 · missing
- [ ] Render dynamic form · EXT-06.04 · missing
- [ ] Return elicited input · EXT-06.05 · missing
- [ ] Track tool progress · EXT-06.06 · missing
- [ ] Show tool notification · EXT-06.07 · missing
- [ ] Run isolated server interpreter · EXT-07.01 · missing
- [ ] Download interpreter output · EXT-07.02 · missing
- [ ] Update task list · EXT-08.01 · missing
- [ ] Set timer · EXT-08.02 · missing
- [ ] Track subagents · EXT-08.03 · missing
- [ ] Monitor background agent · EXT-08.04 · missing
- [ ] Choose terminal machine · EXT-09.01 · missing
- [ ] Read terminal output · EXT-09.02 · missing
- [ ] Browse machine files · EXT-09.03 · missing
- [ ] Attach project workspace · EXT-09.04 · missing
- [ ] Schedule automation · EXT-10.01 · missing
- [ ] Run now · EXT-10.02 · missing
- [ ] Configure destinations · EXT-10.03 · missing
- [ ] Edit triggers · EXT-10.04 · missing
- [ ] Inspect run history · EXT-10.05 · missing

</details>

<details><summary>Productivity and collaboration (4/81 verified)</summary>

- [x] List folders · ORG-01.01 · verified
- [x] Create root folder · ORG-01.02 · verified
- [ ] Create nested folder · ORG-01.03 · implemented
- [x] Expand folder · ORG-01.04 · verified
- [x] Collapse folder · ORG-01.05 · verified
- [ ] Rename folder · ORG-01.06 · missing
- [ ] Move folder · ORG-01.07 · missing
- [ ] Delete folder · ORG-01.08 · missing
- [ ] Sort loaded titles · ORG-01.09 · implemented
- [ ] Group by local date · ORG-01.10 · implemented
- [ ] Share folder · ORG-02.01 · missing
- [ ] Assign folder labels · ORG-02.02 · missing
- [ ] Switch board view · ORG-02.03 · missing
- [ ] List folder notes · ORG-02.04 · missing
- [ ] Manage folder automations · ORG-02.05 · missing
- [ ] Choose folder model · ORG-03.01 · missing
- [ ] Folder instructions · ORG-03.02 · missing
- [ ] Folder knowledge · ORG-03.03 · missing
- [ ] Project preferences · ORG-03.04 · missing
- [ ] List notes · ORG-04.01 · missing
- [ ] Create note · ORG-04.02 · missing
- [ ] Rich-text edit · ORG-04.03 · missing
- [ ] AI-assisted edit · ORG-04.04 · missing
- [ ] Delete note · ORG-04.05 · missing
- [ ] Search notes · ORG-04.06 · missing
- [ ] Pin note · ORG-04.07 · missing
- [ ] Tag note · ORG-04.08 · missing
- [ ] Manage pages · ORG-04.09 · missing
- [ ] Link conversation · ORG-04.10 · missing
- [ ] Import note · ORG-04.11 · missing
- [ ] Export note · ORG-04.12 · missing
- [ ] Share note · ORG-04.13 · missing
- [ ] Concurrent note editing · ORG-05.01 · missing
- [ ] Note presence · ORG-05.02 · missing
- [ ] Note comments · ORG-05.03 · missing
- [ ] Create project task · ORG-06.01 · missing
- [ ] Assign task · ORG-06.02 · missing
- [ ] Read task history · ORG-06.03 · missing
- [ ] Change task status · ORG-06.04 · missing
- [ ] Link project chat · ORG-06.05 · missing
- [ ] Create event · ORG-07.01 · missing
- [ ] Edit event · ORG-07.02 · missing
- [ ] Delete event · ORG-07.03 · missing
- [ ] Find event · ORG-07.04 · missing
- [ ] RSVP · ORG-07.05 · missing
- [ ] Share calendar · ORG-07.06 · missing
- [ ] Subscribe calendar · ORG-08.01 · missing
- [ ] CalDAV connection · ORG-08.02 · missing
- [ ] Import ICS · ORG-08.03 · missing
- [ ] Publish ICS · ORG-08.04 · missing
- [ ] Calendar sync · ORG-08.05 · missing
- [ ] Read inbox · ORG-09.01 · missing
- [ ] Show unread count · ORG-09.02 · missing
- [ ] Manage notification preferences · ORG-09.03 · missing
- [ ] Configure delivery target · ORG-09.04 · missing
- [ ] List channels · ORG-10.01 · missing
- [ ] Send direct message · ORG-10.02 · missing
- [ ] Invite member · ORG-10.03 · missing
- [ ] Mute channel · ORG-10.04 · missing
- [ ] Manage membership · ORG-10.05 · missing
- [ ] Send channel message · ORG-11.01 · missing
- [ ] Open thread · ORG-11.02 · missing
- [ ] React · ORG-11.03 · missing
- [ ] Pin message · ORG-11.04 · missing
- [ ] Mention channel member · ORG-11.05 · missing
- [ ] Channel webhook · ORG-11.06 · missing
- [ ] Invoke channel model · ORG-11.07 · missing
- [ ] Encrypted channel access · ORG-12.01 · missing
- [ ] Create team · ORG-13.01 · missing
- [ ] Find team · ORG-13.02 · missing
- [ ] Set team role · ORG-13.03 · missing
- [ ] Create subteam · ORG-13.04 · missing
- [ ] Archive team · ORG-13.05 · missing
- [ ] Share workspace resource · ORG-14.01 · missing
- [ ] Pin for team · ORG-14.02 · missing
- [ ] Change team visibility · ORG-14.03 · missing
- [ ] Home dashboard · ORG-15.01 · missing
- [ ] Read activity · ORG-15.02 · missing
- [ ] Cross-resource search · ORG-15.03 · missing
- [ ] Open playground · ORG-15.04 · missing
- [ ] Experiment with model · ORG-15.05 · missing

</details>

<details><summary>Accounts, memory and personalization (4/31 verified)</summary>

- [ ] Edit display name · ACCT-01.01 · missing
- [ ] Upload profile photo · ACCT-01.02 · missing
- [ ] Set timezone · ACCT-01.03 · missing
- [ ] Update status · ACCT-01.04 · missing
- [ ] Change banner · ACCT-01.05 · missing
- [ ] Change password · ACCT-02.01 · implemented
- [ ] Link OAuth account · ACCT-02.02 · missing
- [ ] Unlink OAuth account · ACCT-02.03 · missing
- [ ] Sync user settings · ACCT-03.01 · missing
- [ ] Set custom instructions · ACCT-03.02 · missing
- [ ] Edit variables · ACCT-03.03 · missing
- [ ] Set personalization defaults · ACCT-03.04 · missing
- [ ] Select locale · ACCT-03.05 · missing
- [ ] Personalized suggestions · ACCT-03.06 · missing
- [ ] Enable persistent memory · ACCT-04.01 · missing
- [x] View memories · ACCT-04.02 · verified
- [x] Create memory · ACCT-04.03 · verified
- [x] Edit memory · ACCT-04.04 · verified
- [x] Delete memory · ACCT-04.05 · verified
- [ ] Search memory · ACCT-04.06 · partial
- [ ] Reset memory · ACCT-04.07 · missing
- [ ] Export memory · ACCT-04.08 · missing
- [ ] Sync memory · ACCT-04.09 · missing
- [ ] Delete all conversations · ACCT-05.01 · missing
- [ ] Read user usage · ACCT-05.02 · missing
- [ ] List API keys · ACCT-06.01 · implemented
- [ ] Create API key · ACCT-06.02 · implemented
- [ ] Delete API key · ACCT-06.03 · implemented
- [ ] Authorize external app · ACCT-07.01 · missing
- [ ] List connected apps · ACCT-07.02 · missing
- [ ] Revoke authorization · ACCT-07.03 · missing

</details>

<details><summary>Native integrations (13/37 verified)</summary>

- [x] Light theme · NATIVE-01.01 · verified
- [x] Dark theme · NATIVE-01.02 · verified
- [ ] Follow system theme · NATIVE-01.03 · implemented
- [x] Application font · NATIVE-01.04 · verified
- [x] Independent chat font · NATIVE-01.05 · verified
- [x] Code font · NATIVE-01.06 · verified
- [x] Chat text size · NATIVE-01.07 · verified
- [x] Line spacing · NATIVE-01.08 · verified
- [x] Live typography preview · NATIVE-01.09 · verified
- [x] Reset typography · NATIVE-01.10 · verified
- [x] Offline fonts · NATIVE-01.11 · verified
- [ ] Font notices · NATIVE-01.12 · implemented
- [ ] Android text scaling · NATIVE-01.13 · implemented
- [ ] Compact spacing · NATIVE-01.14 · implemented
- [ ] Composer animation preference · NATIVE-01.15 · implemented
- [ ] Hide keyboard after send · NATIVE-01.16 · implemented
- [ ] Adaptive sidebar · NATIVE-01.17 · implemented
- [x] Gesture dismissal · NATIVE-01.18 · verified
- [ ] Search restoration · NATIVE-01.19 · implemented
- [ ] Predictive back · NATIVE-01.20 · implemented
- [ ] Code display preferences · NATIVE-01.21 · missing
- [ ] Accessibility preferences · NATIVE-01.22 · missing
- [ ] Cache management · NATIVE-01.23 · missing
- [ ] Diagnostics · NATIVE-01.24 · missing
- [ ] About screen · NATIVE-01.25 · partial
- [ ] Choose startup suggestions · NATIVE-01.26 · implemented
- [x] Select color palettes and preview · NATIVE-01.27 · verified
- [x] Customize accent and tint · NATIVE-01.28 · verified
- [ ] System dynamic colors · NATIVE-01.29 · implemented
- [ ] Android notifications · NATIVE-02.01 · missing
- [ ] Widget · NATIVE-02.02 · missing
- [ ] Quick Settings tile · NATIVE-02.03 · missing
- [ ] App shortcut · NATIVE-02.04 · missing
- [ ] Biometric protection · NATIVE-02.05 · missing
- [ ] Assistant role · NATIVE-02.06 · missing
- [ ] Check client updates · NATIVE-02.07 · missing
- [ ] Tasker action · NATIVE-02.08 · missing

</details>

<details><summary>Administration (0/91 verified)</summary>

- [ ] Search users · ADMIN-01.01 · missing
- [ ] Add user · ADMIN-01.02 · missing
- [ ] Invite user · ADMIN-01.03 · missing
- [ ] Preview user · ADMIN-01.04 · missing
- [ ] Assign role · ADMIN-01.05 · missing
- [ ] Approve registration · ADMIN-01.06 · missing
- [ ] Archive user · ADMIN-01.07 · missing
- [ ] Remove user · ADMIN-01.08 · missing
- [ ] Create group · ADMIN-02.01 · missing
- [ ] Edit group · ADMIN-02.02 · missing
- [ ] Delete group · ADMIN-02.03 · missing
- [ ] Assign member · ADMIN-02.04 · missing
- [ ] Set default permissions · ADMIN-02.05 · missing
- [ ] Set user grants · ADMIN-02.06 · missing
- [ ] Preview effective grants · ADMIN-02.07 · missing
- [ ] Revoke user sessions · ADMIN-03.01 · missing
- [ ] Rotate user API key · ADMIN-03.02 · missing
- [ ] Revoke user API key · ADMIN-03.03 · missing
- [ ] Registration policy · ADMIN-04.01 · missing
- [ ] Default role · ADMIN-04.02 · missing
- [ ] LDAP policy · ADMIN-04.03 · missing
- [ ] SSO policy · ADMIN-04.04 · missing
- [ ] SCIM policy · ADMIN-04.05 · missing
- [ ] MFA policy · ADMIN-04.06 · missing
- [ ] Session policy · ADMIN-04.07 · missing
- [ ] Enable model · ADMIN-05.01 · missing
- [ ] Set global default · ADMIN-05.02 · missing
- [ ] Configure router · ADMIN-05.03 · missing
- [ ] Configure task model · ADMIN-05.04 · missing
- [ ] Add provider · ADMIN-06.01 · missing
- [ ] Verify connection · ADMIN-06.02 · missing
- [ ] Discover models · ADMIN-06.03 · missing
- [ ] Download model · ADMIN-06.04 · missing
- [ ] Load model · ADMIN-06.05 · missing
- [ ] Unload model · ADMIN-06.06 · missing
- [ ] Sync models · ADMIN-06.07 · missing
- [ ] Extraction settings · ADMIN-07.01 · missing
- [ ] Embedding settings · ADMIN-07.02 · missing
- [ ] Retrieval settings · ADMIN-07.03 · missing
- [ ] Rebuild index · ADMIN-07.04 · missing
- [ ] Web search policy · ADMIN-07.05 · missing
- [ ] Reset document store · ADMIN-07.06 · missing
- [ ] Add external store · ADMIN-08.01 · missing
- [ ] Edit external store · ADMIN-08.02 · missing
- [ ] Verify external store · ADMIN-08.03 · missing
- [ ] Map sources · ADMIN-08.04 · missing
- [ ] Delete external store · ADMIN-08.05 · missing
- [ ] Configure speech engine · ADMIN-09.01 · missing
- [ ] Set default voice · ADMIN-09.02 · missing
- [ ] Configure transcription engine · ADMIN-09.03 · missing
- [ ] Image provider · ADMIN-10.01 · missing
- [ ] Video provider · ADMIN-10.02 · missing
- [ ] Default generation model · ADMIN-10.03 · missing
- [ ] Verify generation provider · ADMIN-10.04 · missing
- [ ] Tool server settings · ADMIN-11.01 · missing
- [ ] Terminal settings · ADMIN-11.02 · missing
- [ ] Configure code interpreter · ADMIN-11.03 · missing
- [ ] Configure subagents · ADMIN-11.04 · missing
- [ ] Configure pipelines · ADMIN-12.01 · missing
- [ ] Global filters · ADMIN-12.02 · missing
- [ ] Global actions · ADMIN-12.03 · missing
- [ ] Function schema validation · ADMIN-12.04 · missing
- [ ] Instance defaults · ADMIN-13.01 · missing
- [ ] Translation options · ADMIN-13.02 · missing
- [ ] Announcements · ADMIN-13.03 · missing
- [ ] Interface visibility · ADMIN-13.04 · missing
- [ ] Feature flags · ADMIN-13.05 · missing
- [ ] Admin version info · ADMIN-13.06 · missing
- [ ] Inspect event catalog · ADMIN-14.01 · missing
- [ ] Add webhook · ADMIN-14.02 · missing
- [ ] Edit webhook · ADMIN-14.03 · missing
- [ ] Delete webhook · ADMIN-14.04 · missing
- [ ] Set outbound event filters · ADMIN-14.05 · missing
- [ ] Export configuration · ADMIN-15.01 · missing
- [ ] Import configuration · ADMIN-15.02 · missing
- [ ] Database maintenance · ADMIN-15.03 · missing
- [ ] Data export · ADMIN-15.04 · missing
- [ ] Data import · ADMIN-15.05 · missing
- [ ] Admin usage dashboard · ADMIN-16.01 · missing
- [ ] Token costs · ADMIN-16.02 · missing
- [ ] Model analytics · ADMIN-16.03 · missing
- [ ] User analytics · ADMIN-16.04 · missing
- [ ] Session traces · ADMIN-16.05 · missing
- [ ] Event analytics · ADMIN-16.06 · missing
- [ ] Moderate feedback · ADMIN-17.01 · missing
- [ ] View leaderboard · ADMIN-17.02 · missing
- [ ] Review evaluation history · ADMIN-17.03 · missing
- [ ] Export ratings · ADMIN-17.04 · missing
- [ ] Instance apps · ADMIN-18.01 · missing
- [ ] Enterprise policies · ADMIN-18.02 · missing
- [ ] Team administration · ADMIN-18.03 · missing

</details>
<!-- checks:end -->
