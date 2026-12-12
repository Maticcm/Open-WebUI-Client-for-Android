package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Save the destination of a transition, never a pixel offset or half-open gesture.
private class SidebarMotion(initiallyOpen: Boolean) {
    var open by mutableStateOf(initiallyOpen)
        private set
    var fraction by mutableFloatStateOf(if (initiallyOpen) 1f else 0f)
        private set
    private var animation: Job? = null
    val visible by derivedStateOf { open || fraction > 0f }

    fun move(value: Float) {
        animation?.cancel()
        animation = null
        fraction = value.coerceIn(0f, 1f)
    }

    fun settle(scope: CoroutineScope, expanded: Boolean, velocity: Float = 0f) {
        animation?.cancel()
        open = expanded
        val target = if (expanded) 1f else 0f
        if (fraction == target) return
        animation = scope.launch {
            animate(fraction, target, velocity, UiMotion.settle()) { value, _ ->
                fraction = value.coerceIn(0f, 1f)
            }
        }
    }

    companion object {
        val saver = Saver<SidebarMotion, Boolean>(save = { it.open }, restore = { SidebarMotion(it) })
    }
}

@Composable
internal fun ChatDestination(state: ClientState, onAction: (ClientAction) -> Unit) {
    val motion = rememberSaveable(saver = SidebarMotion.saver) { SidebarMotion(false) }
    val panels = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val inputMode = LocalInputModeManager.current
    val panelFocus = remember { FocusRequester() }
    val editorFocus = remember { FocusRequester() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    fun dismissInput() {
        focus.clearFocus()
        keyboard?.hide()
    }
    fun toggle(expanded: Boolean) {
        dismissInput()
        motion.settle(scope, expanded)
    }
    val colors = MaterialTheme.colorScheme
    val sidebar = if (colors.background.luminance() < .5f) colors.surfaceContainerLowest else colors.surfaceVariant
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val persistent = maxWidth >= Layout.expandedWidth
        val phoneWidth = if (LocalDensity.current.fontScale > 1.3f) Layout.drawerCompactWidth else 328.dp
        val width = if (persistent) (maxWidth * .31f).coerceIn(Layout.drawerExpandedWidth, Layout.drawerCompactWidth)
            else minOf(phoneWidth, maxWidth - Layout.touchTarget).coerceAtLeast(1.dp)
        val widthPx = with(LocalDensity.current) { width.toPx() }
        val modal = !persistent && motion.visible
        LaunchedEffect(widthPx, persistent, direction) {
            // A resize can cancel the pointer stream between slop and release.
            motion.settle(scope, motion.open)
        }
        val gesture = if (persistent) Modifier else Modifier
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && modal) {
                    toggle(false)
                    true
                } else false
            }
            .pointerInput(motion, direction, widthPx) {
                val edge = 64.dp.toPx()
                val fling = 520.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fromStart = if (direction > 0) down.position.x else size.width - down.position.x
                    if (!motion.visible && fromStart > edge) return@awaitEachGesture
                    val velocity = VelocityTracker()
                    velocity.addPosition(down.uptimeMillis, down.position)
                    // Children get first refusal, including the editor and horizontally scrollable code.
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        if (motion.visible || over * direction > 0f) {
                            change.consume()
                            motion.move(motion.fraction + direction * over / widthPx)
                        }
                    } ?: return@awaitEachGesture
                    dismissInput()
                    velocity.addPosition(start.uptimeMillis, start.position)
                    var lastMove = start.uptimeMillis
                    val completed = horizontalDrag(start.id) { change ->
                        lastMove = change.uptimeMillis
                        velocity.addPosition(change.uptimeMillis, change.position)
                        motion.move(motion.fraction + direction * change.positionChange().x / widthPx)
                        change.consume()
                    }
                    val speed = if (android.os.SystemClock.uptimeMillis() - lastMove > 100) 0f else velocity.calculateVelocity().x * direction
                    val expand = when {
                        !completed -> motion.open
                        speed > fling -> true
                        speed < -fling -> false
                        else -> motion.fraction >= .5f
                    }
                    motion.settle(scope, expand, if (completed) speed / widthPx else 0f)
                }
            }

        // Register before HistoryPanel so archive/search back actions take priority.
        PredictiveBackHandler(enabled = modal && motion.open) { events ->
            val start = motion.fraction
            try {
                events.collect { motion.move(start * (1f - it.progress)) }
                toggle(false)
            } catch (cancelled: CancellationException) {
                motion.settle(scope, true)
                throw cancelled
            }
        }

        Box(Modifier.fillMaxSize().then(gesture)) {
            Box(
                Modifier.fillMaxSize().padding(start = if (persistent) width else 0.dp)
                    .graphicsLayer {
                        translationX = if (persistent) 0f else direction * 16.dp.toPx() * motion.fraction
                    }
                    .focusRequester(editorFocus).focusGroup()
                    .then(if (modal) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                ChatScreen(state, onAction, onHistory = if (persistent) null else ({ toggle(true) }))
            }
            if (modal) {
                Box(Modifier.fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = .58f * motion.fraction)) }
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { toggle(false) }
                    .semantics { contentDescription = "Dismiss conversations" })
            }
            if (persistent || modal) {
                panels.SaveableStateProvider("history") {
                    Box(
                        Modifier.align(Alignment.CenterStart).width(width).fillMaxHeight()
                            .graphicsLayer {
                                translationX = if (persistent) 0f else -direction * size.width * (1f - motion.fraction)
                            }
                            .background(sidebar)
                            // Blank space belongs to the panel, not the underlying dismissal scrim.
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                            .focusRequester(panelFocus)
                            .focusProperties { if (modal) onExit = { cancelFocusChange() } }.focusGroup()
                            .semantics {
                                paneTitle = "Conversations"
                                if (modal) dismiss { toggle(false); true }
                            },
                    ) {
                        HistoryPanel(state, { action ->
                            val leaving = action is ClientAction.OpenConversation || action is ClientAction.CloneConversation ||
                                action is ClientAction.SelectServer ||
                                action == ClientAction.OpenPrompts || action == ClientAction.NewChat || action == ClientAction.OpenServers ||
                                action == ClientAction.OpenSettings
                            if (leaving) {
                                if (persistent) dismissInput() else toggle(false)
                            }
                            onAction(action)
                        }, onClose = if (persistent) null else ({ toggle(false) }), visible = persistent || motion.open)
                    }
                }
            }
        }
        var restoreFocus by remember { mutableStateOf(false) }
        LaunchedEffect(modal, persistent) {
            if (!persistent && inputMode.inputMode == InputMode.Keyboard) {
                if (modal) panelFocus.requestFocus() else if (restoreFocus) editorFocus.requestFocus()
                restoreFocus = modal
            }
        }
    }
}
