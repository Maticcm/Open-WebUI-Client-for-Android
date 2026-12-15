# Native acceptance checks

Each family ID before the decimal points to the exact contract row in [Native feature parity](NATIVE_FEATURE_PARITY.md). Its category, version scope, permissions, source links, API/event family and limits apply unless narrowed here. The check names are product acceptance targets. Inclusion does not establish that a dedicated upstream endpoint exists. See the parent document for the status key and counting rules.

## CONNECT

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| CONNECT-01.01 | Save server profile | V | V | - | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| CONNECT-01.02 | Switch server | V | V | - | Onboard | - | OnboardingLabTest.switchAndRemovePrefixedServers selected Home after adding Work and checked the active profile and sign-in URL after activity recreation. |
| CONNECT-01.03 | Remove server | V | V | - | Onboard | - | OnboardingLabTest.switchAndRemovePrefixedServers cancelled removal, confirmed both profiles survived, then removed Work and reopened the server list. |
| CONNECT-01.04 | Probe version | V | V | - | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| CONNECT-01.05 | Explicit HTTP consent | V | V | V | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| CONNECT-01.06 | Keep proxy prefix | V | V | - | Onboard | - | [Prefix lab](../test-infrastructure/openwebui/PREFIX_LAB.md) on Android API 37.2 with v0.14.0. Caddy accepted version and config calls on both nested paths and rejected the unprefixed control. See also ClientSecurityTest. |
| CONNECT-01.07 | Bind encrypted tokens to server identity | I | - | - | Security | - | See family |
| CONNECT-01.08 | Prevent cross-account draft reuse | V | - | - | DraftLab | - | DraftIsolationLabTest passed on Pixel 10 API 37 against 0.13.5 and 0.14.0. Two users with identical display names signed in A → B → A on one profile. Typed and shared text cleared on sign-out. CameraRecoveryUiTest separately checked delayed picker and camera results. |
| CONNECT-02.01 | Load authenticated config | I | P | - | - | K | ServerInformationRepository reads authenticated config. Android c0bb3d8. Paired runtime checks pending. |
| CONNECT-02.02 | Show instance branding | P | P | - | - | K | Server information displays instance name and metadata. Custom assets remain unverified. Android c0bb3d8. Paired runtime checks pending. |
| CONNECT-02.03 | Display server release notes | I | P | - | - | K | Server information displays release notes when supplied. Android c0bb3d8. Paired runtime checks pending. |

