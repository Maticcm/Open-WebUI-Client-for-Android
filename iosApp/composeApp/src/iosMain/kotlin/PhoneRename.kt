import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ConversationSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun RenameChatEditor(
    row: ConversationSummary,
    busy: Boolean,
    notice: String?,
    suggest: suspend () -> String,
    close: () -> Unit,
    save: suspend (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val original = row.title.trim()
    var title by remember(row.id) { mutableStateOf(row.title) }
    var generating by remember(row.id) { mutableStateOf(false) }
    var saving by remember(row.id) { mutableStateOf(false) }
    var error by remember(row.id) { mutableStateOf<String?>(null) }
    var attemptedSave by remember(row.id) { mutableStateOf(false) }
    val candidate = title.trim()
    val editable = !busy && !generating && !saving
    val ink = Ink.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Rename chat", 25, strong = true, modifier = Modifier.weight(1f))
            Action("Cancel", enabled = !busy && !saving) { close() }
        }
        Spacer(Modifier.height(16.dp))
        BasicTextField(
            value = title,
            onValueChange = { title = it; error = null; attemptedSave = false },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(ink.copy(alpha = .07f)).semantics { contentDescription = "Chat title" }
                .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 13.dp),
            enabled = editable,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = TextStyle(color = ink, fontSize = 17.sp),
            cursorBrush = SolidColor(ink),
        )
        val feedback = when {
            candidate.length > 100 -> "Use 100 characters or fewer."
            error != null -> error
            attemptedSave -> notice
            else -> null
        }
        feedback?.let {
            Label(it, 14, secondary = true,
                modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(if (generating) "Generating…" else "Generate title", Modifier.weight(1f), enabled = editable) {
                generating = true
                error = null
                attemptedSave = false
                focus.clearFocus()
                scope.launch {
                    try {
                        title = suggest()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        error = (e as? ApiException)?.message ?: "Couldn’t generate a title. Try again."
                    } finally {
                        generating = false
                    }
                }
            }
            Action("Save", Modifier.weight(1f), enabled = editable && candidate.length in 1..100 &&
                candidate != original, filled = true) {
                saving = true
                attemptedSave = true
                error = null
                focus.clearFocus()
                scope.launch {
                    try {
                        save(candidate)
                    } finally {
                        saving = false
                    }
                }
            }
        }
    }
}
