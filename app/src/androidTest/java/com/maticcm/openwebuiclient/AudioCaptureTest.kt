package com.maticcm.openwebuiclient

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.AndroidAudio
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class AudioCaptureTest {
    @Test fun microphoneCaptureCancelsAndCanRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val audio = AndroidAudio(context) { error("Unexpected focus interruption") }
        try {
            val first = CompletableDeferred<ByteArray>()
            val capture = launch { audio.capture(16_000).collect { first.complete(it) } }
            val frame = withTimeout(5_000) { first.await() }
            check(frame.size == 640)
            withTimeout(2_000) { capture.cancelAndJoin() }
            val restarted = withTimeout(5_000) { audio.capture(16_000).first() }
            check(restarted.size == 640)
            val realtime = withTimeout(5_000) { audio.capture(24_000).first() }
            check(realtime.size == 960)
        } finally {
            audio.close()
        }
    }
}
