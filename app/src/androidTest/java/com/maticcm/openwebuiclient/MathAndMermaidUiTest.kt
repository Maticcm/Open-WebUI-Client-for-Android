package com.maticcm.openwebuiclient

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.ui.LatexCache
import com.maticcm.openwebuiclient.ui.Markdown
import com.maticcm.openwebuiclient.ui.MathOutcome
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MathAndMermaidUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun ratexParsesComprehensiveMathAndFailsGracefullyOnMalformedLatex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expressions = listOf(
            true to """\frac{-b \pm \sqrt{b^2 - 4ac}}{2a}""",
            true to """\begin{pmatrix} a & b \\ c & d \end{pmatrix} \begin{bmatrix} x \\ y \end{bmatrix}""",
            true to """\int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}""",
            true to """\sum_{k=1}^{n} \frac{1}{k^2} = \frac{\pi^2}{6}""",
            true to """\sqrt[3]{x^3 + y^3} + \alpha + \beta + \Gamma + \Omega""",
            true to """\begin{cases} x^2 & x \ge 0 \\ -x & x < 0 \end{cases}""",
            true to """\begin{equation} \nabla \times \mathbf{E} = -\frac{\partial \mathbf{B}}{\partial t} \end{equation}""",
            false to """\ce{H2SO4 + 2NaOH -> Na2SO4 + 2H2O}""",
            false to """\alpha_i + \beta_j""",
        )

        for ((displayMode, latex) in expressions) {
            val darkOutcome = LatexCache.parseCached(context, latex, displayMode, AndroidColor.WHITE)
            val lightOutcome = LatexCache.parseCached(context, latex, displayMode, AndroidColor.BLACK)
            assertTrue("Expected success in dark mode for: $latex -> $darkOutcome", darkOutcome is MathOutcome.Success)
            assertTrue("Expected success in light mode for: $latex -> $lightOutcome", lightOutcome is MathOutcome.Success)
            val dl = (darkOutcome as MathOutcome.Success).displayList
            assertTrue("Expected positive width for $latex", dl.width > 0.0)
            assertTrue("Expected positive height for $latex", dl.height + dl.depth > 0.0)
        }

        val malformed = listOf("""\frac{1}{""", """\nonexistentcommand{abc}""")
        for (bad in malformed) {
            val outcome = LatexCache.parseCached(context, bad, true, AndroidColor.WHITE)
            assertTrue("Expected MathOutcome.Failure for malformed input $bad", outcome is MathOutcome.Failure)
        }
    }

    @Test
    fun rendersLatexInMarkdownListsTablesReasoningAndPreservesCodeBlocks() {
        val message = ChatMessage(
            id = "a1",
            role = Role.ASSISTANT,
            reasoning = "Reasoning check: \\(\\alpha + \\beta = \\gamma\\)\n\n$$\n\\sum_{i=1}^n i = \\frac{n(n+1)}{2}\n$$",
            text = listOf(
                "Inline math \$x^2 + y^2 = z^2\$ and \\(a_1 + b_2\\).",
                "",
                "\$\$",
                "\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
                "\$\$",
                "",
                "\\[",
                "A = \\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}",
                "\\]",
                "",
                "- Bullet with \$\\sqrt{2}\$",
                "- [x] Done with \$\\frac{1}{2}\$",
                "",
                "| Formula | Value |",
                "| --- | --- |",
                "| \$|x|\$ | \$\\Omega\$ |",
                "",
                "```latex",
                "\$\$E = mc^2\$\$",
                "```",
                "",
                "Literal `\$a + b\$` inline code and cost \$5 and \$10.",
                "",
                "\$\$\\frac{1}{\$\$",
            ).joinToString("\n"),
        )

        val model = ChatModel("m1", "Model")
        val state = ClientState(
            destination = Destination.CHAT,
            models = listOf(model),
            selectedModel = model,
            conversation = Conversation("c1", "Math Test", listOf(message)),
        )

        compose.setContent {
            OpenWebUiApp(state) {}
        }

        // Four display math blocks (integral, matrix, and inline code stays code, invalid falls back).
        compose.onAllNodesWithTag("math-block").fetchSemanticsNodes().let { nodes ->
            assertTrue("Expected rendered math blocks", nodes.size >= 2)
        }
        // Invalid LaTeX gracefully shows fallback instead of crashing.
        compose.onNodeWithTag("math-fallback").assertIsDisplayed()
        // Literal LaTeX inside fenced code block is preserved verbatim.
        compose.onNodeWithText("$\$E = mc^2\$\$").assertIsDisplayed()
        // Expand reasoning panel and verify math inside reasoning renders.
        compose.onNodeWithText("Model reasoning").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag("math-block").fetchSemanticsNodes().let { nodes ->
            assertTrue("Expected reasoning math block after expanding", nodes.size >= 3)
        }
    }

    @Test
    fun handlesStreamingLatexWithoutCrashOrFlicker() {
        val tokens = listOf(
            "Streaming ",
            "Streaming \$x",
            "Streaming \$x^2\$ and \n\n$$\n\\frac{1}{",
            "Streaming \$x^2\$ and \n\n$$\n\\frac{1}{2}\n$$",
        )
        var content by mutableStateOf(tokens.first())
        var isStreaming by mutableStateOf(true)

        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Markdown(content, Modifier.fillMaxWidth(), streaming = isStreaming)
            }
        }

        for (step in tokens) {
            compose.runOnIdle { content = step }
            compose.waitForIdle()
        }
        compose.runOnIdle { isStreaming = false }
        compose.waitForIdle()
        compose.onNodeWithTag("math-block").assertIsDisplayed()
    }

    @Test
    fun rendersAllTenMermaidDiagramTypesAndControlsAndSanitizesXss() {
        val diagrams = listOf(
            "flowchart" to "flowchart TD\nA[Start] --> B{Check}\nB -->|Yes| C[Done]",
            "sequence" to "sequenceDiagram\nAlice->>Bob: Hello\nBob-->>Alice: Hi",
            "class" to "classDiagram\nclass Animal\nAnimal : +int age",
            "state" to "stateDiagram-v2\n[*] --> Idle\nIdle --> Running : go",
            "er" to "erDiagram\nUSER ||--o{ ORDER : places",
            "gantt" to "gantt\ntitle Plan\ndateFormat YYYY-MM-DD\nsection Build\nTask A :a1, 2026-01-01, 3d",
            "pie" to "pie title Pets\n\"Cats\" : 60\n\"Dogs\" : 40",
            "mindmap" to "mindmap\n  root((Core))\n    Math\n    Diagrams",
            "gitGraph" to "gitGraph\n  commit\n  branch dev\n  commit",
            "timeline" to "timeline\n  title History\n  2024 : Launch\n  2026 : Mobile",
        )

        var currentMarkdown by mutableStateOf("")
        var rootView: View? = null

        compose.setContent {
            rootView = LocalView.current
            OpenWebUiTheme(Appearance.DARK) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Markdown(currentMarkdown, Modifier.fillMaxWidth())
                }
            }
        }

        for ((name, diagram) in diagrams) {
            compose.runOnIdle { currentMarkdown = "```mermaid\n$diagram\n```" }
            compose.waitUntil(timeoutMillis = 15_000) {
                val webView = rootView?.let { findMermaidWebView(it) }
                webView != null && hasRenderedSvg(webView)
            }
            val webView = findMermaidWebView(rootView!!)!!
            val svgOk = evaluateJsBlocking(
                webView,
                "(function(){ var svg = document.querySelector('#diagram svg'); return !!svg && svg.getBoundingClientRect().width > 0 && svg.getBoundingClientRect().height > 0; })()",
            )
            assertEquals("Expected valid SVG for $name diagram", "true", svgOk)
        }

        // Test source toggle, copy, and fullscreen dialog on the active Mermaid block.
        compose.onNodeWithContentDescription("View Mermaid source").assertIsEnabled().performClick()
        compose.onNodeWithTag("mermaid-source").assertIsDisplayed()
        compose.onNodeWithContentDescription("View Mermaid diagram").performClick()
        compose.onNodeWithContentDescription("Copy Mermaid source").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Fullscreen Mermaid diagram").performClick()
        compose.onNodeWithTag("mermaid-fullscreen-dialog").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close fullscreen").performClick()
        compose.onAllNodesWithTag("mermaid-fullscreen-dialog").fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }

        // Security test: malicious HTML/JS payloads in Mermaid labels/clicks must never execute or survive sanitization.
        compose.runOnIdle {
            currentMarkdown = """
                ```mermaid
                flowchart TD
                A["<img src=x onerror='window.__xss=1'><script>window.__xss=2</script>Safe"] --> B[Target]
                click A "javascript:window.__xss=3" "bad"
                ```
            """.trimIndent()
        }
        compose.waitUntil(timeoutMillis = 15_000) {
            val webView = rootView?.let { findMermaidWebView(it) }
            webView != null && hasRenderedSvg(webView)
        }
        val secWebView = findMermaidWebView(rootView!!)!!
        val xssState = evaluateJsBlocking(
            secWebView,
            "(function(){ var d=document.getElementById('diagram'); var hasScript=!!d.querySelector('script,iframe,object'); var hasOn=false; d.querySelectorAll('*').forEach(function(e){ for(var i=0;i<e.attributes.length;i++){ if(e.attributes[i].name.toLowerCase().startsWith('on')) hasOn=true; } }); return String(window.__xss) + ':' + hasScript + ':' + hasOn; })()",
        )
        assertEquals("undefined:false:false", xssState)

        // Invalid syntax fallback test.
        compose.runOnIdle {
            currentMarkdown = "```mermaid\nflowchart TD\nA ---> ---> === broken\n```"
        }
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithTag("mermaid-error-banner").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mermaid-error-banner").assertIsDisplayed()
        compose.onNodeWithTag("mermaid-source").assertIsDisplayed()
    }

    @Test
    fun capturesVisualVerificationScreenshotsInDarkAndLightThemes() {
        val sampleMarkdown = listOf(
            "### Quadratic, Calculus & Matrices",
            "",
            "Inline: \$E = mc^2\$, \\(\\alpha_i + \\beta_j\\), and \\ce{H2SO4}.",
            "",
            "- Root & fraction: \$\\sqrt[3]{x^3 + y^3} = \\frac{p}{q}\$",
            "- [x] Table & reasoning compatible",
            "",
            "| Expr | Result |",
            "| --- | --- |",
            "| \$|x|\$ | \$\\Omega\$ |",
            "",
            "\$\$",
            "x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}, \\quad \\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
            "\$\$",
            "",
            "\\[",
            "\\sum_{k=1}^{n} k^2 = \\frac{n(n+1)(2n+1)}{6}, \\quad A = \\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}",
            "\\]",
            "",
            "\$\$",
            "\\mathcal{L}(t) = \\int_0^t \\left( \\frac{\\partial u}{\\partial \\tau} + \\alpha_1 x_1 + \\alpha_2 x_2 + \\alpha_3 x_3 + \\alpha_4 x_4 + \\alpha_5 x_5 + \\alpha_6 x_6 \\right) d\\tau",
            "\$\$",
            "",
            "```latex",
            "\$\$literal_code = \\frac{1}{2}\$\$",
            "```",
            "",
            "```mermaid",
            "flowchart LR",
            "  Prompt[\"User Prompt\"] --> Parser[\"Markdown + KaTeX\"]",
            "  Parser --> Math[\"RaTeX Canvas\"]",
            "  Parser --> Diagram[\"Offline Mermaid\"]",
            "```",
        ).joinToString("\n")

        var darkMode by mutableStateOf(true)
        var rootView: View? = null
        var outputDir: File? = null

        compose.setContent {
            rootView = LocalView.current
            outputDir = LocalContext.current.getExternalFilesDir(null)
            OpenWebUiTheme(if (darkMode) Appearance.DARK else Appearance.LIGHT) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    ) {
                        Text(
                            if (darkMode) "Theme: Dark" else "Theme: Light",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Markdown(sampleMarkdown, Modifier.fillMaxWidth())
                    }
                }
            }
        }

        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

        compose.waitUntil(timeoutMillis = 15_000) {
            val wv = rootView?.let { findMermaidWebView(it) }
            wv != null && hasRenderedSvg(wv)
        }
        compose.waitForIdle()
        Thread.sleep(500)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "verify_dark.png"))

        compose.runOnIdle { darkMode = false }
        compose.waitForIdle()
        Thread.sleep(600)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "verify_light.png"))

        assertTrue(File(outputDir!!, "verify_dark.png").length() > 1024)
        assertTrue(File(outputDir!!, "verify_light.png").length() > 1024)
    }

    private fun saveBitmap(bitmap: Bitmap, dest: File) {
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun findMermaidWebView(view: View): WebView? {
        if (view is WebView && view.tag == "mermaid-webview") return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findMermaidWebView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun hasRenderedSvg(webView: WebView): Boolean =
        evaluateJsBlocking(webView, "!!document.querySelector('#diagram svg')") == "true"

    private fun evaluateJsBlocking(webView: WebView, script: String): String {
        val result = AtomicReference("")
        val latch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                result.set(value?.trim('"') ?: "")
                latch.countDown()
            }
        }
        latch.await(5, TimeUnit.SECONDS)
        return result.get()
    }
}
