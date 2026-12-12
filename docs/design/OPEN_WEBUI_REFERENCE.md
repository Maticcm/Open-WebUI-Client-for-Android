# Mobile Open WebUI reference

The active visual reference is [Open WebUI v0.14.0](https://github.com/open-webui/open-webui/tree/v0.14.0), commit `f8e9e6cef585b4bb83029d717ac4bef47ddb2a28`. The reference checkout is separate at `D:/Tools/Android-Codex/upstream-parity/open-webui-reference-v0.14.0`. The client uses its own Compose implementation, Inter and JetBrains Mono and an independent name and mark. No upstream web bundle or provider keys are included. Keep Open WebUI attribution and consult the [upstream license](https://github.com/open-webui/open-webui/blob/v0.14.0/LICENSE) for deployments.

## Capture method

The browser loaded the local authenticated server at 411 × 923 CSS pixels and 2.625 device scale. The resulting 1079 × 2423 captures differ by one pixel per dimension from the Pixel 10 emulator at 1080 × 2424 and 420 dpi. Android reserves its status and navigation insets. Keep all screenshots and recordings in the local evidence directory, outside Git, as they can reveal account names or chat content.

| Upstream source | Observation | Native choice |
|---|---|---|
| chat/Navbar.svelte, Placeholder.svelte | Compact sidebar affordance, time-aware greeting, quiet empty canvas | Saved chat title in header, restrained greeting, open recent chats below the editor. Activity feed remains distinct and absent. |
| chat/MessageInput.svelte | Composer inset about 12 logical pixels, large corner radius, input above actions, model at trailing edge | 12 dp inset and 24 dp corners, stable toolbar and 48 dp touch areas. Android controls are slightly taller for hit testing. |
| Model selector and sidebar | Search with dense flat choices, trailing selection, grouped chats | Left-aligned text with a separate leading icon column. Long catalogs and large text use a scrollable sheet. |
| Theme and message surfaces | Sampled empty canvas white and #111111. Light history surface #F8F8F8. | Explicit neutral palette. Light composer shadow reduced after comparison. User messages use a subtle surface and asymmetric upper corner. |
| Settings/Audio.svelte, CallOverlay.svelte, utils/realtime.ts | Profile voice settings, standard turns and negotiated 24 kHz voice bridge | Native capture, Android speech or server speech, foreground calls and live level visualization. See [voice interactions](VOICE.md). |

## Reproduce the local audio test

Start the lab from `test-infrastructure/openwebui` with `docker compose -f compose.yaml -f compose.ollama.yaml up -d --wait current`. Ollama must already be reachable on the Docker host. The fixture provider serves repeatable chat replies and embeddings. The opt-in device test uses the authorized emulator lab profile and creates a saved chat.

1. Supply a 16 kHz, mono, signed PCM16 WAV of the phrase “The blue bicycle is next to the garden.” on the disposable emulator at `/data/local/tmp/test16.wav`.
2. Install both debug APKs with the project Android shell, sign into the local lab at `http://10.0.2.2:18080` and allow microphone access.
3. Run `adb -s emulator-5554 shell am instrument -w -e voiceLab true com.maticcm.openwebuiclient.test/androidx.test.runner.AndroidJUnitRunner` after confirming the serial.
4. Distinguish the generated PCM path from the microphone test. The lab test injects frames into the native turn detector, transcribes through Open WebUI, retrieves the saved chat and checks Android playback state. It cannot certify physical audio quality, Bluetooth routing or microphone echo rejection.

Record limitations, display overrides and measured results in [the UX audit](../UI_UX_AUDIT.md).
