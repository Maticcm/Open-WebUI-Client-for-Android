package com.maticcm.openwebuiclient

import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.ui.AppreciationGate
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class AppreciationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editionGatesTheFirstOpenOnly() {
        val launch = mutableIntStateOf(0)
        var reads = 0
        var writes = 0
        compose.setContent {
            key(launch.intValue) {
                if (!BuildConfig.SUPPORTER_BUILD ||
                    !AppreciationGate(ClientState(), { reads++; writes > 0 }, { writes++ })) {
                    Text("Existing content")
                }
            }
        }
        if (BuildConfig.SUPPORTER_BUILD) {
            compose.onNodeWithText("Existing content").assertDoesNotExist()
            compose.onNodeWithText("Continue").assertIsDisplayed().performClick()
        }
        compose.onNodeWithText("Existing content").assertIsDisplayed()
        compose.runOnIdle { launch.intValue++ }
        compose.onNodeWithText("Continue").assertDoesNotExist()
        compose.onNodeWithText("Existing content").assertIsDisplayed()
        compose.runOnIdle {
            check(reads == if (BuildConfig.SUPPORTER_BUILD) 2 else 0)
            check(writes == if (BuildConfig.SUPPORTER_BUILD) 1 else 0)
        }
    }

    @Test fun unavailableStorageCannotBlockTheApp() {
        compose.setContent {
            if (!AppreciationGate(ClientState(), { false }, { throw IOException() })) Text("Existing content")
        }
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Existing content").assertIsDisplayed()
    }
}
