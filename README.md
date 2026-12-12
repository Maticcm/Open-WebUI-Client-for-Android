# Open WebUI Client for Android

An independent native Jetpack Compose client for a self-hosted [Open WebUI](https://github.com/open-webui/open-webui) server. Your server supplies the models and handles generation.

## Features

- Stream replies with selectable Markdown, syntax-highlighted code, model reasoning, and sources when supplied by the server.
- Search, pin and archive chats, switch models, attach files and manage multiple server connections.
- Dictate or edit a message, read responses aloud and start a hands-free Standard call. Find language, playback, voice and silence preferences under Settings → Audio.
- Check [native feature coverage](docs/NATIVE_FEATURE_PARITY.md) and [the UX audit](docs/UI_UX_AUDIT.md) before relying on advanced features. Realtime voice is experimental.
- Personalize light and dark appearance, interface and conversation fonts, code font, reading size, and line spacing. Bundled fonts and their licenses work offline.

## Get started

1. Build the v2.0 branch with `gradlew :app:assembleDebug` (Windows: `.\gradlew.bat :app:assembleDebug`).
2. Install the APK and enter the address of your Open WebUI instance.
3. Sign in, choose a model, and start a conversation.

Change or add a server from the conversation drawer or Settings → Manage servers. Customize fonts under Settings → Appearance → Typography.

## 📄 License

This project is licensed under the  GPL-3.0 license.

---

🙏 Credits

Open WebUI – for the awesome backend

You – for using this client ❤️

---

<p align="center">
  <a href="https://ko-fi.com/A0A21DU6O9" target="_blank">
    <img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_red.png" alt="ko-fi" width="300">
  </a>
</p>

<p align="center">
  <a href="https://discord.gg/Ud5ZMbdFht" target="_blank">
    <img src="https://img.shields.io/badge/Join_the_Community-7289DA?style=for-the-badge&logo=discord&logoColor=white" alt="discord" width="200">
  </a>
</p>
