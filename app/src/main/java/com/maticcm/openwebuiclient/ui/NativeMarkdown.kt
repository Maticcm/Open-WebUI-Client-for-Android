package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.R
import com.maticcm.openwebuiclient.core.ReadingPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Block {
    data class Text(val body: String, val level: Int = 0) : Block
    data class Item(val marker: String, val body: String) : Block
    data class Quote(val body: String) : Block
    data class Code(val language: String, val source: String) : Block
    data class Table(val rows: List<List<String>>) : Block
    data object Rule : Block
}

private val headingLine = Regex("^(#{1,6})\\s+(.+)$")
private val itemLine = Regex("^\\s*([-*+]|\\d{1,8}[.)])\\s+(.+)$")
private val tableDivider = Regex("^:?-{3,}:?$")
private val separatorLine = Regex("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$")

private fun tableCells(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map(String::trim)

private fun parseMarkdown(content: String): List<Block> = buildList {
    val lines = content.lineSequence().toList()
    var index = 0
    val paragraph = mutableListOf<String>()
    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            add(Block.Text(paragraph.joinToString(" ")))
            paragraph.clear()
        }
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        val heading = headingLine.matchEntire(trimmed)
        val item = itemLine.matchEntire(line)
        val delimiter = when {
            trimmed.startsWith("```") -> "```"
            trimmed.startsWith("~~~") -> "~~~"
            else -> null
        }
        when {
            delimiter != null -> {
                flushParagraph()
                val code = mutableListOf<String>()
                val language = trimmed.drop(3).trim()
                index++
                while (index < lines.size && !lines[index].trim().startsWith(delimiter)) {
                    code += lines[index++]
                }
                add(Block.Code(language, code.joinToString("\n")))
            }
            trimmed.isBlank() -> flushParagraph()
            heading != null -> {
                flushParagraph()
                add(Block.Text(heading.groupValues[2], heading.groupValues[1].length))
            }
            separatorLine.matches(line) -> {
                flushParagraph()
                add(Block.Rule)
            }
            item != null -> {
                flushParagraph()
                val marker = item.groupValues[1].takeIf { it.first().isDigit() } ?: "•"
                add(Block.Item(marker, item.groupValues[2]))
            }
            trimmed.startsWith(">") -> {
                flushParagraph()
                add(Block.Quote(trimmed.drop(1).trimStart()))
            }
            line.contains('|') && index + 1 < lines.size &&
                tableCells(lines[index + 1]).all(tableDivider::matches) -> {
                flushParagraph()
                val rows = mutableListOf(tableCells(line))
                index += 2
                while (index < lines.size && lines[index].contains('|')) rows += tableCells(lines[index++])
                add(Block.Table(rows))
                continue
            }
            else -> paragraph += trimmed
        }
        index++
    }
    flushParagraph()
}

private val inlineTokens = Regex(
    "`([^`\\n]+)`|\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|" +
        "\\*([^*\\n]+)\\*|_([^_\\n]+)_|\\[([^\\]\\n]+)]\\((https?://[^\\s)]+)\\)",
)

@Composable
private fun inlineMarkdown(text: String, accent: Color, codeBackground: Color, codeFont: FontFamily): AnnotatedString =
    remember(text, accent, codeBackground, codeFont) {
        if (text.none { it == '*' || it == '_' || it == '`' || it == '[' }) AnnotatedString(text)
        else formatInline(text, accent, codeBackground, codeFont)
    }

private fun formatInline(text: String, accent: Color, codeBackground: Color, codeFont: FontFamily): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        for (match in inlineTokens.findAll(text)) {
            append(text.substring(index, match.range.first))
            val groups = match.groupValues
            when {
                groups[1].isNotEmpty() -> withStyle(
                    SpanStyle(fontFamily = codeFont, background = codeBackground),
                ) { append(groups[1]) }
                groups[2].isNotEmpty() || groups[3].isNotEmpty() ->
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(groups[2].ifEmpty { groups[3] })
                    }
                groups[4].isNotEmpty() || groups[5].isNotEmpty() ->
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(groups[4].ifEmpty { groups[5] })
                    }
                groups[7].isNotEmpty() -> withLink(
                    LinkAnnotation.Url(
                        url = groups[7],
                        styles = TextLinkStyles(style = SpanStyle(color = accent, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(groups[6]) }
            }
            index = match.range.last + 1
        }
        append(text.substring(index))
    }

@Composable
private fun markdownBlocks(text: String, streaming: Boolean): List<Block> {
    if (!streaming || text.length < 4096) return remember(text) { parseMarkdown(text) }

    // Long answers can grow faster than a full parse. Keep the last complete
    // render visible and collapse queued updates while parsing the next one.
    val latest by rememberUpdatedState(text)
    val first = remember { text }
    val blocks by produceState(initialValue = remember { parseMarkdown(first) }) {
        var rendered = first
        snapshotFlow { latest }.conflate().collect { source ->
            if (source != rendered) {
                value = withContext(Dispatchers.Default) { parseMarkdown(source) }
                rendered = source
            }
        }
    }
    return blocks
}

