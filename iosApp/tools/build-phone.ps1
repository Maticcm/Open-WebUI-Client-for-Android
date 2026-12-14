# From the ios branch on Windows. The xcross SDK and toolchain stay in WSL.
[CmdletBinding()]
param([switch]$LocalTest, [switch]$SupporterBuild, [switch]$AlreadyRunning, [switch]$BuildOnly, [switch]$WaitForImage,
      [ValidateSet(6,8)][int]$MemoryGiB = 8, [ValidateRange(256,4096)][int]$CacheMiB = 1024)
$ErrorActionPreference = 'Stop'
$output = Join-Path $env:LOCALAPPDATA 'OpenWebUI-testing'
# Both distributions share the WSL memory budget. Do not link while restoring a phone.
$maker = Get-CimInstance Win32_Process -Filter "Name='powershell.exe' OR Name='pwsh.exe'" |
    Where-Object { $_.CommandLine -match '(?i)-File\s+"?[^"]*vphone-make\.ps1(?:["\s]|$)' }
if ($maker) {
    if (!$WaitForImage) { throw 'Phone creation is active. Use -WaitForImage to build after restore.' }
    $maker | ForEach-Object { Wait-Process -Id $_.ProcessId -ErrorAction SilentlyContinue }
    if ((Get-Content "$env:LOCALAPPDATA\vphone-windows\make.log" -Tail 1) -notlike 'DONE *') {
        throw 'Image creation did not finish. Check make.log.'
    }
}
$linuxOutput = wsl.exe -d Ubuntu -e wslpath -a -u $output
if ($LASTEXITCODE) { throw 'WSL could not map the output directory.' }
$variants = @()
if ($LocalTest) { $variants += '--local-test' }
if ($SupporterBuild) { $variants += '--supporter-build' }
$build = @'
set -eu
x="$HOME/.local/share/owui-xcross"
if [ -f "$x/owui-probe/config.yaml" ]; then
    export XCROSS_CONFIG="$x/owui-probe/config.yaml" GRADLE_USER_HOME="$x/gradle" KONAN_DATA_DIR="$x/konan"
    export JAVA_HOME="$HOME/.local/opt/rea-tools/jdk21"
    export PATH="$HOME/.local/share/swiftly/bin:$x/device-env/bin:$x/bin:$JAVA_HOME/bin:$x/llvm/usr/lib/llvm-21/bin:$x/rsvg/usr/bin:$PATH"
fi
python3 -B iosApp/tools/build_device.py "$@"
'@
Push-Location "$PSScriptRoot/../.."
try {
    wsl.exe -d Ubuntu -e bash -lc ($build.Replace("`r", "")) owui $linuxOutput @variants
    if ($LASTEXITCODE) { throw 'xcross failed. Nothing was installed.' }
} finally { Pop-Location }
if (!$BuildOnly) {
    $stem = if ($LocalTest) { 'OWUI-Local-Test' } else { 'OpenWebUI' }
    $file = if ($SupporterBuild) { "$stem-Supporter.ipa" } else { "$stem.ipa" }
    & "$PSScriptRoot/phone-test.ps1" -Ipa (Join-Path $output $file) -LocalTest:$LocalTest -AlreadyRunning:$AlreadyRunning -WaitForImage:$WaitForImage -MemoryGiB $MemoryGiB -CacheMiB $CacheMiB
}
