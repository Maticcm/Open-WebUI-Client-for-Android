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

class OfflineSignOutLabTest {
    @Test fun localSignOutSurvivesServerFailure() = runBlocking(Dispatchers.Main) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("signOutLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val original = store.load()
        val active = original.profiles.single { it.id == original.activeId }
        check(active.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val saved = checkNotNull(store.loadSession(active))
        val temporary = active.copy(id = UUID.randomUUID().toString(), name = "Offline sign-out test")
        store.saveProfiles(original.profiles + temporary, temporary.id)
        try {
            store.saveSession(temporary, Account(saved.token, saved.displayName))
            val api = OpenWebUiApi()
            val gateway = object : OpenWebUiGateway by api {
                override suspend fun signOut(server: ServerEndpoint, token: String) {
                    throw ApiException(null, "Simulated connection failure", offline = true)
                }
            }
            val model = ClientViewModel(gateway, store)
            withTimeout(30_000) { model.state.first { !it.isBusy && it.accountName != null } }
            model.dispatch(ClientAction.SignOut)
            val state = withTimeout(30_000) { model.state.first { !it.isBusy && it.accountName == null } }
            check(state.destination == Destination.SIGN_IN && state.notice?.contains("Server sign-out could not be confirmed") == true)
            check(store.loadSession(temporary) == null)
            check(store.loadSession(active)?.token == saved.token)
        } finally {
            val current = store.load()
            store.saveProfiles(current.profiles.filterNot { it.id == temporary.id }, original.activeId)
        }
    }
}
