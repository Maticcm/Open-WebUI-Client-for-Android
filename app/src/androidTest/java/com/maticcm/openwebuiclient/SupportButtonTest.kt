package com.maticcm.openwebuiclient

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import org.junit.Rule
import org.junit.Test

class SupportButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomeUsesLegacyDonationAddress() = verifyLink(Destination.SERVERS)
    @Test fun settingsUsesLegacyDonationAddress() = verifyLink(Destination.SETTINGS)

    private fun verifyLink(page: Destination) {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                OpenWebUiApp(ClientState(destination = page)) {}
            }
        }
        val label = if (page == Destination.SETTINGS) "Support development" else "Support on Ko-fi"
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { check(opened.single() == "https://ko-fi.com/maticcukimikeln") }
    }
}
