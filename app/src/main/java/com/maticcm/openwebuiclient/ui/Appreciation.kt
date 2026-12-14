package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.data.local.ClientStore
import java.io.IOException
import kotlinx.coroutines.launch

// Keep the acknowledgement local to the installation, independent of all server profiles.
@Composable
internal fun AppreciationGate(): Boolean {
    val context = LocalContext.current
    val preferences = remember { ClientStore(context.applicationContext) }
    // Session restoration may be waiting on a server. Read appearance locally before
    // the first animated frame so a saved dark palette never fades in from system light.
    var launchStyle by remember { mutableStateOf(ClientState()) }
    return AppreciationGate(launchStyle, {
        if (preferences.thanksAcknowledged()) true else {
            val saved = preferences.load()
            launchStyle = ClientState(appearance = saved.appearance, reading = saved.reading)
            false
        }
    }, preferences::acknowledgeThanks)
}

@Composable
internal fun AppreciationGate(state: ClientState, acknowledged: suspend () -> Boolean,
    acknowledge: suspend () -> Unit): Boolean {
    var pending by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        pending = try { !acknowledged() } catch (_: IOException) { false }
    }
    if (pending != true) return pending == null
    val scope = rememberCoroutineScope()
    var leaving by remember { mutableStateOf(false) }
    val opacity = remember { Animatable(1f) }
    OpenWebUiTheme(state.appearance, state.reading.typography.applicationFont, state.reading.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Appreciation(Modifier.graphicsLayer { alpha = opacity.value }) {
                if (!leaving) {
                    leaving = true
                    scope.launch {
                        val fade = launch { opacity.animateTo(0f, tween(145)) }
                        try {
                            acknowledge()
                        } catch (_: IOException) {
                            // An unavailable disk must never lock the user out.
                        }
                        fade.join()
                        pending = false
                    }
                }
            }
        }
    }
    return true
}

@Composable
internal fun Appreciation(modifier: Modifier = Modifier, onContinue: () -> Unit) {
    BackHandler(onBack = onContinue)
    val mark = remember { Animatable(0f) }
    val copy = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            mark.snapTo(1f)
            copy.snapTo(1f)
        } else {
            launch { mark.animateTo(1f, spring(dampingRatio = .84f, stiffness = 160f)) }
            copy.animateTo(1f, tween(480, delayMillis = 65, easing = LinearOutSlowInEasing))
        }
    }
    Column(modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 350.dp).verticalScroll(rememberScrollState())
            .padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Box(Modifier.graphicsLayer {
                alpha = mark.value.coerceIn(0f, 1f)
                scaleX = .76f + mark.value * .24f
                scaleY = scaleX
            }) { BrandMark(84.dp) }
            Spacer(Modifier.height(30.dp))
            Text("Thank you for supporting\nOpenWebUI Mobile.",
                Modifier.semantics { heading() }.graphicsLayer {
                    alpha = copy.value
                    translationY = (1f - copy.value) * 12.dp.toPx()
                }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text("Your support keeps this project independent, open source and free for everyone.",
                Modifier.widthIn(max = 308.dp).graphicsLayer {
                    alpha = copy.value * copy.value
                    translationY = (1f - alpha) * 10.dp.toPx()
                }, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        InkButton("Continue", onContinue, Modifier.widthIn(max = 420.dp).fillMaxWidth()
            .padding(bottom = 24.dp).heightIn(min = 54.dp))
    }
}
