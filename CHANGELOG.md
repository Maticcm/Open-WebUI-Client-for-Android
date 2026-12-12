# Changelog

## Unreleased

- Add individual prompt export with server permission checks.
- Add camera photo capture for image-capable models. Recovery after process death is still in progress.
- Preserve the available assistant response when generation is stopped.

## 2.0.0-beta.1

- Rebuilt the Android interface in Jetpack Compose with native server setup, appearance controls and conversation history.
- Added streaming chat, model selection, typography controls and experimental audio workflows.
- Preserved delivered replies when the final save acknowledgement is lost and improved expired-session handling.
- Changed the signing certificate. V1 users must save local work and uninstall before installing V2.
