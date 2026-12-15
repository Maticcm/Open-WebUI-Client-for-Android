package com.maticcm.openwebuiclient

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import com.maticcm.openwebuiclient.ui.SignInScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class LdapSignInUiTest {
    @get:Rule val compose = createComposeRule()
    private val profile = ServerProfile("fixture", "Server", ServerEndpoint("https://example.invalid"))

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = checkNotNull(instrumentation.targetContext.getExternalFilesDir(null))
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            File(output, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun ldapOnlyUsesUsernameAndPreservesIt() {
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Surface(Modifier.fillMaxSize()) {
                    SignInScreen(ClientState(activeProfile = profile, signInCapabilities = SignInCapabilities(false, true))) { actions.add(it) }
                }
            }
        }
        compose.waitForIdle()
        capture("ldap-ui-dark.png")
        compose.onNodeWithContentDescription("Username").performTextInput("  domain-user  ")
        compose.onNodeWithContentDescription("Password").performTextInput("password")
        compose.onNodeWithText("Sign in").performClick()
        compose.runOnIdle {
            val action = actions.single() as ClientAction.SignInLdap
            assertEquals("  domain-user  ", action.username)
            assertEquals("password", action.password)
        }
        compose.onNodeWithText("Use email instead").assertDoesNotExist()
    }

    @Test fun bothMethodsCanBeSwitchedExplicitly() {
        compose.setContent {
            OpenWebUiTheme(Appearance.LIGHT) {
                Surface(Modifier.fillMaxSize()) {
                    SignInScreen(ClientState(activeProfile = profile, signInCapabilities = SignInCapabilities(true, true))) {}
                }
            }
        }
        compose.waitForIdle()
        capture("ldap-ui-light.png")
        compose.onNodeWithContentDescription("Username").assertIsDisplayed()
        compose.onNodeWithText("Use email instead").performClick()
        compose.onNodeWithContentDescription("Email").assertIsDisplayed()
        compose.onNodeWithText("Use LDAP instead").performClick()
        compose.onNodeWithContentDescription("Username").assertIsDisplayed()
    }

    @Test fun unavailableMethodsCannotSubmit() {
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Surface(Modifier.fillMaxSize()) {
                    SignInScreen(ClientState(activeProfile = profile, signInCapabilities = SignInCapabilities(false, false, browserEnabled = true))) {
                        actions.add(it)
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Email").assertDoesNotExist()
        compose.onNodeWithContentDescription("Username").assertDoesNotExist()
        compose.onNodeWithContentDescription("Password").assertDoesNotExist()
        compose.onNodeWithText("Sign in").assertDoesNotExist()
        compose.onNodeWithText("Continue in browser").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.BrowserSignIn), actions) }
    }
}
