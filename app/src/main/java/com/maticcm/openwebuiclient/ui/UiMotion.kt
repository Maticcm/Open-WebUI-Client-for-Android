package com.maticcm.openwebuiclient.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Only navigation changes the transition key. Streaming tokens and draft edits stay in place.
internal data class AppPage(val destination: Destination, val call: Boolean) {
    val key = if (call) "call" else destination.name
    val depth = when (destination) {
        Destination.CHAT -> 0
        Destination.SETTINGS, Destination.PROMPTS, Destination.SERVERS -> 1
        Destination.TYPOGRAPHY, Destination.THEMES, Destination.SIGN_IN -> 2
        Destination.FONT_LICENSES -> 3
    }
}

internal object UiMotion {
    const val pressMs = 95
    const val controlMs = 170
    private const val pageMs = 280

    fun <T> actionShape() = spring<T>(dampingRatio = .87f, stiffness = 620f)
    fun <T> composerSize() = spring<T>(dampingRatio = .90f, stiffness = 385f)
    fun <T> settle() = spring<T>(dampingRatio = .95f, stiffness = 740f)

    fun pageChange(from: AppPage, to: AppPage): ContentTransform {
        // The call visualization occupies the same area as the greeting and editor.
        // Fade through the shared canvas so their text never shows through the orb.
        val appear = fadeIn(tween<Float>(controlMs, 85, LinearOutSlowInEasing))
        val disappear = fadeOut(tween<Float>(110))
        if (from.call || to.call) {
            val enter = scaleIn(tween(pageMs), initialScale = if (to.call) .965f else 1.015f)
            val exit = scaleOut(tween(controlMs), targetScale = if (to.call) 1.015f else .965f)
            return (enter + appear) togetherWith (exit + disappear)
        }
        val direction = if (to.depth < from.depth) -1 else 1
        val enter = slideInHorizontally(tween(pageMs, easing = FastOutSlowInEasing)) { direction * it / 14 }
        val exit = slideOutHorizontally(tween(controlMs)) { -direction * it / 22 }
        return (enter + appear) togetherWith (exit + disappear)
    }
}

@Composable
internal fun PageFrame(
    active: Boolean,
    back: ClientAction?,
    dispatch: (ClientAction) -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var edge by remember { mutableFloatStateOf(1f) }
    // Keep the outgoing layer at its last finger position while the destination changes.
    // A canceled gesture or a quick return springs the original page back into place.
    LaunchedEffect(active) {
        if (active && progress.value != 0f) progress.animateTo(0f, UiMotion.settle())
    }
    PredictiveBackHandler(enabled = active && back != null) { events ->
        try {
            events.collect { event ->
                edge = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                progress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            back?.let(dispatch)
        } catch (_: CancellationException) {
            scope.launch { progress.animateTo(0f, UiMotion.settle()) }
        }
    }
    val gesture = if (back == null) Modifier else Modifier.graphicsLayer {
        val fraction = progress.value
        translationX = edge * fraction * 26.dp.toPx()
        scaleX = 1f - .04f * fraction
        scaleY = scaleX
        alpha = 1f - .15f * fraction
    }
    Box(
        Modifier.fillMaxSize().then(gesture)
            .then(if (active) Modifier else Modifier.clearAndSetSemantics { }),
    ) { content() }
}
