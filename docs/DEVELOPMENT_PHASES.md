# Android and iOS development phases

The target is verified Open WebUI parity on Android and iOS. Android Beta 2 and the iOS development branch are the starting points. The phase map assigns all 632 current requirements once. A range includes every requirement in each named family. The [Android ledger](NATIVE_REQUIREMENTS.md) and [iPhone ledger](IOS_REQUIREMENTS.md) remain the sources for live counts and evidence. Use the [feature inventory](NATIVE_FEATURE_PARITY.md) for the upstream contracts and the [defect backlog](DEFECT_BACKLOG.md) for significant regressions.

**Phase 1, connection and account access, is active.** Work verified before the phase plan keeps its evidence. Phases 2–10 are queued.

## How a phase closes

1. Read the applicable upstream contracts and assign the shared code, Android UI and iOS UI to separate owners. Build complete workflows in parallel within the current phase. Shared code and tests go through main and the [tested sync](architecture/FUTURE_IOS_SUPPORT.md#ownership-and-synchronization) into ios.
2. Finish the planned functionality, UI, accessibility, motion and performance work on both platforms before starting the phase's build and test batch. Run an intermediate check only to resolve a build, API or integration dependency.
3. Build both apps from the same verified shared revision. Run focused automated checks and the paired journeys below against real, disposable Open WebUI instances. Use the emulator or simulator for repeatable journeys and physical hardware for behaviors that depend on device signing, hardware or OS entitlement.
4. Batch significant defects and relevant regressions, then rebuild and retest the affected journeys. Review the changed screens in light and dark mode. Cover large text, screen-reader focus, insets, keyboard and reduced motion where the phase changes those interactions. Measure the changed performance paths with the [existing budgets](PERFORMANCE_AUDIT.md).
5. Record builds, platform versions, server versions and evidence in the existing ledgers and [progress log](GOAL_PROGRESS.md). A phase closes when the applicable flows work on both platforms and the open significant defects for that phase are resolved. If a necessary environment or provider is unavailable, record the prerequisite and finish the other work in the phase. Keep the next phase queued until the current gate passes.

Platform-specific requirements need the appropriate native capability. Document the upstream and OS evidence for any requirement that genuinely does not apply. Distinguish a local fixture, real server transport and physical hardware in the test record.

## 1. Connection and account access

**Scope.** CONNECT, AUTH, MODEL-01, ACCT-02, ACCT-06 and ACCT-07. 50 requirements.

- Close iPhone server discovery, profile switching, secure session storage and foreground expiry recovery. Bring supported password, LDAP, browser sign-in, MFA, approval and account access flows to both platforms. Respect effective grants and support API keys and authorized apps where available.
- **Paired gate.** Connect to a prefixed HTTPS server and a private HTTP lab, confirm or decline HTTP, sign in through configured methods and reopen a signed session. Switch between two profiles with similar names and isolated data. Revoke a session and recover without exposing credentials or routing activity to the wrong server. Verify a restricted and empty model catalog.

## 2. Daily chat and generation continuity

**Scope.** CHAT-01–06, CHAT-10–11, CHAT-20, CHAT-22 and MODEL-02–03. 54 requirements.

- Complete saved and temporary chat, drafts, model browsing and defaults, starter prompts, parameters, streaming, background generation and the follow-up queue. Share reconciliation, event decoding and draft rules. Keep the keyboard and scrolling stable under streaming.
- **Paired gate.** Create three turns across both clients, change models, leave and rejoin a live reply, queue a follow-up, stop the server run, interrupt a connection and restart with an unsent draft. Compare the independent server graph and run outcomes. Temporary turns stay out of server history.

## 3. Message actions, history and conversation organization

**Scope.** CHAT-07–09, CHAT-12–19, CHAT-21, CHAT-23 and ORG-01–03. 76 requirements.

- Complete edit, regenerate, continue, delete, sibling navigation and forks. Bring search, generated titles, folders, tags, pinning, archive, sharing, comments, ratings and import/export to both clients. Check menu placement, long-press and destructive confirmations.
- **Paired gate.** Edit and fork a multi-turn chat on each client, reopen both paths, and compare active cursors and message identities. Search for body text, move the chat to a folder, pin and archive it, and preserve its draft. Open an authorized share, reject restricted access, then verify an import/export round trip.

## 4. Reading, appearance and rich content

**Scope.** RENDER-01–06 and NATIVE-01. 64 requirements.

- Close Markdown, tables, syntax, equations, diagrams, citations, reasoning and native image/video reading. Share tokens and typography preferences, use native controls and apply appearance consistently. Address measured long-reply, table and keyboard performance problems as part of implementation.
- **Paired gate.** Stream and reopen the same representative reply with code, table, math, diagram, citation and media in both themes. Confirm exact code copying, independent conversation fonts, contrast and large text. Compare scrolling and keyboard behavior against the existing budgets.

## 5. Attachments, vision and generated media

**Scope.** MEDIA-01–06. 26 requirements.

- Complete picker, camera, draft previews, upload and processing, account file management, retrieval and generated image/video export. Share receipts and validation and isolate system pickers, permissions and destinations.
- **Paired gate.** Pick documents and photos, capture an image on supported hardware, cancel and retry one interrupted upload, and verify file IDs and bytes. Use an actual vision-capable model and a configured real media provider. Preview and export generated output to an independent destination. Check a denied upload and account switch.

## 6. Voice and hands-free interaction

**Scope.** MEDIA-07–08. 40 requirements.

- Port dictation, real input visualization, server and on-device speech, playback controls, Standard and Realtime calls, transcript, interruption and routing. Share submission guards and turn state. Keep audio session, capture, permissions and routing platform-native.
- **Paired gate.** Dictate, edit and send, read an incremental reply and complete a two-turn call using configured speech engines. Confirm mute, interruption, device route, recovery and conversation identity. Verify physical audio, including Bluetooth, and use a realtime-enabled server for the realtime gate.

## 7. Workspace and model authoring

**Scope.** MODEL-04–07 and WORK. 86 requirements.

- Build model profiles and presets, prompts, knowledge, skills, tools and functions. Use common permission and version checks. Provide native editing, validation, search, preview and safe import/export.
- **Paired gate.** An owner creates a model preset and a knowledge-backed prompt, imports and restores a resource, then exposes it to an authorized member. A restricted account cannot mutate it. Open the saved objects from both platforms and verify server state after edits.

## 8. Tools, extensions and agent workflows

**Scope.** EXT and RENDER-07–10. 53 requirements.

- Complete web search, retrieval, model tools, MCP, OpenAPI, server interpreter, task and agent state, machines, and automations. Use server-side execution and explicit consent. Render interactive content via supported native contracts with permission checks.
- **Paired gate.** Invoke search and retrieval, reject and approve a fixture tool request, and read a real server result. Inspect and cancel an active job and retrieve an output artifact. Verify supported tools with a restricted account. Interactive MCP needs a safe native renderer and compatible server fixture.

## 9. Collaboration, productivity and personalization

**Scope.** ORG-04–15 and ACCT-01, ACCT-03–05. 84 requirements.

- Complete notes, projects, events, channels, notifications inbox, teams, user profile, preferences, memory and data controls. Share collaboration state and handle conflicts without losing edits.
- **Paired gate.** Two accounts update a shared project and note, exchange a channel message and inspect an event. Verify access changes on a separate client and preserve edits after a reconnect. Sync personalization and memory, then export or remove scoped test data.

## 10. Administration, system integration and release readiness

**Scope.** ADMIN and NATIVE-02. 99 requirements.

- Implement role-aware administration for users, groups, policy, providers, extraction and stores, media, pipelines, integrations, events, analytics, moderation and import/export. Finish native OS entry points, notifications, biometrics, shortcuts and update checking where applicable.
- **Paired gate.** In an isolated admin lab, change a setting and provider, update grants, revoke a session, confirm an audit event and restore the configuration. Verify denied access with a regular account. Exercise platform entry points through the actual OS. Run the signed Android upgrade and signed iPhone install, and do the final cross-phase regression, accessibility and performance review before declaring parity.
