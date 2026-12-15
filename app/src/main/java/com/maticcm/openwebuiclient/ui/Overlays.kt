package com.maticcm.openwebuiclient.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

private val LocalMenuActive = staticCompositionLocalOf { true }

private object Overlay {
    val menu = RoundedCornerShape(15.dp)
    val item = RoundedCornerShape(10.dp)
    val dialog = RoundedCornerShape(22.dp)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val gutter = 12.dp
    val inset = 5.dp
    const val enter = 185
    const val exit = 150
    val surface: Color
        @Composable get() = MaterialTheme.colorScheme.run {
            if (background.luminance() < .5f) surfaceContainer else surface
        }
}

internal class AnchorPosition(
    private val margin: Int,
    private val gap: Int,
    private val origin: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val center = anchorBounds.center
        val alignEnd = center.x > windowSize.width / 2
        val x = (if (alignEnd) anchorBounds.right - width else anchorBounds.left)
            .coerceIn(margin, maxOf(margin, windowSize.width - width - margin))
        val below = windowSize.height - anchorBounds.bottom - margin - gap
        val above = anchorBounds.top - margin - gap
        val down = height <= below || below >= above
        val y = (if (down) anchorBounds.bottom + gap else anchorBounds.top - height - gap)
            .coerceIn(margin, maxOf(margin, windowSize.height - height - margin))
        origin(TransformOrigin(((center.x - x).toFloat() / maxOf(1, width)).coerceIn(0f, 1f),
            if (down) 0f else 1f))
        return IntOffset(x, y)
    }
}

@Composable
internal fun InkMenu(
    expanded: Boolean, onClose: () -> Unit, filtering: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reveal = remember { Animatable(0f) }
    if (!expanded && reveal.value == 0f) return
    LaunchedEffect(expanded) {
        reveal.animateTo(if (expanded) 1f else 0f, tween(if (expanded) Overlay.enter else Overlay.exit,
            easing = if (expanded) LinearOutSlowInEasing else FastOutLinearInEasing))
    }
    val density = LocalDensity.current
    val viewport = LocalWindowInfo.current.containerSize
    val safe = WindowInsets.safeDrawing
    val maxWidth = with(density) { (viewport.width.toDp() - Overlay.gutter * 2).coerceIn(48.dp, 324.dp) }
    val maxHeight = with(density) {
        (viewport.height - safe.getBottom(this) - safe.getTop(this)).coerceAtLeast(0).toDp() - Overlay.gutter * 2
    }
    // When the popup opens upward, shrinking results would move the caret on every keystroke.
    var unfilteredHeight by remember(viewport, density) { mutableIntStateOf(0) }
    val limit = maxHeight.coerceAtLeast(Layout.touchTarget)
    val minimum = if (filtering) with(density) { unfilteredHeight.toDp().coerceAtMost(limit) } else 0.dp
    var pivot by remember { mutableStateOf(TransformOrigin.Center) }
    val position = remember(density) {
        with(density) { AnchorPosition(Overlay.gutter.roundToPx(), 2.dp.roundToPx()) { pivot = it } }
    }
    Popup(position, onDismissRequest = onClose,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        val focus = LocalFocusManager.current
        val colors = MaterialTheme.colorScheme
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, LocalMenuActive provides expanded) {
            Column(
                Modifier.widthIn(min = minOf(184.dp, maxWidth), max = maxWidth).width(IntrinsicSize.Max)
                    .heightIn(min = minimum, max = limit)
                    .onSizeChanged { if (!filtering) unfilteredHeight = it.height }
                    .graphicsLayer {
                        val t = reveal.value
                        transformOrigin = pivot
                        alpha = t
                        scaleX = .955f + .045f * t
                        scaleY = scaleX
                        translationY = (if (pivot.pivotFractionY > .5f) 5.dp else (-5).dp).toPx() * (1f - t)
                    }
                    .shadow(4.dp, Overlay.menu).background(Overlay.surface, Overlay.menu)
                    .border(1.dp, colors.onSurface.copy(alpha = .085f), Overlay.menu)
                    .onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown) false
                        else when (it.key) {
                            Key.DirectionDown -> focus.moveFocus(FocusDirection.Next)
                            Key.DirectionUp -> focus.moveFocus(FocusDirection.Previous)
                            Key.Escape -> { onClose(); true }
                            else -> false
                        }
                    }
                    .verticalScroll(rememberScrollState()).padding(Overlay.inset),
                content = content,
            )
        }
    }
}

