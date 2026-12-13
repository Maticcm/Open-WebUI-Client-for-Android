# Release defect backlog

Track each unresolved gate separately from the historical review in [UI audit](UI_UX_AUDIT.md). A production release requires independent retesting. Current P0 and P1 risks remain release gates even when a narrow regression passes.

| ID | Priority | Status | Reproduction and exit evidence |
|---|---|---|---|
| I1 | P0 | Fix under verification | Start dictation, switch chats during transcription, change a file or share text. Check no unintended send on both auto-send settings. VoiceLabTest covers controllers and the pending-send auto-send guard. Repeat via UI with a real microphone. |
| I2 | P1 | Open | Start automatic playback during a stream, pause, change chats and interrupt audio. A disposable API 24 route test verifies restoration of both initial speaker states. Verify stop and focus on a physical device. |
| I3 | P1 | Partial | Delete the active chat with a pending upload, return to a separate draft, rotate and switch accounts. Verify no file or text crosses accounts. Only the single-chat draft path has device evidence. |
| I4 | P2 | Partial | Compare model, attachment, audio and settings overlays in light and dark. Verify alignment, motion and accessibility against reference screenshots. |
| I5 / S4 | P1 | Open | Repeat composer focus, Back, sidebar and search. Branch-plain trace missed 39 of 51 frames. Retest against the performance budgets with release builds. |
| I6 | P1 | Partial | Standard voice buffers up to three detected turns while the chat or transcription is busy. It pauses the microphone at the limit, processes accepted turns, then resumes. If the selected model changes, it places the affected transcript in the draft for review, but remaining buffered audio is cleared. Deterministic API 37 tests check ordering and resumed capture, and the v0.14 lab checks one-turn voice and text-turn recovery. These do not prove exactly-once delivery for overlapping real audio, and speech during the explicit microphone pause is not captured. Disconnect and backgrounding still clear buffered audio. Capture uses Android's non-blocking read; emulator cancellation/restart and injected frame-reader silence, partial and error cases pass. OEM failures, physical routing, process death and live realtime disconnect remain open. |
| I7 | P1 | Open | Exercise every missing or partial ledger row with admin and restricted accounts. Preserve the full denominator. |
| I8 | P1 | Open | Run TalkBack, large text, reduced motion and keyboard traversal across phone and tablet. Check compact target bounds and all dialogs. |
| S5 | P2 | Partial | Keep the sidebar open past midnight and change time zone. DST tests pass. Live transition remains unverified. |
| C1 | P1 | Open | Select a sibling on two devices between read and write. The API lacks conditional cursor writes. Verify reconciliation without losing nodes. |
| S1–S3 | P0/P1 | Narrow cases resolved | Shared input during dictation, folder persistence and offline retry have regression evidence in the UI audit. Retain the broader I1 and I3 gates. |

| C2 | P1 | Partial | Lost-acknowledgement recovery persists an encrypted session-bound record and matches the exact user message without replay. Clearing now compares the exact encrypted record inside the storage transaction so an older completion cannot remove a newer one. API 37 tests cover replacement and stale cleanup (`pending-cas-race.txt`) and both new and existing chat recovery against v0.14 (`pending-cas-recovery.txt`). A forced process kill after a committed v0.14 write also recovered without replay, `c2-kill-clean-stage2.txt`. Other server versions, cross-process races and failure timings remain unverified. Evidence files are under `D:/Tools/Android-Codex/evidence/verify-current/`. |

| W1 | P1 | Partial | A session-bound journal records confirmed import counts and displays an interruption warning after restart. A seeded recovery test passed. Actual process kill during a server write and safe resume remain unverified. |

| I9 | P1 | Partial | Dialog window status bar icon contrast follows app appearance. Rename checked in both themes and with IME on API 37. Verify more overlays and Android versions before closing. |

| I10 | P2 | Open | Mermaid Gantt date labels overlap at phone width in `verify-current/handoff-mermaid-light.png`. Evaluate adaptive sizing and accessible alternatives without changing diagram semantics. The isolated renderer's security and portability limitations are documented in [the renderer assessment](architecture/MERMAID_RENDERER_AUDIT.md). |

| C3 | P1 | Partial | A chat opened while a server run is active blocks conflicting edits and sends and offers refresh. Voice dictation preserves the draft instead of auto-sending. An API 37 test checked the actual v0.14 run endpoint and simulated a running response to verify draft preservation and refresh (`verify-current/active-run-test.txt`). Unknown run status remains permissive and concurrent starts after the check are not prevented. Verify actual multi-device races and recovery before claiming synchronization parity. |
