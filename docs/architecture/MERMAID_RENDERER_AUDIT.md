# Mermaid renderer assessment

The Android client currently uses an isolated WebView to render Mermaid diagrams. Chat and navigation remain native Compose, but the renderer is not native and cannot be shared with iOS as implemented. Replacing it remains an open portability and product requirement.

The renderer loads bundled assets through `WebViewAssetLoader`, blocks network requests and navigation, disables file and content access and storage, and applies a restrictive content security policy. It uses Mermaid's strict mode and sanitizes generated SVG. These controls reduce exposure; they do not prove that untrusted diagram input is safe. The JavaScript bridge is available to every frame, and Android warns that callers' origins cannot be verified with `addJavascriptInterface`. Its nonce and current-render checks are not a substitute for isolating untrusted code. Renderer-process death recovery and adversarial input need additional verification.

[Android's bridge security guidance](https://developer.android.com/privacy-and-security/risks/insecure-webview-native-bridges) describes the risks. An independent security review should cover the bundled Mermaid version, SVG sanitization, denial of service, unexpected callbacks, and asset loading before treating the renderer as hardened.

## Native replacement investigation

[mermaid-rs-renderer](https://github.com/1jehuang/mermaid-rs-renderer) is an MIT-licensed Rust candidate that renders without a browser. Its authors describe it as early development and acknowledge visual differences from Mermaid. It has not been integrated or tested in this project. A replacement needs a representative upstream diagram corpus, feature and accessibility comparisons, Android and iOS builds, binary-size and performance measurements, license review, and a migration plan that preserves source fallback and existing diagrams. Do not remove the current renderer until those checks establish equivalent behavior.
