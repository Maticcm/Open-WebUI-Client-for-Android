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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.R
import com.maticcm.openwebuiclient.core.CodeTokenKind
import com.maticcm.openwebuiclient.core.ColumnAlignment
import com.maticcm.openwebuiclient.core.InlineSegment
import com.maticcm.openwebuiclient.core.MarkdownBlock as Block
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.parseInlineSegments
import com.maticcm.openwebuiclient.core.parseMarkdown
import com.maticcm.openwebuiclient.core.tokenizeCode
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun inlineSegments(text: String, streaming: Boolean): List<InlineSegment> =
    remember(text, streaming) { parseInlineSegments(text, streaming = streaming) }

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
    contentColor: Color = Color.Unspecified,
) {
    val blocks = markdownBlocks(text, streaming)
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val codeFont = reading.typography.codeFont.family
    val effectiveContentColor = when {
        contentColor != Color.Unspecified -> contentColor
        LocalContentColor.current == Color.Black && colors.background.luminance() < 0.5f -> colors.onSurface
        else -> LocalContentColor.current
    }
    val mutedMode = contentColor != Color.Unspecified
    val linkAccent = if (mutedMode) effectiveContentColor else colors.primary
    val markerColor = if (mutedMode) effectiveContentColor else colors.primary
    val checkboxFill = if (mutedMode) effectiveContentColor else colors.onSurface
    val checkboxCheck = if (mutedMode) colors.surface else colors.surface

    CompositionLocalProvider(LocalContentColor provides effectiveContentColor) {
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
                        InlineMathText(
                            segments = inlineSegments(block.body, streaming),
                            style = style.forReading(reading),
                            accent = linkAccent,
                            codeBackground = colors.surfaceContainerHigh,
                            codeFont = codeFont,
                            reading = reading,
                            modifier = if (block.level > 0) Modifier.semantics { heading() } else Modifier,
                        )
                    }
                    is Block.Item -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val checked = block.checked
                        val style = typography.bodyLarge.forReading(reading)
                        if (checked == null) {
                            Text(block.marker, color = markerColor, style = style)
                        } else {
                            val size = with(LocalDensity.current) { style.fontSize.toDp() * .88f }
                            val inset = with(LocalDensity.current) { (style.lineHeight.toDp() - size) / 2 }
                            val outline = RoundedCornerShape(size * .24f)
                            Box(
                                Modifier.padding(top = inset.coerceAtLeast(0.dp)).size(size)
                                    .then(if (checked) Modifier.background(checkboxFill, outline)
                                        else Modifier.border(1.dp, colors.onSurfaceVariant, outline))
                                    .clearAndSetSemantics {
                                        contentDescription = if (checked) "Completed task" else "Open task"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) AppIcon(Glyph.Check, color = checkboxCheck, size = size * .9f)
                            }
                        }
                        InlineMathText(
                            segments = inlineSegments(block.body, streaming),
                            style = style,
                            accent = linkAccent,
                            codeBackground = colors.surfaceContainerHigh,
                            codeFont = codeFont,
                            reading = reading,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    is Block.Quote -> InlineMathText(
                        segments = inlineSegments(block.body, streaming),
                        style = typography.bodyLarge.forReading(reading).copy(fontStyle = FontStyle.Italic),
                        accent = linkAccent,
                        codeBackground = colors.surfaceContainerHigh,
                        codeFont = codeFont,
                        reading = reading,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(12.dp),
                    )
                    is Block.Math -> MathBlock(block.latex, block.closed, streaming, reading)
                    is Block.Mermaid -> MermaidBlock(block.source, block.closed, streaming, reading)
                    is Block.Code -> CodeBlock(block.source, block.displaySource, block.language, reading)
                    is Block.Table -> TableBlock(block, reading, streaming, linkAccent)
                    Block.Rule -> HorizontalDivider(color = colors.outlineVariant)
                }
            }
        }
        }
    }
}

internal data class SyntaxPalette(
    val keyword: Color,
    val type: Color,
    val function: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val property: Color,
    val added: Color,
    val removed: Color,
)

