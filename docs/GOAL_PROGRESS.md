# Native client goal

Deliver all applicable upstream workflows in a production-quality native Compose Multiplatform client. Keep Android data and identity intact. Local v2.0 only, Matic authorship, no publication. The objective remains active until the independent final audit proves every gate.

## Current ledger

<!-- metrics:start -->
| Measure | Checks | Share |
|---|---:|---:|
| Functional implementation | 143/629 | 22.73% |
| Verified feature parity | 50/629 | 7.95% |
| UI completion | 50/629 | 7.95% |
| UX and animation verification | 3/629 | 0.48% |
| Automated test coverage | 57/629 | 9.06% |
| Multiplatform portability | 18/629 | 2.86% |

50 VERIFIED · 93 IMPLEMENTED · 13 PARTIAL · 471 MISSING · 2 BLOCKED · 0 NOT APPLICABLE
<!-- metrics:end -->

Run `python docs/check_parity.py --write` after reviewing evidence. The denominator includes blocked checks. Test mappings measure requirements with assertions. Shared logic credit does not imply iOS compilation. See [contracts](NATIVE_FEATURE_PARITY.md), [individual requirements](NATIVE_REQUIREMENTS.md), [defects](DEFECT_BACKLOG.md), [UI evidence](UI_UX_AUDIT.md), [performance](PERFORMANCE_AUDIT.md) and [platform investigation](architecture/FUTURE_IOS_SUPPORT.md).

## Active work

- CHAT-12.03 and CHAT-12.04. Add server body search with scoped requests, lazy snippets, retained local matches and explicit error recovery.
- Profile release keyboard transitions and the conversation drawer with Perfetto. Reproduce the high frame miss rate from the branch recordings.
- Migrate the first reusable Compose control and check iOS tooling feasibility.
- Next address streaming recovery, queued messages, unread state, generation options and voice persistence. All unfinished rows across chat, rendering, models, multimedia, voice, Workspace, identity, administration and integrations remain in scope. Use the individual ledger as the work queue.

## Verification checkpoint

At 4b12255 the local evidence set under D:/Tools/Android-Codex/evidence/upstream-reference included copy-api-labs.json, select-api-labs.json, branch-final.mp4 and branch-plain.txt. The last successful debug and release builds included e3f1421. JVM tests passed 60 cases. Android ran 17 passing checks plus a skipped live Whisper case before the final fade refinement. Lint had 22 warnings and zero errors. Prior commits include 8b8c0a9 for the ledger, fd682df for alternatives and a2a25b3 for revisions.

## Known blockers and recovery

The v0.14 lab has realtime disabled. Interactive MCP apps need safe native alternatives. Real Bluetooth, camera, physical frame pacing and iOS need separate validation. The cursor API lacks conditional writes. None prevents work on other requirements. Recheck Git status, Android tooling, running serial, lab health and measured results before resuming. Keep synthetic evidence and credentials outside Git. Never clear a profile to make tests pass.
