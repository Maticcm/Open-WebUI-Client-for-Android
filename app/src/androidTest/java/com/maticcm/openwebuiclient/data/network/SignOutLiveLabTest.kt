package com.maticcm.openwebuiclient.data.network

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ServerEndpoint
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

class SignOutLiveLabTest {
    @Test fun bearerSignOutIsAcceptedOnTheDisposableServer() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("browserSessionLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val port = checkNotNull(args.getString("sessionPort")).toInt()
        check(port == 18080 || port == 18081)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.applicationInfo.dataDir, "browser-session-lab.json")
        val credentials = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        val server = ServerEndpoint("http://10.0.2.2:$port", allowInsecure = true)
        val api = OpenWebUiApi()
        val account = api.signIn(server, credentials.getString("email"), credentials.getString("password"))
        api.request(server, listOf("api", "v1", "auths", ""), token = account.token)
        api.signOut(server, account.token)
        // These labs have no Redis. A successful response does not imply that a
        // password bearer token has been revoked on this server configuration.
        api.request(server, listOf("api", "v1", "auths", ""), token = account.token)
        Unit
    }
}
