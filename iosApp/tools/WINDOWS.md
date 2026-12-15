# Windows iPhone test lab

The lab uses vphone-windows 0.5.37, iPhone 16 (iPhone17,3), iOS 27.0.1 and xcross 2.2.2. Keep the guest disposable and store all images, logs and IPA files outside Git.

## Install once

Follow the [pinned installer and image instructions](https://github.com/atomsprout/vphone-windows/tree/v0.5.37#install-and-first-start). Install WSL2 and Ubuntu and configure [xcross](../README.md) in Ubuntu. The maker creates an independent vphone-make distribution. Allow 150 GiB free on the Windows volume. Use the default per-user installation. The tested installer SHA-256 is `7b06e50900810c26dcb2904b06ae2c46cc5cbe7efd25c612d854f1d9361d08a5`.

Run the maker once for a fresh lab. It downloads firmware and creates the phone under LocalAppData.

```powershell
$vp = "$env:LOCALAPPDATA\Programs\vphone-windows"
& "$vp\vphone-make.ps1" -Device 'iPhone17,3' -Smp 6
```

Monitor %LOCALAPPDATA%\vphone-windows\make.log. During a long restore the maker prints a separate restore log path within its WSL distribution. Wait for DONE before normal boot. After FAILED, inspect the report and retry with the same destination after correcting the cause.

## Build and exercise

Use PowerShell 7 and Python 3.10+ from the ios branch root. Sources build on the Linux filesystem in Ubuntu using the login environment or the existing owui-xcross installation. The wrapper verifies the unsigned release archive and copies it to the local lab. A failed build never installs a previous app.

```powershell
$lab = "$env:LOCALAPPDATA\OpenWebUI-testing"
./iosApp/tools/build-phone.ps1 -BuildOnly
./iosApp/tools/phone-test.ps1 -Ipa "$lab\OpenWebUI.ipa"
./iosApp/tools/build-phone.ps1 -AlreadyRunning
```

Omit -BuildOnly for automatic boot, install and launch. Use -WaitForImage during the initial make. Use -AlreadyRunning only when the local phone owns ports 4455 and 4456. On the 16-core Ryzen 9 with 32 GiB RAM the launcher requests four guest CPUs, 8 GiB guest RAM and a 1 GiB translation cache. Override the defaults with `-Cores` and `-CacheMiB` when starting a new guest. If the guest exits with a CreateFileMapping memory allocation error, wait for the linker to exit and retry either script with `-MemoryGiB 6 -CacheMiB 512`. It selects the NVIDIA Vulkan manifest for its child process. Confirm RTX 3080 selection in qemu.err.log. This configuration still needs benchmarking.

For the isolated HTTP fixture only, check that the host responds and build a separate app. Use disposable test data. Never publish this variant.

```powershell
Invoke-RestMethod http://127.0.0.1:18080/api/version
./iosApp/tools/build-phone.ps1 -LocalTest -AlreadyRunning
python -B iosApp/tools/vphone.py --local-test status
```

The test app restricts HTTP to the emulator host alias 10.0.2.2 on port 18080. Select **Use HTTP test server**, then **Check server**. Confirm **Use HTTP** only on the trusted lab network and sign in with a disposable lab account. Confirm the model list and two replies. Check keyboard behavior, draft retention, scrolling, both appearances and session removal on relaunch. The regular build defaults to HTTPS. For the private HTTP test, enter `http://10.0.2.2:18080` manually in the guest. The address is a guest alias and does not work on a physical iPhone.

1. Before tapping Sign in, record a UTC start time in PowerShell with `$since = [DateTime]::UtcNow.ToString("o")`.
2. Tap Sign in and Cancel. Confirm the form remains editable. Count sign-in attempts using the command below on a quiet, disposable server. Expect zero.
3. Tap Sign in again. Confirm the alert names the exact host and port. Select **Use HTTP** and allow local network access if iOS prompts. Check that the count increases by one and open a saved conversation.
4. Force close only this disposable app through the guest app switcher. Reopen it and verify that it asks for sign-in. Test public HTTP rejection with dummy credentials.

```powershell
(docker logs --since $since openwebui-android-lab-current-1 2>&1 | Select-String 'POST /api/v1/auths/signin').Count
```

Sign-in counts require access logging. Confirm logging with the positive case before interpreting a zero count. Never paste full logs into a public report.

Inspect the launch image and logs in %LOCALAPPDATA%\OpenWebUI-testing\runs. Use the [interaction CLI](README.md) to compare screenshots, crash reports and process samples. Inspect Metal/Vulkan logs for rendering errors. An active process alone cannot verify rendering or frame pacing. End the session with the phone's Shut down menu.
