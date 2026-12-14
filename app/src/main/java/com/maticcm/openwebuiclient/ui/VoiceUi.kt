package com.maticcm.openwebuiclient.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.maticcm.openwebuiclient.ClientViewModel
import com.maticcm.openwebuiclient.audio.VoiceController
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.core.Role
import java.util.Locale
import kotlinx.coroutines.launch

internal val LocalVoice = staticCompositionLocalOf<VoiceController?> { null }

@Composable
internal fun TranscriptRecovery(voice: VoiceController) {
    val transcript = voice.overflowTranscript ?: return
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var failed by remember(transcript) { mutableStateOf(false) }
    InkDialog("Transcript too long", {}, "Copy transcript", {
        scope.launch {
            try {
                clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Transcript", transcript)))
                voice.dismissTranscript()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
        }
    }, dismissible = false, showCancel = false) {
        Text("The full transcript won’t fit in this message. Your draft is unchanged. Nothing was sent.",
            style = MaterialTheme.typography.bodyMedium)
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(transcript, Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium)
        }
        if (failed) Text("Couldn’t copy. Select the text above to copy it manually.",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        InkButton("Discard transcript", voice::dismissTranscript, filled = false, destructive = true)
    }
}

@Composable
internal fun VoiceHost(state: ClientState, model: ClientViewModel, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val voice = remember(state.activeProfile?.id, state.accountName, state.sessionGeneration) {
        model.voiceService()?.let {
            VoiceController(context, it, { model.state.value }, model::dispatch, model::saveVoiceTurn)
        }
    }
    DisposableEffect(voice, owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) voice?.end()
        }
        owner.lifecycle.addObserver(observer)
        voice?.configure()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            voice?.dispose()
        }
    }
    LaunchedEffect(voice, state) { voice?.observe(state) }
    CompositionLocalProvider(LocalVoice provides voice, content = content)
}

