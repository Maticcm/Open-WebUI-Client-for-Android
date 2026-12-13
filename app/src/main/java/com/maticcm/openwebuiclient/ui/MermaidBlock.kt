package com.maticcm.openwebuiclient.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.WebViewAssetLoader
import com.maticcm.openwebuiclient.core.ReadingPreferences
import java.io.ByteArrayInputStream
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun WebView.registerMermaidBridge(bridge: MermaidJsBridge) {
    addJavascriptInterface(bridge, "MermaidBridge")
}

internal class MermaidJsBridge(
    val nonce: String,
    private val onReadyCallback: () -> Unit,
    private val onRenderedCallback: (renderId: String, width: Float, height: Float) -> Unit,
    private val onErrorCallback: (renderId: String, message: String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    // Accessed only on the main thread, including inside the posted callbacks.
    private var currentRenderId: String? = null

    fun beginRender(renderId: String) {
        currentRenderId = renderId
    }

    fun invalidateRender() {
        currentRenderId = null
    }

    @JavascriptInterface
    fun onReady(token: String) {
        if (token != nonce) return
        mainHandler.post { onReadyCallback() }
    }

    @JavascriptInterface
    fun onRendered(token: String, renderId: String, width: Double, height: Double) {
        if (token != nonce) return
        val w = width.toFloat().takeIf { it.isFinite() && it > 0f } ?: 320f
        val h = height.toFloat().takeIf { it.isFinite() && it > 0f } ?: 220f
        mainHandler.post {
            if (renderId == currentRenderId) onRenderedCallback(renderId, w, h)
        }
    }

    @JavascriptInterface
    fun onError(token: String, renderId: String, message: String) {
        if (token != nonce) return
        mainHandler.post {
            if (renderId == currentRenderId) onErrorCallback(renderId, message)
        }
    }
}

private sealed interface MermaidRenderState {
    data object Loading : MermaidRenderState
    data class Ready(val width: Float, val height: Float) : MermaidRenderState
    data class Error(val message: String) : MermaidRenderState
}

@Composable
internal fun MermaidBlock(
    source: String,
    closed: Boolean,
    streaming: Boolean,
    reading: ReadingPreferences,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var showSource by remember { mutableStateOf(false) }
    var fullscreenOpen by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var renderState by remember { mutableStateOf<MermaidRenderState>(MermaidRenderState.Loading) }
    var lastGoodSize by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    LaunchedEffect(source) {
        if (!streaming) {
            lastGoodSize = null
        }
        if (renderState is MermaidRenderState.Error) {
            renderState = MermaidRenderState.Loading
        }
    }

    val themeJson = remember(colors) { buildMermaidThemeJson(colors) }
    val streamingIncomplete = streaming && !closed

    if (fullscreenOpen) {
        MermaidFullscreenDialog(
            source = source,
            themeJson = themeJson,
            reading = reading,
            onDismiss = { fullscreenOpen = false },
            onCopy = {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Mermaid", source))) }
            },
        )
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(colors.surfaceContainer)
            .testTag("mermaid-block"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (streamingIncomplete) "Mermaid · Generating…" else "Mermaid",
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            if (!showSource && scale > 1.01f && !streamingIncomplete) {
                Text(
                    text = "Reset",
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) {
                            scale = 1f
                            offset = Offset.Zero
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
            if (!streamingIncomplete) {
                IconAction(
                    icon = Glyph.Code,
                    label = if (showSource) "View Mermaid diagram" else "View Mermaid source",
                    onClick = { showSource = !showSource },
                )
                IconAction(
                    icon = Glyph.Expand,
                    label = "Fullscreen Mermaid diagram",
                    onClick = { fullscreenOpen = true },
                )
            }
            IconAction(
                icon = Glyph.Copy,
                label = "Copy Mermaid source",
                onClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Mermaid", source))) }
                },
            )
        }

        if (streamingIncomplete) {
            MermaidSourceView(source, reading)
        } else {
            val activeError = (renderState as? MermaidRenderState.Error)?.message
            if (activeError != null && lastGoodSize == null) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Unable to render Mermaid diagram: $activeError",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.testTag("mermaid-error-banner"),
                    )
                    MermaidSourceView(source, reading)
                }
            } else {
                var containerSize by remember { mutableStateOf(IntSize.Zero) }
                val density = LocalDensity.current
                val viewportHeight = remember(lastGoodSize, containerSize, density) {
                    val dims = lastGoodSize
                    if (dims == null || containerSize.width <= 0) {
                        220.dp
                    } else {
                        val widthDp = with(density) { containerSize.width.toDp() }
                        val aspect = (dims.second / dims.first).coerceIn(0.35f, 2.2f)
                        (widthDp * aspect).coerceIn(140.dp, 460.dp)
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(if (showSource) Modifier.heightIn(min = 120.dp) else Modifier.height(viewportHeight))
                        .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                        .background(if (showSource) colors.surfaceContainer else colors.surfaceContainerLowest)
                        .onSizeChanged { containerSize = it },
                ) {
                    HardenedMermaidWebView(
                        source = source,
                        themeJson = themeJson,
                        keepLastGood = streaming,
                        scale = scale,
                        offset = offset,
                        onRendered = { w, h ->
                            lastGoodSize = w to h
                            renderState = MermaidRenderState.Ready(w, h)
                        },
                        onError = { msg ->
                            if (!streaming || lastGoodSize == null) {
                                lastGoodSize = null
                                renderState = MermaidRenderState.Error(msg)
                            }
                        },
                        modifier = Modifier.matchParentSize().alpha(if (showSource) 0f else 1f),
                    )
                    if (showSource) {
                        MermaidSourceView(source, reading)
                    } else {
                        MermaidGestureOverlay(
                            scale = scale,
                            offset = offset,
                            minScale = 1f,
                            maxScale = 5f,
                            allowUnzoomedPan = false,
                            containerSize = containerSize,
                            onTransform = { newScale, newOffset ->
                                scale = newScale
                                offset = newOffset
                            },
                            onDoubleTapToggle = {
                                if (scale > 1.01f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2f
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .semantics { contentDescription = "Mermaid diagram" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MermaidSourceView(source: String, reading: ReadingPreferences) {
    Box(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(12.dp)
            .testTag("mermaid-source"),
    ) {
        Text(
            text = source,
            softWrap = false,
            style = TextStyle(
                fontFamily = reading.typography.codeFont.family,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                fontFeatureSettings = CODE_FONT_FEATURES,
            ).forReading(reading, applyTypeface = false),
        )
    }
}

@Composable
private fun MermaidFullscreenDialog(
    source: String,
    themeJson: String,
    reading: ReadingPreferences,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var showSource by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().testTag("mermaid-fullscreen-dialog"),
            color = colors.background,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(colors.surfaceContainer)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconAction(Glyph.Close, "Close fullscreen", onDismiss)
                    Text(
                        text = "Mermaid diagram",
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (!showSource) {
                        IconAction(Glyph.Minus, "Zoom out", {
                            scale = (scale / 1.25f).coerceIn(0.5f, 8f)
                            offset = clampOffset(offset, containerSize, scale)
                        })
                        Text(
                            text = "${(scale * 100).roundToInt()}%",
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) {
                                    scale = 1f
                                    offset = Offset.Zero
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                        )
                        IconAction(Glyph.Plus, "Zoom in", {
                            scale = (scale * 1.25f).coerceIn(0.5f, 8f)
                            offset = clampOffset(offset, containerSize, scale)
                        })
                    }
                    IconAction(
                        icon = Glyph.Code,
                        label = if (showSource) "View Mermaid diagram" else "View Mermaid source",
                        onClick = { showSource = !showSource },
                    )
                    IconAction(Glyph.Copy, "Copy Mermaid source", onCopy)
                }

                if (showSource) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        MermaidSourceView(source, reading)
                    }
                } else if (errorMessage != null) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Unable to render Mermaid diagram: $errorMessage",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                        MermaidSourceView(source, reading)
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(colors.surfaceContainerLowest)
                            .onSizeChanged { containerSize = it },
                    ) {
                        HardenedMermaidWebView(
                            source = source,
                            themeJson = themeJson,
                            keepLastGood = false,
                            scale = scale,
                            offset = offset,
                            onRendered = { _, _ -> errorMessage = null },
                            onError = { errorMessage = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                        MermaidGestureOverlay(
                            scale = scale,
                            offset = offset,
                            minScale = 0.5f,
                            maxScale = 8f,
                            allowUnzoomedPan = true,
                            containerSize = containerSize,
                            onTransform = { newScale, newOffset ->
                                scale = newScale
                                offset = newOffset
                            },
                            onDoubleTapToggle = {
                                if (scale > 1.01f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2f
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MermaidGestureOverlay(
    scale: Float,
    offset: Offset,
    minScale: Float,
    maxScale: Float,
    allowUnzoomedPan: Boolean,
    containerSize: IntSize,
    onTransform: (Float, Offset) -> Unit,
    onDoubleTapToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentScale = androidx.compose.runtime.rememberUpdatedState(scale)
    val currentOffset = androidx.compose.runtime.rememberUpdatedState(offset)
    val currentSize = androidx.compose.runtime.rememberUpdatedState(containerSize)
    val currentOnTransform = androidx.compose.runtime.rememberUpdatedState(onTransform)
    val currentDoubleTap = androidx.compose.runtime.rememberUpdatedState(onDoubleTapToggle)

    Box(
        modifier
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { currentDoubleTap.value() })
            }
            .pointerInput(minScale, maxScale, allowUnzoomedPan) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var activeScale = currentScale.value
                    var activeOffset = currentOffset.value
                    var accumulatedPan = 0f
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            activeScale = (activeScale * zoom).coerceIn(minScale, maxScale)
                            activeOffset = clampOffset(
                                activeOffset + pan,
                                currentSize.value,
                                activeScale,
                                allowUnzoomedPan,
                            )
                            currentOnTransform.value(activeScale, activeOffset)
                            event.changes.forEach { it.consume() }
                        } else if (allowUnzoomedPan || activeScale > 1.01f) {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            accumulatedPan += delta.getDistance()
                            if (dragging || accumulatedPan > touchSlop) {
                                dragging = true
                                activeOffset = clampOffset(
                                    activeOffset + delta,
                                    currentSize.value,
                                    activeScale,
                                    allowUnzoomedPan,
                                )
                                currentOnTransform.value(activeScale, activeOffset)
                                change.consume()
                            }
                        }
                    }
                }
            },
    )
}

private fun clampOffset(
    offset: Offset,
    containerSize: IntSize,
    scale: Float,
    allowUnzoomedPan: Boolean = false,
): Offset {
    if (containerSize.width <= 0 || containerSize.height <= 0) return Offset.Zero
    if (scale <= 1.01f && !allowUnzoomedPan) return Offset.Zero
    val extraScale = (scale - 1f).coerceAtLeast(if (allowUnzoomedPan) 0.5f else 0f)
    val maxX = containerSize.width * extraScale * 0.6f
    val maxY = containerSize.height * extraScale * 0.6f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HardenedMermaidWebView(
    source: String,
    themeJson: String,
    keepLastGood: Boolean,
    scale: Float,
    offset: Offset,
    onRendered: (Float, Float) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pageReady by remember { mutableStateOf(false) }
    var lastRenderedKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renderCounter by remember { mutableStateOf(0) }

    val nonce = remember { UUID.randomUUID().toString() }
    val currentOnRendered = androidx.compose.runtime.rememberUpdatedState(onRendered)
    val currentOnError = androidx.compose.runtime.rememberUpdatedState(onError)

    val bridge: MermaidJsBridge = remember(nonce) {
        MermaidJsBridge(
            nonce = nonce,
            onReadyCallback = { pageReady = true },
            onRenderedCallback = { _, w, h -> currentOnRendered.value(w, h) },
            onErrorCallback = { _, msg -> currentOnError.value(msg) },
        )
    }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .build()
    }

    val webView = remember(context, bridge, assetLoader) {
        WebView(context).apply {
            tag = "mermaid-webview"
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
            isLongClickable = false
            setOnTouchListener { _, _ -> false }

            settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                domStorageEnabled = false
                databaseEnabled = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                builtInZoomControls = false
                displayZoomControls = false
                setSupportZoom(false)
                loadsImagesAutomatically = true
                blockNetworkLoads = true
            }

            registerMermaidBridge(bridge)
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse {
                    val url = request?.url ?: return blockedWebResource()
                    if (url.scheme == "https" &&
                        url.host == WebViewAssetLoader.DEFAULT_DOMAIN &&
                        url.encodedPath?.startsWith("/assets/mermaid/") == true
                    ) {
                        return assetLoader.shouldInterceptRequest(url) ?: blockedWebResource()
                    }
                    return blockedWebResource()
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(
                        "window.initMermaidHost && window.initMermaidHost(${JSONObject.quote(nonce)});",
                        null,
                    )
                }
            }

            loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/mermaid/index.html?nonce=${Uri.encode(nonce)}")
        }
    }

    DisposableEffect(webView) {
        onDispose {
            bridge.invalidateRender()
            webView.stopLoading()
            webView.removeJavascriptInterface("MermaidBridge")
            webView.destroy()
        }
    }

    LaunchedEffect(pageReady, source, themeJson) {
        if (!pageReady) return@LaunchedEffect
        val key = source to themeJson
        if (lastRenderedKey == key) return@LaunchedEffect
        lastRenderedKey = key
        val renderId = "r${++renderCounter}"
        bridge.beginRender(renderId)
        val js = "window.renderMermaid && window.renderMermaid(" +
            "${JSONObject.quote(nonce)}, " +
            "${JSONObject.quote(renderId)}, " +
            "${JSONObject.quote(source)}, " +
            "${JSONObject.quote(themeJson)}, " +
            "$keepLastGood);"
        webView.evaluateJavascript(js, null)
    }

    LaunchedEffect(pageReady, scale, offset) {
        if (!pageReady) return@LaunchedEffect
        webView.evaluateJavascript("window.setTransform && window.setTransform($scale, ${offset.x}, ${offset.y});", null)
    }

    AndroidView(
        factory = { webView },
        modifier = modifier,
    )
}

private fun blockedWebResource(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

private fun Color.toHexCss(): String {
    val argb = toArgb()
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    return String.format("#%02X%02X%02X", r, g, b)
}

private fun buildMermaidThemeJson(colors: ColorScheme): String {
    val dark = colors.background.luminance() < 0.5f
    val onSurface = colors.onSurface.toHexCss()
    val onSurfaceVariant = colors.onSurfaceVariant.toHexCss()
    val nodeFill = colors.surfaceContainerHigh.toHexCss()
    val secondaryFill = colors.surfaceContainer.toHexCss()
    val tertiaryFill = colors.surfaceContainerLow.toHexCss()
    val border = colors.outline.toHexCss()
    val borderMuted = colors.outlineVariant.toHexCss()
    val primary = colors.primary.toHexCss()
    val primaryContainer = colors.primaryContainer.toHexCss()
    val onPrimaryContainer = colors.onPrimaryContainer.toHexCss()
    val secondaryContainer = colors.secondaryContainer.toHexCss()
    val onSecondaryContainer = colors.onSecondaryContainer.toHexCss()

    val accents = if (dark) {
        listOf("#4F6D9A", "#5D7D6E", "#8A6A4B", "#7A5E8E", "#4E7D82", "#8E5A68", "#6C7D4C", "#5E6B8A")
    } else {
        listOf("#CFE0F8", "#CDE8DA", "#F5DEC9", "#E5D5F2", "#CBEAEF", "#F2D1DC", "#DFE9C8", "#D7DDF2")
    }

    val vars = JSONObject().apply {
        put("darkMode", dark)
        put("background", "transparent")
        put("fontSize", "13px")
        put("primaryColor", nodeFill)
        put("primaryTextColor", onSurface)
        put("primaryBorderColor", border)
        put("lineColor", onSurfaceVariant)
        put("secondaryColor", secondaryFill)
        put("secondaryTextColor", onSurface)
        put("secondaryBorderColor", borderMuted)
        put("tertiaryColor", tertiaryFill)
        put("tertiaryTextColor", onSurface)
        put("tertiaryBorderColor", borderMuted)
        put("textColor", onSurface)
        put("mainBkg", nodeFill)
        put("nodeBorder", border)
        put("clusterBkg", tertiaryFill)
        put("clusterBorder", borderMuted)
        put("titleColor", onSurface)
        put("edgeLabelBackground", secondaryFill)
        put("actorBkg", nodeFill)
        put("actorBorder", border)
        put("actorTextColor", onSurface)
        put("actorLineColor", onSurfaceVariant)
        put("signalColor", onSurface)
        put("signalTextColor", onSurface)
        put("labelBoxBkgColor", secondaryFill)
        put("labelBoxBorderColor", borderMuted)
        put("labelTextColor", onSurface)
        put("loopTextColor", onSurface)
        put("noteBkgColor", secondaryContainer)
        put("noteTextColor", onSecondaryContainer)
        put("noteBorderColor", borderMuted)
        put("activationBkgColor", primaryContainer)
        put("activationBorderColor", border)
        put("sequenceNumberColor", colors.onPrimary.toHexCss())
        put("sectionBkgColor", nodeFill)
        put("altSectionBkgColor", tertiaryFill)
        put("sectionBkgColor2", secondaryFill)
        put("taskBkgColor", accents[0])
        put("taskTextColor", onSurface)
        put("taskTextOutsideColor", onSurface)
        put("taskTextDarkColor", onSurface)
        put("taskTextLightColor", onSurface)
        put("taskBorderColor", border)
        put("activeTaskBkgColor", primaryContainer)
        put("activeTaskBorderColor", primary)
        put("doneTaskBkgColor", accents[1])
        put("doneTaskBorderColor", border)
        put("critBkgColor", accents[5])
        put("critBorderColor", border)
        put("gridColor", borderMuted)
        put("todayLineColor", primary)
        put("pieTitleTextColor", onSurface)
        put("pieSectionTextColor", onSurface)
        put("pieLegendTextColor", onSurface)
        put("pieStrokeColor", border)
        put("pieOuterStrokeColor", border)
        put("commitLabelColor", onSurface)
        put("commitLabelBackground", secondaryFill)
        put("attributeBackgroundColorOdd", tertiaryFill)
        put("attributeBackgroundColorEven", secondaryFill)
        accents.forEachIndexed { idx, hex ->
            put("pie${idx + 1}", hex)
            put("git$idx", hex)
            put("gitBranchLabel$idx", onSurface)
            put("cScale$idx", hex)
            put("cScalePeer$idx", border)
            put("cScaleLabel$idx", onSurface)
        }
    }
    return JSONObject().apply {
        put("dark", dark)
        put("themeVariables", vars)
    }.toString()
}
