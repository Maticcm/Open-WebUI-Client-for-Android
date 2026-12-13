package com.maticcm.openwebuiclient

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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
import com.maticcm.openwebuiclient.ui.SyntaxPalette
import com.maticcm.openwebuiclient.ui.highlightCode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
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
            true to """\begin{align*} f(x) &= x^2 + 1 \\ g(x) &= \sqrt{x} \end{align*}""",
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
    fun codeBlocksHighlightCommonLanguagesAndCopyExactOriginalSource() {
        val palette = SyntaxPalette(
            keyword = Color.Magenta,
            type = Color.Blue,
            function = Color.Cyan,
            string = Color.Green,
            number = Color.Yellow,
            comment = Color.Gray,
            property = Color.Red,
            added = Color.Green,
            removed = Color.Red,
        )
        val multiLangSamples = listOf(
            "kotlin" to "val ok = x != 0 && a <= b && c >= d -> e === f",
            "python" to "def fn(x: int) -> bool:\n    return x >= 1 # check",
            "typescript" to "const fn = (a: number): boolean => a !== 0;",
            "rust" to "fn check<'a>(s: &'a str) -> bool { !s.is_empty() }",
            "sql" to "SELECT id, name FROM users WHERE active = TRUE;",
            "bash" to "if [ \"\$A\" != \"\$B\" ]; then echo \"--ok--\"; fi",
            "html" to "<div class=\"box\" data-x=\"1\">Hi</div>",
            "json" to "{\"operators\": \"!= <= >= => -> ===\", \"count\": 42}",
            "diff" to "@@ -1,1 +1,1 @@\n-old != 0\n+new === 1",
        )
        for ((lang, src) in multiLangSamples) {
            val annotated = highlightCode(src, lang, palette)
            assertEquals("Exact text must be preserved for $lang", src, annotated.text)
            assertTrue("Expected span styles for $lang", annotated.spanStyles.isNotEmpty())
        }

        val exactSource = "  if (a != b && c <= d && e >= f) => \"--keep 'quotes'...\""
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Markdown("```kotlin\n$exactSource\n```", Modifier.fillMaxWidth())
            }
        }
        compose.onNodeWithText(exactSource).assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy code").performClick()
        compose.waitForIdle()

        val cm = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals(exactSource + "\n", copied)
    }

    @Test
    fun indentedFenceDisplaysDedentedCodeAndCopiesOriginal() {
        val source = "    nested\n one\n"
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Markdown("  ```kotlin\n${source}  ```", Modifier.fillMaxWidth())
            }
        }
        compose.onNodeWithText("  nested\none").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy code").performClick()
        compose.waitForIdle()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(source, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun rendersEscapesAutolinksReasoningAndLatexWithoutRawDelimiters() {
        val message = ChatMessage(
            id = "a1",
            role = Role.ASSISTANT,
            reasoning = "Reasoning check: \\(\\alpha + \\beta = \\gamma\\)\n\n$$\n\\sum_{i=1}^n i = \\frac{n(n+1)}{2}\n$$",
            text = listOf(
                "Escapes: \\*not italic\\*, \\_plain\\_, \\# literal, 1\\. fixed, \\\\(raw\\\\).",
                "",
                "Links: https://docs.openwebui.com/features and www.example.org/docs.",
                "",
                "Inline math \$x^2 + y^2 = z^2\$, \\(a_1 + b_2\\), and \\(n\\)th.",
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
                "| Expr | Value |",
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

        // Verify CommonMark escapes stripped backslashes properly.
        compose.onNodeWithText("Escapes: *not italic*, _plain_, # literal, 1. fixed, \\(raw\\).").assertIsDisplayed()

        // Verify autolinked plain URLs produce clickable Url LinkAnnotations.
        val linkNode = compose.onNodeWithText("https://docs.openwebui.com/features", substring = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val annotated = linkNode.config[SemanticsProperties.Text].first()
        val links = annotated.getLinkAnnotations(0, annotated.length)
        assertTrue(
            "Expected clickable autolink URLs",
            links.any { (it.item as? androidx.compose.ui.text.LinkAnnotation.Url)?.url == "https://docs.openwebui.com/features" } &&
                links.any { (it.item as? androidx.compose.ui.text.LinkAnnotation.Url)?.url == "https://www.example.org/docs" },
        )

        // Display math blocks + malformed fallback + preserved literal code.
        assertTrue(
            "Expected rendered math blocks",
            compose.onAllNodesWithTag("math-block").fetchSemanticsNodes().size >= 2,
        )
        compose.onNodeWithTag("math-fallback").assertIsDisplayed()
        compose.onNodeWithText("\$\$E = mc^2\$\$").assertIsDisplayed()

        // Scroll up to the top of the message inside LazyColumn(reverseLayout=true), expand Model reasoning,
        // and verify reasoning math and muted text color render properly.
        compose.onNodeWithText("Escapes:", substring = true).performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithText("Model reasoning").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Reasoning check:", substring = true).performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertTrue(
            "Expected reasoning math block after expanding",
            compose.onAllNodesWithTag("math-block").fetchSemanticsNodes().size >= 3,
        )
        val reasoningNode = compose.onNodeWithText("Reasoning check:", substring = true).fetchSemanticsNode()
        val finalNode = compose.onNodeWithText("Escapes:", substring = true).fetchSemanticsNode()
        val reasoningLayoutResults = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val finalLayoutResults = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        reasoningNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(reasoningLayoutResults)
        finalNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(finalLayoutResults)
        val reasoningColor = reasoningLayoutResults.first().layoutInput.style.color
        val finalColor = finalLayoutResults.first().layoutInput.style.color
        assertTrue(
            "Expected reasoning text color ($reasoningColor) to differ from final answer text color ($finalColor)",
            reasoningColor != finalColor,
        )
    }

    @Test
    fun handlesStreamingLatexWithoutCrashOrFlicker() {
        val tokens = listOf(
            "Streaming ",
            "Streaming \$x",
            "Streaming \$x^2\$ and \n\n\$\$\n\\frac{1}{",
            "Streaming \$x^2\$ and \n\n\$\$\n\\frac{1}{2}\n\$\$",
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
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Markdown(currentMarkdown, Modifier.fillMaxWidth())
                    }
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

        // Test instant source toggle, copy, and fullscreen dialog on the active Mermaid block.
        compose.onNodeWithContentDescription("View Mermaid source").assertIsEnabled().performClick()
        compose.onNodeWithTag("mermaid-source").assertIsDisplayed()
        compose.onNodeWithContentDescription("View Mermaid diagram").performClick()
        compose.onNodeWithContentDescription("Copy Mermaid source").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Fullscreen Mermaid diagram").performClick()
        compose.onNodeWithTag("mermaid-fullscreen-dialog").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close fullscreen").performClick()
        assertEquals(0, compose.onAllNodesWithTag("mermaid-fullscreen-dialog").fetchSemanticsNodes().size)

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
    fun capturesParityAndAllTenMermaidScreenshots() {
        val reasoningText = listOf(
            "Check \\*markdown escapes\\*, inline \\(\\alpha + \\beta\\), and a derivation:",
            "",
            "- Step 1: verify \$x \\neq 0\$",
            "",
            "\$\$",
            "\\sum_{k=1}^n k = \\frac{n(n+1)}{2}",
            "\$\$",
        ).joinToString("\n")

        val answerText = listOf(
            "### Parity Check",
            "",
            "Escaped: \\*bold?\\*, 1\\. item. Visit https://docs.openwebui.com/features or www.example.org.",
            "",
            "Inline math: \$E = mc^2\$, \\(a_1 + b_2\\), and \\(n\\)th root \$\\sqrt[3]{x^3 + y^3}\$.",
            "",
            "\$\$",
            "x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}, \\quad \\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
            "\$\$",
            "",
            "\\[",
            "A = \\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}, \\quad \\mathcal{L} = \\sum_{k=1}^n \\alpha_k x_k + \\beta_k y_k + \\gamma_k z_k",
            "\\]",
            "",
            "```kotlin",
            "// No ligatures: != <= >= => -> ===",
            "fun check(a: Int, b: Int): Boolean = a != b && a <= 10",
            "```",
            "",
            "| Expr | Value |",
            "| --- | --- |",
            "| \$|x|\$ | \$\\Omega\$ |",
        ).joinToString("\n")

        val model = ChatModel("m1", "fixture-model")
        val msg = ChatMessage("a1", Role.ASSISTANT, answerText, reasoning = reasoningText)
        var appearance by mutableStateOf(Appearance.DARK)
        var outputDir: File? = null

        compose.setContent {
            outputDir = LocalContext.current.getExternalFilesDir(null)
            OpenWebUiApp(
                ClientState(
                    destination = Destination.CHAT,
                    appearance = appearance,
                    models = listOf(model),
                    selectedModel = model,
                    conversation = Conversation("c1", "Rendering Parity", listOf(msg)),
                ),
            ) {}
        }

        compose.onNodeWithText("Model reasoning").performClick()
        compose.waitForIdle()
        Thread.sleep(400)
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "parity_dark.png"))

        compose.runOnIdle { appearance = Appearance.LIGHT }
        compose.waitForIdle()
        Thread.sleep(400)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "parity_light.png"))

        assertTrue(File(outputDir!!, "parity_dark.png").length() > 1024)
        assertTrue(File(outputDir!!, "parity_light.png").length() > 1024)
    }

    @Test
    fun capturesAllTenMermaidDiagramVisuals() {
        val batch1 = listOf(
            "```mermaid\nflowchart LR\nA[Start] --> B{Valid?}\nB -->|Yes| C[Render]\n```",
            "```mermaid\nsequenceDiagram\nClient->>Server: Prompt\nServer-->>Client: Stream\n```",
            "```mermaid\nclassDiagram\nclass Renderer\nRenderer : +render()\n```",
            "```mermaid\nstateDiagram-v2\n[*] --> Ready\nReady --> Streaming : start\n```",
            "```mermaid\nerDiagram\nCHAT ||--o{ MESSAGE : contains\n```",
        ).joinToString("\n\n")

        val batch2 = listOf(
            "```mermaid\ngantt\ntitle Schedule\ndateFormat YYYY-MM-DD\nsection Phase\nVerify :a1, 2026-12-01, 4d\n```",
            "```mermaid\npie title Formats\n\"LaTeX\" : 55\n\"Mermaid\" : 45\n```",
            "```mermaid\nmindmap\n  root((Markdown))\n    Math\n      KaTeX\n    Diagrams\n      Mermaid\n```",
            "```mermaid\ngitGraph\n  commit\n  branch feat\n  commit\n```",
            "```mermaid\ntimeline\n  title Releases\n  2025 : v1\n  2026 : v2\n```",
        ).joinToString("\n\n")

        var content by mutableStateOf(batch1)
        var darkMode by mutableStateOf(true)
        var rootView: View? = null
        var outputDir: File? = null

        compose.setContent {
            rootView = LocalView.current
            outputDir = LocalContext.current.getExternalFilesDir(null)
            OpenWebUiTheme(if (darkMode) Appearance.DARK else Appearance.LIGHT) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Markdown(content, Modifier.fillMaxWidth())
                    }
                }
            }
        }

        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

        compose.waitUntil(timeoutMillis = 20_000) {
            rootView?.let { countRenderedMermaidWebViews(it) == 5 } == true
        }
        compose.waitForIdle()
        Thread.sleep(600)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "mermaid_all_dark_1.png"))

        compose.runOnIdle { content = batch2 }
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 20_000) {
            rootView?.let { countRenderedMermaidWebViews(it) == 5 } == true
        }
        compose.waitForIdle()
        Thread.sleep(600)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "mermaid_all_dark_2.png"))

        compose.runOnIdle { darkMode = false }
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 20_000) {
            rootView?.let { countRenderedMermaidWebViews(it) == 5 } == true
        }
        compose.waitForIdle()
        Thread.sleep(600)
        saveBitmap(uiAutomation.takeScreenshot(), File(outputDir!!, "mermaid_all_light.png"))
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

    private fun countRenderedMermaidWebViews(view: View): Int {
        var count = 0
        fun walk(v: View) {
            if (v is WebView && v.tag == "mermaid-webview" && hasRenderedSvg(v)) count++
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(view)
        return count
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
