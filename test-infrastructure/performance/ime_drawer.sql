INCLUDE PERFETTO MODULE android.memory.lmk;
INCLUDE PERFETTO MODULE android.frames.timeline;

SELECT (SELECT COALESCE(SUM(value), 0) FROM stats WHERE severity IN ('data_loss', 'error')) AS errors_or_loss,
       (SELECT COUNT(*) FROM android_lmk_events) AS memory_kills;

SELECT p.name, COUNT(*) AS surface_frames,
       SUM(a.jank_type GLOB '*SurfaceFlinger CPU Deadline Missed*') AS compositor_miss,
       SUM(a.jank_type GLOB '*App Deadline Missed*') AS app_miss
FROM actual_frame_timeline_slice a JOIN process p USING (upid)
GROUP BY p.name ORDER BY surface_frames DESC LIMIT 10;

SELECT a.jank_type, COUNT(*) AS ui_frames
FROM android_frames f JOIN actual_frame_timeline_slice a ON f.actual_frame_timeline_id = a.id
JOIN process p ON a.upid = p.upid
WHERE p.name = 'com.maticcm.openwebuiclient' GROUP BY a.jank_type;

-- Match deadline misses to the uptime column in steps.tsv. Keep long doFrame
-- spans separate below, since they need not have the same FrameTimeline label.
SELECT ROUND(f.ts / 1e9, 3) AS uptime_s, ROUND(f.dur / 1e6, 2) AS frame_ms, a.jank_type
FROM android_frames f JOIN actual_frame_timeline_slice a ON f.actual_frame_timeline_id = a.id
JOIN process p ON a.upid = p.upid
WHERE p.name = 'com.maticcm.openwebuiclient' AND a.jank_type GLOB '*App Deadline Missed*'
ORDER BY f.ts;

WITH expected AS (
    SELECT ts - LAG(ts) OVER (ORDER BY ts) AS interval_ns
    FROM expected_frame_timeline_slice e JOIN process p USING (upid)
    WHERE p.name = '/system/bin/surfaceflinger'
)
SELECT ROUND(interval_ns / 1e6, 1) AS interval_ms, COUNT(*) AS n
FROM expected WHERE interval_ns > 0 GROUP BY interval_ms ORDER BY n DESC LIMIT 3;

CREATE PERFETTO VIEW client_slices AS
SELECT s.name, s.ts, s.dur, t.name AS thread, t.utid
FROM slice s JOIN thread_track tr ON tr.id = s.track_id
JOIN thread t USING (utid) JOIN process p USING (upid)
WHERE p.name = 'com.maticcm.openwebuiclient' AND s.dur >= 0;

SELECT ROUND(ts / 1e9, 3) AS uptime_s, name, ROUND(dur / 1e6, 2) AS duration_ms
FROM client_slices WHERE name GLOB 'Choreographer#doFrame [0-9]*' AND dur > 16666666
ORDER BY ts;

SELECT thread, name, COUNT(*) AS n, ROUND(SUM(dur) / 1e6, 2) AS total_ms,
       ROUND(AVG(dur) / 1e6, 2) AS mean_ms, ROUND(MAX(dur) / 1e6, 2) AS max_ms
FROM client_slices
WHERE name IN ('postAndWait', 'draw', 'eglSwapBuffersWithDamageKHR', 'dequeueBuffer',
               'rcCreateSyncKHR encode', 'AndroidOwner:measureAndLayout',
               'Recomposer:recompose', 'Compose:applyChanges', 'flush commands')
GROUP BY thread, name ORDER BY total_ms DESC;

SELECT ROUND(ts / 1e9, 3) AS uptime_s, name, ROUND(dur / 1e6, 2) AS duration_ms
FROM client_slices
WHERE name IN ('Recomposer:recompose', 'AndroidOwner:measureAndLayout') AND dur > 4000000
ORDER BY ts;

-- Intersect calls with scheduler intervals to distinguish work from waiting.
SELECT s.name, st.state, ROUND(SUM(MIN(s.ts+s.dur, st.ts+st.dur) -
                                   MAX(s.ts, st.ts)) / 1e6, 2) AS overlap_ms
FROM client_slices s JOIN thread_state st USING (utid)
WHERE s.name IN ('postAndWait', 'eglSwapBuffersWithDamageKHR', 'Recomposer:recompose')
  AND st.dur > 0 AND st.ts < s.ts+s.dur AND s.ts < st.ts+st.dur
GROUP BY s.name, st.state ORDER BY s.name, overlap_ms DESC;

SELECT t.name AS thread, s.name, COUNT(*) AS n,
       ROUND(SUM(s.dur)/1e6, 2) AS total_ms, ROUND(AVG(s.dur)/1e6, 2) AS mean_ms
FROM slice s JOIN thread_track tr ON tr.id = s.track_id
JOIN thread t USING (utid) JOIN process p USING (upid)
WHERE p.name = '/system/bin/surfaceflinger' AND s.dur >= 0
  AND (s.name = 'present' OR s.name GLOB 'HwcPresentDisplay*'
       OR s.name GLOB '*drawLayers*' OR s.name GLOB 'waiting for GPU completion*'
       OR LOWER(s.name) GLOB '*shader*')
GROUP BY t.name, s.name ORDER BY total_ms DESC;
