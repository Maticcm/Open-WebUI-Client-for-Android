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
    Globe, Sliders, Temporary, Key,
    Menu, Heart, Plus, Minus, Down, Back, Forward, Send, Stop, Copy, Share, Settings, Server, Search,
    Check, Close, Refresh, Trash, SignOut, Link, Code, Expand, Write, More, Chat, ChatPlus, Unread, File, Image, Camera, Attach, Import,
    Pin, Archive, Unarchive, Folder, Sort, Clock, Fork, Mic, Muted, Wave, Speaker, Pause, Play, End,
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
            Glyph.Key -> {
                circle(8, 8, 4)
                line(11, 11, 20, 20)
                line(16, 16, 19, 13)
                line(19, 19, 22, 16)
            }
            Glyph.Globe -> {
                circle(12, 12, 9)
                drawOval(color, point(8, 3), Size(8 * unit, 18 * unit), style = Stroke(stroke))
                line(3, 12, 21, 12)
            }
            Glyph.Sliders -> {
                line(3, 7, 6, 7); circle(9, 7, 2.5); line(12, 7, 21, 7)
                line(3, 17, 12, 17); circle(15, 17, 2.5); line(18, 17, 21, 17)
            }
            Glyph.Temporary -> {
                for (i in 0..7) {
                    if (i == 2) continue
                    drawArc(color, 45f * i + 6f, 30f, false, point(3, 3), Size(18 * unit, 18 * unit),
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                poly(5, 18, 4, 21, 9, 20)
            }
            Glyph.Mic, Glyph.Muted -> {
                rect(9, 3, 6, 12)
                poly(5, 11, 5, 13, 7, 16, 10, 18, 14, 18, 17, 16, 19, 13, 19, 11)
                line(12, 18, 12, 21)
                if (glyph == Glyph.Muted) line(3, 3, 21, 21)
            }
            Glyph.Wave -> listOf(3, 6, 9, 5, 2).forEachIndexed { index, h ->
                line(4 + index * 4, 12 - h, 4 + index * 4, 12 + h)
            }
            Glyph.Speaker -> {
                poly(3, 9, 7, 9, 12, 5, 12, 19, 7, 15, 3, 15, 3, 9)
                poly(16, 9, 17, 12, 16, 15)
                poly(19, 6, 21, 10, 21, 14, 19, 18)
            }
            Glyph.Pause -> { rect(7, 5, 3, 14, true); rect(14, 5, 3, 14, true) }
            Glyph.Play -> poly(6, 4, 19, 12, 6, 20, 6, 4)
            Glyph.End -> poly(2, 15, 2, 12, 5, 9, 9, 8, 15, 8, 19, 9, 22, 12, 22, 15, 17, 15, 16, 12, 8, 12, 7, 15, 2, 15)
            Glyph.Folder -> poly(3, 6, 3, 18, 4, 19, 20, 19, 21, 18, 21, 8, 20, 7, 12, 7, 10, 5, 4, 5, 3, 6)
            Glyph.Fork -> {
                circle(6, 5, 2.5)
                circle(18, 5, 2.5)
                circle(6, 19, 2.5)
                line(6, 8, 6, 16)
                poly(18, 8, 18, 10, 16, 12, 8, 12, 6, 14)
            }
            Glyph.Clock -> {
                drawCircle(color, 9 * unit, point(12, 12), style = Stroke(stroke))
                poly(12, 7, 12, 12, 16, 14)
            }
            Glyph.Sort -> {
                line(4, 6, 20, 6)
                line(4, 12, 16, 12)
                line(4, 18, 11, 18)
            }
            Glyph.Menu -> {
                rect(3, 5, 18, 14)
                line(9, 5, 9, 19)
            }
            Glyph.Heart -> {
                val path = Path().apply {
                    moveTo(12 * unit, 20 * unit)
                    cubicTo(9 * unit, 17 * unit, 3 * unit, 13 * unit, 3 * unit, 8.5f * unit)
                    cubicTo(3 * unit, 4 * unit, 9 * unit, 2 * unit, 12 * unit, 6.5f * unit)
                    cubicTo(15 * unit, 2 * unit, 21 * unit, 4 * unit, 21 * unit, 8.5f * unit)
                    cubicTo(21 * unit, 13 * unit, 15 * unit, 17 * unit, 12 * unit, 20 * unit)
                    close()
                }
                drawPath(path, color, style = Stroke(stroke, join = StrokeJoin.Round))
            }
            Glyph.Unread -> {
                poly(12, 5, 4, 5, 4, 16, 5, 16, 5, 20, 10, 16, 20, 16, 20, 11)
                circle(18, 5, 3, filled = true)
            }
            Glyph.Chat -> poly(4, 5, 20, 5, 20, 16, 10, 16, 5, 20, 5, 16, 4, 16, 4, 5)
            Glyph.ChatPlus -> {
                val bubble = Path().apply {
                    moveTo(12f * unit, 3f * unit)
                    cubicTo(17.5f * unit, 3f * unit, 21.5f * unit, 6.5f * unit, 21.5f * unit, 11.5f * unit)
                    cubicTo(21.5f * unit, 16.5f * unit, 17.5f * unit, 20f * unit, 12f * unit, 20f * unit)
                    cubicTo(10.6f * unit, 20f * unit, 9.5f * unit, 19.8f * unit, 8.3f * unit, 19.4f * unit)
                    lineTo(4f * unit, 20.8f * unit)
                    cubicTo(3.4f * unit, 21f * unit, 3f * unit, 20.6f * unit, 3.2f * unit, 20f * unit)
                    lineTo(4.4f * unit, 16.6f * unit)
                    cubicTo(3.2f * unit, 15.1f * unit, 2.5f * unit, 13.5f * unit, 2.5f * unit, 11.5f * unit)
                    cubicTo(2.5f * unit, 6.5f * unit, 6.5f * unit, 3f * unit, 12f * unit, 3f * unit)
                    close()
                }
                drawPath(bubble, color, style = Stroke(stroke, join = StrokeJoin.Round))
                line(8.7, 11.5, 15.3, 11.5)
                line(12, 8.2, 12, 14.8)
            }
            Glyph.File -> {
                poly(5, 3, 14, 3, 19, 8, 19, 21, 5, 21, 5, 3)
                poly(14, 3, 14, 8, 19, 8)
                line(9, 13, 15, 13)
                line(9, 17, 15, 17)
            }
            Glyph.Image -> {
                rect(3, 4, 18, 16)
                circle(9, 9, 1.3, true)
                poly(4, 17, 9, 13, 12, 16, 16, 12, 20, 16)
            }
            Glyph.Camera -> {
                poly(3, 8, 7, 8, 9, 5, 15, 5, 17, 8, 21, 8, 21, 19, 3, 19, 3, 8)
                circle(12, 13, 3.2)
            }
            Glyph.Import -> {
                line(12, 4, 12, 15)
                poly(8, 11, 12, 15, 16, 11)
                poly(5, 16, 5, 20, 19, 20, 19, 16)
            }
            Glyph.Attach -> {
                val hook = Path().apply {
                    moveTo(8 * unit, 13 * unit)
                    lineTo(14 * unit, 7 * unit)
                    cubicTo(17 * unit, 4 * unit, 21 * unit, 8 * unit, 18 * unit, 11 * unit)
                    lineTo(10 * unit, 19 * unit)
                    cubicTo(5 * unit, 24 * unit, 0 * unit, 17 * unit, 4 * unit, 13 * unit)
                    lineTo(13 * unit, 4 * unit)
                }
                drawPath(hook, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Glyph.Pin -> {
                poly(9, 3, 15, 3, 15, 10, 18, 14, 18, 16, 6, 16, 6, 14, 9, 10, 9, 3)
                line(12, 16, 12, 22)
            }
            Glyph.Archive -> {
                rect(3, 4, 18, 5)
                poly(5, 9, 5, 20, 19, 20, 19, 9)
                line(9, 13, 15, 13)
            }
            Glyph.Unarchive -> {
                poly(5, 13, 5, 20, 19, 20, 19, 13)
                poly(8, 8, 12, 4, 16, 8)
                line(12, 4, 12, 16)
            }
            Glyph.Plus -> {
                line(5, 12, 19, 12)
                line(12, 5, 12, 19)
            }
            Glyph.Minus -> line(5, 12, 19, 12)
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
            Glyph.Expand -> {
                poly(4, 9, 4, 4, 9, 4)
                poly(15, 4, 20, 4, 20, 9)
                poly(20, 15, 20, 20, 15, 20)
                poly(9, 20, 4, 20, 4, 15)
            }
            Glyph.Write -> {
                poly(4, 15, 4, 20, 9, 20, 20, 9, 15, 4, 4, 15)
                line(12, 7, 17, 12)
            }
            Glyph.More -> {
                circle(5, 12, 1.5, true)
                circle(12, 12, 1.5, true)
                circle(19, 12, 1.5, true)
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
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier.size(Layout.touchTarget).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(icon, size = iconSize, color = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

@Composable
internal fun BrandMark(size: Dp = 48.dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.maticcm.openwebuiclient.R.drawable.client_mark),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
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
