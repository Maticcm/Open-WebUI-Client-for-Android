# Android server profiles behind a reverse proxy

Use the disposable onboardinglab build described in [onboarding_lab.py](onboarding_lab.py)
and the local Compose stack with Open WebUI 0.14.0. This test needs no credentials.
It maps two profiles to the same backend. Requests without either prefix return 404.

Run from the repository root in the project Android shell after installing both isolated APKs.

```powershell
$serial = "emulator-5554"
if ((adb -s $serial emu avd name)[0].Trim() -ne "OpenWebUI_Pixel10_API37_2") { throw "Wrong AVD" }
$config = (Resolve-Path test-infrastructure/openwebui/Prefix.Caddyfile).Path
$container = docker run --rm -d --network openwebui-android-lab_default -p 127.0.0.1:18089:8080 -v "${config}:/etc/caddy/Caddyfile:ro" caddy:latest
if ($LASTEXITCODE -ne 0) { throw "Proxy did not start" }
try {
    $app = "com.maticcm.openwebuiclient.onboardinglab"
    $test = "com.maticcm.openwebuiclient.OnboardingLabTest#switchAndRemovePrefixedServers"
    foreach ($dark in "false","true") {
        adb -s $serial shell pm clear --user 0 $app
        $result = adb -s $serial shell am instrument -w -e class $test -e prefixLab true -e dark $dark "$app.test/androidx.test.runner.AndroidJUnitRunner"
        $result
        if ($result -notcontains "OK (1 test)") { throw "Profile test failed" }
    }
    docker logs $container
} finally {
    docker stop $container
}
```

Check for version and config requests under both `/home/chat` and `/work/chat`.
The test switches back to Home, cancels and then confirms removal of Work,
and reopens the activity to check the saved selection. Authenticated account
switching, redirects and TLS require separate tests.
