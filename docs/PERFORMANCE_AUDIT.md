# Android performance audit

## Android streaming burst · 14 December 2026

StreamBurstLabTest uses a temporary chat with a deterministic in-process provider and real Android state updates. Run with streamBurst=true against the signed-in disposable emulator. Two warmups precede ten measured bursts of 2,000 eight-character deltas. Every burst checked immediate first text and the exact 16,000-character answer.

| State writer | Changes during the producer loop | Median producer thread CPU |
|---|---:|---:|
| [Every event](performance/burst-pre.csv) | 2,000 | 27.78 ms |
| [First and scheduled snapshots](performance/burst-post.csv) | 1 | 22.56 ms |

The final flush is outside the producer loop and its CPU measurement. All measured bursts were shorter in CPU time than the 40 ms refresh interval. This isolated result does not measure rendered frame rate, total generation time or network performance. The common StreamFramesTest suite checks virtual-time delivery during pauses, sustained input, cancellation and completion. Android flushes pending text on stop, with separate server checkpoint handling. The iPhone implementation at ff7fcd9 supplied the scheduler, pending automated core synchronization and migration of its caller.

## Signed-in startup experiment · 14 December 2026

Run [android_startup.py](../tools/android_startup.py) in the project Android shell on a disposable device. Each pair starts a stopped process, then recreates its activity in the same process. The script records Android TotalTime and samples process memory three seconds after launch. This measures initial display. Session restoration and time to an editable composer require separate instrumentation.

```powershell
python -B tools/android_startup.py --serial emulator-5554 --avd OpenWebUI_Pixel10_API37_2 --scenario signed-in-lab-debug --iterations 5 --output startup.json
```

Debug builds on the same rebooted API 37.2 emulator and local 0.14 server gave these five-pair medians. APK identifiers are SHA-256 prefixes. Both APKs measured 29,268,103 bytes.

| Network initialization | Cold ms (range) | Warm ms (range) | Cold / warm PSS KiB | Cold / warm RSS KiB |
|---|---:|---:|---:|---:|
| Eager · fd802fba1902 | 1,406 (1,377–1,425) | 265 (208–410) | 82,003 / 88,802 | 211,136 / 214,972 |
| Lazy · d016c1fff216 | 1,368 (1,322–1,622) | 260 (167–295) | 82,776 / 89,563 | 211,988 / 215,172 |

The first catalog request now initializes the HTTP client on an IO worker. The ranges overlap and guest load at the start differed (4.94 vs 1.44). These samples establish no statistically reliable speedup. Memory medians rose slightly. Repeat on release builds with matched load before setting a regression threshold. Compare [raw startup samples](performance/rebooted-baseline.json) with [lazy initialization](performance/lazy-network.json).

A separate pre-reboot stress sample on APK 426567e153dd had 22,320 ms cold and 7,481 ms warm medians with heavy guest swap. Keep it separate from application comparisons.

## Release status · 2026-12-12

**Open P1, I5 / S4.** Both Pixel 7 runs missed the proposed 60 Hz journey budget. The same release passed once on the primary Pixel 10 emulator. The [earlier visual audit](UI_UX_AUDIT.md) found the composer moved monotonically on IME dismissal after the layout change. Frame delivery still stalls. The prior branch-only sample missed 39 of 51 frames and the last reported cold start took 1,127 ms. Those workloads differ from this run. See the [defect backlog](DEFECT_BACKLOG.md).

### Keyboard, drawer and search

Local evidence lives under `D:/Tools/Android-Codex/evidence/perf-20261212/`. The disposable Pixel 7 API 34 ran the native client in dark mode at 1080 × 2400 and 420 dpi. Both histograms are from PID 12723. The original capture lacks an APK digest, so use it for diagnosis and repeat with a known build for comparisons.

| Evidence | Janky / frames | Janky | p50 | p90 | p95 | p99 |
|---|---:|---:|---:|---:|---:|---:|
| Perfetto, `baseline.pftrace` and `baseline.txt` | 105 / 131 | 80.15% | 61 ms | 101 ms | 125 ms | 150 ms |
| Video, `ime-drawer.mp4` and `recorded.txt` | 109 / 118 | 92.37% | 65 ms | 129 ms | 150 ms | 150 ms |

The video contact sheet `preview.png` shows composer focus, keyboard dismissal, history search for “bicycle”, two results, clearing the search and returning to the empty conversation, then reopening and dismissing history. Recording adds overhead. These are separate observations of the journey. Neither is a matched after sample.

