package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MarkdownBlocksTest {
    @Test fun hardBreaksDoNotCollapseIntoParagraphs() {
        val paragraph = assertIs<MarkdownBlock.Text>(parseMarkdown("first  \nsecond\\\nthird\nfourth").single())
        assertEquals("first\nsecond\nthird fourth", paragraph.body)
    }

    @Test fun fencesRequireMatchingCharacterLengthAndOwnLine() {
        val code = assertIs<MarkdownBlock.Code>(parseMarkdown("~~~~js\n~~~\n~~~~x\n~~~~").single())
        assertEquals("js", code.language)
        assertEquals("~~~\n~~~~x\n", code.source)
    }

    @Test fun escapedTablePipesAreLiteralData() {
        val table = assertIs<MarkdownBlock.Table>(parseMarkdown("|A|B|\n|---|---|\n|x\\|y|z|").single())
        assertEquals(listOf("x|y", "z"), table.rows.last())
    }

    @Test fun invalidDividerPreservesPlainText() {
        val source = "a|b\n---|---|---"
        assertIs<MarkdownBlock.Text>(parseMarkdown(source).single())
    }

    @Test fun alignmentsAndTasks() {
        val blocks = parseMarkdown("L|M|R\n:-|:-:|-:\n1|2|3\n\n- [X] Done\n- [ ] Pending\n- literal")
        assertEquals(listOf(ColumnAlignment.LEFT, ColumnAlignment.CENTER, ColumnAlignment.RIGHT),
            assertIs<MarkdownBlock.Table>(blocks.first()).alignments)
        val items = blocks.filterIsInstance<MarkdownBlock.Item>()
        assertEquals(listOf(true, false, null), items.map { it.checked })
        assertEquals(listOf("Done", "Pending", "literal"), items.map { it.body })
    }

    @Test fun veryLongRulesAndUnfinishedCodeRemainReadable() {
        val blocks = parseMarkdown("*".repeat(50000) + "\n~~~kotlin\nval a = 1")
        assertEquals(MarkdownBlock.Rule, blocks.first())
        assertEquals(MarkdownBlock.Code("kotlin", "val a = 1"), blocks.last())
    }

    @Test fun blockMathDelimitersAndStreamingState() {
        val blocks = parseMarkdown(
            "$$\n\\frac{a}{b}\n$$\n\n\\[E = mc^2\\]\n\n\\begin{equation}\nx^2 + y^2 = r^2\n\\end{equation}\n\n$$\n\\sum_{i=1}^n"
        )
        assertEquals(
            listOf(
                MarkdownBlock.Math("\\frac{a}{b}", closed = true),
                MarkdownBlock.Math("E = mc^2", closed = true),
                MarkdownBlock.Math("x^2 + y^2 = r^2", closed = true),
                MarkdownBlock.Math("\\sum_{i=1}^n", closed = false),
            ),
            blocks,
        )
    }

    @Test fun inlineDisplayMathWithTrailingProseStaysParagraph() {
        val blocks = parseMarkdown("\$\$a\$\$ and \$\$b\$\$")
        assertIs<MarkdownBlock.Text>(blocks.single())
    }

    @Test fun mermaidFencesAreDetectedAndUnclosedStreamsMarked() {
        val blocks = parseMarkdown("```mermaid\ngraph TD\nA-->B\n```\n\n~~~MERMAID\npie\n\"A\" : 1")
        assertEquals(
            listOf(
                MarkdownBlock.Mermaid("graph TD\nA-->B", closed = true),
                MarkdownBlock.Mermaid("pie\n\"A\" : 1", closed = false),
            ),
            blocks,
        )
    }

    @Test fun literalLatexInsideCodeBlocksIsPreserved() {
        val blocks = parseMarkdown("```latex\n$$\\frac{1}{2}$$\n\\(x\\)\n```")
        assertEquals(
            MarkdownBlock.Code("latex", "$$\\frac{1}{2}$$\n\\(x\\)\n"),
            blocks.single(),
        )
    }

    @Test fun pipesInsideInlineMathDoNotSplitTableColumns() {
        val table = assertIs<MarkdownBlock.Table>(
            parseMarkdown("| Expr | Norm |\n|---|---|\n| $|x|$ | $\\|v\\|$ |").single(),
        )
        assertEquals(listOf("$|x|$", "$\\|v\\|$"), table.rows.last())
    }

    @Test fun trailingMathOpenersAndQuotedBlockMathAreParsed() {
        val blocks = parseMarkdown(
            "Formula: \$\$\n\\frac{a}{b}\n\$\$\n\n> \$\$\n> x^2 + y^2\n> \$\$",
        )
        assertEquals(
            listOf(
                MarkdownBlock.Text("Formula:"),
                MarkdownBlock.Math("\\frac{a}{b}", closed = true),
                MarkdownBlock.Quote("\$\$\nx^2 + y^2\n\$\$"),
            ),
            blocks,
        )
    }

    @Test fun codeBlocksPreserveExactIndentationAndCharacters() {
        val raw = "  val a = \"--quotes-- != <= >= => ->\""
        val block = assertIs<MarkdownBlock.Code>(parseMarkdown("   ```kotlin\n$raw\n   ```").single())
        assertEquals("kotlin", block.language)
        assertEquals("$raw\n", block.source)
    }

    @Test fun fencedCodePreservesOriginalLineEndingsAndStreamingTail() {
        fun source(markdown: String) = assertIs<MarkdownBlock.Code>(parseMarkdown(markdown).single()).source
        assertEquals("val x = 1\n", source("```kotlin\nval x = 1\n```"))
        assertEquals("a\r\nb\r\n", source("```txt\r\na\r\nb\r\n```"))
        assertEquals("a\rb\r", source("```txt\ra\rb\r```"))
        assertEquals("", source("```\n```"))
        assertEquals("\n", source("```\n\n```"))
        assertEquals("partial", source("```\npartial"))
        assertEquals("partial\n", source("```\npartial\n"))
        assertEquals("", source("```"))
    }

    @Test fun indentedFencesPreserveCopySourceButDedentDisplay() {
        val block = assertIs<MarkdownBlock.Code>(parseMarkdown("  ```kotlin\r\n    nested\r\n one\r\nplain\r\n  ```").single())
        assertEquals("    nested\r\n one\r\nplain\r\n", block.source)
        assertEquals("  nested\none\nplain\n", block.displaySource)
    }
}
