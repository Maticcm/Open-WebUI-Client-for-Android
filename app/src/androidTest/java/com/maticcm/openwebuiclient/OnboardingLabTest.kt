package com.maticcm.openwebuiclient

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Only test-infrastructure/openwebui/onboarding_lab.py provisions this separate, disposable app. */
class OnboardingLabTest {
    @get:Rule val compose = createEmptyComposeRule()

    /** Only the loopback Dex fixture. Chrome may require tapping the provider on first use. */
    @Test fun dexBrowserRoundTrip() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("dexLab") == "true")
        check(android.os.Build.HARDWARE.startsWith("ranchu") || android.os.Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val original = runBlocking { store.load() }
        val host = if (args.getString("compat") == "true") "localhost" else "127.0.0.1"
        val test = ServerProfile(java.util.UUID.randomUUID().toString(), "Dex lab",
            com.maticcm.openwebuiclient.core.ServerEndpoint("http://$host:18084", allowInsecure = true))
        runBlocking { store.saveProfiles(original.profiles + test, test.id) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                await(hasText("Continue in browser") and isEnabled()).performClick()
                compose.waitUntil(20_000) { scenario.state != androidx.lifecycle.Lifecycle.State.RESUMED }
                val record = runBlocking {
                    kotlinx.coroutines.withTimeout(115_000) {
                        while (store.browserSession(test) == null) kotlinx.coroutines.delay(200)
                        checkNotNull(store.browserSession(test)).record
                    }
                }
                check(record.userId.isNotBlank())
                context.startActivity(android.content.Intent(context, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                compose.waitUntil(20_000) { scenario.state == androidx.lifecycle.Lifecycle.State.RESUMED }
                await(hasSetTextAction()).assertIsDisplayed()
                if (args.getString("reviewChat") == "true") Thread.sleep(20_000)
                compose.onNodeWithText("Continue in browser").assertDoesNotExist()
                runBlocking { OpenWebUiApi().signOut(test.endpoint, record.accessToken) }
            }
        } finally {
            runBlocking { store.saveProfiles(original.profiles, original.activeId) }
        }
    }

    @Test fun browserCancellation() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("browserUiLab") == "true")
        check(android.os.Build.HARDWARE.startsWith("ranchu") || android.os.Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val original = runBlocking { store.load() }
        val test = ServerProfile(java.util.UUID.randomUUID().toString(), "Browser lab",
            com.maticcm.openwebuiclient.core.ServerEndpoint("http://10.0.2.2:18080", allowInsecure = true))
        runBlocking { store.saveProfiles(original.profiles + test, test.id) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val manual = args.getString("manualBrowser") == "true"
                val start = await(hasText("Continue in browser") and isEnabled())
                if (!manual) start.performClick()
                val resumed = androidx.lifecycle.Lifecycle.State.RESUMED
                compose.waitUntil(120_000) { scenario.state != resumed }
                if (!manual) {
                    compose.waitUntil(15_000) { scenario.state == androidx.lifecycle.Lifecycle.State.CREATED }
                    context.startActivity(android.content.Intent(context, MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
                compose.waitUntil(120_000) { scenario.state == resumed }
                val cancel = await(hasText("Cancel sign-in"))
                if (!manual) cancel.performClick()
                await(hasText("Continue in browser") and isEnabled())
                check(runBlocking { store.browserSession(test) } == null)
            }
        } finally {
            runBlocking { store.saveProfiles(original.profiles, original.activeId) }
        }
    }

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(30_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }

    private fun button(label: String) = await(hasText(label) and hasClickAction())

    private fun field(label: String) = await(hasContentDescription(label) and hasSetTextAction())

    private fun SemanticsNodeInteraction.tap() {
        if (hasAnyAncestor(hasScrollAction()).matches(fetchSemanticsNode())) performScrollTo()
        assertIsDisplayed().assertIsEnabled().performClick()
    }

    private fun openActivity(block: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { block() }
    }

    private fun signIn(email: String, password: String) {
        field("Email").performTextReplacement(email)
        field("Password").performTextReplacement(password)
        button("Sign in").tap()
    }

    private fun expectChat() {
        // Brand new regular users may have no model grants. Both surfaces require catalog completion.
        await(hasText(", Robin.", substring = true) or hasText("No models available")).assertIsDisplayed()
        field("Message").assertIsDisplayed()
        compose.onNodeWithContentDescription("Password").assertDoesNotExist()
    }

    /** Two routes on a loopback-only reverse proxy. Neither route allows unprefixed requests. */
    @Test fun switchAndRemovePrefixedServers() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("prefixLab") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.maticcm.openwebuiclient.onboardinglab")
        val store = ClientStore(context)
        fun saved() = runBlocking { store.load() }
        check(saved().profiles.isEmpty())
        val home = "http://10.0.2.2:18089/home/chat"
        val work = "http://10.0.2.2:18089/work/chat"
        fun verifyAddress(url: String) {
            field("Email")
            await(hasText(url)).assertIsDisplayed()
            val state = saved()
            val active = state.profiles.single { it.id == state.activeId }
            check(active.endpoint.baseUrl.trimEnd('/') == url && active.endpoint.allowInsecure)
        }
        fun add(name: String, url: String) {
            field("Server address").performTextReplacement("$url/")
            button("Allow HTTP").assertIsOff().tap()
            button("Add a name").tap()
            field("Name (optional)").performTextReplacement(name)
            button("Connect").tap()
            verifyAddress(url)
        }
        fun backToServers() {
            await(hasContentDescription("Back") and isEnabled()).tap()
            button("Add server").assertIsDisplayed()
        }
        openActivity {
            val mode = if (InstrumentationRegistry.getArguments().getString("dark") == "true") "Dark" else "Light"
            button(mode).tap()
            button(mode).assertIsSelected()
            button("Get started").tap()
            add("Home", home)
            backToServers()
            button("Add server").tap()
            add("Work", work)
            backToServers()
            button("Home").tap()
            verifyAddress(home)
            backToServers()
            await(hasContentDescription("Remove Work")).tap()
            button("Cancel").tap()
            check(saved().profiles.size == 2)
            await(hasContentDescription("Remove Work")).tap()
            button("Remove server").tap()
            compose.waitUntil(10_000) { saved().profiles.size == 1 }
            check(saved().profiles.single().name == "Home")
        }
        openActivity {
            verifyAddress(home)
            backToServers()
            compose.onNodeWithText("Work").assertDoesNotExist()
            button("Home").assertIsDisplayed()
        }
    }

    @Test fun connectRestoreRevokeAndRecover() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("onboardingLab") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.maticcm.openwebuiclient.onboardinglab")
        val file = File(context.applicationInfo.dataDir, "onboarding.json")
        val fixture = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        val email = fixture.getString("email")
        val password = fixture.getString("password")
        check(Regex("onboarding-[a-f0-9]{32}@example[.]com").matches(email))
        val server = "http://10.0.2.2:18080"
        val store = ClientStore(context)
        check(runBlocking { store.load().profiles.isEmpty() })
        lateinit var profile: ServerProfile
        openActivity {
            button("System").assertIsSelected()
            button("Dark").tap()
            button("Dark").assertIsSelected()
            button("Light").tap()
            button("Light").assertIsSelected()
            button("Get started").tap()
            val address = field("Server address")
            button("Connect").assertIsNotEnabled()
            address.performTextReplacement("https://10.0.2.2:70000")
            button("Connect").tap()
            await(hasText("port between 1 and 65535", substring = true))
            address.performTextReplacement("$server/missing-lab-prefix")
            button("Connect").assertIsNotEnabled()
            button("Allow HTTP").tap()
            button("Connect").tap()
            await(hasText("proxy path", substring = true) or hasText("returned a web page", substring = true))
            check(runBlocking { store.load().profiles.isEmpty() })

            address.performTextReplacement(server)
            button("Allow HTTP").assertIsOff().tap()
            button("Add a name").tap()
            field("Name (optional)").performTextReplacement("Onboarding lab")
            button("Connect").tap()
            field("Email")
            profile = runBlocking { store.load().profiles.single() }
            check(profile.endpoint.baseUrl.trimEnd('/') == server && profile.endpoint.allowInsecure)
            check(profile.name == "Onboarding lab" && runBlocking { store.load().appearance } == Appearance.LIGHT)
            signIn(email, password + "x")
            await(hasText("Check your email and password and try again."))
            check(runBlocking { store.loadSession(profile) == null })
            button("Sign in").assertIsNotEnabled()
            signIn(email, password)
            expectChat()
        }

        // Closing and launching a new Activity constructs another ViewModel and reads the encrypted session.
        openActivity { expectChat() }
        val previous = runBlocking {
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            check(session.displayName == "Robin Lab")
            // Password sign-in on v0.14 returns a non-renewable token. Signing out clears
            // cookies, but only rotating this throwaway user's password revokes that token.
            val rotated = api.request(profile.endpoint, listOf("api", "v1", "auths", "update", "password"),
                session.token, body = buildJsonObject {
                    put("password", password)
                    put("new_password", password + "q")
                })
            check(rotated == JsonPrimitive(true))
            val denied = runCatching { api.getModels(profile.endpoint, session.token) }.exceptionOrNull()
            check(denied is ApiException && denied.status == 401) { "Lab did not revoke the temporary session" }
            session
        }
        openActivity {
            await(hasText("Your session expired. Sign in again to continue."))
            field("Email")
            check(runBlocking { store.loadSession(profile) == null })
            signIn(email, password + "q")
            expectChat()
            check(runBlocking { checkNotNull(store.loadSession(profile)).token != previous.token })
            check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_DENIED)
        }
    }
}
