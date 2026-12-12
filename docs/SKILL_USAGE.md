# Skill usage for 2.0

| Skill | Applied decision |
|---|---|
| `using-agent-skills`, `spec-driven-development`, `planning-and-task-breakdown` | Mapped the two briefs into a portable domain, Android platform services, and native UI. The user's execution brief supplies phase authorization. |
| `android-architecture`, `api-and-interface-design` | Kept immutable state and service contracts in Kotlin common code. Android-specific storage, transport and presentation live in the app. |
| `source-driven-development`, `gradle-kotlin-dsl-doctor`, `kotlin-tooling-agp9-migration` | Checked the official compatibility tables. Kept AGP on the compatible 8.13 line for SDK 36 and used Google's dedicated Android-KMP library plugin. Consolidated duplicate DSL files. |
| `android-ui-engineering`, `adaptive`, `edge-to-edge`, `android-accessibility` | Composed native chat and its supporting surfaces with a shared palette, inset-aware input, and width-sensitive navigation. |
| `android-data-persistence`, `security-and-hardening`, `android-intent-security` | Designed per-server session isolation, authenticated keystore encryption, validated imported URLs, and narrowed the manifest. |
| `android-device-testing`, `android-e2e-verification`, `android-cli` | Verified the primary emulator through MCP before edits and used it for build/install/hierarchy/screenshot checks. |
| `test-driven-development`, `incremental-implementation` | Added targeted checks for URL normalization, HTTP consent, keystore envelope isolation, SSE, conversation history, branch selection, and model/composer actions. Used the Android 17 emulator to detect and correct the test runner's obsolete reflective input API. |
| `android-ui-engineering`, `android-accessibility` | Review found a narrow HTTP opt-in target. Made the full labelled row toggleable, added radio semantics for single-select settings, kept icon touch targets at 48 dp, and preserved system font scaling in addition to the user's reading size. |
| `android-intent-security`, `android-permissions-security` | Removed the wildcard HTTPS handler and the WebView's camera, storage and microphone permissions. Plain text sharing keeps external data in an editable draft. |
