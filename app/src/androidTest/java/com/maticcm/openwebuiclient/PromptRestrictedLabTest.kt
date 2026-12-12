package com.maticcm.openwebuiclient

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.data.network.objectValue
import com.maticcm.openwebuiclient.data.network.string
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class PromptRestrictedLabTest {
    @Test fun restrictedUserCannotImportOrExport() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("promptLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val saved = store.load()
        val profile = saved.profiles.single { it.id == saved.activeId }
        check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val admin = checkNotNull(store.loadSession(profile))
        val api = OpenWebUiApi()
        val identity = UUID.randomUUID().toString().replace("-", "")
        val form = buildJsonObject {
            put("name", "Prompt import fixture")
            put("email", "prompt-$identity@example.com")
            put("password", "Lab-$identity-A1!")
            put("role", "user")
        }
        val created = api.request(profile.endpoint, listOf("api", "v1", "auths", "add"), admin.token, body = form).objectValue()
        val id = checkNotNull(created.string("id"))
        try {
            val token = checkNotNull(created.string("token"))
            val permissions = api.getChatPermissions(profile.endpoint, token)
            assertFalse(permissions.importPrompts)
            assertFalse(permissions.exportPrompts)
            val payload = buildJsonObject {
                put("name", "Denied fixture")
                put("command", "denied-$identity")
                put("content", "No write should occur.")
            }
            val denied = runCatching { api.request(profile.endpoint, listOf("api", "v1", "prompts", "create"), token, body = payload) }.exceptionOrNull()
            assertTrue("Restricted prompt creation must be rejected", denied is ApiException && denied.status in setOf(401, 403))
        } finally {
            api.request(profile.endpoint, listOf("api", "v1", "users", id), admin.token, delete = true)
        }
    }
    @Test fun seedRecoveryNoticeForProcessRestart() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("promptRecoveryLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val saved = store.load()
        val profile = saved.profiles.single { it.id == saved.activeId }
        check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val owner = checkNotNull(store.loadSession(profile)?.captureSessionId)
        val journal = com.maticcm.openwebuiclient.ui.PromptImportJournal(context)
        check(journal.read(owner) == null) { "An import recovery notice already exists." }
        check(journal.save(owner, 1, 2))
    }
}
