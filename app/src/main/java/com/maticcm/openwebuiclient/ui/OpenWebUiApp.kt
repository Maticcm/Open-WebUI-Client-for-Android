package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    OpenWebUiTheme(state.appearance) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                state.notice?.let { notice ->
                    NoticeStrip(notice) { onAction(ClientAction.DismissNotice) }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (state.destination) {
                        Destination.CHAT -> ChatDestination(state, onAction)
                        Destination.SERVERS -> ServerScreen(state, onAction)
                        Destination.SIGN_IN -> SignInScreen(state, onAction)
                        Destination.SETTINGS -> SettingsScreen(state, onAction)
                    }
                }
            }
        }
    }

    BackHandler(enabled = state.destination == Destination.SETTINGS ||
        state.destination == Destination.SIGN_IN ||
        (state.destination == Destination.SERVERS && state.accountName != null)) {
        if (state.destination == Destination.SIGN_IN) onAction(ClientAction.OpenServers)
        else onAction(ClientAction.OpenChat)
    }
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
    var modelsOpen by rememberSaveable { mutableStateOf(false) }
    val drawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 840.dp) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(296.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                    HistoryPanel(state, onAction, onClose = null)
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(1f)) {
                    ChatScreen(state, onAction, onHistory = null, onModels = { modelsOpen = true })
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawer,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(320.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        HistoryPanel(
                            state,
                            onAction = {
                                scope.launch { drawer.close() }
                                onAction(it)
                            },
                            onClose = { scope.launch { drawer.close() } },
                        )
                    }
                },
                content = {
                    ChatScreen(
                        state, onAction,
                        onHistory = { scope.launch { drawer.open() } },
                        onModels = { modelsOpen = true },
                    )
                },
            )
        }
    }
    if (modelsOpen) {
        ModelPicker(state, onClose = { modelsOpen = false }, onSelect = { id ->
            onAction(ClientAction.SelectModel(id))
            modelsOpen = false
        })
    }
}
