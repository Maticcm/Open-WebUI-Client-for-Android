# Open WebUI Client 2.0

The design brief specifies a native Android frontend connected to self-hosted Open WebUI. It supersedes the earlier embedded browser design. Work starts at `d0e53659fd7dea4c246d61f8c13634ca6144aa07` on local branch `v2.0`.

| Capability | Owner in code | Dependency |
|---|---|---|
| Profile and session | Android Preferences DataStore and Keystore | Shared models and Open WebUI gateway |
| Native chat | Android ViewModel and Compose presentation | Shared conversation, state, and gateway contracts |
| Android integrations | Android activities and platform service interfaces | Explicit server capabilities and permissions |

Build order is profile and authentication, streaming chat and history, then media and platform integration. User-visible controls appear as their backend contracts become testable. The parity matrix tracks the work still open.

The production Android application ID remains `com.maticcm.openwebuiclient`. Published APKs used version code 1. This milestone uses code 2 and a development version name. API 24 remains the minimum. The shared Kotlin module targets Android and JVM tests and has no Apple tooling requirement.

Run `gradlew.bat :shared:jvmTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` on Windows. Run `gradlew.bat :app:connectedDebugAndroidTest` with the disposable emulator selected. The end-to-end checkpoint is connecting to the fixture, signing in, choosing its model, streaming and saving an exchange, and reopening it from history.

The SDK 36 target is supported by AGP 8.13.2, Gradle 8.13, Kotlin 2.3.21 and JDK 17. Compose uses the stable October 2025 BOM with Material 3 1.4, which includes the Expressive API generation while retaining API 24 compatibility. [AGP release notes](https://developer.android.com/build/releases/agp-8-13-0-release-notes) · [KMP Android plugin](https://developer.android.com/kotlin/multiplatform/plugin) · [Kotlin compatibility](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) · [Compose BOM](https://developer.android.com/develop/ui/compose/bom)
