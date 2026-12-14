# Mobile feature and performance inventory

14 December 2026 · [Android and shared core](https://github.com/Maticcm/OpenWebUI-Mobile/tree/26c35f4385cfcd1845a0e692344c6b143f7d0d23) · [iPhone](https://github.com/Maticcm/OpenWebUI-Mobile/tree/8dd9222a620914dae6785e141ce959dd29871b1f/iosApp) · iPhone core `67e8d45`

This snapshot prioritizes gaps alongside the [roadmap](../ROADMAP.md). Only the [acceptance ledger](NATIVE_REQUIREMENTS.md) and [platform evidence](PLATFORMS.md) determine parity. These rows overlap and must never be added to those counts.

**Runtime verified** covers only the named journey and environment. **Implemented** means the flow exists and needs runtime evidence. **Partial** means part of the workflow exists. **Missing** means no usable path was found in the reviewed revision. **Blocked** identifies a specific dependency. **Excluded** records a scope decision. iPhone results below refer to vphone unless stated otherwise.

Follow-up Android evidence covers [server background turns](GOAL_PROGRESS.md#server-background-turns). The earlier revision above is the comparison baseline.

## What to adapt

[Conduit's mobile overview](https://conduit.mobile/) and [feature list](https://github.com/cogwheel0/conduit/tree/3f43468cc91c835a79dc6e3ff996fb84e946c10a) describe keeping the reader's place during streaming, reusing uploads, launching common actions from the home screen and hiding unavailable Workspace sections. The following source patterns are worth testing in our native clients. No comparative device benchmark was performed.

| Reference | Proposed behavior and failure test |
|---|---|
| [Active chats](https://github.com/cogwheel0/conduit/blob/3f43468cc91c835a79dc6e3ff996fb84e946c10a/packages/conduit_core/lib/providers/app_providers_active_chats_sync.dart) and [upstream sidebar](https://github.com/open-webui/open-webui/blob/f8e9e6cef585b4bb83029d717ac4bef47ddb2a28/src/lib/components/layout/Sidebar.svelte#L1221) | Refresh active IDs on sign-in and reconnect. Apply account-scoped events between reads. Start a second run while a stale refresh is pending and verify the newer indicator survives. |
| [Large Markdown block layout](https://github.com/cogwheel0/conduit/blob/3f43468cc91c835a79dc6e3ff996fb84e946c10a/lib/shared/widgets/markdown/renderer/chunked_block_column.dart) | Measure parsing separately from first layout. Compare one large paragraph with equally long text split into thousands of blocks. Test bounded composition while preserving scroll position, selection and copy. |
| [Socket notification listener](https://github.com/cogwheel0/conduit/blob/3f43468cc91c835a79dc6e3ff996fb84e946c10a/lib/features/notifications/providers/notification_socket_listener.dart) and [delivery guide](https://conduit.mobile/docs/push-notifications/) | Deduplicate socket and push delivery by account and event. Suppress the visible chat and hide sensitive content. Test local delivery separately from closed-app delivery. Investigate user-operated UnifiedPush on Android. No project relay. |
| [Open WebUI connections](https://conduit.mobile/docs/open-webui/) | Distinguish an expired proxy session from an invalid Open WebUI login. Test proxy renewal and mismatched fallback hosts without forwarding credentials to an unverified origin. |

## Priority 1 · Reliability and performance

| Journey | Android | iPhone | Next acceptance check |
|---|---|---|---|
| Save and reopen a text chat | Runtime verified · CHAT-01.01–02 | [Runtime verified](PLATFORMS.md#saved-conversations-on-14-december-2026) | Edit the same conversation on three clients, then compare graph IDs and selected branches. |
| Finish a reply after losing the observer | [Runtime verified](GOAL_PROGRESS.md#server-background-turns) for an Android submission and a force-stop | Partial · [direct stream](https://github.com/Maticcm/OpenWebUI-Mobile/blob/8dd9222a620914dae6785e141ce959dd29871b1f/iosApp/composeApp/src/iosMain/kotlin/DarwinChat.kt) retains partial text | Initiate on each phone, switch chats, lock, interrupt connectivity and terminate the process. Reopen to one complete server reply. |
| Start and track simultaneous persistent generations across chats | [Runtime verified](GOAL_PROGRESS.md#server-background-turns) for two simultaneous chats on 0.14 | Missing | Discover both runs after relaunch. Cancel one by server identity while the other completes. Verify through a second client. |
| Queue and recover uncertain submissions | Partial · CHAT-06 queue operations passed and [process tests](../app/src/androidTest/java/com/maticcm/openwebuiclient/ChatProcessKillLabTest.kt) cover a lost acknowledgement | Partial · saved prompt and conflict review | Drop the acknowledgement before relaunch, reconcile before retry, then verify each queued turn appears exactly once. |
| Restore unsent text | [Runtime verified](GOAL_PROGRESS.md#android-draft-recovery) for checkpointed drafts | Partial · [isolated storage test](PLATFORMS.md#iphone-draft-storage) passed | Kill during the last edit. Check a signed HTTPS session, account boundaries and temporary-chat exclusion. |
| Offline library | Partial · CHAT-02.03–04 passed for a cached copy and retry | Missing · persistent drafts cover the editor only | Launch offline, search cached chats, open a result, clear that account's cache and reconnect. Keep sending opt-in. |
| Stream and scroll long answers | Partial · [large-stream parsing](../app/src/main/java/com/maticcm/openwebuiclient/ui/NativeMarkdown.kt) | Partial · [keyed messages and per-text parsing](https://github.com/Maticcm/OpenWebUI-Mobile/blob/8dd9222a620914dae6785e141ce959dd29871b1f/iosApp/composeApp/src/iosMain/kotlin/MainViewController.kt) | Measure a reader scrolled away from the latest token. Track parsing, frame times, memory after repeat opens and time to first displayed token. |

The [Android audit](PERFORMANCE_AUDIT.md#pixel-10-current-repeat) recorded 7.46–8.94% janky frames in five untraced Pixel 10 release runs. The drawer and search journey remains above its proposed 5% budget. Repeat paired runs with the same build type, host load, device, server and fixtures. Record cold and warm launch, first frame, usable editor, history open and search for 10, 100 and 1,000 chats. Separate cached and uncached results. Keep vphone, Apple simulator and physical iPhone measurements distinct.

## Next priorities

| Priority and workflow | Android | iPhone | Next acceptance check |
|---|---|---|---|
| 2 · Receive text and share a reply | Implemented · CHAT-23.03–04 | Missing | Preview the payload and confirm destination before submission. Extend to files and server-matched deep links. |
| 2 · Widgets, shortcuts and notifications | Missing · NATIVE-02.01–04 | Missing | Launch a draft without sending. Route a redacted notification to its account. Track APNs signing, entitlement and provider requirements separately. |
| 2 · Media and voice | Partial · MEDIA-01–08. Realtime verification blocked by disabled server configuration | Missing | Test a real upload, editable transcript, interrupted playback and model or chat changes. Keep [I1 and I2](DEFECT_BACKLOG.md) open. |
| 2 · Comparison, statistics and compaction | Missing · CHAT-10, CHAT-21.03–05, CHAT-22.02 | Missing | Stream two independently cancellable answers in tabs. Label measured timings separately from server token counts. |
| 2 · Rich responses | Partial · formatting tested, interactive MCP content blocked pending a safe native representation | Partial · [code copy passed](PLATFORMS.md#iphone-code-blocks), math and diagram source fallback | Test bounded native charts, tool details, citations and diagrams. Never execute arbitrary response scripts. |
| 3 · Workspace and tools | Partial · WORK-04 prompt CRUD passed, EXT-01 tool selection implemented | Missing | Start with prompt variables and server-authorized approvals. Verify denial and cancellation of MCP requests. |
| 3 · Notes, tasks, calendar, channels, terminal and agents | Missing for the complete workflows | Missing | Gate each entry by version and permission. Test offline note conflicts, channel replies, task results and terminal reconnect on supported servers. |
| 4 · Self-hosting and personalization | Partial · browser OIDC and [palette restart](GOAL_PROGRESS.md#android-theme-persistence) passed | Partial · [local sign-in](PLATFORMS.md#private-network-sign-in) | Verify proxy renewal, identity-safe fallback, validated theme import and accessibility. Assess optional tailnet connectivity and F-Droid build dependencies independently. |

Review the [UI audit](UI_UX_AUDIT.md) and [generation contract](NATIVE_FEATURE_PARITY.md#generation-and-realtime-contract) before changing these flows. Verify release builds separately from debug instrumentation.

## Explicitly excluded

- CarPlay, Android Auto, Apple Watch, Wear OS and companion hardware outside the available test environments.
- Windows, macOS and Linux desktop clients.
- System assistant replacement, floating system assistants and system-wide translation overlays. The existing NATIVE-02.06 row stays visible in the historical ledger. User-invoked shortcuts and sharing remain in scope.
- LibreChat, direct Ollama, LM Studio, OpenRouter or OpenAI-compatible connections, standalone Apple Intelligence or Android AICore chat, separate Hermes or other independent backends. Models, tools and agents exposed through Open WebUI remain eligible.
- A separate SSH client, project-operated notification relay, advertising, telemetry, mandatory developer accounts and unrestricted script execution.
