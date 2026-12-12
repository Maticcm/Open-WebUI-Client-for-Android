package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ApplicationFont
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.CodeFont
import com.maticcm.openwebuiclient.core.LineSpacing
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingSize
import com.maticcm.openwebuiclient.core.ReadingTypeface
import com.maticcm.openwebuiclient.core.TypographyPreferences
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class FontPicker(val title: String) {
    APPLICATION("Application font"),
    CONVERSATION("Conversation font"),
    CODE("Code font"),
}

@Composable
internal fun TypographyScreen(reading: ReadingPreferences, onAction: (ClientAction) -> Unit) {
    var picker by rememberSaveable { mutableStateOf<FontPicker?>(null) }
    val fonts = reading.typography
    fun update(next: ReadingPreferences) = onAction(ClientAction.SetReading(next))
    WorkspacePage("Typography", { onAction(ClientAction.OpenSettings) }) {
        SectionLabel("Typefaces")
        Column {
            PreferenceRow("Application font", fonts.applicationFont.label) { picker = FontPicker.APPLICATION }
            PreferenceRow("Conversation font", fonts.conversationFont?.label ?: when (reading.typeface) {
                ReadingTypeface.SERIF -> "System serif"
                else -> "Use application font"
            }) { picker = FontPicker.CONVERSATION }
            PreferenceRow("Code font", fonts.codeFont.label) { picker = FontPicker.CODE }
        }
        Hairline()
        SectionLabel("Conversation text size")
        TypeChoices(ReadingSize.entries, reading.size, { it.title() }) { update(reading.copy(size = it)) }
        SectionLabel("Line spacing")
        TypeChoices(LineSpacing.entries, fonts.lineSpacing, { it.label }) {
            update(reading.copy(typography = fonts.copy(lineSpacing = it)))
        }
        Hairline()
        ConversationPreview(reading)
        Hairline()
        PreferenceRow("Font licenses", "Open-source font notices") { onAction(ClientAction.OpenFontLicenses) }
        SettingsAction("Reset to defaults", Glyph.Refresh,
            enabled = reading.size != ReadingSize.STANDARD || reading.typeface != ReadingTypeface.SYSTEM ||
                fonts != TypographyPreferences()) {
            update(reading.copy(size = ReadingSize.STANDARD, typeface = ReadingTypeface.SYSTEM, typography = TypographyPreferences()))
        }
    }

    val activePicker = picker
    if (activePicker != null) {
        val options = when (activePicker) {
            FontPicker.APPLICATION -> ApplicationFont.entries.map { font ->
                FontOption(font.label, font.family, font == fonts.applicationFont) {
                    update(reading.copy(typography = fonts.copy(applicationFont = font)))
                }
            }
            FontPicker.CONVERSATION -> buildList {
                add(FontOption("Use application font", fonts.applicationFont.family,
                    fonts.conversationFont == null && reading.typeface == ReadingTypeface.SYSTEM) {
                    update(reading.copy(typeface = ReadingTypeface.SYSTEM, typography = fonts.copy(conversationFont = null)))
                })
                addAll(ApplicationFont.entries.map { font ->
                    FontOption(font.label, font.family, font == fonts.conversationFont) {
                        update(reading.copy(typeface = ReadingTypeface.SYSTEM, typography = fonts.copy(conversationFont = font)))
                    }
                })
                add(FontOption("System serif", FontFamily.Serif,
                    fonts.conversationFont == null && reading.typeface == ReadingTypeface.SERIF) {
                    update(reading.copy(typeface = ReadingTypeface.SERIF, typography = fonts.copy(conversationFont = null)))
                })
            }
            FontPicker.CODE -> CodeFont.entries.map { font ->
                FontOption(font.label, font.family, font == fonts.codeFont) {
                    update(reading.copy(typography = fonts.copy(codeFont = font)))
                }
            }
        }
        FontOptions(activePicker, options) { picker = null }
    }
}

private data class FontOption(val name: String, val family: FontFamily, val selected: Boolean, val apply: () -> Unit)

