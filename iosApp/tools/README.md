# Test the client on vphone for Windows

Use Python 3.10+ and an already booted, disposable [vphone-windows](https://github.com/atomsprout/vphone-windows) instance. Run from the repository root in PowerShell. No Python packages are needed.

```powershell
$tool = "iosApp/tools/vphone.py"
python -B $tool verify
python -B $tool health
python -B $tool install
python -B $tool status
python -B $tool shot "$env:TEMP/owui-onboarding.jpg"
python -B $tool tap 0.5 0.4
python -B $tool swipe 0.5 0.8 0.5 0.2 350
python -B $tool record "$env:TEMP/owui-sheet.mp4" 8
python -B $tool perf 3
python -B $tool --local-test perf 2 --samples 5
python -B $tool crashes
python -B $tool logs
```

- `perf` reports one JSON line per process and interval. Compare the same guest, app build, screen, and workload. The CPU percentage uses one guest core as 100%. The elapsed time includes the process query. The command stops if the process changes or its CPU counter moves backwards. Treat partial runs as incomplete. Record the IPA checksum and core revision alongside the results. Guest measurements cannot establish physical iPhone performance.
- `record` samples the virtual iPhone display for 0.5 to 30 seconds. Run gestures in another terminal. Install FFmpeg on PATH and choose a new MP4 filename. The recording uses elapsed time between guest screenshots and can miss short transitions. Use it for interaction review only. Keep captures private.
- `verify` works offline. `install` checks the same archive, uploads a verified snapshot and requests a launch through the installed vphoned helper. This can unlock the guest. Use `launch` to reopen an installed app on an unlocked phone.
- Pass an explicit IPA to `verify` or `install` for reproducible runs. Otherwise the newest structurally valid archive wins by modification time. Set `OWUI_IPA_DIR` to restrict discovery to one trusted directory. Defaults include `iosApp/build/xcross-ios`, `%LOCALAPPDATA%/OpenWebUI-testing` and the workstation's `D:/Tools/Android-Codex/evidence/ios-*/OpenWebUI.ipa`. Only use trusted build outputs. Bundle checks and a printed hash do not authenticate the publisher.
- The guest daemon uses localhost port 4456. `shot` uses the installed vphone-ctl PowerShell script. Override the installation folder with `VPHONE_HOME`. Pointer commands use [QMP](https://github.com/atomsprout/vphone-windows/blob/main/tools/qmp.py) at 127.0.0.1:4455. Coordinates range from 0 to 1 from the top left. Divide screenshot pixels by full width and height. Swipe duration is in milliseconds.
- `status` and `perf` require a matching process. CPU is measured over the requested seconds with 100% representing one core. If iOS omits bundle IDs, other apps named Runner can match. Confirm the foreground screen separately. `crashes` lists matching historical [CrashReporter filenames](https://github.com/atomsprout/vphone-windows/blob/main/tools/crash-summary.py). Compare before and after the test. A missing process alone cannot distinguish a crash from normal termination.
- `logs` filters the last MiB of each guest serial and emulator error log in `%LOCALAPPDATA%/vphone-windows/phone`. Set `VPHONE_VM` to use another phone directory. Keep logs and captures private and redact sensitive information before sharing.
- `python -B iosApp/tools/test_vphone.py` runs offline mocked tests. Record the archive digest, app state, screenshots and outcomes separately for real VM and physical device checks.

## Concurrent edits from a second session

Use the isolated test app, the local Open WebUI 0.14 server and the fixture model.
Set `OWUI_LAB_EMAIL` to the disposable account used on the phone. The tool asks
for its password or reads `OWUI_LAB_PASSWORD` from the process environment.
It connects only to loopback and refuses redirects.

1. Generate a fresh marker with `$marker = [guid]::NewGuid().ToString("N").Substring(0,12)`.
2. On the phone, send `Meeting check <marker>` in a new saved chat, replacing
   `<marker>` with those 12 characters. Wait for the deterministic reply.
3. Type `Can we move it to Friday?` and leave it unsent.
4. Run `python -B iosApp/tools/review_draft.py edit $marker`. This changes the
   title and original reply of the unique synthetic chat. It checks the original
   title, message contents, model and two-node graph before writing.
5. Tap Send once. Capture the updated title, cancellation message, retained
   draft and review notice. Run `python -B iosApp/tools/review_draft.py review $marker`.
   Expect two nodes. There should be no new message on the server.
6. Tap Send again and wait for completion. Run
   `python -B iosApp/tools/review_draft.py sent $marker`. Expect exactly four
   linked nodes, including the edited reply and one copy of the draft.

## Code and clipboard check

Open a saved **Show the reading demo** reply from the disposable fixture server.
Check the Kotlin label and colored keywords in both appearances. Tap the copy
symbol in the code header. The checkmark should briefly replace it. Focus a
blank message field in the same app, then run these commands individually.

```powershell
python -B iosApp/tools/vphone.py shortcut paste
python -B iosApp/tools/vphone.py shortcut select-all
python -B iosApp/tools/vphone.py shortcut backspace
```

After paste, expect only `val verified = true` and a trailing newline.
Capture the result before selecting and clearing the disposable draft.
These shortcuts send keyboard input to the focused guest field. They never
read the host clipboard or submit a message.

## Two-turn persistence check

Use the disposable local-test bundle with the fixture model. Send two short, unique ASCII prompts. Keep the first under 72 characters and use its exact text as the title. Close the app, relaunch, sign in again if required and reopen the same title from Chats. Compare the transcript with the web client and Android.

Run `python -B iosApp/tools/verify_history.py "first prompt" "second prompt"` with `OWUI_LAB_EMAIL` set to the disposable account. The tool asks for its password privately or accepts `OWUI_LAB_PASSWORD` from the process environment. It uses a fresh session on loopback port 18080 and checks the active graph, roles, IDs, model and completed text without logging chat contents. It does not modify chats or certify UI behavior. A temporary chat with a different title should be absent.

Run `python -B -m unittest discover -s iosApp/tools -p 'test_*.py'` to test the verifier and vphone controls offline.

For a long press, use `python -B iosApp/tools/vphone.py hold 0.3 0.25` after confirming the row position in a fresh capture. For a cold relaunch, use `python -B iosApp/tools/vphone.py --local-test restart-test`. It checks that the old process belongs to the isolated test bundle and that a different process came to the foreground. Sign in again before checking history.

After renaming, add `--title "current title"` to the history check. Use `--collection pinned` or `--collection archived` to verify membership in the corresponding server collection and confirm both turns survived the operation.

## Draft storage

Build with `build-phone.ps1 -LocalTest` on a disposable phone. Before signing in, tap **Test draft storage**. After **Saved. Restart to verify**, run `python -B iosApp/tools/vphone.py --local-test restart-test`. Tap the same button again and expect **Restored and cleared**. A third run starts over. The probe uses dedicated fixture identifiers, checks Unicode text and a model-only choice, excludes temporary text and checks that another session sees nothing. It never writes the lab login or real chat data. This tests file operations independently of Keychain.

On a signed device, use a test account on HTTPS. Type different drafts on the welcome screen and in a saved chat. Set a model-only override in a second chat and make a temporary draft. Background the app, terminate it, relaunch and verify the first three editors after session restoration. Confirm temporary text is absent. Sign out, switch accounts and then sign in again to check cleanup. Record the OS, signing method, storage warnings, bundle ID and test result without sharing credentials or private drafts.

## Switch models with an unsent draft

Use the isolated lab bundle and a unique title in place of the sample below.
Send the first prompt with fixture-model. Select fixture-notes, type the
second prompt and leave it unsent. Open a new chat, type a different draft,
then reopen the saved chat. Check its selected model and text before sending.
Return to the new chat and confirm its draft is unchanged. Enter and leave
temporary chat with different text and confirm the private text did not carry over.

```powershell
python -B iosApp/tools/verify_history.py "Editor check 123456" "Use the second model" --turn-model fixture-model --turn-model fixture-notes
```

The check signs in separately and checks each prompt, each assistant model,
the final saved model and the complete four-node chain. Reverse the two
model flags as a negative control. This exercise checks in-session draft
switching. Run the separate cold-relaunch check for saved messages.

## Verify My files

Use the isolated lab account on loopback port 18080. Create a unique eight-character lowercase hex tag and upload a UTF-8 text file called `Workshop-<tag>.txt` with the following content, replacing both tag placeholders with the same value.

```text
Workshop notes for the mobile team. Bring a notebook. Reference <tag>.
```

Keep the returned file ID. Set `OWUI_LAB_EMAIL` for the synthetic account. The verifier prompts for the password unless `OWUI_LAB_PASSWORD` is set. Run each check separately at the indicated step.

1. In Chats, open the folder button. Search for the tag, open the result and compare the extracted text. Run `python -B iosApp/tools/verify_files.py TAG ID initial`.
2. Rename the file to `Revised-<tag>.txt`. Refresh the list, reopen it and cancel a deletion. Run `python -B iosApp/tools/verify_files.py TAG ID renamed`.
3. Confirm deletion of this synthetic file only. Verify the empty search state and run `python -B iosApp/tools/verify_files.py TAG ID deleted`. Both an empty search and HTTP 404 by ID are required.

Record the app revision, shared revision, screenshots and gesture recording. The verifier signs in separately and never modifies a file. It cannot certify the UI, secure storage or physical-device behavior.

## Compare light and dark on the guest

Use an unsigned **local-test** build and a new filename. This utility keeps the executable identical and sets the app appearance in the disposable bundle only. Keep both SHA-256 values with your evidence. Verify system appearance switching separately on the simulator or device.

```powershell
python -B iosApp/tools/appearance_fixture.py .\local.ipa .\dark.ipa Dark
python -B iosApp/tools/vphone.py --local-test install .\dark.ipa
```
