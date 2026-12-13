package com.maticcm.openwebuiclient.audio

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Fill one PCM frame without blocking cancellation when the recorder has no data. */
internal suspend fun readPcmFrame(
    frame: ByteArray,
    read: (ByteArray, Int, Int) -> Int,
    now: () -> Long,
    waitForData: suspend () -> Unit,
) {
    val started = now()
    var offset = 0
    while (offset < frame.size) {
        currentCoroutineContext().ensureActive()
        val remaining = frame.size - offset
        val count = read(frame, offset, remaining)
        check(count in 0..remaining) { "Microphone read failed" }
        if (count == 0) {
            check(now() - started < 5_000) { "Microphone stopped delivering audio" }
            waitForData()
        } else {
            offset += count
        }
    }
}