@Composable
private fun CodeBlock(source: String, displayCode: String, language: String, reading: ReadingPreferences) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val dark = colors.background.luminance() < 0.5f
    val palette = SyntaxPalette(
        keyword = colorResource(if (dark) R.color.chat_dark_code_keyword else R.color.chat_light_code_keyword),
        type = colorResource(if (dark) R.color.chat_dark_code_type else R.color.chat_light_code_type),
        function = colorResource(if (dark) R.color.chat_dark_code_function else R.color.chat_light_code_function),
        string = colorResource(if (dark) R.color.chat_dark_code_string else R.color.chat_light_code_string),
        number = colorResource(if (dark) R.color.chat_dark_code_number else R.color.chat_light_code_number),
        comment = colorResource(if (dark) R.color.chat_dark_code_comment else R.color.chat_light_code_comment),
        property = colorResource(if (dark) R.color.chat_dark_code_property else R.color.chat_light_code_property),
        added = colorResource(if (dark) R.color.chat_dark_code_added else R.color.chat_light_code_added),
        removed = colorResource(if (dark) R.color.chat_dark_code_removed else R.color.chat_light_code_removed),
    )
    // A terminating line break belongs to the copied source, but should not add
    // an empty visual line below the last line of code.
    val displaySource = remember(displayCode) {
        when {
            displayCode.endsWith("\r\n") -> displayCode.dropLast(2)
            displayCode.endsWith("\n") || displayCode.endsWith("\r") -> displayCode.dropLast(1)
            else -> displayCode
        }
    }
    val highlighted = remember(displaySource, language, palette) {
        highlightCode(displaySource, language, palette)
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
            var copied by remember(source) { mutableStateOf(false) }
            if (copied) LaunchedEffect(source) {
                kotlinx.coroutines.delay(1500)
                copied = false
            }
            IconAction(if (copied) Glyph.Check else Glyph.Copy, if (copied) "Code copied" else "Copy code", {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Code", source)))
                    copied = true
                }
            })
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Text(
                text = highlighted,
                softWrap = false,
                color = colors.onSurface,
                style = TextStyle(
                    fontFamily = reading.typography.codeFont.family,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontFeatureSettings = CODE_FONT_FEATURES,
                ).forReading(reading, applyTypeface = false),
            )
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

internal fun highlightCode(source: String, language: String, palette: SyntaxPalette): AnnotatedString {
    val tokens = tokenizeCode(source, language)
    if (tokens.isEmpty()) return AnnotatedString(source)
    return buildAnnotatedString {
        append(source)
        for (token in tokens) {
            val style = when (token.kind) {
                CodeTokenKind.KEYWORD -> SpanStyle(color = palette.keyword)
                CodeTokenKind.TYPE -> SpanStyle(color = palette.type)
                CodeTokenKind.FUNCTION -> SpanStyle(color = palette.function)
                CodeTokenKind.STRING -> SpanStyle(color = palette.string)
                CodeTokenKind.NUMBER -> SpanStyle(color = palette.number)
                CodeTokenKind.COMMENT -> SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)
                CodeTokenKind.PROPERTY -> SpanStyle(color = palette.property)
                CodeTokenKind.ADDED -> SpanStyle(color = palette.added)
                CodeTokenKind.REMOVED -> SpanStyle(color = palette.removed)
            }
            addStyle(style, token.start, token.end)
        }
    }
}

@Composable
private fun TableBlock(
    table: Block.Table,
    reading: ReadingPreferences,
    streaming: Boolean,
    linkAccent: Color,
) {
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
                        InlineMathText(
                            segments = inlineSegments(cell, streaming),
                            style = (if (index == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                                .forReading(reading),
                            accent = linkAccent,
                            codeBackground = colors.surfaceContainerHigh,
                            codeFont = reading.typography.codeFont.family,
                            reading = reading,
                            textAlign = when (table.alignments[column]) {
                                ColumnAlignment.START -> TextAlign.Start
                                ColumnAlignment.LEFT -> TextAlign.Left
                                ColumnAlignment.CENTER -> TextAlign.Center
                                ColumnAlignment.RIGHT -> TextAlign.Right
                            },
                            modifier = Modifier.width(cellWidth).padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (index != rows.lastIndex) HorizontalDivider(Modifier.width(cellWidth * columns), color = colors.outlineVariant)
            }
        }
    }
}
