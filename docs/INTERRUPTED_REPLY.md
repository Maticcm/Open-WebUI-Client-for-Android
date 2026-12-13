# Interrupted reply recovery

Android keeps the latest interrupted text for each saved server profile. Reopen its chat while connected and signed into the same saved session. Copy the partial answer before choosing **Reload**. Reload reads the server version and removes the local answer. It never submits the question again.

The Android Keystore protects the encrypted record. It contains the prompt, attachment identifiers, partial answer and identifiers needed to match the turn. It excludes reasoning, citations and file contents. Another interruption can replace it. Sign-out, session replacement and endpoint changes clear it. A changed prompt, different attachment list or completed answer prevents restoration. The client must read the conversation from the server before displaying the copy.

This covers a detected interruption after text arrived for an unanswered prompt. It does not resume model execution or checkpoint every token. A process killed during generation, an interrupted regeneration of an existing answer, reasoning-only output and local storage failure can still lose text.

## Android lab

On 13 December 2026 the disposable Pixel 10 API 37 emulator ran Open WebUI 0.14.0 through the repository model fixture. The interrupted demo ends after one text delta without a finish marker. Six checks covered the recovery UI, session boundaries, interruption and Stop. Two separate instrumentation processes then verified the same partial text across force-stop. The server still had only the question after reload.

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
