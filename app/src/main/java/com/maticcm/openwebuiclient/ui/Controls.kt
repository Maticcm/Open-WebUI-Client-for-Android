package com.maticcm.openwebuiclient.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.PI
import kotlin.math.cos

@Composable
internal fun InkButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: Glyph? = null,
    enabled: Boolean = true,
    filled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val background = when {
        !filled -> Color.Transparent
        !enabled -> colors.surfaceContainerHigh
        destructive -> colors.error
        else -> colors.primary
    }
    val foreground = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = .64f)
        destructive -> if (filled) colors.onError else colors.error
        filled -> colors.onPrimary
        else -> colors.onSurface
    }
    Row(
        modifier.clip(shape).background(background).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = Layout.touchTarget).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) AppIcon(leading, color = foreground, size = 17.dp)
        Text(label, color = foreground, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun InkField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    search: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    val style = MaterialTheme.typography.bodyMedium
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!search) Text(label, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(if (search) colors.surfaceContainerHigh else colors.surfaceContainer)
                .then(if (focused) Modifier.border(1.dp, colors.outline, shape) else Modifier)
                .padding(start = 12.dp, end = if (search && value.isNotEmpty()) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (search) AppIcon(Glyph.Search, color = colors.onSurfaceVariant, size = 18.dp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                singleLine = true,
                interactionSource = interaction,
                keyboardOptions = keyboardOptions,
                visualTransformation = visualTransformation,
                textStyle = style.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.onSurface),
                decorationBox = { input ->
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget).padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty() && (search || placeholder.isNotEmpty())) {
                            Text(if (search) label else placeholder, Modifier.clearAndSetSemantics { },
                                style = style, color = colors.onSurfaceVariant)
                        }
                        input()
                    }
                },
            )
            if (search && value.isNotEmpty()) IconAction(Glyph.Close, "Clear search", { onChange("") }, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun InkSwitch(checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(width = 36.dp, height = 20.dp)
            .background(if (checked) colors.primary else colors.outline, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = if (checked) 18.dp else 2.dp).size(16.dp)
            .background(if (checked) colors.onPrimary else colors.surface, CircleShape))
    }
}

@Composable
internal fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
internal fun SectionLabel(label: String) {
    Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun InkProgress(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val phase = rememberInfiniteTransition(label = "Waiting").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1050, easing = LinearEasing)),
        label = "Waiting phase",
    )
    Canvas(modifier.size(width = 28.dp, height = 16.dp).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) {
        repeat(3) { index ->
            val brightness = .32f + .68f * ((cos((phase.value - index * .2) * 2 * PI) + 1) / 2).toFloat()
            drawCircle(ink.copy(alpha = brightness), radius = 2.dp.toPx(),
                center = Offset(size.width * (index + 1) / 4f, size.height / 2))
        }
    }
}

@Composable
internal fun SheetHeading(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        IconAction(Glyph.Close, "Close ${title.lowercase()}", onClose, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun InkDialog(
    title: String,
    onClose: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onClose) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surface)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                content()
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InkButton(confirmLabel, onConfirm, Modifier.fillMaxWidth(), enabled = enabled, destructive = destructive)
                    InkButton("Cancel", onClose, Modifier.fillMaxWidth(), filled = false)
                }
            }
        }
    }
}

@Composable
internal fun InkMenu(expanded: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onClose,
        shape = RoundedCornerShape(10.dp),
        containerColor = colors.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkSheet(
    onClose: () -> Unit,
    expandImmediately: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = expandImmediately),
        containerColor = colors.surface,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        scrimColor = Color.Black.copy(alpha = .34f),
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 28.dp, height = 4.dp).background(colors.outline, CircleShape))
            }
        },
        content = content,
    )
}
