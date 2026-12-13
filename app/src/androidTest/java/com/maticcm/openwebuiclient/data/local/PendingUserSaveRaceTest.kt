package com.maticcm.openwebuiclient.data.local

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ServerProfile
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test

class PendingUserSaveRaceTest {
    @Test fun staleCleanupCannotRemoveNewerRecord() = runBlocking {
        assumeTrue(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val original = store.load()
        val profile = ServerProfile(UUID.randomUUID().toString(), "Recovery test", ServerEndpoint("https://example.test"))
        store.saveProfiles(original.profiles + profile, original.activeId)
        try {
            store.saveSession(profile, Account("test-token", "Test"))
            val account = checkNotNull(store.loadSession(profile))
            val first = PendingUserSaveRecord(null, "message-1", "first", "first", "model", emptyList())
            val second = first.copy(messageId = "message-2", text = "second", draft = "second")
            val oldEnvelope = store.savePendingUserSave(profile, account, first)
            store.clearPendingUserSave(profile, account, oldEnvelope)
            val newEnvelope = store.savePendingUserSave(profile, account, second)
            assertNotEquals(oldEnvelope, newEnvelope)
            assertThrows(IllegalStateException::class.java) {
                runBlocking { store.clearPendingUserSave(profile, account, oldEnvelope) }
            }
            assertEquals(second, store.loadPendingUserSave(profile, account))
            store.clearPendingUserSave(profile, account, newEnvelope)
            assertNull(store.loadPendingUserSave(profile, account))
        } finally {
            val current = store.load()
            store.saveProfiles(current.profiles.filterNot { it.id == profile.id }, current.activeId.takeUnless { it == profile.id })
        }
    }
}