@Composable
internal fun MenuAction(
    label: String,
    onClick: () -> Unit,
    leading: Glyph? = null,
    subtitle: String? = null,
    selected: Boolean? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val intensity by animateFloatAsState(when {
        !enabled -> 0f
        pressed -> .15f
        focused || hovered -> .11f
        selected == true -> .075f
        else -> 0f
    }, tween(UiMotion.pressMs), label = "Row highlight")
    val ink = when {
        !enabled -> colors.onSurface.copy(alpha = .4f)
        destructive -> colors.error
        else -> colors.onSurface
    }
    val interactive = enabled && LocalMenuActive.current
    val action = if (selected == null) Modifier.clickable(interactions, null, interactive, role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected, interactions, null, interactive, role = Role.RadioButton, onClick = onClick)
    Row(Modifier.fillMaxWidth().clip(Overlay.item).background(ink.copy(alpha = intensity))
        .hoverable(interactions).then(action).heightIn(min = Layout.touchTarget)
        .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) AppIcon(leading, size = 18.dp, color = ink)
        Column(Modifier.weight(1f)) {
            Text(label, color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected != null) Box(Modifier.size(18.dp)) {
            if (selected) AppIcon(Glyph.Check, size = 18.dp, color = ink)
        }
    }
}

private val LocalSheetClose = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun SheetHeading(title: String, onClose: () -> Unit) = SheetHeading(title, Int.MAX_VALUE, onClose)

@Composable
internal fun SheetHeading(title: String, maxLines: Int, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        IconAction(Glyph.Close, "Close ${title.lowercase()}", LocalSheetClose.current ?: onClose,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun InkDialog(
    title: String, onClose: () -> Unit, confirmLabel: String, onConfirm: () -> Unit,
    enabled: Boolean = true, destructive: Boolean = false, dismissible: Boolean = true,
    showCancel: Boolean = true, secure: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    OverlayWindow(onClose, sheet = false, dismissible = dismissible, secure = secure) { dismiss ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            content()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (showCancel) InkButton("Cancel", dismiss, enabled = dismissible, filled = false)
                InkButton(confirmLabel, onConfirm, Modifier.weight(1f), enabled = enabled, destructive = destructive)
            }
        }
    }
}

@Composable
internal fun InkSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    OverlayWindow(onClose, sheet = true) { dismiss ->
        CompositionLocalProvider(LocalSheetClose provides dismiss) { content() }
    }
}

@Composable
private fun OverlayWindow(
    onClose: () -> Unit, sheet: Boolean, dismissible: Boolean = true, secure: Boolean = false,
    content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    val reveal = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)
    var height by remember { mutableIntStateOf(1) }
    var drag by remember { mutableFloatStateOf(0f) }
    val dismiss: () -> Unit = {
        if (!closing && dismissible) {
            closing = true
            scope.launch {
                reveal.animateTo(0f, tween(Overlay.exit, easing = FastOutLinearInEasing))
                close()
            }
        }
    }
    val threshold = with(LocalDensity.current) { 950.dp.toPx() }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false, securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        val colors = MaterialTheme.colorScheme
        val dialogView = LocalView.current
        val lightStatusBar = colors.background.luminance() > .5f
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, dialogView).isAppearanceLightStatusBars = lightStatusBar
            }
        }
        LaunchedEffect(Unit) { reveal.animateTo(1f, tween(if (sheet) 245 else Overlay.enter, easing = LinearOutSlowInEasing)) }
        val shape = if (sheet) Overlay.sheet else Overlay.dialog
        Box(Modifier.fillMaxSize(), contentAlignment = if (sheet) Alignment.BottomCenter else Alignment.Center) {
            Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null,
                onClick = dismiss).clearAndSetSemantics { })
            Box(Modifier.fillMaxSize()
                .windowInsetsPadding(if (sheet) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                    else WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = if (sheet) 0.dp else 22.dp),
                contentAlignment = if (sheet) Alignment.BottomCenter else Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                    Column(Modifier.widthIn(max = if (sheet) 560.dp else 404.dp).fillMaxWidth()
                        .onSizeChanged { height = it.height }
                        .graphicsLayer {
                            val t = reveal.value
                            alpha = t
                            translationY = if (sheet) (1f - t) * size.height + drag * t else (1f - t) * 10.dp.toPx()
                            scaleX = if (sheet) 1f else .965f + .035f * t
                            scaleY = scaleX
                        }.clip(shape).background(Overlay.surface)
                        .border(1.dp, colors.onSurface.copy(alpha = .07f), shape)
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                        .semantics { this.dismiss { dismiss(); true } }
                        .then(if (sheet) Modifier.navigationBarsPadding().padding(bottom = 10.dp) else Modifier)) {
                        if (sheet) {
                            val dragState = rememberDraggableState { drag = (drag + it).coerceIn(0f, height.toFloat()) }
                            Box(Modifier.fillMaxWidth().height(32.dp)
                                .draggable(dragState, Orientation.Vertical, enabled = !closing,
                                    onDragStopped = { velocity ->
                                        if (velocity > threshold || drag > height * .23f) dismiss()
                                        else animate(drag, 0f, animationSpec = UiMotion.settle()) { value, _ -> drag = value }
                                    }), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(34.dp, 4.dp).background(colors.onSurface.copy(alpha = .22f), CircleShape))
                            }
                        }
                        content(dismiss)
                    }
                }
            }
        }
    }
}
