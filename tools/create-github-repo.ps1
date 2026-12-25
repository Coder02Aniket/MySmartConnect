param(
    [string]$Name = "MySmartConnect",
    [string]$Description = "Custom offline Android companion app for the 2026 TVS Ronin Mid (SmartXonnect)",
    [switch]$Public,
    [switch]$SkipPush
)

$ErrorActionPreference = "Stop"

# Read token from env first; otherwise try Git Credential Manager (non-interactive).
$token = [Environment]::GetEnvironmentVariable("GITHUB_TOKEN", "Process")
if (-not $token) { $token = [Environment]::GetEnvironmentVariable("GITHUB_TOKEN", "User") }
if (-not $token) { $token = [Environment]::GetEnvironmentVariable("GITHUB_TOKEN", "Machine") }
if (-not $token) {
    $env:GCM_INTERACTIVE = "Never"
    $env:GIT_TERMINAL_PROMPT = "0"
    $credInput = "protocol=https`nhost=github.com`n`n"
    $credOutput = $credInput | git credential fill 2>$null
    $passwordLine = $credOutput | Where-Object { $_ -like "password=*" } | Select-Object -First 1
    if ($passwordLine) {
        $token = $passwordLine.Substring("password=".Length)
    }
}
if (-not $token) {
    throw "No GitHub credential found. Run: & 'C:\Program Files\Git\ucrt64\bin\git-credential-manager.exe' github login --web --username YOUR_USERNAME  (or set GITHUB_TOKEN)"
}

$headers = @{
    Authorization          = "Bearer $token"
    Accept                 = "application/vnd.github+json"
    "X-GitHub-Api-Version" = "2022-11-28"
    "User-Agent"           = "MySmartConnect-REST-Script"
}

function Invoke-GitHub {
    param(
        [Parameter(Mandatory = $true)][string]$Method,
        [Parameter(Mandatory = $true)][string]$Uri,
        $Body = $null
    )
    $params = @{
        Method      = $Method
        Uri         = $Uri
        Headers     = $headers
        ContentType = "application/json"
    }
    if ($null -ne $Body) {
        $params["Body"] = ($Body | ConvertTo-Json -Depth 5)
    }
    try {
        return Invoke-RestMethod @params
    } catch {
        $status = $null
        $details = $_.Exception.Message
        try {
            $status = [int]$_.Exception.Response.StatusCode
            $reader = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
            $raw = $reader.ReadToEnd()
            if ($raw) { $details = $raw }
        } catch {
        }
        throw "GitHub REST API $Method $Uri failed (HTTP $status): $details"
    }
}

$user = Invoke-GitHub -Method Get -Uri "https://api.github.com/user"
Write-Host "Authenticated as: $($user.login)"

$repo = $null
$repoUrl = "https://api.github.com/repos/$($user.login)/$Name"
try {
    $repo = Invoke-GitHub -Method Get -Uri $repoUrl
    Write-Host "Repository already exists: $($repo.html_url)"
} catch {
    $createBody = [ordered]@{
        name        = $Name
        description = $Description
        private     = (-not $Public)
        has_issues  = $true
        has_projects = $false
        has_wiki    = $false
        auto_init   = $false
    }
    $repo = Invoke-GitHub -Method Post -Uri "https://api.github.com/user/repos" -Body $createBody
    Write-Host "Created repository: $($repo.html_url)"
}

$remoteUrl = "https://github.com/$($user.login)/$($repo.name).git"
$existingRemote = $null
try {
    $existingRemote = git remote get-url origin 2>$null
} catch {
}
if ($existingRemote) {
    git remote set-url origin $remoteUrl
} else {
    git remote add origin $remoteUrl
}
Write-Host "Set origin -> $remoteUrl"

if (-not $SkipPush) {
    $basic = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("x-access-token:$token"))
    # Push using a per-command auth header so the token is never stored in .git/config.
    git -c "http.extraHeader=AUTHORIZATION: Basic $basic" push -u origin HEAD
    if ($LASTEXITCODE -ne 0) { throw "git push failed" }
    Write-Host "Pushed branch to GitHub."
    Write-Host "Actions: https://github.com/$($user.login)/$($repo.name)/actions"
}