### Pixel 7 Perfetto findings

[Trace queries](../test-infrastructure/performance/ime_drawer.sql) reported zero error or data-loss counters and zero low-memory kills. Perfetto and gfxinfo use different populations. Keep their denominators separate.

- SurfaceFlinger missed its CPU deadline on all 218 compositor frames. The same label appears on 155/155 System UI, 26/26 keyboard and 130/130 client surface rows. The client also missed its app deadline on 107/130 rows. Of 104 client UI frames joined through `android_frames`, 87 carried an app miss and 17 carried compositor miss plus buffer stuffing alone.
- The main thread spent 3,430.33 ms inside `postAndWait` during 3,585.11 ms of draw time. Scheduler intersections show 3,345.22 ms asleep and 4.08 ms running in that call. The RenderThread spent 3,998.83 ms in 131 buffer swaps, averaging 30.53 ms. Of that time 1,899.76 ms was asleep and 1,840.31 ms was running. Emulator sync encoding averaged 14.07 ms. Nested durations overlap.
- On the compositor main thread, 224 present calls averaged 30.68 ms, including 30.06 ms per hardware composer present. The 62 RenderEngine draw calls were split between region sampling and screen capture. This points to substantial system-wide presentation delay. Host GPU timing and causality remain unverified.
- Compose took 1.47 ms on average for 82 layout passes and 1.27 ms for 80 recompositions. Outliers reached 18.16 ms for layout at uptime 1501.911 s and 22.53 ms for recomposition at 1503.800 s. Inspect drawer entry and first search input in a new trace with action timestamps and composition tracing. This trace contains no per-composable source slices.

### Pixel 10 cross-check with the same APK

The primary Pixel 10 API 37.2 ran `upstream-reference/edit-release.apk` (SHA-256 `4ff0ae09e028de1fafc41bd58720213f91026905f6a0135a99fa75a5806320fa`, version 2.0.0-dev, code 2) at 1080 × 2424 and 420 dpi. The test operator identified the same APK for both AVDs. Run files are under `perf-20261212/primary/`. The most frequent expected compositor interval rounded to 16.7 ms on both AVDs. Neither trace reported data loss, errors or low-memory kills.

| Metric | Pixel 7 baseline | Pixel 10 primary |
|---|---:|---:|
| gfxinfo janky frames | 105/131 (80.15%) | 9/204 (4.41%) |
| p50 / p90 / p95 / p99, ms | 61 / 101 / 125 / 150 | 22 / 28 / 29 / 40 |
| SurfaceFlinger CPU misses on compositor frames | 218/218 | 0/220 |
| Mean compositor present | 30.68 ms | 2.51 ms |
| Mean RenderThread swap | 30.53 ms | 9.70 ms |
| Mean main-thread postAndWait | 32.67 ms | 3.93 ms |
| App deadline misses on mapped UI frames | 87/104 | 3/128 |
| Largest Compose layout | 18.16 ms | 27.84 ms |

The primary trace shows substantially shorter renderer waits, while both drawer entries still exceed a refresh interval. The image, API level and run conditions changed together. This comparison cannot establish a client optimization or isolate the source of the compositor delay.

- Align `primary/steps.tsv` with `primary/journey.pftrace`. The two drawer taps at 340.50 s and 346.31 s preceded main-thread `doFrame` spans of 48.52 and 34.22 ms. Compose layout took 27.84 and 26.25 ms inside those spans. The first entry also spent 14.31 ms recomposing.
- Two app deadline misses at 341.540 and 341.624 s followed search focus at 341.47 s. The third at 343.874 s followed Back at 343.48 s. The frame labels also include 104 buffer-stuffing rows. Separate those labels from missed app deadlines. Investigate both keyboard transitions and drawer measurement on this AVD, with per-composable tracing for attribution.

### Reproduction

Use the [Android tooling guide](android-tooling.md), Python 3.9+, ADB and official Perfetto helpers. Verify the disposable emulator name and serial via MCP and ADB. Use the Pixel 7 above or the Pixel 10 API 37.2 at 1080 × 2424 and 420 dpi. Run in portrait with gesture navigation, English labels, Gboard, default system font and animation scales, synthetic history and an empty new chat with keyboard closed. Check the actual refresh rate before applying a 60 Hz budget. Record the signed release APK hash, revision, server fixture and thermal conditions alongside each run.

