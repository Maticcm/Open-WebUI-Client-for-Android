import com.maticcm.openwebuiclient.core.MarkdownBlock
import kotlin.test.*

class PhoneCodeTest {
    @Test
    fun sourceKeepsIndentationAndOnlyOneFinalBreakIsHidden() {
        val source = "  val name = \"🌎\"\r\n  // greeting\r\n\r\n"
        val block = MarkdownBlock.Code("kotlin", source, fenceIndent = 2)
        val light = formatSource(block.displaySource, block.language, false)
        val dark = formatSource(block.displaySource, block.language, true)
        assertEquals("val name = \"🌎\"\n// greeting\n", light.text)
        assertEquals(source, block.source)
        assertEquals(light.text, dark.text)
        assertEquals(listOf("val", "\"🌎\"", "// greeting"),
            light.spanStyles.map { light.text.substring(it.start, it.end) })
        assertNotEquals(light.spanStyles.first().item.color, dark.spanStyles.first().item.color)
    }

    @Test
    fun fallbackAndIncompleteSourceStayReadable() {
        val raw = "  && <tag>\t\r\n"
        assertEquals(raw.dropLast(2), formatSource(raw, null, false).text)
        assertTrue(formatSource(raw, null, true).spanStyles.isEmpty())
        val partial = "val incomplete = \""
        assertEquals(partial, formatSource(partial, "kotlin", true).text)
    }
}
