# Changelog

## 2.0.0-beta.2

- Choose from 14 color palettes, including a custom accent and Android dynamic colors.
- Pick multiple photos using the Android photo picker. The app checks available space in the draft before adding them.
- Use captions and playback controls in standard voice calls.
- Follow background replies in saved conversations on compatible Open WebUI servers.

- Use **Queue on server** during an active saved reply on Open WebUI 0.14. A follow-up may start immediately if the previous reply finishes during submission.

- Follow-ups now separates queued messages on the server from local drafts. Removing a server message affects all devices. If processing begins during removal, its reply may also be deleted.

- Queue text while a reply streams on this device. Reorder or remove follow-ups before they send together. A stop or a new draft pauses sending. Queued text stays in memory for this session only.

- Reopened chats distinguish partial and interrupted replies. An empty interrupted reply offers a manual retry once the server confirms the run has stopped. Background tasks no longer block a reply marked complete.

- Tap the progress label in a running chat to see active replies or tasks. Expand an entry to see its server ID. The list closes when the last task finishes.

- If a message changes while you edit it, compare the latest text with your draft before saving. If the message disappears from the branch, you can still copy your draft.

- During dictation, choose **Recording options → Attach recording** to upload a WAV file to your server and keep the message as a draft. This requires file upload access and server support for processing audio files. If upload fails, retry or discard the recording before leaving the chat. The retry copy stays in memory only.

- When dictation exceeds the message limit, Android keeps your draft and offers to copy the full transcript. It also checks for changes to the conversation and attachments before sending automatically.

- **Continue in browser** opens your server’s sign-in page on Android. This experimental option requires native session support on the server. Chrome and Dex OIDC passed on Open WebUI 0.13.5 and 0.14.0.

- Android saves unsent text encrypted on this device. Reopen a conversation to resume typing. Sign-out removes these drafts. Drafts remember uploaded files by server ID and restore the selected model when available. Uploads still in progress must be restarted.

- Android can stop replies started on another device. Confirm **Stop** to cancel your active server replies in the open chat. Your draft stays in place.

- If another device deletes the open chat, Android keeps the unsent message in a new composer. Use **Switch draft** to return to a separate unsent welcome draft. Neither message is sent automatically.

- Chats started on another device appear in the Android sidebar while the chat screen is open, including when you have an unsent first message.

- Android updates the open chat when another client edits a message, refreshes when you return and follows replies running on another device without replacing your draft.

- Reopen a chat after a connection loss or Android process termination to copy the last saved portion of the reply. Reload discards the local copy.

- Share reply decoding across platforms. The experimental iPhone client now streams temporary replies and restores the prompt when stopped.

- Ignore delayed Android audio-focus events after starting another voice call.
- Share password request formatting and model decoding between Android and iPhone.
- Add a tested-core sync workflow for the experimental iOS branch.

- Delete individual messages with confirmation and server-repaired conversation history.

- Restore the previous speakerphone setting after voice calls on older Android versions.

- Suggest a conversation title in the rename dialog using the server task model.

- Add individual prompt export with server permission checks.
- Add camera photo capture for image-capable models.
- Preserve the available assistant response when generation is stopped.
- Recover a pending camera capture and unsent text after Android evicts the background process.
- Store an encrypted recovery record before saving a user message and check history before retrying an unconfirmed save.
- Add confirmed JSON prompt import and an interruption notice. Partial writes still require review.
- Preserve draft attachments after camera-related process eviction.
- Add prompt cloning with an option to retain sharing access and normalize accented commands.

## 2.0.0-beta.1

- Rebuilt the Android interface in Jetpack Compose with native server setup, appearance controls and conversation history.
- Added streaming chat, model selection, typography controls and experimental audio workflows.
- Preserved delivered replies when the final save acknowledgement is lost and improved expired-session handling.
- Changed the signing certificate. V1 users must save local work and uninstall before installing V2.