@Composable
internal fun Markdown(
    text: String,
    modifier: Modifier = Modifier,
    reading: ReadingPreferences = ReadingPreferences(),
    streaming: Boolean = false,
) {
    val blocks = markdownBlocks(text, streaming)
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val codeFont = reading.typography.codeFont.family
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(if (reading.compactSpacing) 8.dp else 12.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is Block.Text -> {
                        val style = when (block.level) {
                            0 -> typography.bodyLarge
                            1 -> typography.titleLarge
                            else -> typography.titleMedium
                        }
                        Text(
                            text = inlineMarkdown(block.body, colors.primary, colors.surfaceContainerHigh, codeFont),
                            modifier = if (block.level > 0) Modifier.semantics { heading() } else Modifier,
                            style = style.forReading(reading),
                        )
                    }
                    is Block.Item -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(block.marker, color = colors.primary, style = typography.bodyLarge.forReading(reading))
                        Text(inlineMarkdown(block.body, colors.primary, colors.surfaceContainerHigh, codeFont),
                            style = typography.bodyLarge.forReading(reading))
                    }
                    is Block.Quote -> Text(
                        text = inlineMarkdown(block.body, colors.primary, colors.surfaceContainerHigh, codeFont),
                        modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(12.dp),
                        color = colors.onSurfaceVariant,
                        style = typography.bodyLarge.forReading(reading).copy(fontStyle = FontStyle.Italic),
                    )
                    is Block.Code -> CodeBlock(block.source, block.language, reading)
                    is Block.Table -> TableBlock(block.rows, reading)
                    Block.Rule -> HorizontalDivider(color = colors.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(source: String, language: String, reading: ReadingPreferences) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val dark = colors.background == colorResource(R.color.chat_dark_background)
    val keyword = colorResource(if (dark) R.color.chat_dark_code_keyword else R.color.chat_light_code_keyword)
    val string = colorResource(if (dark) R.color.chat_dark_code_string else R.color.chat_light_code_string)
    val comment = colorResource(if (dark) R.color.chat_dark_code_comment else R.color.chat_light_code_comment)
    val highlighted = remember(source, language, keyword, string, comment) {
        highlightCode(source, language, keyword, string, comment)
    }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(colors.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.ifBlank { "Code" }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            IconAction(Glyph.Copy, "Copy code", {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Code", source))) }
            })
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Text(highlighted, style = TextStyle(fontFamily = reading.typography.codeFont.family, fontSize = 13.sp, lineHeight = 20.sp)
                .forReading(reading, applyTypeface = false))
        }
    }
}

private val codeKeywords = mapOf(
    "kotlin" to "val var fun class object interface if else when for in while is as return import package null true false",
    "java" to "new final public private protected static void class interface if else for while return import package null true false",
    "javascript" to "let const var function class new if else for while return import export from async await null true false",
    "typescript" to "let const var function class interface type new if else for while return import export from async await null true false",
    "python" to "def class if elif else for in while return import from as async await None True False",
    "json" to "null true false",
).mapValues { (_, words) -> words.split(" ").toSet() }

private val codeAliases = mapOf("kt" to "kotlin", "js" to "javascript", "ts" to "typescript", "py" to "python")

private const val CodeTokenPattern = """"(?:\\[^\n]|[^"\\\n])*"|'(?:\\[^\n]|[^'\\\n])*'|\b[\p{L}_][\p{L}\p{N}_]*\b|\b\d+(?:\.\d+)?\b"""
private val slashCommentTokens = Regex("""//[^\n]*|""" + CodeTokenPattern)
private val hashCommentTokens = Regex("""#[^\n]*|""" + CodeTokenPattern)
private val jsonTokens = Regex(CodeTokenPattern)

private fun highlightCode(source: String, language: String, keyword: Color, literal: Color, comment: Color): AnnotatedString {
    val name = language.lowercase()
    val id = codeAliases[name] ?: name
    val keywords = codeKeywords[id] ?: return AnnotatedString(source)
    // Keep formatting work bounded for large model outputs.
    if (source.length > 16_000) return AnnotatedString(source)
    val tokens = when (id) {
        "python" -> hashCommentTokens
        "json" -> jsonTokens
        else -> slashCommentTokens
    }
    return buildAnnotatedString {
        append(source)
        tokens.findAll(source).forEach { token ->
            val value = token.value
            val color = when {
                value.startsWith("//") || value.startsWith("#") -> comment
                value.startsWith("\"") || value.startsWith("'") || value.first().isDigit() -> literal
                value in keywords -> keyword
                else -> return@forEach
            }
            addStyle(SpanStyle(color = color), token.range.first, token.range.last + 1)
        }
    }
}

@Composable
private fun TableBlock(rows: List<List<String>>, reading: ReadingPreferences) {
    val colors = MaterialTheme.colorScheme
    val columns = rows.maxOf { it.size }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(colors.surfaceContainerLow).horizontalScroll(rememberScrollState()),
    ) {
        rows.forEachIndexed { index, cells ->
            Row(
                modifier = if (index == 0) Modifier.background(colors.surfaceContainerHigh) else Modifier,
            ) {
                repeat(columns) { column ->
                    val cell = cells.getOrElse(column) { "" }
                    Text(
                        inlineMarkdown(cell, colors.primary, colors.surfaceContainerHigh, reading.typography.codeFont.family),
                        Modifier.width(136.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        style = (if (index == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                            .forReading(reading),
                    )
                }
            }
            if (index != rows.lastIndex) HorizontalDivider(color = colors.outlineVariant)
        }
    }
}
