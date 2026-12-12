package com.maticcm.openwebuiclient.shared.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Role

/** The caller owns the persisted selection. The controls remain stable while a change is pending. */
@Composable
fun BranchSelector(
    message: ChatMessage,
    onSelect: ((String, String) -> Unit)?,
    labelStyle: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val choices = message.alternatives
    if (choices.size < 2) return
    val index = choices.indexOf(message.id)
    if (index < 0) return
    val kind = if (message.role == Role.ASSISTANT) "response" else "prompt"
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BranchArrow("Previous $kind", false, color, index > 0 && onSelect != null) {
            choices.getOrNull(index - 1)?.let { onSelect?.invoke(message.id, it) }
        }
        BasicText(
            "${index + 1} / ${choices.size}",
            modifier = Modifier.clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$kind ${index + 1} of ${choices.size}"
            },
            style = labelStyle.copy(color = color),
        )
        BranchArrow("Next $kind", true, color, index < choices.lastIndex && onSelect != null) {
            choices.getOrNull(index + 1)?.let { onSelect?.invoke(message.id, it) }
        }
    }
}

@Composable
private fun BranchArrow(
    label: String,
    forward: Boolean,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(17.dp)) {
            val ink = if (enabled) color else color.copy(alpha = .38f)
            val sign = if (forward == (layoutDirection == LayoutDirection.Ltr)) 1f else -1f
            val half = size.minDimension / 8f
            val tip = center + Offset(sign * half, 0f)
            for (axis in -1..1 step 2) {
                val tail = center + Offset(-sign * half, axis * half * 2f)
                drawLine(ink, tail, tip, half * .6f, cap = StrokeCap.Round)
            }
        }
    }
}