@Composable
private fun FontOptions(picker: FontPicker, options: List<FontOption>, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isCode = picker == FontPicker.CODE
    InkSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            SheetHeading(picker.title, onClose)
            var query by remember(picker) { mutableStateOf("") }
            if (options.size > 8) InkField(query, { query = it }, "Search fonts", Modifier.fillMaxWidth(), search = true)
            val filtered = options.filter { it.name.contains(query.trim(), ignoreCase = true) }
            if (filtered.isEmpty()) Text("No matching fonts.", Modifier.padding(vertical = 12.dp))
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).padding(top = 12.dp)
                    .selectableGroup().testTag("font-options"),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(filtered, key = { it.name }) { option ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .selectable(option.selected, role = Role.RadioButton) {
                                option.apply()
                                onClose()
                            }.heightIn(min = Layout.touchTarget).padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(option.name, style = MaterialTheme.typography.titleMedium.copy(fontFamily = option.family))
                            Text(
                                if (isCode) "val note = \"Hello → café\"" else "A quiet morning at the café.",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = option.family),
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) {
                            if (option.selected) AppIcon(Glyph.Check, size = 18.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> TypeChoices(options: List<T>, selected: T, title: (T) -> String, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        // Keep both groups on the same grid, including when Android scales the labels.
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val style = MaterialTheme.typography.labelLarge
        val cell = remember(measurer, style, density) {
            val labels = ReadingSize.entries.map { it.title() } + LineSpacing.entries.map { it.label }
            val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
            with(density) { widest.toDp() } + 13.dp
        }
        val columns = when {
            maxWidth >= cell * 4 + 12.dp -> 4
            maxWidth >= cell * 2 + 4.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    group.forEach { option ->
                        val active = option == selected
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            Modifier.weight(1f).clip(shape)
                                .selectable(active, role = Role.RadioButton) { onSelect(option) }
                                .heightIn(min = Layout.touchTarget).padding(vertical = 4.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                title(option),
                                Modifier.fillMaxWidth()
                                    .background(if (active) colors.primary else colors.surfaceContainerLow, shape)
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                color = if (active) colors.onPrimary else colors.onSurface,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationPreview(reading: ReadingPreferences) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionLabel("Live conversation preview")
        UserReply("How do I keep café and 東京 intact when I write a file?", reading)
        Text("Assistant", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Markdown(PreviewAnswer, Modifier.fillMaxWidth(), reading)
    }
}

private val PreviewAnswer = """
    ## Save the text as UTF‑8

    Use **UTF‑8** to preserve accents and characters from other writing systems. Kotlin’s `writeText` uses it by default.

    ~~~kotlin
    val text = "café · 東京 · Γειά"
    File("notes.txt").writeText(text)
    ~~~
""".trimIndent()

private data class FontNotice(val title: String, val asset: String)

private val FontNotices = buildList {
    ApplicationFont.entries.filter { it != ApplicationFont.SYSTEM }.forEach {
        add(FontNotice(it.label, it.name.lowercase().replace("_", "")))
    }
    CodeFont.entries.filter { it != CodeFont.SYSTEM }.forEach {
        add(FontNotice(it.label, it.name.lowercase().replace("_", "")))
    }
}

@Composable
internal fun FontLicensesScreen(onAction: (ClientAction) -> Unit) {
    var asset by rememberSaveable { mutableStateOf<String?>(null) }
    val notice = FontNotices.find { it.asset == asset }
    val context = LocalContext.current
    BackHandler(enabled = notice != null) { asset = null }
    WorkspacePage(notice?.title ?: "Font licenses", {
        if (notice == null) onAction(ClientAction.OpenTypography) else asset = null
    }) {
        if (notice == null) {
            FontNotices.forEach { entry ->
                PreferenceRow(entry.title, "SIL Open Font License") { asset = entry.asset }
            }
        } else {
            val text by produceState<String?>(null, notice.asset) {
                value = withContext(Dispatchers.IO) {
                    try {
                        context.assets.open("font-licenses/${notice.asset}.txt").bufferedReader().use { it.readText() }
                    } catch (_: IOException) {
                        ""
                    }
                }
            }
            val content = when {
                text == null -> "Loading font license…"
                text.isNullOrBlank() -> "This font license could not be opened."
                else -> text.orEmpty()
            }
            SelectionContainer { Text(content, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
