package com.maticcm.openwebuiclient.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.R
import com.maticcm.openwebuiclient.core.ColumnAlignment
import com.maticcm.openwebuiclient.core.MarkdownBlock as Block
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.parseMarkdown
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val inlineTokens = Regex(
    "`([^`\\n]+)`|\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|" +
        "\\*([^*\\n]+)\\*|_([^_\\n]+)_|\\[([^\\[\\]\\n]+)]\\((https?://[^\\s)]+)\\)|~~([^~\\n]+)~~",
)

@Composable
private fun inlineMarkdown(text: String, accent: Color, codeBackground: Color, codeFont: FontFamily): AnnotatedString =
    remember(text, accent, codeBackground, codeFont) {
        if (text.none { it == '*' || it == '_' || it == '`' || it == '[' || it == '~' }) AnnotatedString(text)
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
                groups[8].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(groups[8])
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
                        val checked = block.checked
                        val style = typography.bodyLarge.forReading(reading)
                        if (checked == null) {
                            Text(block.marker, color = colors.primary, style = style)
                        } else {
                            val size = with(LocalDensity.current) { style.fontSize.toDp() * .88f }
                            val inset = with(LocalDensity.current) { (style.lineHeight.toDp() - size) / 2 }
                            val outline = RoundedCornerShape(size * .24f)
                            Box(
                                Modifier.padding(top = inset.coerceAtLeast(0.dp)).size(size)
                                    .then(if (checked) Modifier.background(colors.onSurface, outline)
                                        else Modifier.border(1.dp, colors.onSurfaceVariant, outline))
                                    .clearAndSetSemantics {
                                        contentDescription = if (checked) "Completed task" else "Open task"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) AppIcon(Glyph.Check, color = colors.surface, size = size * .9f)
                            }
                        }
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
                    is Block.Table -> TableBlock(block, reading)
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
            Text(language.ifBlank { "Code" }, modifier = Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            SaveCodeAction(source)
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

// Keep the exact user-selected snapshot in memory only. A later streaming update or
// recreated activity must never silently substitute a different response at this URI.
@Composable
private fun SaveCodeAction(source: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    fun status(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val snapshot = pending
        pending = null
        if (uri != null) {
            if (snapshot == null || uri.scheme != "content") {
                status("Could not save code. Try again.")
            } else scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val output = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(snapshot) }
                        true
                    } catch (_: IOException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    } catch (_: IllegalArgumentException) {
                        false
                    }
                }
                status(if (saved) "Code saved" else "Could not write to this location.")
            }
        }
    }
    // A fixed .txt name keeps arbitrary model-supplied language metadata out of the filename.
    IconAction(Glyph.Share, "Save code", {
        pending = source
        try {
            launcher.launch("code.txt")
        } catch (_: ActivityNotFoundException) {
            pending = null
            status("No document picker is available.")
        }
    }, modifier = Modifier.scale(1f, -1f), enabled = source.isNotEmpty() && pending == null)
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

private const val CodeTokenPattern = """"(?:\\[^\n]|[^"\\\n])*+"|'(?:\\[^\n]|[^'\\\n])*+'|\b[\p{L}_][\p{L}\p{N}_]*\b|\b\d+(?:\.\d+)?\b"""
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
private fun TableBlock(table: Block.Table, reading: ReadingPreferences) {
    val rows = table.rows
    val colors = MaterialTheme.colorScheme
    val columns = table.alignments.size
    if (columns == 0) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cellWidth = if (constraints.hasBoundedWidth) maxOf(136.dp, maxWidth / columns) else 136.dp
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
                            Modifier.width(cellWidth).padding(horizontal = 12.dp, vertical = 8.dp),
                            textAlign = when (table.alignments[column]) {
                                ColumnAlignment.START -> TextAlign.Start
                                ColumnAlignment.LEFT -> TextAlign.Left
                                ColumnAlignment.CENTER -> TextAlign.Center
                                ColumnAlignment.RIGHT -> TextAlign.Right
                            },
                            style = (if (index == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                                .forReading(reading),
                        )
                    }
                }
                if (index != rows.lastIndex) HorizontalDivider(Modifier.width(cellWidth * columns), color = colors.outlineVariant)
            }
        }
    }
}
