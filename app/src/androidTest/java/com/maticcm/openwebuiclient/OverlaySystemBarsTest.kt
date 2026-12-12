package com.maticcm.openwebuiclient

import android.view.Window
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.ui.InkDialog
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class OverlaySystemBarsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dialogStatusIconsFollowTheApplicationTheme() {
        var appearance by mutableStateOf(Appearance.DARK)
        var dialogWindow: Window? = null
        compose.setContent {
            OpenWebUiTheme(appearance) {
                InkDialog("Check", {}, "OK", {}) {
                    val view = LocalView.current
                    SideEffect { dialogWindow = (view.parent as? DialogWindowProvider)?.window }
                    Text("Dialog content")
                }
            }
        }
        compose.waitUntil(5000) { dialogWindow != null }
        compose.runOnIdle {
            val window = checkNotNull(dialogWindow)
            assertFalse(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
            appearance = Appearance.LIGHT
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val window = checkNotNull(dialogWindow)
            assertTrue(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
        }
    }
}
