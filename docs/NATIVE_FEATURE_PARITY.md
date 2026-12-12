# Native feature parity

The local 2.0 development build uses Open WebUI as its server. The first end-to-end target is Open WebUI 0.14.0. Compatibility with 0.13.5 is tracked independently.

| Capability | Native behavior in this build | Verification or remaining work |
|---|---|---|
| Server profiles and connectivity | Add, select and remove profiles. Normalize URLs and preserve reverse proxy path prefixes. Show failures and require HTTP consent. | URL policy tests and a local Android upgrade check. Proxy authentication redirects still need a compatible flow. |
| Authentication | Password sign-in, encrypted per-profile session storage and local sign-out. | Password sign-in exercised against 0.14.0. OIDC, MFA completion and proxy-managed sign-in are pending. |
| Models | Native searchable picker fed by the signed-in account's catalog. | Model-picker UI and fixture catalog exercised. Capability metadata and per-model configuration remain pending. |
| Chat creation and sending | Compose message composer and server-persisted conversation. | Exercised on the Pixel 10 with Open WebUI 0.14.0. |
| Streaming and cancellation | HTTP SSE and completed JSON responses. Stop cancels the client request and leaves the saved prompt available for retry. | SSE parsing and cancellation tested with MockWebServer. Provider-level stop behavior varies. |
| Regeneration and branching | Regenerate the last reply or retry the last prompt as a new server-side sibling. | Shared branch selection and request payload tests. Branch switching and message editing remain pending. |
| History and management | Open server history, search loaded titles, rename and delete chats. | Native controls and server API integration. Full pagination, archive, folders and tags remain pending. |
| Text presentation | Native message bubbles, Markdown headings and lists, code blocks, tables, links, select/copy/share. | Prose exercised on the fixture. Full Markdown conformance, math and structured outputs remain pending. |
| Appearance and reading | Light, dark and system theme; message size, reply font, spacing, starter suggestions, composer animation and keyboard controls. | Preferences are local and persistent. |
| Android sharing | Import plain text into an editable draft and share a reply as plain text. | Image share, conversation export, Tasker/deep links and assistant integration remain pending. |
| Attachments, images and files | Integration pending. | Upload, retrieval, previews, camera and download flows need backend and device checks. |
| Voice, reasoning, citations and tools | Integration pending. | Render structured server data when supported. The client does not advertise these capabilities yet. |
| Knowledge, temporary chats and advanced parameters | Integration pending. | Add only after validating each server contract. |
| Account and system integrations | Manage connection and sign-in state. | Account profile editing, widgets, tile, biometrics, shortcuts and update workflows remain pending. |

[Open WebUI API](https://docs.openwebui.com/reference/api/) · [Open WebUI backend-controlled chat flow](https://docs.openwebui.com/reference/api-flow/) · [Issue traceability](ISSUE_TRACEABILITY.md)
