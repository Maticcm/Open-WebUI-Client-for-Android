package com.maticcm.openwebuiclient

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in against a disposable Open WebUI and directory pair on the host. */
class LdapLiveLabTest {
    @Test fun ldapOnlyServerAuthenticatesAgainstDirectory() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("ldapLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val port = checkNotNull(args.getString("ldapPort")).toInt()
        check(port == 18082 || port == 18083)
        val expectedVersion = checkNotNull(args.getString("ldapVersion"))
        val user = checkNotNull(args.getString("ldapUser"))
        val password = checkNotNull(args.getString("ldapPassword"))
        val server = ServerEndpoint("http://10.0.2.2:$port", allowInsecure = true)
        val api = OpenWebUiApi()
        check(api.probe(server) == expectedVersion)
        val capabilities = api.signInCapabilities(server)
        check(capabilities.ldapEnabled && !capabilities.passwordEnabled)
        val denied = runCatching { api.signInLdap(server, user, "$password-invalid") }.exceptionOrNull()
        check(denied is ApiException && denied.status == 400)
        val account = api.signInLdap(server, user, password)
        check(account.displayName.isNotBlank())
        api.getModels(server, account.token)
        Unit
    }
}
