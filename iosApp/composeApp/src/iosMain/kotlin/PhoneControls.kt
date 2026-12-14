@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ConversationSummary
import kotlinx.cinterop.*
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreGraphics.*
import platform.Foundation.*
import platform.UIKit.*

/** Render the OS symbol once at display scale. The Compose parent owns focus and touch. */
@Composable
internal fun SystemGlyph(name: String, tint: Color, points: Int = 20) {
    val bitmap = remember(name, points) {
        val symbol = UIImage.systemImageNamed(name) ?: return@remember null
        val ratio = symbol.size.useContents { width / height }
        val width = points.toDouble() * minOf(1.0, ratio)
        val height = points.toDouble() / maxOf(1.0, ratio)
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(width, height), false, 0.0)
        try {
            symbol.drawInRect(CGRectMake(0.0, 0.0, width, height))
            val image = UIGraphicsGetImageFromCurrentImageContext() ?: return@remember null
            val data = UIImagePNGRepresentation(image) ?: return@remember null
            val bytes = data.bytes?.reinterpret<ByteVar>()?.readBytes(data.length.toInt()) ?: return@remember null
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        } finally {
            UIGraphicsEndImageContext()
        }
    }
    if (bitmap != null) Image(bitmap, null, Modifier.size(points.dp), colorFilter = ColorFilter.tint(tint))
}

internal fun UIViewController.showChatActions(
    row: ConversationSummary, anchorY: Double, perform: (ChatOperation, String) -> Unit,
) {
    view.endEditing(true)
    val sheet = UIAlertController.alertControllerWithTitle(row.title, null, UIAlertControllerStyleActionSheet)
    fun item(title: String, action: () -> Unit) {
        sheet.addAction(UIAlertAction.actionWithTitle(title, UIAlertActionStyleDefault) { action() })
    }
    item("Rename") {
        val editor = UIAlertController.alertControllerWithTitle("Rename Chat", null, UIAlertControllerStyleAlert)
        editor.addTextFieldWithConfigurationHandler { field ->
            field?.text = row.title
            field?.placeholder = "Chat title"
            field?.clearButtonMode = UITextFieldViewMode.UITextFieldViewModeWhileEditing
        }
        val field = editor.textFields?.firstOrNull() as? UITextField
        editor.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
        editor.addAction(UIAlertAction.actionWithTitle("Save", UIAlertActionStyleDefault) {
            val value = field?.text.orEmpty().trim()
            if (value.isNotEmpty() && value != row.title) perform(ChatOperation.Rename, value)
        })
        presentViewController(editor, true, null)
    }
    if (!row.archived) item(if (row.pinned) "Unpin" else "Pin") { perform(ChatOperation.Pin, row.title) }
    item(if (row.archived) "Restore" else "Archive") { perform(ChatOperation.Archive, row.title) }
    sheet.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
    sheet.popoverPresentationController?.let { popover ->
        popover.sourceView = view
        popover.sourceRect = view.bounds.useContents {
            CGRectMake(18.0, anchorY.coerceIn(0.0, size.height), (size.width - 36.0).coerceAtLeast(1.0), 1.0)
        }
    }
    UISelectionFeedbackGenerator().selectionChanged()
    presentViewController(sheet, true, null)
}
