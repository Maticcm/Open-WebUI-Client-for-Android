package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.Context
import android.graphics.Paint
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.InlineSegment
import com.maticcm.openwebuiclient.core.ReadingPreferences
import io.ratex.DisplayList
import io.ratex.RaTeXEngine
import io.ratex.RaTeXFontLoader
import io.ratex.RaTeXRenderer
import kotlin.math.ceil
import kotlinx.coroutines.launch

internal const val CODE_FONT_FEATURES = "liga 0, clig 0, calt 0, dlig 0, rlig 0"

private class Ref<T>(var value: T)

internal sealed interface MathOutcome {
    data class Success(val displayList: DisplayList) : MathOutcome
    data class Failure(val message: String) : MathOutcome
}

internal object LatexCache {
    private data class Key(val latex: String, val displayMode: Boolean, val colorArgb: Int)

    private val cache = LruCache<Key, MathOutcome>(256)
    private val equationWrapper = Regex("""^\\begin\{(equation\*?)\}([\s\S]*?)\\end\{\1\}$""")
    private val alignWrapper = Regex("""^\\begin\{(align\*?)\}([\s\S]*?)\\end\{\1\}$""")
    private val gatherWrapper = Regex("""^\\begin\{(gather\*?)\}([\s\S]*?)\\end\{\1\}$""")
    private val labelCommand = Regex("""\\label\{[^}]*\}""")

    fun normalizeLatex(latex: String): String {
        var current = latex.trim()
        equationWrapper.matchEntire(current)?.let {
            current = it.groupValues[2].trim()
        }
        alignWrapper.matchEntire(current)?.let {
            current = "\\begin{aligned}\n${it.groupValues[2].trim()}\n\\end{aligned}"
        }
        gatherWrapper.matchEntire(current)?.let {
            current = "\\begin{gathered}\n${it.groupValues[2].trim()}\n\\end{gathered}"
        }
        return labelCommand.replace(current, "").trim()
    }

    fun parseCached(
        context: Context,
        latex: String,
        displayMode: Boolean,
        colorArgb: Int,
        cacheFailure: Boolean = true,
    ): MathOutcome {
        val normalized = normalizeLatex(latex)
        if (normalized.isEmpty()) return MathOutcome.Failure("Empty expression")
        val key = Key(normalized, displayMode, colorArgb)
        cache.get(key)?.let { return it }

        val outcome = try {
            RaTeXFontLoader.ensureLoaded(context.applicationContext, "fonts")
            val dl = RaTeXEngine.parseBlocking(normalized, displayMode = displayMode, color = colorArgb)
            MathOutcome.Success(dl)
        } catch (t: Throwable) {
            MathOutcome.Failure(t.message ?: "Invalid LaTeX")
        }
        if (outcome is MathOutcome.Success || (cacheFailure && cache.size() < 240)) {
            cache.put(key, outcome)
        }
        return outcome
    }
}