@Composable
private fun Wave(voice: VoiceController, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val levels = voice.levels
        val step = size.width / levels.size
        levels.forEachIndexed { index, level ->
            val x = (index + .5f) * step
            val h = maxOf(1.dp.toPx(), level * size.height * .45f)
            drawLine(ink, Offset(x, center.y - h), Offset(x, center.y + h), step * .48f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun RowScope.VoiceToolbar(
    empty: Boolean, enabled: Boolean, attachments: @Composable () -> Unit,
    models: @Composable () -> Unit, temporary: Boolean = false, optionsSelected: Boolean = false, send: @Composable () -> Unit,
) {
    if (temporary) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { models() }
        send()
        return
    }
    val voice = LocalVoice.current
    val config = voice?.config
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    var pending by remember(voice) { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val complete = pending
        pending = null
        complete?.invoke(allowed)
    }
    fun begin(call: Boolean) {
        if (pending != null || voice == null) return
        pending = voice.permissionRequest(call)
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        if (call) focus.clearFocus()
        permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    if (voice != null && !voice.call && (voice.recording || voice.transcribing)) {
        BackHandler { voice.end() }
        IconAction(Glyph.Close, "Cancel recording", voice::end)
        if (voice.transcribing) {
            Text("Transcribing…", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
            InkProgress()
            Spacer(Modifier.width(16.dp))
        } else {
            if (voice.limitReached) Text("One minute recorded", Modifier.weight(1f))
            else Wave(voice, Modifier.weight(1f).height(36.dp).semantics { contentDescription = "Recording" })
            if (voice.canAttachRecording) Box {
                var open by remember(voice) { mutableStateOf(false) }
                IconAction(Glyph.More, "Recording options", { open = true }, tint = colors.onSurfaceVariant)
                InkMenu(open, { open = false }) {
                    MenuAction("Attach recording", {
                        open = false
                        voice.attachRecording()
                    }, Glyph.Attach)
                }
            }
            IconAction(Glyph.Check, "Confirm recording", voice::confirm)
        }
        return
    }
    attachments()
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { models() }
    if (!optionsSelected && config?.dictate == true) {
        IconAction(Glyph.Mic, "Dictate", { begin(false) }, enabled = enabled, tint = colors.onSurfaceVariant)
    }
    if (empty && !optionsSelected && config?.call == true && (voice.realtime || config.dictate && config.read)) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(32.dp).background(colors.onSurface, CircleShape))
            IconAction(Glyph.Wave, "Start voice call", { begin(true) }, enabled = enabled, tint = colors.surface)
        }
    } else send()
}

@Composable
internal fun ReadAction(message: ChatMessage) {
    val voice = LocalVoice.current ?: return
    if (voice.config?.read != true) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (voice.speakingId == message.id) {
        val paused by voice.paused.collectAsState()
        IconAction(if (paused) Glyph.Play else Glyph.Pause, if (paused) "Resume" else "Pause", voice::pause)
        IconAction(Glyph.Stop, "Stop reading", voice::stopPlayback)
    } else IconAction(Glyph.Speaker, "Read aloud", { voice.read(message) }, tint = muted)
}

@Composable
private fun CallGlyph(icon: Glyph, label: String, inverse: Boolean = false, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape)
            .background(if (inverse) colors.onSurface else colors.surfaceContainer)
            .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                action()
            }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            AppIcon(icon, color = if (inverse) colors.background else colors.onSurface, size = 24.dp)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun CallScreen(voice: VoiceController, state: ClientState, onAction: (ClientAction) -> Unit) {
    var transcript by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var routes by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val paused by voice.paused.collectAsState()
    val status = when {
        voice.disconnected -> "Disconnected"
        voice.connecting -> "Connecting…"
        voice.muted -> "Muted"
        voice.bufferingAudio -> "Finishing queued turns…"
        voice.resumingAudio -> "Resuming microphone…"
        voice.transcribing -> "Transcribing…"
        paused -> "Playback paused"
        voice.remoteSpeaking || voice.audio.audible -> "Speaking"
        voice.speakingId != null -> "Thinking…"
        state.isBusy -> "Thinking…"
        else -> "Listening"
    }
    BackHandler { voice.end() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Glyph.Chat, "Transcript", { transcript = true })
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (voice.realtime) Text(voice.config?.realtimeModel.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                else ModelMenu(state, onAction)
            }
            IconAction(Glyph.Settings, "Voice settings", { settings = true })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            VoiceOrb(voice)
            Spacer(Modifier.height(32.dp))
            AnimatedContent(status, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) }, label = "Call status") {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
            }
            Text(voice.error ?: voice.liveText, Modifier.widthIn(max = 340.dp).heightIn(min = 88.dp).padding(14.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (!voice.realtime && voice.speakingId != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconAction(if (paused) Glyph.Play else Glyph.Pause, if (paused) "Resume" else "Pause", voice::pause)
                        IconAction(Glyph.Stop, "Stop reading", voice::stopPlayback)
                    }
                }
            }
            if (voice.disconnected) InkButton("Reconnect", { voice.begin(true) }, enabled = !state.isBusy)
        }
        Row(Modifier.padding(vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.Top) {
            if (!voice.disconnected) {
                CallGlyph(if (voice.muted) Glyph.Muted else Glyph.Mic,
                    if (voice.muted) "Unmute" else "Mute", voice.muted, voice::toggleMute)
                Box {
                    CallGlyph(Glyph.Speaker, "Audio output") { routes = true }
                    InkMenu(routes, { routes = false }) {
                        voice.audio.routes().forEach { (id, label) ->
                            MenuAction(label, {
                                routes = false
                                runCatching { voice.audio.route(id) }.onFailure { voice.error = "Output unavailable" }
                            }, Glyph.Speaker)
                        }
                    }
                }
            }
            CallGlyph(Glyph.End, "End call", true) { voice.error = null; voice.end() }
        }
    }
    if (transcript) InkSheet({ transcript = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            SheetHeading("Transcript", { transcript = false })
            LazyColumn(Modifier.heightIn(max = 480.dp), reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (voice.realtime && voice.liveText.isNotBlank() && voice.liveText != state.conversation?.messages?.lastOrNull()?.text) {
                    item { Text(voice.liveText) }
                } else if (state.conversation?.messages.isNullOrEmpty()) item { Text("Your conversation will appear here.") }
                items(state.conversation?.messages.orEmpty().asReversed()) {
                    Column {
                        Text(if (it.role == Role.USER) "You" else it.modelId ?: "Assistant",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(it.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (settings) AudioSheet(voice, state, onAction) { settings = false }
}

@Composable
private fun VoiceOrb(voice: VoiceController) {
    val ink = MaterialTheme.colorScheme.onSurface
    val level by animateFloatAsState(voice.levels.takeLast(5).average().toFloat(), tween(180), label = "Voice level")
    val bars = (33..41).map { index ->
        animateFloatAsState(voice.levels[index], tween(150), label = "Voice waveform").value
    }
    val opacity by animateFloatAsState(if (voice.muted || voice.disconnected) .24f else 1f,
        tween(200), label = "Voice state")
    Canvas(Modifier.size(218.dp)) {
        val radius = size.minDimension * (.32f + .12f * level)
        for (i in 1..5) drawCircle(ink.copy(alpha = .036f), radius + i * (5f + level * 4f).dp.toPx())
        drawCircle(ink.copy(alpha = opacity), radius)
        val step = radius / 8
        for (i in -4..4) {
            val x = center.x + i * step
            val half = radius * (.05f + bars[i + 4] * .46f)
            drawLine(if (ink.red > .5f) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
                Offset(x, center.y - half), Offset(x, center.y + half), step * .42f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun VoiceSettings(state: ClientState, onAction: (ClientAction) -> Unit) {
    val voice = LocalVoice.current ?: return
    var open by remember { mutableStateOf(false) }
    SettingsLink("Audio", if (voice.config?.serverSpeech == true && !voice.options.deviceSpeech)
        "Server" else "Android", { AppIcon(Glyph.Wave, size = 20.dp) }) {
        if (voice.config == null) voice.configure()
        open = true
    }
    if (open) AudioSheet(voice, state, onAction) { open = false }
}

@Composable
private fun AudioSheet(voice: VoiceController, state: ClientState, onAction: (ClientAction) -> Unit, close: () -> Unit) {
    val config = voice.config
    val prefs = voice.options
    var picker by remember { mutableStateOf("") }
    var voices by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val device = config?.serverSpeech != true || prefs.deviceSpeech
    LaunchedEffect(device, config) {
        if (config?.read == true && device) voices = runCatching { voice.audio.voices() }.getOrDefault(emptyMap())
    }
    fun change(value: VoicePreferences) {
        val id = state.activeProfile?.id ?: return
        onAction(ClientAction.SetReading(state.reading.copy(voiceByProfile = state.reading.voiceByProfile + (id to value))))
    }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            if (picker.isNotEmpty()) {
                BackHandler { picker = "" }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Glyph.Back, "Back to audio", { picker = "" })
                    SheetHeading(picker, close)
                }
            } else SheetHeading("Audio", close)
            if (config == null) Text(voice.error ?: "Loading audio settings…")
            else if (picker.isNotEmpty()) {
                val choices = when (picker) {
                    "Language" -> mapOf("" to "Automatic") + Locale.getISOLanguages().associateWith {
                        Locale.forLanguageTag(it).displayLanguage
                    }.toList().sortedBy { it.second }.toMap()
                    "Voice" -> if (device) mapOf("" to "Android default") + voices else
                        mapOf(config.defaults.serverVoice to "Server default") + config.voices
                    "Speed" -> listOf(.75f, 1f, 1.25f, 1.5f, 2f).associate { it.toString() to "$it×" }
                    else -> listOf(500, 900, 1400, 2000).associate { it.toString() to "${it / 1000f} seconds" }
                }
                var query by remember(picker) { mutableStateOf("") }
                if (choices.size > 8) InkField(query, { query = it }, "Search", Modifier.fillMaxWidth(), search = true)
                LazyColumn(Modifier.heightIn(max = 430.dp)) {
                    items(choices.entries.filter { it.value.contains(query, true) }) { (key, name) ->
                        val next = when (picker) {
                            "Language" -> prefs.copy(language = key)
                            "Voice" -> if (device) prefs.copy(deviceVoice = key) else prefs.copy(serverVoice = key)
                            "Speed" -> prefs.copy(speed = key.toFloat())
                            else -> prefs.copy(silenceMs = key.toInt())
                        }
                        MenuAction(name, { change(next); picker = "" }, selected = prefs == next)
                    }
                }
            } else Column(Modifier.heightIn(max = 530.dp).verticalScroll(rememberScrollState())) {
                if (config.dictate) {
                    SectionLabel("Dictation")
                    PreferenceRow("Language", if (prefs.language.isBlank()) "Automatic" else
                        Locale.forLanguageTag(prefs.language).displayLanguage) { picker = "Language" }
                    PreferenceToggle("Send after transcription", prefs.autoSend) { change(prefs.copy(autoSend = it)) }
                }
                if (config.read) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel("Read aloud")
                    if (config.serverSpeech) PreferenceToggle("Use Android speech", device) {
                        change(prefs.copy(deviceSpeech = it))
                    }
                    val name = if (device) voices[prefs.deviceVoice] ?: "Android default"
                        else config.voices[prefs.serverVoice] ?: prefs.serverVoice.ifBlank { "Server default" }
                    PreferenceRow("Voice", name) { picker = "Voice" }
                    PreferenceRow("Speed", "${prefs.speed}×") { picker = "Speed" }
                    PreferenceToggle("Play responses automatically", prefs.autoPlay) { change(prefs.copy(autoPlay = it)) }
                }
                if (config.call) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel("Voice calls")
                    if (config.realtimeModel != null && !voice.call) PreferenceToggle("Realtime voice", prefs.realtime) {
                        change(prefs.copy(realtime = it))
                    }
                    if (!voice.realtime) PreferenceRow("Pause before sending", "${prefs.silenceMs / 1000f} s") {
                        picker = "Silence detection"
                    }
                }
                if (!config.call && !config.dictate && !config.read) Text("Audio is disabled for this account.")
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
