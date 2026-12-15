@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSUserDefaults
import platform.UIKit.*

private const val acknowledged = "OpenWebUIMobile.supporterThanksAcknowledged"

@Composable
internal fun SupporterWelcome(ink: Color, paper: Color, content: @Composable () -> Unit) {
    // The local flag belongs to the install, independent of server profiles and logout.
    if (!SupporterBuild.enabled || remember { NSUserDefaults.standardUserDefaults.boolForKey(acknowledged) }) {
        content()
        return
    }
    var welcome by remember { mutableStateOf(true) }
    val reduceMotion = UIAccessibilityIsReduceMotionEnabled()
    Crossfade(welcome, animationSpec = tween(if (reduceMotion) 0 else 180)) { visible ->
        if (visible) Appreciation(ink, paper, reduceMotion) {
            NSUserDefaults.standardUserDefaults.setBool(true, forKey = acknowledged)
            welcome = false
        } else content()
    }
}

@Composable
private fun Appreciation(ink: Color, paper: Color, reduced: Boolean, proceed: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && !reduced) .975f else 1f, spring(dampingRatio = 1f, stiffness = 710f)
    )
    Column(Modifier.widthIn(max = 440.dp).fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            AppMark(ink, reveal(reduced, delayMs = 0, zoom = .12f))
            Spacer(Modifier.height(20.dp))
            BasicText("Thank you for supporting\nOpenWebUI Mobile.",
                reveal(reduced, 70).semantics { heading() },
                style = TextStyle(color = ink, fontWeight = FontWeight.Bold, fontSize = 25.sp,
                    letterSpacing = (-.65).sp, lineHeight = 31.sp, textAlign = TextAlign.Center))
            Spacer(Modifier.height(16.dp))
            BasicText("Your contribution helps keep this app independent, open source and free for everyone. I’m grateful you’re part of it.",
                reveal(reduced, 130).widthIn(max = 330.dp),
                style = TextStyle(color = ink.copy(alpha = if (PhoneStyle.highContrast) .9f else .74f),
                    fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center))
        }
        // Remain fully interactive and visible even during the first frame of the reveal.
        Box(Modifier.padding(bottom = 16.dp).fillMaxWidth().heightIn(min = 54.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape).background(ink.copy(alpha = if (pressed) .82f else 1f))
            .clickable(interactionSource = press, indication = null, role = Role.Button, onClick = proceed)
            .padding(14.dp), contentAlignment = Alignment.Center) {
            BasicText("Continue", style = TextStyle(color = paper, fontWeight = FontWeight.SemiBold, fontSize = 17.sp))
        }
    }
}

@Composable
private fun reveal(reduced: Boolean, delayMs: Long, zoom: Float = 0f): Modifier {
    if (reduced) return Modifier
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        delay(delayMs)
        progress.animateTo(1f, spring(dampingRatio = 1f, stiffness = 235f))
    }
    return Modifier.graphicsLayer {
        alpha = progress.value
        translationY = 10.dp.toPx() * (1f - progress.value)
        scaleX = 1f - zoom * (1f - progress.value)
        scaleY = scaleX
    }
}

// The project mark from design/icons/openwebui-client-icon-full-bleed.svg, without the icon plate.
@Composable
private fun AppMark(ink: Color, modifier: Modifier) {
    val mark = remember {
        PathParser().parsePathString(
            "M410 307H844C911 307 964 361 964 429V735C964 796 914 845 853 845H672Q658 845 647 854" +
            "L530 946Q511 961 492 949Q474 939 474 918V845H407C341 845 288 792 288 727V429C288 361 342 307 410 307Z" +
            "M397 450H856C890 450 918 478 918 512V725C918 760 890 789 855 789H648Q634 789 622 799" +
            "L530 870V810Q530 789 509 789H398C363 789 335 761 335 726V512C335 478 363 450 397 450Z"
        ).toPath().apply {
            fillType = PathFillType.EvenOdd
            for (x in listOf(402.5f, 483f, 563.5f)) {
                addOval(androidx.compose.ui.geometry.Rect(Offset(x, 382f), 26.5f))
            }
        }
    }
    Canvas(modifier.size(112.dp)) {
        scale(size.width / 1254f, pivot = Offset.Zero) { drawPath(mark, ink) }
    }
}

internal fun UIViewController.showAccountSettings(
    browser: UriHandler, accounts: () -> Unit, serverInformation: () -> Unit,
    mfa: (() -> Unit)?, keys: (() -> Unit)?, password: (() -> Unit)?, sessions: (() -> Unit)?, signOut: () -> Unit,
) {
    if (presentedViewController != null) return
    view.endEditing(true)
    val motion = !UIAccessibilityIsReduceMotionEnabled()
    val menu = UIAlertController.alertControllerWithTitle("Settings", null, UIAlertControllerStyleActionSheet)
    menu.addAction(UIAlertAction.actionWithTitle("Server accounts", UIAlertActionStyleDefault) { accounts() })
    if (mfa != null) menu.addAction(UIAlertAction.actionWithTitle("Two-step verification", UIAlertActionStyleDefault) { mfa() })
    if (sessions != null) menu.addAction(UIAlertAction.actionWithTitle("Signed-in devices", UIAlertActionStyleDefault) { sessions() })
    if (password != null) menu.addAction(UIAlertAction.actionWithTitle("Change password", UIAlertActionStyleDefault) { password() })
    if (keys != null) menu.addAction(UIAlertAction.actionWithTitle("API keys", UIAlertActionStyleDefault) { keys() })
    menu.addAction(UIAlertAction.actionWithTitle("Server information", UIAlertActionStyleDefault) { serverInformation() })
    if (SupporterBuild.allowSupportLink) menu.addAction(UIAlertAction.actionWithTitle("Support Development", UIAlertActionStyleDefault) {
        val info = UIAlertController.alertControllerWithTitle("Support Development",
            "Every feature is free. Give any amount on Ko-fi, or support monthly for €2.99 or once for €10 or more for lifetime support. Supporters get early builds and a one-time thank-you when they open the app.",
            UIAlertControllerStyleAlert)
        info.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
        info.addAction(UIAlertAction.actionWithTitle("Open Ko-fi", UIAlertActionStyleDefault) {
            try {
                browser.openUri("https://ko-fi.com/maticcukimikeln")
            } catch (_: IllegalArgumentException) {
                val error = UIAlertController.alertControllerWithTitle("Unable to open Ko-fi",
                    "Visit ko-fi.com/maticcukimikeln in your browser.", UIAlertControllerStyleAlert)
                error.addAction(UIAlertAction.actionWithTitle("OK", UIAlertActionStyleDefault, null))
                presentViewController(error, motion, null)
            }
        })
        presentViewController(info, motion, null)
    })
    menu.addAction(UIAlertAction.actionWithTitle("Sign out", UIAlertActionStyleDestructive) { signOut() })
    menu.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
    menu.popoverPresentationController?.let { popover ->
        popover.sourceView = view
        popover.sourceRect = view.bounds.useContents {
            CGRectMake(size.width - 82.0, size.height - 44.0, 1.0, 1.0)
        }
    }
    presentViewController(menu, motion, null)
}
