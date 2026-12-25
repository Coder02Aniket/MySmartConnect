param(
    [Parameter(Mandatory = $true)][string]$PairEndpoint,
    [Parameter(Mandatory = $true)][string]$PairCode,
    [Parameter(Mandatory = $true)][string]$ConnectEndpoint,
    [string]$OutputZip = "captures\ronin_capture.zip"
)

$ErrorActionPreference = "Stop"

$adb = "adb"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    $candidates = @()
    if ($env:ANDROID_HOME) { $candidates += (Join-Path $env:ANDROID_HOME "platform-tools\adb.exe") }
    if ($env:ANDROID_SDK_ROOT) { $candidates += (Join-Path $env:ANDROID_SDK_ROOT "platform-tools\adb.exe") }
    $candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")
    $candidates += (Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe")
    $candidate = $candidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
    if ($candidate) {
        $adb = $candidate
    } else {
        throw "adb not found. Install Android platform-tools and add it to PATH (or set ANDROID_HOME)."
    }
}

Write-Host "Pairing with $PairEndpoint ..."
& $adb pair $PairEndpoint $PairCode
if ($LASTEXITCODE -ne 0) { throw "adb pair failed" }

Write-Host "Connecting to $ConnectEndpoint ..."
& $adb connect $ConnectEndpoint
if ($LASTEXITCODE -ne 0) { throw "adb connect failed" }

& $adb devices

Write-Host "Capturing interactive bug report (typically takes 1-3 minutes) ..."
$outDir = Split-Path -Parent $OutputZip
if ($outDir) { New-Item -ItemType Directory -Force -Path $outDir | Out-Null }
& $adb bugreport $OutputZip
if ($LASTEXITCODE -ne 0) { throw "adb bugreport failed" }

Write-Host "Parsing btsnoop log ..."
node tools/parse-btsnoop.mjs $OutputZip --out docs/RONIN_2026_PROTOCOL.md