## AUTH

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| AUTH-01.01 | Password sign-in | V | V | V | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| AUTH-01.02 | Restore session | V | V | - | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| AUTH-01.03 | Handle expired token | V | V | - | Onboard | - | OnboardingLabTest, onboarding-2.txt and onboarding-2.mp4 on v0.14.0 |
| AUTH-01.04 | Manual bearer token sign-in | I | P | - | - | K | HTTPS token entry validates identity before session storage. Android c0bb3d8. Paired runtime checks pending. |
| AUTH-01.05 | Authenticate using API key | P | P | - | - | K | HTTPS API key entry uses the identity endpoint. Restricted key routes need server testing. Android c0bb3d8. Paired runtime checks pending. |
| AUTH-02.01 | Register | I | P | - | - | K | Registration form uses server flags, password confirmation and pending approval handling. Android c0bb3d8. Paired runtime checks pending. |
| AUTH-02.02 | Accept invitation | M | M | - | - | - | No native flow |
| AUTH-02.03 | Show pending approval | I | I | - | - | - | See family |
| AUTH-03.01 | LDAP sign-in | I | I | - | API | - | LDAP-only native sign-in and session restore checked on v0.14; directory binds and invalid passwords checked on v0.13.5 and v0.14. Light/dark fixture UI tested. Real enterprise directories, MFA, restricted users and more Android versions remain open. |
| AUTH-03.02 | OIDC sign-in | V | V | - | Onboard | - | OnboardingLabTest.dexBrowserRoundTrip passed on Pixel 10 API 37 in Chrome with Dex 2.42.0 and Open WebUI 0.13.5 and 0.14.0. Test foregrounded Android after exchange and checked native chat. See [lab](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md). Authelia and MFA remain open. |
| AUTH-03.03 | OAuth account sign-in | M | M | - | - | - | No native flow |
| AUTH-03.04 | Trusted reverse-proxy identity | M | M | - | - | - | No native flow |
| AUTH-03.05 | SAML federation | M | M | - | - | - | No native flow |
| AUTH-03.06 | External gateway return to app | M | M | - | - | - | Gateway requirement including Pangolin. No dedicated v14 route established |
| AUTH-04.01 | Recognize MFA challenge | I | I | - | AccountSecurity | K | MfaRepository recognizes enrollment, verification and reset challenges. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-04.02 | Complete challenge | I | P | - | AccountSecurity | K | MfaRepository verifies an authenticator or single-use code. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-04.03 | Enroll factor | I | P | - | AccountSecurity | K | Manual setup key, confirmation and recovery code display. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-04.04 | Recover account | I | P | - | AccountSecurity | K | Operator reset token and single-use recovery flow. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-04.05 | Replace factor | I | P | - | AccountSecurity | K | Replace an enrolled factor and regenerate codes. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-05.01 | Clear local login | I | I | - | - | - | See family |
| AUTH-05.02 | End remote session | P | P | - | API | - | Sends upstream sign-out; password token revocation depends on server configuration |
| AUTH-05.03 | List active sessions | I | P | - | SessionLab | K | AccountSessions lists refresh-backed sessions for the authenticated user. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-05.04 | Revoke another session | I | P | - | SessionLab | K | AccountSessions confirms revocation and reloads the device list. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| AUTH-05.05 | Approve new session | M | M | - | - | - | No native flow |
| AUTH-06.01 | Refresh identity grants | P | P | - | - | - | Chat permissions only, no global refresh |
| AUTH-06.02 | Handle access change event | V | P | - | AccessEvent | K | [Paired access test](PLATFORMS.md#live-permission-changes). Open attachment menu removed and restored file actions on events from v0.14.0. |
| AUTH-06.03 | Distinguish blocked model from unavailable provider | I | P | - | ModelFailure | K | CompletionFailureTest and Android completion requests distinguish an explicit denial from a provider outage. Ambiguous responses use neutral wording. Live provider tests pending. |

## CHAT

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| CHAT-01.01 | Create saved conversation | V | V | - | - | - | Lab text turn and reload, CHAT-01/03 |
| CHAT-01.02 | Reopen saved conversation | V | V | - | - | - | Lab text turn and reload, CHAT-01/03 |
| CHAT-01.03 | Retain unsent text by chat | V | V | - | RestartLab | - | native-notes-draft after a fork. [Restart lab](GOAL_PROGRESS.md#android-draft-recovery) restored separate new-chat and saved-chat text after force-stop. |
| CHAT-01.04 | Retain attachments by chat | V | I | - | RestartLab | - | [Restart lab](GOAL_PROGRESS.md#android-draft-recovery) reopened the same uploaded PNG by ID in the correct chat and verified file access. |
| CHAT-01.05 | Retain model selection by chat | V | I | - | RestartLab | - | [Restart lab](GOAL_PROGRESS.md#android-draft-recovery) restored model-only choices for available and retired server models. Returning to the original model removed the local override. |
| CHAT-01.06 | Restore scroll position | P | P | - | - | - | ClientViewModel and ChatScreen, process death open |
| CHAT-02.01 | Manually refresh catalog | V | V | - | ChatBeta | - | ChatBetaLabTest.refreshOpensSecondPageAndPreservesDraft and sidebarFlagsPreserveSavedConversation on Open WebUI 0.14.0. Active and archived titles updated after remote renames. Draft, model and archive query survived. See history-20261214/light.log and dark.log. |
| CHAT-02.02 | Page through long histories | V | V | - | ChatBeta | - | ChatBetaLabTest.refreshOpensSecondPageAndPreservesDraft on Open WebUI 0.14.0. Created 61 chats, checked distinct IDs after refresh, scrolled beyond 60 unpinned rows and verified the opened message IDs and content. See history-20261214/light.mp4 and dark.mp4. |
| CHAT-02.03 | Read offline copy | V | V | - | Index | K | Audit S3 offline to retry |
| CHAT-02.04 | Retry after reconnect | V | V | - | - | - | Audit S3 offline to retry |
| CHAT-02.05 | Cross-device invalidation | P | P | - | ChatBeta | K | foregroundPicksUpRemoteReplyWithoutLosingDraft also verifies a v0.14 message edit while idle. followsRealBackgroundRunToCompletion verifies a new history row on the welcome screen. liveDeletionKeepsBothDraftsSeparate, remoteDeletionKeepsBothDraftsSeparate and deletedBeforeSendDoesNotReplayDraft passed on v0.14. Cross-account revocation remains open. |
| CHAT-02.06 | Reconcile concurrent edits | V | V | - | ChatBeta | K | [Independent host edit](../test-infrastructure/openwebui/concurrent_edit_lab.py) on v0.14.0. Android retained the draft and showed the updated title and same-ID reply before sending. ChatBetaLabTest also checks a new leaf. One reviewed send produced one user message and one reply. ConversationBranchTest and ChatCopyUiTest cover branch changes. |
| CHAT-02.07 | Recover after process death | I | P | - | ChatBeta | - | Pending save survives process kill after server commit. ChatProcessKillLabTest.restoreInterruptedAfterRestart also recovered interrupted text after force-stop. A new PID recovered a prefix after killDuringLiveReply. unsentTextAcrossProcesses restored separate welcome and saved-chat text after force-stop on 0.14.0. The same test restored an uploaded PNG by original ID in the saved chat only and confirmed server access. BackgroundTurnLabTest also confirmed server completion and unchanged message IDs across a force-stop. ChatBetaLabTest.earlyTypingSurvivesRestoreWithoutAnotherEdit recovered both new and saved text after controller recreation. ChatProcessKillLabTest.documentReceiptAcrossProcesses restored an acknowledged document after force-stop with one status GET and no repeat upload. Unflushed edits and uploads interrupted before receipt storage remain at risk. |
| CHAT-03.01 | Stream incremental text | V | V | - | ChatBeta | K | Common SSE decoding and ReplyStreamDecoderTest. ChatBetaLabTest stream and reload, beta1-recovery-chat.txt, CHAT-01/03 |
| CHAT-03.02 | Handle nonstreamed reply | I | I | - | API | K | Common replyEvents handles JSON fallback. ReplyStreamDecoderTest covers citations and assistant text. See family |
| CHAT-03.03 | Detect truncated stream | V | V | - | ChatBeta | K | reloadTruncatedReplyFromComposer on v0.14 shows a retained partial and confirms reload without replay. NativeChatUiTest checks cancellation. |
| CHAT-03.04 | Reconnect incomplete reply | P | P | - | ChatBeta | K | [Reconnect lab](GOAL_PROGRESS.md#android-socket-completion) missed the end of a live background reply, rejoined and restored the final text. Direct SSE resumption and event replay remain open. |
| CHAT-03.05 | Deduplicate socket events | P | P | - | - | - | ChatChangesTest and ChatReadSocketTest cover paired user-room and shared-room response deltas on one socket. Foreground reads coalesce, and overflow triggers reconnect and snapshot refresh. Live duplicate delivery, event IDs and replay remain open. |
| CHAT-03.06 | Handle socket completion | V | P | - | ChatBeta | K | [Isolated completion lab](GOAL_PROGRESS.md#android-socket-completion) on Open WebUI 0.14.0. terminalSocketEventInterruptsReadBackoff allowed only a matching terminal signal through, then checked the final ID, server text and draft. |
| CHAT-04.01 | Cancel client stream | V | V | - | ChatBeta | - | stopOllamaFromComposer on v0.14 stopped Qwen3 8B in Compose, re-read exact partial content and reasoning and enabled a follow-up. |
| CHAT-04.02 | Cancel backend task | V | V | - | ChatBeta | K | stopsLegacyServerTask on v0.13.5 confirms through Compose, verifies task list, assistant ID and unsent draft. See Android stream controls. |
| CHAT-04.03 | Cancel background run | I | I | - | ChatBeta | K | stopsRealBackgroundRunAcrossDevices confirmed Stop in Compose on 0.14.0, empty run list and preserved draft. Concurrent runs remain open. |
| CHAT-05.01 | List unfinished tasks | I | I | - | API | - | NativeChatUiTest covers changing task membership and automatic dismissal. OpenWebUiApiTest covers both ID formats. Live list and refresh race verification pending. |
| CHAT-05.02 | Rejoin active generation | I | I | - | BackgroundLab | K | BackgroundTurnLabTest reopened an active run from two generating sidebar rows on 0.14.0, kept a draft and confirmed both final message paths. Uses socket notifications and server snapshots. Legacy runs and mid-run network faults need separate tests. |
| CHAT-05.03 | Restore unfinished messages | I | I | - | API | K | OpenWebUiApiTest restores partial text and completion flags. ConversationBranchTest separates finished replies from background work. NativeChatUiTest covers pending, interrupted and retry states. Live recovery pending. |
| CHAT-06.01 | Queue turn | V | V | - | ChatBeta | K | queuesFollowUpDuringRealBackgroundRun on Pixel 10, Open WebUI 0.14.0. Android submitted during a second client’s reply. One follow-up and the final answer matched history. The next draft survived. See queue-20261214/live.log. |
| CHAT-06.02 | Reorder queue | V | V | - | ChatBeta | K | reorderedLocalFollowUpsSendOnce confirmed one ordered submission in Open WebUI 0.14.0. newDraftPausesLocalFollowUps confirmed that a draft preserved both queued items. Pixel 10 API 37.2 evidence in queue-20261214/local-order.log, local-order-queue-local.png and local-draft2.log. |
| CHAT-06.03 | Retry pending turn | P | P | - | Branch | K | Paused local text can return to the composer. Dedicated pending-server retry remains open. |
| CHAT-06.04 | Remove queued turn | V | V | - | ChatBeta | K | removesServerFollowUpBeforeProcessing on Pixel 10, Open WebUI 0.14.0. Confirmed removal by ID and text, retained the draft and verified the original reply through section 20. See queue-20261214/final-light.log. |
| CHAT-07.01 | Edit user text | V | V | P | Branch | K | edit-prompt.mp4 and native-edit-user-saved, new text branch only |
| CHAT-07.02 | Edit assistant text | V | V | - | Branch | K | native-edit-assistant-saved, save as copy only |
| CHAT-07.03 | Delete message | P | P | - | ChatBeta | - | v0.14 server branch repair and UI confirmation passed, message-delete-final-lab.txt and message-delete-light.png. Other versions, shared accounts and concurrent edits remain open |
| CHAT-08.01 | Regenerate response | I | I | - | Branch | K | See family |
| CHAT-08.02 | Retry failed turn | I | I | - | - | - | See family |
| CHAT-08.03 | Continue response | M | M | - | - | - | No native flow |
| CHAT-09.01 | Open active path | V | V | - | API | - | native-branch-restart, persisted active leaf |
| CHAT-09.02 | Preserve sibling nodes on save | P | - | - | API | - | See family |
| CHAT-09.03 | Navigate alternatives | V | V | P | API | K | branch-route.mp4, response siblings and nested turns |
| CHAT-09.04 | Persist alternative choice | V | V | P | API | - | native-branch-restart, select-api-labs.json, cursor only |
| CHAT-09.05 | Fork through selected message | V | V | P | API | - | fork-native.mp4 and fork-user-native.mp4, both roles |
| CHAT-10.01 | Parallel models | M | M | - | - | - | No native flow |
| CHAT-10.02 | Repeat identical model in different slots | M | M | - | - | - | No native flow |
| CHAT-10.03 | Compare responses | M | M | - | - | - | No native flow |
| CHAT-10.04 | Merge responses | M | M | - | - | - | No native flow |
| CHAT-11.01 | Start temporary conversation | V | I | - | TempLab | K | Two turns and stop on v0.14.0. History and draft isolation checked on API 37. |
| CHAT-11.02 | Recover temporary generation | M | M | - | - | - | No native flow |
| CHAT-11.03 | Prevent temporary memory writes | I | I | - | API | K | Temporary completion sends features.memory=false. Provider-side read and write instrumentation pending. |
| CHAT-11.04 | Prevent temporary memory retrieval | I | I | - | API | K | Temporary completion sends features.memory=false. Provider-side read and write instrumentation pending. |
| CHAT-12.01 | Filter loaded chat titles | V | V | P | History | K | slim-confirm.mp4 and HistoryUiTest |
| CHAT-12.02 | Match by folder name | I | I | - | Index | K | See family |
| CHAT-12.03 | Full-text server search | V | V | V | SearchApi | K | v0.14 account, search-refined.mp4, search-retry.mp4, search-api-labs.json |
| CHAT-12.04 | Matching snippets | V | V | V | SearchUi | K | search-native.mp4 and search-refined.mp4, matching body opened on device |
| CHAT-13.01 | Generate title using task model | I | I | - | API | - | v0.14 rename dialog, fixture title-suggestion-success.png. Real provider, v0.13 and motion remain open |
| CHAT-13.02 | Generate tags | M | M | - | - | - | No native flow |
| CHAT-14.01 | Rename conversation | V | V | - | ChatBeta | K | renameAndDeleteFromSidebarPreservesRemoteReply on Pixel 10 API 37.2, Open WebUI 0.14.0. Renamed a disposable chat while a second client added a reply. Reload confirmed the new title and remote reply ID. See queue-20261214/flags.log. |
| CHAT-14.02 | Delete conversation | V | V | - | ChatBeta | K | renameAndDeleteFromSidebarPreservesRemoteReply on Pixel 10 API 37.2, Open WebUI 0.14.0. Cancelled deletion, reloaded, then confirmed deletion. Verified loss of access and absence in server history. See queue-20261214/flags.log. |
| CHAT-15.01 | Pin chat | V | V | - | ChatBeta | K | sidebarFlagsPreserveSavedConversation on Pixel 10 API 37.2, Open WebUI 0.14.0. Pinned via long press. Reload verified pinned, original IDs and text. See queue-20261214/flags.log. |
| CHAT-15.02 | Unpin chat | V | V | - | ChatBeta | K | sidebarFlagsPreserveSavedConversation on Pixel 10 API 37.2, Open WebUI 0.14.0. Unpinned via long press. Reload verified unpinned, original IDs and text. See queue-20261214/flags.log. |
| CHAT-15.03 | Archive chat | V | V | - | ChatBeta | K | sidebarFlagsPreserveSavedConversation on Pixel 10 API 37.2, Open WebUI 0.14.0. Archived via long press. Verified removal from history, server flag and presence in Archived. See queue-20261214/flags.log. |
| CHAT-15.04 | Restore archived chat | V | V | - | ChatBeta | K | sidebarFlagsPreserveSavedConversation on Pixel 10 API 37.2, Open WebUI 0.14.0. Restored through the archive menu. Verified active history, server flag, original IDs and text. See queue-20261214/flags.log. |
| CHAT-15.05 | Search loaded archive | V | V | - | ChatBeta | - | sidebarFlagsPreserveSavedConversation on Pixel 10 API 37.2, Open WebUI 0.14.0. Filtered a loaded archive by a non-match then a unique title fragment. Verified disappearance and return. See queue-20261214/flags.log. |
| CHAT-15.06 | Mark read | V | V | P | Read | K | read-confirm.mp4 and expedition-read.json, v0.14 server confirmation after open |
| CHAT-15.07 | Mark unread | V | V | P | Unread | K | read-actions.mp4, v0.14 restart and read-confirm.mp4 |
| CHAT-15.08 | Archive all | M | M | - | - | - | No native flow |
| CHAT-15.09 | Unarchive all | M | M | - | - | - | No native flow |
| CHAT-16.01 | Duplicate conversation | V | V | P | API | - | clone-native.mp4 and copy-api-labs.json |
| CHAT-16.02 | Publish snapshot | V | V | - | ChatBeta | K | manageSnapshotFromChatMenu. Restricted snapshot creation and refresh on Open WebUI 0.14.0. |
| CHAT-16.03 | Copy shared link | V | V | - | ChatBeta | K | manageSnapshotFromChatMenu. Clipboard text matched the server link on API 37. |
| CHAT-16.04 | Open shared link | P | P | - | ChatBeta | K | manageSnapshotFromChatMenu. Read-only native preview of the owner’s server snapshot. Incoming app links remain open. |
| CHAT-16.05 | Revoke snapshot | V | V | - | ChatBeta | K | manageSnapshotFromChatMenu. Revoked URL failed to resolve. Original conversation remained readable. |
| CHAT-16.06 | Update sharing ACL | P | P | - | ChatBeta | K | manageSnapshotFromChatMenu. Restricted and server member grants tested. Anonymous access tested in shared code only. Individual and group editing remain open. |
| CHAT-17.01 | Open comments | M | M | - | - | - | No native flow |
| CHAT-17.02 | Add comment | M | M | - | - | - | No native flow |
| CHAT-17.03 | Reply to comment | M | M | - | - | - | No native flow |
| CHAT-17.04 | React to comment | M | M | - | - | - | No native flow |
| CHAT-17.05 | Mention user | M | M | - | - | - | No native flow |
| CHAT-18.01 | Import conversation history | M | M | - | - | - | No native flow |
| CHAT-18.02 | Export history JSON | M | M | - | - | - | No native flow |
| CHAT-18.03 | Export Markdown | I | I | - | ExportUi | K | Current branch only. Formatter and controlled document picker tests. Manual provider round trip pending. |
| CHAT-18.04 | Export plain text | I | I | - | ExportUi | K | Current branch only. Formatter and controlled document picker tests. Manual provider round trip pending. |
| CHAT-19.01 | Assign tag | M | M | - | - | - | No native flow |
| CHAT-19.02 | Remove tag | M | M | - | - | - | No native flow |
| CHAT-19.03 | Change tag color | M | M | - | - | - | No native flow |
| CHAT-19.04 | Move chat to folder | V | V | - | API | - | Audit S2 and folder-release.mp4 |
| CHAT-19.05 | Remove chat from folder | I | I | - | - | - | See family |
| CHAT-20.01 | Insert local starter prompt | I | I | - | - | - | See family |
| CHAT-20.02 | Server suggestions | M | M | - | - | - | No native flow |
| CHAT-20.03 | Follow-up chips | M | M | - | - | - | No native flow |
| CHAT-20.04 | Prompt autocomplete | M | M | - | - | - | No native flow |
| CHAT-20.05 | Slash commands | M | M | - | - | - | No native flow |
| CHAT-21.01 | Rate response | M | M | - | - | - | No native flow |
| CHAT-21.02 | Submit feedback | M | M | - | - | - | No native flow |
| CHAT-21.03 | Read response metadata | M | M | - | - | - | No native flow |
| CHAT-21.04 | Read token usage | M | M | - | - | - | No native flow |
| CHAT-21.05 | Export chat statistics | M | M | - | - | - | No native flow |
| CHAT-22.01 | Set chat parameters | M | M | - | - | - | No native flow |
| CHAT-22.02 | Compact context | M | M | - | - | - | No native flow |
| CHAT-22.03 | Edit structured output | M | M | - | - | - | No native flow |
| CHAT-23.01 | Open chat deep link | M | M | - | - | - | No native flow |
| CHAT-23.02 | Parse setup URL options | M | M | - | - | - | No native flow |
| CHAT-23.03 | Receive shared text | I | I | - | - | - | See family |
| CHAT-23.04 | Share reply text | I | I | - | - | - | See family |

## MODEL

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| MODEL-01.01 | Retrieve permitted catalog | V | V | - | - | - | Lab catalog and model-filter-final.mp4 |
| MODEL-01.02 | Select model | V | V | - | Chat | - | Lab catalog and model-filter-final.mp4 |
| MODEL-01.03 | Search catalog | V | V | P | Chat | - | Lab catalog and model-filter-final.mp4 |
| MODEL-02.01 | Show description | I | I | - | - | - | See family |
| MODEL-02.02 | Detect vision capability | I | I | - | - | - | See family |
| MODEL-02.03 | Detect document capability | I | I | - | - | - | See family |
| MODEL-02.04 | Show model icon | M | M | - | - | - | No native flow |
| MODEL-02.05 | Filter model tags | M | M | - | - | - | No native flow |
| MODEL-03.01 | Favorite model | M | M | - | - | - | No native flow |
| MODEL-03.02 | List recent models | M | M | - | - | - | No native flow |
| MODEL-03.03 | Choose local server default | I | I | - | - | - | See family |
| MODEL-03.04 | Sync web default | M | M | - | - | - | No native flow |
| MODEL-04.01 | Create custom model | M | M | - | - | - | No native flow |
| MODEL-04.02 | Edit custom model | M | M | - | - | - | No native flow |
| MODEL-04.03 | Duplicate model | M | M | - | - | - | No native flow |
| MODEL-04.04 | Delete model | M | M | - | - | - | No native flow |
| MODEL-04.05 | Edit access | M | M | - | - | - | No native flow |
| MODEL-04.06 | Save preset | M | M | - | - | - | No native flow |
| MODEL-05.01 | System prompt | M | M | - | - | - | No native flow |
| MODEL-05.02 | Temperature | I | I | - | GenerationUi | K | Next-message override. Editor, validation and request tests. Provider-specific effects pending. |
| MODEL-05.03 | Top P | I | I | - | GenerationUi | K | Next-message override. Editor, validation and request tests. Provider-specific effects pending. |
| MODEL-05.04 | Top K | M | M | - | - | - | No native flow |
| MODEL-05.05 | Context window | M | M | - | - | - | No native flow |
| MODEL-05.06 | Maximum tokens | I | I | - | GenerationUi | K | Next-message override. Editor, validation and request tests. Provider-specific effects pending. |
| MODEL-05.07 | Reasoning effort | M | M | - | - | - | No native flow |
| MODEL-05.08 | Router model selection | M | M | - | - | - | No native flow |
| MODEL-05.09 | Variable precedence | M | M | - | - | - | No native flow |
| MODEL-05.10 | Stop sequences | M | M | - | - | - | No native flow |
| MODEL-05.11 | Seed | I | I | - | GenerationUi | K | Next-message override. Editor, validation and request tests. Provider-specific effects pending. |
| MODEL-06.01 | Bind knowledge | M | M | - | - | - | No native flow |
| MODEL-06.02 | Bind tools | M | M | - | - | - | No native flow |
| MODEL-06.03 | Bind skills | M | M | - | - | - | No native flow |
| MODEL-06.04 | Model-specific suggestions | M | M | - | - | - | No native flow |
| MODEL-06.05 | Model-specific attachments | M | M | - | - | - | No native flow |
| MODEL-07.01 | Import model | M | M | - | - | - | No native flow |
| MODEL-07.02 | Export model | M | M | - | - | - | No native flow |
| MODEL-07.03 | List versions | M | M | - | - | - | No native flow |
| MODEL-07.04 | Restore version | M | M | - | - | - | No native flow |

## WORK

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| WORK-01.01 | Workspace landing | M | M | - | - | - | No native flow |
| WORK-01.02 | List visible resources | M | M | - | - | - | No native flow |
| WORK-01.03 | Search resources | M | M | - | - | - | No native flow |
| WORK-01.04 | Filter by owner | M | M | - | - | - | No native flow |
| WORK-01.05 | Select access grants | M | M | - | - | - | No native flow |
| WORK-02.01 | List knowledge bases | M | M | - | - | - | No native flow |
| WORK-02.02 | Create knowledge base | M | M | - | - | - | No native flow |
| WORK-02.03 | Edit knowledge base | M | M | - | - | - | No native flow |
| WORK-02.04 | Delete knowledge base | M | M | - | - | - | No native flow |
| WORK-02.05 | Add knowledge file | M | M | - | - | - | No native flow |
| WORK-02.06 | Remove knowledge file | M | M | - | - | - | No native flow |
| WORK-02.07 | Show indexing status | M | M | - | - | - | No native flow |
| WORK-02.08 | Move knowledge file | M | M | - | - | - | No native flow |
| WORK-02.09 | Manage directories | M | M | - | - | - | No native flow |
| WORK-02.10 | Edit knowledge visibility | M | M | - | - | - | No native flow |
| WORK-03.01 | Import knowledge | M | M | - | - | - | No native flow |
| WORK-03.02 | Export knowledge | M | M | - | - | - | No native flow |
| WORK-03.03 | Reindex knowledge | M | M | - | - | - | No native flow |
| WORK-03.04 | External store lookup | M | M | - | - | - | No native flow |
| WORK-04.01 | List prompts | V | V | P | Prompts | K | workspace-first.mp4, signed-in list and literal template on v0.14 |
| WORK-04.02 | Create prompt | V | V | P | Prompts | K | create-prompt.mp4 and prompt-created.json from second session |
| WORK-04.03 | Edit prompt | V | V | P | Prompts | K | edit-delete-prompt.mp4, new version in prompt-edited.json |
| WORK-04.04 | Delete prompt | V | V | P | Prompts | - | edit-delete-prompt.mp4, second session prompt-deleted.json |
| WORK-04.05 | Fill prompt variables | M | M | - | - | - | No native flow |
| WORK-04.06 | Search prompts | V | V | P | Prompts | - | workspace-first.mp4, query hike and verified Writing tag exclusion |
| WORK-04.07 | Tag prompt | V | V | P | Prompts | K | create-prompt.mp4 and prompt-created.json, Writing tag survived edit |
| WORK-04.08 | Share prompt | M | M | - | - | - | No native flow |
| WORK-04.09 | Restore prompt version | M | M | - | - | - | No native flow |
| WORK-04.10 | Import prompt | P | P | - | PromptUi | K | Admin import and restricted account denial tested on v0.14. Seeded interruption notice survives restart. Actual interrupted writes remain open |
| WORK-04.11 | Export prompt | I | I | - | Prompts | - | Admin v0.14 device export and restricted account denial tested. Motion and other versions remain open |
| WORK-04.12 | Clone prompt | P | P | - | Prompts | K | v0.14 admin clone and cleanup, prompt-clone.png. Live sharing grants and multi-version checks remain open. Unicode canonical decomposition passed JVM and dark-theme Android editor tests |
| WORK-05.01 | List skills | M | M | - | - | - | No native flow |
| WORK-05.02 | Create skill | M | M | - | - | - | No native flow |
| WORK-05.03 | Edit skill | M | M | - | - | - | No native flow |
| WORK-05.04 | Delete skill | M | M | - | - | - | No native flow |
| WORK-05.05 | Attach skill files | M | M | - | - | - | No native flow |
| WORK-05.06 | Clone skill | M | M | - | - | - | No native flow |
| WORK-05.07 | Preview import | M | M | - | - | - | No native flow |
| WORK-05.08 | Export skill | M | M | - | - | - | No native flow |
| WORK-05.09 | Diff versions | M | M | - | - | - | No native flow |
| WORK-05.10 | Restore skill | M | M | - | - | - | No native flow |
| WORK-05.11 | Edit visibility | M | M | - | - | - | No native flow |
| WORK-06.01 | List tools | M | M | - | - | - | No native flow |
| WORK-06.02 | Create tool | M | M | - | - | - | No native flow |
| WORK-06.03 | Edit tool | M | M | - | - | - | No native flow |
| WORK-06.04 | Delete tool | M | M | - | - | - | No native flow |
| WORK-06.05 | View revisions | M | M | - | - | - | No native flow |
| WORK-06.06 | Edit tool valves | M | M | - | - | - | No native flow |
| WORK-06.07 | Grant tool access | M | M | - | - | - | No native flow |
| WORK-06.08 | Import tool | M | M | - | - | - | No native flow |
| WORK-06.09 | Export tool | M | M | - | - | - | No native flow |
| WORK-07.01 | List functions | M | M | - | - | - | No native flow |
| WORK-07.02 | Create function | M | M | - | - | - | No native flow |
| WORK-07.03 | Edit function | M | M | - | - | - | No native flow |
| WORK-07.04 | Delete function | M | M | - | - | - | No native flow |
| WORK-07.05 | Enable function | M | M | - | - | - | No native flow |
| WORK-07.06 | Set global | M | M | - | - | - | No native flow |
| WORK-07.07 | Import function | M | M | - | - | - | No native flow |
| WORK-07.08 | Export function | M | M | - | - | - | No native flow |
| WORK-07.09 | Edit function valves | M | M | - | - | - | No native flow |

## RENDER

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| RENDER-01.01 | Paragraphs | V | V | - | - | - | native-notes-light and native-notes-dark, persisted reply |
| RENDER-01.02 | Headings | V | V | - | - | - | native-notes-light and native-notes-dark, level 2 |
| RENDER-01.03 | Lists | I | I | - | - | - | See family |
| RENDER-01.04 | Bold text | V | V | - | - | - | native-branch-light and native-branch-return |
| RENDER-01.05 | Inline code | I | I | - | - | - | See family |
| RENDER-01.06 | Horizontal tables | I | I | - | - | - | See family |
| RENDER-01.07 | Streaming Markdown | P | P | - | - | - | See family |
| RENDER-01.08 | Nested Markdown | M | M | - | - | - | No native flow |
| RENDER-01.09 | GFM checkboxes read-only | V | V | - | Markdown | K | native-notes-light and native-notes-dark, checked and open states |
| RENDER-01.10 | Strikethrough | V | V | - | - | - | native-notes-light and native-notes-dark, task text |
| RENDER-01.11 | Table alignment | V | V | - | Markdown | K | native-notes-light and native-notes-dark, left and right |
| RENDER-01.12 | Escaped table pipes | V | V | - | Markdown | K | native-notes-light and native-notes-dark, escaped pipe within a cell |
| RENDER-01.13 | Hard line breaks | I | I | - | Markdown | K | NativeMarkdown and MarkdownBlocks, device review open |
| RENDER-01.14 | Long reply performance | M | M | - | - | - | No native flow |
| RENDER-02.01 | Render fenced code | V | V | - | - | - | native-notes-light and native-notes-dark, Python fence |
| RENDER-02.02 | Copy code | V | V | - | CodeUi | - | MarkdownUiTest verifies exact Android clipboard readback including non-ASCII text, original indentation, CRLF and final newline. Both themes showed a checkmark and restored the copy action. |
| RENDER-02.03 | Show language | V | V | - | - | - | native-notes-light and native-notes-dark, Python label |
| RENDER-02.04 | Syntax highlighting | P | P | - | - | - | See family |
| RENDER-02.05 | Save code file | V | V | - | - | - | native-code-picker and exact UTF-8 readback from Download/code.txt |
| RENDER-02.06 | Variable length fences | V | V | - | CodeUi | K | MarkdownUiTest on Pixel 10 API 37.2 rendered shorter delimiters inside five-backtick and four-tilde blocks and displayed the next paragraph separately. MarkdownBlocksTest covers parsing. |
| RENDER-03.01 | LaTeX | M | M | - | - | - | No native flow |
| RENDER-03.02 | Mermaid diagrams | M | M | - | - | - | No native flow |
| RENDER-03.03 | Diff view | M | M | - | - | - | No native flow |
| RENDER-04.01 | Display response image | M | M | - | - | - | No native flow |
| RENDER-04.02 | Browse gallery | M | M | - | - | - | No native flow |
| RENDER-04.03 | Lightbox zoom | M | M | - | - | - | No native flow |
| RENDER-04.04 | Play audio | M | M | - | - | - | No native flow |
| RENDER-04.05 | Play video | M | M | - | - | - | No native flow |
| RENDER-05.01 | Show source excerpts | I | I | - | - | - | See family |
| RENDER-05.02 | Open safe web citation | I | I | - | - | - | See family |
| RENDER-05.03 | Preview source file | M | M | - | - | - | No native flow |
| RENDER-05.04 | Inline citation references | M | M | - | - | - | No native flow |
| RENDER-06.01 | Expand reasoning | I | I | - | - | - | See family |
| RENDER-06.02 | Stream reasoning | I | I | - | - | - | See family |
| RENDER-06.03 | Render nested typed output | M | M | - | - | - | No native flow |
| RENDER-07.01 | Show tool invocation | M | M | - | - | - | No native flow |
| RENDER-07.02 | Show tool result | M | M | - | - | - | No native flow |
| RENDER-07.03 | Show execution errors | M | M | - | - | - | No native flow |
| RENDER-07.04 | Render code result | M | M | - | - | - | No native flow |
| RENDER-07.05 | Show compaction | M | M | - | - | - | No native flow |
| RENDER-08.01 | Native chart | M | M | - | - | - | No native flow |
| RENDER-08.02 | Interactive visualization | M | M | - | - | - | No native flow |
| RENDER-09.01 | Inert artifact preview | M | M | - | - | - | No native flow |
| RENDER-09.02 | Native artifact actions | M | M | - | - | - | No native flow |
| RENDER-09.03 | MCP app interaction | B | B | - | - | - | Requires typed alternative to embedded runtime |
| RENDER-10.01 | Render agent progress | M | M | - | - | - | No native flow |
| RENDER-10.02 | Render subagent result | M | M | - | - | - | No native flow |
| RENDER-10.03 | Show timer | M | M | - | - | - | No native flow |
| RENDER-10.04 | Show structured checklist | M | M | - | - | - | No native flow |

## MEDIA

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| MEDIA-01.01 | Pick document | V | V | - | - | - | Ollama document marker, MEDIA-03 |
| MEDIA-01.02 | Attach multiple files | V | I | - | Picker | - | Pixel 10 API 37.2 selected two PNGs together. Both independent downloads from Open WebUI 0.14.0 matched the original hashes. See picker-multi.png. |
| MEDIA-01.03 | Upload document | V | V | - | API | - | Ollama document marker, MEDIA-03 |
| MEDIA-01.04 | Show upload stage | I | I | - | - | - | See family |
| MEDIA-01.05 | Cancel upload | I | I | - | - | - | See family |
| MEDIA-01.06 | Remove draft attachment | V | I | - | - | - | Removed two photos independently. The untouched file and draft text survived the first removal. Text and both remote uploads survived the second. See picker-remove.png. |
| MEDIA-01.07 | Check effective upload permission | I | - | - | API | - | See family |
| MEDIA-02.01 | Choose raster from documents | I | I | - | - | - | See family |
| MEDIA-02.02 | Dedicated photo picker | V | I | - | Picker | - | System picker opened and returned one then two photos on API 37.2. CameraRecoveryUiTest checks cancellation, capacity and stale results. See picker-selected.png and picker-return.png. |
| MEDIA-02.03 | Camera capture | P | P | - | Camera | - | Camera launch, upload and existing attachment restoration after eviction on API 37, camera-attachment-restored.png. Real account switching and physical devices remain open |
| MEDIA-02.04 | Submit vision input | P | P | - | API | - | See family |
| MEDIA-02.05 | Audio understanding | M | M | - | - | - | No native flow |
| MEDIA-03.01 | Poll processing | V | V | - | API | - | Ollama document marker, MEDIA-03 |
| MEDIA-03.02 | Retrieve uploaded document context | V | V | - | - | - | Ollama document marker, MEDIA-03 |
| MEDIA-03.03 | Ingest webpage | M | M | - | - | - | No native flow |
| MEDIA-03.04 | External storage selection | M | M | - | - | - | No native flow |
| MEDIA-04.01 | List files | V | V | - | FilesLab | K | ServerFilesLabTest on 0.14.0 lists and searches own files. ServerFilesTest checks page offset. |
| MEDIA-04.02 | Preview document | V | V | - | FilesLab | K | ServerFilesLabTest verifies extracted text in light and dark on 0.14.0. No native binary preview. |
| MEDIA-04.03 | Download generated file | I | P | - | FilesLab | K | ServerFilesLabTest saves a persisted assistant file by ID on 0.14.0. Byte comparison passed for a synthetic attachment. Live provider generation remains open. |
| MEDIA-04.04 | Rename file | V | V | - | FilesLab | K | ServerFilesLabTest verifies new server name and reuse of the same ID in a draft on 0.14.0. |
| MEDIA-04.05 | Share generated file | I | P | - | FilesLab | K | ServerFilesLabTest checks a read-only content URI and Android chooser for a synthetic assistant file. Live provider generation and recipient app validation remain open. |
| MEDIA-04.06 | Delete server file | V | V | - | FilesLab | K | ServerFilesLabTest verifies cancellation preserves the synthetic file, then confirms removal by user search on 0.14.0. |
| MEDIA-05.01 | Generate image | M | M | - | - | - | No native flow |
| MEDIA-05.02 | Edit image | M | M | - | - | - | No native flow |
| MEDIA-05.03 | Select image provider model | M | M | - | - | - | No native flow |
| MEDIA-06.01 | Generate video | M | M | - | - | - | No native flow |
| MEDIA-07.01 | Microphone capture | V | V | - | - | - | Audit I1 device recording and cancellation |
| MEDIA-07.02 | Reactive input waveform | V | V | - | CallUi | - | CallUiLabTest on API 37. The synthetic PCM phrase produced a changing waveform in both themes. |
| MEDIA-07.03 | Submit transcription | V | V | - | CallUi | - | CallUiLabTest on API 37. Confirmed recording sent a WAV to local Open WebUI Whisper and appended its result to a draft. |
| MEDIA-07.04 | Cancel dictation | V | V | - | - | - | Audit I1 device recording and cancellation |
| MEDIA-07.05 | Edit transcription | V | V | - | CallUi | - | CallUiLabTest on API 37. Changed blue bicycle to red bicycle in the editor without losing the previous text. |
| MEDIA-07.06 | Automatic language choice | I | I | - | - | - | See family |
| MEDIA-07.07 | Manual language choice | I | I | - | - | - | See family |
| MEDIA-07.08 | Auto-send voice | I | I | - | - | - | See family |
| MEDIA-07.09 | Attach recorded audio | I | I | - | API | - | VoiceTest covers WAV, attachment eligibility and retry isolation. NativeChatUiTest covers retry and discard actions. OpenWebUiApiTest verifies multipart upload against a mock server. VoiceToolbarCaptureTest compiled. Live server processing and UI verification pending. |
| MEDIA-07.10 | Prevent cross-chat auto-send | V | V | - | CallUi | - | CallUiLabTest on API 37. Held a real Whisper result until another chat opened with auto-send on. No Send was dispatched and both histories and the second draft were preserved. |
| MEDIA-08.01 | Request server speech | I | I | - | API | - | See family |
| MEDIA-08.02 | Android speech synthesis | I | I | - | - | - | See family |
| MEDIA-08.03 | Read aloud | V | V | - | CallUi | - | CallUiLabTest on API 37. Read aloud started Android TTS on a saved assistant message. |
| MEDIA-08.04 | Pause playback | V | V | - | CallUi | - | CallUiLabTest on API 37. Pause cleared the playing state in chat and exposed Resume in the call. |
| MEDIA-08.05 | Resume playback | V | V | - | CallUi | - | CallUiLabTest on API 37. Resume restored playing state in chat and in the call. |
| MEDIA-08.06 | Stop playback | V | V | - | CallUi | - | CallUiLabTest on API 37. Stop reading cleared the active message without ending the call. |
| MEDIA-08.07 | Automatic playback | I | I | - | - | - | See family |
| MEDIA-08.08 | Choose voice | I | I | - | - | - | See family |
| MEDIA-08.09 | Change speed | I | I | - | - | - | See family |
| MEDIA-08.10 | Play available sentences | I | I | - | Voice | K | See family |
| MEDIA-08.11 | Open standard call | V | V | P | CallUi | - | CallUiLabTest on API 37. Opened a standard call and returned to chat using End call in both themes. |
| MEDIA-08.12 | Voice activity detection | I | I | - | Voice | K | See family |
| MEDIA-08.13 | Turn taking | V | V | - | CallUi | - | CallUiLabTest on API 37. Two PCM turns with silence produced two saved user and assistant pairs and separate playback without restarting the call. |
| MEDIA-08.14 | Interrupt assistant | P | P | - | - | - | Physical audio path unverified |
| MEDIA-08.15 | Realtime bridge | B | B | - | - | - | 14 bridge present. Lab realtime disabled |
| MEDIA-08.16 | Call transcript | V | V | - | CallUi | - | CallUiLabTest on API 37. The transcript sheet showed both turns and a separate read confirmed the saved messages. |
| MEDIA-08.17 | Mute microphone | V | V | - | CallUi | - | CallUiLabTest on API 37. Mute and Unmute toggled capture processing and the call status. Physical routing is separate. |
| MEDIA-08.18 | Select audio route | I | I | P | - | - | See family |
| MEDIA-08.19 | Bluetooth routing | P | P | - | - | - | Physical audio path unverified |
| MEDIA-08.20 | Echo cancellation | P | - | - | - | - | Physical audio path unverified |
| MEDIA-08.21 | Noise suppression | P | - | - | - | - | Physical audio path unverified |
| MEDIA-08.22 | Audio focus | I | - | - | - | - | See family |
| MEDIA-08.23 | Handle audio interruptions | P | - | - | - | - | Physical audio path unverified |
| MEDIA-08.24 | Share camera | M | M | - | - | - | No native flow |
| MEDIA-08.25 | Share screen | M | M | - | - | - | No native flow |
| MEDIA-08.26 | Save voice turn | I | I | - | VoiceLab | K | queue-tests.txt, three confirmed turns with one lost acknowledgement. Realtime call UI unavailable on this lab |
| MEDIA-08.27 | Audio preferences | I | I | - | - | - | See family |
| MEDIA-08.28 | Silence threshold | I | I | - | - | - | See family |
| MEDIA-08.29 | Recover realtime session | M | M | - | - | - | No native flow |
| MEDIA-08.30 | Delegate agent call | M | M | - | - | - | No native flow |

## EXT

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| EXT-01.01 | Select chat tools | I | I | - | OptionsUi | K | Select authorized server tools. Live execution and interactive approval pending. |
| EXT-01.02 | Choose built-in categories | M | M | - | - | - | No native flow |
| EXT-01.03 | Enable skills | M | M | - | - | - | No native flow |
| EXT-02.01 | Request web search | I | I | - | OptionsUi | K | Confirmation UI and completion payload tested separately. Search provider disabled in lab. |
| EXT-02.02 | Show search progress | M | M | - | - | - | No native flow |
| EXT-02.03 | Render search results | M | M | - | - | - | No native flow |
| EXT-02.04 | Open web search sources | M | M | - | - | - | No native flow |
| EXT-03.01 | Attach knowledge base | V | I | - | OptionsLab | K | Open WebUI 0.14.0 returned marker from uploaded collection through fixture-model on API 37. |
| EXT-03.02 | Invoke memory tool | M | M | - | - | - | No native flow |
| EXT-04.01 | Connect MCP | M | M | - | - | - | No native flow |
| EXT-04.02 | Connect OpenAPI | M | M | - | - | - | No native flow |
| EXT-04.03 | Discover tool schemas | M | M | - | - | - | No native flow |
| EXT-04.04 | Handle tool credentials | M | M | - | - | - | No native flow |
| EXT-05.01 | Invoke function | M | M | - | - | - | No native flow |
| EXT-05.02 | Run pipe | M | M | - | - | - | No native flow |
| EXT-05.03 | Apply filter | M | M | - | - | - | No native flow |
| EXT-05.04 | Invoke action | M | M | - | - | - | No native flow |
| EXT-06.01 | Show permission request | M | M | - | - | - | No native flow |
| EXT-06.02 | Send approval | M | M | - | - | - | No native flow |
| EXT-06.03 | Send denial | M | M | - | - | - | No native flow |
| EXT-06.04 | Render dynamic form | M | M | - | - | - | No native flow |
| EXT-06.05 | Return elicited input | M | M | - | - | - | No native flow |
| EXT-06.06 | Track tool progress | M | M | - | - | - | No native flow |
| EXT-06.07 | Show tool notification | M | M | - | - | - | No native flow |
| EXT-07.01 | Run isolated server interpreter | M | M | - | - | - | No native flow |
| EXT-07.02 | Download interpreter output | M | M | - | - | - | No native flow |
| EXT-08.01 | Update task list | M | M | - | - | - | No native flow |
| EXT-08.02 | Set timer | M | M | - | - | - | No native flow |
| EXT-08.03 | Track subagents | M | M | - | - | - | No native flow |
| EXT-08.04 | Monitor background agent | M | M | - | - | - | No native flow |
| EXT-09.01 | Choose terminal machine | M | M | - | - | - | No native flow |
| EXT-09.02 | Read terminal output | M | M | - | - | - | No native flow |
| EXT-09.03 | Browse machine files | M | M | - | - | - | No native flow |
| EXT-09.04 | Attach project workspace | M | M | - | - | - | No native flow |
| EXT-10.01 | Schedule automation | M | M | - | - | - | No native flow |
| EXT-10.02 | Run now | M | M | - | - | - | No native flow |
| EXT-10.03 | Configure destinations | M | M | - | - | - | No native flow |
| EXT-10.04 | Edit triggers | M | M | - | - | - | No native flow |
| EXT-10.05 | Inspect run history | M | M | - | - | - | No native flow |

## ORG

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| ORG-01.01 | List folders | V | V | - | API | K | Audit S2 and folder-release.mp4 |
| ORG-01.02 | Create root folder | V | V | - | API | - | Audit S2 and folder-release.mp4 |
| ORG-01.03 | Create nested folder | I | I | - | - | - | See family |
| ORG-01.04 | Expand folder | V | V | V | History | K | Audit S2 and folder-release.mp4 |
| ORG-01.05 | Collapse folder | V | V | V | - | K | Audit S2 and folder-release.mp4 |
| ORG-01.06 | Rename folder | M | M | - | - | - | No native flow |
| ORG-01.07 | Move folder | M | M | - | - | - | No native flow |
| ORG-01.08 | Delete folder | M | M | - | - | - | No native flow |
| ORG-01.09 | Sort loaded titles | I | I | - | - | K | See family |
| ORG-01.10 | Group by local date | I | I | - | Index | K | See family |
| ORG-02.01 | Share folder | M | M | - | - | - | No native flow |
| ORG-02.02 | Assign folder labels | M | M | - | - | - | No native flow |
| ORG-02.03 | Switch board view | M | M | - | - | - | No native flow |
| ORG-02.04 | List folder notes | M | M | - | - | - | No native flow |
| ORG-02.05 | Manage folder automations | M | M | - | - | - | No native flow |
| ORG-03.01 | Choose folder model | M | M | - | - | - | No native flow |
| ORG-03.02 | Folder instructions | M | M | - | - | - | No native flow |
| ORG-03.03 | Folder knowledge | M | M | - | - | - | No native flow |
| ORG-03.04 | Project preferences | M | M | - | - | - | No native flow |
| ORG-04.01 | List notes | M | M | - | - | - | No native flow |
| ORG-04.02 | Create note | M | M | - | - | - | No native flow |
| ORG-04.03 | Rich-text edit | M | M | - | - | - | No native flow |
| ORG-04.04 | AI-assisted edit | M | M | - | - | - | No native flow |
| ORG-04.05 | Delete note | M | M | - | - | - | No native flow |
| ORG-04.06 | Search notes | M | M | - | - | - | No native flow |
| ORG-04.07 | Pin note | M | M | - | - | - | No native flow |
| ORG-04.08 | Tag note | M | M | - | - | - | No native flow |
| ORG-04.09 | Manage pages | M | M | - | - | - | No native flow |
| ORG-04.10 | Link conversation | M | M | - | - | - | No native flow |
| ORG-04.11 | Import note | M | M | - | - | - | No native flow |
| ORG-04.12 | Export note | M | M | - | - | - | No native flow |
| ORG-04.13 | Share note | M | M | - | - | - | No native flow |
| ORG-05.01 | Concurrent note editing | M | M | - | - | - | No native flow |
| ORG-05.02 | Note presence | M | M | - | - | - | No native flow |
| ORG-05.03 | Note comments | M | M | - | - | - | No native flow |
| ORG-06.01 | Create project task | M | M | - | - | - | No native flow |
| ORG-06.02 | Assign task | M | M | - | - | - | No native flow |
| ORG-06.03 | Read task history | M | M | - | - | - | No native flow |
| ORG-06.04 | Change task status | M | M | - | - | - | No native flow |
| ORG-06.05 | Link project chat | M | M | - | - | - | No native flow |
| ORG-07.01 | Create event | M | M | - | - | - | No native flow |
| ORG-07.02 | Edit event | M | M | - | - | - | No native flow |
| ORG-07.03 | Delete event | M | M | - | - | - | No native flow |
| ORG-07.04 | Find event | M | M | - | - | - | No native flow |
| ORG-07.05 | RSVP | M | M | - | - | - | No native flow |
| ORG-07.06 | Share calendar | M | M | - | - | - | No native flow |
| ORG-08.01 | Subscribe calendar | M | M | - | - | - | No native flow |
| ORG-08.02 | CalDAV connection | M | M | - | - | - | No native flow |
| ORG-08.03 | Import ICS | M | M | - | - | - | No native flow |
| ORG-08.04 | Publish ICS | M | M | - | - | - | No native flow |
| ORG-08.05 | Calendar sync | M | M | - | - | - | No native flow |
| ORG-09.01 | Read inbox | M | M | - | - | - | No native flow |
| ORG-09.02 | Show unread count | M | M | - | - | - | No native flow |
| ORG-09.03 | Manage notification preferences | M | M | - | - | - | No native flow |
| ORG-09.04 | Configure delivery target | M | M | - | - | - | No native flow |
| ORG-10.01 | List channels | M | M | - | - | - | No native flow |
| ORG-10.02 | Send direct message | M | M | - | - | - | No native flow |
| ORG-10.03 | Invite member | M | M | - | - | - | No native flow |
| ORG-10.04 | Mute channel | M | M | - | - | - | No native flow |
| ORG-10.05 | Manage membership | M | M | - | - | - | No native flow |
| ORG-11.01 | Send channel message | M | M | - | - | - | No native flow |
| ORG-11.02 | Open thread | M | M | - | - | - | No native flow |
| ORG-11.03 | React | M | M | - | - | - | No native flow |
| ORG-11.04 | Pin message | M | M | - | - | - | No native flow |
| ORG-11.05 | Mention channel member | M | M | - | - | - | No native flow |
| ORG-11.06 | Channel webhook | M | M | - | - | - | No native flow |
| ORG-11.07 | Invoke channel model | M | M | - | - | - | No native flow |
| ORG-12.01 | Encrypted channel access | M | M | - | - | - | No native flow |
| ORG-13.01 | Create team | M | M | - | - | - | No native flow |
| ORG-13.02 | Find team | M | M | - | - | - | No native flow |
| ORG-13.03 | Set team role | M | M | - | - | - | No native flow |
| ORG-13.04 | Create subteam | M | M | - | - | - | No native flow |
| ORG-13.05 | Archive team | M | M | - | - | - | No native flow |
| ORG-14.01 | Share workspace resource | M | M | - | - | - | No native flow |
| ORG-14.02 | Pin for team | M | M | - | - | - | No native flow |
| ORG-14.03 | Change team visibility | M | M | - | - | - | No native flow |
| ORG-15.01 | Home dashboard | M | M | - | - | - | No native flow |
| ORG-15.02 | Read activity | M | M | - | - | - | No native flow |
| ORG-15.03 | Cross-resource search | M | M | - | - | - | No native flow |
| ORG-15.04 | Open playground | M | M | - | - | - | No native flow |
| ORG-15.05 | Experiment with model | M | M | - | - | - | No native flow |

## ACCT

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| ACCT-01.01 | Edit display name | M | M | - | - | - | No native flow |
| ACCT-01.02 | Upload profile photo | M | M | - | - | - | No native flow |
| ACCT-01.03 | Set timezone | M | M | - | - | - | No native flow |
| ACCT-01.04 | Update status | M | M | - | - | - | No native flow |
| ACCT-01.05 | Change banner | M | M | - | - | - | No native flow |
| ACCT-02.01 | Change password | I | P | - | SessionLab | K | AccountPassword submits current and new passwords and requests sign-out. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| ACCT-02.02 | Link OAuth account | M | M | - | - | - | No native flow |
| ACCT-02.03 | Unlink OAuth account | M | M | - | - | - | No native flow |
| ACCT-03.01 | Sync user settings | M | M | - | - | - | No native flow |
| ACCT-03.02 | Set custom instructions | M | M | - | - | - | No native flow |
| ACCT-03.03 | Edit variables | M | M | - | - | - | No native flow |
| ACCT-03.04 | Set personalization defaults | M | M | - | - | - | No native flow |
| ACCT-03.05 | Select locale | M | M | - | - | - | No native flow |
| ACCT-03.06 | Personalized suggestions | M | M | - | - | - | No native flow |
| ACCT-04.01 | Enable persistent memory | M | M | - | - | - | No native flow |
| ACCT-04.02 | View memories | V | I | - | OptionsLab | K | ChatOptionsLabTest v0.14.0 add, list, update, reload and delete. MemorySettingsUiTest exercised controls separately. |
| ACCT-04.03 | Create memory | V | I | - | OptionsLab | K | ChatOptionsLabTest v0.14.0 add, list, update, reload and delete. MemorySettingsUiTest exercised controls separately. |
| ACCT-04.04 | Edit memory | V | I | - | OptionsLab | K | ChatOptionsLabTest v0.14.0 add, list, update, reload and delete. MemorySettingsUiTest exercised controls separately. |
| ACCT-04.05 | Delete memory | V | I | - | OptionsLab | K | ChatOptionsLabTest v0.14.0 add, list, update, reload and delete. MemorySettingsUiTest exercised controls separately. |
| ACCT-04.06 | Search memory | P | I | - | MemoryUi | K | Local content and path filtering. No server semantic search. |
| ACCT-04.07 | Reset memory | M | M | - | - | - | No native flow |
| ACCT-04.08 | Export memory | M | M | - | - | - | No native flow |
| ACCT-04.09 | Sync memory | M | M | - | - | - | No native flow |
| ACCT-05.01 | Delete all conversations | M | M | - | - | - | No native flow |
| ACCT-05.02 | Read user usage | M | M | - | - | - | No native flow |
| ACCT-06.01 | List API keys | I | P | - | AccountSecurity | K | AccountApiKeys displays the single key hint exposed by Open WebUI. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| ACCT-06.02 | Create API key | I | P | - | AccountSecurity | K | AccountApiKeys supports creation and secret reveal. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| ACCT-06.03 | Delete API key | I | P | - | AccountSecurity | K | AccountApiKeys checks key identity before deletion. [v0.14 Android protocol test](../test-infrastructure/openwebui/BROWSER_SESSION_LAB.md#account-controls-on-open-webui-014). Settings and login UI checks pending. |
| ACCT-07.01 | Authorize external app | M | M | - | - | - | No native flow |
| ACCT-07.02 | List connected apps | M | M | - | - | - | No native flow |
| ACCT-07.03 | Revoke authorization | M | M | - | - | - | No native flow |

## NATIVE

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| NATIVE-01.01 | Light theme | V | V | - | - | - | NATIVE-01 device review and typography test |
| NATIVE-01.02 | Dark theme | V | V | - | - | - | NATIVE-01 device review and typography test |
| NATIVE-01.03 | Follow system theme | I | I | - | - | - | See family |
| NATIVE-01.04 | Application font | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.05 | Independent chat font | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.06 | Code font | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.07 | Chat text size | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.08 | Line spacing | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.09 | Live typography preview | V | V | - | - | - | NATIVE-01 device review and typography test |
| NATIVE-01.10 | Reset typography | V | V | - | Type | - | NATIVE-01 device review and typography test |
| NATIVE-01.11 | Offline fonts | V | V | - | - | - | NATIVE-01 device review and typography test |
| NATIVE-01.12 | Font notices | I | I | - | - | - | See family |
| NATIVE-01.13 | Android text scaling | I | I | - | - | - | See family |
| NATIVE-01.14 | Compact spacing | I | I | - | - | - | See family |
| NATIVE-01.15 | Composer animation preference | I | I | - | - | - | See family |
| NATIVE-01.16 | Hide keyboard after send | I | I | - | - | - | See family |
| NATIVE-01.17 | Adaptive sidebar | I | I | - | - | - | See family |
| NATIVE-01.18 | Gesture dismissal | V | V | V | Sidebar | - | folder-release.mp4 close and reopen |
| NATIVE-01.19 | Search restoration | I | I | - | History | - | See family |
| NATIVE-01.20 | Predictive back | I | I | - | - | - | See family |
| NATIVE-01.21 | Code display preferences | M | M | - | - | - | No native flow |
| NATIVE-01.22 | Accessibility preferences | M | M | - | - | - | No native flow |
| NATIVE-01.23 | Cache management | M | M | - | - | - | No native flow |
| NATIVE-01.24 | Diagnostics | M | M | - | - | - | No native flow |
| NATIVE-01.25 | About screen | P | P | - | - | - | Settings attribution only |
| NATIVE-01.26 | Choose startup suggestions | I | I | - | - | - | See family |
| NATIVE-01.27 | Select color palettes and preview | V | V | P | Themes | K | ThemePaletteUiTest and ThemeRestartLabTest on API 37. Selected all 14 in both modes and reviewed chat captures |
| NATIVE-01.28 | Customize accent and tint | V | V | - | Themes | K | ThemePaletteUiTest and ThemeRestartLabTest. HEX, slider, contrast, tint, process restart and reset on API 37 |
| NATIVE-01.29 | System dynamic colors | I | I | - | Themes | - | API 37 light and dark chat captures; older devices and wallpaper changes need review |
| NATIVE-02.01 | Android notifications | M | M | - | - | - | No native flow |
| NATIVE-02.02 | Widget | M | M | - | - | - | No native flow |
| NATIVE-02.03 | Quick Settings tile | M | M | - | - | - | No native flow |
| NATIVE-02.04 | App shortcut | M | M | - | - | - | No native flow |
| NATIVE-02.05 | Biometric protection | M | M | - | - | - | No native flow |
| NATIVE-02.06 | Assistant role | M | M | - | - | - | No native flow |
| NATIVE-02.07 | Check client updates | M | M | - | - | - | No native flow |
| NATIVE-02.08 | Tasker action | M | M | - | - | - | No native flow |

## ADMIN

| ID | Check | Function | UI | Motion | Test | Shared | Evidence or gap |
|---|---|---|---|---|---|---|---|
| ADMIN-01.01 | Search users | M | M | - | - | - | No native flow |
| ADMIN-01.02 | Add user | M | M | - | - | - | No native flow |
| ADMIN-01.03 | Invite user | M | M | - | - | - | No native flow |
| ADMIN-01.04 | Preview user | M | M | - | - | - | No native flow |
| ADMIN-01.05 | Assign role | M | M | - | - | - | No native flow |
| ADMIN-01.06 | Approve registration | M | M | - | - | - | No native flow |
| ADMIN-01.07 | Archive user | M | M | - | - | - | No native flow |
| ADMIN-01.08 | Remove user | M | M | - | - | - | No native flow |
| ADMIN-02.01 | Create group | M | M | - | - | - | No native flow |
| ADMIN-02.02 | Edit group | M | M | - | - | - | No native flow |
| ADMIN-02.03 | Delete group | M | M | - | - | - | No native flow |
| ADMIN-02.04 | Assign member | M | M | - | - | - | No native flow |
| ADMIN-02.05 | Set default permissions | M | M | - | - | - | No native flow |
| ADMIN-02.06 | Set user grants | M | M | - | - | - | No native flow |
| ADMIN-02.07 | Preview effective grants | M | M | - | - | - | No native flow |
| ADMIN-03.01 | Revoke user sessions | M | M | - | - | - | No native flow |
| ADMIN-03.02 | Rotate user API key | M | M | - | - | - | No native flow |
| ADMIN-03.03 | Revoke user API key | M | M | - | - | - | No native flow |
| ADMIN-04.01 | Registration policy | M | M | - | - | - | No native flow |
| ADMIN-04.02 | Default role | M | M | - | - | - | No native flow |
| ADMIN-04.03 | LDAP policy | M | M | - | - | - | No native flow |
| ADMIN-04.04 | SSO policy | M | M | - | - | - | No native flow |
| ADMIN-04.05 | SCIM policy | M | M | - | - | - | No native flow |
| ADMIN-04.06 | MFA policy | M | M | - | - | - | No native flow |
| ADMIN-04.07 | Session policy | M | M | - | - | - | No native flow |
| ADMIN-05.01 | Enable model | M | M | - | - | - | No native flow |
| ADMIN-05.02 | Set global default | M | M | - | - | - | No native flow |
| ADMIN-05.03 | Configure router | M | M | - | - | - | No native flow |
| ADMIN-05.04 | Configure task model | M | M | - | - | - | No native flow |
| ADMIN-06.01 | Add provider | M | M | - | - | - | No native flow |
| ADMIN-06.02 | Verify connection | M | M | - | - | - | No native flow |
| ADMIN-06.03 | Discover models | M | M | - | - | - | No native flow |
| ADMIN-06.04 | Download model | M | M | - | - | - | No native flow |
| ADMIN-06.05 | Load model | M | M | - | - | - | No native flow |
| ADMIN-06.06 | Unload model | M | M | - | - | - | No native flow |
| ADMIN-06.07 | Sync models | M | M | - | - | - | No native flow |
| ADMIN-07.01 | Extraction settings | M | M | - | - | - | No native flow |
| ADMIN-07.02 | Embedding settings | M | M | - | - | - | No native flow |
| ADMIN-07.03 | Retrieval settings | M | M | - | - | - | No native flow |
| ADMIN-07.04 | Rebuild index | M | M | - | - | - | No native flow |
| ADMIN-07.05 | Web search policy | M | M | - | - | - | No native flow |
| ADMIN-07.06 | Reset document store | M | M | - | - | - | No native flow |
| ADMIN-08.01 | Add external store | M | M | - | - | - | No native flow |
| ADMIN-08.02 | Edit external store | M | M | - | - | - | No native flow |
| ADMIN-08.03 | Verify external store | M | M | - | - | - | No native flow |
| ADMIN-08.04 | Map sources | M | M | - | - | - | No native flow |
| ADMIN-08.05 | Delete external store | M | M | - | - | - | No native flow |
| ADMIN-09.01 | Configure speech engine | M | M | - | - | - | No native flow |
| ADMIN-09.02 | Set default voice | M | M | - | - | - | No native flow |
| ADMIN-09.03 | Configure transcription engine | M | M | - | - | - | No native flow |
| ADMIN-10.01 | Image provider | M | M | - | - | - | No native flow |
| ADMIN-10.02 | Video provider | M | M | - | - | - | No native flow |
| ADMIN-10.03 | Default generation model | M | M | - | - | - | No native flow |
| ADMIN-10.04 | Verify generation provider | M | M | - | - | - | No native flow |
| ADMIN-11.01 | Tool server settings | M | M | - | - | - | No native flow |
| ADMIN-11.02 | Terminal settings | M | M | - | - | - | No native flow |
| ADMIN-11.03 | Configure code interpreter | M | M | - | - | - | No native flow |
| ADMIN-11.04 | Configure subagents | M | M | - | - | - | No native flow |
| ADMIN-12.01 | Configure pipelines | M | M | - | - | - | No native flow |
| ADMIN-12.02 | Global filters | M | M | - | - | - | No native flow |
| ADMIN-12.03 | Global actions | M | M | - | - | - | No native flow |
| ADMIN-12.04 | Function schema validation | M | M | - | - | - | No native flow |
| ADMIN-13.01 | Instance defaults | M | M | - | - | - | No native flow |
| ADMIN-13.02 | Translation options | M | M | - | - | - | No native flow |
| ADMIN-13.03 | Announcements | M | M | - | - | - | No native flow |
| ADMIN-13.04 | Interface visibility | M | M | - | - | - | No native flow |
| ADMIN-13.05 | Feature flags | M | M | - | - | - | No native flow |
| ADMIN-13.06 | Admin version info | M | M | - | - | - | No native flow |
| ADMIN-14.01 | Inspect event catalog | M | M | - | - | - | No native flow |
| ADMIN-14.02 | Add webhook | M | M | - | - | - | No native flow |
| ADMIN-14.03 | Edit webhook | M | M | - | - | - | No native flow |
| ADMIN-14.04 | Delete webhook | M | M | - | - | - | No native flow |
| ADMIN-14.05 | Set outbound event filters | M | M | - | - | - | No native flow |
| ADMIN-15.01 | Export configuration | M | M | - | - | - | No native flow |
| ADMIN-15.02 | Import configuration | M | M | - | - | - | No native flow |
| ADMIN-15.03 | Database maintenance | M | M | - | - | - | No native flow |
| ADMIN-15.04 | Data export | M | M | - | - | - | No native flow |
| ADMIN-15.05 | Data import | M | M | - | - | - | No native flow |
| ADMIN-16.01 | Admin usage dashboard | M | M | - | - | - | No native flow |
| ADMIN-16.02 | Token costs | M | M | - | - | - | No native flow |
| ADMIN-16.03 | Model analytics | M | M | - | - | - | No native flow |
| ADMIN-16.04 | User analytics | M | M | - | - | - | No native flow |
| ADMIN-16.05 | Session traces | M | M | - | - | - | No native flow |
| ADMIN-16.06 | Event analytics | M | M | - | - | - | No native flow |
| ADMIN-17.01 | Moderate feedback | M | M | - | - | - | No native flow |
| ADMIN-17.02 | View leaderboard | M | M | - | - | - | No native flow |
| ADMIN-17.03 | Review evaluation history | M | M | - | - | - | No native flow |
| ADMIN-17.04 | Export ratings | M | M | - | - | - | No native flow |
| ADMIN-18.01 | Instance apps | M | M | - | - | - | No native flow |
| ADMIN-18.02 | Enterprise policies | M | M | - | - | - | No native flow |
| ADMIN-18.03 | Team administration | M | M | - | - | - | No native flow |
