package com.maticcm.openwebuiclient

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.ui.Markdown
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Rule
import org.junit.Test

class MarkdownUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rendersTaskStateTableAndCodeWithoutExecutingMarkup() {
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Markdown(
                    "- [x] ~~Old~~\n- [ ] New\n\n|Key|Value|\n|:-|-:|\n|A\\|B|42|\n\n" +
                        "~~~html\n<script>alert(1)</script>\n~~~",
                )
            }
        }
        compose.onNodeWithContentDescription("Completed task").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open task").assertIsDisplayed()
        compose.onNodeWithText("Old").assertIsDisplayed()
        compose.onNodeWithText("A|B").assertIsDisplayed()
        compose.onNodeWithText("<script>alert(1)</script>").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy code").assertIsEnabled()
        compose.onNodeWithContentDescription("Save code").assertIsEnabled()
    }
}
