package com.maticcm.openwebuiclient.core

import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Confine the stream reader, this gate and its one pending refresh to the same
 * serial dispatcher. Only snapshots are coalesced. The reader keeps every delta.
 */
class StreamFrames(
    private val scope: CoroutineScope,
    private val clock: TimeSource,
    private val publish: () -> Unit,
) {
    private var lastFrame: TimeMark? = null
    private var pending: Job? = null

    fun changed() {
        val remaining = 40L - (lastFrame?.elapsedNow()?.inWholeMilliseconds ?: 40L)
        if (remaining <= 0) {
            // A busy reader can run past a scheduled refresh without yielding.
            pending?.cancel()
            refresh()
        } else if (pending == null) {
            pending = scope.launch {
                delay(remaining)
                refresh()
            }
        }
    }

    fun finish() {
        pending?.cancel() ?: return
        refresh()
    }

    private fun refresh() {
        pending = null
        publish()
        lastFrame = clock.markNow()
    }
}
