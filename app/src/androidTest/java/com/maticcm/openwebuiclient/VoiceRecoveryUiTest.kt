package com.maticcm.openwebuiclient

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.*
import org.junit.Rule
import org.junit.Test

class VoiceRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ambiguousCreationRequiresReviewAndExplicitDiscard() {
        val actions = mutableListOf<ClientAction>()
        val pending = UnsavedVoice("A pending transcript", retry = false, uncertain = true)
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) { VoiceRecovery(pending, false) { actions += it } }
        }
        compose.onNodeWithText("Review").performClick()
        compose.onNodeWithText("Retry save").assertDoesNotExist()
        compose.onNodeWithText("Copy transcript").assertIsDisplayed()
        compose.onNodeWithText("Discard local copy").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { check(actions.isEmpty()) }
        compose.onNodeWithText("Discard local copy").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle { check(actions.single() == ClientAction.DiscardVoiceSave(pending)) }
    }

    @Test fun retryIsExplicit() {
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiTheme(Appearance.LIGHT) {
                VoiceRecovery(UnsavedVoice("Pending", retry = true, uncertain = false), false) { actions += it }
            }
        }
        compose.onNodeWithText("Review").performClick()
        compose.onNodeWithText("Retry save").performClick()
        compose.runOnIdle { check(actions.single() == ClientAction.RetryVoiceSave) }
    }
}