@Composable
internal fun MathBlock(
    latex: String,
    closed: Boolean,
    streaming: Boolean,
    reading: ReadingPreferences,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val contentColor = LocalContentColor.current.let {
        if (it == Color.Unspecified) colors.onSurface else it
    }
    val colorArgb = contentColor.toArgb()
    val density = LocalDensity.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val baseStyle = MaterialTheme.typography.bodyLarge.forReading(reading)
    val mathFontSizeSp = baseStyle.fontSize * 1.14f
    val mathFontSizePx = with(density) { mathFontSizeSp.toPx() }

    val outcome = remember(latex, colorArgb, closed, streaming) {
        LatexCache.parseCached(
            context = context,
            latex = latex,
            displayMode = true,
            colorArgb = colorArgb,
            cacheFailure = closed || !streaming,
        )
    }

    val lastValid = remember { Ref<DisplayList?>(null) }
    val activeDisplayList = when (outcome) {
        is MathOutcome.Success -> {
            lastValid.value = outcome.displayList
            outcome.displayList
        }
        is MathOutcome.Failure -> if (streaming && !closed) lastValid.value else null
    }

    if (activeDisplayList != null) {
        val renderer = remember(activeDisplayList, mathFontSizePx) {
            RaTeXRenderer(activeDisplayList, mathFontSizePx) { RaTeXFontLoader.getTypeface(it) }
        }
        val widthDp = with(density) { ceil(renderer.widthPx).coerceAtLeast(1f).toDp() }
        val heightDp = with(density) { ceil(renderer.totalHeightPx).coerceAtLeast(1f).toDp() }

        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .testTag("math-block")
                .semantics { contentDescription = "Math equation: $latex" },
        ) {
            val containerMinWidth = maxWidth
            Box(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .clickable(onClickLabel = "Copy equation") {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Equation", latex)))
                        }
                        Toast.makeText(context, "Equation copied", Toast.LENGTH_SHORT).show()
                    },
            ) {
                Box(
                    Modifier
                        .widthIn(min = containerMinWidth)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(widthDp, heightDp)) {
                        drawIntoCanvas { canvas ->
                            renderer.draw(canvas.nativeCanvas)
                        }
                    }
                }
            }
        }
    } else {
        val showCodeStyle = !(streaming && !closed)
        Box(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (showCodeStyle) colors.surfaceContainerLow else Color.Transparent)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("math-fallback"),
        ) {
            Text(
                text = latex,
                color = if (contentColor != colors.onSurface) contentColor else colors.onSurfaceVariant,
                style = baseStyle.copy(
                    fontFamily = reading.typography.codeFont.family,
                    fontSize = baseStyle.fontSize * 0.9f,
                    fontFeatureSettings = CODE_FONT_FEATURES,
                ),
            )
        }
    }
}

private sealed interface MathRun {
    data class Inline(val segments: List<InlineSegment>) : MathRun
    data class Display(val latex: String) : MathRun
}

@Composable
internal fun InlineMathText(
    segments: List<InlineSegment>,
    style: TextStyle,
    accent: Color,
    codeBackground: Color,
    codeFont: FontFamily,
    reading: ReadingPreferences,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
) {
    if (segments.isEmpty()) return
    val hasMath = remember(segments) { segments.any { it is InlineSegment.Math } }
    if (!hasMath) {
        val annotated = remember(segments, accent, codeBackground, codeFont) {
            buildPlainAnnotatedString(segments, accent, codeBackground, codeFont)
        }
        Text(
            text = annotated,
            modifier = modifier,
            color = color,
            textAlign = textAlign,
            style = style,
        )
        return
    }

    val runs = remember(segments) { splitDisplayMathRuns(segments) }
    val resolvedColor = if (color != Color.Unspecified) color else LocalContentColor.current.let {
        if (it == Color.Unspecified) MaterialTheme.colorScheme.onSurface else it
    }
    val colorArgb = resolvedColor.toArgb()

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        runs.forEach { run ->
            when (run) {
                is MathRun.Display -> MathBlock(
                    latex = run.latex,
                    closed = true,
                    streaming = false,
                    reading = reading,
                )
                is MathRun.Inline -> InlineMathRunText(
                    segments = run.segments,
                    style = style,
                    color = color,
                    colorArgb = colorArgb,
                    accent = accent,
                    codeBackground = codeBackground,
                    codeFont = codeFont,
                    reading = reading,
                    textAlign = textAlign,
                )
            }
        }
    }
}

