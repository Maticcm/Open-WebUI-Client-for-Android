# Native voice interaction plan

Reference the mobile Open WebUI v0.14.0 composer, Audio preferences, CallOverlay and realtime.ts. Keep the independent client identity and system insets.

## Chat

Use the trailing 48 dp slot for an inverse 32 dp waveform button while empty. Typing swaps this slot to Send. A thin outline microphone sits between the model and this slot. Recording preserves the editor above and replaces the whole lower row with Cancel, measured levels and Confirm. Cancel discards the buffer. Confirm sends a WAV to this server and appends the result to the draft. Keep cancel available in flight. Never start a call with pending content.

## Call

Use a full-height monochrome canvas, model above a centered audio visualization and one short status. Keep the lower controls stable through transitions. Visual motion follows measured sound only. Muting must immediately stop forwarding samples. Reveal transcript, voice and device options on demand. Leave by Back or End call. Discard unsent audio when backgrounded. A failed connection requires a deliberate retry before resuming the microphone.

## Listening to replies

An outline speaker in the existing action row opens pause and stop in place. Speak only assistant text. Stream at the configured split boundary. Avoid autoplay of historical chats. Use Android speech when the server has no synthesizer. Keep language, voice, speed and silence threshold in Audio, separate from everyday controls.

## Acceptance checks

Check denied permission, silence, dictation cancellation, transcription failure, audible reply, interruption, mute, disconnect, keyboard, light and dark screenshots. Separate cold-device and provider testing from fixture evidence. Never record speech, tokens or transcripts in diagnostics.
