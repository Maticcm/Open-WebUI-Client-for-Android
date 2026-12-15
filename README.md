<p align="center">
  <img src="design/icons/openwebui-client-icon.svg" width="88" alt="Open WebUI Client icon">
</p>
<h1 align="center">Open WebUI Mobile</h1>
<p align="center">Experimental native client for iPhone</p>
<p align="center">
  <a href="iosApp/README.md">Build for iPhone</a> ·
  <a href="https://github.com/Maticcm/OpenWebUI-Mobile/blob/main/docs/PLATFORMS.md">Device checklist</a> ·
  <a href="https://github.com/Maticcm/OpenWebUI-Mobile/tree/main">Android and shared core</a>
</p>

## First device test

This branch contains a Compose Multiplatform app and a SwiftUI host. Physical iPhone testing is pending. Android beta downloads are for Android devices only.

Use [the build guide](iosApp/README.md) to create an unsigned ARM64 IPA. Sign it with Feather before installing. Connect to an HTTPS Open WebUI server with password access and at least one model. Try a follow-up question, relaunch to check Keychain restoration, then sign out from the model menu.

Conversations are temporary. Replies stream as they arrive. Tap **Stop** to keep the partial reply and edit or resend your prompt. Server history, attachments and voice are still in development. The client connects directly to your server and includes no analytics.

## Contributing

Keep platform code in iosApp. Submit shared changes to main first. The [sync workflow](https://github.com/Maticcm/OpenWebUI-Mobile/actions/workflows/sync-core.yml) tests the common sources, resources and dependencies before updating this branch. See the [pinned core revision](.core-revision) and [roadmap](https://github.com/Maticcm/OpenWebUI-Mobile/blob/main/ROADMAP.md).

## License and attribution

Released under the [GNU GPL v3](LICENSE). Bundled fonts have their own [license notices](app/src/main/assets/font-licenses). Unicode normalization uses [doistx-normalize](https://github.com/Doist/doistx-normalize), distributed under its [MIT license](app/src/main/assets/normalize-license.txt). [V1 remains available](https://github.com/Maticcm/Open-WebUI-Client-for-Android/tree/legacy).

This independent project is unaffiliated with the Open WebUI team. [Open WebUI](https://openwebui.com/) provides the server and reference interface and retains its own branding and license.

## Support the project

Support development on [Ko-fi](https://ko-fi.com/maticcukimikeln) with a gift of any amount. Monthly supporters (€2.99/month) and lifetime supporters (€10 or more once) can get [eligible builds](https://github.com/Maticcm/OpenWebUI-Mobile/blob/main/docs/SUPPORTER_PROGRAM.md) about 3–7 days early, with a one-time thank-you. Every feature stays free. Critical security and stability fixes go to everyone immediately.

<a href="https://ko-fi.com/maticcukimikeln"><img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_red.png" width="210" alt="Support me on Ko-fi"></a>