@Composable
private fun InlineMathRunText(
    segments: List<InlineSegment>,
    style: TextStyle,
    color: Color,
    colorArgb: Int,
    accent: Color,
    codeBackground: Color,
    codeFont: FontFamily,
    reading: ReadingPreferences,
    textAlign: TextAlign?,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bodyFontSizePx = with(density) { style.fontSize.toPx() }
    val mathFontSizePx = bodyFontSizePx * 1.12f
    val textCenterAboveBaselinePx = remember(bodyFontSizePx) {
        val paint = Paint().apply { textSize = bodyFontSizePx }
        val fm = paint.fontMetrics
        (-fm.ascent - fm.descent) / 2f
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.MAX_VALUE
        val parsedInline = remember(segments, colorArgb, mathFontSizePx) {
            buildMap<String, RaTeXRenderer?> {
                for (seg in segments) {
                    if (seg is InlineSegment.Math && seg.latex !in this) {
                        val outcome = LatexCache.parseCached(context, seg.latex, displayMode = false, colorArgb = colorArgb)
                        put(
                            seg.latex,
                            (outcome as? MathOutcome.Success)?.let {
                                RaTeXRenderer(it.displayList, mathFontSizePx) { fontId -> RaTeXFontLoader.getTypeface(fontId) }
                            },
                        )
                    }
                }
            }
        }

        val hasOversizedInline = parsedInline.values.any { r -> r != null && r.widthPx > maxWidthPx * 0.94f }
        if (hasOversizedInline) {
            // Split oversized inline formulas into horizontally scrollable strips so they never clip.
            val chunked = remember(segments, parsedInline, maxWidthPx) {
                splitOversizedInline(segments, parsedInline, maxWidthPx * 0.94f)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                chunked.forEach { piece ->
                    when (piece) {
                        is MathRun.Display -> MathBlock(
                            latex = piece.latex,
                            closed = true,
                            streaming = false,
                            reading = reading,
                        )
                        is MathRun.Inline -> SingleInlineParagraph(
                            segments = piece.segments,
                            parsedRenderers = parsedInline,
                            style = style,
                            color = color,
                            accent = accent,
                            codeBackground = codeBackground,
                            codeFont = codeFont,
                            textAlign = textAlign,
                            bodyFontSizePx = bodyFontSizePx,
                            textCenterAboveBaselinePx = textCenterAboveBaselinePx,
                        )
                    }
                }
            }
        } else {
            SingleInlineParagraph(
                segments = segments,
                parsedRenderers = parsedInline,
                style = style,
                color = color,
                accent = accent,
                codeBackground = codeBackground,
                codeFont = codeFont,
                textAlign = textAlign,
                bodyFontSizePx = bodyFontSizePx,
                textCenterAboveBaselinePx = textCenterAboveBaselinePx,
            )
        }
    }
}

@Composable
private fun SingleInlineParagraph(
    segments: List<InlineSegment>,
    parsedRenderers: Map<String, RaTeXRenderer?>,
    style: TextStyle,
    color: Color,
    accent: Color,
    codeBackground: Color,
    codeFont: FontFamily,
    textAlign: TextAlign?,
    bodyFontSizePx: Float,
    textCenterAboveBaselinePx: Float,
) {
    val density = LocalDensity.current
    val horizontalPadPx = with(density) { 1.5.dp.toPx() }
    val (annotated, inlineContent) = remember(
        segments,
        parsedRenderers,
        accent,
        codeBackground,
        codeFont,
        bodyFontSizePx,
        textCenterAboveBaselinePx,
        horizontalPadPx,
    ) {
        val contentMap = mutableMapOf<String, InlineTextContent>()
        val text = buildAnnotatedString {
            segments.forEachIndexed { idx, segment ->
                when (segment) {
                    is InlineSegment.Text -> appendStyledText(segment, accent, codeBackground, codeFont)
                    is InlineSegment.Math -> {
                        val renderer = parsedRenderers[segment.latex]
                        if (renderer == null) {
                            withStyle(
                                SpanStyle(
                                    fontFamily = codeFont,
                                    background = codeBackground,
                                    fontFeatureSettings = CODE_FONT_FEATURES,
                                ),
                            ) {
                                append(segment.latex)
                            }
                        } else {
                            val id = "math_${idx}_${segment.latex.hashCode()}"
                            val widthPx = ceil(renderer.widthPx + horizontalPadPx * 2f).coerceAtLeast(1f)
                            val centerFromFormulaTopPx = renderer.heightPx - textCenterAboveBaselinePx
                            val belowCenterPx = renderer.depthPx + textCenterAboveBaselinePx
                            val halfSpanPx = maxOf(centerFromFormulaTopPx, belowCenterPx, bodyFontSizePx * 0.5f)
                            val placeholderHeightPx = 2f * halfSpanPx
                            val topOffsetPx = (halfSpanPx - centerFromFormulaTopPx).coerceAtLeast(0f)

                            val widthSp = with(density) { widthPx.toSp() }
                            val heightSp = with(density) { placeholderHeightPx.toSp() }

                            contentMap[id] = InlineTextContent(
                                Placeholder(widthSp, heightSp, PlaceholderVerticalAlign.TextCenter),
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawIntoCanvas { canvas ->
                                        canvas.nativeCanvas.save()
                                        canvas.nativeCanvas.translate(horizontalPadPx, topOffsetPx)
                                        renderer.draw(canvas.nativeCanvas)
                                        canvas.nativeCanvas.restore()
                                    }
                                }
                            }
                            appendInlineContent(id, alternateText = segment.latex)
                        }
                    }
                }
            }
        }
        text to contentMap
    }

    Text(
        text = annotated,
        inlineContent = inlineContent,
        color = color,
        textAlign = textAlign,
        style = style,
    )
}

