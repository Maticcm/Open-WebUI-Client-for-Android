package com.maticcm.openwebuiclient.audio

import android.media.AudioManager.OnAudioFocusChangeListener

internal class AudioFocusSession(
    private val request: (OnAudioFocusChangeListener) -> Boolean,
    private val abandon: (OnAudioFocusChangeListener) -> Unit,
    private val post: (() -> Unit) -> Unit,
    private val interrupted: () -> Unit,
) {
    // Ownership is confined to the main thread. Both Android's callback and our
    // posted task can arrive after this listener has been abandoned.
    private var active: OnAudioFocusChangeListener? = null

    fun acquire() {
        if (active != null) return
        val listener = object : OnAudioFocusChangeListener {
            override fun onAudioFocusChange(change: Int) {
                if (change < 0) post { if (active === this) interrupted() }
            }
        }
        check(request(listener))
        active = listener
    }

    fun release() {
        val listener = active ?: return
        active = null
        abandon(listener)
    }
}
