package com.maticcm.openwebuiclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination

@Composable
fun OpenWebUiApp(state: ClientState, onAction: (ClientAction) -> Unit) {
    OpenWebUiTheme(state.appearance, state.reading.typography.applicationFont, state.reading.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                if (state.restoringSession) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BrandMark(40.dp) }
                    return@Column
                }
                val voice = LocalVoice.current
                if (voice?.call != true) voice?.error?.let { message ->
                    NoticeStrip(message) { voice.error = null }
                }
                if (state.destination != Destination.SERVERS && state.destination != Destination.SIGN_IN) state.notice?.let { notice ->
                    NoticeStrip(notice) { onAction(ClientAction.DismissNotice) }
                }
                // Keep UI state inside its authenticated session, including during sign-out.
                key(state.activeProfile?.id, state.accountName, state.sessionGeneration) {
                    if (state.destination == Destination.CHAT && voice != null) TranscriptRecovery(voice)
                    if (state.destination == Destination.CHAT) state.unsavedVoice?.let {
                        VoiceRecovery(it, state.isBusy, onAction)
                    }
                    val arrival = remember { Animatable(if (state.activeProfile != null) 0f else 1f) }
                    LaunchedEffect(arrival) {
                        if (arrival.value < 1f) arrival.animateTo(1f, tween(240))
                    }
                    val pages = rememberSaveableStateHolder()
                    val target = AppPage(state.destination, state.destination == Destination.CHAT && voice?.call == true)
                    AnimatedContent(
                        targetState = target,
                        modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                            alpha = arrival.value
                            translationY = (1f - arrival.value) * 10.dp.toPx()
                        },
                        transitionSpec = { UiMotion.pageChange(initialState, targetState) },
                        label = "Client destination",
                    ) { page ->
                        val active = page == target
                        val dispatch: (ClientAction) -> Unit = { if (active) onAction(it) }
                        pages.SaveableStateProvider(page.key) {
                            val setupBusy = state.isBusy && page.destination in listOf(Destination.SERVERS, Destination.SIGN_IN)
                            androidx.activity.compose.BackHandler(active && setupBusy) {}
                            PageFrame(active, if (setupBusy) null else backAction(page.destination, state.accountName != null), dispatch) {
                                when (page.destination) {
                                    Destination.CHAT -> if (page.call && voice != null) {
                                        CallScreen(voice, state, dispatch)
                                    } else ChatDestination(state, dispatch)
                                    Destination.PROMPTS -> PromptScreen { dispatch(ClientAction.OpenChat) }
                                    Destination.SERVERS -> ServerScreen(state, dispatch)
                                    Destination.SIGN_IN -> SignInScreen(state, dispatch)
                                    Destination.SETTINGS -> SettingsScreen(state, dispatch)
                                    Destination.TYPOGRAPHY -> TypographyScreen(state.reading, dispatch)
                                    Destination.FONT_LICENSES -> FontLicensesScreen(dispatch)
                                    Destination.THEMES -> ThemeScreen(state, dispatch)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun backAction(destination: Destination, signedIn: Boolean): ClientAction? = when (destination) {
    Destination.FONT_LICENSES -> ClientAction.OpenTypography
    Destination.TYPOGRAPHY -> ClientAction.OpenSettings
    Destination.THEMES -> ClientAction.OpenSettings
    Destination.PROMPTS, Destination.SETTINGS -> ClientAction.OpenChat
    Destination.SIGN_IN -> ClientAction.OpenServers
    Destination.SERVERS -> ClientAction.OpenChat.takeIf { signedIn }
    Destination.CHAT -> null
}

@Composable
private fun NoticeStrip(notice: String, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = notice,
                modifier = Modifier.weight(1f).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            IconAction(Glyph.Close, "Dismiss notice", onClose)
        }
    }
}
