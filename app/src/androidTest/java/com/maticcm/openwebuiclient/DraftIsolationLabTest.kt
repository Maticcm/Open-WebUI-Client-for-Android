package com.maticcm.openwebuiclient

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test

import java.io.File
import org.json.JSONObject

class DraftIsolationLabTest {
    @Test fun sameServerAndDisplayNameKeepDraftsSeparate() = runBlocking(Dispatchers.Main) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("draftIsolationLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val port = checkNotNull(args.getString("sessionPort")).toInt()
        check(port == 18080 || port == 18081)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.applicationInfo.dataDir, "browser-session-lab.json")
        val first = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        val store = ClientStore(context)
        val original = store.load()
        val profile = ServerProfile(UUID.randomUUID().toString(), "Draft lab",
            ServerEndpoint("http://10.0.2.2:$port", allowInsecure = true))
        store.saveProfiles(original.profiles + profile, profile.id)
        try {
            val model = ClientViewModel(OpenWebUiApi(), store)
            suspend fun awaitScreen(screen: Destination) = withTimeout(20_000) {
                model.state.first { it.activeProfile == profile && !it.isBusy && it.destination == screen }
            }
            awaitScreen(Destination.SIGN_IN)
            var previous: String? = null
            for (user in listOf(first, first.getJSONObject("other"), first)) {
                model.dispatch(ClientAction.SignIn(user.getString("email"), user.getString("password")))
                val chat = awaitScreen(Destination.CHAT)
                check(chat.accountName == "Session Lab")
                val owner = checkNotNull(chat.captureSessionId)
                check(owner != previous)
                previous = owner
                check(chat.draft.isEmpty() && chat.alternateDrafts.isEmpty() && chat.draftAttachments.isEmpty())
                model.dispatch(ClientAction.NewChat)
                check(model.state.value.draft.isEmpty())
                model.dispatch(ClientAction.Draft("private draft"))
                model.acceptSharedText("shared text")
                check(model.state.value.draft == "private draft\n\nshared text")
                model.dispatch(ClientAction.SignOut)
                val cleared = awaitScreen(Destination.SIGN_IN)
                check(cleared.draft.isEmpty() && cleared.captureSessionId == null && !cleared.pendingUserSave)
                check(store.loadSession(profile) == null)
            }
        } finally {
            try { store.saveSession(profile, null) } finally { store.saveProfiles(original.profiles, original.activeId) }
        }
    }
}