private fun splitDisplayMathRuns(segments: List<InlineSegment>): List<MathRun> = buildList {
    val currentInline = mutableListOf<InlineSegment>()
    for (segment in segments) {
        if (segment is InlineSegment.Math && segment.displayMode) {
            if (currentInline.isNotEmpty()) {
                add(MathRun.Inline(currentInline.toList()))
                currentInline.clear()
            }
            add(MathRun.Display(segment.latex))
        } else {
            currentInline += segment
        }
    }
    if (currentInline.isNotEmpty()) {
        add(MathRun.Inline(currentInline.toList()))
    }
}

private fun splitOversizedInline(
    segments: List<InlineSegment>,
    renderers: Map<String, RaTeXRenderer?>,
    maxWidthPx: Float,
): List<MathRun> = buildList {
    val current = mutableListOf<InlineSegment>()
    for (seg in segments) {
        val renderer = (seg as? InlineSegment.Math)?.let { renderers[it.latex] }
        if (seg is InlineSegment.Math && renderer != null && renderer.widthPx > maxWidthPx) {
            if (current.isNotEmpty()) {
                add(MathRun.Inline(current.toList()))
                current.clear()
            }
            add(MathRun.Display(seg.latex))
        } else {
            current += seg
        }
    }
    if (current.isNotEmpty()) {
        add(MathRun.Inline(current.toList()))
    }
}

private fun buildPlainAnnotatedString(
    segments: List<InlineSegment>,
    accent: Color,
    codeBackground: Color,
    codeFont: FontFamily,
): AnnotatedString = buildAnnotatedString {
    for (segment in segments) {
        if (segment is InlineSegment.Text) {
            appendStyledText(segment, accent, codeBackground, codeFont)
        }
    }
}

private fun AnnotatedString.Builder.appendStyledText(
    segment: InlineSegment.Text,
    accent: Color,
    codeBackground: Color,
    codeFont: FontFamily,
) {
    val style = SpanStyle(
        fontWeight = if (segment.bold) FontWeight.SemiBold else null,
        fontStyle = if (segment.italic) FontStyle.Italic else null,
        textDecoration = when {
            segment.strikethrough && segment.linkUrl != null ->
                TextDecoration.combine(listOf(TextDecoration.LineThrough, TextDecoration.Underline))
            segment.strikethrough -> TextDecoration.LineThrough
            segment.linkUrl != null -> TextDecoration.Underline
            else -> null
        },
        fontFamily = if (segment.code) codeFont else null,
        fontFeatureSettings = if (segment.code) CODE_FONT_FEATURES else null,
        background = if (segment.code) codeBackground else Color.Unspecified,
        color = if (segment.linkUrl != null) accent else Color.Unspecified,
    )
    val link = segment.linkUrl
    if (link != null) {
        withLink(LinkAnnotation.Url(url = link, styles = TextLinkStyles(style = style))) {
            append(segment.text)
        }
    } else if (style != SpanStyle()) {
        withStyle(style) { append(segment.text) }
    } else {
        append(segment.text)
    }
}
