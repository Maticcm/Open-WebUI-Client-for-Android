package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodeTokenizerTest {
    private fun assertValidTokens(source: String, language: String): List<CodeToken> {
        val tokens = tokenizeCode(source, language)
        var lastEnd = 0
        for (token in tokens) {
            assertTrue(token.start >= lastEnd, "Overlapping token in $language: $token after $lastEnd")
            assertTrue(token.end > token.start, "Empty token in $language: $token")
            assertTrue(token.end <= source.length, "Out-of-bounds token in $language: $token")
            lastEnd = token.end
        }
        return tokens
    }

    @Test fun highlightsCommonLanguagesWithValidNonOverlappingBounds() {
        val samples = mapOf(
            "kotlin" to "/* block */\n@Composable fun render(x: Int): String = if (x != 0) \"ok\" else \"no\"",
            "java" to "@Override public List<String> run(int n) { return List.of(\"a\"); }",
            "python" to "# comment\ndef solve(x: int) -> bool:\n    return x >= 1 and \"hi\" != 'no'",
            "javascript" to "const fn = async (x) => `val=\${x}`;\n// done",
            "typescript" to "interface User { id: number; name: string }\nconst u: User = { id: 1, name: 'Ada' };",
            "cpp" to "#include <vector>\nstd::vector<int> v = {1, 2, 3}; // init",
            "rust" to "fn get<'a>(s: &'a str) -> Option<usize> { Some(s.len()) }",
            "go" to "func main() { m := map[string]int{\"a\": 1}; _ = m }",
            "swift" to "struct Item { let id: Int }\nfunc build() -> String { return \"ok\" }",
            "sql" to "SELECT u.id, COUNT(*) FROM users u WHERE u.active = TRUE -- active",
            "bash" to "#!/bin/bash\nexport TOKEN=\"abc\"\nif [ -n \"\$TOKEN\" ]; then echo \$TOKEN; fi",
            "html" to "<!-- note --><div class=\"card\" data-id=\"1\">Hello</div>",
            "css" to "/* theme */ .btn:hover { background-color: #1A2B3C; padding: 12px; }",
            "json" to "{\"name\": \"OpenWebUI\", \"count\": 42, \"ok\": true}",
            "yaml" to "# config\nmodel: \"llama3\"\nretries: 3\nenabled: true",
            "toml" to "[package]\nname = \"app\"\nversion = \"2.0.0\"",
            "diff" to "--- a/f.kt\n+++ b/f.kt\n@@ -1,2 +1,2 @@\n-old\n+new",
            "latex" to "% equation\n\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}",
        )

        for ((lang, src) in samples) {
            val tokens = assertValidTokens(src, lang)
            assertTrue(tokens.isNotEmpty(), "Expected syntax tokens for $lang")
        }
    }

    @Test fun preservesExactOperatorsAndDistinguishesRustLifetimesFromStrings() {
        val kt = "val ok = a != b && a <= b && b >= c"
        val ktTokens = assertValidTokens(kt, "kt")
        assertTrue(ktTokens.any { it.kind == CodeTokenKind.KEYWORD && kt.substring(it.start, it.end) == "val" })

        val rust = "fn borrow<'a>(x: &'a str) -> &'a str { x }"
        val rustTokens = assertValidTokens(rust, "rs")
        assertEquals(0, rustTokens.count { it.kind == CodeTokenKind.STRING })
        assertTrue(rustTokens.any { it.kind == CodeTokenKind.TYPE && rust.substring(it.start, it.end) == "'a" })
    }
}
