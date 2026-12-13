# Interrupted reply recovery

Android keeps the latest interrupted text for each saved server profile. Reopen its chat while connected and signed into the same saved session. Copy the partial answer before choosing **Reload**. Reload reads the server version and removes the local answer. It never submits the question again.

The Android Keystore protects the encrypted record. It contains the prompt, attachment identifiers, partial answer and identifiers needed to match the turn. It excludes reasoning, citations and file contents. Another interruption can replace it. Sign-out, session replacement and endpoint changes clear it. A changed prompt, different attachment list or completed answer prevents restoration. The client must read the conversation from the server before displaying the copy.

For an unanswered prompt, Android also keeps one encrypted live checkpoint per profile. It samples the answer after 750 ms, then waits two seconds between attempts. Unchanged text skips the write. A completed save or confirmed Stop clears the checkpoint. A separate interrupted copy survives a successful turn in another chat.

Reopen the original chat before starting another stream, which can replace the checkpoint. The newest tokens or an answer lost before the first successful write may be unavailable. Regenerating an existing answer, reasoning-only output and local storage failures are outside this guarantee. Restoring text does not restart model execution.

## Android lab

On 13 December 2026 the disposable Pixel 10 API 37 emulator ran Open WebUI 0.14.0 through the repository model fixture. The interrupted demo ends after one text delta without a finish marker. Eight checks covered the recovery UI, session boundaries, interruption, Stop, completion and lost save acknowledgment. Two separate instrumentation processes then verified the same partial text across force-stop. The server still had only the question after reload.

Use a disposable signed-in lab profile on the current fixture at `http://10.0.2.2:18080`. Install matching debug and androidTest APKs first. The first stage leaves a test chat for the second stage to check and delete. Run the second stage only after the first passes.

```powershell
. D:/Tools/Android-Codex/Enter-Android.ps1
if ((adb -s emulator-5554 emu avd name | Select-Object -First 1).Trim() -ne 'OpenWebUI_Pixel10_API37_2') {throw 'Wrong AVD'}
$app="com.maticcm.openwebuiclient"
$runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
adb -s emulator-5554 shell am instrument -w -e chatBetaLab true -e stopAfterInterruption true -e class "$app.ChatBetaLabTest#disconnectedStreamKeepsVisibleTextWithoutReplaying" $runner | Tee-Object "$env:TEMP/recovery-first.log"
if (!(Select-String -Path "$env:TEMP/recovery-first.log" -SimpleMatch 'OK (1 test)')) {throw "First stage failed"}
adb -s emulator-5554 shell am force-stop $app
adb -s emulator-5554 shell am instrument -w -e chatBetaLab true -e restoreInterrupted true -e class "$app.ChatProcessKillLabTest#restoreInterruptedAfterRestart" $runner | Tee-Object "$env:TEMP/recovery-second.log"
```

## Kill during generation

Use the same disposable lab setup. The first stage intentionally kills its own process after at least 720 characters. Its instrumentation result should say `Process crashed`. The second stage requires a different PID, verifies that at least 180 recovered characters exactly match the start of the displayed answer, checks the server still has only the prompt, then cleans up the fixture. The pre-fix run failed with `No encrypted reply survived`.

```powershell
. D:/Tools/Android-Codex/Enter-Android.ps1
if ((adb -s emulator-5554 emu avd name | Select-Object -First 1).Trim() -ne 'OpenWebUI_Pixel10_API37_2') {throw 'Wrong AVD'}
$app='com.maticcm.openwebuiclient'
$runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
adb -s emulator-5554 shell am instrument -w -e chatBetaLab true -e killStreaming true -e class "$app.ChatProcessKillLabTest#killDuringLiveReply" $runner | Tee-Object "$env:TEMP/live-kill-first.log"
adb -s emulator-5554 shell am instrument -w -e chatBetaLab true -e restoreInterrupted true -e class "$app.ChatProcessKillLabTest#restoreInterruptedAfterRestart" $runner | Tee-Object "$env:TEMP/live-kill-second.log" | Select-Object -First 10
```