```powershell
$perf = 'test-infrastructure/performance'
$e = 'D:/Tools/Android-Codex/evidence/perf-20261212'
python -B -m unittest discover -s $perf
python "$perf/ime_drawer.py" --report "$e/baseline.txt" --gate
python "$e/trace_processor.py" query "$e/baseline.pftrace" -f "$perf/ime_drawer.sql"
python "$perf/ime_drawer.py" --report "$e/primary/gfxinfo.txt" --gate
python "$e/trace_processor.py" query "$e/primary/journey.pftrace" -f "$perf/ime_drawer.sql"
```

The baseline gate intentionally returns exit code 1. For a new capture, replace the example serial with the verified one and choose an unused evidence directory. Keep traces, recordings and hierarchies outside Git. The helper records a 14.5 second trace, and the runner records device uptime for each action. Validate the journey visually in a separate rehearsal because the runner checks only the start and end screens.

```powershell
$serial = 'emulator-5556'
$run = "$e/repeat-01"
python "$perf/ime_drawer.py" --serial $serial --output $run --helper "$e/record_android_trace.py"
python "$e/trace_processor.py" query "$run/journey.pftrace" -f "$perf/ime_drawer.sql"
python "$perf/ime_drawer.py" --report "$run/gfxinfo.txt" --gate
```

### Proposed release budgets and outstanding checks

- **Motion**. Run five paired samples per revision without video or trace collection by omitting `--helper`. Keep the same AVD, rendering backend, server data, keyboard, animation scales and host load. Retain every report. At 60 Hz the gate requires at most 5% janky frames and p95 at most 32 ms per sample. Aim for one refresh interval. Verify separately at 60/90/120 Hz with deadline-based frame metrics and hardware results before closing I5.
- **Startup**. Target median cold time to initial display ≤500 ms and warm ≤200 ms across ten launches each. Add Macrobenchmark startup and frame timing scenarios for long Markdown streams, scrolling, navigation, sidebar gestures and menus. Check per-screen misses using JankStats. These checks are pending.
- **Resource cost**. Profile retained memory after ten identical conversation cycles, duplicate HTTP requests per search, and CPU, battery and audio underruns during a fixed ten-minute voice call. Target no duplicate completed searches for unchanged input, zero underruns and ≤10% growth in settled PSS, transferred bytes and energy against paired reference runs. Baselines for those journeys remain outstanding.

Change one client behavior at a time and repeat on the same AVD. Keep the controlled before/after comparison open until the release build, state, sequence and measurement conditions match.

### Pixel 10 paired search build

The d6c5c23 release with remote search installed over the earlier build reported a cold launch of 409 ms. The same runner on the same AVD with recording off produced 7/243 janky frames (2.88%), p50 10 ms, p90 25 ms, p95 26 ms and p99 48 ms. See perf-20261212/primary-search/journey.pftrace. The prior release measured 9/204, p95 29 ms and p99 40 ms. Both passed this run. The higher tail and the different frame counts warrant repeats. No causal speedup is established. This capture preceded the 9ec09d6 dismissal change. I5 remains open.

### Pixel 10 current repeat

Five untraced runs of the current release build on the disposable API 37 Pixel 10 missed the proposed 5% jank budget: 21/243 (8.64%), 22/246 (8.94%), 20/268 (7.46%), 20/242 (8.26%) and 21/265 (7.92%). Their p95 values were 25, 28, 28, 19 and 22 ms, respectively. Evidence is under `D:/Tools/Android-Codex/evidence/perf-20261213/resume-sample-*`. These are not paired with the older baseline and do not establish which change caused the difference.

A separate traced run reported 7/244 gfxinfo janky frames (2.87%), so the traced and untraced results differ materially. Perfetto reported one app-deadline miss among 325 client surface frames, and 143 UI frames labeled buffer stuffing; these populations are different from gfxinfo. Three main-thread `doFrame` slices of 21.23, 36.66 and 42.55 ms occurred around opening the drawer and focusing search. RenderThread buffer swap and dequeue waits also appeared. See `resume-trace/analysis.txt` and `steps.tsv` in the same evidence directory. The trace does not identify a specific Compose call as the cause. Repeat paired samples under controlled host load and inspect the search/IME transition before changing animation or layout behavior. I5 remains open.
