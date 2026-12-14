package com.maticcm.openwebuiclient.data.local

import android.os.Build
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.InterruptedReply
import com.maticcm.openwebuiclient.core.Role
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
            val retained = listOf(UnsentText("other", "different chat",
                listOf(PendingAttachment("file-id", "draft.png", "image/png")), "model"))
            val editors = retained + UnsentText(null, first.draft)
            store.saveUnsent(profile, account, editors)
            assertEquals(editors, store.loadUnsent(profile, account))
            val oldEnvelope = store.savePendingUserSave(profile, account, first, editors)
            store.saveUnsent(profile, account, editors) // Late write arriving after the pending save.
            assertEquals(retained, store.loadUnsent(profile, account))
            val newerDraft = retained + UnsentText(null, "Another new chat")
            store.saveUnsent(profile, account, newerDraft, oldEnvelope)
            assertEquals(newerDraft, store.loadUnsent(profile, account))
            store.clearPendingUserSave(profile, account, oldEnvelope)
            store.saveUnsent(profile, account, emptyList(), oldEnvelope)
            assertEquals(newerDraft, store.loadUnsent(profile, account))
            val newEnvelope = store.savePendingUserSave(profile, account, second,
                newerDraft + UnsentText(null, second.draft))
            store.saveUnsent(profile, account, emptyList(), oldEnvelope)
            assertEquals(newerDraft, store.loadUnsent(profile, account))
            assertNotEquals(oldEnvelope, newEnvelope)
            assertThrows(IllegalStateException::class.java) {
                runBlocking { store.clearPendingUserSave(profile, account, oldEnvelope) }
            }
            assertEquals(second, store.loadPendingUserSave(profile, account))
            store.clearPendingUserSave(profile, account, newEnvelope)
            assertNull(store.loadPendingUserSave(profile, account))
            val chat = Conversation("chat", "Test", listOf(ChatMessage("u", Role.USER, "Question")))
            val reply = checkNotNull(InterruptedReply.capture(chat,
                ChatMessage("a", Role.ASSISTANT, "Partial", modelId = "test")))
            store.saveInterrupted(profile, account, reply)
            assertNull(store.interrupted(profile, account, "other"))
            assertEquals(reply, store.interrupted(profile, account, chat.id) { it.replyId == "old" })
            val live = checkNotNull(InterruptedReply.capture(chat.copy(id = "live"),
                ChatMessage("stream", Role.ASSISTANT, "Streaming", modelId = "test")))
            store.saveInterrupted(profile, account, live, live = true)
            assertEquals(live, store.interrupted(profile, account, "live"))
            assertEquals(reply, store.interrupted(profile, account, chat.id))
            store.saveSession(profile, null)
            assertNull(store.interrupted(profile, account, chat.id))
            store.saveSession(profile, Account("new-token", "Other"))
            val other = checkNotNull(store.loadSession(profile))
            store.saveUnsent(profile, account, editors)
            assertEquals(emptyList<UnsentText>(), store.loadUnsent(profile, other))
            assertNull(store.interrupted(profile, other, chat.id))
            assertNull(store.interrupted(profile, other, "live"))
            assertThrows(IllegalStateException::class.java) {
                runBlocking { store.saveInterrupted(profile, account, reply) }
            }
            store.saveInterrupted(profile, other, reply)
            val changed = profile.copy(endpoint = ServerEndpoint("https://changed.test"))
            store.saveProfiles(original.profiles + changed, original.activeId)
            assertNull(store.interrupted(profile, other, chat.id))
            assertNull(store.interrupted(profile, other, "live"))
            assertNull(store.loadSession(changed))
        } finally {
            val current = store.load()
            store.saveProfiles(current.profiles.filterNot { it.id == profile.id }, current.activeId.takeUnless { it == profile.id })
        }
    }
}
