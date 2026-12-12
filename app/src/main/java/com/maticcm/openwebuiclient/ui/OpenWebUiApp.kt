package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.launch

@Composable
fun OpenWebUiApp(state: ClientState, onAction: (ClientAction) -> Unit) {
    OpenWebUiTheme(state.appearance, state.reading.typography.applicationFont) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                val voice = LocalVoice.current
                if (voice?.call != true) voice?.error?.let { message ->
                    NoticeStrip(message) { voice.error = null }
                }
                state.notice?.let { notice ->
                    NoticeStrip(notice) { onAction(ClientAction.DismissNotice) }
                }
                // Keep UI state inside its authenticated session, including during sign-out.
                key(state.activeProfile?.id, state.accountName) {
                    val pages = rememberSaveableStateHolder()
                    val target = AppPage(state.destination, state.destination == Destination.CHAT && voice?.call == true)
                    AnimatedContent(
                        targetState = target,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        transitionSpec = { UiMotion.pageChange(initialState, targetState) },
                        label = "Client destination",
                    ) { page ->
                        val active = page == target
                        val dispatch: (ClientAction) -> Unit = { if (active) onAction(it) }
                        pages.SaveableStateProvider(page.key) {
                            PageFrame(active, backAction(page.destination, state.accountName != null), dispatch) {
                                when (page.destination) {
                                    Destination.CHAT -> if (page.call && voice != null) {
                                        CallScreen(voice, state, dispatch)
                                    } else ChatDestination(state, dispatch)
                                    Destination.SERVERS -> ServerScreen(state, dispatch)
                                    Destination.SIGN_IN -> SignInScreen(state, dispatch)
                                    Destination.SETTINGS -> SettingsScreen(state, dispatch)
                                    Destination.TYPOGRAPHY -> TypographyScreen(state.reading, dispatch)
                                    Destination.FONT_LICENSES -> FontLicensesScreen(dispatch)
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
    Destination.SETTINGS -> ClientAction.OpenChat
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

@Composable
private fun ChatDestination(state: ClientState, onAction: (ClientAction) -> Unit) {
    val drawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun dismissInput() {
        focus.clearFocus()
        keyboard?.hide()
    }

    LaunchedEffect(drawer.isOpen) {
        // The drawer remains composed after a swipe or scrim dismissal.
        if (!drawer.isOpen) dismissInput()
    }
    val sidebar = MaterialTheme.colorScheme.run {
        if (background.luminance() < .5f) surfaceContainerLowest else surfaceVariant
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= Layout.expandedWidth) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(Layout.drawerExpandedWidth).fillMaxHeight()
                    .background(sidebar)) {
                    HistoryPanel(state, {
                        dismissInput()
                        onAction(it)
                    }, onClose = null)
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(1f)) {
                    ChatScreen(state, onAction, onHistory = null)
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawer,
                scrimColor = Color.Black.copy(alpha = .60f),
                drawerContent = {
                    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
                    Box(
                        Modifier.width(Layout.drawerCompactWidth.coerceAtMost(maxWidth * .90f))
                            .fillMaxHeight().background(sidebar),
                    ) {
                        HistoryPanel(
                            state,
                            onAction = {
                                if (it is ClientAction.OpenConversation || it is ClientAction.SelectServer || it == ClientAction.NewChat ||
                                    it == ClientAction.OpenServers || it == ClientAction.OpenSettings
                                ) {
                                    dismissInput()
                                    scope.launch {
                                        drawer.close()
                                        onAction(it)
                                    }
                                } else onAction(it)
                            },
                            onClose = {
                                dismissInput()
                                scope.launch { drawer.close() }
                            },
                            visible = drawer.isOpen,
                        )
                    }
                },
                content = {
                    ChatScreen(
                        state, onAction,
                        onHistory = {
                            dismissInput()
                            scope.launch { drawer.open() }
                        },
                    )
                },
            )
        }
    }
}
