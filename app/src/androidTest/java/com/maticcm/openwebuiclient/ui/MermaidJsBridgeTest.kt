package com.maticcm.openwebuiclient.ui

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class MermaidJsBridgeTest {
    @Test
    fun queuedCallbacksFromOlderOrDisposedRendersAreIgnored() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val events = mutableListOf<String>()
        val bridge = MermaidJsBridge(
            nonce = "nonce",
            onReadyCallback = {},
            onRenderedCallback = { id, _, _ -> events += "rendered:$id" },
            onErrorCallback = { id, _ -> events += "error:$id" },
        )

        instrumentation.runOnMainSync {
            bridge.beginRender("r1")
            bridge.onRendered("nonce", "r1", 100.0, 100.0)
            bridge.onError("nonce", "r1", "old error")
            // These callbacks are already queued when the new render starts.
            bridge.beginRender("r2")
            bridge.onRendered("wrong nonce", "r2", 100.0, 100.0)
            bridge.onRendered("nonce", "r2", 100.0, 100.0)
            bridge.onError("nonce", "r2", "current error")
        }
        instrumentation.waitForIdleSync()
        assertEquals(listOf("rendered:r2", "error:r2"), events)

        instrumentation.runOnMainSync {
            bridge.onError("nonce", "r2", "late error")
            bridge.invalidateRender()
        }
        instrumentation.waitForIdleSync()
        assertEquals(listOf("rendered:r2", "error:r2"), events)
    }
}
