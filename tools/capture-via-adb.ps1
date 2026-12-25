param(
    [Parameter(Mandatory = $true)][string]$PairEndpoint,
    [Parameter(Mandatory = $true)][string]$PairCode,
    [Parameter(Mandatory = $true)][string]$ConnectEndpoint,
    [string]$OutputZip = "captures\ronin_capture.zip"
)

$ErrorActionPreference = "Stop"

$adb = "adb"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    $candidate = Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe"
    if (Test-Path $candidate) {
        $adb = $candidate
    } else {
        throw "adb not found. Install Google.PlatformTools: winget install Google.PlatformTools"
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
