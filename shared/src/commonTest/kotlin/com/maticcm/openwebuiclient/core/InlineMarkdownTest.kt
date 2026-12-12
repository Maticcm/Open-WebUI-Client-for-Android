package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals

class InlineMarkdownTest {
    @Test fun parsesDollarAndParenInlineMath() {
        val segments = parseInlineSegments("Given \$x^2\$ and \\(a + b\\), we get \\ce{H2O}.")
        assertEquals(
            listOf(
                InlineSegment.Text("Given "),
                InlineSegment.Math("x^2", displayMode = false),
                InlineSegment.Text(" and "),
                InlineSegment.Math("a + b", displayMode = false),
                InlineSegment.Text(", we get "),
                InlineSegment.Math("\\ce{H2O}", displayMode = false),
                InlineSegment.Text("."),
            ),
            segments,
        )
    }

    @Test fun respectsOpenWebUiSurroundingCharsAndCurrency() {
        val cjk = parseInlineSegments("公式\$x^2\$测试 and (\$\\alpha\$).")
        assertEquals(
            listOf(
                InlineSegment.Text("公式"),
                InlineSegment.Math("x^2", displayMode = false),
                InlineSegment.Text("测试 and ("),
                InlineSegment.Math("\\alpha", displayMode = false),
                InlineSegment.Text(")."),
            ),
            cjk,
        )

        val currency = parseInlineSegments("Costs \$5 and \$10, or (\$5 or \$10), range \$10-\$20, literal \\\$100.")
        assertEquals(
            listOf(
                InlineSegment.Text("Costs \$5 and \$10, or (\$5 or \$10), range \$10-\$20, literal \$100."),
            ),
            currency,
        )
    }

    @Test fun preservesUnderscoresAndAsterisksInsideMathAndSupportsFormattedMath() {
        val math = parseInlineSegments("**Result: \$a_1 + b_2 * c_3\$** and *\$\\alpha > 0\$*")
        assertEquals(
            listOf(
                InlineSegment.Text("Result: ", bold = true),
                InlineSegment.Math("a_1 + b_2 * c_3", displayMode = false),
                InlineSegment.Text(" and "),
                InlineSegment.Math("\\alpha > 0", displayMode = false),
            ),
            math,
        )
    }

    @Test fun preservesLiteralLatexInsideInlineCodeAndUnclosedStreamingDelimiters() {
        val codeAndUnclosed = parseInlineSegments("Use `\$x^2\$` or `\\(y\\)` while streaming \$\\frac{1}{")
        assertEquals(
            listOf(
                InlineSegment.Text("Use "),
                InlineSegment.Text("\$x^2\$", code = true),
                InlineSegment.Text(" or "),
                InlineSegment.Text("\\(y\\)", code = true),
                InlineSegment.Text(" while streaming \$\\frac{1}{"),
            ),
            codeAndUnclosed,
        )
    }
}
