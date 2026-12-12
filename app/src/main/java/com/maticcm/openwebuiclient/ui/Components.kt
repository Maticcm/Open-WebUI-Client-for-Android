package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class Glyph {
    Menu, Plus, Down, Back, Forward, Send, Stop, Copy, Share, Settings, Server, Search,
    Check, Close, Refresh, Trash, SignOut, Link, Code, Write, Spark, More, ArrowUpRight, Chat,
}

@Composable
internal fun AppIcon(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    size: Dp = 22.dp,
) {
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        val stroke = 1.8f * unit
        fun point(x: Number, y: Number) = Offset(x.toFloat() * unit, y.toFloat() * unit)
        fun line(x1: Number, y1: Number, x2: Number, y2: Number) =
            drawLine(color, point(x1, y1), point(x2, y2), stroke, StrokeCap.Round)
        fun poly(vararg coords: Int) {
            val path = Path().apply {
                moveTo(coords[0] * unit, coords[1] * unit)
                for (i in 2 until coords.size step 2) lineTo(coords[i] * unit, coords[i + 1] * unit)
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        fun rect(x: Int, y: Int, width: Int, height: Int, filled: Boolean = false) {
            val top = point(x, y)
            val rectSize = Size(width * unit, height * unit)
            val corner = androidx.compose.ui.geometry.CornerRadius(2f * unit)
            if (filled) drawRoundRect(color, top, rectSize, corner)
            else drawRoundRect(color, top, rectSize, corner, style = Stroke(stroke))
        }
        fun circle(x: Int, y: Int, radius: Number, filled: Boolean = false) {
            if (filled) drawCircle(color, radius.toFloat() * unit, point(x, y))
            else drawCircle(color, radius.toFloat() * unit, point(x, y), style = Stroke(stroke))
        }
        when (glyph) {
            Glyph.Menu -> {
                rect(3, 5, 18, 14)
                line(9, 5, 9, 19)
            }
            Glyph.Chat -> poly(4, 5, 20, 5, 20, 16, 10, 16, 5, 20, 5, 16, 4, 16, 4, 5)
            Glyph.Plus -> {
                line(5, 12, 19, 12)
                line(12, 5, 12, 19)
            }
            Glyph.Down -> poly(6, 9, 12, 15, 18, 9)
            Glyph.Back -> {
                poly(12, 5, 5, 12, 12, 19)
                line(5, 12, 20, 12)
            }
            Glyph.Forward -> poly(9, 6, 15, 12, 9, 18)
            Glyph.Send -> {
                poly(5, 11, 12, 4, 19, 11)
                line(12, 4, 12, 20)
            }
            Glyph.Stop -> rect(6, 6, 12, 12, filled = true)
            Glyph.Copy -> {
                rect(8, 8, 12, 12)
                poly(5, 16, 4, 16, 4, 4, 16, 4, 16, 5)
            }
            Glyph.Share -> {
                poly(8, 11, 12, 7, 16, 11)
                line(12, 7, 12, 16)
                poly(5, 13, 5, 20, 19, 20, 19, 13)
            }
            Glyph.Settings -> {
                line(4, 7, 20, 7)
                line(4, 17, 20, 17)
                circle(9, 7, 2.3, true)
                circle(15, 17, 2.3, true)
            }
            Glyph.Server -> {
                rect(3, 5, 18, 6)
                rect(3, 13, 18, 6)
                circle(7, 8, 0.9, true)
                circle(7, 16, 0.9, true)
            }
            Glyph.Search -> {
                circle(10, 10, 5.5)
                line(14, 14, 20, 20)
            }
            Glyph.Check -> poly(5, 12, 10, 17, 19, 7)
            Glyph.Close -> {
                line(6, 6, 18, 18)
                line(6, 18, 18, 6)
            }
            Glyph.Refresh -> {
                drawArc(color, 35f, 290f, false, point(4, 4), Size(16 * unit, 16 * unit),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                poly(20, 4, 20, 9, 15, 9)
            }
            Glyph.Trash -> {
                poly(6, 7, 7, 20, 17, 20, 18, 7)
                line(4, 7, 20, 7)
                poly(9, 7, 9, 4, 15, 4, 15, 7)
            }
            Glyph.SignOut -> {
                poly(11, 5, 4, 5, 4, 19, 11, 19)
                line(9, 12, 21, 12)
                poly(16, 7, 21, 12, 16, 17)
            }
            Glyph.Link -> {
                poly(10, 7, 13, 4, 17, 4, 20, 7, 20, 11, 17, 14)
                poly(7, 10, 4, 13, 4, 17, 7, 20, 11, 20, 14, 17)
                line(9, 15, 15, 9)
            }
            Glyph.Code -> {
                poly(8, 6, 3, 12, 8, 18)
                poly(16, 6, 21, 12, 16, 18)
                line(14, 5, 10, 19)
            }
            Glyph.Write -> {
                poly(4, 15, 4, 20, 9, 20, 20, 9, 15, 4, 4, 15)
                line(12, 7, 17, 12)
            }
            Glyph.Spark -> {
                poly(5, 11, 9, 11, 11, 5, 13, 11, 19, 13, 13, 15, 11, 20, 9, 15, 5, 13)
                line(17, 5, 21, 5)
                line(19, 3, 19, 7)
            }
            Glyph.More -> {
                circle(5, 12, 1.5, true)
                circle(12, 12, 1.5, true)
                circle(19, 12, 1.5, true)
            }
            Glyph.ArrowUpRight -> {
                poly(7, 6, 18, 6, 18, 17)
                line(6, 18, 18, 6)
            }
        }
    }
}

@Composable
internal fun IconAction(
    icon: Glyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
) {
    Box(
        modifier.size(Layout.touchTarget).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(icon, color = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

@Composable
internal fun BrandMark(size: Dp = 48.dp, framed: Boolean = true) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = InkAccent()
    val frame = if (framed) {
        Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(size * .24f))
    } else Modifier
    Box(Modifier.size(size).then(frame), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size * if (framed) .66f else 1f)) {
            val u = this.size.minDimension / 24f
            // Two offset lines join to form an open conversation mark.
            val stem = Path().apply {
                moveTo(20 * u, 6 * u)
                lineTo(9 * u, 6 * u)
                cubicTo(5.5f * u, 6 * u, 4 * u, 8 * u, 4 * u, 11 * u)
                lineTo(4 * u, 19 * u)
                lineTo(9 * u, 15 * u)
                lineTo(15 * u, 15 * u)
            }
            drawPath(stem, ink, style = Stroke(2.15f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(accent, radius = 1.65f * u, center = Offset(20 * u, 15 * u))
        }
    }
}

@Composable
internal fun ScreenBar(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(Glyph.Back, "Back", onBack)
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(start = if (onBack == null) 12.dp else 4.dp)
                .semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
internal fun PageTitle(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
