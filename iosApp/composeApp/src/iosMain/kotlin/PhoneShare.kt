@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.CValue
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.UIKit.*

@Composable
internal fun ShareResponse(text: String) {
    MessageAction(Symbol.ShareResponse) { anchor ->
        val share = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
        presentMessageAction(share, anchor)
    }
}

@Composable
internal fun ForkMessage(onFork: () -> Unit) {
    MessageAction(Symbol.MessageActions) { anchor ->
        val menu = UIAlertController.alertControllerWithTitle(
            "Fork chat", "Start a new chat through this message.", UIAlertControllerStyleActionSheet,
        )
        menu.addAction(UIAlertAction.actionWithTitle("Fork from here", UIAlertActionStyleDefault) { onFork() })
        menu.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
        presentMessageAction(menu, anchor)
    }
}

@Composable
private fun MessageAction(symbol: Symbol, present: UIViewController.(CValue<CGRect>) -> Unit) {
    val host = LocalUIViewController.current
    val density = LocalDensity.current.density
    var bounds by remember { mutableStateOf<Rect?>(null) }

    Box(Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }) {
        Control(symbol) {
            val anchor = bounds ?: return@Control
            if (host.presentedViewController != null || host.view.window == null) return@Control
            host.view.endEditing(true)
            host.present(CGRectMake(
                (anchor.left / density).toDouble(), (anchor.top / density).toDouble(),
                (anchor.width / density).toDouble(), (anchor.height / density).toDouble(),
            ))
        }
    }
}

private fun UIViewController.presentMessageAction(controller: UIViewController, anchor: CValue<CGRect>) {
    controller.popoverPresentationController?.let {
        it.sourceView = view
        it.sourceRect = anchor
    }
    presentViewController(controller, !UIAccessibilityIsReduceMotionEnabled(), null)
}
