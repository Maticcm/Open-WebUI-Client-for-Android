package com.maticcm.openwebuiclient

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.AndroidAudio
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class LegacyAudioRouteTest {
    @Suppress("DEPRECATION")
    @Test fun callRestoresPreviousSpeakerSetting() {
        assumeTrue(Build.VERSION.SDK_INT < 31)
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val initialMode = manager.mode
        val initialSpeaker = manager.isSpeakerphoneOn
        try {
            for (requested in listOf(false, true)) {
                manager.mode = AudioManager.MODE_IN_COMMUNICATION
                manager.isSpeakerphoneOn = requested
                val before = manager.isSpeakerphoneOn
                assertEquals("Emulator must accept the requested test route", requested, before)
                val audio = AndroidAudio(context) {}
                try {
                    audio.acquire(true)
                    audio.route(if (before) 0 else 1)
                    audio.releaseFocus()
                    assertEquals("Speaker route must return to the previous setting", before, manager.isSpeakerphoneOn)
                } finally { audio.close() }
            }
        } finally {
            manager.isSpeakerphoneOn = initialSpeaker
            manager.mode = initialMode
        }
    }
}
