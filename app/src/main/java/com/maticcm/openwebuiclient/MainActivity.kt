package com.maticcm.openwebuiclient

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.maticcm.openwebuiclient.ui.LocalConversationSearch
import com.maticcm.openwebuiclient.ui.LocalAccountApiKeys
import com.maticcm.openwebuiclient.ui.LocalAccountPassword
import com.maticcm.openwebuiclient.ui.LocalServerInformation
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import com.maticcm.openwebuiclient.ui.AppreciationGate

class MainActivity : ComponentActivity() {
    private val model by viewModels<ClientViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                ClientViewModel(OpenWebUiApi(), ClientStore(app), openBrowser = { url ->
                    app.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                        .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                })
            }
        }
    }

    override fun onStop() {
        model.flushDrafts()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.maticcm.openwebuiclient.ui.clearExpiredShares(applicationContext)
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) receiveSharedText(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { model.maintainBrowserSession() }
                model.watchVisibleConversation()
            }
        }
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val dark = when (state.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                // Android 7 only draws light navigation buttons.
                val navigation = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    SystemBarStyle.dark(getColor(R.color.chat_dark_background))
                } else bars
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = navigation)
            }
            if (BuildConfig.SUPPORTER_BUILD && AppreciationGate()) return@setContent
            com.maticcm.openwebuiclient.ui.VoiceHost(state, model) {
                val search = remember(state.activeProfile?.id, state.accountName, state.sessionGeneration) { model.conversationSearch() }
                val sharing = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.chatSharing() }
                val memories = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.memoryRepository() }
                val files = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.serverFiles() }
                val information = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.serverInformation() }
                val factor by model.loginFactor.collectAsStateWithLifecycle()
                val devices = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.accountSessions() }
                val mfa = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.mfaRepository() }
                val apiKeys = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.accountApiKeys() }
                val password = remember(state.sessionGeneration, state.activeProfile, state.accountName) { model.accountPassword() }
                val prompts = remember(state.sessionGeneration, state.workspacePrompts) { model.promptLibrary() }
                CompositionLocalProvider(
                    com.maticcm.openwebuiclient.ui.LocalChatSharing provides sharing,
                    com.maticcm.openwebuiclient.ui.LocalMemoryRepository provides memories,
                    com.maticcm.openwebuiclient.ui.LocalServerFiles provides files,
                    LocalServerInformation provides information,
                    com.maticcm.openwebuiclient.ui.LocalAccountSessions provides devices,
                    com.maticcm.openwebuiclient.ui.LocalAccountMfa provides mfa,
                    LocalAccountApiKeys provides apiKeys,
                    LocalAccountPassword provides password,
                    com.maticcm.openwebuiclient.ui.LocalChatExportCheck provides model::canExportChat,
                    LocalConversationSearch provides search,
                    com.maticcm.openwebuiclient.ui.LocalPromptEditor provides model.promptEditor,
                    com.maticcm.openwebuiclient.ui.LocalPromptLibrary provides prompts,
                ) {
                    com.maticcm.openwebuiclient.ui.CameraCaptureHost(state, model::dispatch) {
                        OpenWebUiApp(state, model::dispatch)
                        factor?.let { login ->
                            if (state.activeProfile == login.profile && state.destination == com.maticcm.openwebuiclient.core.Destination.SIGN_IN) {
                                com.maticcm.openwebuiclient.ui.MfaLoginDialog(login.challenge, login.repository,
                                    { model.completeFactor(login, it) }, { model.dismissFactor(login) })
                            } else androidx.compose.runtime.LaunchedEffect(login) { model.dismissFactor(login) }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveSharedText(intent)
    }

    private fun receiveSharedText(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(model::acceptSharedText)
        }
    }
}
