# Native client goal

Deliver all applicable upstream workflows in a production-quality native Compose Multiplatform client. Keep Android data and identity intact. Local v2.0 only, Matic authorship, no publication. The objective remains active until the independent final audit proves every gate.

## Current ledger

<!-- metrics:start -->
| Measure | Checks | Share |
|---|---:|---:|
| Functional implementation | 145/629 | 23.05% |
| Verified feature parity | 52/629 | 8.27% |
| UI completion | 52/629 | 8.27% |
| UX and animation verification | 5/629 | 0.79% |
| Automated test coverage | 59/629 | 9.38% |
| Multiplatform portability | 21/629 | 3.34% |

52 VERIFIED · 93 IMPLEMENTED · 13 PARTIAL · 469 MISSING · 2 BLOCKED · 0 NOT APPLICABLE
<!-- metrics:end -->

Run `python docs/check_parity.py --write` after reviewing evidence. The denominator includes blocked checks. Test mappings measure requirements with assertions. Shared logic credit does not imply iOS compilation. See [contracts](NATIVE_FEATURE_PARITY.md), [individual requirements](NATIVE_REQUIREMENTS.md), [defects](DEFECT_BACKLOG.md), [UI evidence](UI_UX_AUDIT.md), [performance](PERFORMANCE_AUDIT.md) and [platform investigation](architecture/FUTURE_IOS_SUPPORT.md).

## Active work

- Verified CHAT-12.03 and CHAT-12.04 on the v0.14 Pixel 10 lab. Continue bulk read, unread state, Workspace prompt browsing and realtime turn recovery. Streaming recovery, queued text, generation parameters and every unfinished row in NATIVE_REQUIREMENTS.md remain in scope.
- Pixel 10 passes one matched Perfetto run per build. Repeat after further changes and resolve the Pixel 7 renderer issue. Trace scripts and analysis in 698bbc8, e2adda8 and 2ac19fa.
- Branch selection runs through common Compose (7d79e97 and 35f55db). An isolated ARM64 device framework compiled with xcross. iOS app and runtime checks remain outstanding.

## Verification checkpoint

At d6c5c23 the native server search and voice isolation builds passed debug, release, 70 JVM cases and 20 Android checks (opt-in Whisper excluded), lint 23 warnings, no errors. The search exit refinement 9ec09d6 passed debug and device replay. See UI_UX_AUDIT.md and D:/Tools/Android-Codex/evidence/upstream-reference/search-refined.mp4, search-api-labs.json and search-retry.mp4. Network changes 66e64c2, session guard 45f6ff7. The 83a780c voice queue now has six passing common tests. Full device integration and failure recovery under test.

## Known blockers and recovery

The v0.14 lab has realtime disabled. Interactive MCP apps need safe native alternatives. Real Bluetooth, camera, physical frame pacing and iOS need separate validation. The cursor API lacks conditional writes. None prevents work on other requirements. Recheck Git status, Android tooling, running serial, lab health and measured results before resuming. Keep synthetic evidence and credentials outside Git. Never clear a profile to make tests pass.
