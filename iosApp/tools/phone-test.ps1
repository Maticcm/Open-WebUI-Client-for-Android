# One-shot local smoke test. Never targets a USB device.
[CmdletBinding()]
param(
    [string]$Ipa,
    [switch]$WaitForImage,
    [switch]$LocalTest,
    [switch]$AlreadyRunning,
    [ValidateRange(2,8)][int]$Cores = 4,
    [ValidateSet(6,8)][int]$MemoryGiB = 8,
    [ValidateRange(256,4096)][int]$CacheMiB = 1024,
    [string]$Evidence = "$env:LOCALAPPDATA\OpenWebUI-testing\runs"
)
$ErrorActionPreference = 'Stop'
$root = "$env:LOCALAPPDATA\vphone-windows"
$phone = "$root\phone"
$program = "$env:LOCALAPPDATA\Programs\vphone-windows"
$helper = Join-Path $PSScriptRoot 'vphone.py'
$env:VPHONE_VM = $phone
$env:VPHONE_HOME = $program
if (!(Test-Path "$program\vphone.ps1")) { throw 'Install vphone-windows first.' }
if ($Ipa) { $Ipa = (Resolve-Path -LiteralPath $Ipa).Path }
$variant = @()
if ($LocalTest) {
    if (!$Ipa) { throw 'Supply the isolated HTTP test IPA explicitly with -Ipa.' }
    $variant = @('--local-test')
}
if ($Ipa) {
    & python -B $helper @variant verify $Ipa
    if ($LASTEXITCODE) { throw 'Unexpected app, architecture or signature.' }
}
if ($WaitForImage) {
    # The maker needs exclusive append access during startup. Observe its process
    # instead of polling make.log while the WSL setup is still writing it.
    $maker = Get-CimInstance Win32_Process -Filter "Name='powershell.exe' OR Name='pwsh.exe'" |
        Where-Object { $_.CommandLine -match '(?i)-File\s+"?[^"]*vphone-make\.ps1(?:["\s]|$)' }
    foreach ($process in $maker) {
        $running = Get-Process -Id $process.ProcessId -ErrorAction SilentlyContinue
        if ($running -and !$running.WaitForExit(28800000)) { throw 'Image preparation timed out.' }
    }
    $tail = Get-Content "$root\make.log" -Tail 1
    if ($tail -ne "DONE $phone") { throw "Image is not ready. Last maker status: $tail" }
}
if (!(Test-Path "$phone\Disk.img")) { throw 'Missing local phone image.' }
$run = Join-Path $Evidence (Get-Date -Format 'yyyyMMdd-HHmmss')
New-Item -ItemType Directory -Path $run -Force | Out-Null
if (!$AlreadyRunning) {
    if (Get-NetTCPConnection -LocalPort 4455,4456 -State Listen -ErrorAction SilentlyContinue) {
        throw 'Control ports already in use. Verify the running phone before using -AlreadyRunning.'
    }
    # Keep memory available for Android Studio and the concurrent Android emulator.
    $priorCache = $env:VPHONE_TB_SIZE
    $priorDriver = $env:VK_LOADER_DRIVERS_SELECT
    try {
        $env:VPHONE_TB_SIZE = $CacheMiB.ToString()
        $env:VK_LOADER_DRIVERS_SELECT = '*nv-vk64.json'
        $launcher = Start-Process powershell.exe -WindowStyle Hidden -PassThru -ArgumentList @(
            '-NoProfile', '-File', ('"{0}\vphone.ps1"' -f $program), '-VM', ('"{0}"' -f $phone),
            '-Smp', $Cores, '-Mem', "${MemoryGiB}G"
        ) -RedirectStandardOutput "$run\boot.log" -RedirectStandardError "$run\boot.err"
    } finally {
        $env:VPHONE_TB_SIZE = $priorCache
        $env:VK_LOADER_DRIVERS_SELECT = $priorDriver
    }
}
$deadline = (Get-Date).AddMinutes(35)
do {
    if ($launcher -and $launcher.HasExited -and $launcher.ExitCode -ne 0) { throw "See $run\boot.err" }
    if ($launcher -and $launcher.HasExited) {
        # The launcher can report success before QEMU reserves guest RAM.
        $line = Get-Content "$run/boot.log" -Raw
        if ($line -match 'started \(pid (\d+)\)') {
            $guestProcess = Get-Process -Id ([int]$Matches[1]) -ErrorAction SilentlyContinue
            if (!$guestProcess -or $guestProcess.ProcessName -notlike 'qemu-system-*') {
                throw "The VM exited before it became ready. Inspect $phone/qemu.err.log. For RAM allocation failures retry with -MemoryGiB 6 -CacheMiB 512."
            }
        }
    }
    $health = & python -B $helper health 2>> "$run\startup.log"
    if ($LASTEXITCODE -eq 0) {
        # The daemon answers during first-boot migration, before apps can launch.
        $guest = $health -join '' | ConvertFrom-Json
        if ($guest.status -eq 'ok' -and $guest.setup_pending -eq $false) { break }
    }
    if ((Get-Date) -gt $deadline) { throw "No healthy iPhone. Inspect $run and $phone\qemu.err.log" }
    Start-Sleep 10
} while ($true)
Start-Sleep 20
$install = @('install')
if ($Ipa) { $install += $Ipa }
& python -B $helper @variant @install | Tee-Object "$run\install.log"
if ($LASTEXITCODE) { throw 'Install or launch failed.' }
Start-Sleep 18
& python -B $helper shot "$run\launch.jpg"
if ($LASTEXITCODE) { throw 'Screenshot failed.' }
& python -B $helper @variant status | Tee-Object "$run\status.log"
$failed = $LASTEXITCODE
& python -B $helper logs *> "$run\logs.txt"
if ($failed) { throw "App process missing. Inspect $run" }
Write-Output "Inspect the launch screenshot and logs in $run"
